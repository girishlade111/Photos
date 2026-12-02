package com.example.ui.screens

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.data.model.CreationType
import com.example.engine.*
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

private enum class VideoTab(val label: String) {
    TIMELINE("Timeline"),
    TRANSFORM("Transform"),
    SPEED("Speed"),
    COLOR("Color & Filters"),
    AUDIO("Audio"),
    UTILITIES("Frame & GIF")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(
    mediaId: Long,
    viewModel: LuminaViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allMedia by viewModel.allMedia.collectAsState()
    val sourceItem = remember(allMedia, mediaId) { allMedia.firstOrNull { it.id == mediaId } }
    val allVideos = remember(allMedia) { allMedia.filter { it.isVideo } }

    if (sourceItem == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("Video not found — Back", color = Color.White) }
        }
        return
    }

    var project by remember(sourceItem.id) {
        val dur = sourceItem.durationMillis.coerceAtLeast(1000L)
        mutableStateOf(
            VideoEditProject(
                clips = listOf(
                    VideoClipSegment(
                        id = UUID.randomUUID().toString(),
                        uri = sourceItem.uri,
                        displayName = sourceItem.displayName,
                        durationMs = dur,
                        trimStartMs = 0L,
                        trimEndMs = dur
                    )
                )
            )
        )
    }
    var selectedClipIndex by remember { mutableIntStateOf(0) }
    var activeTab by remember { mutableStateOf(VideoTab.TIMELINE) }
    var showAddClipDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf(VideoExportStatus()) }
    var exportJob by remember { mutableStateOf<Job?>(null) }

    val activeClip = project.clips.getOrNull(selectedClipIndex.coerceIn(0, (project.clips.size - 1).coerceAtLeast(0)))

    val player = remember(activeClip?.uri) {
        ExoPlayer.Builder(context).build().apply {
            activeClip?.let {
                setMediaItem(Media3Item.fromUri(it.uri))
                prepare()
            }
        }
    }

    LaunchedEffect(activeClip?.speed, project.muteOriginalAudio) {
        activeClip?.let { player.setPlaybackSpeed(it.speed.coerceIn(0.25f, 4f)) }
        player.volume = if (project.muteOriginalAudio) 0f else 1f
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    fun updateActiveClip(transform: (VideoClipSegment) -> VideoClipSegment) {
        if (activeClip == null) return
        val nextClips = project.clips.toMutableList()
        nextClips[selectedClipIndex] = transform(activeClip)
        project = project.copy(clips = nextClips)
    }

    Scaffold(
        containerColor = Color(0xFF0E0F12),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF14151A), titleContentColor = Color.White),
                title = { Text("Edit Video", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("video_editor_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    Button(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.padding(end = 8.dp).testTag("video_editor_export_btn")
                    ) { Text("Save copy") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Live ExoPlayer Preview
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = true
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Interactive Multi-Clip Timeline Strip
            Surface(color = Color(0xFF15171C), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Timeline (${project.clips.size} clip${if (project.clips.size == 1) "" else "s"})",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        TextButton(onClick = { showAddClipDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add clip")
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(project.clips) { idx, clip ->
                            val sel = idx == selectedClipIndex
                            Surface(
                                color = if (sel) MaterialTheme.colorScheme.primaryContainer else Color(0xFF202229),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .width(138.dp)
                                    .then(if (sel) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)) else Modifier)
                                    .clickable { selectedClipIndex = idx }
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        "Clip ${idx + 1}: ${clip.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${formatDuration(clip.trimStartMs)}–${formatDuration(clip.trimEndMs)} (${clip.speed}x)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Contextual Tool Controls Panel
            Surface(color = Color(0xFF1A1C22), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (activeTab) {
                        VideoTab.TIMELINE -> {
                            activeClip?.let { clip ->
                                val maxDur = clip.durationMs.coerceAtLeast(1000L).toFloat()
                                Text(
                                    "Trim In: ${formatDuration(clip.trimStartMs)}  •  Trim Out: ${formatDuration(clip.trimEndMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                                val safeStart = clip.trimStartMs.toFloat().coerceIn(0f, maxDur)
                                val safeEnd = clip.trimEndMs.toFloat().coerceIn(safeStart, maxDur)
                                RangeSlider(
                                    value = safeStart..safeEnd,
                                    onValueChange = { r ->
                                        updateActiveClip {
                                            val nextStart = r.start.toLong().coerceIn(0L, clip.durationMs.coerceAtLeast(1000L))
                                            val nextEnd = r.endInclusive.toLong().coerceIn(
                                                (nextStart + 300L).coerceAtMost(clip.durationMs.coerceAtLeast(1000L)),
                                                clip.durationMs.coerceAtLeast(1000L)
                                            )
                                            it.copy(trimStartMs = nextStart, trimEndMs = nextEnd)
                                        }
                                    },
                                    valueRange = 0f..maxDur
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        val mid = (clip.trimStartMs + clip.trimEndMs) / 2L
                                        val firstHalf = clip.copy(trimEndMs = mid)
                                        val secondHalf = clip.copy(id = UUID.randomUUID().toString(), trimStartMs = mid)
                                        val next = project.clips.toMutableList()
                                        next[selectedClipIndex] = firstHalf
                                        next.add(selectedClipIndex + 1, secondHalf)
                                        project = project.copy(clips = next)
                                    }) { Text("Split") }
                                    OutlinedButton(onClick = {
                                        val dup = clip.copy(id = UUID.randomUUID().toString())
                                        val next = project.clips.toMutableList()
                                        next.add(selectedClipIndex + 1, dup)
                                        project = project.copy(clips = next)
                                    }) { Text("Duplicate") }
                                    if (project.clips.size > 1) {
                                        OutlinedButton(onClick = {
                                            val next = project.clips.toMutableList()
                                            next.removeAt(selectedClipIndex)
                                            selectedClipIndex = (selectedClipIndex - 1).coerceAtLeast(0)
                                            project = project.copy(clips = next)
                                        }) { Text("Delete Clip") }
                                    }
                                }
                            }
                        }

                        VideoTab.TRANSFORM -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { updateActiveClip { it.copy(rotationDeg = (it.rotationDeg + 90f) % 360f) } }) {
                                    Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rotate (${activeClip?.rotationDeg?.toInt() ?: 0}°)")
                                }
                                OutlinedButton(onClick = { updateActiveClip { it.copy(flipHorizontal = !it.flipHorizontal) } }) {
                                    Text(if (activeClip?.flipHorizontal == true) "Flipped H ✓" else "Flip H")
                                }
                            }
                        }

                        VideoTab.SPEED -> {
                            val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f)
                            Text("Clip Speed: ${activeClip?.speed ?: 1f}x", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(speeds.size) { i ->
                                    val sp = speeds[i]
                                    FilterChip(
                                        selected = activeClip?.speed == sp,
                                        onClick = { updateActiveClip { it.copy(speed = sp) } },
                                        label = { Text("${sp}x") }
                                    )
                                }
                            }
                        }

                        VideoTab.COLOR -> {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(VideoFilterOption.entries.size) { i ->
                                    val f = VideoFilterOption.entries[i]
                                    FilterChip(
                                        selected = project.filter == f,
                                        onClick = { project = project.copy(filter = f) },
                                        label = { Text(f.label) }
                                    )
                                }
                            }
                            Text("Brightness ${"%.2f".format(project.brightness)} • Contrast ${"%.2f".format(project.contrast)}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            Slider(value = project.brightness, onValueChange = { project = project.copy(brightness = it) }, valueRange = -0.6f..0.6f)
                            Slider(value = project.contrast, onValueChange = { project = project.copy(contrast = it) }, valueRange = -0.6f..0.6f)
                        }

                        VideoTab.AUDIO -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Mute Original Video Audio", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = project.muteOriginalAudio,
                                    onCheckedChange = { project = project.copy(muteOriginalAudio = it) }
                                )
                            }
                            Text(
                                "Audio muting and speed pitch/tempo processing are applied locally during Media3 export.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray
                            )
                        }

                        VideoTab.UTILITIES -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    scope.launch {
                                        val pos = player.currentPosition.coerceAtLeast(0L)
                                        val bmp = activeClip?.let { VideoEditorEngine.extractFrame(context, it.uri, pos) }
                                        if (bmp != null) {
                                            val name = "VideoFrame_${System.currentTimeMillis()}"
                                            val savedUri = viewModel.mediaRepo.saveBitmapToGallery(bmp, name, "Pictures/Lumina Frames")
                                            bmp.recycle()
                                            if (savedUri != null) {
                                                viewModel.recordCreation(
                                                    outputUri = savedUri,
                                                    displayName = name,
                                                    mimeType = "image/jpeg",
                                                    creationType = CreationType.EXTRACTED_FRAME,
                                                    sourceMediaIds = listOf(sourceItem.id),
                                                    outputPath = "Pictures/Lumina Frames"
                                                )
                                            }
                                            viewModel.refreshLibrary()
                                            viewModel.showBanner("Frame saved to Creations and Pictures/Lumina Frames.")
                                        }
                                    }
                                }) { Text("Save frame") }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        activeClip?.let { clip ->
                                            viewModel.showBanner("Creating GIF...")
                                            val uri = VideoEditorEngine.exportVideoRangeToGif(
                                                context, viewModel.mediaRepo, clip.uri, clip.trimStartMs, clip.trimEndMs
                                            )
                                            if (uri != null) {
                                                viewModel.recordCreation(
                                                    outputUri = uri,
                                                    displayName = "Clip_GIF_${System.currentTimeMillis()}",
                                                    mimeType = "image/gif",
                                                    creationType = CreationType.GIF,
                                                    sourceMediaIds = listOf(sourceItem.id),
                                                    outputPath = "Pictures/Lumina GIFs"
                                                )
                                            }
                                            viewModel.refreshLibrary()
                                            viewModel.showBanner(if (uri != null) "Animated GIF saved and added to Creations." else "GIF export failed.")
                                        }
                                    }
                                }) { Text("Export GIF") }
                            }
                        }
                    }
                }
            }

            // Bottom Tab Selector
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121318))
                    .navigationBarsPadding()
            ) {
                items(VideoTab.entries.size) { i ->
                    val tab = VideoTab.entries[i]
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    }

    // Add Extra Clip to Timeline Dialog
    if (showAddClipDialog) {
        AlertDialog(
            onDismissRequest = { showAddClipDialog = false },
            title = { Text("Append Video Clip") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    allVideos.take(10).forEach { v ->
                        ListItem(
                            headlineContent = { Text(v.displayName, maxLines = 1) },
                            supportingContent = { Text(formatDuration(v.durationMillis)) },
                            modifier = Modifier.clickable {
                                val dur = v.durationMillis.coerceAtLeast(1000L)
                                project = project.copy(
                                    clips = project.clips + VideoClipSegment(
                                        id = UUID.randomUUID().toString(),
                                        uri = v.uri,
                                        displayName = v.displayName,
                                        durationMs = dur,
                                        trimEndMs = dur
                                    )
                                )
                                showAddClipDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddClipDialog = false }) { Text("Close") } }
        )
    }

    // Media3 Hardware-Accelerated Export Sheet (Section 77.10)
    if (showExportSheet) {
        ModalBottomSheet(onDismissRequest = { if (!exportStatus.isExporting) showExportSheet = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Export Video (Media3 Hardware Engine)", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Saves a new MP4 to Movies/Lumina Edited. Source videos are never modified or damaged if canceled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VideoExportResolution.entries.size) { i ->
                        val res = VideoExportResolution.entries[i]
                        FilterChip(
                            selected = project.exportResolution == res,
                            onClick = { project = project.copy(exportResolution = res) },
                            label = { Text(res.label) }
                        )
                    }
                }
                if (exportStatus.isExporting) {
                    LinearProgressIndicator(
                        progress = { exportStatus.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Exporting locally... ${exportStatus.progressPercent}%", style = MaterialTheme.typography.labelMedium)
                    OutlinedButton(onClick = {
                        exportJob?.cancel()
                        exportStatus = VideoExportStatus(isExporting = false, errorMessage = "Export canceled safely.")
                    }) { Text("Cancel Export") }
                } else {
                    exportStatus.errorMessage?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            exportStatus = VideoExportStatus(isExporting = true, progressPercent = 0)
                            exportJob = scope.launch {
                                val res = VideoEditorEngine.exportVideoProject(context, viewModel.mediaRepo, project) { pct ->
                                    exportStatus = exportStatus.copy(progressPercent = pct)
                                }
                                if (res.isSuccess) {
                                    val outUri = res.getOrNull()
                                    if (outUri != null) {
                                        viewModel.recordCreation(
                                            outputUri = outUri,
                                            displayName = "Edited_${sourceItem.displayName}",
                                            mimeType = "video/mp4",
                                            creationType = CreationType.EDITED_VIDEO,
                                            sourceMediaIds = listOf(sourceItem.id),
                                            outputPath = "Movies/Lumina Edited"
                                        )
                                    }
                                    exportStatus = VideoExportStatus(isExporting = false, progressPercent = 100, outputUri = outUri)
                                    showExportSheet = false
                                    viewModel.refreshLibrary()
                                    viewModel.showBanner("Edited video saved to Creations and Movies/Lumina Edited.")
                                    onBack()
                                } else {
                                    exportStatus = VideoExportStatus(
                                        isExporting = false,
                                        errorMessage = "Export failed: ${res.exceptionOrNull()?.localizedMessage ?: "Unsupported format"}"
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("confirm_video_export_btn")
                    ) { Text("Save edited copy (${project.exportResolution.label})") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
