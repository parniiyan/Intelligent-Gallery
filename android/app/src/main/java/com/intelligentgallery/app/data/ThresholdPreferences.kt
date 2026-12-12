package com.intelligentgallery.app.data

import android.content.Context
import com.intelligentgallery.app.domain.ConceptTagger
import com.intelligentgallery.app.domain.SearchEngine
import com.intelligentgallery.app.ml.QueryPromptFormatter

data class ThresholdSettings(
    val textSearchThreshold: Float = DEFAULT_TEXT_THRESHOLD,
    val imageSearchThreshold: Float = DEFAULT_IMAGE_THRESHOLD,
    val autoTagThreshold: Float = DEFAULT_AUTO_TAG_THRESHOLD,
) {
    fun clamped(): ThresholdSettings = copy(
        textSearchThreshold = textSearchThreshold.coerceIn(TEXT_MIN, TEXT_MAX),
        imageSearchThreshold = imageSearchThreshold.coerceIn(IMAGE_MIN, IMAGE_MAX),
        autoTagThreshold = autoTagThreshold.coerceIn(AUTO_TAG_MIN, AUTO_TAG_MAX),
    )

    companion object {
        const val TEXT_MIN = 0.10f
        const val TEXT_MAX = 0.45f
        const val DEFAULT_TEXT_THRESHOLD = QueryPromptFormatter.DEFAULT_THRESHOLD

        const val IMAGE_MIN = 0.30f
        const val IMAGE_MAX = 0.90f
        const val DEFAULT_IMAGE_THRESHOLD = SearchEngine.PROVISIONAL_IMAGE_THRESHOLD

        const val AUTO_TAG_MIN = 0.15f
        const val AUTO_TAG_MAX = 0.35f
        const val DEFAULT_AUTO_TAG_THRESHOLD = ConceptTagger.DEFAULT_THEME_THRESHOLD
    }
}

class ThresholdPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ThresholdSettings = ThresholdSettings(
        textSearchThreshold = prefs.getFloat(KEY_TEXT, ThresholdSettings.DEFAULT_TEXT_THRESHOLD),
        imageSearchThreshold = prefs.getFloat(KEY_IMAGE, ThresholdSettings.DEFAULT_IMAGE_THRESHOLD),
        autoTagThreshold = prefs.getFloat(KEY_AUTO_TAG, ThresholdSettings.DEFAULT_AUTO_TAG_THRESHOLD),
    ).clamped()

    fun save(settings: ThresholdSettings) {
        val safe = settings.clamped()
        prefs.edit()
            .putFloat(KEY_TEXT, safe.textSearchThreshold)
            .putFloat(KEY_IMAGE, safe.imageSearchThreshold)
            .putFloat(KEY_AUTO_TAG, safe.autoTagThreshold)
            .apply()
    }

    fun reset(): ThresholdSettings {
        val defaults = ThresholdSettings()
        save(defaults)
        return defaults
    }

    companion object {
        private const val PREFS_NAME = "pixelmind_thresholds"
        private const val KEY_TEXT = "text_search_threshold"
        private const val KEY_IMAGE = "image_search_threshold"
        private const val KEY_AUTO_TAG = "auto_tag_threshold"
    }
}
