package com.intelligentgallery.app

import com.intelligentgallery.app.ml.ClipImagePreprocessor
import com.intelligentgallery.app.ml.QueryPromptFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipImagePreprocessorTest {

    @Test
    fun normalizesRgbPixelsToChwMatchingClipMeanAndStd() {
        val planeSize = ClipImagePreprocessor.IMAGE_SIZE * ClipImagePreprocessor.IMAGE_SIZE
        // Solid RGB(255, 128, 0) packed as ARGB
        val argb = (0xFF shl 24) or (255 shl 16) or (128 shl 8) or 0
        val pixels = IntArray(planeSize) { argb }

        val chw = ClipImagePreprocessor.normalizeArgbPixelsToChw(pixels)
        assertEquals(3 * planeSize, chw.size)

        val expectedR = (1.0f - ClipImagePreprocessor.MEAN[0]) / ClipImagePreprocessor.STD[0]
        val expectedG = (128f / 255f - ClipImagePreprocessor.MEAN[1]) / ClipImagePreprocessor.STD[1]
        val expectedB = (0.0f - ClipImagePreprocessor.MEAN[2]) / ClipImagePreprocessor.STD[2]

        assertEquals(expectedR, chw[0], 1e-5f)
        assertEquals(expectedG, chw[planeSize], 1e-5f)
        assertEquals(expectedB, chw[2 * planeSize], 1e-5f)
    }

    @Test
    fun queryPromptFormatterBuildsTwoPromptEnsembleForEnAndFa() {
        val en = QueryPromptFormatter.format("dog")
        assertEquals(2, en.prompts.size)
        assertEquals("dog", en.prompts[0].text)
        assertEquals("a photo of dog", en.prompts[1].text)
        assertEquals(QueryPromptFormatter.SINGLE_WORD_RELATIVE_MARGIN, en.relativeMargin, 1e-5f)

        val fa = QueryPromptFormatter.format("مرد ایستاده")
        assertEquals(2, fa.prompts.size)
        assertEquals("مرد ایستاده", fa.prompts[0].text)
        assertEquals("عکس مرد ایستاده", fa.prompts[1].text)
        assertEquals(QueryPromptFormatter.MULTI_WORD_RELATIVE_MARGIN, fa.relativeMargin, 1e-5f)
    }
}
