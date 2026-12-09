package com.intelligentgallery.app

import com.intelligentgallery.app.data.InMemoryHistoryStorage
import com.intelligentgallery.app.data.SearchHistoryRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchHistoryRepositoryTest {

    @Test
    fun savesDeduplicatesOrdersMostRecentFirstAndClearsHistory() {
        val repo = SearchHistoryRepository(InMemoryHistoryStorage(), maxEntries = 3)

        repo.addQuery("   ") // ignored
        assertTrue(repo.getRecentQueries().isEmpty())

        repo.addQuery("mountain lake")
        repo.addQuery("گربه خانگی")
        repo.addQuery("coffee cup")
        assertEquals(listOf("coffee cup", "گربه خانگی", "mountain lake"), repo.getRecentQueries())

        // Re-running an existing query moves it to the top without duplicating
        repo.addQuery("mountain lake")
        assertEquals(listOf("mountain lake", "coffee cup", "گربه خانگی"), repo.getRecentQueries())

        // Adding a 4th distinct query evicts the oldest entry (cap = 3)
        repo.addQuery("sunset beach")
        assertEquals(listOf("sunset beach", "mountain lake", "coffee cup"), repo.getRecentQueries())

        repo.clear()
        assertTrue(repo.getRecentQueries().isEmpty())
    }
}
