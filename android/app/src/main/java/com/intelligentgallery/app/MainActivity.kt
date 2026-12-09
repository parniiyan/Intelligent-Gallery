package com.intelligentgallery.app

import android.os.Bundle
import android.os.Debug
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.intelligentgallery.app.domain.SortOption
import com.intelligentgallery.app.ml.DeviceDiagnostics
import com.intelligentgallery.app.ml.DownloadProgress
import com.intelligentgallery.app.ml.ModelDownloadManager
import com.intelligentgallery.app.ml.ModelManifest
import com.intelligentgallery.app.ml.OnnxTextEncoder
import com.intelligentgallery.app.ui.GalleryGridScreen
import com.intelligentgallery.app.ui.ImageDetailScreen
import com.intelligentgallery.app.ui.theme.IntelligentGalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = GalleryRepository(applicationContext)
        val historyRepository = SearchHistoryRepository(SharedPrefsHistoryStorage(applicationContext))
        val downloadManager = ModelDownloadManager(File(filesDir, "models"))
        val manifest = ModelDownloadManager.loadManifestFromAssets(applicationContext)

        setContent {
            IntelligentGalleryTheme {
                IntelligentGalleryApp(
                    repository = repository,
                    historyRepository = historyRepository,
                    downloadManager = downloadManager,
                    manifest = manifest,
                )
            }
        }
    }
}

private fun currentHeapMb(): Double {
    val runtime = Runtime.getRuntime()
    val jvmUsed = runtime.totalMemory() - runtime.freeMemory()
    val nativeUsed = Debug.getNativeHeapAllocatedSize()
    return (jvmUsed + nativeUsed) / (1024.0 * 1024.0)
}

@Composable
private fun IntelligentGalleryApp(
    repository: GalleryRepository,
    historyRepository: SearchHistoryRepository,
    downloadManager: ModelDownloadManager,
    manifest: ModelManifest,
) {
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf<List<GalleryImage>?>(null) }
    var embeddingIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var recentQueries by remember { mutableStateOf(historyRepository.getRecentQueries()) }

    var activeModelDir by remember { mutableStateOf(downloadManager.activeBundleDir(manifest)) }
    var textEncoder by remember { mutableStateOf<OnnxTextEncoder?>(null) }
    var downloadProgress by remember { mutableStateOf<DownloadProgress?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var diagnostics by remember {
        mutableStateOf(
            DeviceDiagnostics(
                modelVersion = if (activeModelDir != null) manifest.version else "not installed",
                modelStorageMb = downloadManager.actualBundleSizeBytes(manifest) / (1024.0 * 1024.0),
                nativeHeapMb = currentHeapMb(),
            ),
        )
    }

    var queryText by remember { mutableStateOf("") }
    var activeVectorQuery by remember { mutableStateOf<Pair<String, FloatArray>?>(null) }
    var activeKeywordFallback by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(FilterState(sortOption = SortOption.FILENAME_ASC)) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            images = repository.loadImages()
            embeddingIndex = repository.loadEmbeddingIndex()
        }
    }

    LaunchedEffect(activeModelDir) {
        val dir = activeModelDir ?: return@LaunchedEffect
        textEncoder?.close()
        textEncoder = OnnxTextEncoder(dir)
    }

    DisposableEffect(Unit) {
        onDispose { textEncoder?.close() }
    }

    val loadedImages = images
    val loadedIndex = embeddingIndex
    if (loadedImages == null || loadedIndex == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isSimilaritySearchActive = activeVectorQuery != null

    val searchOutput: SearchOutput = remember(loadedImages, loadedIndex, activeVectorQuery, activeKeywordFallback, filter) {
        when {
            activeVectorQuery != null -> {
                SearchEngine.searchByVector(
                    queryVector = activeVectorQuery!!.second,
                    images = loadedImages,
                    index = loadedIndex,
                    filter = filter,
                )
            }
            !activeKeywordFallback.isNullOrBlank() -> {
                val q = activeKeywordFallback!!.trim().lowercase()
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

    val activeLabel = activeVectorQuery?.first ?: activeKeywordFallback?.let { "Keyword: \"$it\"" }

    val startDownload: () -> Unit = {
        if (downloadProgress == null) {
            downloadError = null
            scope.launch {
                val t0 = System.nanoTime()
                val res = downloadManager.ensureInstalled(manifest) { prog ->
                    downloadProgress = prog
                }
                val elapsedSec = (System.nanoTime() - t0) / 1_000_000_000.0
                downloadProgress = null
                res.onSuccess { dir ->
                    activeModelDir = dir
                    diagnostics = diagnostics.copy(
                        modelVersion = manifest.version,
                        modelStorageMb = downloadManager.actualBundleSizeBytes(manifest) / (1024.0 * 1024.0),
                        downloadTimeSec = elapsedSec,
                        nativeHeapMb = currentHeapMb(),
                    )
                }.onFailure { err ->
                    downloadError = err.message ?: "Model download failed."
                }
            }
        }
    }

    val runTextSearch: (String) -> Unit = { submitted ->
        val trimmed = submitted.trim()
        if (trimmed.isNotEmpty()) {
            recentQueries = historyRepository.addQuery(trimmed)
            val encoder = textEncoder
            if (encoder != null) {
                isSearching = true
                scope.launch {
                    val t0 = System.nanoTime()
                    val encodedResult = runCatching {
                        withContext(Dispatchers.Default) { encoder.encode(trimmed) }
                    }
                    isSearching = false
                    encodedResult.onSuccess { (vec, encodeMs) ->
                        val e2eMs = (System.nanoTime() - t0) / 1_000_000L
                        activeKeywordFallback = null
                        activeVectorQuery = "Semantic: \"$trimmed\"" to vec
                        filter = filter.copy(
                            sortOption = SortOption.SIMILARITY,
                            minSimilarity = manifest.provisionalTextThreshold,
                        )
                        diagnostics = diagnostics.copy(
                            textModelLoadMs = encoder.loadTimeMs,
                            coldTextLatencyMs = diagnostics.coldTextLatencyMs ?: encodeMs,
                            lastTextLatencyMs = encodeMs,
                            lastEndToEndMs = e2eMs,
                            nativeHeapMb = currentHeapMb(),
                        )
                    }.onFailure { err ->
                        downloadError = "On-device inference error: ${err.message}"
                    }
                }
            } else {
                // Before models are downloaded, fall back cleanly to lexical preview
                activeVectorQuery = null
                activeKeywordFallback = trimmed
            }
        }
    }

    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "gallery") {
        composable("gallery") {
            GalleryGridScreen(
                allImages = loadedImages,
                results = searchOutput.results,
                queryText = queryText,
                activeSearchLabel = activeLabel,
                isSimilaritySearchActive = isSimilaritySearchActive,
                isSearching = isSearching,
                isNoMatch = searchOutput.isNoMatch,
                bestRawSimilarity = searchOutput.bestRawSimilarity,
                filter = filter,
                recentQueries = recentQueries,
                isModelInstalled = activeModelDir != null,
                downloadProgress = downloadProgress,
                downloadError = downloadError,
                diagnostics = diagnostics,
                onStartModelDownload = startDownload,
                onQueryTextChange = { queryText = it },
                onSubmitQuery = runTextSearch,
                onClearSearch = {
                    queryText = ""
                    activeVectorQuery = null
                    activeKeywordFallback = null
                    if (filter.sortOption == SortOption.SIMILARITY) {
                        filter = filter.copy(sortOption = SortOption.FILENAME_ASC)
                    }
                },
                onClearHistory = {
                    historyRepository.clear()
                    recentQueries = emptyList()
                },
                onFilterChange = { filter = it },
                onResetFilters = {
                    filter = FilterState(
                        sortOption = if (isSimilaritySearchActive) SortOption.SIMILARITY else SortOption.FILENAME_ASC,
                    )
                },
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
                            activeKeywordFallback = null
                            queryText = ""
                            activeVectorQuery = "Similar to ${target.filename}" to loadedIndex.vectorAt(idx)
                            filter = filter.copy(sortOption = SortOption.SIMILARITY, minSimilarity = 0.0f)
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
