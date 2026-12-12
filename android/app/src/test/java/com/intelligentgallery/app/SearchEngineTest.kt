package com.intelligentgallery.app

import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.domain.EmbeddingIndex
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SearchEngine
import com.intelligentgallery.app.domain.SortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class SearchEngineTest {

    private fun sampleImages(): List<GalleryImage> = listOf(
        GalleryImage(
            id = "img_001", filename = "nature_01.webp", category = "nature",
            width = 1024, height = 576, fileSizeBytes = 180_000,
            dominantColor = "green", dominantColorHex = "#293f35",
            caption = "A mountain lake.", sourcePlatform = "Wikimedia Commons",
            originalUrl = "https://example.com/1", author = "A", license = "CC0",
        ),
        GalleryImage(
            id = "img_002", filename = "animals_01.webp", category = "animals",
            width = 800, height = 800, fileSizeBytes = 90_000,
            dominantColor = "brown", dominantColorHex = "#6b4c35",
            caption = "A cat portrait.", sourcePlatform = "Wikimedia Commons",
            originalUrl = "https://example.com/2", author = "B", license = "CC BY 4.0",
        ),
        GalleryImage(
            id = "img_003", filename = "food_01.webp", category = "food",
            width = 1024, height = 1024, fileSizeBytes = 250_000,
            dominantColor = "blue", dominantColorHex = "#2244aa",
            caption = "Coffee on blue table.", sourcePlatform = "Wikimedia Commons",
            originalUrl = "https://example.com/3", author = "C", license = "CC BY-SA 4.0",
        ),
    )

    @Test
    fun ranksByCosineSimilarityAppliesTopKAndDetectsNoMatch() {
        val images = sampleImages()
        val index = EmbeddingIndex(
            dim = 3,
            vectors = arrayOf(
                floatArrayOf(1f, 0f, 0f),
                floatArrayOf(0f, 1f, 0f),
                floatArrayOf(0.6f, 0.8f, 0f),
            ),
        )

        // Query closest to img_001 (1.0) then img_003 (0.6) then img_002 (0.0)
        val out = SearchEngine.searchByVector(
            queryVector = floatArrayOf(1f, 0f, 0f),
            images = images,
            index = index,
            filter = FilterState(minSimilarity = 0.2664f, topK = 2),
        )
        assertFalse(out.isNoMatch)
        assertEquals(listOf("img_001", "img_003"), out.results.map { it.image.id })
        assertEquals(1.0f, out.results[0].similarity!!, 1e-4f)
        assertEquals(0.6f, out.results[1].similarity!!, 1e-4f)

        // Orthogonal query -> all similarities = 0.0 < 0.2664 -> graceful no-match
        val noMatch = SearchEngine.searchByVector(
            queryVector = floatArrayOf(0f, 0f, 1f),
            images = images,
            index = index,
            filter = FilterState(minSimilarity = 0.2664f, topK = 10),
        )
        assertTrue(noMatch.isNoMatch)
        assertTrue(noMatch.results.isEmpty())
        assertEquals(0.0f, noMatch.bestRawSimilarity!!, 1e-4f)

        // Relative Top-1 margin filtering drops noisy tail images (0.60 is 0.40 below best 1.00 > margin 0.025)
        val tight = SearchEngine.searchByVector(
            queryVector = floatArrayOf(1f, 0f, 0f),
            images = images,
            index = index,
            filter = FilterState(minSimilarity = 0.24f, relativeMargin = 0.025f, topK = 10),
        )
        assertEquals(listOf("img_001"), tight.results.map { it.image.id })
    }

    @Test
    fun filtersByCategoryColorAndSortsByAttributes() {
        val images = sampleImages()

        val filtered = SearchEngine.filterAndSort(
            items = images.map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(categories = setOf("food"), dominantColors = setOf("blue")),
        )
        assertEquals(listOf("img_003"), filtered.map { it.image.id })

        val multiCategory = SearchEngine.filterAndSort(
            items = images.map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(categories = setOf("nature", "animals")),
        )
        assertEquals(setOf("img_001", "img_002"), multiCategory.map { it.image.id }.toSet())

        val multiColor = SearchEngine.filterAndSort(
            items = images.map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(dominantColors = setOf("green", "brown")),
        )
        assertEquals(setOf("img_001", "img_002"), multiColor.map { it.image.id }.toSet())

        val bySize = SearchEngine.filterAndSort(
            items = images.map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(sortOption = SortOption.FILE_SIZE_DESC),
        )
        assertEquals(listOf("img_003", "img_001", "img_002"), bySize.map { it.image.id })

        val byResolution = SearchEngine.filterAndSort(
            items = images.map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(sortOption = SortOption.RESOLUTION_DESC),
        )
        assertEquals(listOf("img_003", "img_002", "img_001"), byResolution.map { it.image.id })

        // TC-27: Recently Added places newest user-added photos at the very top
        val userOld = images[0].copy(id = "user_1000", filename = "user_1000.webp", isUserAdded = true)
        val userNew = images[0].copy(id = "user_2000", filename = "user_2000.webp", isUserAdded = true)
        val recentlyAdded = SearchEngine.filterAndSort(
            items = (images + listOf(userOld, userNew)).map { com.intelligentgallery.app.domain.SearchResult(it, similarity = null) },
            filter = FilterState(sortOption = SortOption.RECENTLY_ADDED),
        )
        assertEquals("user_2000", recentlyAdded[0].image.id)
        assertEquals("user_1000", recentlyAdded[1].image.id)
    }

    @Test
    fun fp16EmbeddingIndexDecodesBundled60x512AssetWithUnitNorms() {
        val binFile = File("src/main/assets/embeddings.fp16.bin")
        assertTrue("Expected bundled FP16 embeddings at ${binFile.absolutePath}", binFile.exists())

        val index = EmbeddingIndex.fromFp16Bytes(binFile.readBytes(), count = 100, dim = 512)
        assertEquals(100, index.size)
        assertEquals(512, index.dim)

        for (i in 0 until index.size) {
            val v = index.vectorAt(i)
            val norm = sqrt(v.fold(0.0) { acc, x -> acc + x * x })
            assertTrue("Vector $i norm $norm not close to 1.0", abs(norm - 1.0) < 0.01)
        }
    }
}
