package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.data.model.PrivateAlbumVisibility
import com.example.ui.components.SectionHeaderRow
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize

/**
 * Albums Screen combining OnePlus Gallery 5-section layout architecture
 * with Google Photos clean visual language (neutral surfaces, real photo thumbnails, zero decorative gradients):
 * 1. Pinned (6 default albums + user-pinned extras + Pin & Adjust sheet)
 * 2. More Albums (Map first + dynamic physical device folders + virtual/smart albums)
 * 3. Featured (People & Pets, Smart Categories, Memories)
 * 4. Media Types (Motion Photos, GIFs + detected types)
 * 5. More (Creations, Documents, Archive, Private Album [respecting visibility mode], Cleanup Suggestions,
 *          Recently Deleted, Storage Information, Backup & Restore — NO separate Hidden Albums entry)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AlbumsScreen(
    viewModel: LuminaViewModel,
    onOpenAlbumDetail: (String, String) -> Unit,
    onOpenMapAlbum: () -> Unit,
    onOpenPeoplePets: () -> Unit,
    onOpenSmartCategories: () -> Unit,
    onOpenMemories: () -> Unit,
    onOpenCreations: () -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenPrivateAlbum: () -> Unit,
    onOpenCleanup: () -> Unit,
    onOpenRecentlyDeleted: () -> Unit,
    onOpenBackupCenter: () -> Unit,
    onOpenStorageInfo: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOrgHistory: () -> Unit
) {
    val sixPinned by viewModel.sixPinnedAlbums.collectAsState()
    val extraPinnedIds by viewModel.extraPinnedIds.collectAsState()
    val moreAlbums by viewModel.moreAlbums.collectAsState()
    val mediaTypes by viewModel.mediaTypeCollections.collectAsState()
    val people by viewModel.personGroups.collectAsState()
    val smartRefs by viewModel.smartCategoryRefs.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val vaultItems by viewModel.vaultItems.collectAsState()
    val trashed by viewModel.trashedMedia.collectAsState()
    val cleanupState by viewModel.cleanupState.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val creationsMedia by viewModel.creationsMedia.collectAsState()
    val docCategories by viewModel.documentCategoriesWithMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()

    var albumSearchQuery by remember { mutableStateOf("") }
    var showCreateAlbumDialog by remember { mutableStateOf(false) }
    var showMediaTypesSheet by remember { mutableStateOf(false) }
    var showPinAdjustSheet by remember { mutableStateOf(false) }

    val hiddenSections = remember(prefs.hiddenAlbumsSectionsCsv) {
        prefs.hiddenAlbumsSectionsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    val moreAlbumsById = remember(moreAlbums) { moreAlbums.associateBy { it.id } }
    val allPinnedAlbums = remember(sixPinned, extraPinnedIds, moreAlbumsById) {
        sixPinned + extraPinnedIds.mapNotNull { moreAlbumsById[it] }
    }

    val filteredMoreAlbums = remember(moreAlbums, albumSearchQuery) {
        if (albumSearchQuery.isBlank()) moreAlbums
        else moreAlbums.filter { it.title.contains(albumSearchQuery, ignoreCase = true) }
    }

    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val activePeopleCount = remember(people) { people.count { !it.isHidden } }
    val peopleCoverUri = remember(people, mediaById) {
        people.firstOrNull { !it.isHidden && it.coverMediaId != null }?.coverMediaId?.let { mediaById[it]?.uri }
    }
    val populatedCategoryCount = remember(smartRefs) { smartRefs.map { it.categoryId }.distinct().size }
    val categoryCoverUri = remember(smartRefs, mediaById) {
        smartRefs.firstOrNull()?.mediaId?.let { mediaById[it]?.uri }
    }
    val activeMemoriesCount = remember(memories) { memories.count { !it.isHidden } }
    val memoryCoverUri = remember(memories, mediaById) {
        memories.firstOrNull { !it.isHidden && it.coverMediaId != null }?.coverMediaId?.let { mediaById[it]?.uri }
    }
    val archivedCount = remember(allMedia) { allMedia.count { it.isArchived && !it.isTrashed } }
    val documentsTotalCount = remember(docCategories) { docCategories.values.sumOf { it.size } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        text = "Albums",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    if (prefs.privateAlbumVisibility == PrivateAlbumVisibility.GESTURE_ACCESS) {
                                        onOpenPrivateAlbum()
                                    }
                                }
                            )
                            .testTag("albums_title_header")
                    )
                },
                actions = {
                    IconButton(
                        onClick = { showPinAdjustSheet = true },
                        modifier = Modifier.testTag("pin_adjust_button")
                    ) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Pin and adjust albums")
                    }
                    IconButton(
                        onClick = { showCreateAlbumDialog = true },
                        modifier = Modifier.testTag("create_album_button")
                    ) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Create album")
                    }
                    IconButton(onClick = onOpenOrgHistory) {
                        Icon(Icons.Outlined.History, contentDescription = "Activity history")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 112.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("albums_screen_list")
        ) {
            // =========================================================================
            // SECTION 1: PINNED (6 defaults + optional user-pinned folders/albums)
            // =========================================================================
            item(key = "section_1_pinned") {
                SectionHeaderRow(
                    title = "Pinned",
                    actionLabel = "Adjust",
                    onActionClick = { showPinAdjustSheet = true }
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("section_six_pinned_albums")
                ) {
                    val rows = allPinnedAlbums.chunked(3)
                    rows.forEachIndexed { rowIdx, rowAlbums ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowAlbums.forEach { album ->
                                PinnedAlbumTile(
                                    album = album,
                                    onClick = {
                                        if (album.kind == AlbumKind.MAP_VIRTUAL) onOpenMapAlbum()
                                        else onOpenAlbumDetail(album.id, album.title)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowAlbums.size) { Spacer(Modifier.weight(1f)) }
                        }
                        if (rowIdx < rows.lastIndex) Spacer(Modifier.height(14.dp))
                    }
                }
            }

            // =========================================================================
            // SECTION 2: MORE ALBUMS (Map first + Dynamic Folders + Virtual/Smart)
            // =========================================================================
            if ("MORE_ALBUMS" !in hiddenSections) {
                item(key = "section_2_header") {
                    Spacer(Modifier.height(16.dp))
                    SectionHeaderRow(
                        title = "More Albums",
                        actionLabel = "New",
                        onActionClick = { showCreateAlbumDialog = true }
                    )
                    if (moreAlbums.size > 6) {
                        OutlinedTextField(
                            value = albumSearchQuery,
                            onValueChange = { albumSearchQuery = it },
                            placeholder = { Text("Filter albums") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

                item(key = "section_2_grid") {
                    val rows = filteredMoreAlbums.chunked(2)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("section_more_albums")
                    ) {
                        rows.forEach { pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                pair.forEach { album ->
                                    MoreAlbumTile(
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
            }

            // =========================================================================
            // SECTION 3: FEATURED (People & Pets, Smart Categories, Memories)
            // Clean neutral cards with real photo covers — zero decorative gradients
            // =========================================================================
            if ("FEATURED" !in hiddenSections) {
                item(key = "section_3_featured") {
                    Spacer(Modifier.height(18.dp))
                    SectionHeaderRow(title = "Featured")
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("section_featured")
                    ) {
                        FeaturedCleanRowCard(
                            title = "People & Pets",
                            subtitle = if (activePeopleCount > 0) "$activePeopleCount groups" else "Group faces and pets",
                            icon = Icons.Outlined.Face,
                            coverUri = peopleCoverUri,
                            onClick = onOpenPeoplePets,
                            testTagName = "featured_people_pets"
                        )
                        FeaturedCleanRowCard(
                            title = "Smart Categories",
                            subtitle = if (populatedCategoryCount > 0) "$populatedCategoryCount categories" else "Scenes, food, nature, and objects",
                            icon = Icons.Outlined.Category,
                            coverUri = categoryCoverUri,
                            onClick = onOpenSmartCategories,
                            testTagName = "featured_smart_categories"
                        )
                        FeaturedCleanRowCard(
                            title = "Memories",
                            subtitle = if (activeMemoriesCount > 0) "$activeMemoriesCount stories" else "Highlights and flashbacks",
                            icon = Icons.Outlined.AutoStories,
                            coverUri = memoryCoverUri,
                            onClick = onOpenMemories,
                            testTagName = "featured_memories"
                        )
                    }
                }
            }

            // =========================================================================
            // SECTION 4: MEDIA TYPES
            // =========================================================================
            if ("MEDIA_TYPES" !in hiddenSections) {
                item(key = "section_4_media_types") {
                    Spacer(Modifier.height(18.dp))
                    SectionHeaderRow(
                        title = "Media Types",
                        actionLabel = "Customize",
                        onActionClick = { showMediaTypesSheet = true }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("section_media_types")
                    ) {
                        items(mediaTypes, key = { it.id }) { typeCol ->
                            MediaTypeChipCard(
                                album = typeCol,
                                onClick = { onOpenAlbumDetail(typeCol.id, typeCol.title) }
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // SECTION 5: MORE
            // Creations, Documents, Archive, Private Album (visibility-aware),
            // Cleanup Suggestions, Recently Deleted, Storage Information, Backup & Restore
            // =========================================================================
            item(key = "section_5_more") {
                Spacer(Modifier.height(18.dp))
                SectionHeaderRow(title = "More")
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("section_more")
                ) {
                    Column {
                        MoreSectionRow(
                            icon = Icons.Outlined.AutoFixHigh,
                            title = "Creations",
                            trailingCount = creationsMedia.size.takeIf { it > 0 }?.toString(),
                            onClick = onOpenCreations,
                            tag = "more_creations"
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                        MoreSectionRow(
                            icon = Icons.Outlined.Description,
                            title = "Documents",
                            trailingCount = documentsTotalCount.takeIf { it > 0 }?.toString(),
                            onClick = onOpenDocuments,
                            tag = "more_documents"
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                        MoreSectionRow(
                            icon = Icons.Outlined.Archive,
                            title = "Archive",
                            trailingCount = archivedCount.takeIf { it > 0 }?.toString(),
                            onClick = { onOpenAlbumDetail("archive", "Archive") },
                            tag = "more_archive"
                        )

                        if (prefs.privateAlbumVisibility == PrivateAlbumVisibility.VISIBLE) {
                            HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            MoreSectionRow(
                                icon = Icons.Outlined.Lock,
                                title = "Private Album",
                                trailingCount = vaultItems.size.takeIf { it > 0 }?.toString(),
                                onClick = onOpenPrivateAlbum,
                                tag = "more_private_album"
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreSectionRow(
                            icon = Icons.Outlined.CleaningServices,
                            title = "Cleanup Suggestions",
                            trailingCount = if (cleanupState.totalRecoverableBytes > 0) formatFileSize(cleanupState.totalRecoverableBytes) else null,
                            onClick = onOpenCleanup,
                            tag = "more_cleanup"
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                        MoreSectionRow(
                            icon = Icons.Outlined.DeleteOutline,
                            title = "Recently Deleted",
                            trailingCount = trashed.size.takeIf { it > 0 }?.toString(),
                            onClick = onOpenRecentlyDeleted,
                            tag = "more_recently_deleted"
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                        MoreSectionRow(
                            icon = Icons.Outlined.Storage,
                            title = "Storage Information",
                            trailingCount = null,
                            onClick = onOpenStorageInfo,
                            tag = "more_storage_info"
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

                        MoreSectionRow(
                            icon = Icons.Outlined.CloudUpload,
                            title = "Backup & Restore",
                            trailingCount = null,
                            onClick = onOpenBackupCenter,
                            tag = "more_backup_restore"
                        )
                    }
                }
            }
        }
    }

    // Pin & Adjust Sheet
    if (showPinAdjustSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPinAdjustSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.testTag("pin_adjust_sheet")
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(max = 540.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Pin & Adjust", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { viewModel.resetAlbumsLayout() }) {
                            Text("Reset")
                        }
                    }
                    Text(
                        "Recent, Camera, Videos, Screenshots, Favorites, and Motion Photos stay pinned by default. Pin additional folders or albums below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }

                if (extraPinnedIds.isNotEmpty()) {
                    item {
                        Text("Pinned extras order", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(extraPinnedIds) { id ->
                        val album = moreAlbumsById[id]
                        if (album != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(album.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { viewModel.moveExtraPinnedAlbum(id, moveUp = true) }) {
                                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                                    }
                                    IconButton(onClick = { viewModel.moveExtraPinnedAlbum(id, moveUp = false) }) {
                                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                                    }
                                    IconButton(onClick = { viewModel.toggleExtraPinnedAlbum(id) }) {
                                        Icon(Icons.Outlined.PushPin, contentDescription = "Unpin", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    Text("Pin albums & folders", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }

                items(moreAlbums, key = { "pinopt_${it.id}" }) { album ->
                    val isPinnedExtra = album.id in extraPinnedIds
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggleExtraPinnedAlbum(album.id) }
                            .padding(vertical = 8.dp)
                    ) {
                        Checkbox(checked = isPinnedExtra, onCheckedChange = { viewModel.toggleExtraPinnedAlbum(album.id) })
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(album.title, style = MaterialTheme.typography.bodyMedium)
                            Text("${album.mediaCount} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text("Visible sections", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    listOf(
                        "MORE_ALBUMS" to "More Albums",
                        "FEATURED" to "Featured",
                        "MEDIA_TYPES" to "Media Types"
                    ).forEach { (key, label) ->
                        val visible = key !in hiddenSections
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = visible,
                                onCheckedChange = { viewModel.toggleAlbumsSectionVisibility(key) }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    // Create Album Dialog
    if (showCreateAlbumDialog) {
        var name by remember { mutableStateOf("") }
        var isSmart by remember { mutableStateOf(false) }
        var smartRule by remember { mutableStateOf("FAVORITE_VIDEOS") }
        AlertDialog(
            onDismissRequest = { showCreateAlbumDialog = false },
            title = { Text("New album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Album name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isSmart, onCheckedChange = { isSmart = it })
                        Text("Auto-updating smart album")
                    }
                    if (isSmart) {
                        val rules = listOf(
                            "FAVORITE_VIDEOS" to "Favorite videos",
                            "RECENT_SCREENSHOTS_30D" to "Recent screenshots (30 days)",
                            "LONG_VIDEOS_10M" to "Videos over 10 min",
                            "ALL_MOTION_PHOTOS" to "All Motion Photos",
                            "CAMERA_THIS_YEAR" to "Camera photos this year"
                        )
                        rules.forEach { (code, label) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { smartRule = code }
                            ) {
                                RadioButton(selected = smartRule == code, onClick = { smartRule = code })
                                Text(label, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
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
        ModalBottomSheet(
            onDismissRequest = { showMediaTypesSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(max = 460.dp)
            ) {
                item {
                    Text("Visible media types", style = MaterialTheme.typography.titleLarge)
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
                                viewModel.updatePreferences {
                                    it.copy(visibleMediaTypesCsv = (next + setOf("MOTION_PHOTOS", "GIFS")).joinToString(","))
                                }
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
private fun PinnedAlbumTile(
    album: AlbumCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fallbackIcon = when (album.kind) {
        AlbumKind.PINNED_RECENT -> Icons.Outlined.Schedule
        AlbumKind.PINNED_CAMERA -> Icons.Outlined.PhotoCamera
        AlbumKind.PINNED_VIDEOS -> Icons.Outlined.Videocam
        AlbumKind.PINNED_SCREENSHOTS -> Icons.Outlined.Screenshot
        AlbumKind.PINNED_FAVORITES -> Icons.Outlined.FavoriteBorder
        AlbumKind.PINNED_MOTION -> Icons.Outlined.MotionPhotosOn
        AlbumKind.MAP_VIRTUAL -> Icons.Outlined.Map
        else -> Icons.Outlined.Folder
    }

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("pinned_album_${album.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = album.coverUri,
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${album.mediaCount}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun MoreAlbumTile(
    album: AlbumCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isMap = album.kind == AlbumKind.MAP_VIRTUAL
    val icon = when {
        isMap -> Icons.Outlined.Map
        album.kind == AlbumKind.SMART_ALBUM -> Icons.Outlined.AutoAwesome
        album.kind == AlbumKind.VIRTUAL_ALBUM -> Icons.Outlined.PhotoAlbum
        else -> Icons.Outlined.Folder
    }

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("more_album_${album.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.18f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (album.coverUri != null) {
                AsyncImage(
                    model = album.coverUri,
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (isMap) album.subtitle else "${album.mediaCount} items",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FeaturedCleanRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    coverUri: Uri?,
    onClick: () -> Unit,
    testTagName: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (coverUri != null) {
                    AsyncImage(
                        model = coverUri,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MediaTypeChipCard(
    album: AlbumCollection,
    onClick: () -> Unit
) {
    val icon = when {
        album.id.contains("MOTION") -> Icons.Outlined.MotionPhotosOn
        album.id.contains("GIF") -> Icons.Outlined.Gif
        album.id.contains("VIDEO") -> Icons.Outlined.Movie
        album.id.contains("RAW") -> Icons.Outlined.RawOn
        album.id.contains("PANO") -> Icons.Outlined.Panorama
        album.id.contains("SCREEN") -> Icons.Outlined.Screenshot
        album.id.contains("HDR") -> Icons.Outlined.HdrOn
        album.id.contains("PORTRAIT") -> Icons.Outlined.Portrait
        else -> Icons.Outlined.Photo
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .width(134.dp)
            .clickable(onClick = onClick)
            .testTag("media_type_${album.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(
                    text = "${album.mediaCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MoreSectionRow(
    icon: ImageVector,
    title: String,
    trailingCount: String?,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 44.dp)
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!trailingCount.isNullOrBlank()) {
            Text(
                text = trailingCount,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp)
        )
    }
}
