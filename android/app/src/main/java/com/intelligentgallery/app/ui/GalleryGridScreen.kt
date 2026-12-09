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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.intelligentgallery.app.data.GalleryImage
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SearchResult
import com.intelligentgallery.app.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryGridScreen(
    allImages: List<GalleryImage>,
    results: List<SearchResult>,
    queryText: String,
    activeSearchLabel: String?,
    isNoMatch: Boolean,
    bestRawSimilarity: Float?,
    filter: FilterState,
    recentQueries: List<String>,
    onQueryTextChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onClearSearch: () -> Unit,
    onClearHistory: () -> Unit,
    onFilterChange: (FilterState) -> Unit,
    onResetFilters: () -> Unit,
    onImageClick: (String) -> Unit,
) {
    val categories = remember(allImages) { allImages.map { it.category }.distinct().sorted() }
    val colors = remember(allImages) { allImages.map { it.dominantColor }.distinct().sorted() }
    var showFilterSheet by remember { mutableStateOf(false) }

    val activeFilterCount = listOfNotNull(
        filter.category,
        filter.dominantColor,
    ).size

    Scaffold(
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
                            text = activeSearchLabel?.let { "$it • ${results.size} shown" }
                                ?: "${results.size} of ${allImages.size} photos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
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
            OutlinedTextField(
                value = queryText,
                onValueChange = onQueryTextChange,
                placeholder = { Text("Search English or فارسی…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (queryText.isNotEmpty() || activeSearchLabel != null) {
                        IconButton(onClick = onClearSearch) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(queryText) }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )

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
                                "Best similarity: ${"%.2f".format(it)} (below threshold ${"%.2f".format(filter.minSimilarity)}). Try lowering the minimum similarity or clearing filters."
                            } ?: "Try adjusting your query or clearing active category/color filters.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onResetFilters) {
                                Text("Reset Filters")
                            }
                            if (activeSearchLabel != null || queryText.isNotEmpty()) {
                                TextButton(onClick = onClearSearch) {
                                    Text("Show All")
                                }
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
            categories = categories,
            colors = colors,
            onFilterChange = onFilterChange,
            onReset = onResetFilters,
            onDismiss = { showFilterSheet = false },
        )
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
                model = image.assetUri,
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
                            text = image.category,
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
