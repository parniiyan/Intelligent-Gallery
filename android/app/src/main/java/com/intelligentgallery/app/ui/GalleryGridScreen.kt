package com.intelligentgallery.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.data.ThresholdSettings
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SearchResult
import com.intelligentgallery.app.ml.DeviceDiagnostics
import com.intelligentgallery.app.ml.DownloadProgress
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    bannerDismissed: Boolean,
    downloadProgress: DownloadProgress?,
    downloadError: String?,
    diagnostics: DeviceDiagnostics,
    thresholds: ThresholdSettings,
    onThresholdsChange: (ThresholdSettings) -> Unit,
    onResetThresholds: () -> Unit,
    onDismissBanner: () -> Unit,
    onShowBanner: () -> Unit,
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
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    // Rank dynamic categories & colors by frequency so the compact preview shows the most useful ones first
    val categories = remember(allImages) {
        allImages.flatMap { it.allCategories }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
    }
    val colors = remember(allImages) {
        allImages.map { it.dominantColor }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
    }

    var showFilterSheet by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showSimilarityInfo by remember { mutableStateOf(false) }
    var showThresholdsDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var isSearchFocused by remember { mutableStateOf(false) }

    val activeFilterCount = filter.categories.size + filter.dominantColors.size
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 2 }
    }

    // Intercept system Back button so it clears search/filters instead of closing the app
    val canHandleBack = isSearchFocused || activeSearchLabel != null || queryText.isNotEmpty() || activeFilterCount > 0
    BackHandler(enabled = canHandleBack) {
        when {
            isSearchFocused -> focusManager.clearFocus()
            activeSearchLabel != null || queryText.isNotEmpty() -> onClearSearch()
            activeFilterCount > 0 -> onResetFilters()
        }
    }

    val filteredHistory = remember(recentQueries, queryText) {
        val q = queryText.trim()
        val list = if (q.isEmpty()) recentQueries else recentQueries.filter { it.contains(q, ignoreCase = true) }
        list.take(5)
    }

    Scaffold(
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(
                    visible = showScrollToTop,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Scroll to top")
                    }
                }
                if (isModelInstalled) {
                    FloatingActionButton(
                        onClick = {
                            focusManager.clearFocus()
                            onAddPhotoClick()
                        },
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Photo to Gallery")
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            // Single sleek pill search bar — primary focus of the screen
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                    ) {
                        if (queryText.isEmpty()) {
                            Text(
                                text = if (isModelInstalled) "Search photos (EN / فارسی)…" else "Search photos…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = queryText,
                            onValueChange = onQueryTextChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    focusManager.clearFocus()
                                    onSubmitQuery(queryText)
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isSearchFocused = it.isFocused },
                        )
                    }

                    if (queryText.isNotEmpty() || activeSearchLabel != null) {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onClearSearch()
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search", modifier = Modifier.size(20.dp))
                        }
                    }

                    if (isModelInstalled) {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                onPickImageSearch()
                            },
                            enabled = !isSearching,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Outlined.AddPhotoAlternate,
                                contentDescription = "Search by Image",
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            showFilterSheet = true
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        BadgedBox(
                            badge = {
                                if (activeFilterCount > 0) {
                                    Badge { Text("$activeFilterCount") }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Tune, contentDescription = "Filters & Sorting", modifier = Modifier.size(21.dp))
                        }
                    }

                    Box {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                showOverflowMenu = true
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options", modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            if (!isModelInstalled) {
                                DropdownMenuItem(
                                    text = { Text("Download Offline AI (214.75 MB)") },
                                    leadingIcon = { Icon(Icons.Outlined.CloudDownload, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onShowBanner()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Search Thresholds") },
                                leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showThresholdsDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("About Similarity Scores") },
                                leadingIcon = { Icon(Icons.Outlined.HelpOutline, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showSimilarityInfo = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Device Benchmarks & Info") },
                                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showDiagnostics = true
                                },
                            )
                        }
                    }
                }
            }

            // Content area wrapped in Box so the Search History dropdown floats OVER the grid without shifting photos
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Optional, dismissible Offline AI setup banner (hoisted state so it stays dismissed!)
                    if (!isModelInstalled && !bannerDismissed) {
                        ModelSetupBanner(
                            progress = downloadProgress,
                            error = downloadError,
                            onDownloadClick = onStartModelDownload,
                            onDismiss = onDismissBanner,
                        )
                    }

                    // Selected query image preview (shown only during Image-to-Image / Find Similar search)
                    if (activeQueryImageModel != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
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
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeSearchLabel ?: "Image Search",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${results.size} similar photos${lastLatencyMs?.let { " • ${it}ms" } ?: ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = onClearSearch, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear image search", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    // Active search/filter summary pills (only shown when actively searching or filtering)
                    val hasActiveStrip = (activeSearchLabel != null && activeQueryImageModel == null) || activeFilterCount > 0
                    if (hasActiveStrip) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (activeSearchLabel != null && activeQueryImageModel == null) {
                                item {
                                    val lat = lastLatencyMs?.let { " • ${it}ms" } ?: ""
                                    Text(
                                        text = "${results.size} results$lat",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(end = 4.dp),
                                    )
                                }
                            }
                            items(filter.categories.toList()) { cat ->
                                InputChip(
                                    selected = true,
                                    onClick = { onFilterChange(filter.copy(categories = filter.categories - cat)) },
                                    label = { Text(cat) },
                                    trailingIcon = {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove $cat", modifier = Modifier.size(16.dp))
                                    },
                                )
                            }
                            items(filter.dominantColors.toList()) { col ->
                                InputChip(
                                    selected = true,
                                    onClick = { onFilterChange(filter.copy(dominantColors = filter.dominantColors - col)) },
                                    label = { Text(col.replaceFirstChar { it.uppercase() }) },
                                    trailingIcon = {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove $col", modifier = Modifier.size(16.dp))
                                    },
                                )
                            }
                        }
                    }

                    // Main photo grid + Right-side interactive fast-scrollbar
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
                                    text = "No matching photos found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = bestRawSimilarity?.let {
                                        "Best similarity: ${"%.2f".format(it)} (below threshold ${"%.2f".format(filter.minSimilarity)})."
                                    } ?: "Try adjusting your query or clearing active filters.",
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
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 114.dp),
                                contentPadding = PaddingValues(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 88.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(results, key = { it.image.id }) { item ->
                                    GalleryThumbnailTile(
                                        result = item,
                                        onClick = {
                                            focusManager.clearFocus()
                                            onImageClick(item.image.id)
                                        },
                                    )
                                }
                            }

                            // Interactive right-side draggable fast-scrollbar
                            if (results.size > 9) {
                                DraggableFastScrollbar(
                                    totalItems = results.size,
                                    firstVisibleIndex = gridState.firstVisibleItemIndex,
                                    onScrubToIndex = { targetIdx ->
                                        scope.launch { gridState.scrollToItem(targetIdx) }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxHeight()
                                        .padding(top = 6.dp, bottom = 84.dp, end = 2.dp),
                                )
                            }
                        }
                    }
                }

                // Floating Recent Searches dropdown (max 5 items) — overlays cleanly without pushing photos down
                if (isSearchFocused && filteredHistory.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .zIndex(10f),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 2.dp),
                            ) {
                                Text(
                                    text = "Recent (last ${filteredHistory.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = onClearHistory) {
                                    Text("Clear", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            filteredHistory.forEachIndexed { idx, recent ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            focusManager.clearFocus()
                                            onQueryTextChange(recent)
                                            onSubmitQuery(recent)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = recent,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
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

    if (showThresholdsDialog) {
        AlertDialog(
            onDismissRequest = { showThresholdsDialog = false },
            title = { Text("Search & Tagging Thresholds") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Text(
                            text = "Text Search Threshold: ${"%.2f".format(thresholds.textSearchThreshold)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "English & Persian searches (lower = more results, higher = stricter).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = thresholds.textSearchThreshold,
                            onValueChange = { onThresholdsChange(thresholds.copy(textSearchThreshold = it)) },
                            valueRange = ThresholdSettings.TEXT_MIN..ThresholdSettings.TEXT_MAX,
                        )
                    }
                    Column {
                        Text(
                            text = "Image Similarity Threshold: ${"%.2f".format(thresholds.imageSearchThreshold)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Image-to-Image search & Find Similar photos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = thresholds.imageSearchThreshold,
                            onValueChange = { onThresholdsChange(thresholds.copy(imageSearchThreshold = it)) },
                            valueRange = ThresholdSettings.IMAGE_MIN..ThresholdSettings.IMAGE_MAX,
                        )
                    }
                    Column {
                        Text(
                            text = "Auto-Tag Sensitivity: ${"%.2f".format(thresholds.autoTagThreshold)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Automatic categories & captions when adding new photos (+).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = thresholds.autoTagThreshold,
                            onValueChange = { onThresholdsChange(thresholds.copy(autoTagThreshold = it)) },
                            valueRange = ThresholdSettings.AUTO_TAG_MIN..ThresholdSettings.AUTO_TAG_MAX,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onResetThresholds) { Text("Reset Defaults") }
            },
            confirmButton = {
                TextButton(onClick = { showThresholdsDialog = false }) { Text("Done") }
            },
        )
    }

    if (showSimilarityInfo) {
        AlertDialog(
            onDismissRequest = { showSimilarityInfo = false },
            title = { Text("What Do Similarity Scores Mean?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "The numbers shown on search results (e.g., 0.29 or 0.78) are raw cosine similarity scores — NOT percentages of confidence.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "• Text-to-Image Search (English & Persian): Strong matches typically score between 0.24 and 0.40 because text and images occupy separate cones in CLIP's embedding space (the CLIP Modality Gap). Unrelated photos usually score below 0.22.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "• Image-to-Image / Find Similar: Comparing two photos lives in the same visual cone, so strong visual matches typically score between 0.58 and 0.95 (1.00 = identical image).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "• Dual-Index Fusion: Text searches combine visual similarity with a gentle cross-lingual caption boost for stronger English and Persian accuracy.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSimilarityInfo = false }) { Text("Got it") }
            },
        )
    }

    if (showDiagnostics) {
        AlertDialog(
            onDismissRequest = { showDiagnostics = false },
            title = { Text("PixelMind — Benchmarks") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Developed by Parniyan Arif",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
                }
            },
            confirmButton = {
                TextButton(onClick = { showDiagnostics = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun DraggableFastScrollbar(
    totalItems: Int,
    firstVisibleIndex: Int,
    onScrubToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val thumbHeightDp = 52.dp

    BoxWithConstraints(
        modifier = modifier
            .width(20.dp)
            .pointerInput(totalItems) {
                detectTapGestures { offset ->
                    val frac = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onScrubToIndex((frac * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1))
                }
            }
            .pointerInput(totalItems) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onScrubToIndex((frac * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1))
                }
            },
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val usablePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val fraction = if (totalItems > 1) {
            (firstVisibleIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val offsetY = (fraction * usablePx).roundToInt()

        // Subtle vertical track
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(3.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
        )

        // Draggable thumb handle
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, offsetY) }
                .width(8.dp)
                .height(thumbHeightDp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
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
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Offline Multilingual AI (214.75 MB)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (progress == null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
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
                    text = error ?: "Optional one-time download for offline Persian/English semantic & image search.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onDownloadClick, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (error != null) "Retry Download" else "Download Models",
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryThumbnailTile(
    result: SearchResult,
    onClick: () -> Unit,
) {
    val image = result.image
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = image.imageModel,
            contentDescription = image.caption.ifBlank { image.filename },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        result.similarity?.let { sim ->
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp),
            ) {
                Text(
                    text = "${"%.2f".format(sim)}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    }
}
