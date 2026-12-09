package com.intelligentgallery.app.ml

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * Model-specific image preprocessing matching Hugging Face CLIPProcessor
 * for openai/clip-vit-base-patch32:
 *   1. Resize shortest edge to 224 preserving aspect ratio
 *   2. Center-crop 224x224
 *   3. Convert RGB [0..255] -> [0..1], CHW layout [1, 3, 224, 224]
 *   4. Normalize with CLIP mean/std
 */
object ClipImagePreprocessor {
    const val IMAGE_SIZE: Int = 224
    val MEAN: FloatArray = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
    val STD: FloatArray = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)

    fun preprocessBitmap(bitmap: Bitmap): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val scale = IMAGE_SIZE.toFloat() / minOf(w, h).toFloat()
        val resizedW = (w * scale).roundToInt().coerceAtLeast(IMAGE_SIZE)
        val resizedH = (h * scale).roundToInt().coerceAtLeast(IMAGE_SIZE)

        val scaled = if (resizedW != w || resizedH != h) {
            Bitmap.createScaledBitmap(bitmap, resizedW, resizedH, true)
        } else {
            bitmap
        }

        val left = ((resizedW - IMAGE_SIZE) / 2).coerceAtLeast(0)
        val top = ((resizedH - IMAGE_SIZE) / 2).coerceAtLeast(0)
        val pixels = IntArray(IMAGE_SIZE * IMAGE_SIZE)
        scaled.getPixels(pixels, 0, IMAGE_SIZE, left, top, IMAGE_SIZE, IMAGE_SIZE)
        if (scaled !== bitmap) scaled.recycle()

        return normalizeArgbPixelsToChw(pixels)
    }

    /** Pure Kotlin CHW RGB normalization (unit-testable on JVM without Android Bitmap). */
    fun normalizeArgbPixelsToChw(argbPixels: IntArray): FloatArray {
        val planeSize = IMAGE_SIZE * IMAGE_SIZE
        require(argbPixels.size == planeSize) {
            "Expected $planeSize pixels (${IMAGE_SIZE}x$IMAGE_SIZE), got ${argbPixels.size}"
        }
        val out = FloatArray(3 * planeSize)
        val meanR = MEAN[0]
        val meanG = MEAN[1]
        val meanB = MEAN[2]
        val invStdR = 1f / STD[0]
        val invStdG = 1f / STD[1]
        val invStdB = 1f / STD[2]

        for (i in 0 until planeSize) {
            val px = argbPixels[i]
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            out[i] = (r - meanR) * invStdR
            out[planeSize + i] = (g - meanG) * invStdG
            out[2 * planeSize + i] = (b - meanB) * invStdB
        }
        return out
    }
}
