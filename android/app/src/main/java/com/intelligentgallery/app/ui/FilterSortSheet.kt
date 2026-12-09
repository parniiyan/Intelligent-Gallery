package com.intelligentgallery.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.intelligentgallery.app.domain.FilterState
import com.intelligentgallery.app.domain.SortOption
import kotlin.math.roundToInt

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
    val sortOptions = if (isSimilaritySearchActive) {
        SortOption.entries
    } else {
        SortOption.entries.filter { it != SortOption.SIMILARITY }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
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

            Text("Category", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = filter.category == null,
                    onClick = { onFilterChange(filter.copy(category = null)) },
                    label = { Text("All") },
                )
                categories.forEach { cat ->
                    FilterChip(
                        selected = filter.category == cat,
                        onClick = {
                            onFilterChange(filter.copy(category = if (filter.category == cat) null else cat))
                        },
                        label = { Text(cat.replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            Text("Dominant Color", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = filter.dominantColor == null,
                    onClick = { onFilterChange(filter.copy(dominantColor = null)) },
                    label = { Text("Any") },
                )
                colors.forEach { col ->
                    FilterChip(
                        selected = filter.dominantColor == col,
                        onClick = {
                            onFilterChange(
                                filter.copy(dominantColor = if (filter.dominantColor == col) null else col),
                            )
                        },
                        label = { Text(col.replaceFirstChar { it.uppercase() }) },
                    )
                }
            }

            // Always available so users can configure displayed result count (Top-K)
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
                    Text(
                        text = "Raw CLIP cosine (not %). Text–image matches typically score 0.24–0.38; image–image matches score 0.58–0.95.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = filter.minSimilarity,
                        onValueChange = { onFilterChange(filter.copy(minSimilarity = it)) },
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
