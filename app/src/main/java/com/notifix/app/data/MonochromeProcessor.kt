package com.notifix.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pixel and bitmap processing utilities for Android monochrome notification icons.
 */
object MonochromeProcessor {

    private const val MAX_SAMPLE_SIZE = 64
    private const val GRAYSCALE_ALPHA_THRESHOLD = 50
    private const val GRAYSCALE_CHANNEL_TOLERANCE = 20

    fun isGrayscalePixel(pixel: Int): Boolean {
        val alpha = (pixel ushr 24) and 0xFF
        if (alpha < GRAYSCALE_ALPHA_THRESHOLD) return true
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        return abs(r - g) < GRAYSCALE_CHANNEL_TOLERANCE &&
            abs(r - b) < GRAYSCALE_CHANNEL_TOLERANCE &&
            abs(g - b) < GRAYSCALE_CHANNEL_TOLERANCE
    }

    fun isGrayscale(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return true
        val sample = if (bitmap.width > MAX_SAMPLE_SIZE || bitmap.height > MAX_SAMPLE_SIZE) {
            val scaled = Bitmap.createBitmap(MAX_SAMPLE_SIZE, MAX_SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(scaled)
            val matrix = Matrix().apply {
                setScale(
                    MAX_SAMPLE_SIZE.toFloat() / bitmap.width.toFloat(),
                    MAX_SAMPLE_SIZE.toFloat() / bitmap.height.toFloat()
                )
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, matrix, paint)
            scaled
        } else {
            bitmap
        }

        val pixels = IntArray(sample.width * sample.height)
        sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (sample !== bitmap) {
            sample.recycle()
        }
        return pixels.all { isGrayscalePixel(it) }
    }

    /**
     * Pure pixel-array monochrome algorithm (edge-aware silhouette extraction).
     * Produces white (#FFFFFFFF) foreground pixels on a transparent (#00000000) canvas.
     */
    fun extractMonochromePixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        forceInvert: Boolean = false
    ): IntArray {
        val out = IntArray(pixels.size)
        if (pixels.isEmpty() || width <= 0 || height <= 0) return out

        var totalLuma = 0L
        var opaqueCount = 0
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a >= 32) {
                totalLuma += luma(px)
                opaqueCount++
            }
        }
        if (opaqueCount == 0) return out

        val threshold = (totalLuma / opaqueCount).toInt()

        // Inspect the 4 outer border midpoints safely to detect solid background frames
        val topIdx = (width / 2).coerceIn(0, pixels.lastIndex)
        val bottomIdx = ((height - 1) * width + width / 2).coerceIn(0, pixels.lastIndex)
        val leftIdx = ((height / 2) * width).coerceIn(0, pixels.lastIndex)
        val rightIdx = ((height / 2) * width + (width - 1)).coerceIn(0, pixels.lastIndex)

        val borders = intArrayOf(pixels[topIdx], pixels[bottomIdx], pixels[leftIdx], pixels[rightIdx])
        val allBorderOpaque = borders.all { ((it ushr 24) and 0xFF) >= 32 }
        val borderLightCount = borders.count { ((it ushr 24) and 0xFF) >= 32 && luma(it) > threshold }

        // If all 4 borders are opaque and predominantly light, foreground is the darker part.
        // If all 4 borders are opaque and predominantly dark, foreground is the lighter part.
        var foregroundIsLight = when {
            allBorderOpaque && borderLightCount >= 3 -> false
            allBorderOpaque && borderLightCount <= 1 -> true
            else -> true
        }
        if (forceInvert) {
            foregroundIsLight = !foregroundIsLight
        }

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a < 32) continue
            val isLight = luma(px) > threshold
            if (isLight == foregroundIsLight) {
                // Preserve original alpha for smoother anti-aliased edges
                out[i] = (a shl 24) or 0x00FFFFFF
            }
        }
        return out
    }

    private fun luma(pixel: Int): Int {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        // Rec. 709 integer approximation
        return (r * 2126 + g * 7152 + b * 722) / 10000
    }

    fun toMonochromeAuto(input: Bitmap): Bitmap {
        val safe = ensureSoftwareArgb8888(input)
        val width = safe.width
        val height = safe.height
        val pixels = IntArray(width * height)
        safe.getPixels(pixels, 0, width, 0, 0, width, height)
        val monoPixels = extractMonochromePixels(pixels, width, height, forceInvert = false)
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(monoPixels, 0, width, 0, 0, width, height)
        if (safe !== input) safe.recycle()
        return result
    }

    fun processCustomIcon(
        input: Bitmap,
        monochrome: Boolean,
        invert: Boolean,
        roundClip: Boolean,
        trimBorder: Boolean
    ): Bitmap {
        var current = ensureSoftwareArgb8888(input).copy(Bitmap.Config.ARGB_8888, true)
        if (monochrome || invert) {
            val width = current.width
            val height = current.height
            val pixels = IntArray(width * height)
            current.getPixels(pixels, 0, width, 0, 0, width, height)
            val transformed = if (monochrome) {
                extractMonochromePixels(pixels, width, height, forceInvert = invert)
            } else {
                invertRgbPreserveAlpha(pixels)
            }
            val next = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            next.setPixels(transformed, 0, width, 0, 0, width, height)
            current.recycle()
            current = next
        }
        if (trimBorder) {
            val trimmed = trimTransparentBorder(current)
            if (trimmed !== current) {
                current.recycle()
                current = trimmed
            }
        }
        if (roundClip) {
            val rounded = clipToCircle(current)
            current.recycle()
            current = rounded
        }
        return current
    }

    private fun invertRgbPreserveAlpha(pixels: IntArray): IntArray {
        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            val r = 255 - ((px ushr 16) and 0xFF)
            val g = 255 - ((px ushr 8) and 0xFF)
            val b = 255 - (px and 0xFF)
            out[i] = Color.argb(a, r, g, b)
        }
        return out
    }

    fun trimTransparentBorder(input: Bitmap): Bitmap {
        val w = input.width
        val h = input.height
        if (w <= 2 || h <= 2) return input
        val pixels = IntArray(w * h)
        input.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 10) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) return input
        val cropW = maxX - minX + 1
        val cropH = maxY - minY + 1
        if (cropW == w && cropH == h) return input

        // Center-pad into a square bitmap so notification icon aspect stays crisp
        val side = max(cropW, cropH)
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val left = (side - cropW) / 2
        val top = (side - cropH) / 2
        val src = Rect(minX, minY, maxX + 1, maxY + 1)
        val dst = Rect(left, top, left + cropW, top + cropH)
        canvas.drawBitmap(input, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return output
    }

    fun clipToCircle(input: Bitmap): Bitmap {
        val size = min(input.width, input.height).coerceAtLeast(1)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        canvas.drawOval(rect, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val srcLeft = (input.width - size) / 2
        val srcTop = (input.height - size) / 2
        val src = Rect(srcLeft, srcTop, srcLeft + size, srcTop + size)
        canvas.drawBitmap(input, src, Rect(0, 0, size, size), paint)
        return output
    }

    fun drawableToBitmap(drawable: Drawable, defaultSize: Int = 96): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return ensureSoftwareArgb8888(drawable.bitmap)
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: defaultSize
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: defaultSize
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bmp
    }

    fun encodePngBase64(bitmap: Bitmap, maxDimension: Int = 128): String {
        val scaled = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
            val scale = min(
                maxDimension.toFloat() / bitmap.width.toFloat(),
                maxDimension.toFloat() / bitmap.height.toFloat()
            )
            val newW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val newH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(ensureSoftwareArgb8888(bitmap), newW, newH, true)
        } else {
            ensureSoftwareArgb8888(bitmap)
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun decodeBase64Bitmap(base64: String): Bitmap? = runCatching {
        val cleaned = if (base64.contains(",")) base64.substringAfter(",") else base64
        val bytes = Base64.decode(cleaned, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap,
        displayName: String
    ): Result<Uri> = runCatching {
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val fileName = if (safeName.endsWith(".png", ignoreCase = true)) safeName else "$safeName.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Notifix")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Failed to create MediaStore record")
        resolver.openOutputStream(uri)?.use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                "Failed to compress PNG bitmap"
            }
        } ?: error("Failed to open output stream")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
    }

    private fun ensureSoftwareArgb8888(bitmap: Bitmap): Bitmap {
        return if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
    }
}
