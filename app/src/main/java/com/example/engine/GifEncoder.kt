package com.example.engine

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Pure-Kotlin offline GIF89a animated image encoder with uniform 6x6x6 + grayscale 256-color palette
 * and standard LZW bit-stream compression. Works reliably across all Android API levels with zero native deps.
 */
object GifEncoder {

    fun encode(frames: List<Bitmap>, delayMs: Int = 250, maxDim: Int = 480): ByteArray {
        if (frames.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream()
        val first = scaleDown(frames.first(), maxDim)
        val width = first.width
        val height = first.height

        // GIF89a Header
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShortLE(out, width)
        writeShortLE(out, height)
        // Global Color Table Flag=1, Color Res=7, Sort=0, Size=7 (256 colors)
        out.write(0xF7)
        out.write(0x00) // Background color index
        out.write(0x00) // Pixel aspect ratio

        // 256-color Global Palette (6x6x6 RGB web-safe cube = 216 colors + 40 grayscale ramp)
        val palette = buildGlobalPalette()
        out.write(palette)

        // NETSCAPE2.0 Infinite Loop Application Extension
        out.write(0x21)
        out.write(0xFF)
        out.write(0x0B)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(0x03)
        out.write(0x01)
        writeShortLE(out, 0) // Loop forever
        out.write(0x00)

        val delayCs = (delayMs / 10).coerceIn(2, 6000)

        frames.forEachIndexed { idx, raw ->
            val scaled = if (idx == 0) first else Bitmap.createScaledBitmap(raw, width, height, true)
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            val indexed = ByteArray(pixels.size) { i -> mapColorToPaletteIndex(pixels[i]).toByte() }
            if (scaled !== raw && idx > 0) scaled.recycle()

            // Graphic Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(0x04)
            out.write(0x04) // Disposal=1 (do not dispose)
            writeShortLE(out, delayCs)
            out.write(0x00)
            out.write(0x00)

            // Image Descriptor
            out.write(0x2C)
            writeShortLE(out, 0)
            writeShortLE(out, 0)
            writeShortLE(out, width)
            writeShortLE(out, height)
            out.write(0x00) // No local color table

            // LZW Minimum Code Size = 8
            out.write(0x08)
            encodeLzw(out, indexed, 8)
            out.write(0x00) // Block terminator
        }

        if (first !== frames.first()) first.recycle()
        out.write(0x3B) // GIF Trailer
        return out.toByteArray()
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val m = maxOf(src.width, src.height)
        if (m <= maxDim) return src
        val ratio = maxDim.toFloat() / m.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            maxOf(1, (src.width * ratio).toInt()),
            maxOf(1, (src.height * ratio).toInt()),
            true
        )
    }

    private fun buildGlobalPalette(): ByteArray {
        val pal = ByteArray(256 * 3)
        var idx = 0
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    pal[idx++] = (r * 51).toByte()
                    pal[idx++] = (g * 51).toByte()
                    pal[idx++] = (b * 51).toByte()
                }
            }
        }
        for (i in 0 until 40) {
            val v = ((i * 255) / 39).toByte()
            pal[idx++] = v
            pal[idx++] = v
            pal[idx++] = v
        }
        return pal
    }

    private fun mapColorToPaletteIndex(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        if (maxC - minC < 12) {
            val lum = (r * 299 + g * 587 + b * 114) / 1000
            return 216 + ((lum * 39) / 255).coerceIn(0, 39)
        }
        val ri = ((r + 25) / 51).coerceIn(0, 5)
        val gi = ((g + 25) / 51).coerceIn(0, 5)
        val bi = ((b + 25) / 51).coerceIn(0, 5)
        return ri * 36 + gi * 6 + bi
    }

    private fun encodeLzw(out: OutputStream, pixels: ByteArray, minCodeSize: Int) {
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1

        val table = HashMap<Int, Int>(4096)
        val block = ByteArray(255)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        fun emitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
                if (blockLen == 255) flushBlock()
            }
        }

        emitCode(clearCode)
        var prefix = pixels[0].toInt() and 0xFF
        for (i in 1 until pixels.size) {
            val k = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val existing = table[key]
            if (existing != null) {
                prefix = existing
            } else {
                emitCode(prefix)
                if (nextCode < 4096) {
                    table[key] = nextCode++
                    if (nextCode > (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                } else {
                    emitCode(clearCode)
                    table.clear()
                    codeSize = minCodeSize + 1
                    nextCode = eoiCode + 1
                }
                prefix = k
            }
        }
        emitCode(prefix)
        emitCode(eoiCode)
        if (bitCount > 0) {
            block[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushBlock()
    }

    private fun writeShortLE(out: OutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }
}
