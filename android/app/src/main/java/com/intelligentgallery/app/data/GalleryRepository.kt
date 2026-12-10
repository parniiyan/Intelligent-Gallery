package com.intelligentgallery.app.data

import android.content.Context
import com.intelligentgallery.app.domain.ConceptTagger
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

    @Volatile
    private var cachedCaptionIndex: EmbeddingIndex? = null

    @Volatile
    private var cachedConceptTagger: ConceptTagger? = null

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

    fun loadCaptionIndex(): EmbeddingIndex {
        cachedCaptionIndex?.let { return it }
        val images = loadImages()
        val bytes = context.assets.open("caption_embeddings.fp16.bin").use { it.readBytes() }
        return EmbeddingIndex.fromFp16Bytes(bytes, count = images.size, dim = EMBEDDING_DIM)
            .also { cachedCaptionIndex = it }
    }

    fun loadConceptTagger(): ConceptTagger {
        cachedConceptTagger?.let { return it }
        val metaJson = context.assets.open("concepts.json").bufferedReader().use { it.readText() }
        val fp16Bytes = context.assets.open("concepts.fp16.bin").use { it.readBytes() }
        return ConceptTagger.fromBytes(metaJson, fp16Bytes).also { cachedConceptTagger = it }
    }

    fun getById(id: String): GalleryImage? = loadImages().firstOrNull { it.id == id }

    companion object {
        const val EMBEDDING_DIM = 512
    }
}
