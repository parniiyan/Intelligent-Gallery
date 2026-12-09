package com.intelligentgallery.app.domain

import com.intelligentgallery.app.data.GalleryImage
import kotlin.math.sqrt

enum class SortOption(val label: String) {
    SIMILARITY("Similarity"),
    FILE_SIZE_DESC("Largest File"),
    RESOLUTION_DESC("Highest Resolution"),
    FILENAME_ASC("Filename A–Z"),
}

data class FilterState(
    val category: String? = null,
    val dominantColor: String? = null,
    val minSimilarity: Float = SearchEngine.PROVISIONAL_TEXT_THRESHOLD,
    val topK: Int = 20,
    val sortOption: SortOption = SortOption.SIMILARITY,
)

data class SearchResult(
    val image: GalleryImage,
    val similarity: Float? = null,
)

data class SearchOutput(
    val results: List<SearchResult>,
    val bestRawSimilarity: Float? = null,
    val isNoMatch: Boolean = false,
)

object SearchEngine {
    /** Benchmark-calibrated strict no-match threshold from ADR-004 (evaluated untuned on heldout_fa_en.json). */
    const val PROVISIONAL_TEXT_THRESHOLD: Float = 0.2664f

    /** User-friendly default runtime text threshold balancing casual EN/FA queries ("a man standing") vs no-match rejection. */
    const val DEFAULT_RUNTIME_TEXT_THRESHOLD: Float = 0.235f

    /** Independent image-to-image default calibrated from gallery same-vs-diff category cosine distribution (p90 diff=0.566). */
    const val PROVISIONAL_IMAGE_THRESHOLD: Float = 0.58f

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Vector dimension mismatch: ${a.size} vs ${b.size}" }
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 1e-12) (dot / denom).toFloat() else 0f
    }

    fun searchByVector(
        queryVector: FloatArray,
        images: List<GalleryImage>,
        index: EmbeddingIndex,
        filter: FilterState,
    ): SearchOutput {
        require(images.size == index.size) { "Images (${images.size}) and index (${index.size}) size mismatch" }

        val scored = images.mapIndexed { idx, img ->
            SearchResult(
                image = img,
                similarity = cosineSimilarity(queryVector, index.vectorAt(idx)),
            )
        }
        val bestRaw = scored.maxOfOrNull { it.similarity ?: Float.NEGATIVE_INFINITY }

        val filtered = filterAndSort(scored, filter)
            .filter { (it.similarity ?: 0f) >= filter.minSimilarity }
            .take(filter.topK.coerceAtLeast(1))

        return SearchOutput(
            results = filtered,
            bestRawSimilarity = bestRaw,
            isNoMatch = filtered.isEmpty(),
        )
    }

    fun filterAndSort(
        items: List<SearchResult>,
        filter: FilterState,
    ): List<SearchResult> {
        val narrowed = items.filter { item ->
            val catOk = filter.category == null || filter.category.equals("All", ignoreCase = true) ||
                item.image.allCategories.any { it.equals(filter.category, ignoreCase = true) }
            val colorOk = filter.dominantColor == null || filter.dominantColor.equals("All", ignoreCase = true) ||
                item.image.dominantColor.equals(filter.dominantColor, ignoreCase = true)
            catOk && colorOk
        }

        return when (filter.sortOption) {
            SortOption.SIMILARITY -> narrowed.sortedByDescending { it.similarity ?: Float.NEGATIVE_INFINITY }
            SortOption.FILE_SIZE_DESC -> narrowed.sortedByDescending { it.image.fileSizeBytes }
            SortOption.RESOLUTION_DESC -> narrowed.sortedByDescending { it.image.pixelCount }
            SortOption.FILENAME_ASC -> narrowed.sortedBy { it.image.filename }
        }
    }
}
