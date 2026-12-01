package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

object CreateStudioEngine {

    /**
     * Creates a multi-photo collage (2 to 9 images) with configurable spacing, corner radius,
     * background color, and optional caption header.
     */
    suspend fun createPhotoCollage(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>,
        spacingPx: Int = 18,
        cornerRadiusPx: Float = 24f,
        bgColorInt: Int = Color.parseColor("#111622"),
        caption: String = ""
    ): Uri? = withContext(Dispatchers.Default) {
        if (items.size < 2) return@withContext null
        val picked = items.take(9)
        val count = picked.size
        val cols = when {
            count <= 2 -> 2
            count <= 4 -> 2
            count <= 6 -> 3
            else -> 3
        }
        val rows = ceil(count.toDouble() / cols).toInt()
        val canvasW = 1600
        val captionHeight = if (caption.isNotBlank()) 110 else 0
        val cellW = (canvasW - spacingPx * (cols + 1)) / cols
        val cellH = (cellW * 1.05f).toInt()
        val canvasH = spacingPx * (rows + 1) + cellH * rows + captionHeight

        val out = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bgColorInt)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        picked.forEachIndexed { idx, item ->
            val r = idx / cols
            val c = idx % cols
            val left = spacingPx + c * (cellW + spacingPx)
            val top = spacingPx + r * (cellH + spacingPx)
            val dst = RectF(left.toFloat(), top.toFloat(), (left + cellW).toFloat(), (top + cellH).toFloat())

            val bmp = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, 900)
            if (bmp != null) {
                val srcRect = centerCropRect(bmp.width, bmp.height, cellW.toFloat() / cellH.toFloat())
                canvas.save()
                val clipPath = Path().apply { addRoundRect(dst, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW) }
                canvas.clipPath(clipPath)
                canvas.drawBitmap(bmp, srcRect, dst, paint)
                canvas.restore()
                bmp.recycle()
            }
        }

        if (caption.isNotBlank()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (Color.red(bgColorInt) + Color.green(bgColorInt) + Color.blue(bgColorInt) > 380) Color.BLACK else Color.WHITE
                textSize = 46f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            canvas.drawText(caption, canvasW / 2f, canvasH - 38f, textPaint)
        }

        val uri = mediaRepo.saveBitmapToGallery(
            bitmap = out,
            displayName = "Lumina_Collage_${System.currentTimeMillis()}",
            relativeFolder = "Pictures/Lumina Collages",
            format = "JPEG",
            quality = 94
        )
        out.recycle()
        uri
    }

    /**
     * Vertical or Horizontal Screenshot / Image Stitching with automatic overlap detection
     * or user-specified overlap trim percentage.
     */
    suspend fun stitchImages(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>,
        vertical: Boolean = true,
        autoRemoveOverlap: Boolean = true,
        manualOverlapPercent: Float = 0f
    ): Uri? = withContext(Dispatchers.Default) {
        if (items.size < 2) return@withContext null
        val bitmaps = items.take(8).mapNotNull { PhotoEditorEngine.loadBitmapForEditor(context, it.uri, 1280) }
        if (bitmaps.size < 2) {
            bitmaps.forEach { it.recycle() }
            return@withContext null
        }

        try {
            if (vertical) {
                val targetW = bitmaps.minOf { it.width }.coerceAtMost(1280)
                val normalized = bitmaps.map { bmp ->
                    if (bmp.width == targetW) bmp
                    else Bitmap.createScaledBitmap(bmp, targetW, (bmp.height * targetW.toFloat() / bmp.width).toInt().coerceAtLeast(1), true)
                }
                val overlaps = IntArray(normalized.size)
                for (i in 1 until normalized.size) {
                    overlaps[i] = if (manualOverlapPercent > 0f) {
                        (normalized[i].height * manualOverlapPercent.coerceIn(0f, 0.45f)).toInt()
                    } else if (autoRemoveOverlap) {
                        detectVerticalOverlapPx(normalized[i - 1], normalized[i])
                    } else 0
                }
                val totalH = normalized.mapIndexed { i, b -> (b.height - overlaps[i]).coerceAtLeast(20) }.sum()
                val out = Bitmap.createBitmap(targetW, totalH.coerceAtMost(12000), Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                var curY = 0
                normalized.forEachIndexed { idx, bmp ->
                    val cutTop = overlaps[idx]
                    val drawH = (bmp.height - cutTop).coerceAtLeast(1)
                    if (curY + drawH <= out.height) {
                        canvas.drawBitmap(bmp, Rect(0, cutTop, bmp.width, bmp.height), Rect(0, curY, targetW, curY + drawH), null)
                    }
                    curY += drawH
                }
                normalized.forEach { if (it !in bitmaps) it.recycle() }
                val uri = mediaRepo.saveBitmapToGallery(out, "Lumina_Stitch_${System.currentTimeMillis()}", "Pictures/Lumina Stitched", "PNG", 100)
                out.recycle()
                uri
            } else {
                val targetH = bitmaps.minOf { it.height }.coerceAtMost(1280)
                val normalized = bitmaps.map { bmp ->
                    if (bmp.height == targetH) bmp
                    else Bitmap.createScaledBitmap(bmp, (bmp.width * targetH.toFloat() / bmp.height).toInt().coerceAtLeast(1), targetH, true)
                }
                val totalW = normalized.sumOf { it.width }.coerceAtMost(12000)
                val out = Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                var curX = 0
                normalized.forEach { bmp ->
                    if (curX + bmp.width <= out.width) {
                        canvas.drawBitmap(bmp, curX.toFloat(), 0f, null)
                    }
                    curX += bmp.width
                }
                normalized.forEach { if (it !in bitmaps) it.recycle() }
                val uri = mediaRepo.saveBitmapToGallery(out, "Lumina_StitchH_${System.currentTimeMillis()}", "Pictures/Lumina Stitched", "PNG", 100)
                out.recycle()
                uri
            }
        } finally {
            bitmaps.forEach { runCatching { it.recycle() } }
        }
    }

    private fun detectVerticalOverlapPx(topBmp: Bitmap, bottomBmp: Bitmap): Int {
        val maxSearch = min(topBmp.height / 3, bottomBmp.height / 3).coerceAtMost(260)
        if (maxSearch < 24) return 0
        val w = min(topBmp.width, bottomBmp.width)
        val sampleStepX = maxOf(1, w / 24)
        var bestOverlap = 0
        var bestDiff = Double.MAX_VALUE

        for (overlap in 24..maxSearch step 8) {
            var diffSum = 0.0
            var count = 0
            for (dy in 0 until 16 step 4) {
                val yTop = topBmp.height - overlap + dy
                val yBot = dy
                if (yTop !in 0 until topBmp.height || yBot !in 0 until bottomBmp.height) continue
                for (x in 0 until w step sampleStepX) {
                    val c1 = topBmp.getPixel(x, yTop)
                    val c2 = bottomBmp.getPixel(x, yBot)
                    diffSum += abs(Color.red(c1) - Color.red(c2)) + abs(Color.green(c1) - Color.green(c2)) + abs(Color.blue(c1) - Color.blue(c2))
                    count++
                }
            }
            val avg = diffSum / maxOf(1, count)
            if (avg < bestDiff) {
                bestDiff = avg
                bestOverlap = overlap
            }
        }
        return if (bestDiff < 26.0) bestOverlap else 0
    }

    /**
     * Local multi-page Document PDF creation via Android PdfDocument (zero cloud conversion).
     */
    suspend fun createDocumentPdf(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>,
        pageSizePreset: String = "A4", // A4, LETTER, FIT
        rotateDegrees: Int = 0
    ): Uri? = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext null
        val pdf = PdfDocument()
        try {
            items.forEachIndexed { idx, item ->
                val raw = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, 1600) ?: return@forEachIndexed
                val bmp = if (rotateDegrees != 0) {
                    val m = Matrix().apply { postRotate(rotateDegrees.toFloat()) }
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { raw.recycle() }
                } else raw

                val (pageW, pageH) = when (pageSizePreset) {
                    "LETTER" -> 612 to 792
                    "FIT" -> bmp.width.coerceIn(300, 1200) to bmp.height.coerceIn(300, 1600)
                    else -> 595 to 842 // A4 72dpi
                }
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdf.startPage(pageInfo)
                page.canvas.drawColor(Color.WHITE)

                val margin = if (pageSizePreset == "FIT") 0f else 24f
                val availW = pageW - margin * 2
                val availH = pageH - margin * 2
                val scale = minOf(availW / bmp.width, availH / bmp.height)
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f
                page.canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
                bmp.recycle()
            }
            val bos = ByteArrayOutputStream()
            pdf.writeTo(bos)
            mediaRepo.saveBytesToGallery(
                bytes = bos.toByteArray(),
                displayName = "Lumina_Document_${System.currentTimeMillis()}.pdf",
                mimeType = "application/pdf",
                relativeFolder = "Download/Lumina PDFs",
                isVideo = false
            )
        } catch (_: Exception) {
            null
        } finally {
            pdf.close()
        }
    }

    /**
     * Local Animated GIF Maker from multiple photos.
     */
    suspend fun createGifFromPhotos(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>,
        frameDelayMs: Int = 350
    ): Uri? = withContext(Dispatchers.Default) {
        if (items.size < 2) return@withContext null
        val bitmaps = items.take(20).mapNotNull { PhotoEditorEngine.loadBitmapForEditor(context, it.uri, 512) }
        if (bitmaps.size < 2) {
            bitmaps.forEach { it.recycle() }
            return@withContext null
        }
        try {
            val bytes = GifEncoder.encode(bitmaps, delayMs = frameDelayMs, maxDim = 480)
            mediaRepo.saveBytesToGallery(
                bytes = bytes,
                displayName = "Lumina_GIF_${System.currentTimeMillis()}.gif",
                mimeType = "image/gif",
                relativeFolder = "Pictures/Lumina GIFs",
                isVideo = false
            )
        } finally {
            bitmaps.forEach { runCatching { it.recycle() } }
        }
    }

    /**
     * Contact Sheet generator with grid thumbnails + filenames.
     */
    suspend fun createContactSheet(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>
    ): Uri? = withContext(Dispatchers.Default) {
        if (items.isEmpty()) return@withContext null
        val picked = items.take(16)
        val cols = 4
        val rows = ceil(picked.size / cols.toDouble()).toInt()
        val w = 1600
        val pad = 28
        val cellW = (w - pad * (cols + 1)) / cols
        val cellH = cellW + 46
        val h = pad * (rows + 1) + cellH * rows + 80
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.parseColor("#0E1117"))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B759")
            textSize = 36f
            isFakeBoldText = true
        }
        c.drawText("LUMINA CONTACT SHEET • ${picked.size} FRAMES", pad.toFloat(), 54f, titlePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            textSize = 22f
        }
        picked.forEachIndexed { idx, item ->
            val r = idx / cols; val col = idx % cols
            val x = pad + col * (cellW + pad)
            val y = 80 + pad + r * (cellH + pad)
            val bmp = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, 500)
            if (bmp != null) {
                val src = centerCropRect(bmp.width, bmp.height, 1f)
                c.drawBitmap(bmp, src, Rect(x, y, x + cellW, y + cellW), null)
                bmp.recycle()
            }
            c.drawText(item.displayName.take(22), x.toFloat(), (y + cellW + 30).toFloat(), labelPaint)
        }
        val uri = mediaRepo.saveBitmapToGallery(out, "Lumina_ContactSheet_${System.currentTimeMillis()}", "Pictures/Lumina Sheets", "JPEG", 92)
        out.recycle()
        uri
    }

    /**
     * Batch Compressor / Resizer / Format Converter / Batch Watermark.
     */
    suspend fun runBatchPhotoProcess(
        context: Context,
        mediaRepo: MediaStoreRepository,
        items: List<MediaItem>,
        maxDimension: Int = 1920,
        quality: Int = 82,
        format: String = "JPEG",
        watermarkText: String = "",
        namePrefix: String = "Lumina_Batch"
    ): Int = withContext(Dispatchers.Default) {
        var successCount = 0
        items.forEachIndexed { idx, item ->
            if (item.isVideo) return@forEachIndexed
            val bmp = PhotoEditorEngine.loadBitmapForEditor(context, item.uri, maxDimension) ?: return@forEachIndexed
            val processed = if (watermarkText.isNotBlank()) {
                PhotoEditorEngine.renderEditedBitmap(
                    bmp,
                    PhotoEditState(watermark = WatermarkConfig(enabled = true, text = watermarkText, opacity = 0.55f))
                ).also { bmp.recycle() }
            } else bmp

            val uri = mediaRepo.saveBitmapToGallery(
                bitmap = processed,
                displayName = "${namePrefix}_${idx + 1}_${System.currentTimeMillis()}",
                relativeFolder = "Pictures/Lumina Processed",
                format = format,
                quality = quality
            )
            processed.recycle()
            if (uri != null) successCount++
        }
        successCount
    }

    private fun centerCropRect(srcW: Int, srcH: Int, targetAspect: Float): Rect {
        val srcAspect = srcW.toFloat() / srcH.toFloat()
        return if (srcAspect > targetAspect) {
            val newW = (srcH * targetAspect).toInt()
            val xOff = (srcW - newW) / 2
            Rect(xOff, 0, xOff + newW, srcH)
        } else {
            val newH = (srcW / targetAspect).toInt()
            val yOff = (srcH - newH) / 2
            Rect(0, yOff, srcW, yOff + newH)
        }
    }
}
