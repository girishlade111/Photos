package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.FolderConfigEntity
import com.example.data.model.MediaItem
import com.example.ui.components.EmptyGalleryState
import com.example.ui.components.MediaGridTile
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    albumId: String,
    title: String,
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Long, String) -> Unit,
    onRequestTrash: (List<MediaItem>) -> Unit
) {
    val allMedia by viewModel.allMedia.collectAsState()
    val visibleMedia by viewModel.visibleMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val folderConfigs by viewModel.folderConfigs.collectAsState()
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()
    val memberships by viewModel.albumMemberships.collectAsState()
    val personRefs by viewModel.personMediaRefs.collectAsState()
    val catRefs by viewModel.smartCategoryRefs.collectAsState()

    val items = remember(albumId, allMedia, visibleMedia, virtualAlbums, memberships, personRefs, catRefs) {
        viewModel.resolveAlbumMedia(albumId)
    }

    var localCols by remember(prefs.albumsGridColumns) { mutableIntStateOf(prefs.albumsGridColumns.coerceIn(1, 8)) }
    var showManageSheet by remember { mutableStateOf(false) }
    var showSlideshow by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Long>() }

    val isFolder = albumId.startsWith("folder_")
    val bucketId = if (isFolder) albumId.removePrefix("folder_") else ""
    val folderConfig = remember(folderConfigs, bucketId) {
        folderConfigs.firstOrNull { it.bucketId == bucketId } ?: FolderConfigEntity(bucketId)
    }
    val isVirtual = albumId.startsWith("virtual_")
    val virtualId = if (isVirtual) albumId.removePrefix("virtual_").toLongOrNull() else null

    if (showSlideshow && items.isNotEmpty()) {
        SlideshowOverlay(items = items, onClose = { showSlideshow = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1)
                        Text(
                            "${items.size} items • ${formatFileSize(items.sumOf { it.sizeBytes })}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("album_detail_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = { showSlideshow = true }) {
                            Icon(Icons.Filled.Slideshow, contentDescription = "Start slideshow")
                        }
                    }
                    IconButton(onClick = {
                        localCols = if (localCols >= 6) 2 else localCols + 1
                        viewModel.updatePreferences { it.copy(albumsGridColumns = localCols) }
                    }) {
                        Icon(Icons.Filled.GridView, contentDescription = "Change grid columns")
                    }
                    if (isFolder || isVirtual || albumId.startsWith("pinned_")) {
                        IconButton(onClick = { showManageSheet = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Album options")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            EmptyGalleryState(
                icon = Icons.Outlined.PhotoAlbum,
                title = "No Media in $title",
                subtitle = "Items matching this collection will automatically appear here.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            val spacing = prefs.gridSpacingMode.dpValue.dp
            LazyVerticalGrid(
                columns = GridCells.Fixed(localCols),
                contentPadding = PaddingValues(start = spacing, end = spacing, top = 6.dp, bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
                modifier = Modifier.fillMaxSize().padding(padding).testTag("album_detail_grid")
            ) {
                items(items, key = { it.id }) { item ->
                    MediaGridTile(
                        item = item,
                        prefs = prefs.copy(photosGridColumns = localCols),
                        isSelected = item.id in selectedIds,
                        inSelectionMode = selectedIds.isNotEmpty(),
                        onClick = {
                            if (selectedIds.isNotEmpty()) {
                                if (item.id in selectedIds) selectedIds.remove(item.id) else selectedIds.add(item.id)
                            } else {
                                onOpenViewer(item.id, albumId)
                            }
                        },
                        onLongClick = {
                            if (item.id in selectedIds) selectedIds.remove(item.id) else selectedIds.add(item.id)
                        }
                    )
                }
            }
        }
    }

    if (showManageSheet) {
        ModalBottomSheet(onDismissRequest = { showManageSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Manage \"$title\"", style = MaterialTheme.typography.titleLarge)
                if (isFolder) {
                    Text(
                        "Physical Device Folder Controls",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ExclusionToggleRow("Pin Folder", folderConfig.isPinned) {
                        viewModel.updateFolderConfig(folderConfig.copy(isPinned = it))
                    }
                    ExclusionToggleRow("Hide Folder from Gallery", folderConfig.isHidden) {
                        viewModel.updateFolderConfig(folderConfig.copy(isHidden = it))
                    }
                    ExclusionToggleRow("Exclude from Photos Timeline", folderConfig.excludeTimeline) {
                        viewModel.updateFolderConfig(folderConfig.copy(excludeTimeline = it))
                    }
                    ExclusionToggleRow("Exclude from Search", folderConfig.excludeSearch) {
                        viewModel.updateFolderConfig(folderConfig.copy(excludeSearch = it))
                    }
                    ExclusionToggleRow("Exclude from Memories", folderConfig.excludeMemories) {
                        viewModel.updateFolderConfig(folderConfig.copy(excludeMemories = it))
                    }
                    ExclusionToggleRow("Exclude from Intelligent Indexing", folderConfig.excludeIndexing) {
                        viewModel.updateFolderConfig(folderConfig.copy(excludeIndexing = it))
                    }
                    ExclusionToggleRow("Exclude from Backup", folderConfig.excludeBackup) {
                        viewModel.updateFolderConfig(folderConfig.copy(excludeBackup = it))
                    }
                }
                if (isVirtual && virtualId != null) {
                    Button(
                        onClick = {
                            viewModel.deleteVirtualAlbum(virtualId)
                            showManageSheet = false
                            onBack()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Virtual Album (Keeps Original Media)")
                    }
                }
                if (albumId.startsWith("pinned_") && items.isNotEmpty()) {
                    OutlinedButton(onClick = {
                        viewModel.setPinnedAlbumCover(albumId, items.random().uri)
                        showManageSheet = false
                    }) {
                        Text("Pick Different Cover Photo")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ExclusionToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SlideshowOverlay(
    items: List<MediaItem>,
    onClose: () -> Unit
) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    var index by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var intervalSec by remember { mutableIntStateOf(3) }
    var shuffle by remember { mutableStateOf(false) }

    LaunchedEffect(isPlaying, intervalSec, shuffle, items.size) {
        while (isPlaying && items.isNotEmpty()) {
            kotlinx.coroutines.delay(intervalSec * 1000L)
            index = if (shuffle) (items.indices).random() else (index + 1) % items.size
        }
    }

    val current = items.getOrNull(index) ?: return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(0.dp)
    ) {
        coil.compose.AsyncImage(
            model = current.uri,
            contentDescription = current.displayName,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            FilledTonalIconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Exit slideshow")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { shuffle = !shuffle }) {
                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                FilledTonalIconButton(onClick = { intervalSec = if (intervalSec >= 7) 2 else intervalSec + 2 }) {
                    Text("${intervalSec}s", style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalIconButton(onClick = { isPlaying = !isPlaying }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Pause or resume")
                }
            }
        }
    }
}
