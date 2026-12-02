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
// 1. MAP VIRTUAL ALBUM (100% Offline Coordinate Canvas + Manual Place Labels)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Map & Places")
                        Text(
                            "${clusters.size} location group(s) • Offline coordinates",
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
                            Text("Unlabeled (${unknownMedia.size})")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Offline Interactive Coordinate Map Canvas (never fabricates city names)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(Color(0xFF0E232E), Color(0xFF0B141E), Color(0xFF142130)))
                    )
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            mapZoom = (mapZoom * zoom).coerceIn(1f, 4f)
                            mapPan = if (mapZoom > 1.05f) mapPan + pan else Offset.Zero
                        }
                    }
                    .testTag("offline_map_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val gridColor = Color(0xFF2CC2B8).copy(alpha = 0.14f)
                    val cols = 12
                    val rows = 6
                    for (c in 1 until cols) {
                        val x = size.width * c / cols
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (r in 1 until rows) {
                        val y = size.height * r / rows
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    // Equator & Prime Meridian guides
                    drawLine(Color(0xFF2CC2B8).copy(alpha = 0.30f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), strokeWidth = 1.5f)
                    drawLine(Color(0xFF2CC2B8).copy(alpha = 0.30f), Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), strokeWidth = 1.5f)

                    // Plot coordinate pins for geotagged clusters
                    clusters.filter { !it.isManualLabel || (it.centerLat != 0.0 || it.centerLon != 0.0) }.forEach { cl ->
                        val nx = ((cl.centerLon + 180.0) / 360.0).toFloat().coerceIn(0.05f, 0.95f)
                        val ny = ((90.0 - cl.centerLat) / 180.0).toFloat().coerceIn(0.08f, 0.92f)
                        val px = (nx * size.width - size.width / 2f) * mapZoom + size.width / 2f + mapPan.x
                        val py = (ny * size.height - size.height / 2f) * mapZoom + size.height / 2f + mapPan.y
                        val isSel = selectedCluster?.id == cl.id
                        val radius = (8f + cl.items.size.coerceAtMost(20) * 0.6f)
                        drawCircle(
                            color = if (isSel) Color(0xFFF5B759) else Color(0xFF2CC2B8),
                            radius = radius,
                            center = Offset(px, py)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = radius + 3f,
                            center = Offset(px, py),
                            style = Stroke(width = 2f)
                        )
                    }
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                ) {
                    Text(
                        text = if (clusters.isEmpty()) "No EXIF GPS pins detected yet"
                        else "Pinch to zoom • Tap a cluster below to inspect",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (mapZoom > 1.05f) {
                    FilledTonalIconButton(
                        onClick = { mapZoom = 1f; mapPan = Offset.Zero },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp)
                    ) {
                        Icon(Icons.Filled.MyLocation, contentDescription = "Reset map zoom", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (clusters.isEmpty()) {
                EmptyGalleryState(
                    icon = Icons.Outlined.Map,
                    title = "No Geotagged Photos Found",
                    subtitle = "Lumina reads embedded EXIF GPS strictly offline and never invents fake locations. You can manually add a place label in any photo's Info sheet.",
                    primaryActionLabel = if (unknownMedia.isNotEmpty()) "Label Unlocated Photos (${unknownMedia.size})" else null,
                    onPrimaryAction = if (unknownMedia.isNotEmpty()) ({ showUnknownLocationDialog = true }) else null,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(clusters, key = { it.id }) { cluster ->
                        val expanded = selectedCluster?.id == cluster.id
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (expanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            ),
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
                                            .background(MaterialTheme.colorScheme.secondaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (cluster.isManualLabel) Icons.Filled.Bookmark else Icons.Filled.Place,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cluster.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                                                    .size(86.dp)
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
            title = { Text("Add Manual Place Label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Assign an offline place label (e.g. Home, Tokyo Trip) without altering the original file.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = placeLabel,
                        onValueChange = { placeLabel = it },
                        label = { Text("Place Name") },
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
                ) { Text("Save Label") }
            },
            dismissButton = {
                TextButton(onClick = { showUnknownLocationDialog = false }) { Text("Cancel") }
            }
        )
    }
}

// =========================================================================
// 2. PEOPLE & PETS (100% On-Device Grouping, Naming, Merging & Data Erasure)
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
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("People & Pets")
                        Text("100% on-device • Never leaves your phone", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("people_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = "Add person or pet")
                    }
                    IconButton(onClick = { showHidden = !showHidden }) {
                        Icon(
                            if (showHidden) Icons.Filled.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = "Toggle hidden groups"
                        )
                    }
                    IconButton(onClick = { showEraseDialog = true }) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = "Erase local face data")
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
                    "Scanning locally (${indexing.processed}/${indexing.total})...",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (displayed.isEmpty()) {
                EmptyGalleryState(
                    icon = if (showPetsTab) Icons.Outlined.Pets else Icons.Outlined.Face,
                    title = if (showPetsTab) "No Pets Grouped Yet" else "No People Grouped Yet",
                    subtitle = "Lumina runs ML Kit face & pet detection privately on-device. Scan your library or create a manual group.",
                    primaryActionLabel = "Run Local Scan Now",
                    onPrimaryAction = { viewModel.rebuildLocalIndexes() },
                    secondaryActionLabel = if (showPetsTab) "Add Pet Group" else "Add Person Group",
                    onSecondaryAction = { showCreateDialog = true },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(14.dp),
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
                                        if (grp.isPet) Icons.Filled.Pets else Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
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
            title = { Text("Edit ${if (grp.isPet) "Pet" else "Person"}") },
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
                    }) { Text(if (grp.isHidden) "Unhide Group" else "Hide Group") }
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
            title = { Text("Merge \"${src.name.ifBlank { "Group #${src.id}" }}\" Into...") },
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
            title = { Text("Add ${if (showPetsTab) "Pet" else "Person"}") },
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
            title = { Text("Erase Local ${if (showPetsTab) "Pet" else "Facial"} Data?") },
            text = { Text("This deletes all local on-device grouping metadata for ${if (showPetsTab) "pets" else "people"}. Your original photos are never touched.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.eraseFaceData(isPet = showPetsTab)
                        showEraseDialog = false
                    }
                ) { Text("Erase Local Data") }
            },
            dismissButton = { TextButton(onClick = { showEraseDialog = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================
// 3. SMART CATEGORIES (Auto ML Kit + Custom Local Categories)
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
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Smart Categories")
                        Text("On-device scene, object & document classification", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("smart_cat_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateCatDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Create custom category")
                    }
                    IconButton(onClick = { viewModel.rebuildLocalIndexes() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Rescan categories")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groupTabs) { g ->
                    FilterChip(selected = selectedGroup == g, onClick = { selectedGroup = g }, label = { Text(g) })
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).testTag("smart_categories_grid")
            ) {
                items(visibleCats, key = { it.id }) { cat ->
                    val count = counts[cat.id] ?: 0
                    val cover = covers[cat.id]
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))))
                            }
                            IconButton(
                                onClick = { viewModel.toggleSmartCategoryPin(cat) },
                                modifier = Modifier.align(Alignment.TopEnd).size(34.dp)
                            ) {
                                Icon(
                                    if (cat.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = "Pin category",
                                    tint = if (cat.isPinned) Color(0xFFF5B759) else if (cover != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                Text(
                                    cat.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (cover != null) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${cat.groupName} • $count item${if (count == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cover != null) Color.White.copy(alpha = 0.82f) else MaterialTheme.colorScheme.onSurfaceVariant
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
            title = { Text("Create Custom Category") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name") }, singleLine = true)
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
// 4. MEMORIES & FULLSCREEN STORY VIEWER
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
        topBar = {
            TopAppBar(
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
                title = "No Memories Generated Yet",
                subtitle = "Lumina builds private, offline highlights from your photos and videos (On This Day, Weekly Recaps, Favorites) respecting your folder exclusions.",
                primaryActionLabel = "Refresh Library",
                onPrimaryAction = { viewModel.refreshLibrary() },
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize().padding(padding).testTag("memories_list")
            ) {
                items(activeMemories, key = { it.id }) { mem ->
                    val memMediaIds = refs.filter { it.memoryId == mem.id }.sortedBy { it.sortOrder }.map { it.mediaId }
                    val coverUri = (mem.coverMediaId ?: memMediaIds.firstOrNull())?.let { mediaById[it]?.uri?.toString() }
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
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
                                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.85f)))
                                )
                            )
                            Row(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                                IconButton(onClick = { renamingMemory = mem }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Rename memory", tint = Color.White)
                                }
                                IconButton(onClick = { viewModel.saveMemoryAsAlbum(mem, memMediaIds) }) {
                                    Icon(Icons.Filled.BookmarkAdd, contentDescription = "Save as album", tint = Color.White)
                                }
                                IconButton(onClick = { viewModel.deleteMemoryCollection(mem.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete memory", tint = Color.White)
                                }
                            }
                            Column(modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                                Text(mem.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(
                                    "${mem.subtitle} • ${memMediaIds.size} highlight${if (memMediaIds.size == 1) "" else "s"}",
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
            title = { Text("Rename Memory") },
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
            TextButton(onClick = onBack) { Text("Close Story", color = Color.White) }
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
        // Tap Left / Right Zones
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable { if (currentIndex > 0) currentIndex-- })
            Box(Modifier.weight(1f).fillMaxHeight().clickable { if (currentIndex < items.lastIndex) currentIndex++ else onBack() })
        }

        // Top Story Progress Bars & Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                .statusBarsPadding()
                .padding(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                items.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (i <= currentIndex) Color.White else Color.White.copy(alpha = 0.35f))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(memory?.title ?: "Memory", style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(memory?.subtitle ?: "", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                }
                IconButton(onClick = { isPlaying = !isPlaying }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play or pause", tint = Color.White)
                }
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}
