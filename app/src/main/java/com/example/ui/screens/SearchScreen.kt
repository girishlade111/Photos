package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.MediaKind
import com.example.data.model.SearchFilterState
import com.example.ui.components.EmptyGalleryState
import com.example.ui.components.MediaGridTile
import com.example.ui.viewmodel.LuminaViewModel
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: LuminaViewModel,
    onOpenViewer: (Long) -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenPeoplePets: () -> Unit
) {
    val filter by viewModel.searchFilter.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val people by viewModel.personGroups.collectAsState()
    val personRefs by viewModel.personMediaRefs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val categories by viewModel.smartCategories.collectAsState()
    val catRefs by viewModel.smartCategoryRefs.collectAsState()
    val docCategories by viewModel.documentCategoriesWithMedia.collectAsState()
    val history by viewModel.searchHistory.collectAsState()

    var showFilterBuilder by remember { mutableStateOf(false) }

    val mediaById = remember(allMedia) { allMedia.associateBy { it.id } }
    val personCovers = remember(personRefs, mediaById) {
        personRefs.groupBy { it.groupId }.mapValues { (_, list) ->
            list.firstNotNullOfOrNull { mediaById[it.mediaId]?.uri }
        }
    }
    val populatedCategories = remember(categories, catRefs) {
        val counts = catRefs.groupingBy { it.categoryId }.eachCount()
        categories.filter { !it.isHidden && (counts[it.id] ?: 0) > 0 }.take(12)
    }
    val visiblePeople = remember(people) { people.filter { !it.isHidden }.take(10) }
    val totalDocs = remember(docCategories) { docCategories.values.sumOf { it.size } }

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

    val isSearching = filter.query.isNotBlank() || activeFilterCount > 0

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        "Search",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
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
                            Icon(Icons.Outlined.Tune, contentDescription = "Filters")
                        }
                    }
                    if (isSearching) {
                        TextButton(onClick = { viewModel.updateSearchFilter { SearchFilterState() } }) {
                            Text("Clear")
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
            // Google Photos-style Pill Search Bar
            TextField(
                value = filter.query,
                onValueChange = { q -> viewModel.updateSearchFilter { it.copy(query = q) } },
                placeholder = {
                    Text(
                        "Search photos, places, text, dates...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (filter.query.isNotBlank()) {
                        IconButton(onClick = { viewModel.updateSearchFilter { it.copy(query = "") } }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("universal_search_input")
            )

            // Quick Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter.favoritesOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(favoritesOnly = !it.favoritesOnly) } },
                        label = { Text("Favorites") },
                        leadingIcon = {
                            Icon(
                                if (filter.favoritesOnly) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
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
                        leadingIcon = { Icon(Icons.Outlined.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.motionOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(motionOnly = !it.motionOnly) } },
                        label = { Text("Motion") },
                        leadingIcon = { Icon(Icons.Outlined.MotionPhotosOn, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.hasOcrTextOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(hasOcrTextOnly = !it.hasOcrTextOnly) } },
                        label = { Text("Text") },
                        leadingIcon = { Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter.hasQrCodeOnly,
                        onClick = { viewModel.updateSearchFilter { it.copy(hasQrCodeOnly = !it.hasQrCodeOnly) } },
                        label = { Text("QR & Barcodes") },
                        leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) }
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

            // People & Documents Discovery Strip when not actively filtered
            if (!isSearching) {
                if (visiblePeople.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 2.dp)
                    ) {
                        Text("People & Pets", style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = onOpenPeoplePets) { Text("View all") }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        items(visiblePeople, key = { "person_disc_${it.id}" }) { person ->
                            val label = person.name.ifBlank { if (person.isPet) "Pet" else "Person" }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(64.dp)
                                    .clickable {
                                        viewModel.updateSearchFilter { it.copy(personGroupId = person.id) }
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val cover = personCovers[person.id]
                                    if (cover != null) {
                                        AsyncImage(
                                            model = cover,
                                            contentDescription = label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            if (person.isPet) Icons.Outlined.Pets else Icons.Outlined.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Quick Jump Shortcuts (Documents + Smart Categories)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    item {
                        AssistChip(
                            onClick = onOpenDocuments,
                            label = { Text(if (totalDocs > 0) "Documents ($totalDocs)" else "Documents") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                    items(populatedCategories, key = { "cat_disc_${it.id}" }) { cat ->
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

                // Recent Searches
                if (history.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp)
                    ) {
                        Text(
                            "Recent",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { viewModel.clearSearchHistory() }) { Text("Clear") }
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        items(history, key = { it.query }) { h ->
                            SuggestionChip(
                                onClick = { viewModel.updateSearchFilter { it.copy(query = h.query) } },
                                label = { Text(h.query) }
                            )
                        }
                    }
                }
            }

            // Results Count
            Text(
                text = if (isSearching) {
                    "${results.size} result${if (results.size == 1) "" else "s"}"
                } else {
                    "All media (${results.size})"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (results.isEmpty()) {
                EmptyGalleryState(
                    icon = Icons.Outlined.SearchOff,
                    title = "No results",
                    subtitle = "Try a different keyword or adjust your filters.",
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(prefs.searchGridColumns.coerceIn(1, 8)),
                    contentPadding = PaddingValues(start = 3.dp, end = 3.dp, bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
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

    // Advanced Filter Builder Sheet
    if (showFilterBuilder) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        ModalBottomSheet(onDismissRequest = { showFilterBuilder = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Filters", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = filter.placeQuery,
                    onValueChange = { p -> viewModel.updateSearchFilter { it.copy(placeQuery = p) } },
                    label = { Text("Place or location") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = filter.cameraQuery,
                    onValueChange = { c -> viewModel.updateSearchFilter { it.copy(cameraQuery = c) } },
                    label = { Text("Camera model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Minimum size: ${filter.minSizeMb} MB", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = filter.minSizeMb.toFloat(),
                    onValueChange = { v -> viewModel.updateSearchFilter { it.copy(minSizeMb = v.toInt()) } },
                    valueRange = 0f..100f
                )
                Text("Minimum video duration: ${filter.minDurationSec}s", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = filter.minDurationSec.toFloat(),
                    onValueChange = { v -> viewModel.updateSearchFilter { it.copy(minDurationSec = v.toInt()) } },
                    valueRange = 0f..600f
                )
                Text("Year", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = filter.yearFilter == null,
                            onClick = { viewModel.updateSearchFilter { it.copy(yearFilter = null) } },
                            label = { Text("Any") }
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
                    TextButton(onClick = { viewModel.updateSearchFilter { SearchFilterState() } }) { Text("Reset") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { showFilterBuilder = false }) { Text("Show ${results.size}") }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
