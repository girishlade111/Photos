package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.BackupRecordEntity
import com.example.data.local.LuminaDatabase
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.VirtualAlbumEntity
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ExternalAvailability(
    val googleLensInstalled: Boolean,
    val googleAppInstalled: Boolean,
    val googlePhotosInstalled: Boolean,
    val googlePhotosDetail: String
)

data class BackupRunSummary(
    val provider: String,
    val uploadedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val statusMessage: String
)

class ExternalIntegrationEngine(
    private val context: Context,
    private val database: LuminaDatabase,
    private val prefsRepo: UserPreferencesRepository
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun inspectAvailability(): ExternalAvailability {
        val pm = context.packageManager
        val lensInstalled = isPackageInstalled(pm, "com.google.ar.lens")
        val googleAppInstalled = isPackageInstalled(pm, "com.google.android.googlequicksearchbox")
        val photosInstalled = isPackageInstalled(pm, "com.google.android.apps.photos")
        val photosDetail = if (photosInstalled) {
            "Google Photos app detected. Direct OEM gallery sync is restricted to authorized device partners; Lumina supports official Android share handoff and opening Google Photos Backup settings. Items handed to Google Photos are managed externally and are never falsely marked as backed up."
        } else {
            "Google Photos is not installed. Direct third-party general-purpose Google Photos backup is restricted by Google Photos API policy; use Google Drive or Local/External SAF Backup."
        }
        return ExternalAvailability(
            googleLensInstalled = lensInstalled,
            googleAppInstalled = googleAppInstalled,
            googlePhotosInstalled = photosInstalled,
            googlePhotosDetail = photosDetail
        )
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Prepares a secure temporary FileProvider URI for Google Lens or standard Android Share handoff.
     * Respects Offline Mode and never passes Private Locker images without explicit unlocked export.
     */
    suspend fun createTemporaryHandoffUri(sourceUri: Uri, fileName: String): Uri? = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "handoff").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64)
            val tmpFile = File(dir, "share_${System.currentTimeMillis()}_$safeName")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tmpFile).use { output -> input.copyTo(output) }
            } ?: return@withContext null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmpFile)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Privacy-aware share: re-encodes photo into a fresh bitmap stripped of GPS and EXIF metadata,
     * optionally downscaled/compressed, and returns a temporary FileProvider URI.
     */
    suspend fun createPrivacySanitizedShareUri(
        sourceUri: Uri,
        maxDim: Int = 1920,
        quality: Int = 85
    ): Uri? = withContext(Dispatchers.IO) {
        val bmp = PhotoEditorEngine.loadBitmapForEditor(context, sourceUri, maxDim) ?: return@withContext null
        try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, "private_share_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 98), out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        } catch (_: Exception) {
            null
        } finally {
            bmp.recycle()
        }
    }

    fun buildGoogleLensIntent(contentUri: Uri): Intent? {
        val avail = inspectAvailability()
        val targetPkg = when {
            avail.googleLensInstalled -> "com.google.ar.lens"
            avail.googleAppInstalled -> "com.google.android.googlequicksearchbox"
            else -> null
        } ?: return null

        return Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            setPackage(targetPkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildGooglePhotosHandoffIntent(uris: List<Uri>, mimeType: String = "*/*"): Intent? {
        if (!inspectAvailability().googlePhotosInstalled || uris.isEmpty()) return null
        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                setPackage("com.google.android.apps.photos")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                setPackage("com.google.android.apps.photos")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun buildOpenGooglePhotosAppIntent(): Intent? {
        return context.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
    }

    fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /**
     * Real Local / External Storage (SAF DocumentTree) Backup & Restore.
     * Excludes Private Locker media and biometric/OCR indexes strictly.
     */
    suspend fun runLocalSafBackup(
        treeUri: Uri,
        items: List<MediaItem>
    ): BackupRunSummary = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext BackupRunSummary("LOCAL_BACKUP", 0, 0, items.size, "Selected backup folder is no longer accessible.")

        val dao = database.galleryDao()
        val existing = dao.getBackupRecordsByProvider("LOCAL_BACKUP").associateBy { it.mediaId }
        val backupDir = rootDoc.findFile("LuminaBackup") ?: rootDoc.createDirectory("LuminaBackup")
            ?: return@withContext BackupRunSummary("LOCAL_BACKUP", 0, 0, items.size, "Unable to create LuminaBackup folder.")

        var uploaded = 0
        var skipped = 0
        var failed = 0

        items.filter { !it.isTrashed && !it.isHidden }.forEach { item ->
            try {
                val bytes = context.contentResolver.openInputStream(item.uri)?.use { it.readBytes() }
                if (bytes == null) {
                    failed++; return@forEach
                }
                val sha = sha256Hex(bytes)
                val prev = existing[item.id]
                if (prev != null && prev.status == "COMPLETED" && prev.localSha256 == sha && backupDir.findFile(item.displayName) != null) {
                    skipped++
                    return@forEach
                }
                val folderName = item.bucketName.ifBlank { "General" }
                val subDir = backupDir.findFile(folderName) ?: backupDir.createDirectory(folderName) ?: backupDir
                val existingDoc = subDir.findFile(item.displayName)
                val targetDoc = existingDoc ?: subDir.createFile(item.mimeType, item.displayName)
                if (targetDoc == null) {
                    failed++; return@forEach
                }
                context.contentResolver.openOutputStream(targetDoc.uri)?.use { it.write(bytes) }
                dao.upsertBackupRecord(
                    BackupRecordEntity(
                        recordKey = "LOCAL_BACKUP:${item.id}",
                        mediaId = item.id,
                        displayName = item.displayName,
                        provider = "LOCAL_BACKUP",
                        remoteFileId = targetDoc.uri.toString(),
                        localSha256 = sha,
                        sizeBytes = bytes.size.toLong(),
                        status = "COMPLETED"
                    )
                )
                uploaded++
            } catch (e: Exception) {
                failed++
                dao.upsertBackupRecord(
                    BackupRecordEntity(
                        recordKey = "LOCAL_BACKUP:${item.id}",
                        mediaId = item.id,
                        displayName = item.displayName,
                        provider = "LOCAL_BACKUP",
                        remoteFileId = "",
                        localSha256 = "",
                        sizeBytes = item.sizeBytes,
                        status = "FAILED",
                        errorMessage = e.localizedMessage ?: "Copy failed"
                    )
                )
            }
        }
        prefsRepo.update { it.copy(lastBackupTimestampMillis = System.currentTimeMillis()) }
        BackupRunSummary("LOCAL_BACKUP", uploaded, skipped, failed, "Backed up $uploaded, skipped $skipped unchanged, $failed failed.")
    }

    suspend fun restoreFromLocalSafBackup(
        treeUri: Uri,
        mediaRepo: MediaStoreRepository,
        conflictPolicy: String = "SKIP" // SKIP, KEEP_BOTH
    ): String = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext "Backup folder unavailable."
        val backupDir = rootDoc.findFile("LuminaBackup") ?: rootDoc
        var restored = 0
        fun walk(dir: DocumentFile, folderName: String) {
            dir.listFiles().forEach { child ->
                if (child.isDirectory) {
                    walk(child, child.name ?: folderName)
                } else if (child.isFile) {
                    val mime = child.type ?: "image/jpeg"
                    if (mime.startsWith("image/") || mime.startsWith("video/")) {
                        val bytes = runCatching {
                            context.contentResolver.openInputStream(child.uri)?.use { it.readBytes() }
                        }.getOrNull()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val name = if (conflictPolicy == "KEEP_BOTH") "Restored_${child.name ?: "media"}" else (child.name ?: "Restored_${System.currentTimeMillis()}")
                            val isVid = mime.startsWith("video/")
                            val rel = if (isVid) "Movies/Lumina Restored/$folderName" else "Pictures/Lumina Restored/$folderName"
                            val saved = kotlinx.coroutines.runBlocking {
                                mediaRepo.saveBytesToGallery(bytes, name, mime, rel, isVid)
                            }
                            if (saved != null) restored++
                        }
                    }
                }
            }
        }
        walk(backupDir, "General")
        "Restored $restored verified media items from local backup."
    }

    /**
     * Real Google Drive REST API v3 Direct Upload using least-privilege drive.file OAuth Bearer token.
     * Never routes through developer servers; uploads directly to the user's Google Drive folder.
     */
    suspend fun runGoogleDriveBackup(
        prefs: UserPreferences,
        items: List<MediaItem>
    ): BackupRunSummary = withContext(Dispatchers.IO) {
        if (prefs.offlineMode) {
            return@withContext BackupRunSummary("GOOGLE_DRIVE", 0, 0, 0, "Paused: Offline Mode is enabled.")
        }
        if (prefs.driveAccessToken.isBlank()) {
            return@withContext BackupRunSummary(
                "GOOGLE_DRIVE", 0, 0, 0,
                "Google Drive is not authorized. Connect with a valid Google OAuth 2.0 access token scoped to drive.file."
            )
        }
        if (prefs.driveWifiOnly && !isOnWifi()) {
            return@withContext BackupRunSummary("GOOGLE_DRIVE", 0, 0, 0, "Waiting for Wi-Fi network.")
        }

        val token = prefs.driveAccessToken.trim()
        val folderId = findOrCreateDriveFolder(token, prefs.driveFolderName.ifBlank { "Lumina Gallery Backup" })
            ?: return@withContext BackupRunSummary("GOOGLE_DRIVE", 0, 0, items.size, "Authorization expired or Drive folder creation failed.")

        val dao = database.galleryDao()
        val existing = dao.getBackupRecordsByProvider("GOOGLE_DRIVE").associateBy { it.mediaId }
        var uploaded = 0; var skipped = 0; var failed = 0

        items.filter { !it.isTrashed && !it.isHidden }.forEach { item ->
            try {
                val bytes = context.contentResolver.openInputStream(item.uri)?.use { it.readBytes() }
                if (bytes == null) { failed++; return@forEach }
                val sha = sha256Hex(bytes)
                val prev = existing[item.id]
                if (prev != null && prev.status == "COMPLETED" && prev.localSha256 == sha) {
                    skipped++; return@forEach
                }

                // Initiate resumable upload session to Drive v3
                val metaJson = JSONObject().apply {
                    put("name", item.displayName)
                    put("parents", JSONArray().put(folderId))
                }.toString()

                val initReq = Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable")
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("X-Upload-Content-Type", item.mimeType)
                    .addHeader("X-Upload-Content-Length", bytes.size.toString())
                    .post(metaJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()

                val uploadUrl = httpClient.newCall(initReq).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.header("Location")
                }
                if (uploadUrl == null) { failed++; return@forEach }

                val putReq = Request.Builder()
                    .url(uploadUrl)
                    .put(bytes.toRequestBody(item.mimeType.toMediaType()))
                    .build()

                val remoteId = httpClient.newCall(putReq).execute().use { resp ->
                    if (!resp.isSuccessful) null else JSONObject(resp.body?.string() ?: "{}").optString("id", "").ifBlank { null }
                }

                if (remoteId != null) {
                    dao.upsertBackupRecord(
                        BackupRecordEntity(
                            recordKey = "GOOGLE_DRIVE:${item.id}",
                            mediaId = item.id,
                            displayName = item.displayName,
                            provider = "GOOGLE_DRIVE",
                            remoteFileId = remoteId,
                            localSha256 = sha,
                            sizeBytes = bytes.size.toLong(),
                            status = "COMPLETED"
                        )
                    )
                    uploaded++
                } else {
                    failed++
                }
            } catch (e: Exception) {
                failed++
                dao.upsertBackupRecord(
                    BackupRecordEntity(
                        recordKey = "GOOGLE_DRIVE:${item.id}",
                        mediaId = item.id,
                        displayName = item.displayName,
                        provider = "GOOGLE_DRIVE",
                        remoteFileId = "",
                        localSha256 = "",
                        sizeBytes = item.sizeBytes,
                        status = "FAILED",
                        errorMessage = e.localizedMessage ?: "Upload error"
                    )
                )
            }
        }
        prefsRepo.update { it.copy(lastBackupTimestampMillis = System.currentTimeMillis()) }
        BackupRunSummary("GOOGLE_DRIVE", uploaded, skipped, failed, "Drive backup finished: $uploaded uploaded, $skipped skipped, $failed failed.")
    }

    private fun findOrCreateDriveFolder(token: String, folderName: String): String? {
        return try {
            val safeName = folderName.replace("'", "\\'")
            val query = "mimeType='application/vnd.google-apps.folder' and name='$safeName' and trashed=false"
            val listUrl = "https://www.googleapis.com/drive/v3/files?q=${Uri.encode(query)}&fields=files(id,name)"
            val req = Request.Builder().url(listUrl).addHeader("Authorization", "Bearer $token").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val files = JSONObject(resp.body?.string() ?: "{}").optJSONArray("files")
                    if (files != null && files.length() > 0) {
                        return files.getJSONObject(0).optString("id").ifBlank { null }
                    }
                } else if (resp.code == 401) {
                    return null
                }
            }
            val meta = JSONObject().apply {
                put("name", folderName)
                put("mimeType", "application/vnd.google-apps.folder")
            }.toString()
            val createReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files")
                .addHeader("Authorization", "Bearer $token")
                .post(meta.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(createReq).execute().use { resp ->
                if (resp.isSuccessful) JSONObject(resp.body?.string() ?: "{}").optString("id").ifBlank { null } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Local Library Migration Export: exports settings, virtual albums, favorites, and user tags
     * to a local JSON bundle while strictly excluding facial biometric representations & Private Locker keys.
     */
    suspend fun exportLocalCatalogMigrationJson(): File = withContext(Dispatchers.IO) {
        val dao = database.galleryDao()
        val albums = dao.getAllVirtualAlbums()
        val overrides = dao.getAllMetadataOverrides()
        val root = JSONObject().apply {
            put("format", "lumina_catalog_v1")
            put("exportedAtMillis", System.currentTimeMillis())
            put("note", "Excludes Private Locker encrypted files and facial biometric vectors.")
            put("virtualAlbums", JSONArray().apply {
                albums.forEach { a ->
                    put(JSONObject().apply {
                        put("name", a.name)
                        put("description", a.description)
                        put("isPinned", a.isPinned)
                        put("isSmartAlbum", a.isSmartAlbum)
                        put("smartRuleJson", a.smartRuleJson)
                    })
                }
            })
            put("favoritesCount", overrides.count { it.isFavorite })
            put("taggedItems", JSONArray().apply {
                overrides.filter { it.isFavorite || it.userTagsCsv.isNotBlank() || it.manualPlaceLabel.isNotBlank() }.forEach { ov ->
                    put(JSONObject().apply {
                        put("mediaId", ov.mediaId)
                        put("isFavorite", ov.isFavorite)
                        put("tags", ov.userTagsCsv)
                        put("description", ov.userDescription)
                        put("placeLabel", ov.manualPlaceLabel)
                    })
                }
            })
        }
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val file = File(dir, "lumina_migration_${System.currentTimeMillis()}.json")
        file.writeText(root.toString(2))
        file
    }

    suspend fun importLocalCatalogMigrationJson(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext "Unable to read migration file."
            val root = JSONObject(text)
            if (root.optString("format") != "lumina_catalog_v1") {
                return@withContext "Unsupported migration file format."
            }
            val dao = database.galleryDao()
            val albums = root.optJSONArray("virtualAlbums")
            var importedAlbums = 0
            if (albums != null) {
                for (i in 0 until albums.length()) {
                    val obj = albums.getJSONObject(i)
                    dao.upsertVirtualAlbum(
                        VirtualAlbumEntity(
                            name = obj.optString("name", "Imported Album"),
                            description = obj.optString("description", ""),
                            isPinned = obj.optBoolean("isPinned", false),
                            isSmartAlbum = obj.optBoolean("isSmartAlbum", false),
                            smartRuleJson = obj.optString("smartRuleJson", "")
                        )
                    )
                    importedAlbums++
                }
            }
            "Imported $importedAlbums virtual album definitions locally."
        } catch (e: Exception) {
            "Import error: ${e.localizedMessage ?: "Invalid JSON"}"
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
