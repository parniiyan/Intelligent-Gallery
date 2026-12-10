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
        assertEquals("pink", DominantColorExtractor.extractFromArgbPixels(solid(235, 110, 170)).first)
        assertEquals("teal", DominantColorExtractor.extractFromArgbPixels(solid(20, 125, 115)).first)
        assertEquals("navy", DominantColorExtractor.extractFromArgbPixels(solid(20, 35, 90)).first)
        assertEquals("beige", DominantColorExtractor.extractFromArgbPixels(solid(215, 198, 165)).first)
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

    @Test
    fun onDevicePhotoTaggerAssignsMultiCategoriesAndCaptionAutomatically() {
        val catImg = GalleryImage(
            id = "img_1", filename = "a.webp", category = "animals", categories = listOf("animals"),
            width = 100, height = 100, fileSizeBytes = 1000, dominantColor = "brown",
            dominantColorHex = "#6b4c35", caption = "A tabby cat sitting outdoors.",
            sourcePlatform = "Wikimedia Commons", originalUrl = "", author = "A", license = "CC0",
        )
        val natureImg = GalleryImage(
            id = "img_2", filename = "b.webp", category = "nature", categories = listOf("nature"),
            width = 100, height = 100, fileSizeBytes = 1000, dominantColor = "green",
            dominantColorHex = "#228833", caption = "A forest trail in summer.",
            sourcePlatform = "Wikimedia Commons", originalUrl = "", author = "B", license = "CC0",
        )
        val idx = EmbeddingIndex(
            dim = 2,
            vectors = arrayOf(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f)),
        )
        // Vector halfway between animals and nature -> should auto-assign BOTH categories!
        val query = floatArrayOf(0.72f, 0.69f)
        val tagged = com.intelligentgallery.app.domain.OnDevicePhotoTagger.tagPhoto(
            embedding = query,
            dominantColor = "brown",
            galleryImages = listOf(catImg, natureImg),
            galleryIndex = idx,
        )
        assertEquals(listOf("animals", "nature"), tagged.categories)
        assertTrue(tagged.caption.contains("animals", ignoreCase = true))
        assertTrue(tagged.caption.contains("tabby cat", ignoreCase = true))
    }
}
