package com.intelligentgallery.app.data

import android.content.Context
import com.intelligentgallery.app.domain.EmbeddingIndex
import kotlinx.serialization.json.Json

object GalleryMetadataParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(jsonText: String): List<GalleryImage> {
        return json.decodeFromString<GalleryMetadataFile>(jsonText).images
    }
}

class GalleryRepository(private val context: Context) {
    @Volatile
    private var cachedImages: List<GalleryImage>? = null

    @Volatile
    private var cachedIndex: EmbeddingIndex? = null

    fun loadImages(): List<GalleryImage> {
        cachedImages?.let { return it }
        val text = context.assets.open("gallery_metadata.json").bufferedReader().use { it.readText() }
        return GalleryMetadataParser.parse(text).also { cachedImages = it }
    }

    fun loadEmbeddingIndex(): EmbeddingIndex {
        cachedIndex?.let { return it }
        val images = loadImages()
        val bytes = context.assets.open("embeddings.fp16.bin").use { it.readBytes() }
        return EmbeddingIndex.fromFp16Bytes(bytes, count = images.size, dim = EMBEDDING_DIM)
            .also { cachedIndex = it }
    }

    fun getById(id: String): GalleryImage? = loadImages().firstOrNull { it.id == id }

    companion object {
        const val EMBEDDING_DIM = 512
    }
}
