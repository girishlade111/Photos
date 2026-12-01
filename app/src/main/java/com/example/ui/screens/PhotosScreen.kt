package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.UserPreferences
import com.example.data.model.MediaItem
import com.example.data.model.SortOrder
import com.example.data.model.TimelineMode
import com.example.ui.components.EmptyGalleryState
import com.example.ui.components.MediaGridTile
import com.example.ui.viewmodel.LuminaViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class DaySection(
    val dateKey: String,
    val title: String,
    val subtitle: String,
    val locationSummary: String,
    val items: List<MediaItem>
)

private data class MonthSummary(
    val key: String,
    val year: Int,
    val month: Int,
    val label: String,
    val photoCount: Int,
    val videoCount: Int,
    val highlights: List<MediaItem>
)

private data class YearSummary(
    val year: Int,
    val photoCount: Int,
    val videoCount: Int,
    val highlights: List<MediaItem>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    viewModel: LuminaViewModel,
    hasPermission: Boolean,
    isPartialAccess: Boolean,
    onRequestPermission: () -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onOpenViewer: (Long) -> Unit,
    onOpenAlbumDetail: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenCompare: () -> Unit,
    onRequestTrash: (List<MediaItem>) -> Unit,
    onMoveToVault: (List<MediaItem>) -> Unit,
    onPrivateShare: (MediaItem) -> Unit
) {
    val media by viewModel.visibleMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val selectedIds by viewModel.selectedMediaIds.collectAsState()
    val isLoading by viewModel.isLoadingMedia.collectAsState()
    val indexing by viewModel.indexingProgress.collectAsState()
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()

    val inSelectionMode = selectedIds.isNotEmpty()
    var showSortSheet by remember { mutableStateOf(false) }
    var showGridSheet by remember { mutableStateOf(false) }
    var showJumpDateDialog by remember { mutableStateOf(false) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    // Preserve visible anchor item when changing grid columns (1..8)
    var anchorMediaId by remember { mutableStateOf<Long?>(null) }
    val daySections = remember(media) { buildDaySections(media) }
    val monthSummaries = remember(media) { buildMonthSummaries(media) }
    val yearSummaries = remember(media) { buildYearSummaries(media) }

    LaunchedEffect(prefs.photosGridColumns) {
        val anchor = anchorMediaId ?: return@LaunchedEffect
        val flatIndex = findGridIndexForMedia(daySections, prefs.timelineMode, anchor)
        if (flatIndex >= 0) {
            gridState.scrollToItem(flatIndex)
        }
    }

    var pinchAccumulator by remember { mutableFloatStateOf(1f) }

    Scaffold(
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    title = { Text("${selectedIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.batchSetFavorite(selectedIds, true) }) {
                            Icon(Icons.Filled.FavoriteBorder, contentDescription = "Favorite selected")
                        }
                        IconButton(onClick = { showAddToAlbumDialog = true }) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = "Add to album")
                        }
                        if (selectedIds.size in 2..4) {
                            IconButton(onClick = {
                                viewModel.setCompareItems(selectedIds.toList())
                                viewModel.clearSelection()
                                onOpenCompare()
                            }) {
                                Icon(Icons.Filled.Compare, contentDescription = "Compare photos")
                            }
                        }
                        IconButton(onClick = {
                            val chosen = media.filter { it.id in selectedIds }
                            onMoveToVault(chosen)
                            viewModel.clearSelection()
                        }) {
                            Icon(Icons.Filled.Lock, contentDescription = "Move to Private Locker")
                        }
                        IconButton(onClick = {
                            val chosen = media.filter { it.id in selectedIds }
                            onRequestTrash(chosen)
                            viewModel.clearSelection()
                        }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Move to Recently Deleted")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Lumina",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (prefs.offlineMode) {
                                Text(
                                    text = "Offline Privacy Mode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else if (indexing.isRunning) {
                                Text(
                                    text = "Local index ${indexing.processed}/${indexing.total}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showGridSheet = true },
                            modifier = Modifier.testTag("grid_density_button")
                        ) {
                            Icon(Icons.Filled.GridView, contentDescription = "Grid columns (${prefs.photosGridColumns})")
                        }
                        IconButton(
                            onClick = { showSortSheet = true },
                            modifier = Modifier.testTag("sort_filter_button")
                        ) {
                            Icon(Icons.Filled.Sort, contentDescription = "Sort and timeline options")
                        }
                        IconButton(
                            onClick = onOpenBackup,
                            modifier = Modifier.testTag("topbar_backup_button")
                        ) {
                            Icon(
                                imageVector = if (prefs.offlineMode) Icons.Outlined.CloudOff else Icons.Outlined.CloudDone,
                                contentDescription = "Backup and Restore"
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("topbar_settings_button")
                        ) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Timeline Mode Selector Bar (Years | Months | Days | All) + Jump to Date + Column badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    val modes = listOf(
                        TimelineMode.YEARS to "Years",
                        TimelineMode.MONTHS to "Months",
                        TimelineMode.DAYS to "Days",
                        TimelineMode.ALL to "All"
                    )
                    modes.forEachIndexed { idx, (mode, label) ->
                        SegmentedButton(
                            selected = prefs.timelineMode == mode,
                            onClick = { viewModel.updatePreferences { it.copy(timelineMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                            modifier = Modifier.testTag("timeline_mode_${mode.name.lowercase()}")
                        ) {
                            Text(label, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = { showJumpDateDialog = true },
                    modifier = Modifier.size(40.dp).testTag("jump_date_button")
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = "Jump to date", modifier = Modifier.size(20.dp))
                }
            }

            // Android 14+ Partial Photo Access Info Bar
            AnimatedVisibility(visible = isPartialAccess) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Showing selected photos only.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRequestPermission) { Text("Manage") }
                    }
                }
            }

            // Main Content
            when {
                !hasPermission && media.isEmpty() -> {
                    EmptyGalleryState(
                        icon = Icons.Outlined.PhotoLibrary,
                        title = "Your Private Local Gallery",
                        subtitle = "Lumina works 100% offline. Grant device media access to browse folders, or pick specific photos with zero storage permissions.",
                        primaryActionLabel = "Grant Media Access",
                        onPrimaryAction = onRequestPermission,
                        secondaryActionLabel = "Import via Photo Picker",
                        onSecondaryAction = onLaunchPhotoPicker,
                        modifier = Modifier.weight(1f)
                    )
                }
                isLoading && media.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                media.isEmpty() -> {
                    EmptyGalleryState(
                        icon = Icons.Outlined.Collections,
                        title = "No Photos or Videos Yet",
                        subtitle = "Take photos with your camera or import media via Android Photo Picker to get started.",
                        primaryActionLabel = "Import via Photo Picker",
                        onPrimaryAction = onLaunchPhotoPicker,
                        secondaryActionLabel = "Refresh Library",
                        onSecondaryAction = { viewModel.refreshLibrary() },
                        modifier = Modifier.weight(1f)
                    )
                }
                prefs.timelineMode == TimelineMode.YEARS -> {
                    YearsTimelineView(
                        years = yearSummaries,
                        onOpenYear = { yr -> onOpenAlbumDetail("year_$yr", "$yr Photos & Videos") },
                        modifier = Modifier.weight(1f)
                    )
                }
                prefs.timelineMode == TimelineMode.MONTHS -> {
                    MonthsTimelineView(
                        months = monthSummaries,
                        onOpenMonth = { m -> onOpenAlbumDetail("month_${m.year}_${m.month}", m.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
                else -> {
                    // DAYS or ALL with Pinch-to-Zoom 1..8 columns & anchor preservation
                    val spacing = prefs.gridSpacingMode.dpValue.dp
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .pointerInput(prefs.photosGridColumns) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    if (zoom != 1f) {
                                        pinchAccumulator *= zoom
                                        if (pinchAccumulator > 1.28f) {
                                            // Pinch out (zoom in) -> fewer, larger thumbnails
                                            pinchAccumulator = 1f
                                            val firstIdx = gridState.firstVisibleItemIndex
                                            anchorMediaId = resolveAnchorMediaId(daySections, prefs.timelineMode, firstIdx)
                                            val nextCols = (prefs.photosGridColumns - 1).coerceIn(1, 8)
                                            if (nextCols != prefs.photosGridColumns) {
                                                viewModel.updatePreferences { it.copy(photosGridColumns = nextCols) }
                                            }
                                        } else if (pinchAccumulator < 0.76f) {
                                            // Pinch in (zoom out) -> more, smaller thumbnails
                                            pinchAccumulator = 1f
                                            val firstIdx = gridState.firstVisibleItemIndex
                                            anchorMediaId = resolveAnchorMediaId(daySections, prefs.timelineMode, firstIdx)
                                            val nextCols = (prefs.photosGridColumns + 1).coerceIn(1, 8)
                                            if (nextCols != prefs.photosGridColumns) {
                                                viewModel.updatePreferences { it.copy(photosGridColumns = nextCols) }
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(prefs.photosGridColumns.coerceIn(1, 8)),
                            contentPadding = PaddingValues(
                                start = spacing,
                                end = spacing,
                                top = 4.dp,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            verticalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxSize().testTag("photos_media_grid")
                        ) {
                            if (prefs.timelineMode == TimelineMode.DAYS && prefs.showDateHeadings) {
                                daySections.forEach { section ->
                                    item(
                                        key = "hdr_${section.dateKey}",
                                        span = { GridItemSpan(maxLineSpan) }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = section.title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                                val sub = listOfNotNull(
                                                    section.subtitle.takeIf { it.isNotBlank() },
                                                    section.locationSummary.takeIf { it.isNotBlank() }
                                                ).joinToString(" • ")
                                                if (sub.isNotBlank()) {
                                                    Text(
                                                        text = sub,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${section.items.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    items(section.items, key = { it.id }) { item ->
                                        MediaGridTile(
                                            item = item,
                                            prefs = prefs,
                                            isSelected = item.id in selectedIds,
                                            inSelectionMode = inSelectionMode,
                                            onClick = {
                                                if (inSelectionMode) viewModel.toggleSelection(item.id)
                                                else onOpenViewer(item.id)
                                            },
                                            onLongClick = { viewModel.toggleSelection(item.id) }
                                        )
                                    }
                                }
                            } else {
                                items(media, key = { it.id }) { item ->
                                    MediaGridTile(
                                        item = item,
                                        prefs = prefs,
                                        isSelected = item.id in selectedIds,
                                        inSelectionMode = inSelectionMode,
                                        onClick = {
                                            if (inSelectionMode) viewModel.toggleSelection(item.id)
                                            else onOpenViewer(item.id)
                                        },
                                        onLongClick = { viewModel.toggleSelection(item.id) }
                                    )
                                }
                            }
                        }

                        // Compact Column Density Indicator Pill on bottom-right
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            shape = CircleShape,
                            tonalElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(14.dp)
                                .clickable { showGridSheet = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(5.dp))
                                Text("${prefs.photosGridColumns} col", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    // Adjustable Grid Sheet (1..8 columns, aspect style, spacing, badges)
    if (showGridSheet) {
        ModalBottomSheet(onDismissRequest = { showGridSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Grid Density & Layout", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Pinch anywhere on the gallery or choose 1–8 columns per row. Current viewing position is preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                Text("Columns per row: ${prefs.photosGridColumns}", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = prefs.photosGridColumns.toFloat(),
                    onValueChange = { v ->
                        val next = v.toInt().coerceIn(1, 8)
                        anchorMediaId = resolveAnchorMediaId(daySections, prefs.timelineMode, gridState.firstVisibleItemIndex)
                        viewModel.updatePreferences { it.copy(photosGridColumns = next) }
                    },
                    valueRange = 1f..8f,
                    steps = 6,
                    modifier = Modifier.testTag("grid_columns_slider")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(1, 2, 3, 4, 5, 6, 7, 8).forEach { col ->
                        FilterChip(
                            selected = prefs.photosGridColumns == col,
                            onClick = {
                                anchorMediaId = resolveAnchorMediaId(daySections, prefs.timelineMode, gridState.firstVisibleItemIndex)
                                viewModel.updatePreferences { it.copy(photosGridColumns = col) }
                            },
                            label = { Text("$col") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.data.model.GridLayoutStyle.entries.forEach { style ->
                        FilterChip(
                            selected = prefs.gridLayoutStyle == style,
                            onClick = { viewModel.updatePreferences { it.copy(gridLayoutStyle = style) } },
                            label = { Text(if (style == com.example.data.model.GridLayoutStyle.SQUARE) "Square" else "Original Aspect") }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.data.model.GridSpacingMode.entries.forEach { sp ->
                        FilterChip(
                            selected = prefs.gridSpacingMode == sp,
                            onClick = { viewModel.updatePreferences { it.copy(gridSpacingMode = sp) } },
                            label = { Text(sp.name.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Sort Options Sheet
    if (showSortSheet) {
        ModalBottomSheet(onDismissRequest = { showSortSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Sort Timeline", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                SortOrder.entries.forEach { order ->
                    ListItem(
                        headlineContent = { Text(order.label) },
                        leadingContent = {
                            RadioButton(
                                selected = prefs.sortOrder == order,
                                onClick = {
                                    viewModel.updatePreferences { it.copy(sortOrder = order) }
                                    showSortSheet = false
                                }
                            )
                        },
                        modifier = Modifier.clickable {
                            viewModel.updatePreferences { it.copy(sortOrder = order) }
                            showSortSheet = false
                        }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ListItem(
                    headlineContent = { Text("Import Specific Media (Photo Picker)") },
                    supportingContent = { Text("Add photos or videos without broad permissions") },
                    leadingContent = { Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showSortSheet = false
                        onLaunchPhotoPicker()
                    }
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Jump to Year / Date Dialog
    if (showJumpDateDialog) {
        val years = remember(yearSummaries) { yearSummaries.map { it.year } }
        AlertDialog(
            onDismissRequest = { showJumpDateDialog = false },
            title = { Text("Jump to Year or Month") },
            text = {
                if (years.isEmpty()) {
                    Text("No dated media available yet.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(yearSummaries) { ys ->
                            ListItem(
                                headlineContent = { Text("${ys.year}", fontWeight = FontWeight.Bold) },
                                supportingContent = { Text("${ys.photoCount} photos • ${ys.videoCount} videos") },
                                trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                                modifier = Modifier.clickable {
                                    showJumpDateDialog = false
                                    onOpenAlbumDetail("year_${ys.year}", "${ys.year}")
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showJumpDateDialog = false }) { Text("Close") }
            }
        )
    }

    // Add selected items to a Virtual Album
    if (showAddToAlbumDialog) {
        var newAlbumName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddToAlbumDialog = false },
            title = { Text("Add ${selectedIds.size} item(s) to Album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newAlbumName,
                        onValueChange = { newAlbumName = it },
                        label = { Text("New virtual album name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (newAlbumName.isNotBlank()) {
                        Button(onClick = {
                            viewModel.createVirtualAlbum(newAlbumName)
                            newAlbumName = ""
                        }) { Text("Create Album") }
                    }
                    HorizontalDivider()
                    val manualAlbums = virtualAlbums.filter { !it.isSmartAlbum }
                    if (manualAlbums.isEmpty()) {
                        Text("Create a virtual album above to organize without duplicating files.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        manualAlbums.forEach { va ->
                            ListItem(
                                headlineContent = { Text(va.name) },
                                leadingContent = { Icon(Icons.Outlined.PhotoAlbum, contentDescription = null) },
                                modifier = Modifier.clickable {
                                    viewModel.addMediaToVirtualAlbum(va.id, selectedIds)
                                    showAddToAlbumDialog = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddToAlbumDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun YearsTimelineView(
    years: List<YearSummary>,
    onOpenYear: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(years, key = { it.year }) { ys ->
            Card(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clickable { onOpenYear(ys.year) }
                    .testTag("year_card_${ys.year}")
            ) {
                Box(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxSize()) {
                        ys.highlights.take(3).forEach { item ->
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp)
                    ) {
                        Text(
                            text = "${ys.year}",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        Text(
                            text = "${ys.photoCount} photos • ${ys.videoCount} videos",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthsTimelineView(
    months: List<MonthSummary>,
    onOpenMonth: (MonthSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 165.dp),
        contentPadding = PaddingValues(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(months, key = { it.key }) { ms ->
            Card(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clickable { onOpenMonth(ms) }
                    .testTag("month_card_${ms.key}")
            ) {
                Box(Modifier.fillMaxSize()) {
                    ms.highlights.firstOrNull()?.let { cover ->
                        AsyncImage(
                            model = cover.uri,
                            contentDescription = ms.label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))
                            )
                    )
                    Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                        Text(ms.label, style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(
                            "${ms.photoCount + ms.videoCount} items",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }
    }
}

private fun buildDaySections(media: List<MediaItem>): List<DaySection> {
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val titleFmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
    val todayKey = keyFmt.format(Date())
    val yesterdayKey = keyFmt.format(Date(System.currentTimeMillis() - 86_400_000L))

    return media.groupBy { keyFmt.format(Date(it.effectiveDateMillis)) }.map { (key, list) ->
        val first = list.first()
        val label = when (key) {
            todayKey -> "Today"
            yesterdayKey -> "Yesterday"
            else -> titleFmt.format(Date(first.effectiveDateMillis))
        }
        val places = list.mapNotNull { it.placeLabel }.distinct().take(2).joinToString(", ")
        val dateNote = if (list.any { it.hasCaptureDate }) "" else "Date added"
        DaySection(
            dateKey = key,
            title = label,
            subtitle = dateNote,
            locationSummary = places,
            items = list
        )
    }
}

private fun buildMonthSummaries(media: List<MediaItem>): List<MonthSummary> {
    val labelFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    return media.groupBy { item ->
        val c = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
        c.get(Calendar.YEAR) to c.get(Calendar.MONTH)
    }.map { (ym, list) ->
        val (yr, mo) = ym
        val c = Calendar.getInstance().apply { set(yr, mo, 1) }
        MonthSummary(
            key = "${yr}_$mo",
            year = yr,
            month = mo,
            label = labelFmt.format(c.time),
            photoCount = list.count { !it.isVideo },
            videoCount = list.count { it.isVideo },
            highlights = list.take(4)
        )
    }.sortedWith(compareByDescending<MonthSummary> { it.year }.thenByDescending { it.month })
}

private fun buildYearSummaries(media: List<MediaItem>): List<YearSummary> {
    return media.groupBy { item ->
        Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }.get(Calendar.YEAR)
    }.map { (yr, list) ->
        YearSummary(
            year = yr,
            photoCount = list.count { !it.isVideo },
            videoCount = list.count { it.isVideo },
            highlights = list.take(4)
        )
    }.sortedByDescending { it.year }
}

private fun resolveAnchorMediaId(sections: List<DaySection>, mode: TimelineMode, gridIndex: Int): Long? {
    if (mode != TimelineMode.DAYS) return null
    var cursor = 0
    for (sec in sections) {
        if (gridIndex == cursor) return sec.items.firstOrNull()?.id
        cursor++
        if (gridIndex < cursor + sec.items.size) {
            return sec.items[(gridIndex - cursor).coerceIn(0, sec.items.lastIndex)].id
        }
        cursor += sec.items.size
    }
    return null
}

private fun findGridIndexForMedia(sections: List<DaySection>, mode: TimelineMode, targetId: Long): Int {
    if (mode != TimelineMode.DAYS) return -1
    var cursor = 0
    for (sec in sections) {
        cursor++ // header
        val idx = sec.items.indexOfFirst { it.id == targetId }
        if (idx >= 0) return cursor + idx
        cursor += sec.items.size
    }
    return -1
}
