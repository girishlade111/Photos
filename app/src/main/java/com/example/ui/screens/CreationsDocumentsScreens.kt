package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.CreationType
import com.example.data.model.DocumentCategory
import com.example.data.model.MediaItem
import com.example.engine.CreateStudioEngine
import com.example.ui.components.EmptyGalleryState
import com.example.ui.components.MediaGridTile
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreationsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Long) -> Unit,
    onOpenCreateStudio: () -> Unit
) {
    val creations by viewModel.creationsMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    var activeFilter by remember { mutableStateOf<CreationType?>(null) }

    val filterOptions = listOf(
        null to "All",
        CreationType.EDITED_PHOTO to "Edited Photos",
        CreationType.EDITED_VIDEO to "Edited Videos",
        CreationType.COLLAGE to "Collages",
        CreationType.GIF to "GIFs",
        CreationType.MOVIE to "Movies",
        CreationType.OTHER to "Other"
    )

    val filtered = remember(creations, activeFilter) {
        when (activeFilter) {
            null -> creations
            CreationType.OTHER -> creations.filter {
                it.second !in setOf(
                    CreationType.EDITED_PHOTO,
                    CreationType.EDITED_VIDEO,
                    CreationType.COLLAGE,
                    CreationType.GIF,
                    CreationType.MOVIE
                )
            }
            else -> creations.filter { it.second == activeFilter }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Creations") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onOpenCreateStudio) { Text("Create") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("creations_screen")
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterOptions) { (type, label) ->
                    FilterChip(
                        selected = activeFilter == type,
                        onClick = { activeFilter = type },
                        label = { Text(label) },
                        modifier = Modifier.testTag("creations_filter_${type?.id ?: "all"}")
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyGalleryState(
                    icon = Icons.Outlined.AutoFixHigh,
                    title = "No creations yet",
                    subtitle = "Edited photos, collages, GIFs, PDFs, and exported videos created in Lumina appear here.",
                    primaryActionLabel = "Open Create Studio",
                    onPrimaryAction = onOpenCreateStudio,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.first.id }) { (item, type) ->
                        Box {
                            MediaGridTile(
                                item = item,
                                prefs = prefs,
                                isSelected = false,
                                inSelectionMode = false,
                                onClick = { onOpenViewer(item.id) },
                                onLongClick = {}
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                            ) {
                                Text(
                                    text = type.label.removeSuffix("s"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenViewer: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val docCategories by viewModel.documentCategoriesWithMedia.collectAsState()
    val prefs by viewModel.preferences.collectAsState()

    var selectedCategory by remember { mutableStateOf<DocumentCategory?>(null) }
    var docQuery by remember { mutableStateOf("") }
    var reclassifyTarget by remember { mutableStateOf<MediaItem?>(null) }

    if (selectedCategory != null) {
        BackHandler { selectedCategory = null }
    }

    val populatedCategories = remember(docCategories) {
        DocumentCategory.entries.mapNotNull { cat ->
            val items = docCategories[cat].orEmpty()
            if (items.isNotEmpty()) cat to items else null
        }
    }

    val allDocumentItems = remember(docCategories) {
        docCategories.values.flatten().distinctBy { it.id }.sortedByDescending { it.effectiveDateMillis }
    }

    val searchMatches = remember(allDocumentItems, docQuery) {
        if (docQuery.isBlank()) emptyList()
        else {
            val q = docQuery.trim().lowercase()
            allDocumentItems.filter {
                it.displayName.lowercase().contains(q) ||
                    it.ocrText.lowercase().contains(q) ||
                    it.qrCodes.lowercase().contains(q)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(selectedCategory?.label ?: "Documents") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedCategory != null) selectedCategory = null else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedCategory != null) {
                        val catItems = docCategories[selectedCategory].orEmpty()
                        if (catItems.isNotEmpty()) {
                            IconButton(onClick = {
                                scope.launch {
                                    val batch = catItems.take(10)
                                    val saved = CreateStudioEngine.createDocumentPdf(
                                        context,
                                        viewModel.mediaRepo,
                                        batch
                                    )
                                    if (saved != null) {
                                        viewModel.recordCreation(
                                            outputUri = saved,
                                            displayName = "Lumina_${selectedCategory!!.id}.pdf",
                                            mimeType = "application/pdf",
                                            creationType = CreationType.PDF,
                                            sourceMediaIds = batch.map { it.id },
                                            outputPath = "Downloads/Lumina PDFs"
                                        )
                                        viewModel.showBanner("Exported ${batch.size} page(s) to PDF.")
                                    } else {
                                        viewModel.showBanner("Could not export PDF.")
                                    }
                                }
                            }) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Export category as PDF")
                            }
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
                .testTag("documents_screen")
        ) {
            if (selectedCategory == null) {
                OutlinedTextField(
                    value = docQuery,
                    onValueChange = { docQuery = it },
                    placeholder = { Text("Search receipts, notes, OCR text...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (docQuery.isNotBlank()) {
                            IconButton(onClick = { docQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )

                when {
                    docQuery.isNotBlank() -> {
                        if (searchMatches.isEmpty()) {
                            EmptyGalleryState(
                                icon = Icons.Outlined.SearchOff,
                                title = "No matching documents",
                                subtitle = "Try another keyword from a receipt, bill, or note.",
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                contentPadding = PaddingValues(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(searchMatches, key = { it.id }) { item ->
                                    MediaGridTile(
                                        item = item,
                                        prefs = prefs,
                                        isSelected = false,
                                        inSelectionMode = false,
                                        onClick = { onOpenViewer(item.id) },
                                        onLongClick = { reclassifyTarget = item }
                                    )
                                }
                            }
                        }
                    }

                    populatedCategories.isEmpty() -> {
                        EmptyGalleryState(
                            icon = Icons.Outlined.Description,
                            title = "No documents found yet",
                            subtitle = "Receipts, invoices, tickets, notes, QR codes, and screenshots are organized here automatically on your device.",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(populatedCategories, key = { it.first.id }) { (category, items) ->
                                DocumentCategoryCard(
                                    category = category,
                                    items = items,
                                    onClick = { selectedCategory = category }
                                )
                            }
                        }
                    }
                }
            } else {
                val catItems = docCategories[selectedCategory].orEmpty()
                if (catItems.isEmpty()) {
                    EmptyGalleryState(
                        icon = Icons.Outlined.Description,
                        title = "No items in ${selectedCategory!!.label}",
                        subtitle = "Long-press any document to move it between categories.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(catItems, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenViewer(item.id) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    AsyncImage(
                                        model = item.uri,
                                        contentDescription = item.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.ocrText.isNotBlank()) {
                                            Text(
                                                text = item.ocrText.replace("\n", " "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (item.ocrText.isNotBlank()) {
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("Document Text", item.ocrText))
                                            viewModel.showBanner("Copied text to clipboard.")
                                        }) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy text")
                                        }
                                    }
                                    IconButton(onClick = { reclassifyTarget = item }) {
                                        Icon(Icons.Outlined.DriveFileMove, contentDescription = "Move category")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reclassifyTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reclassifyTarget = null },
            title = { Text("Change document category") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(DocumentCategory.entries) { cat ->
                        ListItem(
                            headlineContent = { Text(cat.label) },
                            modifier = Modifier.clickable {
                                viewModel.reclassifyDocument(target.id, cat)
                                reclassifyTarget = null
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reclassifyTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun DocumentCategoryCard(
    category: DocumentCategory,
    items: List<MediaItem>,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("doc_cat_${category.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.22f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            val cover = items.firstOrNull()?.uri
            if (cover != null) {
                AsyncImage(
                    model = cover,
                    contentDescription = category.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = documentCategoryIcon(category),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = category.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${items.size} items",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun documentCategoryIcon(category: DocumentCategory): ImageVector = when (category) {
    DocumentCategory.SCREENSHOTS -> Icons.Outlined.Screenshot
    DocumentCategory.IDENTITY -> Icons.Outlined.Badge
    DocumentCategory.RECEIPTS -> Icons.Outlined.Receipt
    DocumentCategory.INVOICES_BILLS -> Icons.Outlined.ReceiptLong
    DocumentCategory.PAYMENT_BANKING -> Icons.Outlined.AccountBalance
    DocumentCategory.NOTES -> Icons.Outlined.EditNote
    DocumentCategory.BOOKS_STUDY -> Icons.Outlined.MenuBook
    DocumentCategory.FORMS_APPLICATIONS -> Icons.Outlined.Assignment
    DocumentCategory.CERTIFICATES -> Icons.Outlined.WorkspacePremium
    DocumentCategory.TICKETS_BOOKINGS -> Icons.Outlined.ConfirmationNumber
    DocumentCategory.EVENT_INFO -> Icons.Outlined.Event
    DocumentCategory.MENUS -> Icons.Outlined.RestaurantMenu
    DocumentCategory.RECIPES -> Icons.Outlined.MenuBook
    DocumentCategory.WORK_OFFICE -> Icons.Outlined.WorkOutline
    DocumentCategory.MEDICAL_HEALTH -> Icons.Outlined.LocalHospital
    DocumentCategory.SOCIAL_CHATS -> Icons.Outlined.Forum
    DocumentCategory.QR_BARCODES -> Icons.Outlined.QrCode2
    DocumentCategory.OTHER_DOCUMENTS -> Icons.Outlined.Description
}
