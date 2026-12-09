package com.intelligentgallery.app.domain

import com.intelligentgallery.app.data.GalleryImage

data class AutoTagResult(
    val categories: List<String>,
    val caption: String,
)

/**
 * Zero-shot on-device multi-category & descriptive caption generator for user-added photos.
 * Uses the photo's 512-dim CLIP vision embedding against the bundled gallery index
 * (no extra captioning model required).
 */
object OnDevicePhotoTagger {

    fun tagPhoto(
        embedding: FloatArray,
        dominantColor: String,
        galleryImages: List<GalleryImage>,
        galleryIndex: EmbeddingIndex,
    ): AutoTagResult {
        if (galleryImages.isEmpty() || galleryIndex.size == 0) {
            return AutoTagResult(
                categories = listOf("personal"),
                caption = "A $dominantColor personal photo added from device.",
            )
        }

        val scored = galleryImages.indices.map { i ->
            galleryImages[i] to SearchEngine.cosineSimilarity(embedding, galleryIndex.vectorAt(i))
        }.sortedByDescending { it.second }

        val topNeighbors = scored.take(5)
        val bestImage = topNeighbors.first().first
        val bestScore = topNeighbors.first().second

        if (bestScore < 0.48f) {
            return AutoTagResult(
                categories = listOf("personal"),
                caption = "A $dominantColor personal photo added from device.",
            )
        }

        // Aggregate similarity by category across top-5 neighbors to support 1-2 automatic categories
        val catScores = mutableMapOf<String, Float>()
        for ((img, sim) in topNeighbors) {
            for (cat in img.allCategories) {
                catScores[cat] = maxOf(catScores[cat] ?: 0f, sim)
            }
        }
        val rankedCats = catScores.entries.sortedByDescending { it.value }
        val primaryCat = rankedCats.first().key
        val primaryScore = rankedCats.first().value
        val selectedCats = buildList {
            add(primaryCat)
            rankedCats.drop(1).firstOrNull()?.let { (secondCat, secondScore) ->
                if (secondScore >= 0.50f && (primaryScore - secondScore) <= 0.06f) {
                    add(secondCat)
                }
            }
        }

        val catPhrase = selectedCats.joinToString(" & ")
        val refCaption = bestImage.caption.trim().trimEnd('.')
        val caption = if (bestScore >= 0.62f && refCaption.isNotBlank()) {
            "A $dominantColor $catPhrase photo — visually similar to: $refCaption."
        } else {
            "A $dominantColor $catPhrase photo (auto-categorized on-device)."
        }

        return AutoTagResult(categories = selectedCats, caption = caption)
    }
}
