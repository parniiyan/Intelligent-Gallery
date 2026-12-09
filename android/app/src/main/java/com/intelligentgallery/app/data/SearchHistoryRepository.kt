package com.intelligentgallery.app.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface HistoryStorage {
    fun readJson(): String?
    fun writeJson(json: String)
}

class InMemoryHistoryStorage : HistoryStorage {
    private var raw: String? = null
    override fun readJson(): String? = raw
    override fun writeJson(json: String) {
        raw = json
    }
}

class SharedPrefsHistoryStorage(context: Context) : HistoryStorage {
    private val prefs = context.getSharedPreferences("intelligent_gallery_history", Context.MODE_PRIVATE)
    override fun readJson(): String? = prefs.getString(KEY_HISTORY, null)
    override fun writeJson(json: String) {
        prefs.edit().putString(KEY_HISTORY, json).apply()
    }

    companion object {
        private const val KEY_HISTORY = "recent_queries_json"
    }
}

class SearchHistoryRepository(
    private val storage: HistoryStorage,
    private val maxEntries: Int = 20,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun getRecentQueries(): List<String> {
        val raw = storage.readJson() ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    fun addQuery(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return getRecentQueries()
        val updated = buildList {
            add(trimmed)
            getRecentQueries()
                .filterNot { it.equals(trimmed, ignoreCase = true) }
                .take(maxEntries - 1)
                .forEach { add(it) }
        }
        storage.writeJson(json.encodeToString(updated))
        return updated
    }

    fun clear() {
        storage.writeJson("[]")
    }
}
