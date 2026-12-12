package com.intelligentgallery.app

import com.intelligentgallery.app.data.ThresholdSettings
import com.intelligentgallery.app.domain.ConceptBankMeta
import com.intelligentgallery.app.domain.ConceptTagger
import com.intelligentgallery.app.domain.EmbeddingIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ConceptTaggerTest {

    @Test
    fun loadsBundledOpenVocabularyConceptBankAndTagsWithoutRedundancy() {
        val metaFile = File("src/main/assets/concepts.json")
        val binFile = File("src/main/assets/concepts.fp16.bin")
        val embFile = File("src/main/assets/embeddings.fp16.bin")
        assertTrue(metaFile.exists() && binFile.exists() && embFile.exists())

        val tagger = ConceptTagger.fromBytes(metaFile.readText(Charsets.UTF_8), binFile.readBytes())
        val galleryIdx = EmbeddingIndex.fromFp16Bytes(embFile.readBytes(), count = 100, dim = 512)

        // img_001 is a mountain lake; img_012 is a blue-eyed cat
        val lakeTag = tagger.tagPhoto(galleryIdx.vectorAt(0))
        assertTrue(lakeTag.categories.isNotEmpty())
        assertTrue(lakeTag.caption.startsWith("A photo of "))
        assertFalse("Should not contain redundant 'by the water' on lake", lakeTag.caption.contains("by the water"))

        val catTag = tagger.tagPhoto(galleryIdx.vectorAt(11))
        assertTrue(catTag.caption.contains("cat", ignoreCase = true))
    }

    @Test
    fun deduplicatesOverlappingSubjectAndSettingWords() {
        val meta = ConceptBankMeta(
            version = "1.0.0",
            dim = 2,
            themes = listOf("Cityscape"),
            subjects = listOf("a city skyline"),
            settings = listOf("in a city"),
        )
        val idx = EmbeddingIndex(
            dim = 2,
            vectors = arrayOf(
                floatArrayOf(1f, 0f),
                floatArrayOf(1f, 0f),
                floatArrayOf(1f, 0f),
            ),
        )
        val tagger = ConceptTagger(meta, idx)
        val res = tagger.tagPhoto(floatArrayOf(1f, 0f))
        assertEquals(listOf("Cityscape"), res.categories)
        assertEquals("A photo of a city skyline.", res.caption)
    }

    @Test
    fun respectsCustomThemeThresholdAndClampsSettings() {
        val clamped = ThresholdSettings(
            textSearchThreshold = 0.01f,
            imageSearchThreshold = 0.99f,
            autoTagThreshold = 0.50f,
        ).clamped()
        assertEquals(ThresholdSettings.TEXT_MIN, clamped.textSearchThreshold, 1e-5f)
        assertEquals(ThresholdSettings.IMAGE_MAX, clamped.imageSearchThreshold, 1e-5f)
        assertEquals(ThresholdSettings.AUTO_TAG_MAX, clamped.autoTagThreshold, 1e-5f)

        val meta = ConceptBankMeta(
            version = "1.0.0",
            dim = 2,
            themes = listOf("Nature", "Forest"),
            subjects = listOf("trees"),
            settings = listOf("outdoors"),
        )
        val idx = EmbeddingIndex(
            dim = 2,
            vectors = arrayOf(
                floatArrayOf(0.28f, 0.96f), // sim with (1, 0) = 0.28
                floatArrayOf(0.26f, 0.966f), // sim with (1, 0) = 0.26 (within 0.025 of 0.28)
                floatArrayOf(0.25f, 0.968f),
                floatArrayOf(0.25f, 0.968f),
            ),
        )
        val tagger = ConceptTagger(meta, idx)
        val relaxed = tagger.tagPhoto(floatArrayOf(1f, 0f), themeThreshold = 0.20f)
        val strict = tagger.tagPhoto(floatArrayOf(1f, 0f), themeThreshold = 0.27f)
        assertEquals(listOf("Nature", "Forest"), relaxed.categories)
        assertEquals(listOf("Nature"), strict.categories)
    }
}
