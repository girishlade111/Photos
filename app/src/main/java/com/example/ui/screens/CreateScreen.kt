package com.example.ui.screens

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.CreationType
import com.example.data.model.MediaItem
import com.example.engine.CreateStudioEngine
import com.example.ui.components.EmptyGalleryState
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch

enum class CreateToolType(val title: String, val subtitle: String, val icon: ImageVector, val minItems: Int, val photosOnly: Boolean) {
    COLLAGE("Photo Collage", "Combine 2–9 photos with custom layout", Icons.Outlined.AutoAwesomeMosaic, 2, true),
    STITCH("Image Stitch", "Stitch screenshots or photos seamlessly", Icons.Outlined.ViewStream, 2, true),
    PDF("Document to PDF", "Save selected pages as a PDF document", Icons.Outlined.PictureAsPdf, 1, true),
    GIF("Animated GIF", "Turn photos into a looping animation", Icons.Outlined.GifBox, 2, true),
    CONTACT_SHEET("Contact Sheet", "Create a thumbnail proof sheet", Icons.Outlined.GridOn, 2, true),
    BATCH_TOOLKIT("Batch Resize & Convert", "Resize, compress, or watermark multiple photos", Icons.Outlined.AutoFixHigh, 1, true),
    PHOTO_EDIT_LAUNCH("Photo Editor", "Adjust light, color, filters, markup & blur", Icons.Outlined.Tune, 1, true),
    VIDEO_EDIT_LAUNCH("Video Editor", "Trim, split, speed, filters & export MP4", Icons.Outlined.VideoSettings, 1, false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text("Create Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("create_studio_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("create_studio_list")
        ) {
            items(CreateToolType.entries) { tool ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { activeTool = tool }
                        .testTag("create_tool_${tool.name.lowercase()}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                tool.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tool.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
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
    var collageSpacing by remember { mutableFloatStateOf(16f) }
    var collageRadius by remember { mutableFloatStateOf(20f) }
    var collageCaption by remember { mutableStateOf("") }
    var collageDarkBg by remember { mutableStateOf(false) }

    var stitchVertical by remember { mutableStateOf(true) }
    var stitchAutoOverlap by remember { mutableStateOf(true) }

    var pdfPageSize by remember { mutableStateOf("A4") }
    var gifDelayMs by remember { mutableFloatStateOf(320f) }

    var batchQuality by remember { mutableFloatStateOf(85f) }
    var batchMaxDim by remember { mutableFloatStateOf(1920f) }
    var batchFormat by remember { mutableStateOf("JPEG") }
    var batchWatermark by remember { mutableStateOf("") }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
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
                                onOpenPhotoEditor(selected.first().id)
                                return@Button
                            }
                            if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) {
                                onOpenVideoEditor(selected.first().id)
                                return@Button
                            }
                            isProcessing = true
                            val picked = selected.toList()
                            val sourceIds = picked.map { it.id }
                            scope.launch {
                                val msg = when (tool) {
                                    CreateToolType.COLLAGE -> {
                                        val uri = CreateStudioEngine.createPhotoCollage(
                                            context, viewModel.mediaRepo, picked,
                                            spacingPx = collageSpacing.toInt(),
                                            cornerRadiusPx = collageRadius,
                                            bgColorInt = if (collageDarkBg) AndroidColor.parseColor("#131419") else AndroidColor.WHITE,
                                            caption = collageCaption
                                        )
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "Collage (${picked.size} photos)",
                                                mimeType = "image/jpeg",
                                                creationType = CreationType.COLLAGE,
                                                sourceMediaIds = sourceIds,
                                                outputPath = "Pictures/Lumina Collages"
                                            )
                                            "Collage saved and added to Creations."
                                        } else "Failed to create collage."
                                    }
                                    CreateToolType.STITCH -> {
                                        val uri = CreateStudioEngine.stitchImages(
                                            context, viewModel.mediaRepo, picked,
                                            vertical = stitchVertical,
                                            autoRemoveOverlap = stitchAutoOverlap
                                        )
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "Stitched (${picked.size} images)",
                                                mimeType = "image/jpeg",
                                                creationType = CreationType.STITCH,
                                                sourceMediaIds = sourceIds,
                                                outputPath = "Pictures/Lumina Stitched"
                                            )
                                            "Stitched image saved and added to Creations."
                                        } else "Stitching failed."
                                    }
                                    CreateToolType.PDF -> {
                                        val uri = CreateStudioEngine.createDocumentPdf(
                                            context, viewModel.mediaRepo, picked,
                                            pageSizePreset = pdfPageSize
                                        )
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "Document (${picked.size} page${if (picked.size == 1) "" else "s"})",
                                                mimeType = "application/pdf",
                                                creationType = CreationType.PDF,
                                                sourceMediaIds = sourceIds,
                                                outputPath = "Downloads/Lumina PDFs"
                                            )
                                            "PDF saved to Downloads/Lumina PDFs."
                                        } else "PDF export failed."
                                    }
                                    CreateToolType.GIF -> {
                                        val uri = CreateStudioEngine.createGifFromPhotos(
                                            context, viewModel.mediaRepo, picked,
                                            frameDelayMs = gifDelayMs.toInt()
                                        )
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "GIF (${picked.size} frames)",
                                                mimeType = "image/gif",
                                                creationType = CreationType.GIF,
                                                sourceMediaIds = sourceIds,
                                                outputPath = "Pictures/Lumina GIFs"
                                            )
                                            "Animated GIF saved and added to Creations."
                                        } else "GIF encoding failed."
                                    }
                                    CreateToolType.CONTACT_SHEET -> {
                                        val uri = CreateStudioEngine.createContactSheet(context, viewModel.mediaRepo, picked)
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "Contact Sheet (${picked.size})",
                                                mimeType = "image/jpeg",
                                                creationType = CreationType.CONTACT_SHEET,
                                                sourceMediaIds = sourceIds,
                                                outputPath = "Pictures/Lumina Sheets"
                                            )
                                            "Contact sheet saved and added to Creations."
                                        } else "Failed to generate contact sheet."
                                    }
                                    CreateToolType.BATCH_TOOLKIT -> {
                                        val count = CreateStudioEngine.runBatchPhotoProcess(
                                            context, viewModel.mediaRepo, picked,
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
                            Text(
                                if (tool == CreateToolType.PHOTO_EDIT_LAUNCH || tool == CreateToolType.VIDEO_EDIT_LAUNCH) "Open"
                                else "Create (${selected.size})"
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Select at least ${tool.minItems} ${if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) "video" else "photo(s)"} (${selected.size} selected)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    when (tool) {
                        CreateToolType.COLLAGE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !collageDarkBg, onClick = { collageDarkBg = false }, label = { Text("Light") })
                                FilterChip(selected = collageDarkBg, onClick = { collageDarkBg = true }, label = { Text("Dark") })
                            }
                            OutlinedTextField(
                                value = collageCaption,
                                onValueChange = { collageCaption = it },
                                label = { Text("Caption (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("Spacing: ${collageSpacing.toInt()}px", style = MaterialTheme.typography.labelSmall)
                            Slider(value = collageSpacing, onValueChange = { collageSpacing = it }, valueRange = 0f..48f)
                        }
                        CreateToolType.STITCH -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = stitchVertical, onClick = { stitchVertical = true }, label = { Text("Vertical") })
                                FilterChip(selected = !stitchVertical, onClick = { stitchVertical = false }, label = { Text("Horizontal") })
                                FilterChip(selected = stitchAutoOverlap, onClick = { stitchAutoOverlap = !stitchAutoOverlap }, label = { Text("Trim overlap") })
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
                            Text("Frame delay: ${gifDelayMs.toInt()} ms (${"%.1f".format(1000f / gifDelayMs)} fps)", style = MaterialTheme.typography.labelSmall)
                            Slider(value = gifDelayMs, onValueChange = { gifDelayMs = it }, valueRange = 100f..1000f)
                        }
                        CreateToolType.BATCH_TOOLKIT -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("JPEG", "PNG", "WEBP").forEach { fmt ->
                                    FilterChip(selected = batchFormat == fmt, onClick = { batchFormat = fmt }, label = { Text(fmt) })
                                }
                            }
                            Text("Quality: ${batchQuality.toInt()}%", style = MaterialTheme.typography.labelSmall)
                            Slider(value = batchQuality, onValueChange = { batchQuality = it }, valueRange = 50f..100f)
                            OutlinedTextField(
                                value = batchWatermark,
                                onValueChange = { batchWatermark = it },
                                label = { Text("Watermark (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> {}
                    }
                }
            }

            if (candidates.isEmpty()) {
                EmptyGalleryState(
                    icon = if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) Icons.Outlined.Videocam else Icons.Outlined.PhotoLibrary,
                    title = if (tool == CreateToolType.VIDEO_EDIT_LAUNCH) "No videos available" else "No photos available",
                    subtitle = "Add media to your device to use this tool.",
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(candidates, key = { it.id }) { item ->
                        val orderIdx = selected.indexOfFirst { it.id == item.id }
                        val isPicked = orderIdx >= 0
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .then(if (isPicked) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)) else Modifier)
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
}
