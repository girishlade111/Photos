package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.MediaItem
import com.example.ui.components.CreateActionBottomSheet
import com.example.ui.components.LuminaFloatingNavBar
import com.example.ui.navigation.LuminaRoutes
import com.example.ui.screens.*
import com.example.ui.theme.LuminaTheme
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val viewModel: LuminaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialRoute = resolveShortcutRoute(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsState()
            val hasPermission by viewModel.hasMediaPermission.collectAsState()
            val isPartialAccess by viewModel.isPartialAccess.collectAsState()
            val statusBanner by viewModel.statusBanner.collectAsState()
            val allMedia by viewModel.allMedia.collectAsState()

            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route ?: LuminaRoutes.PHOTOS
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            var showCreateSheet by remember { mutableStateOf(false) }
            var showQuickNewAlbumDialog by remember { mutableStateOf(false) }
            var quickAlbumName by remember { mutableStateOf("") }
            var customModelTypePending by remember { mutableStateOf("TEXT") }

            // Enforce FLAG_SECURE dynamically while inside Unified Private Album
            LaunchedEffect(currentRoute, prefs.vaultScreenshotProtection) {
                if (currentRoute == LuminaRoutes.PRIVATE_ALBUM && prefs.vaultScreenshotProtection) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Show global toast/snackbar banners
            LaunchedEffect(statusBanner) {
                statusBanner?.let { msg ->
                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                    viewModel.dismissBanner()
                }
            }

            // Runtime Media Permissions (Android 14+ Partial Photo Access supported cleanly)
            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) {
                checkAndSyncMediaPermissions()
            }

            // Zero-Permission Android Photo Picker
            val photoPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
            ) { uris ->
                if (uris.isNotEmpty()) {
                    viewModel.importPickedMedia(uris)
                }
            }

            // Android 11+ MediaStore Trash / Restore / Permanent Delete IntentSender launcher
            val mediaStoreIntentLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartIntentSenderForResult()
            ) { res ->
                if (res.resultCode == RESULT_OK) {
                    viewModel.refreshLibrary()
                }
            }

            // SAF Folder Picker for Local / External SD / USB Backup
            val safBackupFolderLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { treeUri ->
                if (treeUri != null) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            treeUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }
                    viewModel.updatePreferences { it.copy(localBackupTreeUri = treeUri.toString()) }
                    viewModel.showBanner("Local backup destination folder saved.")
                }
            }

            // SAF JSON Picker for Local Catalog Migration Import
            val migrationImportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val msg = viewModel.externalEngine.importLocalCatalogMigrationJson(uri)
                        viewModel.showBanner(msg)
                    }
                }
            }

            // SAF Picker for Custom Local GGUF Model Import
            val customModelPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val fileName = resolveDisplayName(uri) ?: "custom_model.gguf"
                    viewModel.importCustomLocalModel(uri, fileName, customModelTypePending)
                }
            }

            fun requestMediaPermissions() {
                val perms = when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                    )
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                        Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VIDEO
                    )
                    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                runCatching { permissionLauncher.launch(perms) }
                    .onFailure { viewModel.showBanner("Unable to open system permission dialog.") }
            }

            // Direct first launch: automatically request media permission once if not already granted
            LaunchedEffect(hasPermission, prefs.hasPromptedPermissionOnce) {
                if (!hasPermission && !prefs.hasPromptedPermissionOnce) {
                    viewModel.updatePreferences { it.copy(hasPromptedPermissionOnce = true) }
                    requestMediaPermissions()
                }
            }

            fun launchPhotoPicker() {
                runCatching {
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }.onFailure {
                    viewModel.showBanner("System Photo Picker is unavailable on this device.")
                }
            }

            fun requestTrashMedia(items: List<MediaItem>, trash: Boolean) {
                val uris = items.map { it.uri }.filter { it.scheme == "content" }
                if (uris.isEmpty()) return
                val pi = viewModel.mediaRepo.createTrashIntent(uris, trash)
                if (pi != null) {
                    runCatching {
                        mediaStoreIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }.onFailure {
                        viewModel.showBanner("Unable to launch Android Trash confirmation.")
                    }
                } else {
                    viewModel.showBanner("Android 11+ MediaStore Trash requires system confirmation.")
                }
            }

            fun requestPermanentDelete(items: List<MediaItem>) {
                val uris = items.map { it.uri }.filter { it.scheme == "content" }
                if (uris.isEmpty()) return
                val pi = viewModel.mediaRepo.createPermanentDeleteIntent(uris)
                if (pi != null) {
                    runCatching {
                        mediaStoreIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }.onFailure {
                        viewModel.showBanner("Unable to launch Android delete confirmation.")
                    }
                }
            }

            fun moveItemsToPrivateVault(items: List<MediaItem>) {
                items.forEach { item ->
                    viewModel.importToPrivateLocker(item) { publicUri ->
                        val pi = viewModel.mediaRepo.createPermanentDeleteIntent(listOf(publicUri))
                        if (pi != null) {
                            runCatching {
                                mediaStoreIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                            }
                        }
                    }
                }
            }

            fun navigatePrimaryTab(route: String) {
                navController.navigate(route) {
                    popUpTo(LuminaRoutes.PHOTOS) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            val primaryRoutes = setOf(LuminaRoutes.PHOTOS, LuminaRoutes.ALBUMS, LuminaRoutes.SEARCH)
            val showTopLevelNav = currentRoute in primaryRoutes

            LuminaTheme(
                themePreference = prefs.themePreference,
                accentMode = prefs.accentMode,
                curatedAccent = prefs.curatedAccent,
                customAccentArgb = prefs.customAccentArgb,
                dynamicColor = prefs.dynamicColors
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = if (showTopLevelNav && !useNavRail) Modifier.padding(bottom = 84.dp) else Modifier
                            )
                        }
                    ) { _ ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                if (showTopLevelNav && useNavRail) {
                                    LuminaNavRail(
                                        currentRoute = currentRoute,
                                        onNavigate = ::navigatePrimaryTab,
                                        onOpenCreate = { showCreateSheet = true }
                                    )
                                }

                                NavHost(
                                    navController = navController,
                                    startDestination = initialRoute,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                ) {
                                    composable(LuminaRoutes.PHOTOS) {
                                        PhotosScreen(
                                            viewModel = viewModel,
                                            hasPermission = hasPermission,
                                            isPartialAccess = isPartialAccess,
                                            onRequestPermission = ::requestMediaPermissions,
                                            onLaunchPhotoPicker = ::launchPhotoPicker,
                                            onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) },
                                            onOpenAlbumDetail = { id, title -> navController.navigate(LuminaRoutes.albumDetail(id, title)) },
                                            onOpenSettings = { navController.navigate(LuminaRoutes.SETTINGS) },
                                            onOpenBackup = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                            onOpenCompare = { navController.navigate(LuminaRoutes.IMAGE_COMPARE) },
                                            onRequestTrash = { list -> requestTrashMedia(list, trash = true) },
                                            onMoveToVault = ::moveItemsToPrivateVault,
                                            onPrivateShare = {}
                                        )
                                    }

                                    composable(LuminaRoutes.ALBUMS) {
                                        AlbumsScreen(
                                            viewModel = viewModel,
                                            onOpenAlbumDetail = { id, title -> navController.navigate(LuminaRoutes.albumDetail(id, title)) },
                                            onOpenMapAlbum = { navController.navigate(LuminaRoutes.MAP_ALBUM) },
                                            onOpenPeoplePets = { navController.navigate(LuminaRoutes.PEOPLE_PETS) },
                                            onOpenSmartCategories = { navController.navigate(LuminaRoutes.SMART_CATEGORIES) },
                                            onOpenMemories = { navController.navigate(LuminaRoutes.MEMORIES) },
                                            onOpenCreations = { navController.navigate(LuminaRoutes.CREATIONS) },
                                            onOpenDocuments = { navController.navigate(LuminaRoutes.DOCUMENTS) },
                                            onOpenPrivateAlbum = { navController.navigate(LuminaRoutes.PRIVATE_ALBUM) },
                                            onOpenCleanup = { navController.navigate(LuminaRoutes.CLEANUP) },
                                            onOpenRecentlyDeleted = { navController.navigate(LuminaRoutes.RECENTLY_DELETED) },
                                            onOpenBackupCenter = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                            onOpenStorageInfo = { navController.navigate(LuminaRoutes.STORAGE_INFO) },
                                            onOpenSettings = { navController.navigate(LuminaRoutes.SETTINGS) },
                                            onOpenOrgHistory = { navController.navigate(LuminaRoutes.ORG_HISTORY) }
                                        )
                                    }

                                    composable(LuminaRoutes.SEARCH) {
                                        SearchScreen(
                                            viewModel = viewModel,
                                            onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) },
                                            onOpenDocuments = { navController.navigate(LuminaRoutes.DOCUMENTS) },
                                            onOpenPeoplePets = { navController.navigate(LuminaRoutes.PEOPLE_PETS) }
                                        )
                                    }

                                    composable(LuminaRoutes.CREATE) {
                                        CreateScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenPhotoEditor = { id -> navController.navigate(LuminaRoutes.photoEditor(id)) },
                                            onOpenVideoEditor = { id -> navController.navigate(LuminaRoutes.videoEditor(id)) }
                                        )
                                    }

                                    composable(LuminaRoutes.CREATIONS) {
                                        CreationsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) },
                                            onOpenCreateStudio = { navController.navigate(LuminaRoutes.CREATE) }
                                        )
                                    }

                                    composable(LuminaRoutes.DOCUMENTS) {
                                        DocumentsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) }
                                        )
                                    }

                                    composable(LuminaRoutes.LOCAL_MODELS) {
                                        LocalModelsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onPickCustomGguf = { modelType ->
                                                customModelTypePending = modelType
                                                runCatching { customModelPickerLauncher.launch(arrayOf("*/*")) }
                                                    .onFailure { viewModel.showBanner("No file picker available on this device.") }
                                            }
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.ALBUM_DETAIL,
                                        arguments = listOf(
                                            navArgument("albumId") { type = NavType.StringType },
                                            navArgument("title") { type = NavType.StringType }
                                        )
                                    ) { backStack ->
                                        val albumId = Uri.decode(backStack.arguments?.getString("albumId") ?: "pinned_recent")
                                        val title = Uri.decode(backStack.arguments?.getString("title") ?: "Album")
                                        AlbumDetailScreen(
                                            albumId = albumId,
                                            title = title,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenViewer = { mid, key -> navController.navigate(LuminaRoutes.viewer(mid, key)) },
                                            onRequestTrash = { list -> requestTrashMedia(list, trash = true) }
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.VIEWER,
                                        arguments = listOf(
                                            navArgument("mediaId") { type = NavType.LongType },
                                            navArgument("albumKey") { type = NavType.StringType }
                                        )
                                    ) { backStack ->
                                        val mediaId = backStack.arguments?.getLong("mediaId") ?: 0L
                                        val albumKey = Uri.decode(backStack.arguments?.getString("albumKey") ?: "all")
                                        MediaViewerScreen(
                                            initialMediaId = mediaId,
                                            albumKey = albumKey,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenPhotoEditor = { id -> navController.navigate(LuminaRoutes.photoEditor(id)) },
                                            onOpenVideoEditor = { id -> navController.navigate(LuminaRoutes.videoEditor(id)) },
                                            onRequestTrash = { list -> requestTrashMedia(list, trash = true) },
                                            onMoveToVault = ::moveItemsToPrivateVault
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.PHOTO_EDITOR,
                                        arguments = listOf(navArgument("mediaId") { type = NavType.LongType })
                                    ) { backStack ->
                                        val mediaId = backStack.arguments?.getLong("mediaId") ?: 0L
                                        PhotoEditorScreen(
                                            mediaId = mediaId,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.VIDEO_EDITOR,
                                        arguments = listOf(navArgument("mediaId") { type = NavType.LongType })
                                    ) { backStack ->
                                        val mediaId = backStack.arguments?.getLong("mediaId") ?: 0L
                                        VideoEditorScreen(
                                            mediaId = mediaId,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable(LuminaRoutes.MAP_ALBUM) {
                                        MapAlbumScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) }
                                        )
                                    }

                                    composable(LuminaRoutes.PEOPLE_PETS) {
                                        PeoplePetsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenAlbumDetail = { id, title -> navController.navigate(LuminaRoutes.albumDetail(id, title)) }
                                        )
                                    }

                                    composable(LuminaRoutes.SMART_CATEGORIES) {
                                        SmartCategoriesScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenAlbumDetail = { id, title -> navController.navigate(LuminaRoutes.albumDetail(id, title)) }
                                        )
                                    }

                                    composable(LuminaRoutes.MEMORIES) {
                                        MemoriesScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenMemoryStory = { memId -> navController.navigate(LuminaRoutes.memoryStory(memId)) }
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.MEMORY_STORY,
                                        arguments = listOf(navArgument("memoryId") { type = NavType.StringType })
                                    ) { backStack ->
                                        val memId = Uri.decode(backStack.arguments?.getString("memoryId") ?: "")
                                        MemoryStoryScreen(
                                            memoryId = memId,
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable(LuminaRoutes.PRIVATE_ALBUM) {
                                        PrivateAlbumScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onMoveItemsIntoVault = ::moveItemsToPrivateVault
                                        )
                                    }

                                    composable(LuminaRoutes.CLEANUP) {
                                        CleanupScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onRequestTrash = { list -> requestTrashMedia(list, trash = true) }
                                        )
                                    }

                                    composable(LuminaRoutes.RECENTLY_DELETED) {
                                        RecentlyDeletedScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onRestoreTrashed = { list -> requestTrashMedia(list, trash = false) },
                                            onPermanentDelete = ::requestPermanentDelete
                                        )
                                    }

                                    composable(LuminaRoutes.STORAGE_INFO) {
                                        StorageInfoScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenCleanup = { navController.navigate(LuminaRoutes.CLEANUP) }
                                        )
                                    }

                                    composable(LuminaRoutes.IMAGE_COMPARE) {
                                        ImageCompareScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onRequestTrash = { list -> requestTrashMedia(list, trash = true) }
                                        )
                                    }

                                    composable(LuminaRoutes.BACKUP_CENTER) {
                                        BackupCenterScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onPickLocalBackupFolder = {
                                                runCatching { safBackupFolderLauncher.launch(null) }
                                                    .onFailure { viewModel.showBanner("No folder picker available on this device.") }
                                            },
                                            onPickMigrationJsonImport = {
                                                runCatching { migrationImportLauncher.launch(arrayOf("application/json")) }
                                                    .onFailure { viewModel.showBanner("No file picker available on this device.") }
                                            }
                                        )
                                    }

                                    composable(LuminaRoutes.SETTINGS) {
                                        SettingsScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() },
                                            onOpenSubpage = { section -> navController.navigate(LuminaRoutes.settingsSubpage(section)) },
                                            onOpenBackupCenter = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                            onOpenStorageInfo = { navController.navigate(LuminaRoutes.STORAGE_INFO) },
                                            onOpenLocalModels = { navController.navigate(LuminaRoutes.LOCAL_MODELS) }
                                        )
                                    }

                                    composable(
                                        route = LuminaRoutes.SETTINGS_SUBPAGE,
                                        arguments = listOf(navArgument("section") { type = NavType.StringType })
                                    ) { backStack ->
                                        val section = Uri.decode(backStack.arguments?.getString("section") ?: "appearance")
                                        SettingsSubpageScreen(
                                            section = section,
                                            viewModel = viewModel,
                                            hasPermission = hasPermission,
                                            isPartialAccess = isPartialAccess,
                                            onBack = { navController.popBackStack() },
                                            onRequestPermission = ::requestMediaPermissions,
                                            onOpenPrivateAlbum = { navController.navigate(LuminaRoutes.PRIVATE_ALBUM) },
                                            onOpenBackupCenter = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                            onOpenStorageInfo = { navController.navigate(LuminaRoutes.STORAGE_INFO) },
                                            onOpenLocalModels = { navController.navigate(LuminaRoutes.LOCAL_MODELS) }
                                        )
                                    }

                                    composable(LuminaRoutes.ORG_HISTORY) {
                                        OrgHistoryScreen(
                                            viewModel = viewModel,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }
                            }

                            // Floating OnePlus-style 3-tab pill + compact '+' Create button
                            if (showTopLevelNav && !useNavRail) {
                                LuminaFloatingNavBar(
                                    currentRoute = currentRoute,
                                    onSelectTab = ::navigatePrimaryTab,
                                    onOpenCreateSheet = { showCreateSheet = true },
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                )
                            }
                        }
                    }

                    if (showCreateSheet) {
                        CreateActionBottomSheet(
                            onDismiss = { showCreateSheet = false },
                            onActionSelected = { action ->
                                when (action) {
                                    "new_album" -> showQuickNewAlbumDialog = true
                                    "edit_photo" -> {
                                        val firstPhoto = allMedia.firstOrNull { !it.isVideo && !it.isTrashed && !it.isHidden }
                                        if (firstPhoto != null) {
                                            navController.navigate(LuminaRoutes.photoEditor(firstPhoto.id))
                                        } else {
                                            viewModel.showBanner("No photos available to edit yet.")
                                        }
                                    }
                                    "edit_video" -> {
                                        val firstVideo = allMedia.firstOrNull { it.isVideo && !it.isTrashed && !it.isHidden }
                                        if (firstVideo != null) {
                                            navController.navigate(LuminaRoutes.videoEditor(firstVideo.id))
                                        } else {
                                            viewModel.showBanner("No videos available to edit yet.")
                                        }
                                    }
                                    else -> navController.navigate(LuminaRoutes.CREATE)
                                }
                            }
                        )
                    }

                    if (showQuickNewAlbumDialog) {
                        AlertDialog(
                            onDismissRequest = { showQuickNewAlbumDialog = false },
                            title = { Text("New album") },
                            text = {
                                OutlinedTextField(
                                    value = quickAlbumName,
                                    onValueChange = { quickAlbumName = it },
                                    label = { Text("Album name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            confirmButton = {
                                Button(onClick = {
                                    if (quickAlbumName.isNotBlank()) {
                                        viewModel.createVirtualAlbum(quickAlbumName)
                                        quickAlbumName = ""
                                        showQuickNewAlbumDialog = false
                                    }
                                }) { Text("Create") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showQuickNewAlbumDialog = false }) { Text("Cancel") }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkVaultTimeout()
        checkAndSyncMediaPermissions()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun checkAndSyncMediaPermissions() {
        val fullGranted = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            }
            else -> {
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            }
        }
        val partialGranted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !fullGranted &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED

        viewModel.updatePermissionState(granted = fullGranted || partialGranted, partial = partialGranted)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun resolveShortcutRoute(intent: Intent?): String {
        val key = intent?.getStringExtra("lumina_shortcut")
            ?: intent?.getStringExtra("shortcut_route")
        return when (key) {
            "search" -> LuminaRoutes.SEARCH
            "albums" -> LuminaRoutes.ALBUMS
            "create" -> LuminaRoutes.CREATE
            "favorites" -> LuminaRoutes.albumDetail("pinned_favorites", "Favorites")
            "recent" -> LuminaRoutes.albumDetail("pinned_recent", "Recent")
            "camera" -> LuminaRoutes.albumDetail("pinned_camera", "Camera")
            else -> LuminaRoutes.PHOTOS
        }
    }
}

private data class RailTabSpec(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val railNavTabs = listOf(
    RailTabSpec(LuminaRoutes.PHOTOS, "Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    RailTabSpec(LuminaRoutes.ALBUMS, "Albums", Icons.Filled.Folder, Icons.Outlined.Folder),
    RailTabSpec(LuminaRoutes.SEARCH, "Search", Icons.Filled.Search, Icons.Outlined.Search)
)

@Composable
private fun LuminaNavRail(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    onOpenCreate: () -> Unit
) {
    NavigationRail(
        header = {
            FloatingActionButton(
                onClick = onOpenCreate,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("nav_create_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Create")
            }
        },
        modifier = Modifier.testTag("lumina_nav_rail")
    ) {
        Spacer(Modifier.height(12.dp))
        railNavTabs.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationRailItem(
                selected = selected,
                onClick = { onNavigate(tab.route) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label
                    )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_${tab.route}")
            )
        }
    }
}
