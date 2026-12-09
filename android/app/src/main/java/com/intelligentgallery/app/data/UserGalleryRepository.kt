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

    fun loadAll(): Pair<List<GalleryImage>, List<FloatArray>> {
        if (!metaFile.exists() || !embFile.exists()) return emptyList<GalleryImage>() to emptyList()
        val images = runCatching {
            json.decodeFromString<List<GalleryImage>>(metaFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        if (images.isEmpty()) return emptyList<GalleryImage>() to emptyList()

        val raw = embFile.readBytes()
        val expectedBytes = images.size * embeddingDim * 4
        if (raw.size != expectedBytes) return emptyList<GalleryImage>() to emptyList()

        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val vectors = List(images.size) {
            FloatArray(embeddingDim) { buf.float }.also { EmbeddingIndex.l2NormalizeInPlace(it) }
        }
        return images to vectors
    }

    fun addEntry(image: GalleryImage, embedding: FloatArray) {
        require(embedding.size == embeddingDim) { "Expected dim $embeddingDim, got ${embedding.size}" }
        storageDir.mkdirs()
        val (existingImages, existingVecs) = loadAll()
        val normVec = embedding.copyOf().also { EmbeddingIndex.l2NormalizeInPlace(it) }
        saveAll(existingImages + image, existingVecs + normVec)
    }

    fun saveUserBitmapAndEntry(
        bitmap: Bitmap,
        categories: List<String>,
        caption: String,
        embedding: FloatArray,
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

        val cleanCats = categories.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("personal") }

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
            caption = caption.trim().ifBlank { "A $colorLabel ${cleanCats.joinToString(" & ")} photo." },
            sourcePlatform = "Device Gallery",
            originalUrl = "",
            author = "Device User",
            license = "User-owned (local device)",
            attributionRequired = false,
            attributionText = "Added locally by user",
            retrievedAt = LocalDate.now().toString(),
            modified = true,
            modifications = "Resized to <=1024px longest edge, converted to WebP (q=80), auto-tagged & embedded on-device with vision_int8.onnx",
            localFilePath = outFile.absolutePath,
            isUserAdded = true,
        )
        addEntry(image, embedding)
        return image
    }

    fun removeEntry(imageId: String) {
        val (existingImages, existingVecs) = loadAll()
        val idx = existingImages.indexOfFirst { it.id == imageId }
        if (idx < 0) return
        existingImages[idx].localFilePath?.let { File(it).delete() }
        val remainingImages = existingImages.filterIndexed { i, _ -> i != idx }
        val remainingVecs = existingVecs.filterIndexed { i, _ -> i != idx }
        saveAll(remainingImages, remainingVecs)
    }

    private fun saveAll(images: List<GalleryImage>, vectors: List<FloatArray>) {
        storageDir.mkdirs()
        metaFile.writeText(json.encodeToString(images), Charsets.UTF_8)
        val buf = ByteBuffer.allocate(vectors.size * embeddingDim * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (vec in vectors) {
            for (v in vec) buf.putFloat(v)
        }
        embFile.writeBytes(buf.array())
    }
}
