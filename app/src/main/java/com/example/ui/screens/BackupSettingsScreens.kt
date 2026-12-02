package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.AccentMode
import com.example.data.model.CuratedAccent
import com.example.data.model.GridLayoutStyle
import com.example.data.model.GridSpacingMode
import com.example.data.model.PrivateAlbumVisibility
import com.example.data.model.ThemePreference
import com.example.ui.components.SettingsRowItem
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =========================================================================
// 1. BACKUP & RESTORE CENTER
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupCenterScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onPickLocalBackupFolder: () -> Unit,
    onPickMigrationJsonImport: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsState()
    val records by viewModel.backupRecords.collectAsState()
    val backupStatus by viewModel.backupStatusMessage.collectAsState()
    val availability = remember { viewModel.externalEngine.inspectAvailability() }

    var showDriveConfigDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Backup & Restore") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("backup_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().padding(padding).testTag("backup_center_list")
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Backup overview", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Cloud backup is off by default. Private Album items are never included in ordinary cloud or local backups.\n" +
                                "Last backup: ${if (prefs.lastBackupTimestampMillis > 0) SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(prefs.lastBackupTimestampMillis)) else "Never"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            backupStatus?.let { statusMsg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            statusMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Local / External SD & USB Backup", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (prefs.localBackupTreeUri.isBlank()) "No folder selected" else "Destination folder ready",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onPickLocalBackupFolder, modifier = Modifier.weight(1f)) {
                                Text("Choose folder")
                            }
                            Button(
                                enabled = prefs.localBackupTreeUri.isNotBlank(),
                                onClick = { viewModel.runLocalBackupNow() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Back up now") }
                        }
                        if (prefs.localBackupTreeUri.isNotBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.restoreLocalBackupNow("SKIP") }, modifier = Modifier.weight(1f)) {
                                    Text("Restore (Skip)")
                                }
                                OutlinedButton(onClick = { viewModel.restoreLocalBackupNow("KEEP_BOTH") }, modifier = Modifier.weight(1f)) {
                                    Text("Restore (Both)")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.AddToDrive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Google Drive Backup", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (prefs.driveBackupEnabled && prefs.driveAccessToken.isNotBlank())
                                        "Connected (${prefs.driveAccountEmail.ifBlank { "OAuth" }}) · ${prefs.driveFolderName}"
                                    else if (prefs.offlineMode) "Unavailable in Offline Mode"
                                    else "Off by default",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        SettingSwitchRow("Wi-Fi only upload", prefs.driveWifiOnly) {
                            viewModel.updatePreferences { p -> p.copy(driveWifiOnly = it) }
                        }
                        SettingSwitchRow("Charging only", prefs.driveChargingOnly) {
                            viewModel.updatePreferences { p -> p.copy(driveChargingOnly = it) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showDriveConfigDialog = true }, modifier = Modifier.weight(1f)) {
                                Text(if (prefs.driveBackupEnabled) "Configure" else "Connect Drive")
                            }
                            if (prefs.driveBackupEnabled) {
                                Button(
                                    enabled = !prefs.offlineMode,
                                    onClick = { viewModel.runGoogleDriveBackupNow() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Sync now") }
                            }
                        }
                        if (prefs.driveBackupEnabled) {
                            TextButton(onClick = { viewModel.disconnectGoogleDrive() }) {
                                Text("Disconnect account")
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text("Google Photos", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(availability.googlePhotosDetail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (availability.googlePhotosInstalled && !prefs.offlineMode) {
                            OutlinedButton(onClick = {
                                val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
                                if (launch != null) {
                                    runCatching { context.startActivity(launch) }
                                        .onFailure { viewModel.showBanner("Unable to launch Google Photos.") }
                                }
                            }) { Text("Open Google Photos") }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Local catalog migration", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Export or import virtual albums, favorites, and manual tags as JSON. Private Album keys are never exported.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val file = viewModel.externalEngine.exportLocalCatalogMigrationJson()
                                        viewModel.showBanner("Exported catalog to ${file.name}")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Export JSON") }
                            OutlinedButton(onClick = onPickMigrationJsonImport, modifier = Modifier.weight(1f)) {
                                Text("Import JSON")
                            }
                        }
                    }
                }
            }

            if (records.isNotEmpty()) {
                item { Text("Recent activity (${records.size})", style = MaterialTheme.typography.titleMedium) }
                items(records.take(15), key = { it.recordKey }) { rec ->
                    ListItem(
                        headlineContent = { Text(rec.displayName, maxLines = 1) },
                        supportingContent = { Text("${rec.provider} · ${rec.status} · ${formatFileSize(rec.sizeBytes)}") }
                    )
                }
            }
        }
    }

    if (showDriveConfigDialog) {
        var email by remember { mutableStateOf(prefs.driveAccountEmail) }
        var folder by remember { mutableStateOf(prefs.driveFolderName) }
        var token by remember { mutableStateOf(prefs.driveAccessToken) }
        AlertDialog(
            onDismissRequest = { showDriveConfigDialog = false },
            title = { Text("Configure Google Drive") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Uploads directly from your device to Google Drive v3 API using an OAuth access token.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Account label or email") }, singleLine = true)
                    OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Drive folder") }, singleLine = true)
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("OAuth 2.0 Bearer Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(enabled = token.isNotBlank(), onClick = {
                    viewModel.updatePreferences {
                        it.copy(
                            driveBackupEnabled = true,
                            driveAccountEmail = email.trim(),
                            driveFolderName = folder.trim().ifBlank { "Lumina Gallery Backup" },
                            driveAccessToken = token.trim()
                        )
                    }
                    showDriveConfigDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDriveConfigDialog = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================
// 2. GOOGLE PHOTOS-STYLE 12-CATEGORY SETTINGS SCREEN
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenSubpage: (String) -> Unit,
    onOpenBackupCenter: () -> Unit,
    onOpenStorageInfo: () -> Unit,
    onOpenLocalModels: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsState()
    val stats by viewModel.storageStats.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("settings_list")
        ) {
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Palette,
                    title = "Appearance",
                    subtitle = "${prefs.themePreference.label} · ${prefs.accentMode.label}",
                    onClick = { onOpenSubpage("appearance") },
                    modifier = Modifier.testTag("settings_cat_appearance")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.GridView,
                    title = "Gallery Preferences",
                    subtitle = "${prefs.photosGridColumns} columns · ${prefs.sortOrder.label}",
                    onClick = { onOpenSubpage("gallery") },
                    modifier = Modifier.testTag("settings_cat_gallery")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.PlayCircleOutline,
                    title = "Media Playback",
                    subtitle = if (prefs.videoAutoplay) "Autoplay on" else "Autoplay off",
                    onClick = { onOpenSubpage("playback") },
                    modifier = Modifier.testTag("settings_cat_playback")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.AutoAwesomeMosaic,
                    title = "Smart Organization",
                    subtitle = "People, pets, categories, OCR, and duplicates",
                    onClick = { onOpenSubpage("organization") },
                    modifier = Modifier.testTag("settings_cat_organization")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.AutoStories,
                    title = "Memories",
                    subtitle = if (prefs.enableMemories) "Enabled" else "Paused",
                    onClick = { onOpenSubpage("memories") },
                    modifier = Modifier.testTag("settings_cat_memories")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Security,
                    title = "Privacy & Security",
                    subtitle = "Private Album (${prefs.privateAlbumVisibility.label}), Offline Mode",
                    onClick = { onOpenSubpage("privacy") },
                    modifier = Modifier.testTag("settings_cat_privacy")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.CloudUpload,
                    title = "Backup & Restore",
                    subtitle = if (prefs.driveBackupEnabled) "Google Drive connected" else "Local SAF and optional Drive",
                    onClick = onOpenBackupCenter,
                    modifier = Modifier.testTag("settings_cat_backup")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Memory,
                    title = "Local Models",
                    subtitle = "Optional compact GGUF models",
                    onClick = onOpenLocalModels,
                    modifier = Modifier.testTag("settings_cat_models")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Tune,
                    title = "Editing Preferences",
                    subtitle = "${prefs.editorDefaultFormat} · ${prefs.editorDefaultQuality}% quality",
                    onClick = { onOpenSubpage("editing") },
                    modifier = Modifier.testTag("settings_cat_editing")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Storage,
                    title = "Storage & Cache",
                    subtitle = "${formatFileSize(stats.totalBytes)} library · ${formatFileSize(stats.appCacheBytes)} cache",
                    onClick = onOpenStorageInfo,
                    modifier = Modifier.testTag("settings_cat_storage")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.AdminPanelSettings,
                    title = "Permissions",
                    subtitle = "Media access and Photo Picker",
                    onClick = { onOpenSubpage("permissions") },
                    modifier = Modifier.testTag("settings_cat_permissions")
                )
            }
            item {
                SettingsRowItem(
                    icon = Icons.Outlined.Info,
                    title = "About Lumina",
                    subtitle = "Version 2.0 · Local-first gallery",
                    onClick = { onOpenSubpage("about") },
                    modifier = Modifier.testTag("settings_cat_about")
                )
            }
        }
    }
}

// =========================================================================
// 3. DEDICATED SETTINGS SUBPAGES
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSubpageScreen(
    section: String,
    viewModel: LuminaViewModel,
    hasPermission: Boolean,
    isPartialAccess: Boolean,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenPrivateAlbum: () -> Unit,
    onOpenBackupCenter: () -> Unit,
    onOpenStorageInfo: () -> Unit,
    onOpenLocalModels: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsState()
    val title = when (section) {
        "appearance" -> "Appearance"
        "gallery" -> "Gallery Preferences"
        "playback" -> "Media Playback"
        "organization" -> "Smart Organization"
        "memories" -> "Memories"
        "privacy" -> "Privacy & Security"
        "editing" -> "Editing Preferences"
        "permissions" -> "Permissions"
        "about" -> "About Lumina"
        else -> "Settings"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("settings_subpage_$section")
        ) {
            when (section) {
                "appearance" -> {
                    item {
                        // Live Theme & Accent Preview Card
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Live preview", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    ) {
                                        Text(
                                            "Photos",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                        )
                                    }
                                    Button(onClick = {}, shape = CircleShape) { Text("Primary") }
                                    Switch(checked = true, onCheckedChange = {})
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Theme") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                ThemePreference.entries.forEach { mode ->
                                    FilterChip(
                                        selected = prefs.themePreference == mode,
                                        onClick = { viewModel.updatePreferences { it.copy(themePreference = mode) } },
                                        label = {
                                            Text(
                                                when (mode) {
                                                    ThemePreference.AMOLED -> "AMOLED"
                                                    else -> mode.label
                                                },
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Accent color") {
                            AccentMode.entries.forEach { mode ->
                                val enabled = mode != AccentMode.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = enabled) {
                                            viewModel.updatePreferences { it.copy(accentMode = mode) }
                                        }
                                        .padding(vertical = 6.dp)
                                ) {
                                    RadioButton(
                                        selected = prefs.accentMode == mode,
                                        enabled = enabled,
                                        onClick = { viewModel.updatePreferences { it.copy(accentMode = mode) } }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                                        if (mode == AccentMode.DYNAMIC && !enabled) {
                                            Text("Requires Android 12 or higher", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }

                            if (prefs.accentMode == AccentMode.CURATED) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    CuratedAccent.entries.forEach { preset ->
                                        val selected = prefs.curatedAccent == preset
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(Color(preset.previewHex))
                                                .border(
                                                    width = if (selected) 3.dp else 0.dp,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    shape = CircleShape
                                                )
                                                .clickable { viewModel.updatePreferences { it.copy(curatedAccent = preset) } }
                                                .testTag("accent_preset_${preset.name.lowercase()}")
                                        ) {
                                            if (selected) {
                                                Icon(Icons.Filled.Check, contentDescription = preset.label, tint = Color.White, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            if (prefs.accentMode == AccentMode.CUSTOM) {
                                Spacer(Modifier.height(8.dp))
                                val initial = Color(prefs.customAccentArgb)
                                var red by remember(prefs.customAccentArgb) { mutableFloatStateOf(initial.red) }
                                var green by remember(prefs.customAccentArgb) { mutableFloatStateOf(initial.green) }
                                var blue by remember(prefs.customAccentArgb) { mutableFloatStateOf(initial.blue) }
                                val previewColor = Color(red, green, blue, 1f)

                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(previewColor)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    )
                                    Text(
                                        "Custom accent preview (automatically contrast-adjusted for light and dark surfaces)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text("Red ${(red * 255).toInt()}", style = MaterialTheme.typography.labelSmall)
                                Slider(value = red, onValueChange = { red = it; viewModel.updatePreferences { p -> p.copy(customAccentArgb = Color(red, green, blue).toArgb()) } })
                                Text("Green ${(green * 255).toInt()}", style = MaterialTheme.typography.labelSmall)
                                Slider(value = green, onValueChange = { green = it; viewModel.updatePreferences { p -> p.copy(customAccentArgb = Color(red, green, blue).toArgb()) } })
                                Text("Blue ${(blue * 255).toInt()}", style = MaterialTheme.typography.labelSmall)
                                Slider(value = blue, onValueChange = { blue = it; viewModel.updatePreferences { p -> p.copy(customAccentArgb = Color(red, green, blue).toArgb()) } })
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Motion") {
                            SettingSwitchRow("Smooth animations", prefs.enableAnimations) {
                                viewModel.updatePreferences { p -> p.copy(enableAnimations = it) }
                            }
                            SettingSwitchRow("Reduce motion", prefs.reducedMotion) {
                                viewModel.updatePreferences { p -> p.copy(reducedMotion = it) }
                            }
                        }
                    }
                }

                "gallery" -> {
                    item {
                        SettingsSectionCard("Grid & display") {
                            Text("Grid layout", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GridLayoutStyle.entries.forEach { st ->
                                    FilterChip(
                                        selected = prefs.gridLayoutStyle == st,
                                        onClick = { viewModel.updatePreferences { it.copy(gridLayoutStyle = st) } },
                                        label = { Text(if (st == GridLayoutStyle.SQUARE) "Square" else "Original aspect") }
                                    )
                                }
                            }
                            Text("Grid spacing", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GridSpacingMode.entries.forEach { sp ->
                                    FilterChip(
                                        selected = prefs.gridSpacingMode == sp,
                                        onClick = { viewModel.updatePreferences { it.copy(gridSpacingMode = sp) } },
                                        label = { Text(sp.name.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }) }
                                    )
                                }
                            }
                            SettingSwitchRow("Show date headings", prefs.showDateHeadings) {
                                viewModel.updatePreferences { p -> p.copy(showDateHeadings = it) }
                            }
                            SettingSwitchRow("Show favorite badge", prefs.showFavoriteBadge) {
                                viewModel.updatePreferences { p -> p.copy(showFavoriteBadge = it) }
                            }
                            SettingSwitchRow("Show video duration", prefs.showVideoDurationBadge) {
                                viewModel.updatePreferences { p -> p.copy(showVideoDurationBadge = it) }
                            }
                            SettingSwitchRow("Show Motion Photo badge", prefs.showMotionPhotoBadge) {
                                viewModel.updatePreferences { p -> p.copy(showMotionPhotoBadge = it) }
                            }
                            SettingSwitchRow("Show filenames (1–3 columns)", prefs.showFilenames) {
                                viewModel.updatePreferences { p -> p.copy(showFilenames = it) }
                            }
                            SettingSwitchRow("Hide archived items from main timeline", prefs.excludeArchivedFromRecent) {
                                viewModel.updatePreferences { p -> p.copy(excludeArchivedFromRecent = it) }
                            }
                        }
                    }
                }

                "playback" -> {
                    item {
                        SettingsSectionCard("Video & motion playback") {
                            SettingSwitchRow("Autoplay videos", prefs.videoAutoplay) {
                                viewModel.updatePreferences { p -> p.copy(videoAutoplay = it) }
                            }
                            SettingSwitchRow("Mute videos by default", prefs.muteVideosByDefault) {
                                viewModel.updatePreferences { p -> p.copy(muteVideosByDefault = it) }
                            }
                            SettingSwitchRow("Loop videos", prefs.loopVideos) {
                                viewModel.updatePreferences { p -> p.copy(loopVideos = it) }
                            }
                            SettingSwitchRow("Autoplay Motion Photos", prefs.motionPhotoAutoplay) {
                                viewModel.updatePreferences { p -> p.copy(motionPhotoAutoplay = it) }
                            }
                            SettingSwitchRow("Autoplay animated GIFs", prefs.gifAutoplay) {
                                viewModel.updatePreferences { p -> p.copy(gifAutoplay = it) }
                            }
                        }
                    }
                }

                "organization" -> {
                    item {
                        SettingsSectionCard("Local organization") {
                            SettingSwitchRow("People face grouping", prefs.enableFaceGrouping) {
                                viewModel.updatePreferences { p -> p.copy(enableFaceGrouping = it) }
                            }
                            SettingSwitchRow("Pet grouping", prefs.enablePetGrouping) {
                                viewModel.updatePreferences { p -> p.copy(enablePetGrouping = it) }
                            }
                            SettingSwitchRow("Smart categories", prefs.enableSmartCategories) {
                                viewModel.updatePreferences { p -> p.copy(enableSmartCategories = it) }
                            }
                            SettingSwitchRow("Offline OCR & document classification", prefs.enableOcr) {
                                viewModel.updatePreferences { p -> p.copy(enableOcr = it) }
                            }
                            SettingSwitchRow("Duplicate & similar detection", prefs.enableSimilarDetection) {
                                viewModel.updatePreferences { p -> p.copy(enableSimilarDetection = it) }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { viewModel.rebuildLocalIndexes() }, modifier = Modifier.weight(1f)) {
                                    Text("Rebuild index")
                                }
                                OutlinedButton(onClick = { viewModel.eraseFaceData(isPet = false) }, modifier = Modifier.weight(1f)) {
                                    Text("Erase faces")
                                }
                            }
                        }
                    }
                }

                "memories" -> {
                    item {
                        SettingsSectionCard("Memories") {
                            SettingSwitchRow("Enable automatic Memories", prefs.enableMemories) {
                                viewModel.updatePreferences { p -> p.copy(enableMemories = it) }
                            }
                            Text(
                                "Memories are generated locally from your capture dates and locations.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                "privacy" -> {
                    item {
                        SettingsSectionCard("Private Album visibility") {
                            PrivateAlbumVisibility.entries.forEach { mode ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.updatePreferences { it.copy(privateAlbumVisibility = mode) } }
                                        .padding(vertical = 6.dp)
                                        .testTag("private_vis_${mode.name.lowercase()}")
                                ) {
                                    RadioButton(
                                        selected = prefs.privateAlbumVisibility == mode,
                                        onClick = { viewModel.updatePreferences { it.copy(privateAlbumVisibility = mode) } }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = onOpenPrivateAlbum,
                                modifier = Modifier.fillMaxWidth().testTag("settings_open_private_album")
                            ) {
                                Icon(Icons.Outlined.Lock, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Private Album")
                            }
                        }
                    }

                    item {
                        SettingsSectionCard("Security & offline privacy") {
                            SettingSwitchRow("Offline Mode (blocks all network activity)", prefs.offlineMode) {
                                viewModel.updatePreferences { p -> p.copy(offlineMode = it) }
                            }
                            SettingSwitchRow("Use biometrics / device lock for Private Album", prefs.vaultUseBiometrics) {
                                viewModel.updatePreferences { p -> p.copy(vaultUseBiometrics = it) }
                            }
                            SettingSwitchRow("Lock Private Album on background", prefs.vaultLockOnBackground) {
                                viewModel.updatePreferences { p -> p.copy(vaultLockOnBackground = it) }
                            }
                            SettingSwitchRow("Block screenshots inside Private Album", prefs.vaultScreenshotProtection) {
                                viewModel.updatePreferences { p -> p.copy(vaultScreenshotProtection = it) }
                            }
                            SettingSwitchRow("Protect favorites from cleanup", prefs.protectFavoritesFromCleanup) {
                                viewModel.updatePreferences { p -> p.copy(protectFavoritesFromCleanup = it) }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                "Note: Uninstalling Lumina or clearing app data permanently deletes items stored inside Private Album. Restore important items to your device gallery before uninstalling.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { viewModel.clearSearchHistory() }) {
                                Text("Clear search history")
                            }
                        }
                    }
                }

                "editing" -> {
                    item {
                        SettingsSectionCard("Export defaults") {
                            Text("Format: ${prefs.editorDefaultFormat}", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("JPEG", "PNG", "WEBP").forEach { fmt ->
                                    FilterChip(
                                        selected = prefs.editorDefaultFormat == fmt,
                                        onClick = { viewModel.updatePreferences { p -> p.copy(editorDefaultFormat = fmt) } },
                                        label = { Text(fmt) }
                                    )
                                }
                            }
                            Text("Quality: ${prefs.editorDefaultQuality}%", style = MaterialTheme.typography.bodyMedium)
                            Slider(
                                value = prefs.editorDefaultQuality.toFloat(),
                                onValueChange = { q -> viewModel.updatePreferences { it.copy(editorDefaultQuality = q.toInt()) } },
                                valueRange = 60f..100f
                            )
                            SettingSwitchRow("Preserve original photo when saving edits", prefs.editorPreserveOriginal) {
                                viewModel.updatePreferences { p -> p.copy(editorPreserveOriginal = it) }
                            }
                            SettingSwitchRow("Strip GPS coordinates on export", prefs.editorStripGpsOnExport) {
                                viewModel.updatePreferences { p -> p.copy(editorStripGpsOnExport = it) }
                            }
                        }
                    }
                }

                "permissions" -> {
                    item {
                        SettingsSectionCard("Media access") {
                            Text(
                                when {
                                    hasPermission && !isPartialAccess -> "Full photo and video access granted."
                                    isPartialAccess -> "Selected photos access granted (Android 14+)."
                                    else -> "Media access not granted yet."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = onRequestPermission) {
                                Text("Manage media permission")
                            }
                        }
                    }
                }

                "about" -> {
                    item {
                        SettingsSectionCard("Lumina") {
                            Text("Version 2.0", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Local-first Android photo and video gallery designed for fast browsing, private organization, and built-in editing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            TextButton(onClick = onOpenLocalModels) { Text("Manage Local Models") }
                            TextButton(onClick = onOpenBackupCenter) { Text("Backup & Restore") }
                            TextButton(onClick = onOpenStorageInfo) { Text("Storage Information") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// =========================================================================
// 4. ORGANIZATION HISTORY & UNDO LOG
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrgHistoryScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit
) {
    val history by viewModel.orgHistory.collectAsState()
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Activity History") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Recent favorite, archive, and album actions appear here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                items(history, key = { it.id }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        ListItem(
                            headlineContent = { Text(entry.summary) },
                            supportingContent = { Text(fmt.format(Date(entry.timestampMillis))) },
                            trailingContent = {
                                if (entry.canUndo && !entry.isUndone) {
                                    TextButton(onClick = { viewModel.undoOrgHistory(entry) }) { Text("Undo") }
                                } else if (entry.isUndone) {
                                    Text("Undone", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }
        }
    }
}
