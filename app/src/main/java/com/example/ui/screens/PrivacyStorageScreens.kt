package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.example.data.local.PrivateVaultItemEntity
import com.example.data.model.MediaItem
import com.example.ui.components.EmptyGalleryState
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize
import kotlinx.coroutines.launch
import java.io.File

// =========================================================================
// 1. PRIVATE LOCKER (AES-256-GCM Encrypted Vault + Biometric/PIN Auth)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateLockerScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onMoveItemsIntoVault: (List<MediaItem>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsState()
    val isUnlocked by viewModel.isVaultUnlocked.collectAsState()
    val vaultItems by viewModel.vaultItems.collectAsState()
    val vaultAlbums by viewModel.vaultAlbums.collectAsState()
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

    val hasAppCredential = prefs.vaultCredentialType != "NONE" && prefs.vaultCredentialHash.isNotBlank()

    // Ensure session temp files are wiped if user leaves Private Locker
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
            .setTitle("Unlock Private Locker")
            .setSubtitle("Authenticate to access AES-256 encrypted local media")
            .setAllowedAuthenticators(authenticators)
        if (authenticators == BiometricManager.Authenticators.BIOMETRIC_STRONG) {
            infoBuilder.setNegativeButtonText("Use App PIN")
        }
        runCatching {
            prompt.authenticate(infoBuilder.build())
        }.onFailure {
            authError = it.localizedMessage ?: "Biometric authentication is unavailable on this device."
        }
    }

    // Fullscreen decrypted vault item viewer (auto-wipes temp file on close)
    val activeVaultItem = viewingVaultItem
    if (isUnlocked && activeVaultItem != null) {
        val vItem = activeVaultItem
        androidx.activity.compose.BackHandler { viewingVaultItem = null }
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
                    title = { Text(vItem.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = { viewingVaultItem = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            viewModel.moveOutFromVault(vItem)
                            viewingVaultItem = null
                        }) {
                            Icon(Icons.Outlined.LockOpen, contentDescription = "Move out to gallery", tint = Color.White)
                        }
                        IconButton(onClick = {
                            viewModel.deleteVaultItem(vItem)
                            viewingVaultItem = null
                        }) {
                            Icon(Icons.Outlined.DeleteForever, contentDescription = "Secure delete", tint = Color(0xFFFF6B6B))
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
                    CircularProgressIndicator(color = Color(0xFFF5B759))
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Private Locker")
                        Text(
                            "AES-256-GCM encrypted • Excluded from Search & Backup",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vault_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isUnlocked) {
                        IconButton(onClick = { showImportPicker = true }, modifier = Modifier.testTag("vault_import_btn")) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Import media to vault")
                        }
                        IconButton(onClick = { viewModel.lockVault() }, modifier = Modifier.testTag("vault_lock_now_btn")) {
                            Icon(Icons.Filled.Lock, contentDescription = "Lock immediately")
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
            ) {
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    if (hasAppCredential) "Private Locker Locked" else "Set Up Private Locker",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    bioCap.statusSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))

                if (hasAppCredential) {
                    OutlinedTextField(
                        value = credentialInput,
                        onValueChange = { credentialInput = it; authError = null },
                        label = { Text("Enter App ${prefs.vaultCredentialType}") },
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
                        onClick = {
                            viewModel.verifyAppVaultCredential(credentialInput) { ok, msg ->
                                if (!ok) authError = msg else credentialInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_unlock_btn")
                    ) { Text("Unlock with ${prefs.vaultCredentialType}") }

                    if (prefs.vaultUseBiometrics && (bioCap.strongBiometricAvailable || bioCap.deviceCredentialAvailable)) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { triggerBiometricPrompt() },
                            modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_biometric_btn")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Biometrics / Device Lock")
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
                        label = { Text("Create $setupType (min 4 chars)") },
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
                        onClick = {
                            if (setupSecret.length < 4) authError = "Minimum 4 characters required."
                            else if (setupSecret != setupConfirm) authError = "Entries do not match."
                            else {
                                viewModel.setupAppVaultCredential(setupType, setupSecret)
                                setupSecret = ""; setupConfirm = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp).heightIn(min = 48.dp).testTag("vault_create_btn")
                    ) { Text("Create Encrypted Locker") }

                    if (bioCap.strongBiometricAvailable || bioCap.deviceCredentialAvailable) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { triggerBiometricPrompt() }) {
                            Text("Or Unlock Directly via Device Biometrics")
                        }
                    }
                }
            }
        } else {
            // Unlocked Private Locker Contents
            val vaultTotalBytes by produceState(initialValue = 0L, key1 = vaultItems) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    viewModel.vaultEngine.totalVaultSizeBytes()
                }
            }
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "${vaultItems.size} encrypted item(s) • ${formatFileSize(vaultTotalBytes)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        TextButton(onClick = { showImportPicker = true }) { Text("+ Lock Media") }
                    }
                }

                if (vaultItems.isEmpty()) {
                    EmptyGalleryState(
                        icon = Icons.Outlined.Lock,
                        title = "Private Locker Is Empty",
                        subtitle = "Move sensitive photos or videos here to encrypt them locally with Android Keystore AES-256-GCM.",
                        primaryActionLabel = "Move Photos Into Vault",
                        onPrimaryAction = { showImportPicker = true },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(prefs.vaultGridColumns.coerceIn(2, 5)),
                        contentPadding = PaddingValues(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f).testTag("vault_items_grid")
                    ) {
                        items(vaultItems, key = { it.id }) { vItem ->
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
                                    .clip(RoundedCornerShape(10.dp))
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
                                        if (vItem.mimeType.startsWith("video/")) Icons.Filled.Videocam else Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.Center).size(28.dp)
                                    )
                                }
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = "Encrypted",
                                    tint = Color(0xFFF5B759),
                                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportPicker) {
        val picked = remember { mutableStateListOf<MediaItem>() }
        ModalBottomSheet(onDismissRequest = { showImportPicker = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Move to Private Locker", style = MaterialTheme.typography.titleLarge)
                    Button(
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            onMoveItemsIntoVault(picked.toList())
                            showImportPicker = false
                        }
                    ) { Text("Encrypt (${picked.size})") }
                }
                Text(
                    "Encrypted copies are verified inside Private Locker before prompting Android to remove the public original.",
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
// 2. HIDDEN ALBUMS (Visibility Control — Distinct from Private Locker)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiddenAlbumsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit
) {
    val folderConfigs by viewModel.folderConfigs.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val hiddenFolders = remember(folderConfigs) { folderConfigs.filter { it.isHidden } }
    val hiddenItems = remember(allMedia) { allMedia.filter { it.isHidden && !it.isTrashed } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hidden Albums & Media") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Text(
                        "Hidden Albums only hide items from Lumina's timeline and album views. They are NOT encrypted. For AES-256 encryption, move sensitive files into Private Locker.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            if (hiddenFolders.isEmpty() && hiddenItems.isEmpty()) {
                item {
                    EmptyGalleryState(
                        icon = Icons.Outlined.VisibilityOff,
                        title = "Nothing Hidden",
                        subtitle = "Hidden device folders and hidden photos will appear here for easy one-tap restore."
                    )
                }
            } else {
                if (hiddenFolders.isNotEmpty()) {
                    item { Text("Hidden Folders (${hiddenFolders.size})", style = MaterialTheme.typography.titleMedium) }
                    items(hiddenFolders, key = { it.bucketId }) { fc ->
                        ListItem(
                            headlineContent = { Text("Folder ID: ${fc.bucketId}") },
                            trailingContent = {
                                TextButton(onClick = { viewModel.toggleFolderHidden(fc.bucketId, false) }) { Text("Unhide") }
                            }
                        )
                    }
                }
                if (hiddenItems.isNotEmpty()) {
                    item { Text("Hidden Media (${hiddenItems.size})", style = MaterialTheme.typography.titleMedium) }
                    items(hiddenItems, key = { it.id }) { item ->
                        ListItem(
                            leadingContent = {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                                )
                            },
                            headlineContent = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = {
                                TextButton(onClick = { viewModel.toggleHiddenMedia(item, false) }) { Text("Unhide") }
                            }
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. CLEANUP SUGGESTIONS (Strict Review-Before-Delete)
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
    val tabs = listOf("Exact Dupes", "Similar", "Large Videos", "Old Shots", "Cache")

    LaunchedEffect(Unit) {
        if (!state.isScanning && state.exactDuplicates.isEmpty() && state.largeVideos.isEmpty()) {
            viewModel.runCleanupScan()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Cleanup Suggestions")
                        Text(
                            "Review-before-delete • Favorites protected",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cleanup_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.runCleanupScan() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Rescan duplicates")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 12.dp) {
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
                        EmptyGalleryState(Icons.Outlined.CheckCircle, "No Exact Duplicates", "SHA-256 local byte comparison found zero exact duplicates.", modifier = Modifier.weight(1f))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                            items(state.exactDuplicates, key = { it.groupId }) { grp ->
                                DuplicateGroupCard(
                                    title = "${grp.items.size} Identical Files",
                                    subtitle = "Best kept automatically • Recover ${formatFileSize(grp.recoverableBytes)}",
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
                        EmptyGalleryState(Icons.Outlined.BurstMode, "No Similar Bursts Found", "Perceptual dHash analysis did not find near-duplicate shots.", modifier = Modifier.weight(1f))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                            items(state.similarGroups, key = { it.groupId }) { grp ->
                                DuplicateGroupCard(
                                    title = "${grp.items.size} Visually Similar Shots",
                                    subtitle = "Sharpest/highest-res suggested to keep • ~${formatFileSize(grp.recoverableBytes)}",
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
                        EmptyGalleryState(Icons.Outlined.Movie, "No Large Videos (25 MB+)", "Your video library is already lean.", modifier = Modifier.weight(1f))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            items(state.largeVideos, key = { it.id }) { vid ->
                                ListItem(
                                    leadingContent = {
                                        AsyncImage(model = vid.uri, contentDescription = vid.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)))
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
                        EmptyGalleryState(Icons.Outlined.Screenshot, "No Old Screenshots", "No screenshots older than 30 days found.", modifier = Modifier.weight(1f))
                    } else {
                        Column(modifier = Modifier.weight(1f).padding(14.dp)) {
                            Button(
                                onClick = { onRequestTrash(state.oldScreenshots) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Review & Trash ${state.oldScreenshots.size} Old Screenshots") }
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
                        Text("Safe App Cache", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Current temporary thumbnail & export cache: ${formatFileSize(stats.appCacheBytes)}. Clearing cache never touches original photos or Private Locker files.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { viewModel.clearSafeCache() }) { Text("Clear Safe Cache Now") }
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
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(enabled = extras.isNotEmpty(), onClick = { onTrashExtras(extras) }) {
                    Text("Trash ${extras.size}")
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item ->
                    val isKeep = item.id == keepId
                    Box(modifier = Modifier.size(84.dp).clip(RoundedCornerShape(10.dp))) {
                        AsyncImage(model = item.uri, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Surface(
                            color = if (isKeep) Color(0xFF1F6F54) else Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                        ) {
                            Text(
                                if (isKeep) "KEEP" else formatFileSize(item.sizeBytes),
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
// 4. RECENTLY DELETED (Android MediaStore Trash Recovery & Permanent Delete)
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
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Recently Deleted")
                        Text("${trashed.size} item(s) • Android system Trash", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (trashed.isNotEmpty()) {
                        TextButton(onClick = { onRestoreTrashed(trashed) }) { Text("Restore All") }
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
                icon = Icons.Outlined.DeleteSweep,
                title = "Recently Deleted Is Empty",
                subtitle = "Items moved to Trash stay recoverable for 30 days via Android MediaStore before permanent deletion.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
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
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                            )
                        },
                        headlineContent = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(formatFileSize(item.sizeBytes)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { onRestoreTrashed(listOf(item)) }) {
                                    Icon(Icons.Filled.RestoreFromTrash, contentDescription = "Restore", tint = MaterialTheme.colorScheme.secondary)
                                }
                                IconButton(onClick = { onPermanentDelete(listOf(item)) }) {
                                    Icon(Icons.Filled.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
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
// 5. STORAGE INFORMATION DASHBOARD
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
        topBar = {
            TopAppBar(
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
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                        Text("Total Gallery Media", style = MaterialTheme.typography.labelLarge)
                        Text(formatFileSize(stats.totalBytes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("${stats.photoCount} photos • ${stats.videoCount} videos", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onOpenCleanup) { Text("Cleanup Suggestions") }
                            OutlinedButton(onClick = { viewModel.clearSafeCache() }) { Text("Clear Cache (${formatFileSize(stats.appCacheBytes)})") }
                        }
                    }
                }
            }

            item {
                Text("Category Breakdown", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                StorageBarRow("Photos", stats.photoBytes, totalSafe, Color(0xFFF5B759))
                StorageBarRow("Videos", stats.videoBytes, totalSafe, Color(0xFF2CC2B8))
                StorageBarRow("Screenshots", stats.screenshotBytes, totalSafe, Color(0xFFE56B5B))
                StorageBarRow("Motion Photos", stats.motionPhotoBytes, totalSafe, Color(0xFF7B9DFF))
                StorageBarRow("Private Locker (Encrypted)", stats.privateLockerBytes, totalSafe, Color(0xFFC084FC))
                StorageBarRow("Recently Deleted", stats.recentlyDeletedBytes, totalSafe, Color(0xFFFF8A65))
                StorageBarRow("Local Index & Cache", stats.localIndexBytes + stats.appCacheBytes, totalSafe, Color(0xFF94A3B8))
            }

            if (stats.folderBreakdown.isNotEmpty()) {
                item { Text("Largest Folders", style = MaterialTheme.typography.titleMedium) }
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
            Text(formatFileSize(bytes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction },
            color = color,
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
        )
    }
}

// =========================================================================
// 6. SIDE-BY-SIDE IMAGE COMPARATOR (2–4 Photos Synchronized Zoom)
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF10131B), titleContentColor = Color.White),
                title = { Text("Compare (${items.size} Photos)") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                },
                actions = {
                    TextButton(onClick = { syncScale = 1f; syncOffset = Offset.Zero }) { Text("Reset Zoom") }
                }
            )
        }
    ) { padding ->
        if (items.size < 2) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Select 2–4 photos from the gallery to compare side-by-side.", color = Color.White)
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
                            .background(Color(0xFF161A22))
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
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "${item.width}×${item.height} • ${formatFileSize(item.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                            Row {
                                IconButton(onClick = { viewModel.toggleFavorite(item) }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        if (item.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Favorite",
                                        tint = if (item.isFavorite) Color(0xFFFF6B6B) else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { onRequestTrash(listOf(item)) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Trash", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
