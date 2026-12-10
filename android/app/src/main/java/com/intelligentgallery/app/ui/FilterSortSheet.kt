package com.intelligentgallery.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SortOption
import kotlin.math.roundToInt

private enum class FilterSheetPage { MAIN, ALL_CATEGORIES, ALL_COLORS }

private fun swatchColorFor(colorName: String): Color = when (colorName.lowercase()) {
    "red" -> Color(0xFFD32F2F)
    "pink" -> Color(0xFFE91E63)
    "orange" -> Color(0xFFEF6C00)
    "gold" -> Color(0xFFD4A017)
    "yellow" -> Color(0xFFFBC02D)
    "olive" -> Color(0xFF6B7B2C)
    "green" -> Color(0xFF2E7D32)
    "teal" -> Color(0xFF00796B)
    "cyan" -> Color(0xFF00ACC1)
    "blue" -> Color(0xFF1976D2)
    "navy" -> Color(0xFF1A237E)
    "purple" -> Color(0xFF7B1FA2)
    "brown" -> Color(0xFF6D4C41)
    "beige" -> Color(0xFFD7C4A3)
    "white" -> Color(0xFFF5F5F5)
    "gray" -> Color(0xFF757575)
    "black" -> Color(0xFF212121)
    else -> Color(0xFF607D8B)
}

private fun contentColorForSwatch(colorName: String): Color = when (colorName.lowercase()) {
    "yellow", "white", "beige", "gold", "cyan" -> Color(0xFF1A1A1A)
    else -> Color.White
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSortSheet(
    filter: FilterState,
    isSimilaritySearchActive: Boolean,
    maxTopK: Int,
    categories: List<String>,
    colors: List<String>,
    onFilterChange: (FilterState) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var page by remember { mutableStateOf(FilterSheetPage.MAIN) }

    val sortOptions = if (isSimilaritySearchActive) {
        SortOption.entries
    } else {
        SortOption.entries.filter { it != SortOption.SIMILARITY }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        when (page) {
            FilterSheetPage.ALL_CATEGORIES -> {
                AllMultiSelectPage(
                    title = "All Categories (${categories.size})",
                    items = categories,
                    selected = filter.categories,
                    isColorChips = false,
                    onToggle = { cat ->
                        val next = if (cat in filter.categories) filter.categories - cat else filter.categories + cat
                        onFilterChange(filter.copy(categories = next))
                    },
                    onClearSelection = { onFilterChange(filter.copy(categories = emptySet())) },
                    onBack = { page = FilterSheetPage.MAIN },
                )
            }
            FilterSheetPage.ALL_COLORS -> {
                AllMultiSelectPage(
                    title = "All Dominant Colors (${colors.size})",
                    items = colors,
                    selected = filter.dominantColors,
                    isColorChips = true,
                    onToggle = { col ->
                        val next = if (col in filter.dominantColors) filter.dominantColors - col else filter.dominantColors + col
                        onFilterChange(filter.copy(dominantColors = next))
                    },
                    onClearSelection = { onFilterChange(filter.copy(dominantColors = emptySet())) },
                    onBack = { page = FilterSheetPage.MAIN },
                )
            }
            FilterSheetPage.MAIN -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Filters & Sorting",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )

                    Text("Sort By", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sortOptions.forEach { option ->
                            FilterChip(
                                selected = filter.sortOption == option,
                                onClick = { onFilterChange(filter.copy(sortOption = option)) },
                                label = { Text(option.label) },
                            )
                        }
                    }

                    // Compact Categories preview (top 6 + any currently selected) + "See All" button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (filter.categories.isEmpty()) "Categories" else "Categories (${filter.categories.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        if (categories.size > 6) {
                            TextButton(onClick = { page = FilterSheetPage.ALL_CATEGORIES }) {
                                Text("All (${categories.size})")
                                Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    val previewCats = remember(categories, filter.categories) {
                        (filter.categories.filter { it in categories } + categories).distinct().take(6)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        previewCats.forEach { cat ->
                            val isSelected = cat in filter.categories
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val next = if (isSelected) filter.categories - cat else filter.categories + cat
                                    onFilterChange(filter.copy(categories = next))
                                },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                label = { Text(cat) },
                            )
                        }
                    }

                    // Compact Dominant Colors preview (actual color backgrounds!) + "See All" button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (filter.dominantColors.isEmpty()) "Dominant Color" else "Dominant Color (${filter.dominantColors.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        if (colors.size > 5) {
                            TextButton(onClick = { page = FilterSheetPage.ALL_COLORS }) {
                                Text("All (${colors.size})")
                                Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    val previewColors = remember(colors, filter.dominantColors) {
                        (filter.dominantColors.filter { it in colors } + colors).distinct().take(5)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        previewColors.forEach { col ->
                            ColoredFilterChip(
                                colorName = col,
                                selected = col in filter.dominantColors,
                                onClick = {
                                    val next = if (col in filter.dominantColors) filter.dominantColors - col else filter.dominantColors + col
                                    onFilterChange(filter.copy(dominantColors = next))
                                },
                            )
                        }
                    }

                    // Max Results (Top-K) always available
                    Column {
                        Text(
                            text = "Max Results (Top-K): ${filter.topK}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        val upper = maxTopK.coerceAtLeast(60)
                        Slider(
                            value = filter.topK.toFloat().coerceIn(5f, upper.toFloat()),
                            onValueChange = { onFilterChange(filter.copy(topK = it.roundToInt().coerceIn(5, upper))) },
                            valueRange = 5f..upper.toFloat(),
                        )
                    }

                    // Min Similarity Score only applies during active semantic / image similarity searches
                    if (isSimilaritySearchActive) {
                        Column {
                            Text(
                                text = "Min Similarity Score: ${"%.2f".format(filter.minSimilarity)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Slider(
                                value = filter.minSimilarity,
                                onValueChange = { onFilterChange(filter.copy(minSimilarity = it, relativeMargin = null)) },
                                valueRange = 0f..0.90f,
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp),
                    ) {
                        OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                            Text("Reset")
                        }
                        Button(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                            Text("Apply")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllMultiSelectPage(
    title: String,
    items: List<String>,
    selected: Set<String>,
    isColorChips: Boolean,
    onToggle: (String) -> Unit,
    onClearSelection: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Filters")
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (selected.isNotEmpty()) {
                TextButton(onClick = onClearSelection) { Text("Clear") }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            items.forEach { item ->
                val isSelected = item in selected
                if (isColorChips) {
                    ColoredFilterChip(
                        colorName = item,
                        selected = isSelected,
                        onClick = { onToggle(item) },
                    )
                } else {
                    FilterChip(
                        selected = isSelected,
                        onClick = { onToggle(item) },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                        label = { Text(item) },
                    )
                }
            }
        }

        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 20.dp),
        ) {
            Text("Done")
        }
    }
}

@Composable
private fun ColoredFilterChip(
    colorName: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = swatchColorFor(colorName)
    val fg = contentColorForSwatch(colorName)
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = if (selected) {
            { Icon(Icons.Outlined.Check, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
        label = {
            Text(
                text = colorName.replaceFirstChar { it.uppercase() },
                color = fg,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = bg.copy(alpha = 0.82f),
            selectedContainerColor = bg,
            labelColor = fg,
            selectedLabelColor = fg,
            iconColor = fg,
            selectedLeadingIconColor = fg,
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Black.copy(alpha = 0.2f),
        ),
    )
}
