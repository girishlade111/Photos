package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.example.data.local.PrivateVaultItemEntity
import com.example.data.model.MediaItem
import com.example.ui.components.EmptyGalleryState
import com.example.ui.theme.SemanticFavorite
import com.example.ui.theme.SemanticSuccess
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize
import java.io.File

// =========================================================================
// 1. UNIFIED PRIVATE ALBUM (Replaces separate Hidden Albums + Private Locker)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateAlbumScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onMoveItemsIntoVault: (List<MediaItem>) -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val isUnlocked by viewModel.isVaultUnlocked.collectAsState()
    val vaultItems by viewModel.vaultItems.collectAsState()
    val vaultFolders by viewModel.privateVaultFolders.collectAsState()
    val legacyHidden by viewModel.legacyHiddenMedia.collectAsState()
    val allVisible by viewModel.visibleMedia.collectAsState()

    val bioCap = remember { viewModel.vaultEngine.inspectBiometricCapabilities() }
    var credentialInput by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }
    var setupType by remember { mutableStateOf("PIN") }
    var setupSecret by remember { mutableStateOf("") }
    var setupConfirm by remember { mutableStateOf("") }
    var showImportPicker by remember { mutableStateOf(false) }
    var viewingVaultItem by remember { mutableStateOf<PrivateVaultItemEntity?>(null) }
    var viewingDecryptedFile by remember { mutableStateOf<File?>(null) }

    // 3 permanent collections (All, Photos, Videos) + Favorites + dynamic original-folder filter
    var selectedCollection by remember { mutableStateOf("ALL") } // ALL, PHOTOS, VIDEOS, FAVORITES, or folder:<name>
    var privateQuery by remember { mutableStateOf("") }

    val hasAppCredential = prefs.vaultCredentialType != "NONE" && prefs.vaultCredentialHash.isNotBlank()

    DisposableEffect(Unit) {
        onDispose {
            viewModel.vaultEngine.wipeSessionTempFiles()
        }
    }

    fun triggerBiometricPrompt() {
        val activity = context as? FragmentActivity ?: return
        val executor = ContextCompat.getMainExecutor(context)
        val authenticators = when {
            bioCap.strongBiometricAvailable && bioCap.deviceCredentialAvailable ->
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            bioCap.strongBiometricAvailable -> BiometricManager.Authenticators.BIOMETRIC_STRONG
            bioCap.deviceCredentialAvailable -> BiometricManager.Authenticators.DEVICE_CREDENTIAL
            else -> return
        }
        val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authError = null
                viewModel.unlockVault()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authError = errString.toString()
            }
        })
        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Album")
            .setSubtitle("Verify your identity to view private photos and videos")
            .setAllowedAuthenticators(authenticators)
        if (authenticators == BiometricManager.Authenticators.BIOMETRIC_STRONG) {
            infoBuilder.setNegativeButtonText("Use PIN")
        }
        runCatching {
            prompt.authenticate(infoBuilder.build())
        }.onFailure {
            authError = it.localizedMessage ?: "Biometric authentication is unavailable on this device."
        }
    }

    val activeVaultItem = viewingVaultItem
    if (isUnlocked && activeVaultItem != null) {
        val vItem = activeVaultItem
        BackHandler { viewingVaultItem = null }
        LaunchedEffect(vItem.id) {
            viewingDecryptedFile = viewModel.vaultEngine.decryptToSessionFile(vItem)
        }
        DisposableEffect(vItem.id) {
            onDispose {
                viewModel.vaultEngine.wipeSessionTempFiles()
                viewingDecryptedFile = null
            }
        }
        Scaffold(
            containerColor = Color.Black,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black, titleContentColor = Color.White),
                    title = {
                        Column {
                            Text(vItem.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (vItem.originalBucketName.isNotBlank()) {
                                Text(
                                    "From ${vItem.originalBucketName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewingVaultItem = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            viewModel.toggleVaultItemFavorite(vItem)
                            viewingVaultItem = vItem.copy(isFavorite = !vItem.isFavorite)
                        }) {
                            Icon(
                                if (vItem.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (vItem.isFavorite) SemanticFavorite else Color.White
                            )
                        }
                        IconButton(onClick = {
                            viewModel.moveOutFromVault(vItem)
                            viewingVaultItem = null
                        }) {
                            Icon(Icons.Outlined.LockOpen, contentDescription = "Restore to original folder", tint = Color.White)
                        }
                        IconButton(onClick = {
                            viewModel.deleteVaultItem(vItem)
                            viewingVaultItem = null
                        }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color.White)
                        }
                    }
                )
            }
        ) { p ->
            Box(Modifier.fillMaxSize().padding(p), contentAlignment = Alignment.Center) {
                if (viewingDecryptedFile != null) {
                    AsyncImage(
                        model = viewingDecryptedFile,
                        contentDescription = vItem.originalName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Private Album") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vault_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isUnlocked) {
                        IconButton(onClick = { showImportPicker = true }, modifier = Modifier.testTag("vault_import_btn")) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Add to Private Album")
                        }
                        IconButton(onClick = { viewModel.lockVault() }, modifier = Modifier.testTag("vault_lock_now_btn")) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Lock now")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (!isUnlocked) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp)
                    .testTag("private_album_lock_screen")
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    if (hasAppCredential) "Private Album" else "Set up Private Album",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Items here are hidden from your library, search, and backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 300.dp)
                )
                Spacer(Modifier.height(22.dp))

                if (hasAppCredential) {
                    OutlinedTextField(
                        value = credentialInput,
                        onValueChange = { credentialInput = it; authError = null },
                        label = { Text("Enter ${prefs.vaultCredentialType}") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).testTag("vault_credential_input")
                    )
                    authError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        enabled = credentialInput.isNotBlank(),
                        shape = CircleShape,
                        onClick = {
                            viewModel.verifyAppVaultCredential(credentialInput) { ok, msg ->
                                if (!ok) authError = msg else credentialInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_unlock_btn")
                    ) { Text("Unlock") }

                    if (prefs.vaultUseBiometrics && (bioCap.strongBiometricAvailable || bioCap.deviceCredentialAvailable)) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            shape = CircleShape,
                            onClick = { triggerBiometricPrompt() },
                            modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_biometric_btn")
                        ) {
                            Icon(Icons.Outlined.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Use biometrics or device lock")
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PIN", "PASSWORD").forEach { t ->
                            FilterChip(selected = setupType == t, onClick = { setupType = t }, label = { Text(t) })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = setupSecret,
                        onValueChange = { setupSecret = it; authError = null },
                        label = { Text("Create $setupType (min 4 characters)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).testTag("vault_setup_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = setupConfirm,
                        onValueChange = { setupConfirm = it; authError = null },
                        label = { Text("Confirm $setupType") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).testTag("vault_setup_confirm")
                    )
                    authError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        shape = CircleShape,
                        onClick = {
                            if (setupSecret.length < 4) authError = "Minimum 4 characters required."
                            else if (setupSecret != setupConfirm) authError = "Entries do not match."
                            else {
                                viewModel.setupAppVaultCredential(setupType, setupSecret)
                                setupSecret = ""; setupConfirm = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_create_btn")
                    ) { Text("Enable Private Album") }

                    if (bioCap.strongBiometricAvailable || bioCap.deviceCredentialAvailable) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { triggerBiometricPrompt() }) {
                            Text("Use device lock instead")
                        }
                    }
                }
            }
        } else {
            val filteredItems = remember(vaultItems, selectedCollection, privateQuery) {
                val byCollection = when {
                    selectedCollection == "ALL" -> vaultItems
                    selectedCollection == "PHOTOS" -> vaultItems.filter { !it.mimeType.startsWith("video/") }
                    selectedCollection == "VIDEOS" -> vaultItems.filter { it.mimeType.startsWith("video/") }
                    selectedCollection == "FAVORITES" -> vaultItems.filter { it.isFavorite }
                    selectedCollection.startsWith("folder:") -> {
                        val folder = selectedCollection.removePrefix("folder:")
                        vaultItems.filter {
                            val name = it.originalBucketName.ifBlank {
                                it.originalRelativePath.trimEnd('/').substringAfterLast('/', "Other")
                            }.ifBlank { "Other" }
                            name == folder
                        }
                    }
                    else -> vaultItems
                }
                if (privateQuery.isBlank()) byCollection
                else {
                    val q = privateQuery.trim().lowercase()
                    byCollection.filter {
                        it.originalName.lowercase().contains(q) || it.originalBucketName.lowercase().contains(q)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .testTag("private_album_unlocked")
            ) {
                // Safe migration prompt if legacy non-encrypted hidden items exist
                if (legacyHidden.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${legacyHidden.size} legacy hidden item(s) found",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Move them into Private Album for encrypted protection, or restore them to your main gallery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onMoveItemsIntoVault(legacyHidden) }) {
                                    Text("Move to Private")
                                }
                                OutlinedButton(onClick = { viewModel.unhideLegacyItemsToGallery(legacyHidden) }) {
                                    Text("Restore to Gallery")
                                }
                            }
                        }
                    }
                }

                // Private search bar
                if (vaultItems.isNotEmpty()) {
                    OutlinedTextField(
                        value = privateQuery,
                        onValueChange = { privateQuery = it },
                        placeholder = { Text("Search private items") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // Permanent Collections (All, Photos, Videos, Favorites) + Dynamic Original-Folder Collections
                val photoCount = remember(vaultItems) { vaultItems.count { !it.mimeType.startsWith("video/") } }
                val videoCount = remember(vaultItems) { vaultItems.count { it.mimeType.startsWith("video/") } }
                val favCount = remember(vaultItems) { vaultItems.count { it.isFavorite } }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("private_collections_row")
                ) {
                    item {
                        FilterChip(
                            selected = selectedCollection == "ALL",
                            onClick = { selectedCollection = "ALL" },
                            label = { Text("All (${vaultItems.size})") },
                            modifier = Modifier.testTag("private_col_all")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedCollection == "PHOTOS",
                            onClick = { selectedCollection = "PHOTOS" },
                            label = { Text("Photos ($photoCount)") },
                            modifier = Modifier.testTag("private_col_photos")
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedCollection == "VIDEOS",
                            onClick = { selectedCollection = "VIDEOS" },
                            label = { Text("Videos ($videoCount)") },
                            modifier = Modifier.testTag("private_col_videos")
                        )
                    }
                    if (favCount > 0) {
                        item {
                            FilterChip(
                                selected = selectedCollection == "FAVORITES",
                                onClick = { selectedCollection = "FAVORITES" },
                                label = { Text("Favorites ($favCount)") }
                            )
                        }
                    }
                    items(vaultFolders, key = { "pfolder_${it.first}" }) { (folderName, list) ->
                        val key = "folder:$folderName"
                        FilterChip(
                            selected = selectedCollection == key,
                            onClick = { selectedCollection = key },
                            label = { Text("$folderName (${list.size})") }
                        )
                    }
                }

                if (filteredItems.isEmpty()) {
                    EmptyGalleryState(
                        icon = Icons.Outlined.Lock,
                        title = if (vaultItems.isEmpty()) "No private items yet" else "No matching items",
                        subtitle = if (vaultItems.isEmpty())
                            "Move photos or videos here to keep them private and organized by their original folder."
                        else "Try another collection or search term.",
                        primaryActionLabel = if (vaultItems.isEmpty()) "Add items" else null,
                        onPrimaryAction = if (vaultItems.isEmpty()) { { showImportPicker = true } } else null,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(prefs.vaultGridColumns.coerceIn(2, 5)),
                        contentPadding = PaddingValues(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f).testTag("vault_items_grid")
                    ) {
                        items(filteredItems, key = { it.id }) { vItem ->
                            var thumbBmp by remember(vItem.id) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(vItem.id) {
                                thumbBmp = viewModel.vaultEngine.decryptThumbnailBitmap(vItem)
                            }
                            DisposableEffect(vItem.id) {
                                onDispose { thumbBmp = null }
                            }
                            val bmp = thumbBmp
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { viewingVaultItem = vItem }
                            ) {
                                if (bmp != null && !bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = vItem.originalName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        if (vItem.mimeType.startsWith("video/")) Icons.Outlined.Videocam else Icons.Outlined.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.Center).size(26.dp)
                                    )
                                }
                                if (vItem.isFavorite) {
                                    Icon(
                                        Icons.Filled.Favorite,
                                        contentDescription = "Favorite",
                                        tint = SemanticFavorite,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportPicker) {
        val picked = remember { mutableStateListOf<MediaItem>() }
        ModalBottomSheet(
            onDismissRequest = { showImportPicker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Move to Private Album", style = MaterialTheme.typography.titleLarge)
                    Button(
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            onMoveItemsIntoVault(picked.toList())
                            showImportPicker = false
                        }
                    ) { Text("Move (${picked.size})") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Selected items are saved securely inside Private Album before removing the public copies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    items(allVisible.take(80), key = { it.id }) { item ->
                        val isSel = picked.any { it.id == item.id }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .then(if (isSel) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)) else Modifier)
                                .clickable { if (isSel) picked.removeAll { it.id == item.id } else picked.add(item) }
                        ) {
                            AsyncImage(model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 2. CLEANUP SUGGESTIONS (Strict Review-Before-Delete)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onRequestTrash: (List<MediaItem>) -> Unit
) {
    val state by viewModel.cleanupState.collectAsState()
    val stats by viewModel.storageStats.collectAsState()
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Exact Duplicates", "Similar", "Large Videos", "Old Screenshots", "Cache")

    LaunchedEffect(Unit) {
        if (!state.isScanning && state.exactDuplicates.isEmpty() && state.largeVideos.isEmpty()) {
            viewModel.runCleanupScan()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Cleanup Suggestions") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cleanup_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.runCleanupScan() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rescan")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(
                selectedTabIndex = activeTab,
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                tabs.forEachIndexed { i, title ->
                    Tab(selected = activeTab == i, onClick = { activeTab = i }, text = { Text(title) })
                }
            }

            if (state.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when (activeTab) {
                0 -> {
                    if (state.exactDuplicates.isEmpty()) {
                        EmptyGalleryState(
                            Icons.Outlined.CheckCircle,
                            "No exact duplicates",
                            "Your library does not contain identical duplicate files.",
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                            items(state.exactDuplicates, key = { it.groupId }) { grp ->
                                DuplicateGroupCard(
                                    title = "${grp.items.size} identical files",
                                    subtitle = "Keep best · Recover ${formatFileSize(grp.recoverableBytes)}",
                                    items = grp.items,
                                    keepId = grp.items.firstOrNull()?.id ?: -1L,
                                    onTrashExtras = { extras -> onRequestTrash(extras) }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    if (state.similarGroups.isEmpty()) {
                        EmptyGalleryState(
                            Icons.Outlined.BurstMode,
                            "No similar shots found",
                            "No visually similar bursts were detected.",
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                            items(state.similarGroups, key = { it.groupId }) { grp ->
                                DuplicateGroupCard(
                                    title = "${grp.items.size} similar photos",
                                    subtitle = "Sharpest kept · ~${formatFileSize(grp.recoverableBytes)}",
                                    items = grp.items,
                                    keepId = grp.items.firstOrNull()?.id ?: -1L,
                                    onTrashExtras = { extras -> onRequestTrash(extras) }
                                )
                            }
                        }
                    }
                }
                2 -> {
                    if (state.largeVideos.isEmpty()) {
                        EmptyGalleryState(Icons.Outlined.Movie, "No large videos", "No videos over 25 MB found.", modifier = Modifier.weight(1f))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            items(state.largeVideos, key = { it.id }) { vid ->
                                ListItem(
                                    leadingContent = {
                                        AsyncImage(model = vid.uri, contentDescription = vid.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)))
                                    },
                                    headlineContent = { Text(vid.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(formatFileSize(vid.sizeBytes)) },
                                    trailingContent = {
                                        OutlinedButton(onClick = { onRequestTrash(listOf(vid)) }) { Text("Trash") }
                                    }
                                )
                            }
                        }
                    }
                }
                3 -> {
                    if (state.oldScreenshots.isEmpty()) {
                        EmptyGalleryState(Icons.Outlined.Screenshot, "No old screenshots", "No screenshots older than 30 days.", modifier = Modifier.weight(1f))
                    } else {
                        Column(modifier = Modifier.weight(1f).padding(16.dp)) {
                            Button(onClick = { onRequestTrash(state.oldScreenshots) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Trash ${state.oldScreenshots.size} old screenshots")
                            }
                            Spacer(Modifier.height(10.dp))
                            LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(state.oldScreenshots, key = { it.id }) { shot ->
                                    AsyncImage(model = shot.uri, contentDescription = shot.displayName, contentScale = ContentScale.Crop, modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp)))
                                }
                            }
                        }
                    }
                }
                4 -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize().padding(20.dp)
                    ) {
                        Text("App cache", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Temporary thumbnail and export cache: ${formatFileSize(stats.appCacheBytes)}. Clearing cache never removes your original media or Private Album items.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { viewModel.clearSafeCache() }) { Text("Clear cache") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    title: String,
    subtitle: String,
    items: List<MediaItem>,
    keepId: Long,
    onTrashExtras: (List<MediaItem>) -> Unit
) {
    val extras = remember(items, keepId) { items.filter { it.id != keepId } }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(enabled = extras.isNotEmpty(), onClick = { onTrashExtras(extras) }) {
                    Text("Trash ${extras.size}")
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item ->
                    val isKeep = item.id == keepId
                    Box(modifier = Modifier.size(84.dp).clip(RoundedCornerShape(10.dp))) {
                        AsyncImage(model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Surface(
                            color = if (isKeep) SemanticSuccess else Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                        ) {
                            Text(
                                if (isKeep) "Keep" else formatFileSize(item.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. RECENTLY DELETED
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentlyDeletedScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onRestoreTrashed: (List<MediaItem>) -> Unit,
    onPermanentDelete: (List<MediaItem>) -> Unit
) {
    val trashed by viewModel.trashedMedia.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Recently Deleted") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (trashed.isNotEmpty()) {
                        TextButton(onClick = { onRestoreTrashed(trashed) }) { Text("Restore all") }
                        TextButton(onClick = { onPermanentDelete(trashed) }) {
                            Text("Empty", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (trashed.isEmpty()) {
            EmptyGalleryState(
                icon = Icons.Outlined.DeleteOutline,
                title = "Nothing in Trash",
                subtitle = "Deleted photos and videos remain recoverable for 30 days before permanent removal.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                items(trashed, key = { it.id }) { item ->
                    ListItem(
                        leadingContent = {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp))
                            )
                        },
                        headlineContent = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(formatFileSize(item.sizeBytes)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { onRestoreTrashed(listOf(item)) }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onPermanentDelete(listOf(item)) }) {
                                    Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

// =========================================================================
// 4. STORAGE INFORMATION
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageInfoScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenCleanup: () -> Unit
) {
    val stats by viewModel.storageStats.collectAsState()
    val totalSafe = stats.totalBytes.coerceAtLeast(1L)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Storage Information") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text("Gallery storage", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Text(formatFileSize(stats.totalBytes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("${stats.photoCount} photos · ${stats.videoCount} videos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onOpenCleanup) { Text("Review cleanup") }
                            OutlinedButton(onClick = { viewModel.clearSafeCache() }) {
                                Text("Clear cache (${formatFileSize(stats.appCacheBytes)})")
                            }
                        }
                    }
                }
            }

            item {
                Text("Breakdown", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                StorageBarRow("Photos", stats.photoBytes, totalSafe, MaterialTheme.colorScheme.primary)
                StorageBarRow("Videos", stats.videoBytes, totalSafe, MaterialTheme.colorScheme.secondary)
                StorageBarRow("Screenshots", stats.screenshotBytes, totalSafe, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                StorageBarRow("Motion Photos", stats.motionPhotoBytes, totalSafe, MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f))
                StorageBarRow("Private Album", stats.privateLockerBytes, totalSafe, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                StorageBarRow("Recently Deleted", stats.recentlyDeletedBytes, totalSafe, MaterialTheme.colorScheme.error)
                StorageBarRow("Local index & cache", stats.localIndexBytes + stats.appCacheBytes, totalSafe, MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (stats.folderBreakdown.isNotEmpty()) {
                item { Text("Largest folders", style = MaterialTheme.typography.titleMedium) }
                items(stats.folderBreakdown.take(10)) { (name, bytes) ->
                    StorageBarRow(name, bytes, totalSafe, MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun StorageBarRow(label: String, bytes: Long, total: Long, color: Color) {
    val fraction = (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatFileSize(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
        )
    }
}

// =========================================================================
// 5. SIDE-BY-SIDE IMAGE COMPARATOR
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageCompareScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onRequestTrash: (List<MediaItem>) -> Unit
) {
    val ids by viewModel.compareMediaIds.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val items = remember(ids, allMedia) { ids.mapNotNull { id -> allMedia.firstOrNull { it.id == id } } }

    var syncScale by remember { mutableFloatStateOf(1f) }
    var syncOffset by remember { mutableStateOf(Offset.Zero) }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black, titleContentColor = Color.White),
                title = { Text("Compare (${items.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                },
                actions = {
                    TextButton(onClick = { syncScale = 1f; syncOffset = Offset.Zero }) { Text("Reset zoom") }
                }
            )
        }
    ) { padding ->
        if (items.size < 2) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Select 2–4 photos to compare side by side.", color = Color.White)
            }
        } else {
            val cols = if (items.size <= 2) 1 else 2
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            syncScale = (syncScale * zoom).coerceIn(1f, 5f)
                            syncOffset = if (syncScale > 1.05f) syncOffset + pan else Offset.Zero
                        }
                    }
            ) {
                items(items, key = { it.id }) { item ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (items.size <= 2) 320.dp else 250.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF151515))
                    ) {
                        AsyncImage(
                            model = item.uri,
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(scaleX = syncScale, scaleY = syncScale, translationX = syncOffset.x, translationY = syncOffset.y)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.60f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "${item.width}×${item.height} · ${formatFileSize(item.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Row {
                                IconButton(onClick = { viewModel.toggleFavorite(item) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        if (item.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Favorite",
                                        tint = if (item.isFavorite) SemanticFavorite else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { onRequestTrash(listOf(item)) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Trash", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
