package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.MemoryCollectionEntity
import com.example.data.local.PersonGroupEntity
import com.example.data.local.SmartCategoryEntity
import com.example.data.model.LocationCluster
import com.example.data.model.MediaItem
import com.example.ui.components.EmptyGalleryState
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.delay

// =========================================================================
// 1. MAP & PLACES (Offline Coordinate Map + Manual Place Labels)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapAlbumScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Long) -> Unit
) {
    val clusters by viewModel.locationClusters.collectAsState()
    val allMedia by viewModel.visibleMedia.collectAsState()
    var selectedCluster by remember { mutableStateOf<LocationCluster?>(null) }
    var showUnknownLocationDialog by remember { mutableStateOf(false) }

    val unknownMedia = remember(allMedia) {
        allMedia.filter { it.latitude == null && it.longitude == null && it.placeLabel.isNullOrBlank() }
    }

    var mapZoom by remember { mutableFloatStateOf(1f) }
    var mapPan by remember { mutableStateOf(Offset.Zero) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val axisLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text("Map")
                        Text(
                            "${clusters.size} place${if (clusters.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("map_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (unknownMedia.isNotEmpty()) {
                        TextButton(onClick = { showUnknownLocationDialog = true }) {
                            Text("Add place")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Theme-Aware Offline Coordinate Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            mapZoom = (mapZoom * zoom).coerceIn(1f, 4f)
                            mapPan = if (mapZoom > 1.05f) mapPan + pan else Offset.Zero
                        }
                    }
                    .testTag("offline_map_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cols = 12
                    val rows = 6
                    for (c in 1 until cols) {
                        val x = size.width * c / cols
                        drawLine(gridLineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (r in 1 until rows) {
                        val y = size.height * r / rows
                        drawLine(gridLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    drawLine(axisLineColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 1.5f)
                    drawLine(axisLineColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 1.5f)

                    clusters.filter { !it.isManualLabel || (it.centerLat != 0.0 || it.centerLon != 0.0) }.forEach { cl ->
                        val nx = ((cl.centerLon + 180.0) / 360.0).toFloat().coerceIn(0.05f, 0.95f)
                        val ny = ((90.0 - cl.centerLat) / 180.0).toFloat().coerceIn(0.08f, 0.92f)
                        val px = (nx * size.width - size.width / 2f) * mapZoom + size.width / 2f + mapPan.x
                        val py = (ny * size.height - size.height / 2f) * mapZoom + size.height / 2f + mapPan.y
                        val isSel = selectedCluster?.id == cl.id
                        val radius = (8f + cl.items.size.coerceAtMost(20) * 0.6f)
                        drawCircle(
                            color = if (isSel) tertiaryColor else primaryColor,
                            radius = radius,
                            center = Offset(px, py)
                        )
                        drawCircle(
                            color = surfaceColor,
                            radius = radius + 3f,
                            center = Offset(px, py),
                            style = Stroke(width = 2.5f)
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                ) {
                    Text(
                        text = if (clusters.isEmpty()) "No location pins yet"
                        else "Pinch to zoom • Select a place below",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                if (mapZoom > 1.05f) {
                    FilledTonalIconButton(
                        onClick = { mapZoom = 1f; mapPan = Offset.Zero },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp)
                    ) {
                        Icon(Icons.Filled.MyLocation, contentDescription = "Reset zoom", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (clusters.isEmpty()) {
                EmptyGalleryState(
                    icon = Icons.Outlined.Map,
                    title = "No locations yet",
                    subtitle = "Photos with GPS data or manual place labels appear here.",
                    primaryActionLabel = if (unknownMedia.isNotEmpty()) "Label a photo" else null,
                    onPrimaryAction = if (unknownMedia.isNotEmpty()) ({ showUnknownLocationDialog = true }) else null,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(clusters, key = { it.id }) { cluster ->
                        val expanded = selectedCluster?.id == cluster.id
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (expanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedCluster = if (expanded) null else cluster }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (cluster.isManualLabel) Icons.Outlined.Bookmark else Icons.Outlined.Place,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cluster.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${cluster.photoCount} photos • ${cluster.videoCount} videos",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = null
                                    )
                                }
                                if (expanded) {
                                    Spacer(Modifier.height(10.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(cluster.items, key = { it.id }) { item ->
                                            AsyncImage(
                                                model = item.uri,
                                                contentDescription = item.displayName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(84.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { onOpenViewer(item.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUnknownLocationDialog) {
        var placeLabel by remember { mutableStateOf("") }
        var pickedItem by remember { mutableStateOf<MediaItem?>(unknownMedia.firstOrNull()) }
        AlertDialog(
            onDismissRequest = { showUnknownLocationDialog = false },
            title = { Text("Add place label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = placeLabel,
                        onValueChange = { placeLabel = it },
                        label = { Text("Place name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(unknownMedia.take(12), key = { it.id }) { item ->
                            val sel = pickedItem?.id == item.id
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (sel) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                                    .clickable { pickedItem = item }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = placeLabel.isNotBlank() && pickedItem != null,
                    onClick = {
                        pickedItem?.let { item ->
                            viewModel.updateMediaMetadata(item.id, placeLabel = placeLabel.trim())
                        }
                        showUnknownLocationDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showUnknownLocationDialog = false }) { Text("Cancel") }
            }
        )
    }
}

// =========================================================================
// 2. PEOPLE & PETS
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeoplePetsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenAlbumDetail: (String, String) -> Unit
) {
    val groups by viewModel.personGroups.collectAsState()
    val refs by viewModel.personMediaRefs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val indexing by viewModel.indexingProgress.collectAsState()

    var showPetsTab by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<PersonGroupEntity?>(null) }
    var mergingSource by remember { mutableStateOf<PersonGroupEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }

    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val countMap = remember(refs) { refs.groupingBy { it.groupId }.eachCount() }
    val coverMap = remember(refs, mediaById) {
        refs.groupBy { it.groupId }.mapValues { (_, list) ->
            list.firstNotNullOfOrNull { mediaById[it.mediaId]?.uri }
        }
    }

    val displayed = remember(groups, showPetsTab, showHidden) {
        groups.filter { it.isPet == showPetsTab && (showHidden || !it.isHidden) }
            .sortedWith(compareByDescending<PersonGroupEntity> { it.isMe }.thenByDescending { countMap[it.id] ?: 0 })
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("People & Pets") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("people_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Outlined.PersonAdd, contentDescription = "Add person or pet")
                    }
                    IconButton(onClick = { showHidden = !showHidden }) {
                        Icon(
                            if (showHidden) Icons.Filled.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = "Show hidden groups"
                        )
                    }
                    IconButton(onClick = { showEraseDialog = true }) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Reset face groups")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SegmentedButton(
                    selected = !showPetsTab,
                    onClick = { showPetsTab = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) { Text("People (${groups.count { !it.isPet && !it.isHidden }})") }
                SegmentedButton(
                    selected = showPetsTab,
                    onClick = { showPetsTab = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) { Text("Pets (${groups.count { it.isPet && !it.isHidden }})") }
            }

            if (indexing.isRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                Text(
                    "Organizing (${indexing.processed}/${indexing.total})...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (displayed.isEmpty()) {
                EmptyGalleryState(
                    icon = if (showPetsTab) Icons.Outlined.Pets else Icons.Outlined.Face,
                    title = if (showPetsTab) "No pets yet" else "No people yet",
                    subtitle = "Scan your library to group faces locally, or add a group.",
                    primaryActionLabel = "Scan library",
                    onPrimaryAction = { viewModel.rebuildLocalIndexes() },
                    secondaryActionLabel = if (showPetsTab) "Add pet" else "Add person",
                    onSecondaryAction = { showCreateDialog = true },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f).testTag("people_pets_grid")
                ) {
                    items(displayed, key = { it.id }) { grp ->
                        val title = grp.name.ifBlank { if (grp.isPet) "Pet #${grp.id}" else "Person #${grp.id}" }
                        val cnt = countMap[grp.id] ?: 0
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenAlbumDetail("person_${grp.id}", title) }
                                .padding(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(88.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .then(if (grp.isMe) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                val cover = coverMap[grp.id]
                                if (cover != null) {
                                    AsyncImage(
                                        model = cover,
                                        contentDescription = title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        if (grp.isPet) Icons.Outlined.Pets else Icons.Outlined.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (grp.isMe) "$title (Me)" else title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$cnt photo${if (cnt == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row {
                                IconButton(onClick = { editingGroup = grp }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Rename", modifier = Modifier.size(16.dp))
                                }
                                if (displayed.size > 1) {
                                    IconButton(onClick = { mergingSource = grp }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Outlined.Merge, contentDescription = "Merge", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingGroup?.let { grp ->
        var name by remember(grp.id) { mutableStateOf(grp.name) }
        var nick by remember(grp.id) { mutableStateOf(grp.nickname) }
        var isMe by remember(grp.id) { mutableStateOf(grp.isMe) }
        AlertDialog(
            onDismissRequest = { editingGroup = null },
            title = { Text("Edit ${if (grp.isPet) "pet" else "person"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = nick, onValueChange = { nick = it }, label = { Text("Nickname") }, singleLine = true)
                    if (!grp.isPet) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isMe, onCheckedChange = { isMe = it })
                            Text("Mark as Me")
                        }
                    }
                    OutlinedButton(onClick = {
                        viewModel.toggleHidePersonGroup(grp)
                        editingGroup = null
                    }) { Text(if (grp.isHidden) "Show group" else "Hide group") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renamePersonGroup(grp, name, nick, isMe)
                    editingGroup = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingGroup = null }) { Text("Cancel") } }
        )
    }

    mergingSource?.let { src ->
        val targets = displayed.filter { it.id != src.id }
        AlertDialog(
            onDismissRequest = { mergingSource = null },
            title = { Text("Merge into...") },
            text = {
                Column {
                    targets.forEach { tgt ->
                        ListItem(
                            headlineContent = { Text(tgt.name.ifBlank { "Group #${tgt.id}" }) },
                            supportingContent = { Text("${countMap[tgt.id] ?: 0} photos") },
                            modifier = Modifier.clickable {
                                viewModel.mergePersonGroups(src.id, tgt.id)
                                mergingSource = null
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { mergingSource = null }) { Text("Cancel") } }
        )
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Add ${if (showPetsTab) "pet" else "person"}") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") }, singleLine = true)
            },
            confirmButton = {
                Button(enabled = newName.isNotBlank(), onClick = {
                    viewModel.createCustomPersonGroup(newName, isPet = showPetsTab)
                    showCreateDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEraseDialog) {
        AlertDialog(
            onDismissRequest = { showEraseDialog = false },
            title = { Text("Reset ${if (showPetsTab) "pet" else "face"} groups?") },
            text = { Text("This clears local grouping metadata. Your original photos are never modified.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.eraseFaceData(isPet = showPetsTab)
                        showEraseDialog = false
                    }
                ) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { showEraseDialog = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================
// 3. SMART CATEGORIES
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartCategoriesScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenAlbumDetail: (String, String) -> Unit
) {
    val categories by viewModel.smartCategories.collectAsState()
    val refs by viewModel.smartCategoryRefs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()

    var selectedGroup by remember { mutableStateOf("All") }
    var showCreateCatDialog by remember { mutableStateOf(false) }

    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val counts = remember(refs) { refs.groupingBy { it.categoryId }.eachCount() }
    val covers = remember(refs, mediaById) {
        refs.groupBy { it.categoryId }.mapValues { (_, list) ->
            list.firstNotNullOfOrNull { mediaById[it.mediaId]?.uri }
        }
    }

    val groupTabs = remember(categories) {
        listOf("All") + categories.map { it.groupName }.distinct()
    }
    val visibleCats = remember(categories, selectedGroup, counts) {
        categories
            .filter { !it.isHidden && (selectedGroup == "All" || it.groupName == selectedGroup) }
            .sortedWith(compareByDescending<SmartCategoryEntity> { it.isPinned }.thenByDescending { counts[it.id] ?: 0 })
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Smart Categories") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("smart_cat_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateCatDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Create category")
                    }
                    IconButton(onClick = { viewModel.rebuildLocalIndexes() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rescan")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groupTabs) { g ->
                    FilterChip(selected = selectedGroup == g, onClick = { selectedGroup = g }, label = { Text(g) })
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).testTag("smart_categories_grid")
            ) {
                items(visibleCats, key = { it.id }) { cat ->
                    val count = counts[cat.id] ?: 0
                    val cover = covers[cat.id]
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .height(126.dp)
                            .clickable { onOpenAlbumDetail("category_${cat.id}", cat.name) }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            if (cover != null) {
                                AsyncImage(
                                    model = cover,
                                    contentDescription = cat.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))))
                            }
                            IconButton(
                                onClick = { viewModel.toggleSmartCategoryPin(cat) },
                                modifier = Modifier.align(Alignment.TopEnd).size(36.dp)
                            ) {
                                Icon(
                                    if (cat.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = "Pin category",
                                    tint = if (cat.isPinned) MaterialTheme.colorScheme.primary
                                    else if (cover != null) Color.White
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                Text(
                                    cat.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (cover != null) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "$count item${if (count == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cover != null) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateCatDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateCatDialog = false },
            title = { Text("New category") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    viewModel.createCustomSmartCategory(name)
                    showCreateCatDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateCatDialog = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================
// 4. MEMORIES & STORY VIEWER
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenMemoryStory: (String) -> Unit
) {
    val memories by viewModel.memories.collectAsState()
    val refs by viewModel.memoryMediaRefs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()

    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val activeMemories = remember(memories) { memories.filter { !it.isHidden } }
    var renamingMemory by remember { mutableStateOf<MemoryCollectionEntity?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Memories") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("memories_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (activeMemories.isEmpty()) {
            EmptyGalleryState(
                icon = Icons.Outlined.AutoStories,
                title = "No memories yet",
                subtitle = "Highlights from your library will appear here automatically.",
                primaryActionLabel = "Refresh",
                onPrimaryAction = { viewModel.refreshLibrary() },
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().padding(padding).testTag("memories_list")
            ) {
                items(activeMemories, key = { it.id }) { mem ->
                    val memMediaIds = refs.filter { it.memoryId == mem.id }.sortedBy { it.sortOrder }.map { it.mediaId }
                    val coverUri = (mem.coverMediaId ?: memMediaIds.firstOrNull())?.let { mediaById[it]?.uri?.toString() }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(212.dp)
                            .clickable { onOpenMemoryStory(mem.id) }
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            if (coverUri != null) {
                                AsyncImage(
                                    model = coverUri,
                                    contentDescription = mem.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.78f)))
                                )
                            )
                            Row(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                                IconButton(onClick = { renamingMemory = mem }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Rename", tint = Color.White)
                                }
                                IconButton(onClick = { viewModel.saveMemoryAsAlbum(mem, memMediaIds) }) {
                                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save as album", tint = Color.White)
                                }
                                IconButton(onClick = { viewModel.deleteMemoryCollection(mem.id) }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = Color.White)
                                }
                            }
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                                Text(mem.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${mem.subtitle} • ${memMediaIds.size} item${if (memMediaIds.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    renamingMemory?.let { mem ->
        var txt by remember(mem.id) { mutableStateOf(mem.title) }
        AlertDialog(
            onDismissRequest = { renamingMemory = null },
            title = { Text("Rename memory") },
            text = { OutlinedTextField(value = txt, onValueChange = { txt = it }, singleLine = true) },
            confirmButton = {
                Button(enabled = txt.isNotBlank(), onClick = {
                    viewModel.renameMemory(mem, txt)
                    renamingMemory = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renamingMemory = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun MemoryStoryScreen(
    memoryId: String,
    viewModel: LuminaViewModel,
    onBack: () -> Unit
) {
    val memories by viewModel.memories.collectAsState()
    val refs by viewModel.memoryMediaRefs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()

    val memory = remember(memories, memoryId) { memories.firstOrNull { it.id == memoryId } }
    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val items = remember(refs, mediaById, memoryId) {
        refs.filter { it.memoryId == memoryId }.sortedBy { it.sortOrder }.mapNotNull { mediaById[it.mediaId] }
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }

    LaunchedEffect(isPlaying, currentIndex, items.size) {
        if (isPlaying && items.isNotEmpty()) {
            delay(3500L)
            if (currentIndex < items.lastIndex) currentIndex++ else onBack()
        }
    }

    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("Close", color = Color.White) }
        }
        return
    }

    val active = items[currentIndex.coerceIn(0, items.lastIndex)]
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = active.uri,
            contentDescription = active.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable { if (currentIndex > 0) currentIndex-- })
            Box(Modifier.weight(1f).fillMaxHeight().clickable { if (currentIndex < items.lastIndex) currentIndex++ else onBack() })
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                .statusBarsPadding()
                .padding(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                items.indices.forEach { idx ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (idx <= currentIndex) Color.White else Color.White.copy(alpha = 0.35f))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(memory?.title ?: "Memory", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(active.displayName, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                }
                IconButton(onClick = { isPlaying = !isPlaying }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Pause or play", tint = Color.White)
                }
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}
