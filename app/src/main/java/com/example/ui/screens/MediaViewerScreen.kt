package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.CreationType
import com.example.data.model.MediaItem
import com.example.engine.CreateStudioEngine
import com.example.engine.ExifDetail
import com.example.engine.GifEncoder
import com.example.engine.PhotoEditorEngine
import com.example.engine.VideoEditorEngine
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatDuration
import com.example.ui.viewmodel.formatFileSize
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    initialMediaId: Long,
    albumKey: String,
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenPhotoEditor: (Long) -> Unit,
    onOpenVideoEditor: (Long) -> Unit,
    onRequestTrash: (List<MediaItem>) -> Unit,
    onMoveToVault: (List<MediaItem>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsState()
    val allVisible by viewModel.visibleMedia.collectAsState()

    val mediaList = remember(albumKey, allVisible) {
        val resolved = if (albumKey == "all") allVisible else viewModel.resolveAlbumMedia(albumKey)
        if (resolved.isNotEmpty()) resolved else allVisible
    }

    val startIdx = remember(mediaList, initialMediaId) {
        mediaList.indexOfFirst { it.id == initialMediaId }.coerceAtLeast(0)
    }

    if (mediaList.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("Back", color = Color.White) }
        }
        return
    }

    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { mediaList.size })
    val currentItem = mediaList[pagerState.currentPage.coerceIn(0, mediaList.lastIndex)]

    var showChrome by remember { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showLensFallbackDialog by remember { mutableStateOf(false) }
    var showLocalOcrQrSheet by remember { mutableStateOf(false) }
    var showMotionToolsSheet by remember { mutableStateOf(false) }
    var showPrivateShareSheet by remember { mutableStateOf(false) }
    var showAddToAlbumSheet by remember { mutableStateOf(false) }
    var isPlayingMotion by remember { mutableStateOf(false) }
    var extractedMotionFile by remember { mutableStateOf<File?>(null) }
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()

    // Local OCR & QR state
    var localOcrText by remember { mutableStateOf("") }
    var localQrCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var isScanningOcr by remember { mutableStateOf(false) }

    // Video playback controls state
    var videoSpeed by remember { mutableFloatStateOf(prefs.defaultVideoSpeed) }
    var videoLoop by remember { mutableStateOf(prefs.loopVideos) }
    var videoMuted by remember { mutableStateOf(prefs.muteVideosByDefault) }

    // Reset motion playback when swiping pages
    LaunchedEffect(currentItem.id) {
        isPlayingMotion = false
        extractedMotionFile = null
        if (currentItem.isMotionPhoto && prefs.motionPhotoAutoplay) {
            val info = viewModel.motionEngine.inspectMotionPhoto(currentItem.uri, currentItem.displayName, currentItem.sizeBytes)
            if (info.isPlayable) {
                extractedMotionFile = viewModel.motionEngine.extractEmbeddedVideoFile(
                    currentItem.uri, currentItem.id, info.videoOffset, info.videoLength
                )
                isPlayingMotion = extractedMotionFile != null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("media_viewer_root")
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = mediaList.getOrNull(page) ?: return@HorizontalPager
            val motionFile = extractedMotionFile
            if (item.isVideo) {
                VideoPlayerPage(
                    uri = item.uri,
                    isActivePage = page == pagerState.currentPage,
                    speed = videoSpeed,
                    loop = videoLoop,
                    muted = videoMuted,
                    autoplay = prefs.videoAutoplay,
                    onTapToggleChrome = { showChrome = !showChrome }
                )
            } else if (item.id == currentItem.id && isPlayingMotion && motionFile != null) {
                VideoPlayerPage(
                    uri = Uri.fromFile(motionFile),
                    isActivePage = true,
                    speed = 1.0f,
                    loop = true,
                    muted = false,
                    autoplay = true,
                    onTapToggleChrome = { isPlayingMotion = false }
                )
            } else {
                ZoomablePhotoPage(
                    item = item,
                    onSingleTap = { showChrome = !showChrome },
                    onLongPress = {
                        if (item.isMotionPhoto) {
                            scope.launch {
                                val info = viewModel.motionEngine.inspectMotionPhoto(item.uri, item.displayName, item.sizeBytes)
                                if (info.isPlayable) {
                                    extractedMotionFile = viewModel.motionEngine.extractEmbeddedVideoFile(
                                        item.uri, item.id, info.videoOffset, info.videoLength
                                    )
                                    isPlayingMotion = extractedMotionFile != null
                                } else {
                                    viewModel.showBanner("Motion stream could not be decoded for this proprietary format; displaying still image.")
                                }
                            }
                        }
                    }
                )
            }
        }

        // Top Overlay Bar
        AnimatedVisibility(
            visible = showChrome,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("viewer_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val dateStr = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
                        .format(Date(currentItem.effectiveDateMillis))
                    Text(
                        text = "$dateStr • ${formatFileSize(currentItem.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }

                // Motion Photo Toggle Button
                if (currentItem.isMotionPhoto) {
                    IconButton(
                        onClick = {
                            if (isPlayingMotion) {
                                isPlayingMotion = false
                            } else {
                                scope.launch {
                                    val info = viewModel.motionEngine.inspectMotionPhoto(currentItem.uri, currentItem.displayName, currentItem.sizeBytes)
                                    if (info.isPlayable) {
                                        extractedMotionFile = viewModel.motionEngine.extractEmbeddedVideoFile(
                                            currentItem.uri, currentItem.id, info.videoOffset, info.videoLength
                                        )
                                        isPlayingMotion = extractedMotionFile != null
                                    } else {
                                        viewModel.showBanner("Embedded motion video is unavailable for this file format.")
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("viewer_motion_play_button")
                    ) {
                        Icon(
                            if (isPlayingMotion) Icons.Filled.MotionPhotosPaused else Icons.Filled.MotionPhotosOn,
                            contentDescription = "Play Motion Photo",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Video Speed / Loop / Save Frame controls
                if (currentItem.isVideo) {
                    TextButton(onClick = {
                        videoSpeed = when (videoSpeed) {
                            0.5f -> 1.0f
                            1.0f -> 1.5f
                            1.5f -> 2.0f
                            else -> 0.5f
                        }
                    }) {
                        Text("${videoSpeed}x", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = { videoLoop = !videoLoop }) {
                        Icon(
                            Icons.Filled.Repeat,
                            contentDescription = "Loop video",
                            tint = if (videoLoop) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }

                IconButton(onClick = { viewModel.toggleFavorite(currentItem) }, modifier = Modifier.testTag("viewer_top_favorite_button")) {
                    Icon(
                        if (currentItem.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (currentItem.isFavorite) Color(0xFFFF6B6B) else Color.White
                    )
                }
                IconButton(onClick = { showInfoSheet = true }, modifier = Modifier.testTag("viewer_info_button")) {
                    Icon(Icons.Outlined.Info, contentDescription = "Details", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.testTag("viewer_more_button")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        if (!currentItem.isVideo) {
                            DropdownMenuItem(
                                text = { Text("Local OCR & QR Scan (Offline)") },
                                leadingIcon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showLocalOcrQrSheet = true
                                    isScanningOcr = true
                                    scope.launch {
                                        val (txt, codes) = viewModel.intelligenceEngine.scanSingleImageOcrAndQr(currentItem.uri)
                                        localOcrText = txt
                                        localQrCodes = codes
                                        isScanningOcr = false
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Private Share (Strip GPS/EXIF)") },
                                leadingIcon = { Icon(Icons.Outlined.PrivacyTip, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showPrivateShareSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export as PDF") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val uri = CreateStudioEngine.createDocumentPdf(context, viewModel.mediaRepo, listOf(currentItem))
                                        if (uri != null) {
                                            viewModel.recordCreation(
                                                outputUri = uri,
                                                displayName = "${currentItem.displayName.substringBeforeLast('.')}.pdf",
                                                mimeType = "application/pdf",
                                                creationType = CreationType.PDF,
                                                sourceMediaIds = listOf(currentItem.id),
                                                outputPath = "Downloads/Lumina PDFs"
                                            )
                                        }
                                        viewModel.showBanner(if (uri != null) "PDF saved to Downloads/Lumina PDFs." else "PDF creation failed.")
                                    }
                                }
                            )
                        }
                        if (currentItem.isMotionPhoto) {
                            DropdownMenuItem(
                                text = { Text("Motion Photo tools") },
                                leadingIcon = { Icon(Icons.Outlined.MotionPhotosAuto, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    showMotionToolsSheet = true
                                }
                            )
                        }
                        if (currentItem.isVideo) {
                            DropdownMenuItem(
                                text = { Text("Save video frame") },
                                leadingIcon = { Icon(Icons.Outlined.Camera, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    scope.launch {
                                        val frame = VideoEditorEngine.extractFrame(context, currentItem.uri, 1000L)
                                        if (frame != null) {
                                            val name = "Frame_${System.currentTimeMillis()}"
                                            val savedUri = viewModel.mediaRepo.saveBitmapToGallery(frame, name, "Pictures/Lumina Frames")
                                            frame.recycle()
                                            if (savedUri != null) {
                                                viewModel.recordCreation(
                                                    outputUri = savedUri,
                                                    displayName = name,
                                                    mimeType = "image/jpeg",
                                                    creationType = CreationType.EXTRACTED_FRAME,
                                                    sourceMediaIds = listOf(currentItem.id),
                                                    outputPath = "Pictures/Lumina Frames"
                                                )
                                            }
                                            viewModel.refreshLibrary()
                                            viewModel.showBanner("Video frame saved to Creations and Pictures/Lumina Frames.")
                                        }
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Add to album") },
                            leadingIcon = { Icon(Icons.Outlined.PhotoAlbum, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                showAddToAlbumSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Hide (Move to Private Album)") },
                            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onMoveToVault(listOf(currentItem))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (currentItem.isArchived) "Unarchive" else "Archive") },
                            leadingIcon = { Icon(Icons.Outlined.Archive, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                viewModel.toggleArchiveMedia(currentItem, !currentItem.isArchived)
                                viewModel.showBanner(if (currentItem.isArchived) "Removed from Archive." else "Moved to Archive.")
                            }
                        )
                    }
                }
            }
        }

        // Bottom Action Bar (Share | Edit | Google Lens | Favorite | Delete)
        AnimatedVisibility(
            visible = showChrome,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .navigationBarsPadding()
                    .padding(vertical = 10.dp, horizontal = 8.dp)
            ) {
                ViewerActionButton(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    tag = "viewer_share_button",
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = currentItem.mimeType
                            putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Share media"))
                        }.onFailure {
                            viewModel.showBanner("No compatible app found to share media.")
                        }
                    }
                )
                ViewerActionButton(
                    icon = Icons.Outlined.Tune,
                    label = "Edit",
                    tag = "viewer_edit_button",
                    onClick = {
                        if (currentItem.isVideo) onOpenVideoEditor(currentItem.id)
                        else onOpenPhotoEditor(currentItem.id)
                    }
                )
                if (!currentItem.isVideo) {
                    ViewerActionButton(
                        icon = Icons.Outlined.CenterFocusWeak,
                        label = "Lens",
                        tag = "viewer_lens_button",
                        onClick = {
                            if (prefs.offlineMode) {
                                viewModel.showBanner("Offline Mode is enabled. Disable Offline Mode to use external Google Lens, or use Local OCR & QR in More.")
                            } else {
                                scope.launch {
                                    val tempUri = viewModel.externalEngine.createTemporaryHandoffUri(currentItem.uri, currentItem.displayName)
                                    val lensIntent = tempUri?.let { viewModel.externalEngine.buildGoogleLensIntent(it) }
                                    if (lensIntent != null) {
                                        runCatching { context.startActivity(lensIntent) }
                                            .onFailure { showLensFallbackDialog = true }
                                    } else {
                                        showLensFallbackDialog = true
                                    }
                                }
                            }
                        }
                    )
                }
                ViewerActionButton(
                    icon = Icons.Outlined.PhotoAlbum,
                    label = "Album",
                    tag = "viewer_add_album_button",
                    onClick = { showAddToAlbumSheet = true }
                )
                ViewerActionButton(
                    icon = Icons.Outlined.Delete,
                    label = "Delete",
                    tag = "viewer_delete_button",
                    onClick = {
                        onRequestTrash(listOf(currentItem))
                    }
                )
            }
        }
    }

    // Google Lens Honest Fallback Dialog (Section 75)
    if (showLensFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showLensFallbackDialog = false },
            title = { Text("Google Lens Integration") },
            text = {
                Text(
                    "Direct Google Lens handoff requires the Google Lens or Google app to be installed. " +
                        "Online Lens features process images externally through Google. You can share this image via Android Share, " +
                        "or use Lumina's 100% offline Local OCR & QR Scanner right now."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showLensFallbackDialog = false
                    showLocalOcrQrSheet = true
                    isScanningOcr = true
                    scope.launch {
                        val (txt, codes) = viewModel.intelligenceEngine.scanSingleImageOcrAndQr(currentItem.uri)
                        localOcrText = txt
                        localQrCodes = codes
                        isScanningOcr = false
                    }
                }) { Text("Use Local OCR & QR") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showLensFallbackDialog = false
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = currentItem.mimeType
                        putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "Open with..."))
                    }.onFailure {
                        viewModel.showBanner("No compatible app found to open media.")
                    }
                }) { Text("Share / Open With") }
            }
        )
    }

    // Local OCR & QR/Barcode Scanner Sheet (never auto-opens unknown QR links)
    if (showLocalOcrQrSheet) {
        ModalBottomSheet(onDismissRequest = { showLocalOcrQrSheet = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text("Offline OCR & QR Scanner", style = MaterialTheme.typography.titleLarge)
                if (isScanningOcr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Scanning text and barcodes locally...")
                    }
                } else {
                    if (localQrCodes.isNotEmpty()) {
                        Text("Detected QR Codes / Barcodes", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        localQrCodes.forEach { code ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(code, style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { copyToClipboard(context, "QR Code", code); viewModel.showBanner("Copied decoded value.") }) {
                                            Text("Copy")
                                        }
                                        if (code.startsWith("http://") || code.startsWith("https://")) {
                                            Button(onClick = {
                                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code))) }
                                            }) { Text("Open Link") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text("Extracted Text (Local OCR)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    if (localOcrText.isBlank()) {
                        Text("No readable text detected in this image.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        SelectionContainerCard(localOcrText)
                        Button(onClick = {
                            copyToClipboard(context, "Extracted Text", localOcrText)
                            viewModel.showBanner("Extracted text copied to clipboard.")
                        }) { Text("Copy Extracted Text") }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Motion Photo Export & Best Frame Sheet (Section 63)
    if (showMotionToolsSheet) {
        var frames by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
        var loadingFrames by remember { mutableStateOf(true) }
        LaunchedEffect(currentItem.id) {
            loadingFrames = true
            val info = viewModel.motionEngine.inspectMotionPhoto(currentItem.uri, currentItem.displayName, currentItem.sizeBytes)
            if (info.isPlayable) {
                val vid = viewModel.motionEngine.extractEmbeddedVideoFile(currentItem.uri, currentItem.id, info.videoOffset, info.videoLength)
                extractedMotionFile = vid
                if (vid != null) {
                    frames = viewModel.motionEngine.extractFrames(vid, 6)
                }
            }
            loadingFrames = false
        }
        ModalBottomSheet(onDismissRequest = {
            frames.forEach { runCatching { it.recycle() } }
            showMotionToolsSheet = false
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Motion Photo Engine", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Original Motion Photo remains intact. Choose an export or pick the sharpest frame:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (loadingFrames) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (frames.isNotEmpty()) {
                    Text("Select Best Frame (Tap to Save as Still)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(frames) { idx, bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Frame ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        scope.launch {
                                            val name = "MotionFrame_${idx + 1}_${System.currentTimeMillis()}"
                                            val savedUri = viewModel.mediaRepo.saveBitmapToGallery(bmp, name, "Pictures/Lumina Motion")
                                            if (savedUri != null) {
                                                viewModel.recordCreation(
                                                    outputUri = savedUri,
                                                    displayName = name,
                                                    mimeType = "image/jpeg",
                                                    creationType = CreationType.EXTRACTED_FRAME,
                                                    sourceMediaIds = listOf(currentItem.id),
                                                    outputPath = "Pictures/Lumina Motion"
                                                )
                                            }
                                            viewModel.refreshLibrary()
                                            viewModel.showBanner("Saved frame #${idx + 1} as still photo.")
                                        }
                                    }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = extractedMotionFile != null,
                        onClick = {
                            scope.launch {
                                val bytes = extractedMotionFile?.readBytes() ?: return@launch
                                val name = "Motion_${System.currentTimeMillis()}.mp4"
                                val savedUri = viewModel.mediaRepo.saveBytesToGallery(bytes, name, "video/mp4", "Movies/Lumina Motion", isVideo = true)
                                if (savedUri != null) {
                                    viewModel.recordCreation(
                                        outputUri = savedUri,
                                        displayName = name,
                                        mimeType = "video/mp4",
                                        creationType = CreationType.MOVIE,
                                        sourceMediaIds = listOf(currentItem.id),
                                        outputPath = "Movies/Lumina Motion"
                                    )
                                }
                                viewModel.refreshLibrary()
                                viewModel.showBanner("Exported motion video to Creations and Movies/Lumina Motion.")
                                showMotionToolsSheet = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save as Video") }
                    OutlinedButton(
                        enabled = frames.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val gif = GifEncoder.encode(frames, delayMs = 200, maxDim = 420)
                                val name = "Motion_${System.currentTimeMillis()}.gif"
                                val savedUri = viewModel.mediaRepo.saveBytesToGallery(gif, name, "image/gif", "Pictures/Lumina GIFs")
                                if (savedUri != null) {
                                    viewModel.recordCreation(
                                        outputUri = savedUri,
                                        displayName = name,
                                        mimeType = "image/gif",
                                        creationType = CreationType.GIF,
                                        sourceMediaIds = listOf(currentItem.id),
                                        outputPath = "Pictures/Lumina GIFs"
                                    )
                                }
                                viewModel.refreshLibrary()
                                viewModel.showBanner("Exported Motion Photo as GIF and added to Creations.")
                                showMotionToolsSheet = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save as GIF") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Privacy-Aware Sharing Sheet (Section 81.5)
    if (showPrivateShareSheet) {
        var maxDim by remember { mutableFloatStateOf(1920f) }
        var quality by remember { mutableFloatStateOf(85f) }
        ModalBottomSheet(onDismissRequest = { showPrivateShareSheet = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Privacy-Aware Share", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Strips GPS coordinates, camera EXIF metadata, and embedded descriptions from a temporary outgoing copy. Original photo is untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Max Resolution: ${maxDim.toInt()}px", style = MaterialTheme.typography.labelLarge)
                Slider(value = maxDim, onValueChange = { maxDim = it }, valueRange = 720f..3840f)
                Text("JPEG Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 55f..95f)
                Button(
                    onClick = {
                        scope.launch {
                            val sanitizedUri = viewModel.externalEngine.createPrivacySanitizedShareUri(
                                currentItem.uri, maxDim.toInt(), quality.toInt()
                            )
                            showPrivateShareSheet = false
                            if (sanitizedUri != null) {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, sanitizedUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(share, "Share privacy-cleaned copy"))
                                }.onFailure {
                                    viewModel.showBanner("No compatible app found to share copy.")
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Share Sanitized Copy") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // EXIF Metadata, RGB Histogram & Local Tag/Place Editor Sheet (Section 81.1 & 81.13)
    if (showInfoSheet) {
        var exif by remember { mutableStateOf(ExifDetail()) }
        var histogram by remember { mutableStateOf<Triple<IntArray, IntArray, IntArray>?>(null) }
        var descInput by remember(currentItem.id) { mutableStateOf(currentItem.userDescription) }
        var tagsInput by remember(currentItem.id) { mutableStateOf(currentItem.userTags.joinToString(", ")) }
        var placeInput by remember(currentItem.id) { mutableStateOf(currentItem.placeLabel ?: "") }

        LaunchedEffect(currentItem.id) {
            if (!currentItem.isVideo) {
                exif = viewModel.mediaRepo.readExifDetails(currentItem.uri)
                val bmp = PhotoEditorEngine.loadBitmapForEditor(context, currentItem.uri, 256)
                if (bmp != null) {
                    histogram = PhotoEditorEngine.computeRgbHistogram(bmp)
                    bmp.recycle()
                }
            }
        }

        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text("Media Details & Metadata Editor", style = MaterialTheme.typography.titleLarge)
                Text(currentItem.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${currentItem.width} × ${currentItem.height} • ${formatFileSize(currentItem.sizeBytes)} • ${currentItem.mimeType}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Folder: ${currentItem.relativePath.ifBlank { currentItem.bucketName }}", style = MaterialTheme.typography.bodySmall)

                if (exif.cameraModel.isNotBlank() || exif.aperture.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Embedded Camera EXIF", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text("${exif.cameraMake} ${exif.cameraModel}".trim(), style = MaterialTheme.typography.bodyMedium)
                            val specs = listOf(exif.focalLength, exif.aperture, exif.shutterSpeed, exif.iso).filter { it.isNotBlank() }.joinToString("  •  ")
                            if (specs.isNotBlank()) Text(specs, style = MaterialTheme.typography.labelMedium)
                            if (exif.latitude != null && exif.longitude != null) {
                                Text("GPS: %.5f, %.5f".format(exif.latitude, exif.longitude), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // RGB Histogram Visualization
                histogram?.let { (r, g, b) ->
                    Text("RGB Histogram", style = MaterialTheme.typography.labelLarge)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF10131A))
                    ) {
                        val maxVal = maxOf(r.maxOrNull() ?: 1, g.maxOrNull() ?: 1, b.maxOrNull() ?: 1).coerceAtLeast(1)
                        val barW = size.width / 32f
                        for (i in 0 until 32) {
                            val x = i * barW
                            val rh = (r[i].toFloat() / maxVal) * size.height
                            val gh = (g[i].toFloat() / maxVal) * size.height
                            val bh = (b[i].toFloat() / maxVal) * size.height
                            drawRect(Color(0x88FF4D4D), Offset(x, size.height - rh), androidx.compose.ui.geometry.Size(barW, rh))
                            drawRect(Color(0x884DFF88), Offset(x, size.height - gh), androidx.compose.ui.geometry.Size(barW, gh))
                            drawRect(Color(0x884DA6FF), Offset(x, size.height - bh), androidx.compose.ui.geometry.Size(barW, bh))
                        }
                    }
                }

                HorizontalDivider()
                Text("Local Catalog Metadata (Does Not Alter Original File)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                OutlinedTextField(
                    value = descInput,
                    onValueChange = { descInput = it },
                    label = { Text("Description / Caption") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsInput,
                    onValueChange = { tagsInput = it },
                    label = { Text("Tags (comma separated)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = placeInput,
                    onValueChange = { placeInput = it },
                    label = { Text("Manual Location Label") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.updateMediaMetadata(
                                mediaId = currentItem.id,
                                description = descInput,
                                tagsCsv = tagsInput,
                                placeLabel = placeInput
                            )
                            showInfoSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Save Metadata") }
                    OutlinedButton(
                        onClick = {
                            viewModel.updateMediaMetadata(mediaId = currentItem.id, clearLocationLabel = true)
                            placeInput = ""
                        }
                    ) { Text("Clear Location") }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Add to Album Sheet
    if (showAddToAlbumSheet) {
        var newAlbumName by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showAddToAlbumSheet = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Add to album", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newAlbumName,
                        onValueChange = { newAlbumName = it },
                        placeholder = { Text("New album name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newAlbumName.isNotBlank(),
                        onClick = {
                            viewModel.createVirtualAlbum(newAlbumName.trim())
                            newAlbumName = ""
                        }
                    ) { Text("Create") }
                }
                if (virtualAlbums.isNotEmpty()) {
                    HorizontalDivider()
                    virtualAlbums.forEach { album ->
                        ListItem(
                            headlineContent = { Text(album.name) },
                            leadingContent = { Icon(Icons.Outlined.PhotoAlbum, contentDescription = null) },
                            modifier = Modifier.clickable {
                                viewModel.addMediaToVirtualAlbum(album.id, setOf(currentItem.id))
                                viewModel.showBanner("Added to ${album.name}.")
                                showAddToAlbumSheet = false
                            }
                        )
                    }
                } else {
                    Text(
                        "Create a virtual album above to organize items without duplicating files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    item: MediaItem,
    onSingleTap: () -> Unit,
    onLongPress: () -> Unit
) {
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.8f
                        }
                    },
                    onLongPress = { onLongPress() }
                )
            }
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 6f)
                    scale = nextScale
                    offset = if (nextScale > 1.05f) offset + pan else Offset.Zero
                }
            }
    ) {
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

@Composable
private fun VideoPlayerPage(
    uri: Uri,
    isActivePage: Boolean,
    speed: Float,
    loop: Boolean,
    muted: Boolean,
    autoplay: Boolean,
    onTapToggleChrome: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(uri))
            prepare()
            playWhenReady = autoplay && isActivePage
        }
    }

    LaunchedEffect(isActivePage) {
        if (!isActivePage) player.pause() else if (autoplay) player.play()
    }
    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LaunchedEffect(loop) { player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onTapToggleChrome() }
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
}

@Composable
private fun ViewerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f))
    }
}

@Composable
private fun SelectionContainerCard(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
