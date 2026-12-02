package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LuminaApplication
import com.example.data.local.*
import com.example.data.model.*
import com.example.engine.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.round

data class CleanupAnalysisState(
    val isScanning: Boolean = false,
    val exactDuplicates: List<DuplicateGroup> = emptyList(),
    val similarGroups: List<DuplicateGroup> = emptyList(),
    val blurryPhotos: List<MediaItem> = emptyList(),
    val largeVideos: List<MediaItem> = emptyList(),
    val oldScreenshots: List<MediaItem> = emptyList(),
    val totalRecoverableBytes: Long = 0L
)

class LuminaViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LuminaApplication
    val dao = app.database.galleryDao()
    val prefsRepo = app.preferences
    val mediaRepo = app.mediaRepository
    val motionEngine = app.motionPhotoEngine
    val intelligenceEngine = app.intelligenceEngine
    val vaultEngine = app.privateVaultEngine
    val externalEngine = app.externalIntegrationEngine
    val modelManager = app.localModelManager
    val documentClassifier = app.documentClassifierEngine

    // All MutableStateFlow backing fields declared FIRST before any derived StateFlow/combine
    // to prevent initialization-order NullPointerExceptions under Dispatchers.Main.immediate.
    private val _rawMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _pickedSessionMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _trashedMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    val trashedMedia: StateFlow<List<MediaItem>> = _trashedMedia.asStateFlow()

    private val _hasMediaPermission = MutableStateFlow(false)
    val hasMediaPermission: StateFlow<Boolean> = _hasMediaPermission.asStateFlow()

    private val _isPartialAccess = MutableStateFlow(false)
    val isPartialAccess: StateFlow<Boolean> = _isPartialAccess.asStateFlow()

    private val _isLoadingMedia = MutableStateFlow(false)
    val isLoadingMedia: StateFlow<Boolean> = _isLoadingMedia.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    // Cleanup Suggestions State
    private val _cleanupState = MutableStateFlow(CleanupAnalysisState())
    val cleanupState: StateFlow<CleanupAnalysisState> = _cleanupState.asStateFlow()

    // Search State
    private val _searchFilter = MutableStateFlow(SearchFilterState())
    val searchFilter: StateFlow<SearchFilterState> = _searchFilter.asStateFlow()

    // Multi-selection State
    private val _selectedMediaIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedMediaIds: StateFlow<Set<Long>> = _selectedMediaIds.asStateFlow()

    // Private Locker Session State
    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()
    private var lastVaultActiveMillis = 0L

    // Compare Selection State
    private val _compareMediaIds = MutableStateFlow<List<Long>>(emptyList())
    val compareMediaIds: StateFlow<List<Long>> = _compareMediaIds.asStateFlow()

    // Pending Backup Status
    private val _backupStatusMessage = MutableStateFlow<String?>(null)
    val backupStatusMessage: StateFlow<String?> = _backupStatusMessage.asStateFlow()

    private var refreshJob: Job? = null
    private var indexingJob: Job? = null
    private var hasSyncedPermissionOnce = false

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    // Reactive Room flows (lazy/subscribed to keep cold startup ultra-lightweight)
    val virtualAlbums = dao.observeVirtualAlbums().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val albumMemberships = dao.observeAlbumMemberships().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val metadataOverrides = dao.observeMetadataOverrides().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val folderConfigs = dao.observeFolderConfigs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val pinnedCovers = dao.observePinnedCovers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val personGroups = dao.observePersonGroups().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val personMediaRefs = dao.observePersonMediaRefs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val smartCategories = dao.observeSmartCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val smartCategoryRefs = dao.observeSmartCategoryRefs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val memories = dao.observeMemories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val memoryMediaRefs = dao.observeMemoryMediaRefs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val vaultAlbums = dao.observeVaultAlbums().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val vaultItems = dao.observeVaultItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val backupRecords = dao.observeBackupRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val orgHistory = dao.observeOrgHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val searchHistory = dao.observeSearchHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val editorPresets = dao.observeEditorPresets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val creationRecords = dao.observeCreationRecords().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val documentClassifications = dao.observeDocumentClassifications().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val localModels = dao.observeLocalModels().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val modelDownloadProgress = modelManager.downloadProgress
    val indexingProgress = intelligenceEngine.progress

    // Merged media library (MediaStore + Zero-Permission Photo Picker imports + Room metadata overrides)
    val allMedia: StateFlow<List<MediaItem>> = combine(
        _rawMedia,
        _pickedSessionMedia,
        metadataOverrides
    ) { raw, picked, overrides ->
        val ovMap = overrides.associateBy { it.mediaId }
        val combined = (raw + picked).distinctBy { it.id }
        combined.map { item ->
            val ov = ovMap[item.id] ?: return@map item
            item.copy(
                isFavorite = item.isFavorite || ov.isFavorite,
                isHidden = ov.isHidden,
                isArchived = ov.isArchived,
                placeLabel = ov.manualPlaceLabel.ifBlank { item.placeLabel },
                latitude = ov.exifLatitude ?: item.latitude,
                longitude = ov.exifLongitude ?: item.longitude,
                motionVideoOffset = if (ov.motionVideoOffset > 0L) ov.motionVideoOffset else item.motionVideoOffset,
                motionVideoLength = if (ov.motionVideoLength > 0L) ov.motionVideoLength else item.motionVideoLength,
                mediaKind = if (ov.motionVideoOffset > 0L) MediaKind.MOTION_PHOTO else item.mediaKind,
                cameraMake = ov.cameraMake.ifBlank { item.cameraMake },
                cameraModel = ov.cameraModel.ifBlank { item.cameraModel },
                isCameraPhoto = ov.manualCameraFlag ?: item.isCameraPhoto,
                ocrText = ov.ocrText.ifBlank { item.ocrText },
                qrCodes = ov.qrCodes.ifBlank { item.qrCodes },
                userTags = ov.userTagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                userDescription = ov.userDescription,
                dateTakenMillis = ov.captureDateOverrideMillis ?: item.dateTakenMillis
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Ordinary visible gallery items (excludes private, trashed, hidden, archived when configured)
    val visibleMedia: StateFlow<List<MediaItem>> = combine(
        allMedia,
        folderConfigs,
        preferences
    ) { media, configs, prefs ->
        val hiddenBuckets = configs.filter { it.isHidden }.map { it.bucketId }.toSet()
        val excludedTimelineBuckets = configs.filter { it.excludeTimeline }.map { it.bucketId }.toSet()
        val filtered = media.filter { item ->
            !item.isTrashed &&
                (!prefs.hideHiddenFromGallery || (!item.isHidden && item.bucketId !in hiddenBuckets)) &&
                (!prefs.excludeArchivedFromRecent || !item.isArchived) &&
                item.bucketId !in excludedTimelineBuckets
        }
        sortMediaList(filtered, prefs.sortOrder)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // SECTION 1: Six Permanent Pinned Albums in exact required order
    val sixPinnedAlbums: StateFlow<List<AlbumCollection>> = combine(
        visibleMedia,
        allMedia,
        pinnedCovers,
        preferences
    ) { recent, all, covers, prefs ->
        val coverMap = covers.associate { it.pinnedKey to Uri.parse(it.coverUri) }
        val nonHiddenAll = all.filter { !it.isTrashed && (!prefs.hideHiddenFromGallery || !it.isHidden) }

        val cameraItems = nonHiddenAll.filter { it.isCameraPhoto && !it.isVideo }
        val videoItems = nonHiddenAll.filter { it.isVideo }
        val screenshotItems = nonHiddenAll.filter { it.isScreenshot }
        val favoriteItems = nonHiddenAll.filter { it.isFavorite }
        val motionItems = nonHiddenAll.filter { it.isMotionPhoto }

        listOf(
            AlbumCollection(
                id = "pinned_recent",
                title = "Recent",
                coverUri = coverMap["pinned_recent"] ?: recent.firstOrNull()?.uri,
                mediaCount = recent.size,
                totalSizeBytes = recent.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_RECENT,
                isPinned = true
            ),
            AlbumCollection(
                id = "pinned_camera",
                title = "Camera",
                coverUri = coverMap["pinned_camera"] ?: cameraItems.firstOrNull()?.uri,
                mediaCount = cameraItems.size,
                totalSizeBytes = cameraItems.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_CAMERA,
                isPinned = true
            ),
            AlbumCollection(
                id = "pinned_videos",
                title = "Videos",
                coverUri = coverMap["pinned_videos"] ?: videoItems.firstOrNull()?.uri,
                mediaCount = videoItems.size,
                totalSizeBytes = videoItems.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_VIDEOS,
                isPinned = true
            ),
            AlbumCollection(
                id = "pinned_screenshots",
                title = "Screenshots",
                coverUri = coverMap["pinned_screenshots"] ?: screenshotItems.firstOrNull()?.uri,
                mediaCount = screenshotItems.size,
                totalSizeBytes = screenshotItems.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_SCREENSHOTS,
                isPinned = true
            ),
            AlbumCollection(
                id = "pinned_favorites",
                title = "Favorites",
                coverUri = coverMap["pinned_favorites"] ?: favoriteItems.firstOrNull()?.uri,
                mediaCount = favoriteItems.size,
                totalSizeBytes = favoriteItems.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_FAVORITES,
                isPinned = true
            ),
            AlbumCollection(
                id = "pinned_motion",
                title = "Motion Photos",
                coverUri = coverMap["pinned_motion"] ?: motionItems.firstOrNull()?.uri,
                mediaCount = motionItems.size,
                totalSizeBytes = motionItems.sumOf { it.sizeBytes },
                kind = AlbumKind.PINNED_MOTION,
                isPinned = true
            )
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Extra user-pinned albums configured via Pin & Adjust
    val extraPinnedIds: StateFlow<List<String>> = preferences.map { prefs ->
        prefs.extraPinnedAlbumIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Creations Virtual Collection: explicit Room creation_records + Lumina-created outputs
    val creationsMedia: StateFlow<List<Pair<MediaItem, CreationType>>> = combine(
        allMedia,
        creationRecords
    ) { media, records ->
        val active = media.filter { !it.isTrashed && !it.isHidden }
        val byId = active.associateBy { it.id }
        val byUri = active.associateBy { it.uri.toString() }
        val byName = active.associateBy { it.displayName }

        val result = LinkedHashMap<Long, Pair<MediaItem, CreationType>>()
        for (rec in records) {
            val matched = rec.mediaId?.let { byId[it] }
                ?: byUri[rec.outputUri]
                ?: byName[rec.displayName]
            if (matched != null && matched.id !in result) {
                result[matched.id] = matched to CreationType.fromId(rec.creationType)
            }
        }
        // Also recognize existing Lumina Studio / Lumina Edited outputs automatically
        for (item in active) {
            if (item.id in result) continue
            val lowerPath = item.relativePath.lowercase()
            val lowerName = item.displayName.lowercase()
            val inferred: CreationType? = when {
                lowerName.contains("collage") -> CreationType.COLLAGE
                lowerName.contains("stitch") -> CreationType.STITCH
                lowerName.contains("contact_sheet") -> CreationType.CONTACT_SHEET
                lowerName.contains("frame_") && lowerPath.contains("lumina") -> CreationType.EXTRACTED_FRAME
                lowerPath.contains("lumina") && item.isGif -> CreationType.GIF
                lowerPath.contains("lumina") && item.isVideo -> CreationType.EDITED_VIDEO
                lowerPath.contains("lumina edited") || item.isEdited -> CreationType.EDITED_PHOTO
                lowerPath.contains("lumina studio") -> CreationType.OTHER
                else -> null
            }
            if (inferred != null) {
                result[item.id] = item to inferred
            }
        }
        result.values.sortedByDescending { it.first.effectiveDateMillis }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Offline Document Categories (all 18 categories, dynamically populated without empty clutter)
    val documentCategoriesWithMedia: StateFlow<Map<DocumentCategory, List<MediaItem>>> = combine(
        allMedia,
        documentClassifications
    ) { media, classifications ->
        val active = media.filter { !it.isTrashed && !it.isHidden && !it.isVideo }
        val classMap = classifications.associateBy { it.mediaId }
        val grouped = linkedMapOf<DocumentCategory, MutableList<MediaItem>>()

        for (item in active) {
            val stored = classMap[item.id]
            val category = if (stored != null) {
                DocumentCategory.fromId(stored.categoryId)
            } else {
                documentClassifier.classify(item)?.category
            }
            if (category != null) {
                grouped.getOrPut(category) { mutableListOf() }.add(item)
            }
        }
        grouped.mapValues { (_, list) -> list.sortedByDescending { it.effectiveDateMillis } }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // Legacy non-encrypted hidden items count (for safe one-time migration banner inside Private Album)
    val legacyHiddenMedia: StateFlow<List<MediaItem>> = allMedia.map { media ->
        media.filter { !it.isTrashed && it.isHidden }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Dynamic Private Album source-folder groupings (no encrypted files duplicated)
    val privateVaultFolders: StateFlow<List<Pair<String, List<PrivateVaultItemEntity>>>> = vaultItems.map { items ->
        items.groupBy { item ->
            item.originalBucketName.ifBlank {
                item.originalRelativePath.trimEnd('/').substringAfterLast('/', "Other")
            }.ifBlank { "Other" }
        }.toList().sortedByDescending { it.second.size }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // SECTION 2: More Albums (Map virtual album prominently first + dynamic physical folders + virtual/smart albums)
    val moreAlbums: StateFlow<List<AlbumCollection>> = combine(
        allMedia,
        folderConfigs,
        virtualAlbums,
        albumMemberships,
        preferences
    ) { media, configs, vAlbums, memberships, prefs ->
        val configMap = configs.associateBy { it.bucketId }
        val activeMedia = media.filter { !it.isTrashed && !it.isHidden }
        val geoMedia = activeMedia.filter { (it.latitude != null && it.longitude != null) || !it.placeLabel.isNullOrBlank() }

        val mapAlbum = AlbumCollection(
            id = "virtual_map",
            title = "Map",
            subtitle = if (geoMedia.isNotEmpty()) "${geoMedia.size} geotagged" else "Places & GPS",
            coverUri = geoMedia.firstOrNull()?.uri ?: activeMedia.firstOrNull()?.uri,
            mediaCount = geoMedia.size,
            kind = AlbumKind.MAP_VIRTUAL,
            isPinned = true
        )

        // Dynamic physical device folders discovered from MediaStore
        val physicalAlbums = activeMedia
            .groupBy { it.bucketId }
            .mapNotNull { (bucketId, items) ->
                val cfg = configMap[bucketId]
                if (cfg?.isHidden == true && prefs.hideHiddenFromGallery) return@mapNotNull null
                val sample = items.first()
                AlbumCollection(
                    id = "folder_$bucketId",
                    title = sample.bucketName.ifBlank { "Folder" },
                    subtitle = sample.relativePath.ifBlank { "Device folder" },
                    coverUri = cfg?.customCoverUri?.let { Uri.parse(it) } ?: sample.uri,
                    mediaCount = items.size,
                    totalSizeBytes = items.sumOf { it.sizeBytes },
                    kind = AlbumKind.PHYSICAL_FOLDER,
                    isPinned = cfg?.isPinned == true,
                    isHidden = cfg?.isHidden == true,
                    isExcludedTimeline = cfg?.excludeTimeline == true,
                    isExcludedSearch = cfg?.excludeSearch == true,
                    isExcludedMemories = cfg?.excludeMemories == true,
                    isExcludedIndexing = cfg?.excludeIndexing == true,
                    isExcludedBackup = cfg?.excludeBackup == true,
                    folderPath = sample.relativePath,
                    volumeName = sample.volumeName
                )
            }
            .sortedWith(compareByDescending<AlbumCollection> { it.isPinned }.thenByDescending { it.mediaCount })

        // User-created virtual & smart albums (never duplicate original media)
        val mediaById = activeMedia.associateBy { it.id }
        val memberMap = memberships.groupBy { it.albumId }
        val virtualList = vAlbums.filter { !it.isHidden || !prefs.hideHiddenFromGallery }.map { va ->
            val items = if (va.isSmartAlbum) {
                evaluateSmartAlbumRule(va.smartRuleJson, activeMedia)
            } else {
                memberMap[va.id].orEmpty().mapNotNull { mediaById[it.mediaId] }
            }
            AlbumCollection(
                id = "virtual_${va.id}",
                title = va.name,
                subtitle = if (va.isSmartAlbum) "Smart Album" else "Virtual Album",
                coverUri = va.coverUri?.let { Uri.parse(it) } ?: items.firstOrNull()?.uri,
                mediaCount = items.size,
                totalSizeBytes = items.sumOf { it.sizeBytes },
                kind = if (va.isSmartAlbum) AlbumKind.SMART_ALBUM else AlbumKind.VIRTUAL_ALBUM,
                isPinned = va.isPinned,
                isHidden = va.isHidden,
                isExcludedTimeline = va.excludeTimeline,
                isExcludedSearch = va.excludeSearch,
                isExcludedMemories = va.excludeMemories,
                isExcludedIndexing = va.excludeIndexing,
                isExcludedBackup = va.excludeBackup
            )
        }

        buildList {
            add(mapAlbum)
            addAll(virtualList)
            addAll(physicalAlbums)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // SECTION 4: Media Types (Motion Photos & GIFs required first, plus reliable detected collections)
    val mediaTypeCollections: StateFlow<List<AlbumCollection>> = combine(
        allMedia,
        preferences
    ) { media, prefs ->
        val active = media.filter { !it.isTrashed && !it.isHidden }
        val visibleKeys = prefs.visibleMediaTypesCsv.split(",").toSet()

        fun buildType(key: String, title: String, list: List<MediaItem>, alwaysShow: Boolean = false): AlbumCollection? {
            if (!alwaysShow && (key !in visibleKeys || list.isEmpty())) return null
            return AlbumCollection(
                id = "type_$key",
                title = title,
                coverUri = list.firstOrNull()?.uri,
                mediaCount = list.size,
                totalSizeBytes = list.sumOf { it.sizeBytes },
                kind = AlbumKind.MEDIA_TYPE
            )
        }

        listOfNotNull(
            buildType("MOTION_PHOTOS", "Motion Photos", active.filter { it.isMotionPhoto }, alwaysShow = true),
            buildType("GIFS", "GIFs", active.filter { it.isGif }, alwaysShow = true),
            buildType("PHOTOS", "Photos", active.filter { !it.isVideo }),
            buildType("VIDEOS", "Videos", active.filter { it.isVideo }),
            buildType("RAW", "RAW Photos", active.filter { it.isRaw }),
            buildType("PORTRAITS", "Portraits", active.filter { it.isPortrait }),
            buildType("PANORAMAS", "Panoramas", active.filter { it.isPanorama }),
            buildType("HDR", "HDR Photos", active.filter { it.isHdr || it.isUltraHdr }),
            buildType("SCREENSHOTS", "Screenshots", active.filter { it.isScreenshot }),
            buildType("SCREEN_RECORDINGS", "Screen Recordings", active.filter { it.isScreenRecording }),
            buildType("SLOW_MOTION", "Slow-Motion Videos", active.filter { it.isSlowMotion }),
            buildType("TIME_LAPSE", "Time-Lapse Videos", active.filter { it.isTimeLapse }),
            buildType("4K_VIDEOS", "4K Videos", active.filter { it.is4kVideo }),
            buildType("8K_VIDEOS", "8K Videos", active.filter { it.is8kVideo }),
            buildType("LONG_VIDEOS", "Long Videos (5m+)", active.filter { it.isLongVideo }),
            buildType("SHORT_VIDEOS", "Short Videos (<30s)", active.filter { it.isShortVideo }),
            buildType("HIGH_RES", "High-Resolution (12MP+)", active.filter { it.isHighResolution }),
            buildType("EDITED", "Edited Media", active.filter { it.isEdited }),
            buildType("TRANSPARENT", "Transparent Images", active.filter { it.hasTransparency })
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Map Location Clusters (coordinate-grid clustering + manual place labels; never fabricates names)
    val locationClusters: StateFlow<List<LocationCluster>> = allMedia.map { media ->
        val active = media.filter { !it.isTrashed && !it.isHidden }
        val geotagged = active.filter { (it.latitude != null && it.longitude != null) || !it.placeLabel.isNullOrBlank() }
        geotagged.groupBy { item ->
            if (!item.placeLabel.isNullOrBlank()) {
                "label:${item.placeLabel}"
            } else {
                val rLat = round((item.latitude ?: 0.0) * 10.0) / 10.0
                val rLon = round((item.longitude ?: 0.0) * 10.0) / 10.0
                "geo:$rLat,$rLon"
            }
        }.map { (key, list) ->
            val isManual = key.startsWith("label:")
            val lat = list.mapNotNull { it.latitude }.average().takeIf { !it.isNaN() } ?: 0.0
            val lon = list.mapNotNull { it.longitude }.average().takeIf { !it.isNaN() } ?: 0.0
            val label = if (isManual) key.removePrefix("label:") else "%.2f°, %.2f°".format(lat, lon)
            LocationCluster(
                id = key,
                label = label,
                centerLat = lat,
                centerLon = lon,
                items = list,
                photoCount = list.count { !it.isVideo },
                videoCount = list.count { it.isVideo },
                isManualLabel = isManual
            )
        }.sortedByDescending { it.items.size }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Storage Statistics (runs strictly off main thread on Dispatchers.IO and reactively tracks cleanupState)
    val storageStats: StateFlow<StorageStats> = combine(
        allMedia,
        trashedMedia,
        vaultItems,
        _cleanupState
    ) { media, trashed, _, cleanup ->
        val active = media.filter { !it.isTrashed }
        val photos = active.filter { !it.isVideo }
        val videos = active.filter { it.isVideo }
        val folderBreakdown = active.groupBy { it.bucketName.ifBlank { "Other" } }
            .mapValues { (_, list) -> list.sumOf { it.sizeBytes } }
            .toList()
            .sortedByDescending { it.second }
        val volumeBreakdown = active.groupBy { it.volumeName.ifBlank { "Internal Storage" } }
            .mapValues { (_, list) -> list.sumOf { it.sizeBytes } }
            .toList()
        val dbSize = runCatching { app.getDatabasePath("lumina_gallery.db")?.length() ?: 0L }.getOrDefault(0L)
        val cacheBytes = runCatching { mediaRepo.getAppCacheSizeBytes() }.getOrDefault(0L)
        val vaultBytes = runCatching { vaultEngine.totalVaultSizeBytes() }.getOrDefault(0L)
        StorageStats(
            totalCount = active.size,
            photoCount = photos.size,
            videoCount = videos.size,
            totalBytes = active.sumOf { it.sizeBytes },
            photoBytes = photos.sumOf { it.sizeBytes },
            videoBytes = videos.sumOf { it.sizeBytes },
            screenshotBytes = active.filter { it.isScreenshot }.sumOf { it.sizeBytes },
            motionPhotoBytes = active.filter { it.isMotionPhoto }.sumOf { it.sizeBytes },
            downloadBytes = active.filter { it.relativePath.contains("Download", ignoreCase = true) }.sumOf { it.sizeBytes },
            privateLockerBytes = vaultBytes,
            recentlyDeletedBytes = trashed.sumOf { it.sizeBytes },
            appCacheBytes = cacheBytes,
            localIndexBytes = dbSize,
            recoverableBytes = cleanup.totalRecoverableBytes + cacheBytes,
            folderBreakdown = folderBreakdown,
            volumeBreakdown = volumeBreakdown
        )
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StorageStats())

    val searchResults: StateFlow<List<MediaItem>> = combine(
        allMedia,
        searchFilter,
        folderConfigs,
        personGroups,
        personMediaRefs,
        smartCategories,
        smartCategoryRefs
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val media = args[0] as List<MediaItem>
        val filter = args[1] as SearchFilterState
        @Suppress("UNCHECKED_CAST")
        val configs = args[2] as List<FolderConfigEntity>
        @Suppress("UNCHECKED_CAST")
        val people = args[3] as List<PersonGroupEntity>
        @Suppress("UNCHECKED_CAST")
        val personRefs = args[4] as List<PersonMediaCrossRef>
        @Suppress("UNCHECKED_CAST")
        val categories = args[5] as List<SmartCategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val catRefs = args[6] as List<SmartCategoryMediaCrossRef>

        val excludedBuckets = configs.filter { it.excludeSearch || it.isHidden }.map { it.bucketId }.toSet()
        val eligible = media.filter { !it.isTrashed && !it.isHidden && it.bucketId !in excludedBuckets }

        applyUniversalSearch(eligible, filter, people, personRefs, categories, catRefs)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun updatePermissionState(granted: Boolean, partial: Boolean = false) {
        val prevGranted = _hasMediaPermission.value
        val prevPartial = _isPartialAccess.value
        _hasMediaPermission.value = granted
        _isPartialAccess.value = partial
        val shouldRefresh = (granted || partial) && (!hasSyncedPermissionOnce || !prevGranted || prevPartial != partial)
        hasSyncedPermissionOnce = true
        if (shouldRefresh) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _isLoadingMedia.value = true
            try {
                val ovMap = dao.getAllMetadataOverrides().associateBy { it.mediaId }
                val loaded = mediaRepo.loadAllMedia(ovMap, includeTrashed = false)
                val trashed = mediaRepo.loadAllMedia(ovMap, includeTrashed = true)
                _rawMedia.value = loaded
                _trashedMedia.value = trashed

                // Defer optional local ML Kit indexing until after initial gallery frame settles
                if (loaded.isNotEmpty()) {
                    launchBackgroundOrganization(loaded)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: SecurityException) {
                _hasMediaPermission.value = false
                showBanner("Media permission is required to scan device folders.")
            } catch (_: Exception) {
                showBanner("Unable to refresh device media right now.")
            } finally {
                _isLoadingMedia.value = false
            }
        }
    }

    fun importPickedMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            try {
                val imported = mediaRepo.createImportedMediaItems(uris)
                _pickedSessionMedia.value = (_pickedSessionMedia.value + imported).distinctBy { it.uri }
                showBanner("Added ${imported.size} selected item(s) to gallery view.")
                if (imported.isNotEmpty()) {
                    launchBackgroundOrganization((_rawMedia.value + _pickedSessionMedia.value).distinctBy { it.id })
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                showBanner("Unable to import selected media.")
            }
        }
    }

    private fun launchBackgroundOrganization(media: List<MediaItem>, forceRebuild: Boolean = false) {
        indexingJob?.cancel()
        indexingJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                if (!forceRebuild) delay(600L)
                val prefs = preferences.value
                val configs = dao.observeFolderConfigs().first()
                val excludedIndexing = configs.filter { it.excludeIndexing || it.isHidden }.map { it.bucketId }.toSet()
                val excludedMemories = configs.filter { it.excludeMemories || it.isHidden }.map { it.bucketId }.toSet()
                val groups = dao.getAllPersonGroups()
                val excludedPeopleIds = groups.filter { it.isExcludedFromMemories || it.isHidden }.map { it.id }.toSet()
                val refs = dao.observePersonMediaRefs().first()
                val excludedPersonMedia = refs.filter { it.groupId in excludedPeopleIds }.map { it.mediaId }.toSet()

                MemoriesGenerator.refreshAutomaticMemories(
                    database = app.database,
                    media = media,
                    excludedBuckets = excludedMemories,
                    excludedPersonMediaIds = excludedPersonMedia,
                    enabled = prefs.enableMemories
                )

                intelligenceEngine.runIncrementalIndexing(
                    media = media,
                    prefs = prefs,
                    excludedBucketIds = excludedIndexing,
                    forceRebuild = forceRebuild
                )
                runCleanupScanInternal(media)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Optional local intelligence must never crash the gallery process
            }
        }
    }

    fun rebuildLocalIndexes() {
        viewModelScope.launch {
            dao.resetAllDerivedIndexes()
            dao.clearAutoSmartCategoryRefs()
            showBanner("Rebuilding local face, category, OCR & duplicate indexes...")
            val current = (_rawMedia.value + _pickedSessionMedia.value).distinctBy { it.id }
            launchBackgroundOrganization(current, forceRebuild = true)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearSearchHistory()
        }
    }

    fun runCleanupScan() {
        viewModelScope.launch(Dispatchers.Default) {
            val snapshot = allMedia.value.ifEmpty { (_rawMedia.value + _pickedSessionMedia.value).distinctBy { it.id } }
            runCleanupScanInternal(snapshot)
        }
    }

    private suspend fun runCleanupScanInternal(sourceMedia: List<MediaItem> = allMedia.value) {
        _cleanupState.update { it.copy(isScanning = true) }
        try {
            val media = sourceMedia.filter { !it.isTrashed && !it.isHidden }
            val ovMap = dao.getAllMetadataOverrides().associateBy { it.mediaId }
            val protectFav = preferences.value.protectFavoritesFromCleanup
            val (exact, similar, blurry) = intelligenceEngine.computeCleanupSuggestions(media, ovMap, protectFav)
            val largeVids = media.filter { it.isVideo && it.sizeBytes >= 25L * 1024L * 1024L }.sortedByDescending { it.sizeBytes }
            val thirtyDaysAgo = System.currentTimeMillis() - 30L * 86_400_000L
            val oldShots = media.filter { it.isScreenshot && it.effectiveDateMillis < thirtyDaysAgo }
            val recBytes = exact.sumOf { it.recoverableBytes } + similar.sumOf { it.recoverableBytes }
            _cleanupState.value = CleanupAnalysisState(
                isScanning = false,
                exactDuplicates = exact,
                similarGroups = similar,
                blurryPhotos = blurry,
                largeVideos = largeVids,
                oldScreenshots = oldShots,
                totalRecoverableBytes = recBytes
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            _cleanupState.update { it.copy(isScanning = false) }
        }
    }

    // ---- Media Actions ----
    fun toggleFavorite(item: MediaItem) {
        viewModelScope.launch {
            val existing = dao.getMetadataOverride(item.id) ?: MediaMetadataOverrideEntity(mediaId = item.id)
            val nextFav = !item.isFavorite
            dao.upsertMetadataOverride(existing.copy(isFavorite = nextFav))
            dao.insertOrgHistory(
                OrgHistoryEntity(
                    actionType = "FAVORITE_TOGGLE",
                    summary = "${if (nextFav) "Favorited" else "Unfavorited"} ${item.displayName}",
                    payloadJson = JSONObject().put("mediaId", item.id).put("previous", item.isFavorite).toString()
                )
            )
        }
    }

    fun batchSetFavorite(ids: Set<Long>, favorite: Boolean) {
        viewModelScope.launch {
            ids.forEach { id ->
                val ex = dao.getMetadataOverride(id) ?: MediaMetadataOverrideEntity(mediaId = id)
                dao.upsertMetadataOverride(ex.copy(isFavorite = favorite))
            }
            clearSelection()
            showBanner("Updated favorites for ${ids.size} item(s).")
        }
    }

    fun toggleHiddenMedia(item: MediaItem, hide: Boolean) {
        viewModelScope.launch {
            val ex = dao.getMetadataOverride(item.id) ?: MediaMetadataOverrideEntity(mediaId = item.id)
            dao.upsertMetadataOverride(ex.copy(isHidden = hide))
            dao.insertOrgHistory(
                OrgHistoryEntity(
                    actionType = "HIDE_TOGGLE",
                    summary = "${if (hide) "Hid" else "Restored"} ${item.displayName}",
                    payloadJson = JSONObject().put("mediaId", item.id).put("previous", item.isHidden).toString()
                )
            )
        }
    }

    fun toggleArchiveMedia(item: MediaItem, archive: Boolean) {
        viewModelScope.launch {
            val ex = dao.getMetadataOverride(item.id) ?: MediaMetadataOverrideEntity(mediaId = item.id)
            dao.upsertMetadataOverride(ex.copy(isArchived = archive))
            dao.insertOrgHistory(
                OrgHistoryEntity(
                    actionType = "ARCHIVE_TOGGLE",
                    summary = "${if (archive) "Archived" else "Unarchived"} ${item.displayName}",
                    payloadJson = JSONObject().put("mediaId", item.id).put("previous", item.isArchived).toString()
                )
            )
        }
    }

    fun updateMediaMetadata(
        mediaId: Long,
        description: String? = null,
        tagsCsv: String? = null,
        placeLabel: String? = null,
        captureDateMillis: Long? = null,
        clearLocationLabel: Boolean = false
    ) {
        viewModelScope.launch {
            val ex = dao.getMetadataOverride(mediaId) ?: MediaMetadataOverrideEntity(mediaId = mediaId)
            dao.upsertMetadataOverride(
                ex.copy(
                    userDescription = description ?: ex.userDescription,
                    userTagsCsv = tagsCsv ?: ex.userTagsCsv,
                    manualPlaceLabel = if (clearLocationLabel) "" else (placeLabel ?: ex.manualPlaceLabel),
                    exifLatitude = if (clearLocationLabel) null else ex.exifLatitude,
                    exifLongitude = if (clearLocationLabel) null else ex.exifLongitude,
                    captureDateOverrideMillis = captureDateMillis ?: ex.captureDateOverrideMillis
                )
            )
            showBanner("Local catalog metadata saved.")
        }
    }

    // ---- Virtual Albums & Folder Management ----
    fun createVirtualAlbum(name: String, description: String = "", isSmart: Boolean = false, smartRule: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            dao.upsertVirtualAlbum(
                VirtualAlbumEntity(
                    name = name.trim(),
                    description = description.trim(),
                    isSmartAlbum = isSmart,
                    smartRuleJson = smartRule
                )
            )
            dao.insertOrgHistory(OrgHistoryEntity(actionType = "ALBUM_CREATE", summary = "Created album \"$name\"", canUndo = false))
            showBanner("Created album \"$name\".")
        }
    }

    fun addMediaToVirtualAlbum(albumId: Long, mediaIds: Set<Long>) {
        viewModelScope.launch {
            mediaIds.forEach { mid -> dao.addMediaToVirtualAlbum(AlbumMediaCrossRef(albumId, mid)) }
            clearSelection()
            showBanner("Added ${mediaIds.size} item(s) to album (no files duplicated).")
        }
    }

    fun deleteVirtualAlbum(albumId: Long) {
        viewModelScope.launch {
            dao.clearVirtualAlbum(albumId)
            dao.deleteVirtualAlbum(albumId)
            showBanner("Deleted virtual album (original media kept safely).")
        }
    }

    fun toggleFolderHidden(bucketId: String, hide: Boolean) {
        viewModelScope.launch {
            val current = folderConfigs.value.firstOrNull { it.bucketId == bucketId } ?: FolderConfigEntity(bucketId)
            dao.upsertFolderConfig(current.copy(isHidden = hide))
            showBanner(if (hide) "Folder hidden from Lumina gallery." else "Folder restored to gallery.")
        }
    }

    fun updateFolderConfig(config: FolderConfigEntity) {
        viewModelScope.launch { dao.upsertFolderConfig(config) }
    }

    fun setPinnedAlbumCover(pinnedKey: String, uri: Uri) {
        viewModelScope.launch {
            dao.upsertPinnedCover(PinnedCoverOverrideEntity(pinnedKey, uri.toString()))
            showBanner("Album cover updated.")
        }
    }

    // ---- Albums Pin & Adjust ----
    fun toggleExtraPinnedAlbum(albumId: String) {
        viewModelScope.launch {
            prefsRepo.update { prefs ->
                val current = prefs.extraPinnedAlbumIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                if (albumId in current) current.remove(albumId) else current.add(albumId)
                prefs.copy(extraPinnedAlbumIdsCsv = current.joinToString(","))
            }
        }
    }

    fun moveExtraPinnedAlbum(albumId: String, moveUp: Boolean) {
        viewModelScope.launch {
            prefsRepo.update { prefs ->
                val current = prefs.extraPinnedAlbumIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
                val idx = current.indexOf(albumId)
                if (idx >= 0) {
                    val target = if (moveUp) (idx - 1).coerceAtLeast(0) else (idx + 1).coerceAtMost(current.lastIndex)
                    if (target != idx) {
                        val moved = current.removeAt(idx)
                        current.add(target, moved)
                    }
                }
                prefs.copy(extraPinnedAlbumIdsCsv = current.joinToString(","))
            }
        }
    }

    fun toggleAlbumsSectionVisibility(sectionKey: String) {
        viewModelScope.launch {
            prefsRepo.update { prefs ->
                val hidden = prefs.hiddenAlbumsSectionsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                if (sectionKey in hidden) hidden.remove(sectionKey) else hidden.add(sectionKey)
                prefs.copy(hiddenAlbumsSectionsCsv = hidden.joinToString(","))
            }
        }
    }

    fun resetAlbumsLayout() {
        viewModelScope.launch {
            dao.clearPinnedCovers()
            prefsRepo.update {
                it.copy(
                    extraPinnedAlbumIdsCsv = "",
                    albumsSectionOrderCsv = "PINNED,MORE_ALBUMS,FEATURED,MEDIA_TYPES,MORE",
                    hiddenAlbumsSectionsCsv = ""
                )
            }
            showBanner("Albums layout reset to defaults.")
        }
    }

    // ---- Creations & Documents ----
    fun recordCreation(
        outputUri: Uri,
        displayName: String,
        mimeType: String,
        creationType: CreationType,
        sourceMediaIds: List<Long> = emptyList(),
        outputPath: String = ""
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val mediaId = runCatching { outputUri.lastPathSegment?.toLongOrNull() }.getOrNull()
            dao.upsertCreationRecord(
                CreationRecordEntity(
                    mediaId = mediaId,
                    outputUri = outputUri.toString(),
                    displayName = displayName,
                    mimeType = mimeType,
                    creationType = creationType.id,
                    sourceMediaIdsCsv = sourceMediaIds.joinToString(","),
                    outputPath = outputPath
                )
            )
        }
    }

    fun reclassifyDocument(mediaId: Long, category: DocumentCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertDocumentClassification(
                DocumentClassificationEntity(
                    mediaId = mediaId,
                    categoryId = category.id,
                    confidence = 1.0f,
                    sourceLevel = "USER",
                    isUserVerified = true,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            showBanner("Moved to ${category.label}.")
        }
    }

    // ---- Optional Local Model Manager ----
    fun seedLocalModelsIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            modelManager.ensureCatalogSeeded()
        }
    }

    fun downloadLocalModel(modelId: String) {
        val prefs = preferences.value
        val job = viewModelScope.launch(Dispatchers.IO) {
            val res = modelManager.downloadCuratedModel(
                modelId = modelId,
                offlineMode = prefs.offlineMode,
                wifiOnly = prefs.modelWifiOnly
            )
            res.onSuccess { showBanner(it) }
                .onFailure { showBanner(it.localizedMessage ?: "Download failed.") }
        }
        modelManager.registerJob(modelId, job)
    }

    fun pauseLocalModelDownload(modelId: String) {
        modelManager.pauseDownload(modelId)
        showBanner("Download paused.")
    }

    fun deleteLocalModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            modelManager.deleteModelFiles(modelId)
            prefsRepo.update { p ->
                p.copy(
                    activeTextModelId = if (p.activeTextModelId == modelId) "" else p.activeTextModelId,
                    activeVisionModelId = if (p.activeVisionModelId == modelId) "" else p.activeVisionModelId
                )
            }
            showBanner("Model removed from device storage.")
        }
    }

    fun importCustomLocalModel(uri: Uri, displayName: String, modelType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = modelManager.importCustomGguf(uri, displayName, modelType)
            res.onSuccess { showBanner("Imported ${it.name} (${formatFileSize(it.sizeBytes)}).") }
                .onFailure { showBanner(it.localizedMessage ?: "Could not import model file.") }
        }
    }

    fun testLocalModelCompatibility(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val summary = modelManager.testModelCompatibility(modelId)
            showBanner(summary)
        }
    }

    // ---- People & Pets ----
    fun renamePersonGroup(group: PersonGroupEntity, newName: String, nickname: String = group.nickname, isMe: Boolean = group.isMe) {
        viewModelScope.launch {
            dao.upsertPersonGroup(group.copy(name = newName.trim(), nickname = nickname.trim(), isMe = isMe))
        }
    }

    fun toggleHidePersonGroup(group: PersonGroupEntity) {
        viewModelScope.launch { dao.upsertPersonGroup(group.copy(isHidden = !group.isHidden)) }
    }

    fun mergePersonGroups(sourceId: Long, targetId: Long) {
        if (sourceId == targetId) return
        viewModelScope.launch {
            dao.reassignPersonMedia(sourceId, targetId)
            dao.deletePersonGroup(sourceId)
            showBanner("Merged person groups locally.")
        }
    }

    fun createCustomPersonGroup(name: String, isPet: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            dao.upsertPersonGroup(PersonGroupEntity(name = name.trim(), isPet = isPet))
            showBanner("Created ${if (isPet) "pet" else "person"} collection \"$name\".")
        }
    }

    fun eraseFaceData(isPet: Boolean) {
        viewModelScope.launch {
            dao.clearPersonRefsByType(isPet)
            dao.clearPersonGroupsByType(isPet)
            showBanner(if (isPet) "Erased all local pet grouping data." else "Erased all local facial representations & groups.")
        }
    }

    // ---- Smart Categories ----
    fun createCustomSmartCategory(name: String, groupName: String = "Custom") {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = "custom_${System.currentTimeMillis()}"
            dao.upsertSmartCategory(SmartCategoryEntity(id = id, name = name.trim(), groupName = groupName, isCustom = true))
            showBanner("Created custom category \"$name\".")
        }
    }

    fun assignMediaToCategory(categoryId: String, mediaId: Long) {
        viewModelScope.launch {
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef(categoryId, mediaId, 1f, isUserVerified = true))
        }
    }

    fun removeMediaFromCategory(categoryId: String, mediaId: Long) {
        viewModelScope.launch { dao.removeSmartCategoryRef(categoryId, mediaId) }
    }

    fun toggleSmartCategoryPin(cat: SmartCategoryEntity) {
        viewModelScope.launch { dao.upsertSmartCategory(cat.copy(isPinned = !cat.isPinned)) }
    }

    fun toggleSmartCategoryHide(cat: SmartCategoryEntity) {
        viewModelScope.launch { dao.upsertSmartCategory(cat.copy(isHidden = !cat.isHidden)) }
    }

    // ---- Memories ----
    fun renameMemory(memory: MemoryCollectionEntity, newTitle: String) {
        viewModelScope.launch { dao.upsertMemory(memory.copy(title = newTitle.trim())) }
    }

    fun hideMemory(memory: MemoryCollectionEntity) {
        viewModelScope.launch { dao.upsertMemory(memory.copy(isHidden = true)) }
    }

    fun deleteMemoryCollection(memoryId: String) {
        viewModelScope.launch {
            dao.clearMemoryMedia(memoryId)
            dao.deleteMemory(memoryId)
            showBanner("Memory removed (original photos untouched).")
        }
    }

    fun saveMemoryAsAlbum(memory: MemoryCollectionEntity, mediaIds: List<Long>) {
        viewModelScope.launch {
            val albumId = dao.upsertVirtualAlbum(VirtualAlbumEntity(name = memory.title, description = "Saved from Memories"))
            mediaIds.forEach { mid -> dao.addMediaToVirtualAlbum(AlbumMediaCrossRef(albumId, mid)) }
            showBanner("Saved \"${memory.title}\" as a virtual album.")
        }
    }

    // ---- Private Locker ----
    fun unlockVault() {
        _isVaultUnlocked.value = true
        lastVaultActiveMillis = System.currentTimeMillis()
        viewModelScope.launch {
            prefsRepo.update { it.copy(vaultFailedAttempts = 0, vaultLockoutUntilMillis = 0L) }
        }
    }

    fun lockVault() {
        _isVaultUnlocked.value = false
        vaultEngine.wipeSessionTempFiles()
    }

    fun onAppBackgrounded() {
        if (preferences.value.vaultLockOnBackground && _isVaultUnlocked.value) {
            lockVault()
        }
    }

    fun checkVaultTimeout() {
        if (!_isVaultUnlocked.value) return
        val timeoutMs = preferences.value.vaultAutoLockSeconds * 1000L
        if (timeoutMs > 0 && System.currentTimeMillis() - lastVaultActiveMillis > timeoutMs) {
            lockVault()
        }
    }

    fun verifyAppVaultCredential(input: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val prefs = preferences.value
            val now = System.currentTimeMillis()
            if (prefs.vaultLockoutUntilMillis > now) {
                val secs = ((prefs.vaultLockoutUntilMillis - now) / 1000L).coerceAtLeast(1)
                onResult(false, "Too many attempts. Try again in ${secs}s.")
                return@launch
            }
            val ok = vaultEngine.verifyCredential(input, prefs.vaultCredentialHash, prefs.vaultCredentialSalt)
            if (ok) {
                unlockVault()
                onResult(true, "Unlocked")
            } else {
                val fails = prefs.vaultFailedAttempts + 1
                val lockout = if (fails >= 5) now + (30_000L * (fails - 4)) else 0L
                prefsRepo.update { it.copy(vaultFailedAttempts = fails, vaultLockoutUntilMillis = lockout) }
                onResult(false, if (lockout > 0) "Rate limited for ${(lockout - now) / 1000}s." else "Incorrect credential ($fails/5).")
            }
        }
    }

    fun setupAppVaultCredential(type: String, secret: String) {
        viewModelScope.launch {
            val (hash, salt) = vaultEngine.hashCredential(secret)
            prefsRepo.update {
                it.copy(
                    vaultCredentialType = type,
                    vaultCredentialHash = hash,
                    vaultCredentialSalt = salt,
                    vaultFailedAttempts = 0,
                    vaultLockoutUntilMillis = 0L
                )
            }
            unlockVault()
            showBanner("Private Locker $type configured and hashed locally.")
        }
    }

    fun importToPrivateLocker(item: MediaItem, vaultAlbumId: Long? = null, onEncryptedReadyForRemoval: (Uri) -> Unit) {
        viewModelScope.launch {
            val res = vaultEngine.encryptAndImportItem(item, vaultAlbumId)
            if (res.success) {
                showBanner("Encrypted copy verified in Private Locker. Confirm removal of public original.")
                onEncryptedReadyForRemoval(item.uri)
            } else {
                showBanner(res.message)
            }
        }
    }

    fun createVaultAlbum(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { dao.upsertVaultAlbum(PrivateVaultAlbumEntity(name = name.trim())) }
    }

    fun moveOutFromVault(item: PrivateVaultItemEntity) {
        viewModelScope.launch {
            val restoredUri = vaultEngine.moveOutToGallery(item, mediaRepo)
            if (restoredUri != null) {
                refreshLibrary()
                showBanner("Restored ${item.originalName} back to gallery.")
            } else {
                showBanner("Failed to export item from Private Locker.")
            }
        }
    }

    fun deleteVaultItem(item: PrivateVaultItemEntity) {
        viewModelScope.launch {
            vaultEngine.secureDeleteVaultItem(item)
            showBanner("Deleted item from Private Album.")
        }
    }

    fun toggleVaultItemFavorite(item: PrivateVaultItemEntity) {
        viewModelScope.launch {
            vaultEngine.setItemFavorite(item.id, !item.isFavorite)
        }
    }

    fun unhideLegacyItemsToGallery(items: List<MediaItem>) {
        viewModelScope.launch {
            items.forEach { item ->
                val ex = dao.getMetadataOverride(item.id) ?: MediaMetadataOverrideEntity(mediaId = item.id)
                dao.upsertMetadataOverride(ex.copy(isHidden = false))
            }
            showBanner("Restored ${items.size} legacy hidden item(s) to gallery.")
        }
    }

    // ---- Backup & Restore ----
    fun runLocalBackupNow() {
        viewModelScope.launch {
            val treeStr = preferences.value.localBackupTreeUri
            if (treeStr.isBlank()) {
                _backupStatusMessage.value = "Choose a local or external SD/USB folder first."
                return@launch
            }
            _backupStatusMessage.value = "Backing up ordinary media locally..."
            val res = externalEngine.runLocalSafBackup(Uri.parse(treeStr), visibleMedia.value)
            _backupStatusMessage.value = res.statusMessage
        }
    }

    fun restoreLocalBackupNow(conflictPolicy: String = "SKIP") {
        viewModelScope.launch {
            val treeStr = preferences.value.localBackupTreeUri
            if (treeStr.isBlank()) {
                _backupStatusMessage.value = "Select your backup folder first."
                return@launch
            }
            _backupStatusMessage.value = "Restoring media from local backup..."
            val msg = externalEngine.restoreFromLocalSafBackup(Uri.parse(treeStr), mediaRepo, conflictPolicy)
            _backupStatusMessage.value = msg
            refreshLibrary()
        }
    }

    fun runGoogleDriveBackupNow() {
        viewModelScope.launch {
            _backupStatusMessage.value = "Starting direct Google Drive backup..."
            val res = externalEngine.runGoogleDriveBackup(preferences.value, visibleMedia.value)
            _backupStatusMessage.value = res.statusMessage
        }
    }

    fun disconnectGoogleDrive() {
        viewModelScope.launch {
            prefsRepo.update {
                it.copy(driveBackupEnabled = false, driveAccountEmail = "", driveAccessToken = "", driveAutoBackup = false)
            }
            _backupStatusMessage.value = "Google Drive disconnected. Existing cloud backups were retained."
        }
    }

    // ---- Undo Organization History ----
    fun undoOrgHistory(entry: OrgHistoryEntity) {
        if (!entry.canUndo || entry.isUndone) return
        viewModelScope.launch {
            runCatching {
                val obj = JSONObject(entry.payloadJson)
                val mediaId = obj.getLong("mediaId")
                val prev = obj.getBoolean("previous")
                val ex = dao.getMetadataOverride(mediaId) ?: MediaMetadataOverrideEntity(mediaId = mediaId)
                when (entry.actionType) {
                    "FAVORITE_TOGGLE" -> dao.upsertMetadataOverride(ex.copy(isFavorite = prev))
                    "HIDE_TOGGLE" -> dao.upsertMetadataOverride(ex.copy(isHidden = prev))
                    "ARCHIVE_TOGGLE" -> dao.upsertMetadataOverride(ex.copy(isArchived = prev))
                }
                dao.updateOrgHistory(entry.copy(isUndone = true))
                showBanner("Undid: ${entry.summary}")
            }
        }
    }

    // ---- Search & Selection & Preferences ----
    fun updateSearchFilter(transform: (SearchFilterState) -> SearchFilterState) {
        val next = transform(_searchFilter.value)
        _searchFilter.value = next
        if (next.query.trim().length >= 2) {
            viewModelScope.launch { dao.upsertSearchHistory(SearchHistoryEntity(next.query.trim())) }
        }
    }

    fun toggleSelection(mediaId: Long) {
        _selectedMediaIds.update { cur -> if (mediaId in cur) cur - mediaId else cur + mediaId }
    }

    fun clearSelection() {
        _selectedMediaIds.value = emptySet()
    }

    fun setCompareItems(ids: List<Long>) {
        _compareMediaIds.value = ids.take(4)
    }

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { prefsRepo.update(transform) }
    }

    fun clearSafeCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = mediaRepo.clearSafeAppCache()
            showBanner("Cleared ${formatFileSize(freed)} of safe temporary cache. Originals untouched.")
        }
    }

    fun showBanner(msg: String) {
        _statusBanner.value = msg
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    // ---- Helpers ----
    fun resolveAlbumMedia(albumId: String): List<MediaItem> {
        val active = allMedia.value.filter { !it.isTrashed }
        return when {
            albumId == "pinned_recent" -> visibleMedia.value
            albumId == "pinned_camera" -> active.filter { !it.isHidden && it.isCameraPhoto && !it.isVideo }
            albumId == "pinned_videos" -> active.filter { !it.isHidden && it.isVideo }
            albumId == "pinned_screenshots" -> active.filter { !it.isHidden && it.isScreenshot }
            albumId == "pinned_favorites" -> active.filter { !it.isHidden && it.isFavorite }
            albumId == "pinned_motion" -> active.filter { !it.isHidden && it.isMotionPhoto }
            albumId.startsWith("folder_") -> {
                val bId = albumId.removePrefix("folder_")
                active.filter { it.bucketId == bId }
            }
            albumId.startsWith("virtual_") -> {
                val vId = albumId.removePrefix("virtual_").toLongOrNull() ?: return emptyList()
                val va = virtualAlbums.value.firstOrNull { it.id == vId } ?: return emptyList()
                if (va.isSmartAlbum) evaluateSmartAlbumRule(va.smartRuleJson, active.filter { !it.isHidden })
                else {
                    val memberIds = albumMemberships.value.filter { it.albumId == vId }.map { it.mediaId }.toSet()
                    active.filter { it.id in memberIds }
                }
            }
            albumId.startsWith("type_") -> {
                val key = albumId.removePrefix("type_")
                val clean = active.filter { !it.isHidden }
                when (key) {
                    "MOTION_PHOTOS" -> clean.filter { it.isMotionPhoto }
                    "GIFS" -> clean.filter { it.isGif }
                    "PHOTOS" -> clean.filter { !it.isVideo }
                    "VIDEOS" -> clean.filter { it.isVideo }
                    "RAW" -> clean.filter { it.isRaw }
                    "PORTRAITS" -> clean.filter { it.isPortrait }
                    "PANORAMAS" -> clean.filter { it.isPanorama }
                    "HDR" -> clean.filter { it.isHdr || it.isUltraHdr }
                    "SCREENSHOTS" -> clean.filter { it.isScreenshot }
                    "SCREEN_RECORDINGS" -> clean.filter { it.isScreenRecording }
                    "SLOW_MOTION" -> clean.filter { it.isSlowMotion }
                    "TIME_LAPSE" -> clean.filter { it.isTimeLapse }
                    "4K_VIDEOS" -> clean.filter { it.is4kVideo }
                    "8K_VIDEOS" -> clean.filter { it.is8kVideo }
                    "LONG_VIDEOS" -> clean.filter { it.isLongVideo }
                    "SHORT_VIDEOS" -> clean.filter { it.isShortVideo }
                    "HIGH_RES" -> clean.filter { it.isHighResolution }
                    "EDITED" -> clean.filter { it.isEdited }
                    "TRANSPARENT" -> clean.filter { it.hasTransparency }
                    else -> emptyList()
                }
            }
            albumId.startsWith("person_") -> {
                val gId = albumId.removePrefix("person_").toLongOrNull() ?: return emptyList()
                val ids = personMediaRefs.value.filter { it.groupId == gId }.map { it.mediaId }.toSet()
                active.filter { it.id in ids }
            }
            albumId.startsWith("category_") -> {
                val cId = albumId.removePrefix("category_")
                val ids = smartCategoryRefs.value.filter { it.categoryId == cId }.map { it.mediaId }.toSet()
                active.filter { it.id in ids }
            }
            albumId == "archive" -> active.filter { it.isArchived }
            albumId.startsWith("year_") -> {
                val yr = albumId.removePrefix("year_").toIntOrNull() ?: return emptyList()
                visibleMedia.value.filter {
                    Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }.get(Calendar.YEAR) == yr
                }
            }
            albumId.startsWith("month_") -> {
                val parts = albumId.removePrefix("month_").split("_")
                val yr = parts.getOrNull(0)?.toIntOrNull() ?: return emptyList()
                val mo = parts.getOrNull(1)?.toIntOrNull() ?: return emptyList()
                visibleMedia.value.filter {
                    val c = Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }
                    c.get(Calendar.YEAR) == yr && c.get(Calendar.MONTH) == mo
                }
            }
            else -> emptyList()
        }
    }

    private fun evaluateSmartAlbumRule(rule: String, items: List<MediaItem>): List<MediaItem> {
        return when (rule) {
            "FAVORITE_VIDEOS" -> items.filter { it.isFavorite && it.isVideo }
            "RECENT_SCREENSHOTS_30D" -> {
                val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
                items.filter { it.isScreenshot && it.effectiveDateMillis >= cutoff }
            }
            "LONG_VIDEOS_10M" -> items.filter { it.isVideo && it.durationMillis >= 10 * 60 * 1000L }
            "ALL_MOTION_PHOTOS" -> items.filter { it.isMotionPhoto }
            "CAMERA_THIS_YEAR" -> {
                val yr = Calendar.getInstance().get(Calendar.YEAR)
                items.filter {
                    it.isCameraPhoto && Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }.get(Calendar.YEAR) == yr
                }
            }
            else -> items.filter { it.isFavorite }
        }
    }

    private fun sortMediaList(list: List<MediaItem>, order: SortOrder): List<MediaItem> {
        return when (order) {
            SortOrder.DATE_TAKEN_DESC -> list.sortedByDescending { it.effectiveDateMillis }
            SortOrder.DATE_TAKEN_ASC -> list.sortedBy { it.effectiveDateMillis }
            SortOrder.DATE_ADDED_DESC -> list.sortedByDescending { it.dateAddedMillis }
            SortOrder.DATE_MODIFIED_DESC -> list.sortedByDescending { it.dateModifiedMillis }
            SortOrder.SIZE_DESC -> list.sortedByDescending { it.sizeBytes }
            SortOrder.NAME_ASC -> list.sortedBy { it.displayName.lowercase() }
        }
    }

    private fun applyUniversalSearch(
        items: List<MediaItem>,
        f: SearchFilterState,
        people: List<PersonGroupEntity>,
        personRefs: List<PersonMediaCrossRef>,
        categories: List<SmartCategoryEntity>,
        catRefs: List<SmartCategoryMediaCrossRef>
    ): List<MediaItem> {
        var result = items
        val q = f.query.trim().lowercase()

        // Explicit structured filters
        if (f.favoritesOnly) result = result.filter { it.isFavorite }
        if (f.motionOnly) result = result.filter { it.isMotionPhoto }
        if (f.gifOnly) result = result.filter { it.isGif }
        if (f.hasOcrTextOnly) result = result.filter { it.ocrText.isNotBlank() }
        if (f.hasQrCodeOnly) result = result.filter { it.qrCodes.isNotBlank() }
        if (f.mediaKindFilter != null) result = result.filter { it.mediaKind == f.mediaKindFilter }
        if (f.bucketId != null) result = result.filter { it.bucketId == f.bucketId }
        if (f.minSizeMb > 0) result = result.filter { it.sizeBytes >= f.minSizeMb * 1024L * 1024L }
        if (f.minDurationSec > 0) result = result.filter { it.isVideo && it.durationMillis >= f.minDurationSec * 1000L }
        if (f.yearFilter != null) {
            result = result.filter {
                Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }.get(Calendar.YEAR) == f.yearFilter
            }
        }
        if (f.monthFilter != null) {
            result = result.filter {
                Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }.get(Calendar.MONTH) == f.monthFilter
            }
        }
        if (f.placeQuery.isNotBlank()) {
            val pq = f.placeQuery.lowercase()
            result = result.filter { (it.placeLabel ?: "").lowercase().contains(pq) }
        }
        if (f.cameraQuery.isNotBlank()) {
            val cq = f.cameraQuery.lowercase()
            result = result.filter {
                (it.cameraMake ?: "").lowercase().contains(cq) || (it.cameraModel ?: "").lowercase().contains(cq)
            }
        }
        if (f.personGroupId != null) {
            val ids = personRefs.filter { it.groupId == f.personGroupId }.map { it.mediaId }.toSet()
            result = result.filter { it.id in ids }
        }
        if (f.categoryId != null) {
            val ids = catRefs.filter { it.categoryId == f.categoryId }.map { it.mediaId }.toSet()
            result = result.filter { it.id in ids }
        }

        if (q.isBlank()) return result

        // Local deterministic natural-language & keyword matching (zero cloud LLM)
        val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        val monthFormat = SimpleDateFormat("MMMM", Locale.US)

        // Precompute people & category maps for matching
        val mediaToPeople = personRefs.groupBy { it.mediaId }.mapValues { (_, refs) ->
            refs.mapNotNull { r -> people.firstOrNull { it.id == r.groupId } }
                .flatMap { listOf(it.name.lowercase(), it.nickname.lowercase()) }
                .filter { it.isNotBlank() }
        }
        val mediaToCats = catRefs.groupBy { it.mediaId }.mapValues { (_, refs) ->
            refs.mapNotNull { r -> categories.firstOrNull { it.id == r.categoryId }?.name?.lowercase() }
        }

        return result.filter { item ->
            val cal = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
            val yrStr = cal.get(Calendar.YEAR).toString()
            val moStr = monthFormat.format(Date(item.effectiveDateMillis)).lowercase()
            val haystack = buildString {
                append(item.displayName.lowercase()).append(' ')
                append(item.bucketName.lowercase()).append(' ')
                append(item.relativePath.lowercase()).append(' ')
                append(item.placeLabel?.lowercase().orEmpty()).append(' ')
                append(item.cameraMake?.lowercase().orEmpty()).append(' ')
                append(item.cameraModel?.lowercase().orEmpty()).append(' ')
                append(item.ocrText.lowercase()).append(' ')
                append(item.qrCodes.lowercase()).append(' ')
                append(item.userDescription.lowercase()).append(' ')
                append(item.userTags.joinToString(" ").lowercase()).append(' ')
                append(yrStr).append(' ').append(moStr).append(' ')
                if (item.isVideo) append("video videos movie ")
                if (!item.isVideo) append("photo photos image picture ")
                if (item.isFavorite) append("favorite favorites starred ")
                if (item.isScreenshot) append("screenshot screenshots ")
                if (item.isMotionPhoto) append("motion live ")
                if (item.isGif) append("gif animated ")
                if (item.isRaw) append("raw dng ")
                mediaToPeople[item.id]?.forEach { append(it).append(' ') }
                mediaToCats[item.id]?.forEach { append(it).append(' ') }
            }
            tokens.all { tok ->
                if (tok in setOf("from", "in", "at", "the", "of", "with", "taken", "containing")) true
                else haystack.contains(tok)
            }
        }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
