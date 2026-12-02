package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.StatFs
import com.example.data.local.LocalModelEntity
import com.example.data.local.LuminaDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class CuratedModelSpec(
    val id: String,
    val name: String,
    val modelType: String, // TEXT, VISION
    val repoId: String,
    val fileName: String,
    val downloadUrl: String,
    val mmprojFileName: String = "",
    val mmprojDownloadUrl: String = "",
    val quantization: String,
    val approximateSizeBytes: Long,
    val estimatedRamMb: Int,
    val description: String
)

data class DeviceModelCapability(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val availableStorageBytes: Long,
    val isWifiConnected: Boolean,
    val nativeGgufRuntimeBundled: Boolean = false
)

data class GgufValidationResult(
    val isValid: Boolean,
    val formatVersion: Int = 0,
    val tensorCount: Long = 0L,
    val metadataKvCount: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val sha256: String = "",
    val summary: String
)

data class ModelDownloadProgress(
    val modelId: String,
    val isRunning: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusMessage: String = ""
)

/**
 * Optional local GGUF model manager.
 * - Never downloads or loads any model at app startup.
 * - Supports resumable Hugging Face downloads, Wi-Fi-only / Offline Mode guards,
 *   real GGUF binary header validation, custom SAF .gguf import, and honest capability reporting.
 */
class LocalModelManager(
    private val context: Context,
    private val database: LuminaDatabase
) {
    companion object {
        private const val GGUF_MAGIC_LE = 0x46554747 // "GGUF" in little-endian

        val CURATED_CATALOG: List<CuratedModelSpec> = listOf(
            CuratedModelSpec(
                id = "qwen3-0.6b-q4km",
                name = "Qwen3 0.6B (Text)",
                modelType = "TEXT",
                repoId = "Qwen/Qwen3-0.6B-GGUF",
                fileName = "Qwen3-0.6B-Q8_0.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf?download=true",
                quantization = "Q8_0",
                approximateSizeBytes = 639_000_000L,
                estimatedRamMb = 900,
                description = "Compact multilingual text model for offline document categorization and search query expansion."
            ),
            CuratedModelSpec(
                id = "qwen2.5-0.5b-q4km",
                name = "Qwen2.5 0.5B Instruct (Text)",
                modelType = "TEXT",
                repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf?download=true",
                quantization = "Q4_K_M",
                approximateSizeBytes = 415_000_000L,
                estimatedRamMb = 700,
                description = "Lightweight low-RAM text model suited for mid-range devices."
            ),
            CuratedModelSpec(
                id = "smolvlm2-500m-vision",
                name = "SmolVLM2 500M (Vision)",
                modelType = "VISION",
                repoId = "ggml-org/SmolVLM2-500M-Video-Instruct-GGUF",
                fileName = "SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                downloadUrl = "https://huggingface.co/ggml-org/SmolVLM2-500M-Video-Instruct-GGUF/resolve/main/SmolVLM2-500M-Video-Instruct-Q8_0.gguf?download=true",
                mmprojFileName = "mmproj-SmolVLM2-500M-Video-Instruct-f16.gguf",
                mmprojDownloadUrl = "https://huggingface.co/ggml-org/SmolVLM2-500M-Video-Instruct-GGUF/resolve/main/mmproj-SmolVLM2-500M-Video-Instruct-f16.gguf?download=true",
                quantization = "Q8_0 + mmproj",
                approximateSizeBytes = 610_000_000L,
                estimatedRamMb = 1100,
                description = "Compact multimodal vision model with separate mmproj projector weights."
            )
        )
    }

    private val modelsDir: File by lazy {
        File(context.filesDir, "local_models").apply { mkdirs() }
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _downloadProgress = MutableStateFlow<Map<String, ModelDownloadProgress>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, ModelDownloadProgress>> = _downloadProgress

    suspend fun ensureCatalogSeeded() = withContext(Dispatchers.IO) {
        val dao = database.galleryDao()
        val existing = dao.getAllLocalModels().associateBy { it.id }
        CURATED_CATALOG.forEach { spec ->
            if (spec.id !in existing) {
                dao.upsertLocalModel(
                    LocalModelEntity(
                        id = spec.id,
                        name = spec.name,
                        modelType = spec.modelType,
                        repoId = spec.repoId,
                        fileName = spec.fileName,
                        mmprojFileName = spec.mmprojFileName,
                        quantization = spec.quantization,
                        sizeBytes = spec.approximateSizeBytes,
                        estimatedRamMb = spec.estimatedRamMb,
                        status = "NOT_DOWNLOADED",
                        compatibilityNote = spec.description
                    )
                )
            }
        }
    }

    fun inspectDeviceCapabilities(): DeviceModelCapability {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)

        val availStorage = runCatching {
            val stat = StatFs(modelsDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)

        val isWifi = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)

        return DeviceModelCapability(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            availableStorageBytes = availStorage,
            isWifiConnected = isWifi,
            nativeGgufRuntimeBundled = false
        )
    }

    /**
     * Parses and validates a real GGUF v2/v3 binary header (magic "GGUF", version, tensor & KV counts).
     */
    fun validateGgufFile(file: File, computeHash: Boolean = true): GgufValidationResult {
        if (!file.exists() || !file.isFile) {
            return GgufValidationResult(false, summary = "Model file not found on device.")
        }
        val size = file.length()
        if (size < 24L) {
            return GgufValidationResult(false, fileSizeBytes = size, summary = "File too small to be a valid GGUF model ($size bytes).")
        }
        return try {
            val header = ByteArray(24)
            FileInputStream(file).use { input ->
                val read = input.read(header)
                if (read < 24) {
                    return GgufValidationResult(false, fileSizeBytes = size, summary = "Incomplete GGUF header.")
                }
            }
            val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val magic = buf.int
            if (magic != GGUF_MAGIC_LE) {
                return GgufValidationResult(false, fileSizeBytes = size, summary = "Invalid file signature (expected GGUF header).")
            }
            val version = buf.int
            if (version !in 2..3) {
                return GgufValidationResult(false, formatVersion = version, fileSizeBytes = size, summary = "Unsupported GGUF version v$version (supported: v2, v3).")
            }
            val tensorCount = buf.long
            val kvCount = buf.long
            if (tensorCount < 0L || kvCount < 0L || tensorCount > 100_000L || kvCount > 100_000L) {
                return GgufValidationResult(false, formatVersion = version, fileSizeBytes = size, summary = "Corrupted GGUF header metadata counts.")
            }
            val sha = if (computeHash) computeFileSha256(file) else ""
            GgufValidationResult(
                isValid = true,
                formatVersion = version,
                tensorCount = tensorCount,
                metadataKvCount = kvCount,
                fileSizeBytes = size,
                sha256 = sha,
                summary = "Valid GGUF v$version ($tensorCount tensors, $kvCount metadata keys)"
            )
        } catch (e: Exception) {
            GgufValidationResult(false, fileSizeBytes = size, summary = "Validation failed: ${e.localizedMessage ?: "I/O error"}")
        }
    }

    suspend fun downloadCuratedModel(
        modelId: String,
        offlineMode: Boolean,
        wifiOnly: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        if (offlineMode) {
            return@withContext Result.failure(IllegalStateException("Offline Mode is enabled. Disable Offline Mode in Privacy & Security to download models."))
        }
        val spec = CURATED_CATALOG.firstOrNull { it.id == modelId }
            ?: return@withContext Result.failure(IllegalArgumentException("Model not found in catalog."))

        val caps = inspectDeviceCapabilities()
        if (wifiOnly && !caps.isWifiConnected) {
            return@withContext Result.failure(IllegalStateException("Wi-Fi only downloads are enabled. Connect to Wi-Fi or turn off Wi-Fi-only."))
        }
        if (caps.availableStorageBytes > 0L && caps.availableStorageBytes < spec.approximateSizeBytes + 256L * 1024L * 1024L) {
            return@withContext Result.failure(IllegalStateException("Not enough free storage available for ${spec.name}."))
        }

        val dao = database.galleryDao()
        val existing = dao.getLocalModel(modelId) ?: LocalModelEntity(
            id = spec.id,
            name = spec.name,
            modelType = spec.modelType,
            repoId = spec.repoId,
            fileName = spec.fileName,
            mmprojFileName = spec.mmprojFileName,
            quantization = spec.quantization,
            sizeBytes = spec.approximateSizeBytes,
            estimatedRamMb = spec.estimatedRamMb
        )

        val targetFile = File(modelsDir, "${spec.id}_${spec.fileName}")
        val partFile = File(modelsDir, "${spec.id}_${spec.fileName}.part")

        dao.upsertLocalModel(existing.copy(status = "DOWNLOADING", updatedAtMillis = System.currentTimeMillis()))
        updateProgress(modelId, ModelDownloadProgress(modelId, true, partFile.length(), spec.approximateSizeBytes, "Connecting to Hugging Face..."))

        try {
            downloadFileResumable(modelId, spec.downloadUrl, partFile, spec.approximateSizeBytes)
            val validation = validateGgufFile(partFile, computeHash = true)
            if (!validation.isValid) {
                partFile.delete()
                dao.upsertLocalModel(existing.copy(status = "CORRUPT", compatibilityNote = validation.summary, updatedAtMillis = System.currentTimeMillis()))
                updateProgress(modelId, ModelDownloadProgress(modelId, false, 0L, spec.approximateSizeBytes, validation.summary))
                return@withContext Result.failure(IllegalStateException(validation.summary))
            }
            if (targetFile.exists()) targetFile.delete()
            partFile.renameTo(targetFile)

            var mmprojPath = ""
            if (spec.mmprojDownloadUrl.isNotBlank() && spec.mmprojFileName.isNotBlank()) {
                val mmTarget = File(modelsDir, "${spec.id}_${spec.mmprojFileName}")
                val mmPart = File(modelsDir, "${spec.id}_${spec.mmprojFileName}.part")
                updateProgress(modelId, ModelDownloadProgress(modelId, true, targetFile.length(), spec.approximateSizeBytes, "Downloading vision projector (mmproj)..."))
                downloadFileResumable(modelId, spec.mmprojDownloadUrl, mmPart, 150_000_000L)
                val mmVal = validateGgufFile(mmPart, computeHash = false)
                if (!mmVal.isValid) {
                    mmPart.delete()
                    dao.upsertLocalModel(existing.copy(status = "CORRUPT", compatibilityNote = "mmproj validation failed: ${mmVal.summary}"))
                    return@withContext Result.failure(IllegalStateException("Vision mmproj file failed validation."))
                }
                if (mmTarget.exists()) mmTarget.delete()
                mmPart.renameTo(mmTarget)
                mmprojPath = mmTarget.absolutePath
            }

            val totalActual = targetFile.length() + (if (mmprojPath.isNotBlank()) File(mmprojPath).length() else 0L)
            dao.upsertLocalModel(
                existing.copy(
                    status = "DOWNLOADED",
                    localPath = targetFile.absolutePath,
                    mmprojLocalPath = mmprojPath,
                    sizeBytes = totalActual,
                    downloadedBytes = totalActual,
                    sha256 = validation.sha256,
                    compatibilityNote = "${validation.summary}. Stored locally; built-in ML Kit & rule engines remain active.",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            updateProgress(modelId, ModelDownloadProgress(modelId, false, totalActual, totalActual, "Downloaded & verified"))
            Result.success("Downloaded and verified ${spec.name}.")
        } catch (ce: CancellationException) {
            dao.upsertLocalModel(existing.copy(status = "PAUSED", downloadedBytes = partFile.length(), updatedAtMillis = System.currentTimeMillis()))
            updateProgress(modelId, ModelDownloadProgress(modelId, false, partFile.length(), spec.approximateSizeBytes, "Paused"))
            throw ce
        } catch (e: Exception) {
            dao.upsertLocalModel(
                existing.copy(
                    status = "FAILED",
                    downloadedBytes = partFile.length(),
                    compatibilityNote = "Download error: ${e.localizedMessage ?: "Network failed"}",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            updateProgress(modelId, ModelDownloadProgress(modelId, false, partFile.length(), spec.approximateSizeBytes, e.localizedMessage ?: "Failed"))
            Result.failure(e)
        }
    }

    private fun downloadFileResumable(modelId: String, url: String, destPart: File, fallbackTotal: Long) {
        val existingLen = if (destPart.exists()) destPart.length() else 0L
        val reqBuilder = Request.Builder().url(url).header("User-Agent", "LuminaGallery-Android")
        if (existingLen > 0L) {
            reqBuilder.header("Range", "bytes=$existingLen-")
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                throw IllegalStateException("HTTP ${resp.code} from repository.")
            }
            val append = resp.code == 206 && existingLen > 0L
            val contentLength = resp.body?.contentLength() ?: -1L
            val total = if (contentLength > 0L) (if (append) existingLen + contentLength else contentLength) else fallbackTotal
            val bodyStream = resp.body?.byteStream() ?: throw IllegalStateException("Empty download stream.")
            FileOutputStream(destPart, append).use { out ->
                val buffer = ByteArray(32 * 1024)
                var copied = if (append) existingLen else 0L
                var lastEmit = 0L
                while (true) {
                    val read = bodyStream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    copied += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 250L) {
                        lastEmit = now
                        updateProgress(modelId, ModelDownloadProgress(modelId, true, copied, total, "Downloading..."))
                    }
                }
                updateProgress(modelId, ModelDownloadProgress(modelId, true, copied, total, "Verifying GGUF header..."))
            }
        }
    }

    suspend fun importCustomGguf(
        sourceUri: Uri,
        displayName: String,
        modelType: String
    ): Result<LocalModelEntity> = withContext(Dispatchers.IO) {
        val safeName = displayName.ifBlank { "custom_model.gguf" }
        if (!safeName.lowercase().endsWith(".gguf")) {
            return@withContext Result.failure(IllegalArgumentException("Only .gguf model files are supported."))
        }
        val id = "custom_${System.currentTimeMillis()}"
        val destFile = File(modelsDir, "${id}_${safeName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected file."))

            val validation = validateGgufFile(destFile, computeHash = true)
            if (!validation.isValid) {
                destFile.delete()
                return@withContext Result.failure(IllegalArgumentException(validation.summary))
            }

            val estRam = ((destFile.length() / (1024L * 1024L)) * 1.45).toInt().coerceAtLeast(350)
            val entity = LocalModelEntity(
                id = id,
                name = safeName.removeSuffix(".gguf"),
                modelType = modelType,
                repoId = "Local Import",
                fileName = safeName,
                quantization = "Custom GGUF",
                sizeBytes = destFile.length(),
                estimatedRamMb = estRam,
                localPath = destFile.absolutePath,
                sha256 = validation.sha256,
                status = "DOWNLOADED",
                downloadedBytes = destFile.length(),
                isCustomImport = true,
                compatibilityNote = "${validation.summary}. Ready for local inspection."
            )
            database.galleryDao().upsertLocalModel(entity)
            Result.success(entity)
        } catch (e: Exception) {
            destFile.delete()
            Result.failure(e)
        }
    }

    suspend fun testModelCompatibility(modelId: String): String = withContext(Dispatchers.IO) {
        val model = database.galleryDao().getLocalModel(modelId) ?: return@withContext "Model record not found."
        if (model.localPath.isBlank()) return@withContext "Model is not downloaded yet."
        val file = File(model.localPath)
        val validation = validateGgufFile(file, computeHash = false)
        if (!validation.isValid) {
            database.galleryDao().upsertLocalModel(model.copy(status = "CORRUPT", compatibilityNote = validation.summary))
            return@withContext "Compatibility check failed: ${validation.summary}"
        }
        val caps = inspectDeviceCapabilities()
        val ramWarning = if (caps.totalRamMb in 1L until model.estimatedRamMb.toLong() * 2L) {
            " Warning: tight device RAM (${caps.availableRamMb} MB free / ${caps.totalRamMb} MB total)."
        } else ""
        val mmprojNote = if (model.modelType == "VISION" && model.mmprojLocalPath.isBlank()) {
            " Missing mmproj projector file for vision inference."
        } else ""
        val runtimeNote = " Native GGUF inference library (llama.cpp JNI) is not bundled in this APK build, so standard offline ML Kit and rule engines continue running safely."
        val summary = "${validation.summary}.$ramWarning$mmprojNote$runtimeNote"
        database.galleryDao().upsertLocalModel(model.copy(compatibilityNote = summary, updatedAtMillis = System.currentTimeMillis()))
        summary
    }

    suspend fun deleteModelFiles(modelId: String) = withContext(Dispatchers.IO) {
        activeJobs.remove(modelId)?.cancel()
        val dao = database.galleryDao()
        val model = dao.getLocalModel(modelId) ?: return@withContext
        if (model.localPath.isNotBlank()) File(model.localPath).delete()
        if (model.mmprojLocalPath.isNotBlank()) File(model.mmprojLocalPath).delete()
        File(modelsDir, "${model.id}_${model.fileName}.part").delete()
        if (model.mmprojFileName.isNotBlank()) File(modelsDir, "${model.id}_${model.mmprojFileName}.part").delete()

        if (model.isCustomImport) {
            dao.deleteLocalModel(modelId)
        } else {
            dao.upsertLocalModel(
                model.copy(
                    status = "NOT_DOWNLOADED",
                    localPath = "",
                    mmprojLocalPath = "",
                    downloadedBytes = 0L,
                    isEnabled = false,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
        updateProgress(modelId, ModelDownloadProgress(modelId, false, 0L, model.sizeBytes, "Removed"))
    }

    fun registerJob(modelId: String, job: Job) {
        activeJobs.put(modelId, job)?.cancel()
    }

    fun pauseDownload(modelId: String) {
        activeJobs.remove(modelId)?.cancel()
    }

    fun totalModelsStorageBytes(): Long {
        return modelsDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun updateProgress(modelId: String, state: ModelDownloadProgress) {
        _downloadProgress.value = _downloadProgress.value + (modelId to state)
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
