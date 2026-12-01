package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.AlbumCollection
import com.example.data.model.AlbumKind
import com.example.ui.components.SectionHeaderRow
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize

/**
 * Strictly follows Section 54 Mandatory Albums Screen Structure:
 * SECTION 1: Six primary pinned albums (Recent, Camera, Videos, Screenshots, Favorites, Motion Photos) in 3x2 grid.
 * SECTION 2: More Albums (Map virtual album prominently first + dynamic physical folders + virtual/smart albums).
 * SECTION 3: Featured (1. People & Pets, 2. Smart Categories, 3. Memories).
 * SECTION 4: Media Types (Motion Photos, GIFs + reliable detected collections).
 * SECTION 5: More (Private Locker, Cleanup Suggestions, Recently Deleted, Hidden Albums, Archive, Backup & Restore, Storage Info).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    viewModel: LuminaViewModel,
    onOpenAlbumDetail: (String, String) -> Unit,
    onOpenMapAlbum: () -> Unit,
    onOpenPeoplePets: () -> Unit,
    onOpenSmartCategories: () -> Unit,
    onOpenMemories: () -> Unit,
    onOpenPrivateLocker: () -> Unit,
    onOpenCleanup: () -> Unit,
    onOpenRecentlyDeleted: () -> Unit,
    onOpenHiddenAlbums: () -> Unit,
    onOpenBackupCenter: () -> Unit,
    onOpenStorageInfo: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOrgHistory: () -> Unit
) {
    val sixPinned by viewModel.sixPinnedAlbums.collectAsState()
    val moreAlbums by viewModel.moreAlbums.collectAsState()
    val mediaTypes by viewModel.mediaTypeCollections.collectAsState()
    val people by viewModel.personGroups.collectAsState()
    val smartCategories by viewModel.smartCategories.collectAsState()
    val smartRefs by viewModel.smartCategoryRefs.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val vaultItems by viewModel.vaultItems.collectAsState()
    val trashed by viewModel.trashedMedia.collectAsState()
    val cleanupState by viewModel.cleanupState.collectAsState()
    val folderConfigs by viewModel.folderConfigs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()

    var albumSearchQuery by remember { mutableStateOf("") }
    var showCreateAlbumDialog by remember { mutableStateOf(false) }
    var showMediaTypesSheet by remember { mutableStateOf(false) }

    val filteredMoreAlbums = remember(moreAlbums, albumSearchQuery) {
        if (albumSearchQuery.isBlank()) moreAlbums
        else moreAlbums.filter { it.title.contains(albumSearchQuery, ignoreCase = true) }
    }

    val activePeopleCount = remember(people) { people.count { !it.isHidden } }
    val populatedCategoryCount = remember(smartRefs) { smartRefs.map { it.categoryId }.distinct().size }
    val activeMemoriesCount = remember(memories) { memories.count { !it.isHidden } }
    val hiddenCount = remember(folderConfigs, allMedia) {
        folderConfigs.count { it.isHidden } + allMedia.count { it.isHidden }
    }
    val archivedCount = remember(allMedia) { allMedia.count { it.isArchived && !it.isTrashed } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Albums", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        onClick = { showCreateAlbumDialog = true },
                        modifier = Modifier.testTag("create_album_button")
                    ) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Create album")
                    }
                    IconButton(onClick = onOpenOrgHistory) {
                        Icon(Icons.Outlined.History, contentDescription = "Organization history")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("albums_screen_list")
        ) {
            // =========================================================================
            // SECTION 1: SIX PRIMARY PINNED ALBUMS (3 columns x 2 rows on phones)
            // Exact order: Recent, Camera, Videos, Screenshots, Favorites, Motion Photos
            // =========================================================================
            item(key = "section_1_pinned") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("section_six_pinned_albums")
                ) {
                    val rows = sixPinned.chunked(3)
                    rows.forEachIndexed { rowIdx, rowAlbums ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowAlbums.forEach { album ->
                                PinnedAlbumCard(
                                    album = album,
                                    onClick = { onOpenAlbumDetail(album.id, album.title) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowAlbums.size) { Spacer(Modifier.weight(1f)) }
                        }
                        if (rowIdx < rows.lastIndex) Spacer(Modifier.height(10.dp))
                    }
                }
            }

            // =========================================================================
            // SECTION 2: MORE ALBUMS (Map virtual album + Dynamic Folders + Virtual/Smart)
            // =========================================================================
            item(key = "section_2_header") {
                Spacer(Modifier.height(10.dp))
                SectionHeaderRow(
                    title = "More Albums",
                    subtitle = "${moreAlbums.size} collections • Device folders & virtual albums",
                    actionLabel = "+ New",
                    onActionClick = { showCreateAlbumDialog = true }
                )
                if (moreAlbums.size > 5) {
                    OutlinedTextField(
                        value = albumSearchQuery,
                        onValueChange = { albumSearchQuery = it },
                        placeholder = { Text("Filter albums & folders...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }

            item(key = "section_2_grid") {
                val rows = filteredMoreAlbums.chunked(2)
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("section_more_albums")
                ) {
                    rows.forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { album ->
                                MoreAlbumCard(
                                    album = album,
                                    onClick = {
                                        if (album.kind == AlbumKind.MAP_VIRTUAL) onOpenMapAlbum()
                                        else onOpenAlbumDetail(album.id, album.title)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // =========================================================================
            // SECTION 3: FEATURED (1. People & Pets, 2. Smart Categories, 3. Memories)
            // =========================================================================
            item(key = "section_3_featured") {
                Spacer(Modifier.height(12.dp))
                SectionHeaderRow(
                    title = "Featured",
                    subtitle = "100% on-device intelligent organization"
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .testTag("section_featured")
                ) {
                    FeaturedEditorialCard(
                        title = "People & Pets",
                        subtitle = if (activePeopleCount > 0) "$activePeopleCount local groups • Tap to name & organize"
                        else "On-device face & pet grouping • Private & offline",
                        icon = Icons.Filled.FaceRetouchingNatural,
                        gradientColors = listOf(Color(0xFF3E2912), Color(0xFF1F160E)),
                        accentColor = Color(0xFFF5B759),
                        onClick = onOpenPeoplePets,
                        testTagName = "featured_people_pets"
                    )
                    FeaturedEditorialCard(
                        title = "Smart Categories",
                        subtitle = if (populatedCategoryCount > 0) "$populatedCategoryCount active categories • Scenes, Docs, Food, Nature"
                        else "${smartCategories.size} local categories ready • Auto & manual tagging",
                        icon = Icons.Filled.AutoAwesomeMosaic,
                        gradientColors = listOf(Color(0xFF103438), Color(0xFF101B24)),
                        accentColor = Color(0xFF2CC2B8),
                        onClick = onOpenSmartCategories,
                        testTagName = "featured_smart_categories"
                    )
                    FeaturedEditorialCard(
                        title = "Memories",
                        subtitle = if (activeMemoriesCount > 0) "$activeMemoriesCount stories • On This Day, Weekly & Highlights"
                        else "Chronological highlights & fullscreen story viewer",
                        icon = Icons.Filled.AutoStories,
                        gradientColors = listOf(Color(0xFF3D1D24), Color(0xFF1C131C)),
                        accentColor = Color(0xFFE56B5B),
                        onClick = onOpenMemories,
                        testTagName = "featured_memories"
                    )
                }
            }

            // =========================================================================
            // SECTION 4: MEDIA TYPES (Motion Photos, GIFs + detected collections)
            // =========================================================================
            item(key = "section_4_media_types") {
                Spacer(Modifier.height(14.dp))
                SectionHeaderRow(
                    title = "Media Types",
                    subtitle = "Automatically classified formats",
                    actionLabel = "Customize",
                    onActionClick = { showMediaTypesSheet = true }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.testTag("section_media_types")
                ) {
                    items(mediaTypes, key = { it.id }) { typeCol ->
                        MediaTypePillCard(
                            album = typeCol,
                            onClick = { onOpenAlbumDetail(typeCol.id, typeCol.title) }
                        )
                    }
                }
            }

            // =========================================================================
            // SECTION 5: MORE (Private Locker, Cleanup Suggestions, Recently Deleted,
            // Hidden Albums, Archive, Backup & Restore, Storage Information)
            // =========================================================================
            item(key = "section_5_more") {
                Spacer(Modifier.height(14.dp))
                SectionHeaderRow(
                    title = "More",
                    subtitle = "Vault, storage cleanup, trash & backup"
                )
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .testTag("section_more")
                ) {
                    Column {
                        MoreUtilityRow(
                            icon = Icons.Filled.Lock,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = "Private Locker",
                            subtitle = "AES-256 encrypted vault • ${vaultItems.size} protected items",
                            onClick = onOpenPrivateLocker,
                            tag = "more_private_locker"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Filled.CleaningServices,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            title = "Cleanup Suggestions",
                            subtitle = if (cleanupState.totalRecoverableBytes > 0)
                                "Review duplicates & similar • ~${formatFileSize(cleanupState.totalRecoverableBytes)} recoverable"
                            else "Exact duplicates, similar photos, large videos & cache",
                            onClick = onOpenCleanup,
                            tag = "more_cleanup"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Filled.DeleteSweep,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            title = "Recently Deleted",
                            subtitle = "${trashed.size} recoverable items in trash",
                            onClick = onOpenRecentlyDeleted,
                            tag = "more_recently_deleted"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Outlined.VisibilityOff,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "Hidden Albums",
                            subtitle = "Visibility control (non-encrypted) • $hiddenCount hidden",
                            onClick = onOpenHiddenAlbums,
                            tag = "more_hidden_albums"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Outlined.Archive,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "Archive",
                            subtitle = "$archivedCount archived items excluded from main timeline",
                            onClick = { onOpenAlbumDetail("archive", "Archive") },
                            tag = "more_archive"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Outlined.CloudUpload,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            title = "Backup & Restore",
                            subtitle = "Local / External SAF, Google Drive & Google Photos handoff",
                            onClick = onOpenBackupCenter,
                            tag = "more_backup_restore"
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreUtilityRow(
                            icon = Icons.Outlined.Storage,
                            iconTint = MaterialTheme.colorScheme.primary,
                            title = "Storage Information",
                            subtitle = "Breakdown by type, folder, volume & safe cache clear",
                            onClick = onOpenStorageInfo,
                            tag = "more_storage_info"
                        )
                    }
                }
            }
        }
    }

    // Create Virtual or Smart Album Dialog
    if (showCreateAlbumDialog) {
        var name by remember { mutableStateOf("") }
        var isSmart by remember { mutableStateOf(false) }
        var smartRule by remember { mutableStateOf("FAVORITE_VIDEOS") }
        AlertDialog(
            onDismissRequest = { showCreateAlbumDialog = false },
            title = { Text("Create Album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Album Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isSmart, onCheckedChange = { isSmart = it })
                        Text("Dynamic Smart Album (auto-updates)")
                    }
                    if (isSmart) {
                        val rules = listOf(
                            "FAVORITE_VIDEOS" to "All Favorite Videos",
                            "RECENT_SCREENSHOTS_30D" to "Screenshots (Last 30 Days)",
                            "LONG_VIDEOS_10M" to "Videos Longer Than 10 Min",
                            "ALL_MOTION_PHOTOS" to "All Motion Photos",
                            "CAMERA_THIS_YEAR" to "Camera Photos This Year"
                        )
                        rules.forEach { (code, label) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { smartRule = code }
                            ) {
                                RadioButton(selected = smartRule == code, onClick = { smartRule = code })
                                Text(label, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text(
                        "Virtual albums organize media without duplicating original files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.createVirtualAlbum(name, isSmart = isSmart, smartRule = if (isSmart) smartRule else "")
                        showCreateAlbumDialog = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateAlbumDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Customize Media Types Visibility Sheet
    if (showMediaTypesSheet) {
        val prefs by viewModel.preferences.collectAsState()
        val currentSet = remember(prefs.visibleMediaTypesCsv) {
            prefs.visibleMediaTypesCsv.split(",").filter { it.isNotBlank() }.toSet()
        }
        val optionalTypes = listOf(
            "PHOTOS" to "Photos",
            "VIDEOS" to "Videos",
            "RAW" to "RAW Photos",
            "PORTRAITS" to "Portraits",
            "PANORAMAS" to "Panoramas",
            "HDR" to "HDR Photos",
            "SCREENSHOTS" to "Screenshots",
            "SCREEN_RECORDINGS" to "Screen Recordings",
            "SLOW_MOTION" to "Slow-Motion Videos",
            "TIME_LAPSE" to "Time-Lapse Videos",
            "4K_VIDEOS" to "4K Videos",
            "8K_VIDEOS" to "8K Videos",
            "LONG_VIDEOS" to "Long Videos",
            "SHORT_VIDEOS" to "Short Videos",
            "HIGH_RES" to "High-Resolution",
            "EDITED" to "Edited Media",
            "TRANSPARENT" to "Transparent Images"
        )
        ModalBottomSheet(onDismissRequest = { showMediaTypesSheet = false }) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)
            ) {
                item {
                    Text("Visible Media Types", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Motion Photos and GIFs are always visible. Optional collections appear when detected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                }
                items(optionalTypes) { (key, label) ->
                    val checked = key in currentSet
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = if (checked) currentSet - key else currentSet + key
                                viewModel.updatePreferences { it.copy(visibleMediaTypesCsv = (next + setOf("MOTION_PHOTOS", "GIFS")).joinToString(",")) }
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedAlbumCard(
    album: AlbumCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fallbackIcon = when (album.kind) {
        AlbumKind.PINNED_RECENT -> Icons.Filled.Schedule
        AlbumKind.PINNED_CAMERA -> Icons.Filled.PhotoCamera
        AlbumKind.PINNED_VIDEOS -> Icons.Filled.Videocam
        AlbumKind.PINNED_SCREENSHOTS -> Icons.Filled.Screenshot
        AlbumKind.PINNED_FAVORITES -> Icons.Filled.Favorite
        AlbumKind.PINNED_MOTION -> Icons.Filled.MotionPhotosOn
        else -> Icons.Filled.PhotoAlbum
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .aspectRatio(0.92f)
            .clickable(onClick = onClick)
            .testTag("pinned_album_${album.id}")
    ) {
        Box(Modifier.fillMaxSize()) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = album.coverUri,
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        fallbackIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(16.dp)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(9.dp)
            ) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (album.coverUri != null) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${album.mediaCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (album.coverUri != null) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MoreAlbumCard(
    album: AlbumCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isMap = album.kind == AlbumKind.MAP_VIRTUAL
    val isVirtual = album.kind == AlbumKind.VIRTUAL_ALBUM || album.kind == AlbumKind.SMART_ALBUM
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .height(142.dp)
            .clickable(onClick = onClick)
            .testTag("more_album_${album.id}")
    ) {
        Box(Modifier.fillMaxSize()) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = album.coverUri,
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.8f)))
                    )
                )
            } else if (isMap) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(Color(0xFF133A3F), Color(0xFF142235)))
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Map, contentDescription = null, tint = Color(0xFF2CC2B8), modifier = Modifier.size(36.dp))
                }
            }

            // Clear visual distinction between Physical Folder vs Virtual/Smart/Map Album
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isMap -> Icons.Filled.Place
                            album.kind == AlbumKind.SMART_ALBUM -> Icons.Filled.AutoAwesome
                            isVirtual -> Icons.Filled.CollectionsBookmark
                            else -> Icons.Filled.Folder
                        },
                        contentDescription = null,
                        tint = if (isMap) Color(0xFF2CC2B8) else Color(0xFFF5B759),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            isMap -> "Map"
                            album.kind == AlbumKind.SMART_ALBUM -> "Smart"
                            isVirtual -> "Virtual"
                            else -> "Folder"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            Column(modifier = Modifier.align(Alignment.BottomStart).padding(11.dp)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (album.coverUri != null || isMap) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isMap) album.subtitle else "${album.mediaCount} • ${formatFileSize(album.totalSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (album.coverUri != null || isMap) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FeaturedEditorialCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradientColors: List<Color>,
    accentColor: Color,
    onClick: () -> Unit,
    testTagName: String
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(gradientColors))
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f), maxLines = 2)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = accentColor)
        }
    }
}

@Composable
private fun MediaTypePillCard(
    album: AlbumCollection,
    onClick: () -> Unit
) {
    val icon = when {
        album.id.contains("MOTION") -> Icons.Filled.MotionPhotosOn
        album.id.contains("GIF") -> Icons.Filled.Gif
        album.id.contains("VIDEO") -> Icons.Filled.Movie
        album.id.contains("RAW") -> Icons.Filled.RawOn
        album.id.contains("PANO") -> Icons.Filled.Panorama
        album.id.contains("SCREEN") -> Icons.Filled.Screenshot
        album.id.contains("HDR") -> Icons.Filled.HdrOn
        album.id.contains("PORTRAIT") -> Icons.Filled.Portrait
        else -> Icons.Filled.Photo
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
            .testTag("media_type_${album.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text("${album.mediaCount}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MoreUtilityRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
