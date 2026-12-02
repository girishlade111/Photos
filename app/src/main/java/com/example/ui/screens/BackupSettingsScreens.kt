package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemePreference
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =========================================================================
// 1. BACKUP & RESTORE CENTER (Local SAF, Direct Google Drive, Google Photos Handoff)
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
        topBar = {
            TopAppBar(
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
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Privacy-First Backup Rules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "• All cloud backups are disabled by default.\n" +
                                "• Private Locker encrypted files are NEVER included in ordinary cloud or local backups.\n" +
                                "• Last backup: ${if (prefs.lastBackupTimestampMillis > 0) SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(prefs.lastBackupTimestampMillis)) else "Never"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            backupStatus?.let { statusMsg ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(statusMsg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                    }
                }
            }

            // A. Local / External SD Card / USB SAF Backup
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Local / External SD & USB Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (prefs.localBackupTreeUri.isBlank()) "No destination folder chosen" else "SAF Folder Connected",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onPickLocalBackupFolder, modifier = Modifier.weight(1f)) {
                                Text("Choose Folder")
                            }
                            Button(
                                enabled = prefs.localBackupTreeUri.isNotBlank(),
                                onClick = { viewModel.runLocalBackupNow() },
                                modifier = Modifier.weight(1f)
                            ) { Text("Back Up Now") }
                        }
                        if (prefs.localBackupTreeUri.isNotBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.restoreLocalBackupNow("SKIP") }, modifier = Modifier.weight(1f)) {
                                    Text("Restore (Skip Existing)")
                                }
                                OutlinedButton(onClick = { viewModel.restoreLocalBackupNow("KEEP_BOTH") }, modifier = Modifier.weight(1f)) {
                                    Text("Restore (Keep Both)")
                                }
                            }
                        }
                    }
                }
            }

            // B. Direct Google Drive Backup (Optional, Off by Default)
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AddToDrive, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Google Drive Backup (Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (prefs.driveBackupEnabled && prefs.driveAccessToken.isNotBlank())
                                        "Connected (${prefs.driveAccountEmail.ifBlank { "OAuth Token" }}) → ${prefs.driveFolderName}"
                                    else if (prefs.offlineMode) "Blocked while Offline Mode is enabled"
                                    else "Disconnected • Off by default",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        SettingSwitchRow("Wi-Fi Only Upload", prefs.driveWifiOnly) {
                            viewModel.updatePreferences { p -> p.copy(driveWifiOnly = it) }
                        }
                        SettingSwitchRow("Charging Only", prefs.driveChargingOnly) {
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
                                ) { Text("Sync Now") }
                            }
                        }
                        if (prefs.driveBackupEnabled) {
                            TextButton(onClick = { viewModel.disconnectGoogleDrive() }) {
                                Text("Disconnect Account (Keeps Existing Drive Files)")
                            }
                        }
                    }
                }
            }

            // C. Google Photos Honest Handoff
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(10.dp))
                            Text("Google Photos Integration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(availability.googlePhotosDetail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (availability.googlePhotosInstalled && !prefs.offlineMode) {
                            OutlinedButton(onClick = {
                                val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
                                if (launch != null) {
                                    runCatching { context.startActivity(launch) }
                                        .onFailure { viewModel.showBanner("Unable to launch Google Photos.") }
                                }
                            }) { Text("Open Google Photos App") }
                        }
                    }
                }
            }

            // D. Local Catalog Migration (Virtual Albums, Favorites, Tags JSON)
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Local Library Migration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Export or import virtual albums, favorites, and manual tags as JSON. Excludes Private Locker keys & facial vectors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val file = viewModel.externalEngine.exportLocalCatalogMigrationJson()
                                        viewModel.showBanner("Exported local catalog to ${file.name}")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Export Catalog") }
                            OutlinedButton(onClick = onPickMigrationJsonImport, modifier = Modifier.weight(1f)) {
                                Text("Import JSON")
                            }
                        }
                    }
                }
            }

            if (records.isNotEmpty()) {
                item { Text("Recent Backup Activity (${records.size})", style = MaterialTheme.typography.titleMedium) }
                items(records.take(15), key = { it.recordKey }) { rec ->
                    ListItem(
                        headlineContent = { Text(rec.displayName, maxLines = 1) },
                        supportingContent = { Text("${rec.provider} • ${rec.status} • ${formatFileSize(rec.sizeBytes)}") }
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
            title = { Text("Configure Google Drive Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Uploads directly from your device to Google Drive v3 API using a Drive scope access token. No third-party backend is used.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Account Label / Email") }, singleLine = true)
                    OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text("Target Drive Folder") }, singleLine = true)
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("OAuth 2.0 Drive Bearer Token") },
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
                }) { Text("Save Connection") }
            },
            dismissButton = { TextButton(onClick = { showDriveConfigDialog = false }) { Text("Cancel") } }
        )
    }
}

// =========================================================================
// 2. SETTINGS SCREEN (Appearance, Playback, Privacy/Vault, Local Intelligence, Editor)
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onOpenBackupCenter: () -> Unit,
    onOpenStorageInfo: () -> Unit
) {
    val prefs by viewModel.preferences.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().padding(padding).testTag("settings_list")
        ) {
            // 1. Appearance & Grid
            item {
                SettingsGroupCard("Appearance & Theme") {
                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        ThemePreference.entries.forEach { t ->
                            FilterChip(
                                selected = prefs.themePreference == t,
                                onClick = { viewModel.updatePreferences { it.copy(themePreference = t) } },
                                label = { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    SettingSwitchRow("Material You Dynamic Colors (Android 12+)", prefs.dynamicColors) {
                        viewModel.updatePreferences { p -> p.copy(dynamicColors = it) }
                    }
                    SettingSwitchRow("Show Date Headings", prefs.showDateHeadings) {
                        viewModel.updatePreferences { p -> p.copy(showDateHeadings = it) }
                    }
                    SettingSwitchRow("Show Favorite Heart Badge", prefs.showFavoriteBadge) {
                        viewModel.updatePreferences { p -> p.copy(showFavoriteBadge = it) }
                    }
                    SettingSwitchRow("Show Video Duration Badge", prefs.showVideoDurationBadge) {
                        viewModel.updatePreferences { p -> p.copy(showVideoDurationBadge = it) }
                    }
                    SettingSwitchRow("Show Motion Photo Badge", prefs.showMotionPhotoBadge) {
                        viewModel.updatePreferences { p -> p.copy(showMotionPhotoBadge = it) }
                    }
                    SettingSwitchRow("Show Filenames on Tiles (1–3 col)", prefs.showFilenames) {
                        viewModel.updatePreferences { p -> p.copy(showFilenames = it) }
                    }
                    SettingSwitchRow("Smooth Animations", prefs.enableAnimations) {
                        viewModel.updatePreferences { p -> p.copy(enableAnimations = it) }
                    }
                }
            }

            // 2. Playback & Motion Photos
            item {
                SettingsGroupCard("Playback & Motion Photos") {
                    SettingSwitchRow("Autoplay Videos in Viewer", prefs.videoAutoplay) {
                        viewModel.updatePreferences { p -> p.copy(videoAutoplay = it) }
                    }
                    SettingSwitchRow("Mute Videos by Default", prefs.muteVideosByDefault) {
                        viewModel.updatePreferences { p -> p.copy(muteVideosByDefault = it) }
                    }
                    SettingSwitchRow("Loop Videos", prefs.loopVideos) {
                        viewModel.updatePreferences { p -> p.copy(loopVideos = it) }
                    }
                    SettingSwitchRow("Autoplay Motion Photos", prefs.motionPhotoAutoplay) {
                        viewModel.updatePreferences { p -> p.copy(motionPhotoAutoplay = it) }
                    }
                }
            }

            // 3. Privacy, Offline Mode & Private Locker
            item {
                SettingsGroupCard("Privacy & Security") {
                    SettingSwitchRow("Offline Privacy Mode (Disables all online features)", prefs.offlineMode) {
                        viewModel.updatePreferences { p -> p.copy(offlineMode = it) }
                    }
                    SettingSwitchRow("Use Biometrics for Private Locker", prefs.vaultUseBiometrics) {
                        viewModel.updatePreferences { p -> p.copy(vaultUseBiometrics = it) }
                    }
                    SettingSwitchRow("Lock Private Locker on Background", prefs.vaultLockOnBackground) {
                        viewModel.updatePreferences { p -> p.copy(vaultLockOnBackground = it) }
                    }
                    SettingSwitchRow("Block Screenshots Inside Private Locker", prefs.vaultScreenshotProtection) {
                        viewModel.updatePreferences { p -> p.copy(vaultScreenshotProtection = it) }
                    }
                    SettingSwitchRow("Protect Favorites from Cleanup Suggestions", prefs.protectFavoritesFromCleanup) {
                        viewModel.updatePreferences { p -> p.copy(protectFavoritesFromCleanup = it) }
                    }
                }
            }

            // 4. On-Device Intelligent Organization
            item {
                SettingsGroupCard("On-Device Intelligence (100% Local)") {
                    SettingSwitchRow("People Face Grouping", prefs.enableFaceGrouping) {
                        viewModel.updatePreferences { p -> p.copy(enableFaceGrouping = it) }
                    }
                    SettingSwitchRow("Pet Grouping", prefs.enablePetGrouping) {
                        viewModel.updatePreferences { p -> p.copy(enablePetGrouping = it) }
                    }
                    SettingSwitchRow("Smart Categories (Scenes, Food, Docs)", prefs.enableSmartCategories) {
                        viewModel.updatePreferences { p -> p.copy(enableSmartCategories = it) }
                    }
                    SettingSwitchRow("Offline OCR & QR Indexing", prefs.enableOcr) {
                        viewModel.updatePreferences { p -> p.copy(enableOcr = it) }
                    }
                    SettingSwitchRow("Automatic Local Memories", prefs.enableMemories) {
                        viewModel.updatePreferences { p -> p.copy(enableMemories = it) }
                    }
                    SettingSwitchRow("Duplicate & Similar Detection", prefs.enableSimilarDetection) {
                        viewModel.updatePreferences { p -> p.copy(enableSimilarDetection = it) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.rebuildLocalIndexes() }, modifier = Modifier.weight(1f)) {
                            Text("Rebuild Local Index")
                        }
                        OutlinedButton(onClick = { viewModel.eraseFaceData(isPet = false) }, modifier = Modifier.weight(1f)) {
                            Text("Erase Face Data")
                        }
                    }
                }
            }

            // 5. Editor Defaults & Utilities
            item {
                SettingsGroupCard("Editor & Storage") {
                    Text("Default Export Format: ${prefs.editorDefaultFormat} (${prefs.editorDefaultQuality}%)", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("JPEG", "PNG", "WEBP").forEach { fmt ->
                            FilterChip(
                                selected = prefs.editorDefaultFormat == fmt,
                                onClick = { viewModel.updatePreferences { p -> p.copy(editorDefaultFormat = fmt) } },
                                label = { Text(fmt) }
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    ListItem(
                        headlineContent = { Text("Backup & Restore Center") },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = onOpenBackupCenter)
                    )
                    ListItem(
                        headlineContent = { Text("Storage Information & Cache") },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                        modifier = Modifier.clickable(onClick = onOpenStorageInfo)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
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
// 3. ORGANIZATION HISTORY & UNDO LOG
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
        topBar = {
            TopAppBar(
                title = { Text("Organization History") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Recent favorite, hide, archive, and album actions will appear here.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                items(history, key = { it.id }) { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        ListItem(
                            headlineContent = { Text(entry.summary) },
                            supportingContent = { Text(fmt.format(Date(entry.timestampMillis))) },
                            trailingContent = {
                                if (entry.canUndo && !entry.isUndone) {
                                    TextButton(onClick = { viewModel.undoOrgHistory(entry) }) { Text("Undo") }
                                } else if (entry.isUndone) {
                                    Text("Undone", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
