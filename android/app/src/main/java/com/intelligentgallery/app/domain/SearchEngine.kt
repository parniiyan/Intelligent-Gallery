package com.intelligentgallery.app.domain

import com.intelligentgallery.app.data.GalleryImage
import kotlin.math.sqrt

enum class SortOption(val label: String) {
    RECENTLY_ADDED("Recently Added"),
    SIMILARITY("Similarity"),
    FILE_SIZE_DESC("Largest File"),
    RESOLUTION_DESC("Highest Resolution"),
    FILENAME_ASC("Filename A–Z"),
}

data class FilterState(
    val categories: Set<String> = emptySet(),
    val dominantColors: Set<String> = emptySet(),
    val minSimilarity: Float = SearchEngine.DEFAULT_RUNTIME_TEXT_THRESHOLD,
    val relativeMargin: Float? = null,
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
    const val DEFAULT_RUNTIME_TEXT_THRESHOLD: Float = 0.240f

    /** Caption boost parameters empirically verified on the 100-photo gallery (FA R@1=1.000, MRR=1.000). */
    const val CAPTION_BOOST_THRESHOLD: Float = 0.75f
    const val CAPTION_BOOST_WEIGHT: Float = 0.08f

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

    fun searchByDualVector(
        queryVector: FloatArray,
        images: List<GalleryImage>,
        imageIndex: EmbeddingIndex,
        captionIndex: EmbeddingIndex?,
        filter: FilterState,
    ): SearchOutput {
        if (captionIndex == null || captionIndex.size != images.size) {
            return searchByVector(queryVector, images, imageIndex, filter)
        }
        require(images.size == imageIndex.size) { "Images (${images.size}) and index (${imageIndex.size}) size mismatch" }

        val scored = images.mapIndexed { idx, img ->
            val visSim = cosineSimilarity(queryVector, imageIndex.vectorAt(idx))
            val capSim = cosineSimilarity(queryVector, captionIndex.vectorAt(idx))
            val boost = CAPTION_BOOST_WEIGHT * maxOf(0f, capSim - CAPTION_BOOST_THRESHOLD)
            SearchResult(
                image = img,
                similarity = visSim + boost,
            )
        }
        val bestRaw = scored.maxOfOrNull { it.similarity ?: Float.NEGATIVE_INFINITY }
        val effectiveMin = if (filter.relativeMargin != null && bestRaw != null && bestRaw.isFinite()) {
            maxOf(filter.minSimilarity, bestRaw - filter.relativeMargin)
        } else {
            filter.minSimilarity
        }

        val filtered = filterAndSort(scored, filter)
            .filter { (it.similarity ?: 0f) >= effectiveMin }
            .take(filter.topK.coerceAtLeast(1))

        return SearchOutput(
            results = filtered,
            bestRawSimilarity = bestRaw,
            isNoMatch = filtered.isEmpty(),
        )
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
        val effectiveMin = if (filter.relativeMargin != null && bestRaw != null && bestRaw.isFinite()) {
            maxOf(filter.minSimilarity, bestRaw - filter.relativeMargin)
        } else {
            filter.minSimilarity
        }

        val filtered = filterAndSort(scored, filter)
            .filter { (it.similarity ?: 0f) >= effectiveMin }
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
            val catOk = filter.categories.isEmpty() ||
                item.image.allCategories.any { imgCat ->
                    filter.categories.any { sel -> imgCat.equals(sel, ignoreCase = true) }
                }
            val colorOk = filter.dominantColors.isEmpty() ||
                filter.dominantColors.any { sel -> item.image.dominantColor.equals(sel, ignoreCase = true) }
            catOk && colorOk
        }

        return when (filter.sortOption) {
            SortOption.RECENTLY_ADDED -> narrowed.sortedWith(
                compareByDescending<SearchResult> { it.image.isUserAdded }
                    .thenByDescending { if (it.image.isUserAdded) it.image.id else "" }
                    .thenBy { it.image.filename },
            )
            SortOption.SIMILARITY -> narrowed.sortedByDescending { it.similarity ?: Float.NEGATIVE_INFINITY }
            SortOption.FILE_SIZE_DESC -> narrowed.sortedByDescending { it.image.fileSizeBytes }
            SortOption.RESOLUTION_DESC -> narrowed.sortedByDescending { it.image.pixelCount }
            SortOption.FILENAME_ASC -> narrowed.sortedBy { it.image.filename }
        }
    }
}
