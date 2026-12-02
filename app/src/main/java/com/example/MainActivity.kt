package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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

            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route ?: LuminaRoutes.PHOTOS
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            // Enforce FLAG_SECURE dynamically while inside Private Locker
            LaunchedEffect(currentRoute, prefs.vaultScreenshotProtection) {
                if (currentRoute == LuminaRoutes.PRIVATE_LOCKER && prefs.vaultScreenshotProtection) {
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

            val primaryRoutes = setOf(LuminaRoutes.PHOTOS, LuminaRoutes.ALBUMS, LuminaRoutes.SEARCH, LuminaRoutes.CREATE)
            val showTopLevelNav = currentRoute in primaryRoutes

            LuminaTheme(
                themePreference = prefs.themePreference,
                dynamicColor = prefs.dynamicColors
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (showTopLevelNav && !useNavRail) {
                                LuminaBottomBar(
                                    currentRoute = currentRoute,
                                    onNavigate = { route ->
                                        navController.navigate(route) {
                                            popUpTo(LuminaRoutes.PHOTOS) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Row(modifier = Modifier.fillMaxSize().padding(bottom = if (showTopLevelNav && !useNavRail) innerPadding.calculateBottomPadding() else 0.dp)) {
                            if (showTopLevelNav && useNavRail) {
                                LuminaNavRail(
                                    currentRoute = currentRoute,
                                    onNavigate = { route ->
                                        navController.navigate(route) {
                                            popUpTo(LuminaRoutes.PHOTOS) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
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
                                        onOpenPrivateLocker = { navController.navigate(LuminaRoutes.PRIVATE_LOCKER) },
                                        onOpenCleanup = { navController.navigate(LuminaRoutes.CLEANUP) },
                                        onOpenRecentlyDeleted = { navController.navigate(LuminaRoutes.RECENTLY_DELETED) },
                                        onOpenHiddenAlbums = { navController.navigate(LuminaRoutes.HIDDEN_ALBUMS) },
                                        onOpenBackupCenter = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                        onOpenStorageInfo = { navController.navigate(LuminaRoutes.STORAGE_INFO) },
                                        onOpenSettings = { navController.navigate(LuminaRoutes.SETTINGS) },
                                        onOpenOrgHistory = { navController.navigate(LuminaRoutes.ORG_HISTORY) }
                                    )
                                }

                                composable(LuminaRoutes.SEARCH) {
                                    SearchScreen(
                                        viewModel = viewModel,
                                        onOpenViewer = { id -> navController.navigate(LuminaRoutes.viewer(id, "all")) }
                                    )
                                }

                                composable(LuminaRoutes.CREATE) {
                                    CreateScreen(
                                        viewModel = viewModel,
                                        onOpenPhotoEditor = { id -> navController.navigate(LuminaRoutes.photoEditor(id)) },
                                        onOpenVideoEditor = { id -> navController.navigate(LuminaRoutes.videoEditor(id)) }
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

                                composable(LuminaRoutes.PRIVATE_LOCKER) {
                                    PrivateLockerScreen(
                                        viewModel = viewModel,
                                        onBack = { navController.popBackStack() },
                                        onMoveItemsIntoVault = ::moveItemsToPrivateVault
                                    )
                                }

                                composable(LuminaRoutes.HIDDEN_ALBUMS) {
                                    HiddenAlbumsScreen(
                                        viewModel = viewModel,
                                        onBack = { navController.popBackStack() }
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
                                        onOpenBackupCenter = { navController.navigate(LuminaRoutes.BACKUP_CENTER) },
                                        onOpenStorageInfo = { navController.navigate(LuminaRoutes.STORAGE_INFO) }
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

private data class NavTabSpec(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val primaryNavTabs = listOf(
    NavTabSpec(LuminaRoutes.PHOTOS, "Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    NavTabSpec(LuminaRoutes.ALBUMS, "Albums", Icons.Filled.CollectionsBookmark, Icons.Outlined.CollectionsBookmark),
    NavTabSpec(LuminaRoutes.SEARCH, "Search", Icons.Filled.Search, Icons.Outlined.Search),
    NavTabSpec(LuminaRoutes.CREATE, "Create", Icons.Filled.AutoFixHigh, Icons.Outlined.AutoFixHigh)
)

@Composable
private fun LuminaBottomBar(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    NavigationBar(modifier = Modifier.testTag("lumina_bottom_nav")) {
        primaryNavTabs.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(tab.route) },
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label
                    )
                },
                label = { Text(tab.label) },
                modifier = Modifier.testTag("nav_tab_${tab.route}")
            )
        }
    }
}

@Composable
private fun LuminaNavRail(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    NavigationRail(modifier = Modifier.testTag("lumina_nav_rail")) {
        Spacer(Modifier.height(12.dp))
        primaryNavTabs.forEach { tab ->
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
                modifier = Modifier.testTag("nav_rail_${tab.route}")
            )
        }
    }
}
