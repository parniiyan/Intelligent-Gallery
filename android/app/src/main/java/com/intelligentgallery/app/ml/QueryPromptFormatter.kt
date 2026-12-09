package com.intelligentgallery.app.ml

data class FormattedQuery(
    val textForEncoder: String,
    val defaultThreshold: Float,
    val wasTemplated: Boolean,
)

/**
 * Applies standard CLIP prompt templating to short (1-2 word) EN/FA queries so single nouns
 * (e.g. "dog", "سگ", "فرش") align with CLIP's caption-trained embedding distribution.
 */
object QueryPromptFormatter {
    const val LONG_QUERY_THRESHOLD: Float = 0.235f
    const val SHORT_QUERY_THRESHOLD: Float = 0.235f

    fun format(rawQuery: String, baseLongThreshold: Float = LONG_QUERY_THRESHOLD): FormattedQuery {
        val trimmed = rawQuery.trim()
        val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size in 1..2) {
            val isPersianOrArabic = trimmed.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFDFF' }
            val templated = if (isPersianOrArabic) {
                "عکس یک $trimmed"
            } else {
                "a photo of a $trimmed"
            }
            return FormattedQuery(
                textForEncoder = templated,
                defaultThreshold = SHORT_QUERY_THRESHOLD,
                wasTemplated = true,
            )
        }
        return FormattedQuery(
            textForEncoder = trimmed,
            defaultThreshold = minOf(baseLongThreshold, LONG_QUERY_THRESHOLD),
            wasTemplated = false,
        )
    }
}
