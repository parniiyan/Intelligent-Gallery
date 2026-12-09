package com.intelligentgallery.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GalleryMetadataFile(
    val version: String,
    val count: Int,
    val images: List<GalleryImage>,
)

@Serializable
data class GalleryImage(
    val id: String,
    val filename: String,
    val category: String,
    val categories: List<String> = emptyList(),
    val width: Int,
    val height: Int,
    @SerialName("file_size_bytes") val fileSizeBytes: Long,
    @SerialName("dominant_color") val dominantColor: String,
    @SerialName("dominant_color_hex") val dominantColorHex: String,
    val caption: String,
    @SerialName("source_platform") val sourcePlatform: String,
    @SerialName("original_url") val originalUrl: String,
    val author: String,
    val license: String,
    @SerialName("license_url") val licenseUrl: String = "",
    @SerialName("attribution_required") val attributionRequired: Boolean = false,
    @SerialName("attribution_text") val attributionText: String = "",
    @SerialName("retrieved_at") val retrievedAt: String = "",
    val modified: Boolean = false,
    val modifications: String = "",
    @SerialName("local_file_path") val localFilePath: String? = null,
    @SerialName("is_user_added") val isUserAdded: Boolean = false,
) {
    val assetUri: String
        get() = "file:///android_asset/images/$filename"

    val imageModel: Any
        get() = localFilePath?.let { java.io.File(it) } ?: assetUri

    val allCategories: List<String>
        get() = (if (categories.isNotEmpty()) categories else listOf(category)).distinct()

    val pixelCount: Long
        get() = width.toLong() * height.toLong()

    fun formattedFileSize(): String {
        return when {
            fileSizeBytes >= 1_048_576L -> "%.2f MB".format(fileSizeBytes / 1_048_576.0)
            fileSizeBytes >= 1024L -> "%.1f KB".format(fileSizeBytes / 1024.0)
            else -> "$fileSizeBytes B"
        }
    }
}
