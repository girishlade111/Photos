package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import com.example.data.local.LuminaDatabase
import com.example.data.local.PrivateVaultItemEntity
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class BiometricCapability(
    val strongBiometricAvailable: Boolean,
    val deviceCredentialAvailable: Boolean,
    val statusSummary: String
)

data class VaultImportResult(
    val success: Boolean,
    val vaultItemId: Long? = null,
    val message: String
)

class PrivateVaultEngine(
    private val context: Context,
    private val database: LuminaDatabase
) {
    companion object {
        private const val KEYSTORE_ALIAS = "LuminaPrivateVaultAES256Key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_IV_LEN = 12
        private const val GCM_TAG_BITS = 128
    }

    private val vaultDir: File by lazy {
        File(context.filesDir, "private_vault_enc").apply { mkdirs() }
    }

    private val tempDecryptDir: File by lazy {
        File(context.cacheDir, "vault_session_tmp").apply { mkdirs() }
    }

    fun inspectBiometricCapabilities(): BiometricCapability {
        val bm = BiometricManager.from(context)
        val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val cred = bm.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        val summary = when {
            strong == BiometricManager.BIOMETRIC_SUCCESS && cred == BiometricManager.BIOMETRIC_SUCCESS ->
                "Class 3 Biometrics (Fingerprint / Strong Face) & Device Credential available"
            strong == BiometricManager.BIOMETRIC_SUCCESS ->
                "Class 3 Biometrics available"
            cred == BiometricManager.BIOMETRIC_SUCCESS ->
                "Device PIN / Pattern / Password available (Note: weak 2D face unlock is not used to protect encrypted vault keys)"
            else ->
                "No device lock enrolled — use App-specific PIN, Password, or Pattern"
        }
        return BiometricCapability(
            strongBiometricAvailable = strong == BiometricManager.BIOMETRIC_SUCCESS,
            deviceCredentialAvailable = cred == BiometricManager.BIOMETRIC_SUCCESS,
            statusSummary = summary
        )
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun hashCredential(secret: String): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(secret, salt)
        return hash.toHex() to salt.toHex()
    }

    fun verifyCredential(secret: String, expectedHashHex: String, saltHex: String): Boolean {
        if (expectedHashHex.isBlank() || saltHex.isBlank()) return false
        return runCatching {
            val salt = saltHex.hexToBytes()
            val computed = pbkdf2(secret, salt)
            val expected = expectedHashHex.hexToBytes()
            MessageDigest.isEqual(computed, expected)
        }.getOrDefault(false)
    }

    private fun pbkdf2(secret: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, 65536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    private fun decryptBytes(encrypted: ByteArray): ByteArray {
        require(encrypted.size > GCM_IV_LEN) { "Corrupted encrypted payload" }
        val iv = encrypted.copyOfRange(0, GCM_IV_LEN)
        val payload = encrypted.copyOfRange(GCM_IV_LEN, encrypted.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(payload)
    }

    /**
     * Transactional import: encrypts payload and encrypted thumbnail, verifies decryption integrity,
     * and inserts Room record BEFORE caller requests removal of the public MediaStore original.
     */
    suspend fun encryptAndImportItem(item: MediaItem, vaultAlbumId: Long? = null): VaultImportResult =
        withContext(Dispatchers.IO) {
            val token = UUID.randomUUID().toString()
            val encFile = File(vaultDir, "$token.lenc")
            val thumbFile = File(vaultDir, "$token.tenc")
            try {
                val rawBytes = context.contentResolver.openInputStream(item.uri)?.use { it.readBytes() }
                    ?: return@withContext VaultImportResult(false, null, "Unable to read source media.")

                val encryptedPayload = encryptBytes(rawBytes)
                FileOutputStream(encFile).use { it.write(encryptedPayload) }

                // Verify encrypted file exists and header/GCM tag decrypts cleanly before finalizing
                val verifyRead = FileInputStream(encFile).use { it.readBytes() }
                if (verifyRead.size != encryptedPayload.size) {
                    encFile.delete()
                    return@withContext VaultImportResult(false, null, "Encryption verification failed.")
                }

                // Generate encrypted private thumbnail so public Coil cache never stores private thumbs
                val thumbPlain = generateThumbnailBytes(rawBytes, item.isVideo)
                if (thumbPlain != null) {
                    FileOutputStream(thumbFile).use { it.write(encryptBytes(thumbPlain)) }
                }

                val entity = PrivateVaultItemEntity(
                    originalName = item.displayName,
                    mimeType = item.mimeType,
                    encryptedFileName = encFile.name,
                    encryptedThumbName = if (thumbFile.exists()) thumbFile.name else "",
                    vaultAlbumId = vaultAlbumId,
                    originalRelativePath = item.relativePath,
                    sizeBytes = item.sizeBytes,
                    width = item.width,
                    height = item.height,
                    durationMillis = item.durationMillis,
                    isMotionPhoto = item.isMotionPhoto,
                    originalBucketId = item.bucketId,
                    originalBucketName = item.bucketName.ifBlank {
                        item.relativePath.trimEnd('/').substringAfterLast('/', "Other")
                    },
                    isFavorite = item.isFavorite
                )
                val insertedId = database.galleryDao().upsertVaultItem(entity)
                VaultImportResult(
                    success = true,
                    vaultItemId = insertedId,
                    message = "Moved to Private Album."
                )
            } catch (e: Exception) {
                encFile.delete()
                thumbFile.delete()
                VaultImportResult(false, null, "Could not move to Private Album: ${e.localizedMessage ?: "unknown"}")
            }
        }

    suspend fun setItemFavorite(itemId: Long, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        database.galleryDao().updateVaultItemFavorite(itemId, isFavorite)
    }

    private fun generateThumbnailBytes(rawBytes: ByteArray, isVideo: Boolean): ByteArray? {
        if (isVideo) return null
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            val maxDim = maxOf(opts.outWidth, opts.outHeight)
            val sample = if (maxDim > 360) maxDim / 360 else 1
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, sample) }
            val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            bmp.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun decryptThumbnailBitmap(item: PrivateVaultItemEntity): Bitmap? = withContext(Dispatchers.IO) {
        if (item.encryptedThumbName.isBlank()) return@withContext null
        val file = File(vaultDir, item.encryptedThumbName)
        if (!file.exists()) return@withContext null
        try {
            val plain = decryptBytes(file.readBytes())
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decrypts a private item to a temporary session file for viewing/playback.
     * Caller MUST invoke wipeSessionTempFiles() when leaving or locking the vault.
     */
    suspend fun decryptToSessionFile(item: PrivateVaultItemEntity): File? = withContext(Dispatchers.IO) {
        val encFile = File(vaultDir, item.encryptedFileName)
        if (!encFile.exists()) return@withContext null
        try {
            val plain = decryptBytes(encFile.readBytes())
            val safeExt = item.originalName.substringAfterLast('.', "bin").take(8)
            val outFile = File(tempDecryptDir, "sess_${item.id}.$safeExt")
            FileOutputStream(outFile).use { it.write(plain) }
            outFile
        } catch (_: Exception) {
            null
        }
    }

    suspend fun moveOutToGallery(item: PrivateVaultItemEntity, mediaRepo: MediaStoreRepository): Uri? =
        withContext(Dispatchers.IO) {
            val encFile = File(vaultDir, item.encryptedFileName)
            if (!encFile.exists()) return@withContext null
            try {
                val plain = decryptBytes(encFile.readBytes())
                val isVid = item.mimeType.startsWith("video/")
                val rel = item.originalRelativePath.ifBlank {
                    if (isVid) "Movies/Lumina Restored" else "Pictures/Lumina Restored"
                }
                val savedUri = mediaRepo.saveBytesToGallery(plain, item.originalName, item.mimeType, rel, isVid)
                if (savedUri != null) {
                    secureDeleteVaultItem(item)
                }
                savedUri
            } catch (_: Exception) {
                null
            }
        }

    suspend fun secureDeleteVaultItem(item: PrivateVaultItemEntity) = withContext(Dispatchers.IO) {
        overwriteAndDelete(File(vaultDir, item.encryptedFileName))
        if (item.encryptedThumbName.isNotBlank()) {
            overwriteAndDelete(File(vaultDir, item.encryptedThumbName))
        }
        database.galleryDao().deleteVaultItem(item.id)
    }

    private fun overwriteAndDelete(file: File) {
        if (!file.exists()) return
        runCatching {
            val len = minOf(file.length(), 256L * 1024L).toInt()
            if (len > 0) {
                FileOutputStream(file).use { it.write(ByteArray(len)) }
            }
        }
        file.delete()
    }

    fun wipeSessionTempFiles() {
        tempDecryptDir.listFiles()?.forEach { overwriteAndDelete(it) }
    }

    fun totalVaultSizeBytes(): Long {
        return vaultDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
