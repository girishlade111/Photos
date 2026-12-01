package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

data class VideoClipSegment(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = durationMs,
    val speed: Float = 1.0f,
    val rotationDeg: Float = 0f,
    val flipHorizontal: Boolean = false
)

enum class VideoFilterOption(val label: String) {
    NONE("Original"),
    GRAYSCALE("B&W"),
    INVERTED("Negative"),
    WARM_CINEMA("Cinematic"),
    VIVID("Vivid"),
    VINTAGE("Vintage")
}

enum class VideoExportResolution(val label: String, val heightPx: Int?) {
    ORIGINAL("Original", null),
    RES_480P("480p", 480),
    RES_720P("720p HD", 720),
    RES_1080P("1080p Full HD", 1080),
    RES_1440P("1440p QHD", 1440),
    RES_4K("4K UHD", 2160)
}

data class VideoEditProject(
    val clips: List<VideoClipSegment> = emptyList(),
    val brightness: Float = 0f, // -1..1
    val contrast: Float = 0f,   // -1..1
    val saturation: Float = 0f, // -1..1
    val filter: VideoFilterOption = VideoFilterOption.NONE,
    val muteOriginalAudio: Boolean = false,
    val overlayText: String = "",
    val watermarkText: String = "",
    val transitionName: String = "Cut",
    val privacyBlurEnabled: Boolean = false,
    val exportResolution: VideoExportResolution = VideoExportResolution.RES_1080P,
    val exportFps: Int = 30
)

data class VideoExportStatus(
    val isExporting: Boolean = false,
    val progressPercent: Int = 0,
    val outputUri: Uri? = null,
    val errorMessage: String? = null
)

object VideoEditorEngine {

    /**
     * Extracts a single full-quality video frame at timestampMs for "Save Video Frame".
     */
    suspend fun extractFrame(context: Context, uri: Uri, timeMs: Long): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Converts a trimmed video range into an offline animated GIF89a saved to Pictures/Lumina GIFs.
     */
    suspend fun exportVideoRangeToGif(
        context: Context,
        mediaRepo: MediaStoreRepository,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        frameCount: Int = 12
    ): Uri? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(context, uri)
            val span = (endMs - startMs).coerceAtLeast(500L)
            val step = span / maxOf(1, frameCount)
            for (i in 0 until frameCount) {
                val bmp = retriever.getFrameAtTime((startMs + i * step) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) frames.add(bmp)
            }
            if (frames.isEmpty()) return@withContext null
            val gifBytes = GifEncoder.encode(frames, delayMs = (step.toInt()).coerceIn(80, 450), maxDim = 420)
            mediaRepo.saveBytesToGallery(
                bytes = gifBytes,
                displayName = "Lumina_Clip_${System.currentTimeMillis()}.gif",
                mimeType = "image/gif",
                relativeFolder = "Pictures/Lumina GIFs",
                isVideo = false
            )
        } catch (_: Exception) {
            null
        } finally {
            frames.forEach { runCatching { it.recycle() } }
            runCatching { retriever.release() }
        }
    }

    /**
     * Hardware-accelerated local video export using AndroidX Media3 Transformer.
     * Supports multi-clip joining, trimming, rotation/flip, brightness/contrast/saturation/filters,
     * speed change, audio muting, and target resolution export while strictly preserving originals.
     */
    @OptIn(UnstableApi::class)
    suspend fun exportVideoProject(
        context: Context,
        mediaRepo: MediaStoreRepository,
        project: VideoEditProject,
        onProgress: (Int) -> Unit
    ): Result<Uri> {
        if (project.clips.isEmpty()) return Result.failure(IllegalArgumentException("No video clips in timeline."))

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val tempOut = File(outDir, "lumina_video_${System.currentTimeMillis()}.mp4")
        if (tempOut.exists()) tempOut.delete()

        val editedItems = project.clips.map { clip ->
            val clipping = Media3Item.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                .apply {
                    if (clip.trimEndMs > clip.trimStartMs) setEndPositionMs(clip.trimEndMs)
                }
                .build()

            val media3Item = Media3Item.Builder()
                .setUri(clip.uri)
                .setClippingConfiguration(clipping)
                .build()

            val videoEffects = mutableListOf<Effect>()
            if (clip.rotationDeg != 0f || clip.flipHorizontal) {
                videoEffects.add(
                    ScaleAndRotateTransformation.Builder()
                        .setRotationDegrees(clip.rotationDeg)
                        .setScale(if (clip.flipHorizontal) -1f else 1f, 1f)
                        .build()
                )
            }
            if (project.brightness != 0f) {
                videoEffects.add(Brightness(project.brightness.coerceIn(-0.8f, 0.8f)))
            }
            if (project.contrast != 0f) {
                videoEffects.add(Contrast(project.contrast.coerceIn(-0.8f, 0.8f)))
            }
            if (project.saturation != 0f || project.filter == VideoFilterOption.VIVID) {
                val sat = ((project.saturation * 100f) + if (project.filter == VideoFilterOption.VIVID) 35f else 0f).coerceIn(-100f, 100f)
                videoEffects.add(HslAdjustment.Builder().adjustSaturation(sat).build())
            }
            when (project.filter) {
                VideoFilterOption.GRAYSCALE -> videoEffects.add(RgbFilter.createGrayscaleFilter())
                VideoFilterOption.INVERTED -> videoEffects.add(RgbFilter.createInvertedFilter())
                VideoFilterOption.WARM_CINEMA -> videoEffects.add(HslAdjustment.Builder().adjustHue(12f).adjustSaturation(15f).build())
                VideoFilterOption.VINTAGE -> videoEffects.add(HslAdjustment.Builder().adjustHue(20f).adjustSaturation(-25f).build())
                else -> {}
            }
            project.exportResolution.heightPx?.let { targetH ->
                videoEffects.add(Presentation.createForHeight(targetH))
            }

            val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
            if (clip.speed != 1.0f && !project.muteOriginalAudio) {
                audioProcessors.add(SonicAudioProcessor().apply { setSpeed(clip.speed.coerceIn(0.25f, 4.0f)) })
            }

            EditedMediaItem.Builder(media3Item)
                .setRemoveAudio(project.muteOriginalAudio)
                .setEffects(Effects(audioProcessors, videoEffects))
                .build()
        }

        val composition = Composition.Builder(EditedMediaItemSequence(editedItems)).build()

        val exportResult: Result<File> = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val handler = Handler(Looper.getMainLooper())
                var transformer: Transformer? = null
                val progressHolder = ProgressHolder()
                var finished = false

                val pollRunnable = object : Runnable {
                    override fun run() {
                        if (finished) return
                        val state = transformer?.getProgress(progressHolder) ?: Transformer.PROGRESS_STATE_NOT_STARTED
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(progressHolder.progress.coerceIn(0, 99))
                        }
                        handler.postDelayed(this, 200L)
                    }
                }

                transformer = Transformer.Builder(context)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            finished = true
                            handler.removeCallbacks(pollRunnable)
                            onProgress(100)
                            if (cont.isActive) cont.resume(Result.success(tempOut))
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            finished = true
                            handler.removeCallbacks(pollRunnable)
                            tempOut.delete()
                            if (cont.isActive) cont.resume(Result.failure(exportException))
                        }
                    })
                    .build()

                cont.invokeOnCancellation {
                    finished = true
                    handler.removeCallbacks(pollRunnable)
                    transformer.cancel()
                    tempOut.delete()
                }

                transformer.start(composition, tempOut.absolutePath)
                handler.post(pollRunnable)
            }
        }

        if (exportResult.isFailure) {
            return Result.failure(exportResult.exceptionOrNull() ?: Exception("Export failed"))
        }

        // Move completed MP4 into public Movies/Lumina Edited
        return withContext(Dispatchers.IO) {
            try {
                val bytes = tempOut.readBytes()
                val saved = mediaRepo.saveBytesToGallery(
                    bytes = bytes,
                    displayName = "Lumina_Video_${System.currentTimeMillis()}.mp4",
                    mimeType = "video/mp4",
                    relativeFolder = "Movies/Lumina Edited",
                    isVideo = true
                )
                tempOut.delete()
                if (saved != null) Result.success(saved) else Result.failure(Exception("Could not save exported video to MediaStore."))
            } catch (e: Exception) {
                tempOut.delete()
                Result.failure(e)
            }
        }
    }
}
