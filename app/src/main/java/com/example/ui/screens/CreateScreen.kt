package com.example.ui.screens

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.engine.CreateStudioEngine
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch

enum class CreateToolType(val title: String, val subtitle: String, val icon: ImageVector, val minItems: Int, val photosOnly: Boolean) {
    COLLAGE("Photo Collage", "2–9 photos, custom spacing, radius & caption", Icons.Filled.Dashboard, 2, true),
    STITCH("Screenshot & Image Stitch", "Vertical or horizontal long-image stitch with overlap removal", Icons.Filled.ViewStream, 2, true),
    PDF("Document to PDF", "Multi-page local PDF creator (A4 / Letter / Fit)", Icons.Filled.PictureAsPdf, 1, true),
    GIF("Animated GIF Maker", "Combine photos into an offline looping GIF89a", Icons.Filled.GifBox, 2, true),
    CONTACT_SHEET("Contact Sheet", "Photographer proof sheet with thumbnails & filenames", Icons.Filled.GridOn, 2, true),
    BATCH_TOOLKIT("Batch Compress / Resize / Watermark", "Bulk convert format, downscale & apply watermark", Icons.Filled.AutoFixHigh, 1, true),
    PHOTO_EDIT_LAUNCH("Pro Photo Editor", "Full darkroom: light, color, filters, markup, privacy blur", Icons.Filled.Tune, 1, true),
    VIDEO_EDIT_LAUNCH("Pro Video Editor", "Trim, split, filters, speed, audio & Media3 export", Icons.Filled.VideoSettings, 1, false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(
    viewModel: LuminaViewModel,
    onOpenPhotoEditor: (Long) -> Unit,
    onOpenVideoEditor: (Long) -> Unit
) {
    val allMedia by viewModel.visibleMedia.collectAsState()
    var activeTool by remember { mutableStateOf<CreateToolType?>(null) }

    val currentTool = activeTool
    if (currentTool != null) {
        CreateToolWorkspace(
            tool = currentTool,
            allMedia = allMedia,
            viewModel = viewModel,
            onBack = { activeTool = null },
            onOpenPhotoEditor = { id ->
                activeTool = null
                onOpenPhotoEditor(id)
            },
            onOpenVideoEditor = { id ->
                activeTool = null
                onOpenVideoEditor(id)
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Create Studio", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("100% offline local media utilities", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().padding(padding).testTag("create_studio_list")
        ) {
            items(CreateToolType.entries) { tool ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeTool = tool }
                        .testTag("create_tool_${tool.name.lowercase()}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(tool.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tool.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateToolWorkspace(
    tool: CreateToolType,
    allMedia: List<MediaItem>,
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenPhotoEditor: (Long) -> Unit,
    onOpenVideoEditor: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val candidates = remember(allMedia, tool) {
        when (tool) {
            CreateToolType.VIDEO_EDIT_LAUNCH -> allMedia.filter { it.isVideo }
            else -> allMedia.filter { !it.isVideo }
        }
    }
    val selected = remember { mutableStateListOf<MediaItem>() }
    var isProcessing by remember { mutableStateOf(false) }

    // Tool-specific options
    var collageSpacing by remember { mutableFloatStateOf(18f) }
    var collageRadius by remember { mutableFloatStateOf(24f) }
    var collageCaption by remember { mutableStateOf("") }
    var collageDarkBg by remember { mutableStateOf(true) }

    var stitchVertical by remember { mutableStateOf(true) }
    var stitchAutoOverlap by remember { mutableStateOf(true) }

    var pdfPageSize by remember { mutableStateOf("A4") }
    var gifDelayMs by remember { mutableFloatStateOf(320f) }

    var batchQuality by remember { mutableFloatStateOf(82f) }
    var batchMaxDim by remember { mutableFloatStateOf(1920f) }
    var batchFormat by remember { mutableStateOf("JPEG") }
    var batchWatermark by remember { mutableStateOf("") }

    androidx.activity.compose.BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tool.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        enabled = selected.size >= tool.minItems && !isProcessing,
                        onClick = {
                            if (tool == CreateToolType.PHOTO_EDIT_LAUNCH) {
                                onOpenPhotoEditor(selected.first().id); return@Button
                            }
                            if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) {
                                onOpenVideoEditor(selected.first().id); return@Button
                            }
                            isProcessing = true
                            scope.launch {
                                val msg = when (tool) {
                                    CreateToolType.COLLAGE -> {
                                        val uri = CreateStudioEngine.createPhotoCollage(
                                            context, viewModel.mediaRepo, selected.toList(),
                                            spacingPx = collageSpacing.toInt(),
                                            cornerRadiusPx = collageRadius,
                                            bgColorInt = if (collageDarkBg) AndroidColor.parseColor("#111622") else AndroidColor.WHITE,
                                            caption = collageCaption
                                        )
                                        if (uri != null) "Collage saved to Pictures/Lumina Collages." else "Failed to export collage."
                                    }
                                    CreateToolType.STITCH -> {
                                        val uri = CreateStudioEngine.stitchImages(
                                            context, viewModel.mediaRepo, selected.toList(),
                                            vertical = stitchVertical,
                                            autoRemoveOverlap = stitchAutoOverlap
                                        )
                                        if (uri != null) "Stitched image saved to Pictures/Lumina Stitched." else "Stitching failed."
                                    }
                                    CreateToolType.PDF -> {
                                        val uri = CreateStudioEngine.createDocumentPdf(
                                            context, viewModel.mediaRepo, selected.toList(),
                                            pageSizePreset = pdfPageSize
                                        )
                                        if (uri != null) "PDF saved to Downloads/Lumina PDFs." else "PDF export failed."
                                    }
                                    CreateToolType.GIF -> {
                                        val uri = CreateStudioEngine.createGifFromPhotos(
                                            context, viewModel.mediaRepo, selected.toList(),
                                            frameDelayMs = gifDelayMs.toInt()
                                        )
                                        if (uri != null) "Animated GIF saved to Pictures/Lumina GIFs." else "GIF encoding failed."
                                    }
                                    CreateToolType.CONTACT_SHEET -> {
                                        val uri = CreateStudioEngine.createContactSheet(context, viewModel.mediaRepo, selected.toList())
                                        if (uri != null) "Contact Sheet saved to Pictures/Lumina Sheets." else "Failed to generate sheet."
                                    }
                                    CreateToolType.BATCH_TOOLKIT -> {
                                        val count = CreateStudioEngine.runBatchPhotoProcess(
                                            context, viewModel.mediaRepo, selected.toList(),
                                            maxDimension = batchMaxDim.toInt(),
                                            quality = batchQuality.toInt(),
                                            format = batchFormat,
                                            watermarkText = batchWatermark
                                        )
                                        "Processed $count photo(s) into Pictures/Lumina Processed."
                                    }
                                    else -> ""
                                }
                                isProcessing = false
                                viewModel.refreshLibrary()
                                viewModel.showBanner(msg)
                                onBack()
                            }
                        },
                        modifier = Modifier.padding(end = 8.dp).testTag("create_execute_button")
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(if (tool == CreateToolType.PHOTO_EDIT_LAUNCH || tool == CreateToolType.VIDEO_EDIT_LAUNCH) "Open" else "Create (${selected.size})")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Contextual Tool Configuration Panel
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Select at least ${tool.minItems} ${if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) "video" else "photo(s)"} below (${selected.size} chosen)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    when (tool) {
                        CreateToolType.COLLAGE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = collageDarkBg, onClick = { collageDarkBg = true }, label = { Text("Obsidian BG") })
                                FilterChip(selected = !collageDarkBg, onClick = { collageDarkBg = false }, label = { Text("White BG") })
                            }
                            OutlinedTextField(
                                value = collageCaption,
                                onValueChange = { collageCaption = it },
                                label = { Text("Optional Caption") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("Spacing: ${collageSpacing.toInt()}px • Radius: ${collageRadius.toInt()}px", style = MaterialTheme.typography.labelSmall)
                            Slider(value = collageSpacing, onValueChange = { collageSpacing = it }, valueRange = 0f..48f)
                        }
                        CreateToolType.STITCH -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = stitchVertical, onClick = { stitchVertical = true }, label = { Text("Vertical Scroll") })
                                FilterChip(selected = !stitchVertical, onClick = { stitchVertical = false }, label = { Text("Horizontal") })
                                FilterChip(selected = stitchAutoOverlap, onClick = { stitchAutoOverlap = !stitchAutoOverlap }, label = { Text("Auto Overlap Trim") })
                            }
                        }
                        CreateToolType.PDF -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("A4", "LETTER", "FIT").forEach { sz ->
                                    FilterChip(selected = pdfPageSize == sz, onClick = { pdfPageSize = sz }, label = { Text(sz) })
                                }
                            }
                        }
                        CreateToolType.GIF -> {
                            Text("Frame Interval: ${gifDelayMs.toInt()} ms (${"%.1f".format(1000f / gifDelayMs)} fps)", style = MaterialTheme.typography.labelSmall)
                            Slider(value = gifDelayMs, onValueChange = { gifDelayMs = it }, valueRange = 100f..1000f)
                        }
                        CreateToolType.BATCH_TOOLKIT -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("JPEG", "PNG", "WEBP").forEach { fmt ->
                                    FilterChip(selected = batchFormat == fmt, onClick = { batchFormat = fmt }, label = { Text(fmt) })
                                }
                            }
                            Text("Max Dimension: ${batchMaxDim.toInt()}px • Quality: ${batchQuality.toInt()}%", style = MaterialTheme.typography.labelSmall)
                            Slider(value = batchQuality, onValueChange = { batchQuality = it }, valueRange = 50f..100f)
                            OutlinedTextField(
                                value = batchWatermark,
                                onValueChange = { batchWatermark = it },
                                label = { Text("Optional Batch Watermark Text") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> {}
                    }
                }
            }

            // Media Selection Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(candidates, key = { it.id }) { item ->
                    val orderIdx = selected.indexOfFirst { it.id == item.id }
                    val isPicked = orderIdx >= 0
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .then(if (isPicked) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                            .clickable {
                                if (tool == CreateToolType.PHOTO_EDIT_LAUNCH || tool == CreateToolType.VIDEO_EDIT_LAUNCH) {
                                    selected.clear()
                                    selected.add(item)
                                } else {
                                    if (isPicked) selected.removeAt(orderIdx) else selected.add(item)
                                }
                            }
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isPicked) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${orderIdx + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
