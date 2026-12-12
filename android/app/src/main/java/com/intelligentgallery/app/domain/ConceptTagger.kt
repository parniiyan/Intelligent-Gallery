package com.intelligentgallery.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ConceptBankMeta(
    val version: String,
    val dim: Int,
    val themes: List<String>,
    val subjects: List<String>,
    val settings: List<String>,
)

/**
 * Dynamic, open-vocabulary on-device image tagger & caption composer using pre-embedded
 * CLIP concept vectors (concepts.json + concepts.fp16.bin, ~165 KB, <2 ms offline).
 */
class ConceptTagger(
    private val meta: ConceptBankMeta,
    private val conceptIndex: EmbeddingIndex,
) {
    private val themeOffset = 0
    private val subjectOffset = meta.themes.size
    private val settingOffset = meta.themes.size + meta.subjects.size

    fun tagPhoto(
        visionEmbedding: FloatArray,
        themeThreshold: Float = DEFAULT_THEME_THRESHOLD,
    ): AutoTagResult {
        val safeThemeThreshold = themeThreshold.coerceIn(0.15f, 0.35f)
        val subjectThreshold = (safeThemeThreshold - 0.015f).coerceIn(0.14f, 0.32f)
        val settingThreshold = (safeThemeThreshold + 0.010f).coerceIn(0.16f, 0.36f)

        // 1. Dynamic multi-category themes (1 to 3 matching themes, zero hardcoded 6-folder buckets)
        val themeScores = meta.themes.indices.map { i ->
            meta.themes[i] to SearchEngine.cosineSimilarity(visionEmbedding, conceptIndex.vectorAt(themeOffset + i))
        }.sortedByDescending { it.second }

        val bestThemeScore = themeScores.firstOrNull()?.second ?: 0f
        val categories = themeScores
            .take(3)
            .filter { it.second >= bestThemeScore - 0.025f && it.second >= safeThemeThreshold }
            .map { it.first }
            .ifEmpty { listOfNotNull(themeScores.firstOrNull()?.first) }
            .ifEmpty { listOf("Uncategorized") }

        // 2. Best subject + non-redundant setting -> natural composed caption
        val bestSubject = meta.subjects.indices
            .map { i -> meta.subjects[i] to SearchEngine.cosineSimilarity(visionEmbedding, conceptIndex.vectorAt(subjectOffset + i)) }
            .maxByOrNull { it.second }

        val bestSetting = meta.settings.indices
            .map { i -> meta.settings[i] to SearchEngine.cosineSimilarity(visionEmbedding, conceptIndex.vectorAt(settingOffset + i)) }
            .maxByOrNull { it.second }

        val subjectPhrase = if (bestSubject != null && bestSubject.second >= subjectThreshold) {
            bestSubject.first
        } else {
            categories.first().lowercase()
        }

        val settingPhrase = bestSetting?.takeIf { (phrase, score) ->
            score >= settingThreshold && !hasWordOverlap(subjectPhrase, phrase)
        }?.first

        val caption = buildString {
            append("A photo of ")
            append(subjectPhrase)
            if (!settingPhrase.isNullOrBlank()) {
                append(' ')
                append(settingPhrase)
            }
            append('.')
        }

        return AutoTagResult(categories = categories, caption = caption)
    }

    private fun hasWordOverlap(subject: String, setting: String): Boolean {
        val stopWords = setOf("a", "an", "the", "of", "in", "on", "at", "by", "and", "or", "to", "with")
        val sWords = subject.lowercase().split(Regex("[^a-z]+")).filter { it.length > 2 && it !in stopWords }.toSet()
        val eWords = setting.lowercase().split(Regex("[^a-z]+")).filter { it.length > 2 && it !in stopWords }.toSet()
        if (sWords.intersect(eWords).isNotEmpty()) return true
        // Avoid "lake ... by the water" or "ocean ... by the water"
        if ("water" in eWords && sWords.any { it in setOf("lake", "ocean", "river", "waterfall", "beach", "waves") }) {
            return true
        }
        return false
    }

    companion object {
        const val DEFAULT_THEME_THRESHOLD: Float = 0.235f
        private val json = Json { ignoreUnknownKeys = true }

        fun fromBytes(metaJson: String, fp16Bytes: ByteArray): ConceptTagger {
            val meta = json.decodeFromString<ConceptBankMeta>(metaJson)
            val total = meta.themes.size + meta.subjects.size + meta.settings.size
            val idx = EmbeddingIndex.fromFp16Bytes(fp16Bytes, count = total, dim = meta.dim)
            return ConceptTagger(meta = meta, conceptIndex = idx)
        }
    }
}
