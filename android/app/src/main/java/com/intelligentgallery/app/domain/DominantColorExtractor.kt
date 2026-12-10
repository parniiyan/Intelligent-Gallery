package com.intelligentgallery.app.domain

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin dominant color extractor matching pipeline/preprocess.py HSV color buckets.
 */
object DominantColorExtractor {

    fun extractFromBitmap(bitmap: Bitmap): Pair<String, String> {
        val w = bitmap.width
        val h = bitmap.height
        val cropped = if (w >= 20 && h >= 20) {
            val mx = (w * 0.10f).toInt()
            val my = (h * 0.10f).toInt()
            Bitmap.createBitmap(bitmap, mx, my, (w - 2 * mx).coerceAtLeast(1), (h - 2 * my).coerceAtLeast(1))
        } else {
            bitmap
        }
        val thumb = Bitmap.createScaledBitmap(cropped, 64, 64, true)
        val pixels = IntArray(64 * 64)
        thumb.getPixels(pixels, 0, 64, 0, 0, 64, 64)
        if (thumb !== cropped) thumb.recycle()
        if (cropped !== bitmap) cropped.recycle()
        return extractFromArgbPixels(pixels)
    }

    fun extractFromArgbPixels(argbPixels: IntArray): Pair<String, String> {
        if (argbPixels.isEmpty()) return "gray" to "#808080"

        // Quantize to 4-bit per channel (4096 coarse buckets) to find dominant color quickly
        val counts = HashMap<Int, Int>(256)
        val rSum = HashMap<Int, Long>(256)
        val gSum = HashMap<Int, Long>(256)
        val bSum = HashMap<Int, Long>(256)

        for (px in argbPixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val key = ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)
            counts[key] = (counts[key] ?: 0) + 1
            rSum[key] = (rSum[key] ?: 0L) + r
            gSum[key] = (gSum[key] ?: 0L) + g
            bSum[key] = (bSum[key] ?: 0L) + b
        }

        val total = argbPixels.size.toDouble()
        val sorted = counts.entries.sortedByDescending { it.value }.take(8).map { (key, count) ->
            val r = (rSum[key]!! / count).toInt().coerceIn(0, 255)
            val g = (gSum[key]!! / count).toInt().coerceIn(0, 255)
            val b = (bSum[key]!! / count).toInt().coerceIn(0, 255)
            val (_, sat, value) = rgbToHsv(r, g, b)
            Triple(count, Triple(r, g, b), if (value > 0.16f) sat else 0f)
        }

        val chromatic = sorted.filter { it.third >= 0.22f }
        val chosen = if (chromatic.isNotEmpty() && chromatic.sumOf { it.first } / total >= 0.20) {
            chromatic.first().second
        } else {
            sorted.first().second
        }

        val (r, g, b) = chosen
        val label = classifyRgbToBucket(r, g, b)
        val hex = "#%02x%02x%02x".format(r, g, b)
        return label to hex
    }

    private fun rgbToHsv(r: Int, g: Int, b: Int): Triple<Float, Float, Float> {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxC = max(rf, max(gf, bf))
        val minC = min(rf, min(gf, bf))
        val delta = maxC - minC

        val hDeg = when {
            delta < 1e-6f -> 0f
            maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
            maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
            else -> 60f * (((rf - gf) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC < 1e-6f) 0f else delta / maxC
        return Triple(hDeg, sat, maxC)
    }

    private fun classifyRgbToBucket(r: Int, g: Int, b: Int): String {
        val (hDeg, s, v) = rgbToHsv(r, g, b)
        if (v < 0.15f) return "black"
        if (s < 0.13f) return if (v > 0.84f) "white" else "gray"
        if (hDeg in 22f..55f && s < 0.36f && v >= 0.62f) return "beige"
        if (hDeg in 12f..48f && v < 0.56f) return "brown"
        if ((hDeg >= 315f || hDeg < 12f) && ((hDeg >= 325f && v >= 0.45f) || (v >= 0.68f && s < 0.62f))) return "pink"
        if (hDeg < 14f || hDeg >= 342f) return "red"
        if (hDeg < 38f) return "orange"
        if (hDeg < 52f) return if (v < 0.82f) "gold" else "yellow"
        if (hDeg < 72f) return if (v < 0.55f) "olive" else "yellow"
        if (hDeg < 158f) return if (hDeg < 92f && s < 0.55f && v < 0.55f) "olive" else "green"
        if (hDeg < 185f) return if (v < 0.65f) "teal" else "cyan"
        if (hDeg < 208f) return if (v >= 0.55f) "cyan" else "teal"
        if (hDeg < 258f) return if (v < 0.42f) "navy" else "blue"
        if (hDeg < 325f) return "purple"
        return "pink"
    }
}
