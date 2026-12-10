package com.intelligentgallery.app.data

import android.graphics.Bitmap
import android.os.Build
import com.intelligentgallery.app.domain.DominantColorExtractor
import com.intelligentgallery.app.domain.EmbeddingIndex
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import kotlin.math.roundToInt

data class LoadedUserGallery(
    val images: List<GalleryImage>,
    val imageVectors: List<FloatArray>,
    val captionVectors: List<FloatArray>,
)

class UserGalleryRepository(
    private val storageDir: File,
    private val embeddingDim: Int = GalleryRepository.EMBEDDING_DIM,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    private val metaFile = File(storageDir, "user_metadata.json")
    private val embFile = File(storageDir, "user_embeddings.bin")
    private val capEmbFile = File(storageDir, "user_caption_embeddings.bin")

    fun loadAll(): Pair<List<GalleryImage>, List<FloatArray>> {
        val loaded = loadAllWithCaptions()
        return loaded.images to loaded.imageVectors
    }

    fun loadAllWithCaptions(): LoadedUserGallery {
        if (!metaFile.exists() || !embFile.exists()) {
            return LoadedUserGallery(emptyList(), emptyList(), emptyList())
        }
        val images = runCatching {
            json.decodeFromString<List<GalleryImage>>(metaFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        if (images.isEmpty()) return LoadedUserGallery(emptyList(), emptyList(), emptyList())

        val expectedBytes = images.size * embeddingDim * 4
        val raw = embFile.readBytes()
        if (raw.size != expectedBytes) return LoadedUserGallery(emptyList(), emptyList(), emptyList())

        val imageVecs = decodeFloatVectors(raw, images.size)
        val captionVecs = if (capEmbFile.exists() && capEmbFile.length().toInt() == expectedBytes) {
            decodeFloatVectors(capEmbFile.readBytes(), images.size)
        } else {
            // Backward compatibility if earlier user photos lacked caption embeddings
            imageVecs.map { it.copyOf() }
        }
        return LoadedUserGallery(images, imageVecs, captionVecs)
    }

    fun addEntry(image: GalleryImage, embedding: FloatArray, captionEmbedding: FloatArray? = null) {
        require(embedding.size == embeddingDim) { "Expected dim $embeddingDim, got ${embedding.size}" }
        storageDir.mkdirs()
        val existing = loadAllWithCaptions()
        val normImg = embedding.copyOf().also { EmbeddingIndex.l2NormalizeInPlace(it) }
        val normCap = (captionEmbedding ?: embedding).copyOf().also { EmbeddingIndex.l2NormalizeInPlace(it) }
        saveAll(
            existing.images + image,
            existing.imageVectors + normImg,
            existing.captionVectors + normCap,
        )
    }

    fun saveUserBitmapAndEntry(
        bitmap: Bitmap,
        categories: List<String>,
        caption: String,
        embedding: FloatArray,
        captionEmbedding: FloatArray? = null,
    ): GalleryImage {
        storageDir.mkdirs()
        val ts = System.currentTimeMillis()
        val id = "user_$ts"
        val filename = "$id.webp"
        val outFile = File(storageDir, filename)

        val maxEdge = 1024
        val longest = maxOf(bitmap.width, bitmap.height)
        val resized = if (longest > maxEdge) {
            val scale = maxEdge.toFloat() / longest.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }

        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        FileOutputStream(outFile).use { fos ->
            resized.compress(format, 80, fos)
        }
        val (colorLabel, colorHex) = DominantColorExtractor.extractFromBitmap(resized)
        val width = resized.width
        val height = resized.height
        if (resized !== bitmap) resized.recycle()

        val cleanCats = categories.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("Uncategorized") }

        val image = GalleryImage(
            id = id,
            filename = filename,
            category = cleanCats.first(),
            categories = cleanCats,
            width = width,
            height = height,
            fileSizeBytes = outFile.length(),
            dominantColor = colorLabel,
            dominantColorHex = colorHex,
            caption = caption.trim().ifBlank { "A $colorLabel photo." },
            sourcePlatform = "Device Gallery",
            originalUrl = "",
            author = "Device User",
            license = "User-owned (local device)",
            attributionRequired = false,
            attributionText = "Added locally by user",
            retrievedAt = LocalDate.now().toString(),
            modified = true,
            modifications = "Resized to <=1024px longest edge, converted to WebP (q=80), auto-tagged & embedded on-device with CLIP",
            localFilePath = outFile.absolutePath,
            isUserAdded = true,
        )
        addEntry(image, embedding, captionEmbedding)
        return image
    }

    fun removeEntry(imageId: String) {
        val existing = loadAllWithCaptions()
        val idx = existing.images.indexOfFirst { it.id == imageId }
        if (idx < 0) return
        existing.images[idx].localFilePath?.let { File(it).delete() }
        saveAll(
            existing.images.filterIndexed { i, _ -> i != idx },
            existing.imageVectors.filterIndexed { i, _ -> i != idx },
            existing.captionVectors.filterIndexed { i, _ -> i != idx },
        )
    }

    private fun decodeFloatVectors(raw: ByteArray, count: Int): List<FloatArray> {
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        return List(count) {
            FloatArray(embeddingDim) { buf.float }.also { EmbeddingIndex.l2NormalizeInPlace(it) }
        }
    }

    private fun encodeFloatVectors(vectors: List<FloatArray>): ByteArray {
        val buf = ByteBuffer.allocate(vectors.size * embeddingDim * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (vec in vectors) {
            for (v in vec) buf.putFloat(v)
        }
        return buf.array()
    }

    private fun saveAll(
        images: List<GalleryImage>,
        imageVectors: List<FloatArray>,
        captionVectors: List<FloatArray>,
    ) {
        storageDir.mkdirs()
        metaFile.writeText(json.encodeToString(images), Charsets.UTF_8)
        embFile.writeBytes(encodeFloatVectors(imageVectors))
        capEmbFile.writeBytes(encodeFloatVectors(captionVectors))
    }
}
