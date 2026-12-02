package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.model.CreationType
import com.example.engine.*
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch
import java.util.UUID

private enum class EditorTab(val label: String, val icon: ImageVector) {
    CROP("Crop", Icons.Filled.Crop),
    LIGHT("Light", Icons.Filled.WbSunny),
    COLOR("Color", Icons.Filled.Palette),
    DETAIL("Detail", Icons.Filled.Grain),
    FILTERS("Filters", Icons.Filled.AutoFixHigh),
    MARKUP("Markup", Icons.Filled.Brush),
    PRIVACY("Privacy", Icons.Filled.BlurOn),
    RETOUCH("Retouch", Icons.Filled.Healing),
    TEXT("Text", Icons.Filled.Title),
    STICKERS("Stickers", Icons.Filled.EmojiEmotions),
    WATERMARK("Watermark", Icons.Filled.BrandingWatermark),
    CANVAS("Canvas", Icons.Filled.AspectRatio)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorScreen(
    mediaId: Long,
    viewModel: LuminaViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allMedia by viewModel.allMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val item = remember(allMedia, mediaId) { allMedia.firstOrNull { it.id == mediaId } }

    if (item == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("Photo not found — Back", color = Color.White) }
        }
        return
    }

    var sourcePreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var renderedPreviewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var state by remember { mutableStateOf(PhotoEditState()) }
    val undoStack = remember { mutableStateListOf<PhotoEditState>() }
    val redoStack = remember { mutableStateListOf<PhotoEditState>() }

    var activeTab by remember { mutableStateOf(EditorTab.LIGHT) }
    var showOriginalCompare by remember { mutableStateOf(false) }
    var showLayersDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    // Active Markup / Privacy / Retouch brush state
    var activeBrushTool by remember { mutableStateOf(MarkupTool.PEN) }
    var brushColorInt by remember { mutableIntStateOf(AndroidColor.parseColor("#4DA6FF")) }
    var brushWidthNorm by remember { mutableFloatStateOf(0.025f) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val livePoints = remember { mutableStateListOf<NormalizedPoint>() }

    // Text overlay builder state
    var pendingText by remember { mutableStateOf("") }
    var pendingTextBold by remember { mutableStateOf(true) }
    var pendingTextPill by remember { mutableStateOf(true) }

    fun pushEdit(next: PhotoEditState) {
        undoStack.add(state)
        if (undoStack.size > 30) undoStack.removeAt(0)
        redoStack.clear()
        state = next
    }

    // Load bounded preview bitmap (fast interactive editing; full-res decoded on Export)
    LaunchedEffect(item.uri) {
        sourcePreviewBmp = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, 1080)
    }

    // Re-render live preview off main thread whenever state updates
    LaunchedEffect(sourcePreviewBmp, state) {
        val src = sourcePreviewBmp ?: return@LaunchedEffect
        if (src.isRecycled) return@LaunchedEffect
        val rendered = PhotoEditorEngine.renderEditedBitmap(src, state)
        renderedPreviewBmp = rendered
    }

    DisposableEffect(Unit) {
        onDispose {
            sourcePreviewBmp = null
            renderedPreviewBmp = null
        }
    }

    // Sync default brush tool when switching to Markup / Privacy / Retouch tabs
    LaunchedEffect(activeTab) {
        when (activeTab) {
            EditorTab.MARKUP -> activeBrushTool = MarkupTool.PEN
            EditorTab.PRIVACY -> activeBrushTool = MarkupTool.PIXELATE_BRUSH
            EditorTab.RETOUCH -> activeBrushTool = MarkupTool.HEAL_ERASER
            else -> {}
        }
    }

    val isDrawingTab = activeTab in setOf(EditorTab.MARKUP, EditorTab.PRIVACY, EditorTab.RETOUCH)

    Scaffold(
        containerColor = Color(0xFF0E0F12),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF14151A), titleContentColor = Color.White),
                title = { Text("Edit Photo", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("photo_editor_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close editor", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(
                        enabled = undoStack.isNotEmpty(),
                        onClick = {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            redoStack.add(state)
                            state = prev
                        },
                        modifier = Modifier.testTag("photo_editor_undo")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.Gray)
                    }
                    IconButton(
                        enabled = redoStack.isNotEmpty(),
                        onClick = {
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            undoStack.add(state)
                            state = next
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color.Gray)
                    }
                    IconButton(onClick = { showLayersDialog = true }) {
                        Icon(Icons.Filled.Layers, contentDescription = "Layers", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showOriginalCompare = !showOriginalCompare },
                        modifier = Modifier.testTag("photo_editor_compare")
                    ) {
                        Icon(
                            Icons.Filled.Compare,
                            contentDescription = "Compare original",
                            tint = if (showOriginalCompare) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    Button(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.padding(end = 6.dp).testTag("photo_editor_export_btn")
                    ) { Text("Save copy") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (item.isMotionPhoto) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Saves a still copy. Your original Motion Photo stays intact.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Interactive Preview Workspace
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                val displayBmp = if (showOriginalCompare) sourcePreviewBmp else (renderedPreviewBmp ?: sourcePreviewBmp)
                if (displayBmp == null || displayBmp.isRecycled) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = "Edited photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(isDrawingTab, activeBrushTool, brushColorInt, brushWidthNorm) {
                                if (isDrawingTab) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            livePoints.clear()
                                            val nx = (pos.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (pos.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            livePoints.add(NormalizedPoint(nx, ny))
                                        },
                                        onDrag = { change, _ ->
                                            val pos = change.position
                                            val nx = (pos.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (pos.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            livePoints.add(NormalizedPoint(nx, ny))
                                        },
                                        onDragEnd = {
                                            if (livePoints.isNotEmpty()) {
                                                val stroke = MarkupStroke(
                                                    id = UUID.randomUUID().toString(),
                                                    tool = activeBrushTool,
                                                    colorInt = brushColorInt,
                                                    strokeWidthNorm = brushWidthNorm,
                                                    points = livePoints.toList()
                                                )
                                                pushEdit(state.copy(strokes = state.strokes + stroke))
                                                livePoints.clear()
                                            }
                                        }
                                    )
                                } else {
                                    detectTapGestures(onLongPress = { showOriginalCompare = !showOriginalCompare })
                                }
                            }
                    )
                }

                if (showOriginalCompare) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                    ) {
                        Text("Original", style = MaterialTheme.typography.labelMedium, color = Color.White, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                if (isDrawingTab) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    ) {
                        Text(
                            "Draw on photo (${activeBrushTool.label})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Contextual Adjustment Controls Panel
            Surface(
                color = Color(0xFF181A1F),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    when (activeTab) {
                        EditorTab.CROP -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { pushEdit(state.copy(rotation90Steps = (state.rotation90Steps + 3) % 4)) }) {
                                    Icon(Icons.Filled.RotateLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp)); Text("90° L")
                                }
                                OutlinedButton(onClick = { pushEdit(state.copy(rotation90Steps = (state.rotation90Steps + 1) % 4)) }) {
                                    Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp)); Text("90° R")
                                }
                                OutlinedButton(onClick = { pushEdit(state.copy(flipHorizontal = !state.flipHorizontal)) }) { Text("Flip H") }
                                OutlinedButton(onClick = { pushEdit(state.copy(flipVertical = !state.flipVertical)) }) { Text("Flip V") }
                            }
                            EditorSlider("Straighten (${state.straightenDeg.toInt()}°)", state.straightenDeg, -45f..45f) { v ->
                                state = state.copy(straightenDeg = v)
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(CropAspectRatio.entries) { ratio ->
                                    FilterChip(
                                        selected = state.cropAspect == ratio,
                                        onClick = { pushEdit(state.copy(cropAspect = ratio)) },
                                        label = { Text(ratio.label) }
                                    )
                                }
                            }
                        }

                        EditorTab.LIGHT -> {
                            var subLight by remember { mutableStateOf("Exposure") }
                            val controls = listOf("Exposure", "Brightness", "Contrast", "Highlights", "Shadows", "Whites", "Blacks", "Fade", "Vignette")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(controls) { c ->
                                    FilterChip(selected = subLight == c, onClick = { subLight = c }, label = { Text(c) })
                                }
                            }
                            when (subLight) {
                                "Exposure" -> EditorSlider("Exposure", state.exposure, -1f..1f) { state = state.copy(exposure = it) }
                                "Brightness" -> EditorSlider("Brightness", state.brightness, -1f..1f) { state = state.copy(brightness = it) }
                                "Contrast" -> EditorSlider("Contrast", state.contrast, -1f..1f) { state = state.copy(contrast = it) }
                                "Highlights" -> EditorSlider("Highlights", state.highlights, -1f..1f) { state = state.copy(highlights = it) }
                                "Shadows" -> EditorSlider("Shadows", state.shadows, -1f..1f) { state = state.copy(shadows = it) }
                                "Whites" -> EditorSlider("Whites", state.whites, -1f..1f) { state = state.copy(whites = it) }
                                "Blacks" -> EditorSlider("Blacks", state.blacks, -1f..1f) { state = state.copy(blacks = it) }
                                "Fade" -> EditorSlider("Fade", state.fade, 0f..1f) { state = state.copy(fade = it) }
                                "Vignette" -> EditorSlider("Vignette", state.vignette, 0f..1f) { state = state.copy(vignette = it) }
                            }
                        }

                        EditorTab.COLOR -> {
                            var subColor by remember { mutableStateOf("Saturation") }
                            val controls = listOf("Saturation", "Vibrance", "Temp", "Tint", "Hue", "Red", "Green", "Blue")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(controls) { c ->
                                    FilterChip(selected = subColor == c, onClick = { subColor = c }, label = { Text(c) })
                                }
                            }
                            when (subColor) {
                                "Saturation" -> EditorSlider("Saturation", state.saturation, -1f..1f) { state = state.copy(saturation = it) }
                                "Vibrance" -> EditorSlider("Vibrance", state.vibrance, -1f..1f) { state = state.copy(vibrance = it) }
                                "Temp" -> EditorSlider("Temperature", state.temperature, -1f..1f) { state = state.copy(temperature = it) }
                                "Tint" -> EditorSlider("Tint", state.tint, -1f..1f) { state = state.copy(tint = it) }
                                "Hue" -> EditorSlider("Hue (${state.hueShift.toInt()}°)", state.hueShift, -180f..180f) { state = state.copy(hueShift = it) }
                                "Red" -> EditorSlider("Red Channel", state.redGain, -1f..1f) { state = state.copy(redGain = it) }
                                "Green" -> EditorSlider("Green Channel", state.greenGain, -1f..1f) { state = state.copy(greenGain = it) }
                                "Blue" -> EditorSlider("Blue Channel", state.blueGain, -1f..1f) { state = state.copy(blueGain = it) }
                            }
                        }

                        EditorTab.DETAIL -> {
                            var subDet by remember { mutableStateOf("Sharpness") }
                            val controls = listOf("Sharpness", "Clarity", "Dehaze", "Smoothness", "Grain")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(controls) { c ->
                                    FilterChip(selected = subDet == c, onClick = { subDet = c }, label = { Text(c) })
                                }
                            }
                            when (subDet) {
                                "Sharpness" -> EditorSlider("Sharpness", state.sharpness, 0f..1f) { state = state.copy(sharpness = it) }
                                "Clarity" -> EditorSlider("Clarity", state.clarity, 0f..1f) { state = state.copy(clarity = it) }
                                "Dehaze" -> EditorSlider("Dehaze", state.dehaze, 0f..1f) { state = state.copy(dehaze = it) }
                                "Smoothness" -> EditorSlider("Smoothness", state.smoothness, 0f..1f) { state = state.copy(smoothness = it) }
                                "Grain" -> EditorSlider("Film Grain", state.grain, 0f..1f) { state = state.copy(grain = it) }
                            }
                        }

                        EditorTab.FILTERS -> {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(PhotoFilterPreset.entries) { preset ->
                                    FilterChip(
                                        selected = state.filterPreset == preset,
                                        onClick = { pushEdit(state.copy(filterPreset = preset)) },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                            if (state.filterPreset != PhotoFilterPreset.ORIGINAL) {
                                EditorSlider("Intensity (${(state.filterIntensity * 100).toInt()}%)", state.filterIntensity, 0f..1f) {
                                    state = state.copy(filterIntensity = it)
                                }
                            }
                        }

                        EditorTab.MARKUP -> {
                            val markupTools = listOf(MarkupTool.PEN, MarkupTool.MARKER, MarkupTool.HIGHLIGHTER, MarkupTool.ARROW, MarkupTool.LINE, MarkupTool.RECT, MarkupTool.CIRCLE)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(markupTools) { t ->
                                    FilterChip(selected = activeBrushTool == t, onClick = { activeBrushTool = t }, label = { Text(t.label) })
                                }
                            }
                            ColorPaletteRow(selectedColor = brushColorInt, onSelect = { brushColorInt = it })
                            EditorSlider("Stroke Size", brushWidthNorm, 0.008f..0.08f) { brushWidthNorm = it }
                        }

                        EditorTab.PRIVACY -> {
                            val privacyTools = listOf(MarkupTool.PIXELATE_BRUSH, MarkupTool.BLUR_BRUSH, MarkupTool.REDACT_SOLID)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(privacyTools) { t ->
                                    FilterChip(selected = activeBrushTool == t, onClick = { activeBrushTool = t }, label = { Text(t.label) })
                                }
                            }
                            Text(
                                "Drag across faces, license plates, or sensitive documents. Export flattens privacy redactions irreversibly.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray
                            )
                            EditorSlider("Brush / Mask Size", brushWidthNorm, 0.02f..0.12f) { brushWidthNorm = it }
                        }

                        EditorTab.RETOUCH -> {
                            val retouchTools = listOf(MarkupTool.HEAL_ERASER, MarkupTool.DODGE, MarkupTool.BURN)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(retouchTools) { t ->
                                    FilterChip(selected = activeBrushTool == t, onClick = { activeBrushTool = t }, label = { Text(t.label) })
                                }
                            }
                            Text(
                                "Local non-generative restoration for blemishes, marks, or local dodge/burn on media you own.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray
                            )
                            EditorSlider("Brush Size", brushWidthNorm, 0.015f..0.09f) { brushWidthNorm = it }
                        }

                        EditorTab.TEXT -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = pendingText,
                                    onValueChange = { pendingText = it },
                                    placeholder = { Text("Add text overlay...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = pendingText.isNotBlank(),
                                    onClick = {
                                        val layer = TextOverlayLayer(
                                            id = UUID.randomUUID().toString(),
                                            text = pendingText,
                                            colorInt = brushColorInt,
                                            bgColorInt = if (pendingTextPill) AndroidColor.argb(170, 15, 18, 26) else AndroidColor.TRANSPARENT,
                                            isBold = pendingTextBold,
                                            yNorm = 0.25f + (state.textLayers.size % 4) * 0.16f
                                        )
                                        pushEdit(state.copy(textLayers = state.textLayers + layer))
                                        pendingText = ""
                                    }
                                ) { Text("Add") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = pendingTextBold, onClick = { pendingTextBold = !pendingTextBold }, label = { Text("Bold") })
                                FilterChip(selected = pendingTextPill, onClick = { pendingTextPill = !pendingTextPill }, label = { Text("Background Pill") })
                            }
                            ColorPaletteRow(selectedColor = brushColorInt, onSelect = { brushColorInt = it })
                        }

                        EditorTab.STICKERS -> {
                            val stickers = listOf("✨", "❤️", "🔥", "⭐", "🎉", "📍", "📷", "🌿", "🐾", "☕", "🎬", "✅", "⚡", "🏷️")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(stickers) { emoji ->
                                    Surface(
                                        color = Color(0xFF222836),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.size(48.dp).clickable {
                                            val st = StickerOverlayLayer(
                                                id = UUID.randomUUID().toString(),
                                                glyph = emoji,
                                                xNorm = 0.25f + (state.stickerLayers.size % 3) * 0.25f,
                                                yNorm = 0.35f + (state.stickerLayers.size % 3) * 0.15f
                                            )
                                            pushEdit(state.copy(stickerLayers = state.stickerLayers + st))
                                        }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(emoji, style = MaterialTheme.typography.headlineSmall)
                                        }
                                    }
                                }
                            }
                        }

                        EditorTab.WATERMARK -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = state.watermark.text,
                                    onValueChange = { txt ->
                                        state = state.copy(watermark = state.watermark.copy(enabled = txt.isNotBlank(), text = txt))
                                    },
                                    label = { Text("Watermark / Copyright / Signature") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = state.watermark.tiled,
                                    onClick = { state = state.copy(watermark = state.watermark.copy(tiled = !state.watermark.tiled)) },
                                    label = { Text("Tile") }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AssistChip(onClick = {
                                    val stamp = listOfNotNull(item.cameraModel, item.placeLabel).joinToString(" • ").ifBlank { "© Lumina Photo" }
                                    state = state.copy(watermark = state.watermark.copy(enabled = true, text = stamp))
                                }, label = { Text("Use Camera/EXIF") })
                                AssistChip(onClick = {
                                    val dateStamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(item.effectiveDateMillis))
                                    state = state.copy(watermark = state.watermark.copy(enabled = true, text = dateStamp))
                                }, label = { Text("Date Stamp") })
                            }
                            EditorSlider("Watermark Opacity", state.watermark.opacity, 0.1f..1f) {
                                state = state.copy(watermark = state.watermark.copy(opacity = it))
                            }
                        }

                        EditorTab.CANVAS -> {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(CanvasBackgroundStyle.entries) { bg ->
                                    FilterChip(
                                        selected = state.canvasBackground == bg,
                                        onClick = { pushEdit(state.copy(canvasBackground = bg)) },
                                        label = { Text(bg.label) }
                                    )
                                }
                            }
                            if (state.canvasBackground != CanvasBackgroundStyle.NONE) {
                                EditorSlider("Frame Border", state.canvasPaddingNorm, 0.02f..0.18f) {
                                    state = state.copy(canvasPaddingNorm = it)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Tool Navigation Bar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121318))
                    .navigationBarsPadding()
            ) {
                items(EditorTab.entries) { tab ->
                    val selected = activeTab == tab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { activeTab = tab }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("editor_tab_${tab.name.lowercase()}")
                    ) {
                        Icon(
                            tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.LightGray,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.LightGray
                        )
                    }
                }
            }
        }
    }

    // Layer Manager Dialog (Section 76.14)
    if (showLayersDialog) {
        AlertDialog(
            onDismissRequest = { showLayersDialog = false },
            title = { Text("Overlay Layers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Strokes / Masks: ${state.strokes.size}", style = MaterialTheme.typography.bodyMedium)
                    Text("Text Layers: ${state.textLayers.size}", style = MaterialTheme.typography.bodyMedium)
                    Text("Stickers: ${state.stickerLayers.size}", style = MaterialTheme.typography.bodyMedium)
                    if (state.textLayers.isNotEmpty()) {
                        state.textLayers.forEach { tl ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("T: ${tl.text}", modifier = Modifier.weight(1f), maxLines = 1)
                                IconButton(onClick = {
                                    pushEdit(state.copy(textLayers = state.textLayers.filterNot { it.id == tl.id }))
                                }) { Icon(Icons.Filled.Delete, contentDescription = "Remove text layer") }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pushEdit(PhotoEditState()); showLayersDialog = false }) { Text("Reset All") }
                        if (state.strokes.isNotEmpty()) {
                            OutlinedButton(onClick = { pushEdit(state.copy(strokes = emptyList())) }) { Text("Clear Strokes") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLayersDialog = false }) { Text("Done") } }
        )
    }

    // Full-Resolution Export Sheet (Section 76.16)
    if (showExportSheet) {
        var format by remember { mutableStateOf(prefs.editorDefaultFormat) }
        var quality by remember { mutableFloatStateOf(prefs.editorDefaultQuality.toFloat()) }
        var maxExportDim by remember { mutableIntStateOf(4096) }
        ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Export Edited Photo", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Renders full-resolution edits to a new copy in ${prefs.editorSaveFolder}. Original file is preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("JPEG", "PNG", "WEBP").forEach { f ->
                        FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1080 to "1080p", 2048 to "2K", 4096 to "Original / 4K").forEach { (dim, lbl) ->
                        FilterChip(selected = maxExportDim == dim, onClick = { maxExportDim = dim }, label = { Text(lbl) })
                    }
                }
                if (format != "PNG") {
                    Text("Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(value = quality, onValueChange = { quality = it }, valueRange = 60f..100f)
                }
                Button(
                    enabled = !isExporting,
                    onClick = {
                        isExporting = true
                        scope.launch {
                            val fullSrc = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, maxExportDim)
                            val outName = "Lumina_Edit_${System.currentTimeMillis()}"
                            val savedUri = if (fullSrc != null) {
                                val outBmp = PhotoEditorEngine.renderEditedBitmap(fullSrc, state)
                                fullSrc.recycle()
                                val u = viewModel.mediaRepo.saveBitmapToGallery(
                                    bitmap = outBmp,
                                    displayName = outName,
                                    relativeFolder = prefs.editorSaveFolder,
                                    format = format,
                                    quality = quality.toInt()
                                )
                                outBmp.recycle()
                                u
                            } else null
                            if (savedUri != null) {
                                val mime = when (format) {
                                    "PNG" -> "image/png"
                                    "WEBP" -> "image/webp"
                                    else -> "image/jpeg"
                                }
                                viewModel.recordCreation(
                                    outputUri = savedUri,
                                    displayName = outName,
                                    mimeType = mime,
                                    creationType = CreationType.EDITED_PHOTO,
                                    sourceMediaIds = listOf(item.id),
                                    outputPath = prefs.editorSaveFolder
                                )
                            }
                            isExporting = false
                            showExportSheet = false
                            viewModel.refreshLibrary()
                            viewModel.showBanner(if (savedUri != null) "Saved copy to ${prefs.editorSaveFolder} and Creations." else "Export failed.")
                            if (savedUri != null) onBack()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("confirm_photo_export_btn")
                ) {
                    if (isExporting) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Save Edited Copy ($format)")
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EditorSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
            Text("%.2f".format(value), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ColorPaletteRow(selectedColor: Int, onSelect: (Int) -> Unit) {
    val palette = listOf(
        AndroidColor.WHITE,
        AndroidColor.BLACK,
        AndroidColor.parseColor("#4DA6FF"),
        AndroidColor.parseColor("#E56B5B"),
        AndroidColor.parseColor("#2CC2B8"),
        AndroidColor.parseColor("#F5B759"),
        AndroidColor.parseColor("#6EE7B7"),
        AndroidColor.parseColor("#C084FC")
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        items(palette) { c ->
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .then(if (selectedColor == c) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                    .clickable { onSelect(c) }
            )
        }
    }
}
