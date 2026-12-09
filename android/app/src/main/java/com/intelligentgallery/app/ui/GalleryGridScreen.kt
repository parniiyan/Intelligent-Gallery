package com.intelligentgallery.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SearchResult
import com.intelligentgallery.app.ml.DeviceDiagnostics
import com.intelligentgallery.app.ml.DownloadProgress
import com.intelligentgallery.app.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryGridScreen(
    allImages: List<GalleryImage>,
    results: List<SearchResult>,
    queryText: String,
    activeSearchLabel: String?,
    activeQueryImageModel: Any?,
    lastLatencyMs: Long?,
    isSimilaritySearchActive: Boolean,
    isSearching: Boolean,
    isNoMatch: Boolean,
    bestRawSimilarity: Float?,
    filter: FilterState,
    recentQueries: List<String>,
    isModelInstalled: Boolean,
    downloadProgress: DownloadProgress?,
    downloadError: String?,
    diagnostics: DeviceDiagnostics,
    onStartModelDownload: () -> Unit,
    onPickImageSearch: () -> Unit,
    onAddPhotoClick: () -> Unit,
    onQueryTextChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onClearSearch: () -> Unit,
    onShowClosestAnyway: () -> Unit,
    onClearHistory: () -> Unit,
    onFilterChange: (FilterState) -> Unit,
    onResetFilters: () -> Unit,
    onImageClick: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val categories = remember(allImages) { allImages.flatMap { it.allCategories }.distinct().sorted() }
    val colors = remember(allImages) { allImages.map { it.dominantColor }.distinct().sorted() }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var bannerDismissed by remember { mutableStateOf(false) }

    val activeFilterCount = listOfNotNull(filter.category, filter.dominantColor).size

    Scaffold(
        floatingActionButton = {
            if (isModelInstalled) {
                FloatingActionButton(onClick = onAddPhotoClick) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add Photo to Gallery")
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Intelligent Gallery",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = activeSearchLabel?.let { label ->
                                val lat = lastLatencyMs?.let { " • ${it}ms" } ?: ""
                                "$label • ${results.size} shown$lat"
                            } ?: "${results.size} of ${allImages.size} photos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    if (!isModelInstalled && bannerDismissed) {
                        IconButton(onClick = { bannerDismissed = false }) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = "Download Offline AI Models")
                        }
                    }
                    IconButton(onClick = { showDiagnostics = true }) {
                        Icon(Icons.Outlined.Info, contentDescription = "Device Benchmarks & Model Info")
                    }
                    IconButton(onClick = { showFilterSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (activeFilterCount > 0) {
                                    Badge { Text("$activeFilterCount") }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "Filters & Sorting")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!isModelInstalled && !bannerDismissed) {
                ModelSetupBanner(
                    progress = downloadProgress,
                    error = downloadError,
                    onDownloadClick = onStartModelDownload,
                    onDismiss = { bannerDismissed = true },
                )
            }

            OutlinedTextField(
                value = queryText,
                onValueChange = onQueryTextChange,
                placeholder = {
                    Text(
                        if (isModelInstalled) {
                            "Search English / فارسی or pick image…"
                        } else {
                            "Keyword search (or download AI for EN/FA semantic)…"
                        },
                    )
                },
                singleLine = true,
                leadingIcon = {
                    if (isSearching) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    }
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (queryText.isNotEmpty() || activeSearchLabel != null) {
                            IconButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    onClearSearch()
                                },
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onPickImageSearch()
                            },
                            enabled = isModelInstalled && !isSearching,
                        ) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = "Search by Image",
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onSubmitQuery(queryText)
                    },
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )

            if (activeQueryImageModel != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                    ) {
                        AsyncImage(
                            model = activeQueryImageModel,
                            contentDescription = "Selected query image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeSearchLabel ?: "Image Search",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Showing visually & semantically similar gallery photos",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onClearSearch) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear image query")
                        }
                    }
                }
            }

            if (recentQueries.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp),
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(recentQueries) { recent ->
                            AssistChip(
                                onClick = {
                                    focusManager.clearFocus()
                                    onQueryTextChange(recent)
                                    onSubmitQuery(recent)
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(recent, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    IconButton(onClick = onClearHistory) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Clear search history",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else if (isModelInstalled && activeSearchLabel == null) {
                val starterQueries = remember { listOf("mountain lake", "فرش", "فنجان قهوه", "سگ", "city skyline") }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(starterQueries) { sample ->
                        AssistChip(
                            onClick = {
                                focusManager.clearFocus()
                                onQueryTextChange(sample)
                                onSubmitQuery(sample)
                            },
                            label = { Text(sample) },
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = filter.category == null,
                        onClick = { onFilterChange(filter.copy(category = null)) },
                        label = { Text("All") },
                    )
                }
                items(categories) { category ->
                    FilterChip(
                        selected = filter.category == category,
                        onClick = {
                            onFilterChange(
                                filter.copy(category = if (filter.category == category) null else category),
                            )
                        },
                        label = { Text(category.replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            if (isNoMatch || results.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "No matching images found",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = bestRawSimilarity?.let {
                                "Best similarity: ${"%.2f".format(it)} (below threshold ${"%.2f".format(filter.minSimilarity)})."
                            } ?: "Try adjusting your query or clearing active category/color filters.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (bestRawSimilarity != null && isSimilaritySearchActive) {
                                Button(onClick = onShowClosestAnyway) {
                                    Text("Show Closest")
                                }
                            }
                            OutlinedButton(onClick = onResetFilters) {
                                Text("Reset Filters")
                            }
                        }
                        if (activeSearchLabel != null || queryText.isNotEmpty()) {
                            TextButton(onClick = onClearSearch) {
                                Text("Show All Photos")
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(results, key = { it.image.id }) { item ->
                        GalleryThumbnailCard(result = item, onClick = { onImageClick(item.image.id) })
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        FilterSortSheet(
            filter = filter,
            isSimilaritySearchActive = isSimilaritySearchActive,
            maxTopK = maxOf(60, allImages.size),
            categories = categories,
            colors = colors,
            onFilterChange = onFilterChange,
            onReset = onResetFilters,
            onDismiss = { showFilterSheet = false },
        )
    }

    if (showDiagnostics) {
        AlertDialog(
            onDismissRequest = { showDiagnostics = false },
            title = { Text("On-Device Model & Benchmarks") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Model Bundle: v${diagnostics.modelVersion}")
                    Text("Model Storage: ${"%.2f".format(diagnostics.modelStorageMb)} MB")
                    diagnostics.downloadTimeSec?.let { Text("Download Time: ${"%.1f".format(it)} s") }
                    diagnostics.textModelLoadMs?.let { Text("Text Model Load: $it ms") }
                    diagnostics.coldTextLatencyMs?.let { Text("Cold Text Inference: $it ms") }
                    diagnostics.lastTextLatencyMs?.let { Text("Last Text Inference: $it ms") }
                    diagnostics.visionModelLoadMs?.let { Text("Vision Model Load: $it ms") }
                    diagnostics.coldVisionLatencyMs?.let { Text("Cold Vision Inference: $it ms") }
                    diagnostics.lastVisionLatencyMs?.let { Text("Last Vision Inference: $it ms") }
                    diagnostics.lastEndToEndMs?.let { Text("Last End-to-End Search: $it ms") }
                    Text("Heap Usage: ${"%.1f".format(diagnostics.nativeHeapMb)} MB")
                    Text(
                        text = "Note: CLIP raw cosine similarity exhibits a modality gap (text–image matches typically 0.24–0.38; image–image 0.58–0.95).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnostics = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun ModelSetupBanner(
    progress: DownloadProgress?,
    error: String?,
    onDownloadClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Optional: Offline Multilingual AI (214.75 MB)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (progress == null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss setup banner", modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (progress != null) {
                Text(
                    text = "${progress.statusText} (${"%.1f".format(progress.downloadedBytes / 1_048_576.0)} / ${"%.1f".format(progress.totalBytes / 1_048_576.0)} MB)",
                    style = MaterialTheme.typography.bodySmall,
                )
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    text = error ?: "Browsing, filters, keyword search & Find Similar already work offline. Download models to unlock Persian/English semantic & external image search.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onDownloadClick, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (error != null) "Retry Model Download" else "Download Offline Models (214.75 MB)",
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryThumbnailCard(
    result: SearchResult,
    onClick: () -> Unit,
) {
    val image = result.image
    Card(
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = image.imageModel,
                contentDescription = image.caption.ifBlank { image.filename },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            result.similarity?.let { sim ->
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "Similarity: ${"%.2f".format(sim)}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(image.dominantColorHex)),
                    )
                    Surface(
                        color = Color.White.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = image.allCategories.joinToString(" · "),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
