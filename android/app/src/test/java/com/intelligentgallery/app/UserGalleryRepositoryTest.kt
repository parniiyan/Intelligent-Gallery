package com.intelligentgallery.app

import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.data.UserGalleryRepository
import com.intelligentgallery.app.domain.DominantColorExtractor
import com.intelligentgallery.app.domain.EmbeddingIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserGalleryRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun dominantColorExtractorClassifiesPrimaryColors() {
        fun solid(r: Int, g: Int, b: Int): IntArray {
            val argb = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            return IntArray(64 * 64) { argb }
        }
        assertEquals("red", DominantColorExtractor.extractFromArgbPixels(solid(220, 30, 30)).first)
        assertEquals("green", DominantColorExtractor.extractFromArgbPixels(solid(30, 170, 50)).first)
        assertEquals("blue", DominantColorExtractor.extractFromArgbPixels(solid(30, 90, 220)).first)
        assertEquals("white", DominantColorExtractor.extractFromArgbPixels(solid(245, 245, 245)).first)
        assertEquals("black", DominantColorExtractor.extractFromArgbPixels(solid(20, 20, 20)).first)
        assertEquals("yellow", DominantColorExtractor.extractFromArgbPixels(solid(235, 210, 30)).first)
    }

    @Test
    fun persistsReloadsMergesEmbeddingsAndDeletesUserPhotos() {
        val dir = tempFolder.newFolder("user_gallery")
        val repo = UserGalleryRepository(dir, embeddingDim = 4)

        val img = GalleryImage(
            id = "user_001",
            filename = "user_001.webp",
            category = "animals",
            width = 800,
            height = 600,
            fileSizeBytes = 42_000,
            dominantColor = "brown",
            dominantColorHex = "#6b4c35",
            caption = "My pet cat",
            sourcePlatform = "Device Gallery",
            originalUrl = "",
            author = "Device User",
            license = "User-owned (local device)",
            localFilePath = dir.resolve("user_001.webp").absolutePath,
            isUserAdded = true,
        )
        dir.resolve("user_001.webp").writeBytes(byteArrayOf(1, 2, 3))

        val vec = floatArrayOf(1f, 0f, 0f, 0f)
        repo.addEntry(img, vec)

        // Reload fresh repository instance to verify disk persistence
        val reloaded = UserGalleryRepository(dir, embeddingDim = 4)
        val (loadedImages, loadedVectors) = reloaded.loadAll()
        assertEquals(1, loadedImages.size)
        assertEquals("user_001", loadedImages[0].id)
        assertEquals("My pet cat", loadedImages[0].caption)
        assertEquals(1.0f, loadedVectors[0][0], 1e-5f)

        // Merge with base index
        val baseIndex = EmbeddingIndex(dim = 4, vectors = arrayOf(floatArrayOf(0f, 1f, 0f, 0f)))
        val merged = baseIndex.append(loadedVectors)
        assertEquals(2, merged.size)
        assertEquals(1.0f, merged.vectorAt(1)[0], 1e-5f)

        // Delete removes metadata, embedding, and local file
        reloaded.removeEntry("user_001")
        val (afterDelete, vecsAfterDelete) = reloaded.loadAll()
        assertTrue(afterDelete.isEmpty())
        assertTrue(vecsAfterDelete.isEmpty())
    }
}
