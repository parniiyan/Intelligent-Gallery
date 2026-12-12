package com.intelligentgallery.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Debug
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.data.GalleryRepository
import com.intelligentgallery.app.data.SearchHistoryRepository
import com.intelligentgallery.app.data.SharedPrefsHistoryStorage
import com.intelligentgallery.app.data.ThresholdPreferences
import com.intelligentgallery.app.data.ThresholdSettings
import com.intelligentgallery.app.data.UserGalleryRepository
import com.intelligentgallery.app.domain.ConceptTagger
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
import com.intelligentgallery.app.ml.OnnxVisionEncoder
import com.intelligentgallery.app.ml.QueryPromptFormatter
import com.intelligentgallery.app.ui.GalleryGridScreen
import com.intelligentgallery.app.ui.ImageDetailScreen
import com.intelligentgallery.app.ui.theme.IntelligentGalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class VectorSearchMode { TEXT_DUAL, IMAGE_VISUAL }

private data class ActiveVectorQuery(
    val label: String,
    val vector: FloatArray,
    val mode: VectorSearchMode,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = GalleryRepository(applicationContext)
        val userGalleryRepository = UserGalleryRepository(File(filesDir, "user_gallery"))
        val historyRepository = SearchHistoryRepository(SharedPrefsHistoryStorage(applicationContext))
        val thresholdPreferences = ThresholdPreferences(applicationContext)
        val downloadManager = ModelDownloadManager(File(filesDir, "models"))
        val manifest = ModelDownloadManager.loadManifestFromAssets(applicationContext)

        setContent {
            IntelligentGalleryTheme {
                IntelligentGalleryApp(
                    repository = repository,
                    userGalleryRepository = userGalleryRepository,
                    historyRepository = historyRepository,
                    thresholdPreferences = thresholdPreferences,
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

private fun decodeSoftwareBitmap(context: Context, uri: Uri): Bitmap {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IllegalStateException("Unable to decode selected image")
    }
}

@Composable
private fun IntelligentGalleryApp(
    repository: GalleryRepository,
    userGalleryRepository: UserGalleryRepository,
    historyRepository: SearchHistoryRepository,
    thresholdPreferences: ThresholdPreferences,
    downloadManager: ModelDownloadManager,
    manifest: ModelManifest,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseImages by remember { mutableStateOf<List<GalleryImage>?>(null) }
    var baseImageIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var baseCaptionIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var conceptTagger by remember { mutableStateOf<ConceptTagger?>(null) }

    var images by remember { mutableStateOf<List<GalleryImage>?>(null) }
    var embeddingIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var captionIndex by remember { mutableStateOf<EmbeddingIndex?>(null) }
    var recentQueries by remember { mutableStateOf(historyRepository.getRecentQueries()) }

    var activeModelDir by remember { mutableStateOf(downloadManager.activeBundleDir(manifest)) }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    var textEncoder by remember { mutableStateOf<OnnxTextEncoder?>(null) }
    var visionEncoder by remember { mutableStateOf<OnnxVisionEncoder?>(null) }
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
    var activeVectorQuery by remember { mutableStateOf<ActiveVectorQuery?>(null) }
    var activeQueryImageModel by remember { mutableStateOf<Any?>(null) }
    var activeKeywordFallback by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    var thresholds by remember { mutableStateOf(thresholdPreferences.load()) }
    var filter by remember { mutableStateOf(FilterState(sortOption = SortOption.RECENTLY_ADDED, topK = 100)) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val bundledImgs = repository.loadImages()
            val bundledImgIdx = repository.loadEmbeddingIndex()
            val bundledCapIdx = repository.loadCaptionIndex()
            val tagger = repository.loadConceptTagger()
            val userLoaded = userGalleryRepository.loadAllWithCaptions()
            baseImages = bundledImgs
            baseImageIndex = bundledImgIdx
            baseCaptionIndex = bundledCapIdx
            conceptTagger = tagger
            images = bundledImgs + userLoaded.images
            embeddingIndex = bundledImgIdx.append(userLoaded.imageVectors)
            captionIndex = bundledCapIdx.append(userLoaded.captionVectors)
        }
    }

    LaunchedEffect(activeModelDir) {
        val dir = activeModelDir ?: return@LaunchedEffect
        textEncoder?.close()
        visionEncoder?.close()
        textEncoder = OnnxTextEncoder(dir)
        visionEncoder = OnnxVisionEncoder(dir)
    }

    DisposableEffect(Unit) {
        onDispose {
            textEncoder?.close()
            visionEncoder?.close()
        }
    }

    val addPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val vEncoder = visionEncoder ?: return@rememberLauncherForActivityResult
        val tEncoder = textEncoder
        val tagger = conceptTagger ?: return@rememberLauncherForActivityResult
        val bImgs = baseImages ?: return@rememberLauncherForActivityResult
        val bImgIdx = baseImageIndex ?: return@rememberLauncherForActivityResult
        val bCapIdx = baseCaptionIndex ?: return@rememberLauncherForActivityResult

        isSearching = true
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val bmp = decodeSoftwareBitmap(context, uri)
                    try {
                        val (imgVec, encodeMs) = vEncoder.encode(bmp)
                        // Open-vocabulary zero-shot dynamic multi-category + composed caption
                        val autoTag = tagger.tagPhoto(imgVec, themeThreshold = thresholds.autoTagThreshold)
                        val capVec = tEncoder?.let { runCatching { it.encode(autoTag.caption).first }.getOrNull() }
                        userGalleryRepository.saveUserBitmapAndEntry(
                            bitmap = bmp,
                            categories = autoTag.categories,
                            caption = autoTag.caption,
                            embedding = imgVec,
                            captionEmbedding = capVec,
                        )
                        val userLoaded = userGalleryRepository.loadAllWithCaptions()
                        Triple(
                            bImgs + userLoaded.images,
                            bImgIdx.append(userLoaded.imageVectors) to bCapIdx.append(userLoaded.captionVectors),
                            encodeMs,
                        )
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            isSearching = false
            result.onSuccess { (newImgs, newIndices, encodeMs) ->
                images = newImgs
                embeddingIndex = newIndices.first
                captionIndex = newIndices.second
                filter = filter.copy(topK = maxOf(filter.topK, newImgs.size))
                diagnostics = diagnostics.copy(
                    visionModelLoadMs = vEncoder.loadTimeMs,
                    coldVisionLatencyMs = diagnostics.coldVisionLatencyMs ?: encodeMs,
                    lastVisionLatencyMs = encodeMs,
                    nativeHeapMb = currentHeapMb(),
                )
            }.onFailure { err ->
                downloadError = "Failed to add photo: ${err.message}"
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val encoder = visionEncoder ?: return@rememberLauncherForActivityResult
        isSearching = true
        scope.launch {
            val t0 = System.nanoTime()
            val encodedResult = runCatching {
                withContext(Dispatchers.Default) {
                    val bmp = decodeSoftwareBitmap(context, uri)
                    try {
                        encoder.encode(bmp)
                    } finally {
                        bmp.recycle()
                    }
                }
            }
            isSearching = false
            encodedResult.onSuccess { (vec, encodeMs) ->
                val e2eMs = (System.nanoTime() - t0) / 1_000_000L
                activeKeywordFallback = null
                queryText = ""
                activeQueryImageModel = uri
                activeVectorQuery = ActiveVectorQuery("Image Search", vec, VectorSearchMode.IMAGE_VISUAL)
                filter = filter.copy(
                    sortOption = SortOption.SIMILARITY,
                    minSimilarity = thresholds.imageSearchThreshold,
                    relativeMargin = null,
                    topK = filter.topK.coerceAtMost(20),
                )
                diagnostics = diagnostics.copy(
                    visionModelLoadMs = encoder.loadTimeMs,
                    coldVisionLatencyMs = diagnostics.coldVisionLatencyMs ?: encodeMs,
                    lastVisionLatencyMs = encodeMs,
                    lastEndToEndMs = e2eMs,
                    nativeHeapMb = currentHeapMb(),
                )
            }.onFailure { err ->
                downloadError = "Image search error: ${err.message}"
            }
        }
    }

    val loadedImages = images
    val loadedImgIndex = embeddingIndex
    val loadedCapIndex = captionIndex
    if (loadedImages == null || loadedImgIndex == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isSimilaritySearchActive = activeVectorQuery != null

    val searchOutput: SearchOutput = remember(
        loadedImages,
        loadedImgIndex,
        loadedCapIndex,
        activeVectorQuery,
        activeKeywordFallback,
        filter,
    ) {
        val vecQuery = activeVectorQuery
        when {
            vecQuery != null && vecQuery.mode == VectorSearchMode.TEXT_DUAL -> {
                SearchEngine.searchByDualVector(
                    queryVector = vecQuery.vector,
                    images = loadedImages,
                    imageIndex = loadedImgIndex,
                    captionIndex = loadedCapIndex,
                    filter = filter,
                )
            }
            vecQuery != null -> {
                SearchEngine.searchByVector(
                    queryVector = vecQuery.vector,
                    images = loadedImages,
                    index = loadedImgIndex,
                    filter = filter,
                )
            }
            !activeKeywordFallback.isNullOrBlank() -> {
                val q = activeKeywordFallback!!.trim().lowercase()
                val matched = loadedImages.filter { img ->
                    img.caption.lowercase().contains(q) ||
                        img.allCategories.any { it.lowercase().contains(q) } ||
                        img.dominantColor.lowercase().contains(q) ||
                        img.filename.lowercase().contains(q)
                }.map { SearchResult(it, similarity = null) }
                val filtered = SearchEngine.filterAndSort(matched, filter).take(filter.topK)
                SearchOutput(results = filtered, bestRawSimilarity = null, isNoMatch = filtered.isEmpty())
            }
            else -> {
                val base = loadedImages.map { SearchResult(it, similarity = null) }
                val filtered = SearchEngine.filterAndSort(base, filter).take(filter.topK)
                SearchOutput(results = filtered, bestRawSimilarity = null, isNoMatch = filtered.isEmpty())
            }
        }
    }

    val activeLabel = activeVectorQuery?.label ?: activeKeywordFallback?.let { "Keyword: \"$it\"" }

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
                val formatted = QueryPromptFormatter.format(trimmed, baseThreshold = thresholds.textSearchThreshold)
                val isCustomTextThreshold = kotlin.math.abs(
                    thresholds.textSearchThreshold - ThresholdSettings.DEFAULT_TEXT_THRESHOLD,
                ) > 0.005f
                scope.launch {
                    val t0 = System.nanoTime()
                    val encodedResult = runCatching {
                        withContext(Dispatchers.Default) { encoder.encodeEnsemble(formatted.prompts) }
                    }
                    isSearching = false
                    encodedResult.onSuccess { (vec, encodeMs) ->
                        val e2eMs = (System.nanoTime() - t0) / 1_000_000L
                        activeKeywordFallback = null
                        activeQueryImageModel = null
                        activeVectorQuery = ActiveVectorQuery("Semantic: \"$trimmed\"", vec, VectorSearchMode.TEXT_DUAL)
                        filter = filter.copy(
                            sortOption = SortOption.SIMILARITY,
                            minSimilarity = formatted.defaultThreshold,
                            relativeMargin = if (isCustomTextThreshold) null else formatted.relativeMargin,
                            topK = filter.topK.coerceAtMost(20),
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
                activeQueryImageModel = activeQueryImageModel,
                lastLatencyMs = if (isSimilaritySearchActive) diagnostics.lastEndToEndMs else null,
                isSimilaritySearchActive = isSimilaritySearchActive,
                isSearching = isSearching,
                isNoMatch = searchOutput.isNoMatch,
                bestRawSimilarity = searchOutput.bestRawSimilarity,
                filter = filter,
                recentQueries = recentQueries,
                isModelInstalled = activeModelDir != null,
                bannerDismissed = bannerDismissed,
                downloadProgress = downloadProgress,
                downloadError = downloadError,
                diagnostics = diagnostics,
                thresholds = thresholds,
                onThresholdsChange = { updated ->
                    val safe = updated.clamped()
                    thresholds = safe
                    thresholdPreferences.save(safe)
                    // Immediately reflect threshold changes on any active search
                    when (activeVectorQuery?.mode) {
                        VectorSearchMode.TEXT_DUAL -> {
                            filter = filter.copy(
                                minSimilarity = safe.textSearchThreshold,
                                relativeMargin = null,
                            )
                        }
                        VectorSearchMode.IMAGE_VISUAL -> {
                            filter = filter.copy(
                                minSimilarity = safe.imageSearchThreshold,
                                relativeMargin = null,
                            )
                        }
                        null -> Unit
                    }
                },
                onResetThresholds = {
                    val defaults = thresholdPreferences.reset()
                    thresholds = defaults
                    when (activeVectorQuery?.mode) {
                        VectorSearchMode.TEXT_DUAL -> {
                            filter = filter.copy(
                                minSimilarity = defaults.textSearchThreshold,
                                relativeMargin = QueryPromptFormatter.MULTI_WORD_RELATIVE_MARGIN,
                            )
                        }
                        VectorSearchMode.IMAGE_VISUAL -> {
                            filter = filter.copy(
                                minSimilarity = defaults.imageSearchThreshold,
                                relativeMargin = null,
                            )
                        }
                        null -> Unit
                    }
                },
                onDismissBanner = { bannerDismissed = true },
                onShowBanner = { bannerDismissed = false },
                onStartModelDownload = startDownload,
                onPickImageSearch = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onAddPhotoClick = {
                    addPhotoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onQueryTextChange = { queryText = it },
                onSubmitQuery = runTextSearch,
                onClearSearch = {
                    queryText = ""
                    activeVectorQuery = null
                    activeQueryImageModel = null
                    activeKeywordFallback = null
                    filter = filter.copy(
                        sortOption = if (filter.sortOption == SortOption.SIMILARITY) SortOption.RECENTLY_ADDED else filter.sortOption,
                        topK = maxOf(100, loadedImages.size),
                    )
                },
                onShowClosestAnyway = {
                    filter = filter.copy(minSimilarity = 0f, relativeMargin = null, topK = 10)
                },
                onClearHistory = {
                    historyRepository.clear()
                    recentQueries = emptyList()
                },
                onFilterChange = { filter = it },
                onResetFilters = {
                    filter = FilterState(
                        sortOption = if (isSimilaritySearchActive) SortOption.SIMILARITY else SortOption.RECENTLY_ADDED,
                        topK = if (isSimilaritySearchActive) 20 else maxOf(100, loadedImages.size),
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
                            activeQueryImageModel = target.imageModel
                            activeVectorQuery = ActiveVectorQuery(
                                "Similar to ${target.filename}",
                                loadedImgIndex.vectorAt(idx),
                                VectorSearchMode.IMAGE_VISUAL,
                            )
                            filter = filter.copy(
                                sortOption = SortOption.SIMILARITY,
                                minSimilarity = thresholds.imageSearchThreshold,
                                relativeMargin = null,
                                topK = 15,
                            )
                            navController.popBackStack()
                        }
                    },
                    onRemoveUserPhoto = { target ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                userGalleryRepository.removeEntry(target.id)
                                val userLoaded = userGalleryRepository.loadAllWithCaptions()
                                val bImgs = baseImages ?: return@withContext
                                val bImgIdx = baseImageIndex ?: return@withContext
                                val bCapIdx = baseCaptionIndex ?: return@withContext
                                images = bImgs + userLoaded.images
                                embeddingIndex = bImgIdx.append(userLoaded.imageVectors)
                                captionIndex = bCapIdx.append(userLoaded.captionVectors)
                            }
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
