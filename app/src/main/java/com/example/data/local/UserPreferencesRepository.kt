package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.GridLayoutStyle
import com.example.data.model.GridSpacingMode
import com.example.data.model.SortOrder
import com.example.data.model.ThemePreference
import com.example.data.model.TimelineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.luminaDataStore: DataStore<Preferences> by preferencesDataStore(name = "lumina_prefs")

data class UserPreferences(
    // Appearance
    val themePreference: ThemePreference = ThemePreference.DARK,
    val dynamicColors: Boolean = false,
    val photosGridColumns: Int = 4,
    val albumsGridColumns: Int = 3,
    val favoritesGridColumns: Int = 3,
    val searchGridColumns: Int = 3,
    val peopleGridColumns: Int = 3,
    val vaultGridColumns: Int = 3,
    val gridLayoutStyle: GridLayoutStyle = GridLayoutStyle.SQUARE,
    val gridSpacingMode: GridSpacingMode = GridSpacingMode.COMPACT,
    val showDateHeadings: Boolean = true,
    val showVideoDurationBadge: Boolean = true,
    val showFavoriteBadge: Boolean = true,
    val showMotionPhotoBadge: Boolean = true,
    val showFilenames: Boolean = false,
    val timelineMode: TimelineMode = TimelineMode.DAYS,
    val sortOrder: SortOrder = SortOrder.DATE_TAKEN_DESC,
    val enableAnimations: Boolean = true,
    val excludeArchivedFromRecent: Boolean = true,
    val hideHiddenFromGallery: Boolean = true,

    // Playback
    val gifAutoplay: Boolean = true,
    val motionPhotoAutoplay: Boolean = false,
    val videoAutoplay: Boolean = true,
    val defaultVideoSpeed: Float = 1.0f,
    val loopVideos: Boolean = false,
    val muteVideosByDefault: Boolean = false,

    // Local Organization
    val enableFaceGrouping: Boolean = true,
    val enablePetGrouping: Boolean = true,
    val enableSmartCategories: Boolean = true,
    val enableOcr: Boolean = true,
    val enableLocationOrganization: Boolean = true,
    val enableMemories: Boolean = true,
    val enableSimilarDetection: Boolean = true,
    val enableBackgroundIndexing: Boolean = true,
    val visibleMediaTypesCsv: String = "MOTION_PHOTOS,GIFS,PHOTOS,VIDEOS,RAW,PORTRAITS,PANORAMAS,HDR,SCREENSHOTS,SCREEN_RECORDINGS,4K_VIDEOS,EDITED,HIGH_RES,TRANSPARENT",

    // Private Locker & Security
    val vaultUseBiometrics: Boolean = true,
    val vaultCredentialType: String = "NONE", // NONE, PIN, PASSWORD, PATTERN
    val vaultCredentialHash: String = "",
    val vaultCredentialSalt: String = "",
    val vaultAutoLockSeconds: Int = 60,
    val vaultLockOnBackground: Boolean = true,
    val vaultScreenshotProtection: Boolean = true,
    val vaultFailedAttempts: Int = 0,
    val vaultLockoutUntilMillis: Long = 0L,
    val hiddenAlbumsRequireAuth: Boolean = false,

    // Privacy & Offline
    val offlineMode: Boolean = false,
    val allowOnlineMapTiles: Boolean = false,
    val confirmBulkDelete: Boolean = true,
    val protectFavoritesFromCleanup: Boolean = true,
    val requireAuthForPermanentDelete: Boolean = false,
    val appTrashRetentionDays: Int = 30,

    // Backup & Restore (All Cloud Disabled by Default)
    val driveBackupEnabled: Boolean = false,
    val driveAccountEmail: String = "",
    val driveAccessToken: String = "",
    val driveFolderName: String = "Lumina Gallery Backup",
    val driveWifiOnly: Boolean = true,
    val driveChargingOnly: Boolean = false,
    val driveAutoBackup: Boolean = false,
    val driveSelectedFoldersCsv: String = "ALL_ORDINARY",
    val localBackupTreeUri: String = "",
    val lastBackupTimestampMillis: Long = 0L,

    // Editor Defaults
    val editorDefaultFormat: String = "JPEG", // JPEG, PNG, WEBP
    val editorDefaultQuality: Int = 92,
    val editorPreserveMetadata: Boolean = true,
    val editorStripGpsOnExport: Boolean = false,
    val editorPreserveOriginal: Boolean = true,
    val editorSaveFolder: String = "Pictures/Lumina Edited"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val DYNAMIC_COLORS = booleanPreferencesKey("dynamic_colors")
        val PHOTOS_COLS = intPreferencesKey("photos_grid_cols")
        val ALBUMS_COLS = intPreferencesKey("albums_grid_cols")
        val FAVORITES_COLS = intPreferencesKey("favorites_grid_cols")
        val SEARCH_COLS = intPreferencesKey("search_grid_cols")
        val PEOPLE_COLS = intPreferencesKey("people_grid_cols")
        val VAULT_COLS = intPreferencesKey("vault_grid_cols")
        val GRID_STYLE = stringPreferencesKey("grid_layout_style")
        val GRID_SPACING = stringPreferencesKey("grid_spacing_mode")
        val SHOW_DATE_HEADINGS = booleanPreferencesKey("show_date_headings")
        val SHOW_DURATION = booleanPreferencesKey("show_duration_badge")
        val SHOW_FAV = booleanPreferencesKey("show_fav_badge")
        val SHOW_MOTION = booleanPreferencesKey("show_motion_badge")
        val SHOW_FILENAMES = booleanPreferencesKey("show_filenames")
        val TIMELINE_MODE = stringPreferencesKey("timeline_mode")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val ENABLE_ANIMATIONS = booleanPreferencesKey("enable_animations")
        val EXCLUDE_ARCHIVED = booleanPreferencesKey("exclude_archived")
        val HIDE_HIDDEN = booleanPreferencesKey("hide_hidden")

        val GIF_AUTOPLAY = booleanPreferencesKey("gif_autoplay")
        val MOTION_AUTOPLAY = booleanPreferencesKey("motion_autoplay")
        val VIDEO_AUTOPLAY = booleanPreferencesKey("video_autoplay")
        val VIDEO_SPEED = floatPreferencesKey("default_video_speed")
        val LOOP_VIDEOS = booleanPreferencesKey("loop_videos")
        val MUTE_VIDEOS = booleanPreferencesKey("mute_videos")

        val FACE_GROUPING = booleanPreferencesKey("enable_face_grouping")
        val PET_GROUPING = booleanPreferencesKey("enable_pet_grouping")
        val SMART_CATEGORIES = booleanPreferencesKey("enable_smart_categories")
        val OCR_ENABLED = booleanPreferencesKey("enable_ocr")
        val LOCATION_ORG = booleanPreferencesKey("enable_location_org")
        val MEMORIES_ENABLED = booleanPreferencesKey("enable_memories")
        val SIMILAR_ENABLED = booleanPreferencesKey("enable_similar")
        val BG_INDEXING = booleanPreferencesKey("enable_bg_indexing")
        val VISIBLE_MEDIA_TYPES = stringPreferencesKey("visible_media_types")

        val VAULT_BIOMETRICS = booleanPreferencesKey("vault_biometrics")
        val VAULT_CRED_TYPE = stringPreferencesKey("vault_cred_type")
        val VAULT_CRED_HASH = stringPreferencesKey("vault_cred_hash")
        val VAULT_CRED_SALT = stringPreferencesKey("vault_cred_salt")
        val VAULT_AUTOLOCK_SEC = intPreferencesKey("vault_autolock_sec")
        val VAULT_LOCK_BG = booleanPreferencesKey("vault_lock_bg")
        val VAULT_FLAG_SECURE = booleanPreferencesKey("vault_flag_secure")
        val VAULT_FAILED_ATTEMPTS = intPreferencesKey("vault_failed_attempts")
        val VAULT_LOCKOUT_UNTIL = longPreferencesKey("vault_lockout_until")
        val HIDDEN_REQUIRE_AUTH = booleanPreferencesKey("hidden_require_auth")

        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val ONLINE_MAP_TILES = booleanPreferencesKey("online_map_tiles")
        val CONFIRM_BULK_DELETE = booleanPreferencesKey("confirm_bulk_delete")
        val PROTECT_FAV_CLEANUP = booleanPreferencesKey("protect_fav_cleanup")
        val AUTH_PERM_DELETE = booleanPreferencesKey("auth_perm_delete")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")

        val DRIVE_ENABLED = booleanPreferencesKey("drive_enabled")
        val DRIVE_EMAIL = stringPreferencesKey("drive_email")
        val DRIVE_TOKEN = stringPreferencesKey("drive_token")
        val DRIVE_FOLDER = stringPreferencesKey("drive_folder")
        val DRIVE_WIFI_ONLY = booleanPreferencesKey("drive_wifi_only")
        val DRIVE_CHARGING_ONLY = booleanPreferencesKey("drive_charging_only")
        val DRIVE_AUTO_BACKUP = booleanPreferencesKey("drive_auto_backup")
        val DRIVE_SELECTED_FOLDERS = stringPreferencesKey("drive_selected_folders")
        val LOCAL_BACKUP_TREE_URI = stringPreferencesKey("local_backup_tree_uri")
        val LAST_BACKUP_TS = longPreferencesKey("last_backup_ts")

        val EDITOR_FORMAT = stringPreferencesKey("editor_format")
        val EDITOR_QUALITY = intPreferencesKey("editor_quality")
        val EDITOR_PRESERVE_META = booleanPreferencesKey("editor_preserve_meta")
        val EDITOR_STRIP_GPS = booleanPreferencesKey("editor_strip_gps")
        val EDITOR_PRESERVE_ORIG = booleanPreferencesKey("editor_preserve_orig")
        val EDITOR_SAVE_FOLDER = stringPreferencesKey("editor_save_folder")
    }

    val preferencesFlow: Flow<UserPreferences> = context.luminaDataStore.data.map { p ->
        UserPreferences(
            themePreference = runCatching { ThemePreference.valueOf(p[Keys.THEME] ?: "DARK") }.getOrDefault(ThemePreference.DARK),
            dynamicColors = p[Keys.DYNAMIC_COLORS] ?: false,
            photosGridColumns = (p[Keys.PHOTOS_COLS] ?: 4).coerceIn(1, 8),
            albumsGridColumns = (p[Keys.ALBUMS_COLS] ?: 3).coerceIn(1, 8),
            favoritesGridColumns = (p[Keys.FAVORITES_COLS] ?: 3).coerceIn(1, 8),
            searchGridColumns = (p[Keys.SEARCH_COLS] ?: 3).coerceIn(1, 8),
            peopleGridColumns = (p[Keys.PEOPLE_COLS] ?: 3).coerceIn(1, 8),
            vaultGridColumns = (p[Keys.VAULT_COLS] ?: 3).coerceIn(1, 8),
            gridLayoutStyle = runCatching { GridLayoutStyle.valueOf(p[Keys.GRID_STYLE] ?: "SQUARE") }.getOrDefault(GridLayoutStyle.SQUARE),
            gridSpacingMode = runCatching { GridSpacingMode.valueOf(p[Keys.GRID_SPACING] ?: "COMPACT") }.getOrDefault(GridSpacingMode.COMPACT),
            showDateHeadings = p[Keys.SHOW_DATE_HEADINGS] ?: true,
            showVideoDurationBadge = p[Keys.SHOW_DURATION] ?: true,
            showFavoriteBadge = p[Keys.SHOW_FAV] ?: true,
            showMotionPhotoBadge = p[Keys.SHOW_MOTION] ?: true,
            showFilenames = p[Keys.SHOW_FILENAMES] ?: false,
            timelineMode = runCatching { TimelineMode.valueOf(p[Keys.TIMELINE_MODE] ?: "DAYS") }.getOrDefault(TimelineMode.DAYS),
            sortOrder = runCatching { SortOrder.valueOf(p[Keys.SORT_ORDER] ?: "DATE_TAKEN_DESC") }.getOrDefault(SortOrder.DATE_TAKEN_DESC),
            enableAnimations = p[Keys.ENABLE_ANIMATIONS] ?: true,
            excludeArchivedFromRecent = p[Keys.EXCLUDE_ARCHIVED] ?: true,
            hideHiddenFromGallery = p[Keys.HIDE_HIDDEN] ?: true,
            gifAutoplay = p[Keys.GIF_AUTOPLAY] ?: true,
            motionPhotoAutoplay = p[Keys.MOTION_AUTOPLAY] ?: false,
            videoAutoplay = p[Keys.VIDEO_AUTOPLAY] ?: true,
            defaultVideoSpeed = p[Keys.VIDEO_SPEED] ?: 1.0f,
            loopVideos = p[Keys.LOOP_VIDEOS] ?: false,
            muteVideosByDefault = p[Keys.MUTE_VIDEOS] ?: false,
            enableFaceGrouping = p[Keys.FACE_GROUPING] ?: true,
            enablePetGrouping = p[Keys.PET_GROUPING] ?: true,
            enableSmartCategories = p[Keys.SMART_CATEGORIES] ?: true,
            enableOcr = p[Keys.OCR_ENABLED] ?: true,
            enableLocationOrganization = p[Keys.LOCATION_ORG] ?: true,
            enableMemories = p[Keys.MEMORIES_ENABLED] ?: true,
            enableSimilarDetection = p[Keys.SIMILAR_ENABLED] ?: true,
            enableBackgroundIndexing = p[Keys.BG_INDEXING] ?: true,
            visibleMediaTypesCsv = p[Keys.VISIBLE_MEDIA_TYPES] ?: "MOTION_PHOTOS,GIFS,PHOTOS,VIDEOS,RAW,PORTRAITS,PANORAMAS,HDR,SCREENSHOTS,SCREEN_RECORDINGS,4K_VIDEOS,EDITED,HIGH_RES,TRANSPARENT",
            vaultUseBiometrics = p[Keys.VAULT_BIOMETRICS] ?: true,
            vaultCredentialType = p[Keys.VAULT_CRED_TYPE] ?: "NONE",
            vaultCredentialHash = p[Keys.VAULT_CRED_HASH] ?: "",
            vaultCredentialSalt = p[Keys.VAULT_CRED_SALT] ?: "",
            vaultAutoLockSeconds = p[Keys.VAULT_AUTOLOCK_SEC] ?: 60,
            vaultLockOnBackground = p[Keys.VAULT_LOCK_BG] ?: true,
            vaultScreenshotProtection = p[Keys.VAULT_FLAG_SECURE] ?: true,
            vaultFailedAttempts = p[Keys.VAULT_FAILED_ATTEMPTS] ?: 0,
            vaultLockoutUntilMillis = p[Keys.VAULT_LOCKOUT_UNTIL] ?: 0L,
            hiddenAlbumsRequireAuth = p[Keys.HIDDEN_REQUIRE_AUTH] ?: false,
            offlineMode = p[Keys.OFFLINE_MODE] ?: false,
            allowOnlineMapTiles = p[Keys.ONLINE_MAP_TILES] ?: false,
            confirmBulkDelete = p[Keys.CONFIRM_BULK_DELETE] ?: true,
            protectFavoritesFromCleanup = p[Keys.PROTECT_FAV_CLEANUP] ?: true,
            requireAuthForPermanentDelete = p[Keys.AUTH_PERM_DELETE] ?: false,
            appTrashRetentionDays = p[Keys.TRASH_RETENTION_DAYS] ?: 30,
            driveBackupEnabled = p[Keys.DRIVE_ENABLED] ?: false,
            driveAccountEmail = p[Keys.DRIVE_EMAIL] ?: "",
            driveAccessToken = p[Keys.DRIVE_TOKEN] ?: "",
            driveFolderName = p[Keys.DRIVE_FOLDER] ?: "Lumina Gallery Backup",
            driveWifiOnly = p[Keys.DRIVE_WIFI_ONLY] ?: true,
            driveChargingOnly = p[Keys.DRIVE_CHARGING_ONLY] ?: false,
            driveAutoBackup = p[Keys.DRIVE_AUTO_BACKUP] ?: false,
            driveSelectedFoldersCsv = p[Keys.DRIVE_SELECTED_FOLDERS] ?: "ALL_ORDINARY",
            localBackupTreeUri = p[Keys.LOCAL_BACKUP_TREE_URI] ?: "",
            lastBackupTimestampMillis = p[Keys.LAST_BACKUP_TS] ?: 0L,
            editorDefaultFormat = p[Keys.EDITOR_FORMAT] ?: "JPEG",
            editorDefaultQuality = p[Keys.EDITOR_QUALITY] ?: 92,
            editorPreserveMetadata = p[Keys.EDITOR_PRESERVE_META] ?: true,
            editorStripGpsOnExport = p[Keys.EDITOR_STRIP_GPS] ?: false,
            editorPreserveOriginal = p[Keys.EDITOR_PRESERVE_ORIG] ?: true,
            editorSaveFolder = p[Keys.EDITOR_SAVE_FOLDER] ?: "Pictures/Lumina Edited"
        )
    }

    suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        context.luminaDataStore.edit { p ->
            val current = UserPreferences(
                themePreference = runCatching { ThemePreference.valueOf(p[Keys.THEME] ?: "DARK") }.getOrDefault(ThemePreference.DARK),
                dynamicColors = p[Keys.DYNAMIC_COLORS] ?: false,
                photosGridColumns = (p[Keys.PHOTOS_COLS] ?: 4).coerceIn(1, 8),
                albumsGridColumns = (p[Keys.ALBUMS_COLS] ?: 3).coerceIn(1, 8),
                favoritesGridColumns = (p[Keys.FAVORITES_COLS] ?: 3).coerceIn(1, 8),
                searchGridColumns = (p[Keys.SEARCH_COLS] ?: 3).coerceIn(1, 8),
                peopleGridColumns = (p[Keys.PEOPLE_COLS] ?: 3).coerceIn(1, 8),
                vaultGridColumns = (p[Keys.VAULT_COLS] ?: 3).coerceIn(1, 8),
                gridLayoutStyle = runCatching { GridLayoutStyle.valueOf(p[Keys.GRID_STYLE] ?: "SQUARE") }.getOrDefault(GridLayoutStyle.SQUARE),
                gridSpacingMode = runCatching { GridSpacingMode.valueOf(p[Keys.GRID_SPACING] ?: "COMPACT") }.getOrDefault(GridSpacingMode.COMPACT),
                showDateHeadings = p[Keys.SHOW_DATE_HEADINGS] ?: true,
                showVideoDurationBadge = p[Keys.SHOW_DURATION] ?: true,
                showFavoriteBadge = p[Keys.SHOW_FAV] ?: true,
                showMotionPhotoBadge = p[Keys.SHOW_MOTION] ?: true,
                showFilenames = p[Keys.SHOW_FILENAMES] ?: false,
                timelineMode = runCatching { TimelineMode.valueOf(p[Keys.TIMELINE_MODE] ?: "DAYS") }.getOrDefault(TimelineMode.DAYS),
                sortOrder = runCatching { SortOrder.valueOf(p[Keys.SORT_ORDER] ?: "DATE_TAKEN_DESC") }.getOrDefault(SortOrder.DATE_TAKEN_DESC),
                enableAnimations = p[Keys.ENABLE_ANIMATIONS] ?: true,
                excludeArchivedFromRecent = p[Keys.EXCLUDE_ARCHIVED] ?: true,
                hideHiddenFromGallery = p[Keys.HIDE_HIDDEN] ?: true,
                gifAutoplay = p[Keys.GIF_AUTOPLAY] ?: true,
                motionPhotoAutoplay = p[Keys.MOTION_AUTOPLAY] ?: false,
                videoAutoplay = p[Keys.VIDEO_AUTOPLAY] ?: true,
                defaultVideoSpeed = p[Keys.VIDEO_SPEED] ?: 1.0f,
                loopVideos = p[Keys.LOOP_VIDEOS] ?: false,
                muteVideosByDefault = p[Keys.MUTE_VIDEOS] ?: false,
                enableFaceGrouping = p[Keys.FACE_GROUPING] ?: true,
                enablePetGrouping = p[Keys.PET_GROUPING] ?: true,
                enableSmartCategories = p[Keys.SMART_CATEGORIES] ?: true,
                enableOcr = p[Keys.OCR_ENABLED] ?: true,
                enableLocationOrganization = p[Keys.LOCATION_ORG] ?: true,
                enableMemories = p[Keys.MEMORIES_ENABLED] ?: true,
                enableSimilarDetection = p[Keys.SIMILAR_ENABLED] ?: true,
                enableBackgroundIndexing = p[Keys.BG_INDEXING] ?: true,
                visibleMediaTypesCsv = p[Keys.VISIBLE_MEDIA_TYPES] ?: "MOTION_PHOTOS,GIFS,PHOTOS,VIDEOS,RAW,PORTRAITS,PANORAMAS,HDR,SCREENSHOTS,SCREEN_RECORDINGS,4K_VIDEOS,EDITED,HIGH_RES,TRANSPARENT",
                vaultUseBiometrics = p[Keys.VAULT_BIOMETRICS] ?: true,
                vaultCredentialType = p[Keys.VAULT_CRED_TYPE] ?: "NONE",
                vaultCredentialHash = p[Keys.VAULT_CRED_HASH] ?: "",
                vaultCredentialSalt = p[Keys.VAULT_CRED_SALT] ?: "",
                vaultAutoLockSeconds = p[Keys.VAULT_AUTOLOCK_SEC] ?: 60,
                vaultLockOnBackground = p[Keys.VAULT_LOCK_BG] ?: true,
                vaultScreenshotProtection = p[Keys.VAULT_FLAG_SECURE] ?: true,
                vaultFailedAttempts = p[Keys.VAULT_FAILED_ATTEMPTS] ?: 0,
                vaultLockoutUntilMillis = p[Keys.VAULT_LOCKOUT_UNTIL] ?: 0L,
                hiddenAlbumsRequireAuth = p[Keys.HIDDEN_REQUIRE_AUTH] ?: false,
                offlineMode = p[Keys.OFFLINE_MODE] ?: false,
                allowOnlineMapTiles = p[Keys.ONLINE_MAP_TILES] ?: false,
                confirmBulkDelete = p[Keys.CONFIRM_BULK_DELETE] ?: true,
                protectFavoritesFromCleanup = p[Keys.PROTECT_FAV_CLEANUP] ?: true,
                requireAuthForPermanentDelete = p[Keys.AUTH_PERM_DELETE] ?: false,
                appTrashRetentionDays = p[Keys.TRASH_RETENTION_DAYS] ?: 30,
                driveBackupEnabled = p[Keys.DRIVE_ENABLED] ?: false,
                driveAccountEmail = p[Keys.DRIVE_EMAIL] ?: "",
                driveAccessToken = p[Keys.DRIVE_TOKEN] ?: "",
                driveFolderName = p[Keys.DRIVE_FOLDER] ?: "Lumina Gallery Backup",
                driveWifiOnly = p[Keys.DRIVE_WIFI_ONLY] ?: true,
                driveChargingOnly = p[Keys.DRIVE_CHARGING_ONLY] ?: false,
                driveAutoBackup = p[Keys.DRIVE_AUTO_BACKUP] ?: false,
                driveSelectedFoldersCsv = p[Keys.DRIVE_SELECTED_FOLDERS] ?: "ALL_ORDINARY",
                localBackupTreeUri = p[Keys.LOCAL_BACKUP_TREE_URI] ?: "",
                lastBackupTimestampMillis = p[Keys.LAST_BACKUP_TS] ?: 0L,
                editorDefaultFormat = p[Keys.EDITOR_FORMAT] ?: "JPEG",
                editorDefaultQuality = p[Keys.EDITOR_QUALITY] ?: 92,
                editorPreserveMetadata = p[Keys.EDITOR_PRESERVE_META] ?: true,
                editorStripGpsOnExport = p[Keys.EDITOR_STRIP_GPS] ?: false,
                editorPreserveOriginal = p[Keys.EDITOR_PRESERVE_ORIG] ?: true,
                editorSaveFolder = p[Keys.EDITOR_SAVE_FOLDER] ?: "Pictures/Lumina Edited"
            )
            val next = transform(current)
            p[Keys.THEME] = next.themePreference.name
            p[Keys.DYNAMIC_COLORS] = next.dynamicColors
            p[Keys.PHOTOS_COLS] = next.photosGridColumns.coerceIn(1, 8)
            p[Keys.ALBUMS_COLS] = next.albumsGridColumns.coerceIn(1, 8)
            p[Keys.FAVORITES_COLS] = next.favoritesGridColumns.coerceIn(1, 8)
            p[Keys.SEARCH_COLS] = next.searchGridColumns.coerceIn(1, 8)
            p[Keys.PEOPLE_COLS] = next.peopleGridColumns.coerceIn(1, 8)
            p[Keys.VAULT_COLS] = next.vaultGridColumns.coerceIn(1, 8)
            p[Keys.GRID_STYLE] = next.gridLayoutStyle.name
            p[Keys.GRID_SPACING] = next.gridSpacingMode.name
            p[Keys.SHOW_DATE_HEADINGS] = next.showDateHeadings
            p[Keys.SHOW_DURATION] = next.showVideoDurationBadge
            p[Keys.SHOW_FAV] = next.showFavoriteBadge
            p[Keys.SHOW_MOTION] = next.showMotionPhotoBadge
            p[Keys.SHOW_FILENAMES] = next.showFilenames
            p[Keys.TIMELINE_MODE] = next.timelineMode.name
            p[Keys.SORT_ORDER] = next.sortOrder.name
            p[Keys.ENABLE_ANIMATIONS] = next.enableAnimations
            p[Keys.EXCLUDE_ARCHIVED] = next.excludeArchivedFromRecent
            p[Keys.HIDE_HIDDEN] = next.hideHiddenFromGallery
            p[Keys.GIF_AUTOPLAY] = next.gifAutoplay
            p[Keys.MOTION_AUTOPLAY] = next.motionPhotoAutoplay
            p[Keys.VIDEO_AUTOPLAY] = next.videoAutoplay
            p[Keys.VIDEO_SPEED] = next.defaultVideoSpeed
            p[Keys.LOOP_VIDEOS] = next.loopVideos
            p[Keys.MUTE_VIDEOS] = next.muteVideosByDefault
            p[Keys.FACE_GROUPING] = next.enableFaceGrouping
            p[Keys.PET_GROUPING] = next.enablePetGrouping
            p[Keys.SMART_CATEGORIES] = next.enableSmartCategories
            p[Keys.OCR_ENABLED] = next.enableOcr
            p[Keys.LOCATION_ORG] = next.enableLocationOrganization
            p[Keys.MEMORIES_ENABLED] = next.enableMemories
            p[Keys.SIMILAR_ENABLED] = next.enableSimilarDetection
            p[Keys.BG_INDEXING] = next.enableBackgroundIndexing
            p[Keys.VISIBLE_MEDIA_TYPES] = next.visibleMediaTypesCsv
            p[Keys.VAULT_BIOMETRICS] = next.vaultUseBiometrics
            p[Keys.VAULT_CRED_TYPE] = next.vaultCredentialType
            p[Keys.VAULT_CRED_HASH] = next.vaultCredentialHash
            p[Keys.VAULT_CRED_SALT] = next.vaultCredentialSalt
            p[Keys.VAULT_AUTOLOCK_SEC] = next.vaultAutoLockSeconds
            p[Keys.VAULT_LOCK_BG] = next.vaultLockOnBackground
            p[Keys.VAULT_FLAG_SECURE] = next.vaultScreenshotProtection
            p[Keys.VAULT_FAILED_ATTEMPTS] = next.vaultFailedAttempts
            p[Keys.VAULT_LOCKOUT_UNTIL] = next.vaultLockoutUntilMillis
            p[Keys.HIDDEN_REQUIRE_AUTH] = next.hiddenAlbumsRequireAuth
            p[Keys.OFFLINE_MODE] = next.offlineMode
            p[Keys.ONLINE_MAP_TILES] = next.allowOnlineMapTiles
            p[Keys.CONFIRM_BULK_DELETE] = next.confirmBulkDelete
            p[Keys.PROTECT_FAV_CLEANUP] = next.protectFavoritesFromCleanup
            p[Keys.AUTH_PERM_DELETE] = next.requireAuthForPermanentDelete
            p[Keys.TRASH_RETENTION_DAYS] = next.appTrashRetentionDays
            p[Keys.DRIVE_ENABLED] = next.driveBackupEnabled
            p[Keys.DRIVE_EMAIL] = next.driveAccountEmail
            p[Keys.DRIVE_TOKEN] = next.driveAccessToken
            p[Keys.DRIVE_FOLDER] = next.driveFolderName
            p[Keys.DRIVE_WIFI_ONLY] = next.driveWifiOnly
            p[Keys.DRIVE_CHARGING_ONLY] = next.driveChargingOnly
            p[Keys.DRIVE_AUTO_BACKUP] = next.driveAutoBackup
            p[Keys.DRIVE_SELECTED_FOLDERS] = next.driveSelectedFoldersCsv
            p[Keys.LOCAL_BACKUP_TREE_URI] = next.localBackupTreeUri
            p[Keys.LAST_BACKUP_TS] = next.lastBackupTimestampMillis
            p[Keys.EDITOR_FORMAT] = next.editorDefaultFormat
            p[Keys.EDITOR_QUALITY] = next.editorDefaultQuality
            p[Keys.EDITOR_PRESERVE_META] = next.editorPreserveMetadata
            p[Keys.EDITOR_STRIP_GPS] = next.editorStripGpsOnExport
            p[Keys.EDITOR_PRESERVE_ORIG] = next.editorPreserveOriginal
            p[Keys.EDITOR_SAVE_FOLDER] = next.editorSaveFolder
        }
    }
}
