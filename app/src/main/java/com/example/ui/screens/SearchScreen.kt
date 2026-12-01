package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaKind
import com.example.data.model.SearchFilterState
import com.example.ui.components.EmptyGalleryState
import com.example.ui.components.MediaGridTile
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: LuminaViewModel,
    onOpenViewer: (Long) -> Unit
) {
    val filter by viewModel.searchFilter.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val people by viewModel.personGroups.collectAsState()
    val categories by viewModel.smartCategories.collectAsState()
    val catRefs by viewModel.smartCategoryRefs.collectAsState()
    val history by viewModel.searchHistory.collectAsState()

    var showFilterBuilder by remember { mutableStateOf(false) }

    val populatedCategories = remember(categories, catRefs) {
        val counts = catRefs.groupingBy { it.categoryId }.eachCount()
        categories.filter { !it.isHidden && (counts[it.id] ?: 0) > 0 }.take(12)
    }
    val namedPeople = remember(people) { people.filter { !it.isHidden && it.name.isNotBlank() } }

    val activeFilterCount = remember(filter) {
        listOf(
            filter.favoritesOnly,
            filter.motionOnly,
            filter.gifOnly,
            filter.hasOcrTextOnly,
            filter.hasQrCodeOnly,
            filter.mediaKindFilter != null,
            filter.personGroupId != null,
            filter.categoryId != null,
            filter.yearFilter != null,
            filter.minSizeMb > 0,
            filter.minDurationSec > 0,
            filter.placeQuery.isNotBlank(),
            filter.cameraQuery.isNotBlank()
        ).count { it }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Search", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) },
                actions = {
                    BadgedBox(
                        badge = {
                            if (activeFilterCount > 0) Badge { Text("$activeFilterCount") }
                        }
                    ) {
                        IconButton(
                            onClick = { showFilterBuilder = true },
                            modifier = Modifier.testTag("search_filter_builder_btn")
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = "Advanced Filter Builder")
                        }
                    }
                    if (activeFilterCount > 0 || filter.query.isNotBlank()) {
                        TextButton(onClick = { viewModel.updateSearchFilter { SearchFilterState() } }) {
                            Text("Reset")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Search Input Bar
            OutlinedTextField(
                value = filter.query,
                onValueChange = { q -> viewModel.updateSearchFilter { it.copy(query = q) } },
                placeholder = { Text("Try \"videos 2025\", \"dogs\", \"receipts\", \"favorites\"...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (filter.query.isNotBlank()) {
                        IconButton(onClick = { viewModel.updateSearchFilter { it.copy(query = "") } }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("universal_search_input")
            )

            // Quick Deterministic Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter.favoritesOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(favoritesOnly = !it.favoritesOnly) } },
                        label = { Text("Favorites") },
                        leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.mediaKindFilter == MediaKind.VIDEO,
                        onClick = {
                            viewModel.updateSearchFilter {
                                it.copy(mediaKindFilter = if (it.mediaKindFilter == MediaKind.VIDEO) null else MediaKind.VIDEO)
                            }
                        },
                        label = { Text("Videos") },
                        leadingIcon = { Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.motionOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(motionOnly = !it.motionOnly) } },
                        label = { Text("Motion") },
                        leadingIcon = { Icon(Icons.Filled.MotionPhotosOn, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.hasOcrTextOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(hasOcrTextOnly = !it.hasOcrTextOnly) } },
                        label = { Text("Text / OCR") },
                        leadingIcon = { Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.hasQrCodeOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(hasQrCodeOnly = !it.hasQrCodeOnly) } },
                        label = { Text("QR / Barcode") },
                        leadingIcon = { Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.gifOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(gifOnly = !it.gifOnly) } },
                        label = { Text("GIFs") }
                    )
                }
            }

            // People & Smart Category Discovery Pills
            if (namedPeople.isNotEmpty() || populatedCategories.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    items(namedPeople, key = { "p_${it.id}" }) { p ->
                        AssistChip(
                            onClick = {
                                viewModel.updateSearchFilter {
                                    it.copy(personGroupId = if (it.personGroupId == p.id) null else p.id)
                                }
                            },
                            label = { Text(p.name) },
                            leadingIcon = {
                                Icon(
                                    if (p.isPet) Icons.Filled.Pets else Icons.Filled.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    items(populatedCategories, key = { "c_${it.id}" }) { cat ->
                        AssistChip(
                            onClick = {
                                viewModel.updateSearchFilter {
                                    it.copy(categoryId = if (it.categoryId == cat.id) null else cat.id)
                                }
                            },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }

            // Recent Searches when query is empty
            if (filter.query.isBlank() && activeFilterCount == 0 && history.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text("Recent Searches", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { viewModel.viewModelScopeClearSearchHistory() }) { Text("Clear") }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(history, key = { it.query }) { h ->
                        SuggestionChip(
                            onClick = { viewModel.updateSearchFilter { it.copy(query = h.query) } },
                            label = { Text(h.query) }
                        )
                    }
                }
            }

            // Results Count
            Text(
                text = "${results.size} local match${if (results.size == 1) "" else "es"} • 100% offline index",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (results.isEmpty()) {
                EmptyGalleryState(
                    icon = Icons.Outlined.SearchOff,
                    title = "No Matching Media",
                    subtitle = "Try broader keywords, adjust filters in the Filter Builder, or rebuild local OCR & category indexes in Settings.",
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(prefs.searchGridColumns.coerceIn(1, 8)),
                    contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f).testTag("search_results_grid")
                ) {
                    items(results, key = { it.id }) { item ->
                        MediaGridTile(
                            item = item,
                            prefs = prefs.copy(photosGridColumns = prefs.searchGridColumns),
                            isSelected = false,
                            inSelectionMode = false,
                            onClick = { onOpenViewer(item.id) },
                            onLongClick = {}
                        )
                    }
                }
            }
        }
    }

    // Deterministic Advanced Filter Builder Sheet
    if (showFilterBuilder) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        ModalBottomSheet(onDismissRequest = { showFilterBuilder = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(20.dp)
            ) {
                Text("Advanced Filter Builder", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = filter.placeQuery,
                    onValueChange = { p -> viewModel.updateSearchFilter { it.copy(placeQuery = p) } },
                    label = { Text("Place / Location Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = filter.cameraQuery,
                    onValueChange = { c -> viewModel.updateSearchFilter { it.copy(cameraQuery = c) } },
                    label = { Text("Camera Make or Model (e.g. Pixel, Samsung)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Minimum File Size: ${filter.minSizeMb} MB", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = filter.minSizeMb.toFloat(),
                    onValueChange = { v -> viewModel.updateSearchFilter { it.copy(minSizeMb = v.toInt()) } },
                    valueRange = 0f..100f
                )
                Text("Minimum Video Duration: ${filter.minDurationSec}s", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = filter.minDurationSec.toFloat(),
                    onValueChange = { v -> viewModel.updateSearchFilter { it.copy(minDurationSec = v.toInt()) } },
                    valueRange = 0f..600f
                )
                Text("Capture Year", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = filter.yearFilter == null,
                            onClick = { viewModel.updateSearchFilter { it.copy(yearFilter = null) } },
                            label = { Text("Any Year") }
                        )
                    }
                    items((currentYear downTo (currentYear - 6)).toList()) { yr ->
                        FilterChip(
                            selected = filter.yearFilter == yr,
                            onClick = { viewModel.updateSearchFilter { it.copy(yearFilter = yr) } },
                            label = { Text("$yr") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { viewModel.updateSearchFilter { SearchFilterState() } }) { Text("Clear All") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { showFilterBuilder = false }) { Text("Apply (${results.size})") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun LuminaViewModel.viewModelScopeClearSearchHistory() {
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        dao.clearSearchHistory()
    }
}
