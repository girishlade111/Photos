package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class MotionPhotoInfo(
    val isMotionPhoto: Boolean,
    val videoOffset: Long = -1L,
    val videoLength: Long = -1L,
    val formatLabel: String = "Standard Image",
    val isPlayable: Boolean = false
)

class MotionPhotoEngine(private val context: Context) {

    private val motionCacheDir: File by lazy {
        File(context.cacheDir, "motion").apply { mkdirs() }
    }

    /**
     * Parses official Android Motion Photo v1/v2 XMP metadata, Samsung MotionPhoto_Data marker,
     * and embedded ISO BMFF (ftypmp42 / ftypisom) trailers without duplicating files.
     */
    suspend fun inspectMotionPhoto(uri: Uri, displayName: String, fileSize: Long): MotionPhotoInfo =
        withContext(Dispatchers.IO) {
            if (fileSize <= 0L || fileSize > 80L * 1024L * 1024L) {
                return@withContext MotionPhotoInfo(false)
            }
            try {
                // Read header chunk (up to 128 KB) for XMP Motion Photo v1/v2 metadata
                val headerBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(minOf(fileSize, 131072L).toInt())
                    var total = 0
                    while (total < buf.size) {
                        val read = input.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    buf.copyOf(total)
                } ?: return@withContext MotionPhotoInfo(false)

                val headerText = String(headerBytes, Charsets.ISO_8859_1)

                // 1. Official Android Motion Photo v2 (Camera:MotionPhoto="1" + Item:Length)
                if (headerText.contains("MotionPhoto=\"1\"") || headerText.contains("MotionPhoto>1<")) {
                    val lengthRegex = Regex("""Item:Mime="video/mp4"[^>]*Item:Length="(\d+)"""")
                    val altRegex = Regex("""Item:Length="(\d+)"[^>]*Item:Mime="video/mp4"""")
                    val lenStr = lengthRegex.find(headerText)?.groupValues?.getOrNull(1)
                        ?: altRegex.find(headerText)?.groupValues?.getOrNull(1)
                    val videoLen = lenStr?.toLongOrNull() ?: -1L
                    if (videoLen in 1024L until fileSize) {
                        return@withContext MotionPhotoInfo(
                            isMotionPhoto = true,
                            videoOffset = fileSize - videoLen,
                            videoLength = videoLen,
                            formatLabel = "Android Motion Photo v2",
                            isPlayable = true
                        )
                    }
                }

                // 2. Google Pixel Legacy MicroVideo v1 (GCamera:MicroVideoOffset)
                val microRegex = Regex("""MicroVideoOffset="(\d+)"""")
                val microOffsetFromEnd = microRegex.find(headerText)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (microOffsetFromEnd != null && microOffsetFromEnd in 1024L until fileSize) {
                    return@withContext MotionPhotoInfo(
                        isMotionPhoto = true,
                        videoOffset = fileSize - microOffsetFromEnd,
                        videoLength = microOffsetFromEnd,
                        formatLabel = "Google Motion Photo v1",
                        isPlayable = true
                    )
                }

                // 3. Fast filename/marker check before scanning tail for Samsung / OEM Motion Photos
                val lowerName = displayName.lowercase()
                val looksMotionByName = lowerName.contains("mvimg") ||
                    lowerName.contains(".mp.") ||
                    lowerName.startsWith("mp_") ||
                    lowerName.contains("motion")

                if (looksMotionByName || headerText.contains("MotionPhoto") || headerText.contains("MicroVideo")) {
                    // Scan embedded MP4 box signature or Samsung MotionPhoto_Data marker
                    val tailInfo = scanEmbeddedMp4Trailer(uri, fileSize)
                    if (tailInfo != null) return@withContext tailInfo
                }

                MotionPhotoInfo(false)
            } catch (_: Exception) {
                MotionPhotoInfo(false)
            }
        }

    private fun scanEmbeddedMp4Trailer(uri: Uri, fileSize: Long): MotionPhotoInfo? {
        val maxScan = minOf(fileSize, 12L * 1024L * 1024L)
        val startSkip = fileSize - maxScan
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            if (startSkip > 0) {
                var skipped = 0L
                while (skipped < startSkip) {
                    val s = input.skip(startSkip - skipped)
                    if (s <= 0) break
                    skipped += s
                }
            }
            input.readBytes()
        } ?: return null

        // Check Samsung "MotionPhoto_Data" marker
        val samsungMarker = "MotionPhoto_Data".toByteArray(Charsets.US_ASCII)
        val sIdx = indexOfBytes(bytes, samsungMarker)
        if (sIdx >= 0) {
            val mp4Start = sIdx + samsungMarker.size
            if (mp4Start < bytes.size - 1024) {
                return MotionPhotoInfo(
                    isMotionPhoto = true,
                    videoOffset = startSkip + mp4Start,
                    videoLength = bytes.size.toLong() - mp4Start,
                    formatLabel = "Samsung Motion Photo",
                    isPlayable = true
                )
            }
        }

        // Check generic embedded MP4 'ftyp' box after JPEG EOI (0xFF 0xD9)
        val ftyp = byteArrayOf('f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        val fIdx = indexOfBytes(bytes, ftyp)
        if (fIdx >= 4 && fIdx < bytes.size - 1024) {
            val boxStart = fIdx - 4
            return MotionPhotoInfo(
                isMotionPhoto = true,
                videoOffset = startSkip + boxStart,
                videoLength = bytes.size.toLong() - boxStart,
                formatLabel = "OEM Motion Photo",
                isPlayable = true
            )
        }
        return null
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    /**
     * Extracts the embedded MP4 video stream to app-private motion cache for ExoPlayer playback.
     */
    suspend fun extractEmbeddedVideoFile(uri: Uri, mediaId: Long, offset: Long, length: Long): File? =
        withContext(Dispatchers.IO) {
            if (offset <= 0L || length <= 0L) return@withContext null
            val outFile = File(motionCacheDir, "mp_$mediaId.mp4")
            if (outFile.exists() && outFile.length() == length) return@withContext outFile
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    var skipped = 0L
                    while (skipped < offset) {
                        val s = input.skip(offset - skipped)
                        if (s <= 0) break
                        skipped += s
                    }
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(16384)
                        var remaining = length
                        while (remaining > 0) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val read = input.read(buf, 0, toRead)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            remaining -= read
                        }
                    }
                }
                if (outFile.exists() && outFile.length() > 512L) outFile else null
            } catch (_: Exception) {
                outFile.delete()
                null
            }
        }

    /**
     * Extracts selectable frames from a Motion Photo's embedded MP4 video for "Select Best Frame".
     */
    suspend fun extractFrames(videoFile: File, count: Int = 6): List<Bitmap> = withContext(Dispatchers.IO) {
        val frames = mutableListOf<Bitmap>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1500L
            val stepUs = (durationMs * 1000L) / maxOf(1, count)
            for (i in 0 until count) {
                val bmp = retriever.getFrameAtTime(i * stepUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) frames.add(bmp)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }
        frames
    }

    fun clearMotionCache() {
        motionCacheDir.listFiles()?.forEach { it.delete() }
    }
}
