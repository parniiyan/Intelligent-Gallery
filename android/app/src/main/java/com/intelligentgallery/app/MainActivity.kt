package com.intelligentgallery.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.data.GalleryRepository
import com.intelligentgallery.app.data.SearchHistoryRepository
import com.intelligentgallery.app.data.SharedPrefsHistoryStorage
import com.intelligentgallery.app.domain.EmbeddingIndex
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SearchEngine
import com.intelligentgallery.app.domain.SearchOutput
import com.intelligentgallery.app.domain.SearchResult
import com.intelligentgallery.app.ui.GalleryGridScreen
import com.intelligentgallery.app.ui.ImageDetailScreen
import com.intelligentgallery.app.ui.theme.IntelligentGalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = GalleryRepository(applicationContext)
        val historyRepository = SearchHistoryRepository(SharedPrefsHistoryStorage(applicationContext))
        setContent {
            IntelligentGalleryTheme {
                IntelligentGalleryApp(
                    repository = repository,
                    historyRepository = historyRepository,
                )
            }
        }
    }
}

@Composable
private fun IntelligentGalleryApp(
    repository: GalleryRepository,
    historyRepository: SearchHistoryRepository,
) {
    var images by remember { mutableStateOf<List<GalleryImage>?>(null) }
    var embeddingIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var recentQueries by remember { mutableStateOf(historyRepository.getRecentQueries()) }

    var queryText by remember { mutableStateOf("") }
    var activeTextQuery by remember { mutableStateOf<String?>(null) }
    var activeVectorQuery by remember { mutableStateOf<Pair<String, FloatArray>?>(null) }
    var filter by remember { mutableStateOf(FilterState()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            images = repository.loadImages()
            embeddingIndex = repository.loadEmbeddingIndex()
        }
    }

    val loadedImages = images
    val loadedIndex = embeddingIndex
    if (loadedImages == null || loadedIndex == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val searchOutput: SearchOutput = remember(loadedImages, loadedIndex, activeVectorQuery, activeTextQuery, filter) {
        when {
            activeVectorQuery != null -> {
                SearchEngine.searchByVector(
                    queryVector = activeVectorQuery!!.second,
                    images = loadedImages,
                    index = loadedIndex,
                    filter = filter,
                )
            }
            !activeTextQuery.isNullOrBlank() -> {
                // Lexical preview over captions/categories until M6 connects live ONNX text inference
                val q = activeTextQuery!!.trim().lowercase()
                val matched = loadedImages.filter { img ->
                    img.caption.lowercase().contains(q) ||
                        img.category.lowercase().contains(q) ||
                        img.dominantColor.lowercase().contains(q) ||
                        img.filename.lowercase().contains(q)
                }.map { SearchResult(it, similarity = null) }
                val filtered = SearchEngine.filterAndSort(matched, filter).take(filter.topK)
                SearchOutput(results = filtered, bestRawSimilarity = null, isNoMatch = filtered.isEmpty())
            }
            else -> {
                val base = loadedImages.map { SearchResult(it, similarity = null) }
                val filtered = SearchEngine.filterAndSort(base, filter)
                SearchOutput(results = filtered, bestRawSimilarity = null, isNoMatch = filtered.isEmpty())
            }
        }
    }

    val activeLabel = activeVectorQuery?.first ?: activeTextQuery?.let { "Query: \"$it\"" }

    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "gallery") {
        composable("gallery") {
            GalleryGridScreen(
                allImages = loadedImages,
                results = searchOutput.results,
                queryText = queryText,
                activeSearchLabel = activeLabel,
                isNoMatch = searchOutput.isNoMatch,
                bestRawSimilarity = searchOutput.bestRawSimilarity,
                filter = filter,
                recentQueries = recentQueries,
                onQueryTextChange = { queryText = it },
                onSubmitQuery = { submitted ->
                    val trimmed = submitted.trim()
                    if (trimmed.isNotEmpty()) {
                        activeVectorQuery = null
                        activeTextQuery = trimmed
                        recentQueries = historyRepository.addQuery(trimmed)
                    }
                },
                onClearSearch = {
                    queryText = ""
                    activeTextQuery = null
                    activeVectorQuery = null
                },
                onClearHistory = {
                    historyRepository.clear()
                    recentQueries = emptyList()
                },
                onFilterChange = { filter = it },
                onResetFilters = { filter = FilterState() },
                onImageClick = { id -> navController.navigate("detail/$id") },
            )
        }
        composable(
            route = "detail/{imageId}",
            arguments = listOf(navArgument("imageId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val id = backStackEntry.arguments?.getString("imageId")
            val selected = loadedImages.firstOrNull { it.id == id }
            if (selected != null) {
                ImageDetailScreen(
                    image = selected,
                    onFindSimilar = { target ->
                        val idx = loadedImages.indexOfFirst { it.id == target.id }
                        if (idx >= 0) {
                            activeTextQuery = null
                            queryText = ""
                            activeVectorQuery = "Similar to ${target.filename}" to loadedIndex.vectorAt(idx)
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
