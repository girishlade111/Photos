package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class PhotoFilterPreset(val label: String) {
    ORIGINAL("Original"),
    NATURAL("Natural"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    VINTAGE("Vintage"),
    RETRO("Retro"),
    CINEMATIC("Cinematic"),
    FILM("Film"),
    BW("B&W"),
    MATTE("Matte"),
    SOFT("Soft"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait"),
    FOOD("Food"),
    NIGHT("Night"),
    HIGH_CONTRAST("Hi-Contrast"),
    PASTEL("Pastel"),
    MOODY("Moody"),
    SEPIA("Sepia")
}

enum class CropAspectRatio(val label: String, val ratio: Float?) {
    FREE("Free", null),
    ORIGINAL("Original", -1f),
    SQUARE("1:1", 1f),
    PORTRAIT_4_5("4:5", 0.8f),
    PORTRAIT_3_4("3:4", 0.75f),
    STORY_9_16("9:16", 9f / 16f),
    LANDSCAPE_4_3("4:3", 4f / 3f),
    LANDSCAPE_3_2("3:2", 1.5f),
    WIDE_16_9("16:9", 16f / 9f)
}

enum class MarkupTool(val label: String) {
    PEN("Pen"),
    MARKER("Marker"),
    HIGHLIGHTER("Highlighter"),
    ARROW("Arrow"),
    LINE("Line"),
    RECT("Rectangle"),
    CIRCLE("Circle"),
    BLUR_BRUSH("Blur Brush"),
    PIXELATE_BRUSH("Pixelate"),
    REDACT_SOLID("Privacy Mask"),
    HEAL_ERASER("Spot Restore"),
    DODGE("Brighten"),
    BURN("Darken")
}

enum class CanvasBackgroundStyle(val label: String) {
    NONE("None"),
    SOLID_WHITE("White Frame"),
    SOLID_BLACK("Black Frame"),
    SOLID_CREAM("Warm Paper"),
    GRADIENT_SUNSET("Amber Gradient"),
    BLUR_IMAGE("Blurred Photo")
}

data class NormalizedPoint(val x: Float, val y: Float)

data class MarkupStroke(
    val id: String,
    val tool: MarkupTool,
    val colorInt: Int,
    val strokeWidthNorm: Float, // relative to min(w,h)
    val opacity: Float = 1f,
    val points: List<NormalizedPoint>,
    val visible: Boolean = true
)

data class TextOverlayLayer(
    val id: String,
    val text: String,
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val sizeSpNorm: Float = 0.06f,
    val colorInt: Int = Color.WHITE,
    val bgColorInt: Int = Color.TRANSPARENT,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val hasShadow: Boolean = true,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val visible: Boolean = true
)

data class StickerOverlayLayer(
    val id: String,
    val glyph: String,
    val xNorm: Float = 0.5f,
    val yNorm: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val visible: Boolean = true
)

data class WatermarkConfig(
    val enabled: Boolean = false,
    val text: String = "",
    val opacity: Float = 0.45f,
    val colorInt: Int = Color.WHITE,
    val scale: Float = 1f,
    val tiled: Boolean = false,
    val position: String = "BOTTOM_RIGHT" // TOP_LEFT, TOP_RIGHT, CENTER, BOTTOM_LEFT, BOTTOM_RIGHT
)

data class PhotoEditState(
    // Crop & Transform
    val rotation90Steps: Int = 0, // 0, 1, 2, 3
    val straightenDeg: Float = 0f, // -45..45
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val cropAspect: CropAspectRatio = CropAspectRatio.FREE,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val canvasBackground: CanvasBackgroundStyle = CanvasBackgroundStyle.NONE,
    val canvasPaddingNorm: Float = 0.06f,

    // Light (-1f..1f unless noted)
    val brightness: Float = 0f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val gamma: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f, // 0..1

    // Color
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val hueShift: Float = 0f, // -180..180
    val redGain: Float = 0f,
    val greenGain: Float = 0f,
    val blueGain: Float = 0f,

    // Detail
    val sharpness: Float = 0f, // 0..1
    val clarity: Float = 0f, // 0..1
    val dehaze: Float = 0f, // 0..1
    val smoothness: Float = 0f, // 0..1
    val grain: Float = 0f, // 0..1

    // Filter
    val filterPreset: PhotoFilterPreset = PhotoFilterPreset.ORIGINAL,
    val filterIntensity: Float = 1f,

    // Overlays & Privacy & Retouch Layers
    val strokes: List<MarkupStroke> = emptyList(),
    val textLayers: List<TextOverlayLayer> = emptyList(),
    val stickerLayers: List<StickerOverlayLayer> = emptyList(),
    val watermark: WatermarkConfig = WatermarkConfig()
)

object PhotoEditorEngine {

    suspend fun loadBitmapForEditor(context: Context, uri: Uri, maxDim: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val maxSrc = maxOf(opts.outWidth, opts.outHeight)
            if (maxSrc <= 0) return@withContext null
            var sample = 1
            while (maxSrc / sample > maxDim * 2) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                ?: return@withContext null
            if (maxOf(raw.width, raw.height) > maxDim) {
                val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    maxOf(1, (raw.width * scale).toInt()),
                    maxOf(1, (raw.height * scale).toInt()),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            } else raw
        } catch (_: Exception) {
            null
        }
    }

    suspend fun renderEditedBitmap(source: Bitmap, state: PhotoEditState): Bitmap = withContext(Dispatchers.Default) {
        // 1. Geometric Transform (Rotate 90, Straighten, Flip)
        val matrix = Matrix().apply {
            val totalAngle = (state.rotation90Steps * 90f) + state.straightenDeg
            if (totalAngle != 0f) postRotate(totalAngle)
            val sx = if (state.flipHorizontal) -1f else 1f
            val sy = if (state.flipVertical) -1f else 1f
            if (sx != 1f || sy != 1f) postScale(sx, sy)
        }
        val transformed = if (!matrix.isIdentity) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 2. Crop (Aspect Ratio or Free Crop)
        val cropped = applyCrop(transformed, state)
        if (cropped !== transformed) transformed.recycle()

        // 3. Apply ColorMatrix (Light, Color, Dehaze, Clarity, Filter Preset)
        val working = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(working)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(buildCompositeColorMatrix(state))
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        cropped.recycle()

        // 4. Local Detail operations (Smoothness, Sharpness, Film Grain)
        if (state.smoothness > 0.05f) {
            applySimpleSoften(working, state.smoothness)
        }
        if (state.sharpness > 0.05f) {
            applySimpleSharpen(working, state.sharpness)
        }
        if (state.grain > 0.02f) {
            applyFilmGrain(working, state.grain)
        }

        // 5. Vignette & Fade
        if (state.vignette > 0.01f) {
            val radius = maxOf(working.width, working.height) * 0.72f
            val grad = RadialGradient(
                working.width / 2f, working.height / 2f, radius,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((state.vignette * 210).toInt().coerceIn(0, 230), 0, 0, 0)),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, working.width.toFloat(), working.height.toFloat(), Paint().apply { shader = grad })
        }

        // 6. Privacy Blur / Pixelate / Retouch / Markup Strokes (baked irreversibly into pixels)
        renderStrokes(working, canvas, state.strokes)

        // 7. Stickers
        state.stickerLayers.filter { it.visible }.forEach { sticker ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = minOf(working.width, working.height) * 0.14f * sticker.scale
                textAlign = Paint.Align.CENTER
                alpha = (sticker.opacity * 255).toInt().coerceIn(0, 255)
            }
            canvas.save()
            canvas.translate(sticker.xNorm * working.width, sticker.yNorm * working.height)
            canvas.rotate(sticker.rotationDeg)
            canvas.drawText(sticker.glyph, 0f, p.textSize * 0.35f, p)
            canvas.restore()
        }

        // 8. Text Overlays
        state.textLayers.filter { it.visible && it.text.isNotBlank() }.forEach { layer ->
            val tfStyle = when {
                layer.isBold && layer.isItalic -> Typeface.BOLD_ITALIC
                layer.isBold -> Typeface.BOLD
                layer.isItalic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.colorInt
                alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
                textSize = (minOf(working.width, working.height) * layer.sizeSpNorm).coerceAtLeast(18f)
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, tfStyle)
                if (layer.hasShadow) setShadowLayer(8f, 2f, 3f, Color.argb(170, 0, 0, 0))
            }
            val cx = layer.xNorm * working.width
            val cy = layer.yNorm * working.height
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(layer.rotationDeg)
            if (layer.bgColorInt != Color.TRANSPARENT) {
                val tw = textPaint.measureText(layer.text)
                val pad = textPaint.textSize * 0.35f
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = layer.bgColorInt
                    alpha = (layer.opacity * 210).toInt().coerceIn(0, 255)
                }
                canvas.drawRoundRect(
                    RectF(-tw / 2f - pad, -textPaint.textSize, tw / 2f + pad, pad * 0.8f),
                    pad * 0.6f, pad * 0.6f, bgPaint
                )
            }
            canvas.drawText(layer.text, 0f, 0f, textPaint)
            canvas.restore()
        }

        // 9. Watermark (Single or Repeated Tiled Pattern)
        if (state.watermark.enabled && state.watermark.text.isNotBlank()) {
            renderWatermark(canvas, working.width, working.height, state.watermark)
        }

        // 10. Canvas Frame / Background Expansion (Zero Generative AI)
        if (state.canvasBackground != CanvasBackgroundStyle.NONE) {
            val framed = applyCanvasBackground(working, state.canvasBackground, state.canvasPaddingNorm)
            working.recycle()
            framed
        } else working
    }

    private fun applyCrop(src: Bitmap, state: PhotoEditState): Bitmap {
        var l = state.cropLeft.coerceIn(0f, 0.95f)
        var t = state.cropTop.coerceIn(0f, 0.95f)
        var r = state.cropRight.coerceIn(l + 0.05f, 1f)
        var b = state.cropBottom.coerceIn(t + 0.05f, 1f)

        val targetRatio = state.cropAspect.ratio
        if (targetRatio != null && targetRatio > 0f) {
            val curRatio = src.width.toFloat() / src.height.toFloat()
            if (curRatio > targetRatio) {
                val newW = (src.height * targetRatio) / src.width
                val margin = (1f - newW) / 2f
                l = margin; r = 1f - margin; t = 0f; b = 1f
            } else {
                val newH = (src.width / targetRatio) / src.height
                val margin = (1f - newH) / 2f
                t = margin; b = 1f - margin; l = 0f; r = 1f
            }
        }
        val pxL = (l * src.width).toInt().coerceIn(0, src.width - 1)
        val pxT = (t * src.height).toInt().coerceIn(0, src.height - 1)
        val pxW = ((r - l) * src.width).toInt().coerceIn(1, src.width - pxL)
        val pxH = ((b - t) * src.height).toInt().coerceIn(1, src.height - pxT)
        if (pxL == 0 && pxT == 0 && pxW == src.width && pxH == src.height) return src
        return Bitmap.createBitmap(src, pxL, pxT, pxW, pxH)
    }

    private fun buildCompositeColorMatrix(state: PhotoEditState): ColorMatrix {
        val cm = ColorMatrix()

        // Exposure + Brightness + Highlights/Shadows/Whites/Blacks
        val expScale = 2f.pow(state.exposure * 1.15f)
        val contrastScale = 1f + (state.contrast * 0.65f) + (state.clarity * 0.2f) + (state.dehaze * 0.25f)
        val totalScale = expScale * contrastScale
        val offset = (state.brightness * 90f) +
            (state.shadows * 25f) +
            (state.highlights * 18f) +
            (state.whites * 18f) -
            (state.blacks * 22f) +
            (state.fade * 30f) +
            ((1f - contrastScale) * 128f) -
            (state.dehaze * 15f) +
            (state.gamma * 24f)

        val rMul = totalScale * (1f + state.temperature * 0.22f + state.redGain * 0.35f)
        val gMul = totalScale * (1f - state.tint * 0.16f + state.greenGain * 0.35f)
        val bMul = totalScale * (1f - state.temperature * 0.22f + state.tint * 0.14f + state.blueGain * 0.35f)

        cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    rMul, 0f, 0f, 0f, offset,
                    0f, gMul, 0f, 0f, offset,
                    0f, 0f, bMul, 0f, offset,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        // Saturation + Vibrance
        val satVal = (1f + state.saturation + state.vibrance * 0.55f).coerceIn(0f, 2.5f)
        if (satVal != 1f) {
            cm.postConcat(ColorMatrix().apply { setSaturation(satVal) })
        }

        // Hue shift
        if (state.hueShift != 0f) {
            val rad = Math.toRadians(state.hueShift.toDouble())
            val cosV = cos(rad).toFloat()
            val sinV = sin(rad).toFloat()
            val lumR = 0.213f; val lumG = 0.715f; val lumB = 0.072f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        lumR + cosV * (1 - lumR) + sinV * (-lumR), lumG + cosV * (-lumG) + sinV * (-lumG), lumB + cosV * (-lumB) + sinV * (1 - lumB), 0f, 0f,
                        lumR + cosV * (-lumR) + sinV * 0.143f, lumG + cosV * (1 - lumG) + sinV * 0.140f, lumB + cosV * (-lumB) + sinV * (-0.283f), 0f, 0f,
                        lumR + cosV * (-lumR) + sinV * (-(1 - lumR)), lumG + cosV * (-lumG) + sinV * lumG, lumB + cosV * (1 - lumB) + sinV * lumB, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // Filter Preset blended by filterIntensity
        if (state.filterPreset != PhotoFilterPreset.ORIGINAL && state.filterIntensity > 0.01f) {
            val presetMat = getFilterColorMatrix(state.filterPreset).array
            val blended = FloatArray(20) { i ->
                val identity = if (i == 0 || i == 6 || i == 12 || i == 18) 1f else 0f
                identity + (presetMat[i] - identity) * state.filterIntensity.coerceIn(0f, 1f)
            }
            cm.postConcat(ColorMatrix(blended))
        }
        return cm
    }

    fun getFilterColorMatrix(preset: PhotoFilterPreset): ColorMatrix {
        return when (preset) {
            PhotoFilterPreset.ORIGINAL -> ColorMatrix()
            PhotoFilterPreset.NATURAL -> ColorMatrix(floatArrayOf(
                1.05f, 0f, 0f, 0f, 4f,
                0f, 1.05f, 0f, 0f, 4f,
                0f, 0f, 1.02f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.VIVID -> ColorMatrix().apply { setSaturation(1.42f) }
            PhotoFilterPreset.WARM -> ColorMatrix(floatArrayOf(
                1.14f, 0f, 0f, 0f, 12f,
                0f, 1.04f, 0f, 0f, 4f,
                0f, 0f, 0.88f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.COOL -> ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, -6f,
                0f, 1.02f, 0f, 0f, 2f,
                0f, 0f, 1.16f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.VINTAGE -> ColorMatrix(floatArrayOf(
                0.95f, 0.20f, 0.08f, 0f, 14f,
                0.10f, 0.90f, 0.08f, 0f, 10f,
                0.05f, 0.12f, 0.72f, 0f, 12f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.RETRO -> ColorMatrix(floatArrayOf(
                1.08f, 0.12f, 0f, 0f, 10f,
                0f, 0.96f, 0.08f, 0f, 12f,
                0.08f, 0f, 0.84f, 0f, 20f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.CINEMATIC -> ColorMatrix(floatArrayOf(
                1.12f, 0f, -0.05f, 0f, -6f,
                0f, 1.05f, 0.04f, 0f, -4f,
                -0.04f, 0.08f, 1.15f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.FILM -> ColorMatrix(floatArrayOf(
                1.04f, 0.04f, 0f, 0f, 12f,
                0f, 1.02f, 0.02f, 0f, 10f,
                0.03f, 0.03f, 0.95f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.BW -> ColorMatrix().apply { setSaturation(0f) }
            PhotoFilterPreset.MATTE -> ColorMatrix(floatArrayOf(
                0.92f, 0f, 0f, 0f, 24f,
                0f, 0.92f, 0f, 0f, 22f,
                0f, 0f, 0.94f, 0f, 24f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.SOFT -> ColorMatrix(floatArrayOf(
                1.02f, 0.04f, 0.04f, 0f, 10f,
                0.03f, 1.02f, 0.03f, 0f, 10f,
                0.03f, 0.03f, 1.02f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.LANDSCAPE -> ColorMatrix(floatArrayOf(
                1.10f, 0f, 0f, 0f, -4f,
                0f, 1.16f, 0f, 0f, -2f,
                0f, 0f, 1.18f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.PORTRAIT -> ColorMatrix(floatArrayOf(
                1.08f, 0.03f, 0f, 0f, 8f,
                0f, 1.02f, 0.02f, 0f, 6f,
                0f, 0f, 0.96f, 0f, 4f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.FOOD -> ColorMatrix(floatArrayOf(
                1.20f, 0f, 0f, 0f, 8f,
                0f, 1.10f, 0f, 0f, 4f,
                0f, 0f, 0.92f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.NIGHT -> ColorMatrix(floatArrayOf(
                0.92f, 0f, 0.05f, 0f, -12f,
                0f, 0.98f, 0.08f, 0f, -8f,
                0.04f, 0.06f, 1.24f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.HIGH_CONTRAST -> ColorMatrix(floatArrayOf(
                1.42f, 0f, 0f, 0f, -52f,
                0f, 1.42f, 0f, 0f, -52f,
                0f, 0f, 1.42f, 0f, -52f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.PASTEL -> ColorMatrix(floatArrayOf(
                0.94f, 0.08f, 0.06f, 0f, 24f,
                0.06f, 0.94f, 0.08f, 0f, 22f,
                0.06f, 0.08f, 0.96f, 0f, 26f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.MOODY -> ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, -14f,
                0f, 0.92f, 0f, 0f, -10f,
                0f, 0.05f, 0.98f, 0f, -4f,
                0f, 0f, 0f, 1f, 0f
            ))
            PhotoFilterPreset.SEPIA -> ColorMatrix(floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            ))
        }
    }

    private fun renderStrokes(bitmap: Bitmap, canvas: Canvas, strokes: List<MarkupStroke>) {
        val minDim = min(bitmap.width, bitmap.height).toFloat()
        strokes.filter { it.visible && it.points.isNotEmpty() }.forEach { stroke ->
            val strokePx = (stroke.strokeWidthNorm * minDim).coerceAtLeast(6f)
            when (stroke.tool) {
                MarkupTool.PIXELATE_BRUSH, MarkupTool.BLUR_BRUSH, MarkupTool.HEAL_ERASER, MarkupTool.DODGE, MarkupTool.BURN -> {
                    applyLocalBrushEffect(bitmap, stroke, strokePx.toInt())
                }
                MarkupTool.REDACT_SOLID -> {
                    val first = stroke.points.first()
                    val last = stroke.points.last()
                    val rect = RectF(
                        minOf(first.x, last.x) * bitmap.width,
                        minOf(first.y, last.y) * bitmap.height,
                        maxOf(first.x, last.x) * bitmap.width,
                        maxOf(first.y, last.y) * bitmap.height
                    )
                    if (rect.width() < 8f && rect.height() < 8f) {
                        rect.inset(-strokePx, -strokePx / 2f)
                    }
                    canvas.drawRect(rect, Paint().apply {
                        color = Color.BLACK
                        style = Paint.Style.FILL
                    })
                }
                MarkupTool.RECT -> {
                    val f = stroke.points.first(); val l = stroke.points.last()
                    val p = buildStrokePaint(stroke, strokePx)
                    canvas.drawRect(
                        minOf(f.x, l.x) * bitmap.width, minOf(f.y, l.y) * bitmap.height,
                        maxOf(f.x, l.x) * bitmap.width, maxOf(f.y, l.y) * bitmap.height, p
                    )
                }
                MarkupTool.CIRCLE -> {
                    val f = stroke.points.first(); val l = stroke.points.last()
                    val p = buildStrokePaint(stroke, strokePx)
                    canvas.drawOval(
                        minOf(f.x, l.x) * bitmap.width, minOf(f.y, l.y) * bitmap.height,
                        maxOf(f.x, l.x) * bitmap.width, maxOf(f.y, l.y) * bitmap.height, p
                    )
                }
                MarkupTool.LINE, MarkupTool.ARROW -> {
                    val f = stroke.points.first(); val l = stroke.points.last()
                    val p = buildStrokePaint(stroke, strokePx)
                    val sx = f.x * bitmap.width; val sy = f.y * bitmap.height
                    val ex = l.x * bitmap.width; val ey = l.y * bitmap.height
                    canvas.drawLine(sx, sy, ex, ey, p)
                    if (stroke.tool == MarkupTool.ARROW) {
                        val angle = kotlin.math.atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                        val head = strokePx * 3.2f
                        canvas.drawLine(ex, ey, (ex - head * cos(angle - 0.5)).toFloat(), (ey - head * sin(angle - 0.5)).toFloat(), p)
                        canvas.drawLine(ex, ey, (ex - head * cos(angle + 0.5)).toFloat(), (ey - head * sin(angle + 0.5)).toFloat(), p)
                    }
                }
                else -> {
                    val p = buildStrokePaint(stroke, strokePx).apply {
                        if (stroke.tool == MarkupTool.HIGHLIGHTER) alpha = (stroke.opacity * 110).toInt()
                        if (stroke.tool == MarkupTool.MARKER) strokeWidth = strokePx * 1.6f
                    }
                    val path = Path()
                    stroke.points.forEachIndexed { i, pt ->
                        val px = pt.x * bitmap.width
                        val py = pt.y * bitmap.height
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    canvas.drawPath(path, p)
                }
            }
        }
    }

    private fun buildStrokePaint(stroke: MarkupStroke, widthPx: Float): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stroke.colorInt
            alpha = (stroke.opacity * 255).toInt().coerceIn(0, 255)
            strokeWidth = widthPx
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }

    /**
     * Performs genuine local pixel manipulation for Blur Brush, Mosaic Pixelation,
     * Spot Restoration / Manual Patch-Average Eraser, Dodge (local brighten), and Burn (local darken).
     */
    private fun applyLocalBrushEffect(bitmap: Bitmap, stroke: MarkupStroke, radiusPx: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val r = radiusPx.coerceIn(10, min(w, h) / 4)
        val blockSize = (r / 2).coerceIn(8, 28)

        stroke.points.forEach { pt ->
            val cx = (pt.x * w).toInt().coerceIn(0, w - 1)
            val cy = (pt.y * h).toInt().coerceIn(0, h - 1)
            val left = (cx - r).coerceAtLeast(0)
            val top = (cy - r).coerceAtLeast(0)
            val right = (cx + r).coerceAtMost(w - 1)
            val bottom = (cy + r).coerceAtMost(h - 1)
            val rw = right - left + 1
            val rh = bottom - top + 1
            if (rw <= 2 || rh <= 2) return@forEach

            when (stroke.tool) {
                MarkupTool.PIXELATE_BRUSH -> {
                    var y = top
                    while (y <= bottom) {
                        var x = left
                        while (x <= right) {
                            val sampleColor = bitmap.getPixel(min(x + blockSize / 2, right), min(y + blockSize / 2, bottom))
                            val bxEnd = min(x + blockSize - 1, right)
                            val byEnd = min(y + blockSize - 1, bottom)
                            for (by in y..byEnd) {
                                for (bx in x..bxEnd) {
                                    bitmap.setPixel(bx, by, sampleColor)
                                }
                            }
                            x += blockSize
                        }
                        y += blockSize
                    }
                }
                MarkupTool.BLUR_BRUSH -> {
                    val patch = Bitmap.createBitmap(bitmap, left, top, rw, rh)
                    val down = Bitmap.createScaledBitmap(patch, maxOf(1, rw / 8), maxOf(1, rh / 8), true)
                    val blurred = Bitmap.createScaledBitmap(down, rw, rh, true)
                    Canvas(bitmap).drawBitmap(blurred, left.toFloat(), top.toFloat(), null)
                    patch.recycle(); down.recycle(); blurred.recycle()
                }
                MarkupTool.HEAL_ERASER -> {
                    // Surrounding ring interpolation (local non-generative patch restoration)
                    var rSum = 0L; var gSum = 0L; var bSum = 0L; var cnt = 0L
                    for (x in left..right) {
                        val c1 = bitmap.getPixel(x, top); val c2 = bitmap.getPixel(x, bottom)
                        rSum += Color.red(c1) + Color.red(c2)
                        gSum += Color.green(c1) + Color.green(c2)
                        bSum += Color.blue(c1) + Color.blue(c2)
                        cnt += 2
                    }
                    if (cnt > 0) {
                        val avg = Color.rgb((rSum / cnt).toInt(), (gSum / cnt).toInt(), (bSum / cnt).toInt())
                        val patchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = RadialGradient(
                                cx.toFloat(), cy.toFloat(), r.toFloat(),
                                intArrayOf(avg, avg, Color.TRANSPARENT),
                                floatArrayOf(0f, 0.55f, 1f),
                                Shader.TileMode.CLAMP
                            )
                        }
                        Canvas(bitmap).drawCircle(cx.toFloat(), cy.toFloat(), r.toFloat(), patchPaint)
                    }
                }
                MarkupTool.DODGE, MarkupTool.BURN -> {
                    val delta = if (stroke.tool == MarkupTool.DODGE) 26 else -26
                    val rSq = r * r
                    for (y in top..bottom) {
                        for (x in left..right) {
                            val dx = x - cx; val dy = y - cy
                            if (dx * dx + dy * dy <= rSq) {
                                val p = bitmap.getPixel(x, y)
                                val nr = (Color.red(p) + delta).coerceIn(0, 255)
                                val ng = (Color.green(p) + delta).coerceIn(0, 255)
                                val nb = (Color.blue(p) + delta).coerceIn(0, 255)
                                bitmap.setPixel(x, y, Color.argb(Color.alpha(p), nr, ng, nb))
                            }
                        }
                    }
                }
                else -> {}
            }
        }
    }

    private fun renderWatermark(canvas: Canvas, w: Int, h: Int, wm: WatermarkConfig) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = wm.colorInt
            alpha = (wm.opacity * 255).toInt().coerceIn(20, 255)
            textSize = (min(w, h) * 0.042f * wm.scale).coerceAtLeast(16f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(4f, 1f, 1f, Color.argb(120, 0, 0, 0))
        }
        if (wm.tiled) {
            paint.textAlign = Paint.Align.CENTER
            val stepX = maxOf(paint.measureText(wm.text) * 1.6f, w / 3f)
            val stepY = maxOf(paint.textSize * 4.5f, h / 4f)
            canvas.save()
            canvas.rotate(-28f, w / 2f, h / 2f)
            var y = -h * 0.4f
            while (y < h * 1.5f) {
                var x = -w * 0.4f
                while (x < w * 1.5f) {
                    canvas.drawText(wm.text, x, y, paint)
                    x += stepX
                }
                y += stepY
            }
            canvas.restore()
        } else {
            val margin = min(w, h) * 0.04f
            val (x, y, align) = when (wm.position) {
                "TOP_LEFT" -> Triple(margin, margin + paint.textSize, Paint.Align.LEFT)
                "TOP_RIGHT" -> Triple(w - margin, margin + paint.textSize, Paint.Align.RIGHT)
                "CENTER" -> Triple(w / 2f, h / 2f, Paint.Align.CENTER)
                "BOTTOM_LEFT" -> Triple(margin, h - margin, Paint.Align.LEFT)
                else -> Triple(w - margin, h - margin, Paint.Align.RIGHT)
            }
            paint.textAlign = align
            canvas.drawText(wm.text, x, y, paint)
        }
    }

    private fun applyCanvasBackground(src: Bitmap, style: CanvasBackgroundStyle, padNorm: Float): Bitmap {
        val pad = (min(src.width, src.height) * padNorm).toInt().coerceAtLeast(16)
        val outW = src.width + pad * 2
        val outH = src.height + pad * 2
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        when (style) {
            CanvasBackgroundStyle.SOLID_WHITE -> c.drawColor(Color.WHITE)
            CanvasBackgroundStyle.SOLID_BLACK -> c.drawColor(Color.BLACK)
            CanvasBackgroundStyle.SOLID_CREAM -> c.drawColor(Color.parseColor("#F4EFE6"))
            CanvasBackgroundStyle.GRADIENT_SUNSET -> {
                val p = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, outW.toFloat(), outH.toFloat(),
                        Color.parseColor("#1D2433"), Color.parseColor("#B56E18"), Shader.TileMode.CLAMP
                    )
                }
                c.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), p)
            }
            CanvasBackgroundStyle.BLUR_IMAGE -> {
                val tiny = Bitmap.createScaledBitmap(src, maxOf(1, outW / 20), maxOf(1, outH / 20), true)
                val bg = Bitmap.createScaledBitmap(tiny, outW, outH, true)
                c.drawBitmap(bg, 0f, 0f, null)
                c.drawColor(Color.argb(60, 0, 0, 0))
                tiny.recycle(); bg.recycle()
            }
            CanvasBackgroundStyle.NONE -> {}
        }
        c.drawBitmap(src, pad.toFloat(), pad.toFloat(), null)
        return out
    }

    private fun applySimpleSoften(bmp: Bitmap, amount: Float) {
        val downScale = (1f / (1f + amount * 4f)).coerceIn(0.2f, 0.85f)
        val down = Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * downScale).toInt()), maxOf(1, (bmp.height * downScale).toInt()), true)
        val soft = Bitmap.createScaledBitmap(down, bmp.width, bmp.height, true)
        val p = Paint().apply { alpha = (amount * 150).toInt().coerceIn(0, 180) }
        Canvas(bmp).drawBitmap(soft, 0f, 0f, p)
        down.recycle(); soft.recycle()
    }

    private fun applySimpleSharpen(bmp: Bitmap, amount: Float) {
        val w = bmp.width; val h = bmp.height
        if (w > 1800 || h > 1800) return // Fast safeguard; full-res export stays snappy
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.copyOf()
        val k = amount * 0.45f
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val c = pixels[i]
                val u = pixels[i - w]; val d = pixels[i + w]; val l = pixels[i - 1]; val r = pixels[i + 1]
                val nr = (Color.red(c) * (1 + 4 * k) - (Color.red(u) + Color.red(d) + Color.red(l) + Color.red(r)) * k).toInt().coerceIn(0, 255)
                val ng = (Color.green(c) * (1 + 4 * k) - (Color.green(u) + Color.green(d) + Color.green(l) + Color.green(r)) * k).toInt().coerceIn(0, 255)
                val nb = (Color.blue(c) * (1 + 4 * k) - (Color.blue(u) + Color.blue(d) + Color.blue(l) + Color.blue(r)) * k).toInt().coerceIn(0, 255)
                out[i] = Color.argb(Color.alpha(c), nr, ng, nb)
            }
        }
        bmp.setPixels(out, 0, w, 0, 0, w, h)
    }

    private fun applyFilmGrain(bmp: Bitmap, amount: Float) {
        val rng = Random(42)
        val w = bmp.width; val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val strength = (amount * 48f).toInt()
        for (i in pixels.indices step 2) {
            val noise = rng.nextInt(-strength, strength + 1)
            val p = pixels[i]
            val r = (Color.red(p) + noise).coerceIn(0, 255)
            val g = (Color.green(p) + noise).coerceIn(0, 255)
            val b = (Color.blue(p) + noise).coerceIn(0, 255)
            pixels[i] = Color.argb(Color.alpha(p), r, g, b)
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun computeRgbHistogram(bmp: Bitmap): Triple<IntArray, IntArray, IntArray> {
        val small = Bitmap.createScaledBitmap(bmp, 96, 96, true)
        val rHist = IntArray(32)
        val gHist = IntArray(32)
        val bHist = IntArray(32)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        small.recycle()
        for (p in pixels) {
            rHist[(Color.red(p) / 8).coerceIn(0, 31)]++
            gHist[(Color.green(p) / 8).coerceIn(0, 31)]++
            bHist[(Color.blue(p) / 8).coerceIn(0, 31)]++
        }
        return Triple(rHist, gHist, bHist)
    }
}
