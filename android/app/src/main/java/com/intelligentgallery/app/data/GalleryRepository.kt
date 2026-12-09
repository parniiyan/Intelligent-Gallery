package com.intelligentgallery.app.data

import android.content.Context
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

    fun loadImages(): List<GalleryImage> {
        cachedImages?.let { return it }
        val text = context.assets.open("gallery_metadata.json").bufferedReader().use { it.readText() }
        return GalleryMetadataParser.parse(text).also { cachedImages = it }
    }

    fun getById(id: String): GalleryImage? = loadImages().firstOrNull { it.id == id }
}
