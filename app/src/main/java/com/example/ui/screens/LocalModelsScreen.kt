package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalModelEntity
import com.example.ui.viewmodel.LuminaViewModel
import com.example.ui.viewmodel.formatFileSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalModelsScreen(
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    onPickCustomGguf: (String) -> Unit
) {
    val models by viewModel.localModels.collectAsState()
    val progressMap by viewModel.modelDownloadProgress.collectAsState()
    val prefs by viewModel.preferences.collectAsState()
    val caps = remember { viewModel.modelManager.inspectDeviceCapabilities() }
    var showImportTypeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.seedLocalModelsIfNeeded()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Local Models") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { showImportTypeDialog = true },
                        modifier = Modifier.testTag("import_custom_gguf_button")
                    ) {
                        Text("Import .gguf")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("local_models_screen")
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Optional on-device models", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Lumina works fully without downloading any model. Optional compact GGUF models can be downloaded from Hugging Face or imported from device storage and verified locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Available RAM", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${caps.availableRamMb} MB / ${caps.totalRamMb} MB", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Free storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatFileSize(caps.availableStorageBytes), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download on Wi-Fi only", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = prefs.modelWifiOnly,
                                onCheckedChange = { checked ->
                                    viewModel.updatePreferences { it.copy(modelWifiOnly = checked) }
                                }
                            )
                        }
                        if (prefs.offlineMode) {
                            Text(
                                "Offline Mode is active. Turn off Offline Mode in Privacy & Security to download curated models, or import a local .gguf file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "Curated & Imported Models",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(models, key = { it.id }) { model ->
                LocalModelCard(
                    model = model,
                    progress = progressMap[model.id],
                    isActive = prefs.activeTextModelId == model.id || prefs.activeVisionModelId == model.id,
                    onDownload = { viewModel.downloadLocalModel(model.id) },
                    onPause = { viewModel.pauseLocalModelDownload(model.id) },
                    onTest = { viewModel.testLocalModelCompatibility(model.id) },
                    onDelete = { viewModel.deleteLocalModel(model.id) },
                    onToggleActive = {
                        viewModel.updatePreferences { p ->
                            if (model.modelType == "VISION") {
                                p.copy(activeVisionModelId = if (p.activeVisionModelId == model.id) "" else model.id)
                            } else {
                                p.copy(activeTextModelId = if (p.activeTextModelId == model.id) "" else model.id)
                            }
                        }
                    }
                )
            }
        }
    }

    if (showImportTypeDialog) {
        AlertDialog(
            onDismissRequest = { showImportTypeDialog = false },
            title = { Text("Import custom GGUF model") },
            text = {
                Text("Choose whether the .gguf file you are selecting is a Text model or a Vision model.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showImportTypeDialog = false
                    onPickCustomGguf("TEXT")
                }) { Text("Text (.gguf)") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportTypeDialog = false
                    onPickCustomGguf("VISION")
                }) { Text("Vision (.gguf)") }
            }
        )
    }
}

@Composable
private fun LocalModelCard(
    model: LocalModelEntity,
    progress: com.example.engine.ModelDownloadProgress?,
    isActive: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
    onToggleActive: () -> Unit
) {
    val isDownloading = progress?.isRunning == true || model.status == "DOWNLOADING"
    val isDownloaded = model.status == "DOWNLOADED"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_model_${model.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(model.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${model.modelType} · ${model.quantization} · ~${formatFileSize(model.sizeBytes)} · ~${model.estimatedRamMb} MB RAM",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AssistChip(
                    onClick = {},
                    label = { Text(if (isDownloaded) "Verified" else model.status.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }

            if (model.repoId.isNotBlank()) {
                Text(
                    "Source: ${model.repoId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (model.compatibilityNote.isNotBlank()) {
                Text(
                    model.compatibilityNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isDownloading) {
                val total = (progress?.totalBytes ?: model.sizeBytes).coerceAtLeast(1L)
                val done = (progress?.downloadedBytes ?: model.downloadedBytes).coerceAtLeast(0L)
                val fraction = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "${progress?.statusMessage ?: "Downloading"} (${formatFileSize(done)} / ${formatFileSize(total)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isDownloading -> {
                        OutlinedButton(onClick = onPause) { Text("Pause") }
                    }
                    isDownloaded -> {
                        FilledTonalButton(onClick = onToggleActive) {
                            Text(if (isActive) "Selected" else "Select")
                        }
                        OutlinedButton(onClick = onTest) { Text("Verify") }
                        TextButton(onClick = onDelete) { Text("Delete") }
                    }
                    else -> {
                        Button(onClick = onDownload) {
                            Text(if (model.status == "PAUSED") "Resume" else "Download")
                        }
                    }
                }
            }
        }
    }
}
