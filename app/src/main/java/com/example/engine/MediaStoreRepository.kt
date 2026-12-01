package com.example.engine

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.MediaMetadataOverrideEntity
import com.example.data.model.MediaItem
import com.example.data.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

data class ExifDetail(
    val cameraMake: String = "",
    val cameraModel: String = "",
    val lensModel: String = "",
    val aperture: String = "",
    val shutterSpeed: String = "",
    val iso: String = "",
    val focalLength: String = "",
    val dateTimeOriginal: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val software: String = "",
    val flash: String = "",
    val whiteBalance: String = ""
)

class MediaStoreRepository(
    private val context: Context,
    private val motionPhotoEngine: MotionPhotoEngine
) {
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun loadAllMedia(
        overrides: Map<Long, MediaMetadataOverrideEntity>,
        includeTrashed: Boolean = false
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<MediaItem>()
        result.addAll(queryImages(overrides, includeTrashed))
        result.addAll(queryVideos(overrides, includeTrashed))
        result.sortByDescending { it.effectiveDateMillis }
        result
    }

    private fun queryImages(
        overrides: Map<Long, MediaMetadataOverrideEntity>,
        includeTrashed: Boolean
    ): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.DATE_ADDED)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.ORIENTATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
                add(MediaStore.Images.Media.VOLUME_NAME)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Images.Media.IS_FAVORITE)
                add(MediaStore.Images.Media.IS_TRASHED)
                add(MediaStore.Images.Media.DATE_EXPIRES)
            }
        }.toTypedArray()

        val cursor = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeTrashed) {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Images.Media.DATE_MODIFIED} DESC")
                }
                resolver.query(collection, projection, args, null)
            } else {
                resolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_ADDED} DESC"
                )
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }

        cursor?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val bucketIdCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val takenCol = c.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
            val modCol = c.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
            val sizeCol = c.getColumnIndex(MediaStore.Images.Media.SIZE)
            val widthCol = c.getColumnIndex(MediaStore.Images.Media.WIDTH)
            val heightCol = c.getColumnIndex(MediaStore.Images.Media.HEIGHT)
            val orientCol = c.getColumnIndex(MediaStore.Images.Media.ORIENTATION)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) else -1
            val volCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Images.Media.VOLUME_NAME) else -1
            val favCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Images.Media.IS_FAVORITE) else -1
            val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Images.Media.IS_TRASHED) else -1
            val expCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Images.Media.DATE_EXPIRES) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val name = c.getString(nameCol) ?: "IMG_$id.jpg"
                val mime = c.getString(mimeCol) ?: "image/jpeg"
                val bucketId = if (bucketIdCol >= 0) c.getString(bucketIdCol) ?: "default" else "default"
                val bucketName = if (bucketNameCol >= 0) c.getString(bucketNameCol) ?: "Pictures" else "Pictures"
                val dateTakenRaw = if (takenCol >= 0) c.getLong(takenCol) else 0L
                val dateAddedSec = if (addedCol >= 0) c.getLong(addedCol) else 0L
                val dateModSec = if (modCol >= 0) c.getLong(modCol) else 0L
                val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                val width = if (widthCol >= 0) c.getInt(widthCol) else 0
                val height = if (heightCol >= 0) c.getInt(heightCol) else 0
                val orientation = if (orientCol >= 0) c.getInt(orientCol) else 0
                val relPath = if (relPathCol >= 0) c.getString(relPathCol) ?: "" else ""
                val volume = if (volCol >= 0) c.getString(volCol) ?: "external_primary" else "external_primary"
                val sysFav = if (favCol >= 0) c.getInt(favCol) == 1 else false
                val sysTrashed = if (trashedCol >= 0) c.getInt(trashedCol) == 1 else false
                val expiresSec = if (expCol >= 0 && !c.isNull(expCol)) c.getLong(expCol) else null

                if (includeTrashed && !sysTrashed) continue
                if (!includeTrashed && sysTrashed) continue

                val ov = overrides[id]
                val lowerName = name.lowercase()
                val lowerPath = relPath.lowercase()
                val lowerBucket = bucketName.lowercase()

                val isGif = mime.equals("image/gif", ignoreCase = true) || lowerName.endsWith(".gif")
                val isRaw = lowerName.endsWith(".dng") || lowerName.endsWith(".raw") ||
                    lowerName.endsWith(".cr2") || lowerName.endsWith(".nef") || lowerName.endsWith(".arw") ||
                    mime.contains("x-adobe-dng", ignoreCase = true)
                val isMotion = (ov?.motionVideoOffset ?: -1L) > 0L ||
                    lowerName.contains("mvimg") || lowerName.contains(".mp.") || lowerName.startsWith("mp_")

                val isScreenshot = lowerPath.contains("screenshot") ||
                    lowerBucket.contains("screenshot") ||
                    lowerName.startsWith("screenshot") ||
                    lowerName.startsWith("scr_") ||
                    lowerName.startsWith("screen_") ||
                    lowerName.contains("captura")

                val isDownload = lowerPath.contains("download") || lowerBucket.contains("download")
                val isMessaging = lowerPath.contains("whatsapp") || lowerPath.contains("telegram") ||
                    lowerPath.contains("instagram") || lowerPath.contains("messenger") ||
                    lowerBucket.contains("whatsapp") || lowerBucket.contains("telegram")

                val hasCameraExif = !ov?.cameraMake.isNullOrBlank() || !ov?.cameraModel.isNullOrBlank()
                val looksCameraName = lowerName.startsWith("img_") || lowerName.startsWith("pxl_") ||
                    lowerName.startsWith("dsc") || lowerName.startsWith("dcim") || lowerName.startsWith("mvimg") ||
                    lowerName.matches(Regex("^20\\d{6}_\\d{6}.*"))
                val inCameraDir = lowerPath.contains("dcim/camera") || lowerBucket == "camera" || lowerPath.contains("dcim/opencamera")

                // Section 55.2: Do not classify screenshots, downloads, or messaging images as camera photos merely by folder
                val isCameraPhoto = ov?.manualCameraFlag ?: (
                    !isScreenshot && !isGif && !isDownload && !isMessaging &&
                        (hasCameraExif || (inCameraDir && looksCameraName) || (inCameraDir && !lowerName.contains("download")))
                    )

                val isPanorama = (width > 0 && height > 0 && (width.toFloat() / height.toFloat() >= 2.25f || height.toFloat() / width.toFloat() >= 2.25f)) ||
                    lowerName.contains("pano")
                val isHdr = lowerName.contains("hdr")
                val isUltraHdr = lowerName.contains("uhdr") || lowerName.contains("ultrahdr")
                val isPortrait = ov?.isPortraitMode == true || lowerName.contains("portrait") || lowerName.contains("bokeh")
                val isEdited = lowerPath.contains("edited") || lowerPath.contains("lumina") || lowerName.contains("_edit")
                val hasTransparency = mime.equals("image/png", ignoreCase = true) || mime.equals("image/webp", ignoreCase = true)

                val mediaKind = when {
                    isMotion -> MediaKind.MOTION_PHOTO
                    isGif -> MediaKind.GIF
                    isRaw -> MediaKind.RAW
                    else -> MediaKind.PHOTO
                }

                val effectiveTaken = ov?.captureDateOverrideMillis ?: dateTakenRaw

                items.add(
                    MediaItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        mimeType = mime,
                        mediaKind = mediaKind,
                        bucketId = bucketId,
                        bucketName = bucketName,
                        relativePath = relPath,
                        volumeName = volume,
                        dateTakenMillis = effectiveTaken,
                        dateAddedMillis = dateAddedSec * 1000L,
                        dateModifiedMillis = dateModSec * 1000L,
                        hasCaptureDate = effectiveTaken > 0L,
                        sizeBytes = size,
                        width = width,
                        height = height,
                        orientation = orientation,
                        latitude = ov?.exifLatitude,
                        longitude = ov?.exifLongitude,
                        placeLabel = ov?.manualPlaceLabel?.ifBlank { null },
                        isFavorite = sysFav || (ov?.isFavorite == true),
                        isArchived = ov?.isArchived == true,
                        isHidden = ov?.isHidden == true,
                        isTrashed = sysTrashed,
                        trashedExpiresMillis = expiresSec?.times(1000L),
                        motionVideoOffset = ov?.motionVideoOffset ?: -1L,
                        motionVideoLength = ov?.motionVideoLength ?: -1L,
                        cameraMake = ov?.cameraMake?.ifBlank { null },
                        cameraModel = ov?.cameraModel?.ifBlank { null },
                        isScreenshot = isScreenshot,
                        isCameraPhoto = isCameraPhoto,
                        isPanorama = isPanorama,
                        isHdr = isHdr,
                        isUltraHdr = isUltraHdr,
                        isPortrait = isPortrait,
                        isEdited = isEdited,
                        isAnimatedWebp = mime.equals("image/webp", ignoreCase = true) && lowerName.contains("anim"),
                        hasTransparency = hasTransparency,
                        ocrText = ov?.ocrText ?: "",
                        qrCodes = ov?.qrCodes ?: "",
                        userTags = ov?.userTagsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
                        userDescription = ov?.userDescription ?: ""
                    )
                )
            }
        }
        return items
    }

    private fun queryVideos(
        overrides: Map<Long, MediaMetadataOverrideEntity>,
        includeTrashed: Boolean
    ): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.DATE_TAKEN)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DURATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.VOLUME_NAME)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Video.Media.IS_FAVORITE)
                add(MediaStore.Video.Media.IS_TRASHED)
                add(MediaStore.Video.Media.DATE_EXPIRES)
            }
        }.toTypedArray()

        val cursor = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeTrashed) {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Video.Media.DATE_MODIFIED} DESC")
                }
                resolver.query(collection, projection, args, null)
            } else {
                resolver.query(
                    collection,
                    projection,
                    null,
                    null,
                    "${MediaStore.Video.Media.DATE_TAKEN} DESC, ${MediaStore.Video.Media.DATE_ADDED} DESC"
                )
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }

        cursor?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val bucketIdCol = c.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
            val bucketNameCol = c.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val takenCol = c.getColumnIndex(MediaStore.Video.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            val modCol = c.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
            val sizeCol = c.getColumnIndex(MediaStore.Video.Media.SIZE)
            val widthCol = c.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val heightCol = c.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            val durCol = c.getColumnIndex(MediaStore.Video.Media.DURATION)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) else -1
            val volCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME) else -1
            val favCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Video.Media.IS_FAVORITE) else -1
            val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Video.Media.IS_TRASHED) else -1
            val expCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.Video.Media.DATE_EXPIRES) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val name = c.getString(nameCol) ?: "VID_$id.mp4"
                val mime = c.getString(mimeCol) ?: "video/mp4"
                val bucketId = if (bucketIdCol >= 0) c.getString(bucketIdCol) ?: "videos" else "videos"
                val bucketName = if (bucketNameCol >= 0) c.getString(bucketNameCol) ?: "Movies" else "Movies"
                val dateTakenRaw = if (takenCol >= 0) c.getLong(takenCol) else 0L
                val dateAddedSec = if (addedCol >= 0) c.getLong(addedCol) else 0L
                val dateModSec = if (modCol >= 0) c.getLong(modCol) else 0L
                val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                val width = if (widthCol >= 0) c.getInt(widthCol) else 0
                val height = if (heightCol >= 0) c.getInt(heightCol) else 0
                val duration = if (durCol >= 0) c.getLong(durCol) else 0L
                val relPath = if (relPathCol >= 0) c.getString(relPathCol) ?: "" else ""
                val volume = if (volCol >= 0) c.getString(volCol) ?: "external_primary" else "external_primary"
                val sysFav = if (favCol >= 0) c.getInt(favCol) == 1 else false
                val sysTrashed = if (trashedCol >= 0) c.getInt(trashedCol) == 1 else false
                val expiresSec = if (expCol >= 0 && !c.isNull(expCol)) c.getLong(expCol) else null

                if (includeTrashed && !sysTrashed) continue
                if (!includeTrashed && sysTrashed) continue

                val lowerName = name.lowercase()
                val lowerPath = relPath.lowercase()
                val lowerBucket = bucketName.lowercase()
                // Exclude Motion Photo helper files if any exist in hidden cache
                if (lowerName.startsWith("mp_") && lowerPath.contains("lumina")) continue

                val ov = overrides[id]
                val effectiveTaken = ov?.captureDateOverrideMillis ?: dateTakenRaw
                val isScreenRecording = lowerPath.contains("screen") && (lowerPath.contains("record") || lowerBucket.contains("record")) ||
                    lowerName.startsWith("screen-") || lowerName.contains("screenrecord")
                val isSlowMotion = lowerName.contains("slomo") || lowerName.contains("slow_mo") || lowerName.contains("hfr")
                val isTimeLapse = lowerName.contains("timelapse") || lowerName.contains("hyperlapse")
                val isEdited = lowerPath.contains("edited") || lowerPath.contains("lumina")

                items.add(
                    MediaItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        mimeType = mime,
                        mediaKind = MediaKind.VIDEO,
                        bucketId = bucketId,
                        bucketName = bucketName,
                        relativePath = relPath,
                        volumeName = volume,
                        dateTakenMillis = effectiveTaken,
                        dateAddedMillis = dateAddedSec * 1000L,
                        dateModifiedMillis = dateModSec * 1000L,
                        hasCaptureDate = effectiveTaken > 0L,
                        sizeBytes = size,
                        width = width,
                        height = height,
                        durationMillis = duration,
                        latitude = ov?.exifLatitude,
                        longitude = ov?.exifLongitude,
                        placeLabel = ov?.manualPlaceLabel?.ifBlank { null },
                        isFavorite = sysFav || (ov?.isFavorite == true),
                        isArchived = ov?.isArchived == true,
                        isHidden = ov?.isHidden == true,
                        isTrashed = sysTrashed,
                        trashedExpiresMillis = expiresSec?.times(1000L),
                        isScreenRecording = isScreenRecording,
                        isSlowMotion = isSlowMotion,
                        isTimeLapse = isTimeLapse,
                        isEdited = isEdited,
                        userTags = ov?.userTagsCsv?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
                        userDescription = ov?.userDescription ?: ""
                    )
                )
            }
        }
        return items
    }

    suspend fun readExifDetails(uri: Uri): ExifDetail = withContext(Dispatchers.IO) {
        try {
            val origUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
            } else uri

            resolver.openInputStream(origUri)?.use { stream ->
                val exif = ExifInterface(stream)
                val latLon = exif.latLong
                ExifDetail(
                    cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE) ?: "",
                    cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "",
                    lensModel = exif.getAttribute(ExifInterface.TAG_LENS_MODEL) ?: "",
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" } ?: "",
                    shutterSpeed = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { exp ->
                        val d = exp.toDoubleOrNull()
                        if (d != null && d > 0 && d < 1) "1/${(1.0 / d).toInt()}s" else "${exp}s"
                    } ?: "",
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" } ?: "",
                    focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { "$it mm" } ?: "",
                    dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: "",
                    latitude = latLon?.getOrNull(0),
                    longitude = latLon?.getOrNull(1),
                    software = exif.getAttribute(ExifInterface.TAG_SOFTWARE) ?: "",
                    flash = exif.getAttribute(ExifInterface.TAG_FLASH) ?: "",
                    whiteBalance = exif.getAttribute(ExifInterface.TAG_WHITE_BALANCE) ?: ""
                )
            } ?: ExifDetail()
        } catch (_: Exception) {
            ExifDetail()
        }
    }

    suspend fun saveBitmapToGallery(
        bitmap: Bitmap,
        displayName: String,
        relativeFolder: String = "Pictures/Lumina",
        format: String = "JPEG",
        quality: Int = 92
    ): Uri? = withContext(Dispatchers.IO) {
        val (compressFormat, mime, ext) = when (format.uppercase()) {
            "PNG" -> Triple(Bitmap.CompressFormat.PNG, "image/png", "png")
            "WEBP" -> Triple(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP,
                "image/webp",
                "webp"
            )
            else -> Triple(Bitmap.CompressFormat.JPEG, "image/jpeg", "jpg")
        }
        val safeName = if (displayName.contains('.')) displayName else "$displayName.$ext"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, relativeFolder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out: OutputStream ->
                bitmap.compress(compressFormat, quality.coerceIn(50, 100), out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    suspend fun saveBytesToGallery(
        bytes: ByteArray,
        displayName: String,
        mimeType: String,
        relativeFolder: String,
        isVideo: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else if (mimeType == "application/pdf" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    suspend fun copyMediaToFolder(item: MediaItem, targetFolderName: String): Uri? = withContext(Dispatchers.IO) {
        try {
            val base = if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
            val rel = "$base/$targetFolderName"
            val bytes = resolver.openInputStream(item.uri)?.use { it.readBytes() } ?: return@withContext null
            saveBytesToGallery(bytes, item.displayName, item.mimeType, rel, item.isVideo)
        } catch (_: Exception) {
            null
        }
    }

    fun createTrashIntent(uris: List<Uri>, trash: Boolean): PendingIntent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.isNotEmpty()) {
            MediaStore.createTrashRequest(resolver, uris, trash)
        } else null
    }

    fun createPermanentDeleteIntent(uris: List<Uri>): PendingIntent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.isNotEmpty()) {
            MediaStore.createDeleteRequest(resolver, uris)
        } else null
    }

    fun createSystemFavoriteIntent(uris: List<Uri>, favorite: Boolean): PendingIntent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.isNotEmpty()) {
            MediaStore.createFavoriteRequest(resolver, uris, favorite)
        } else null
    }

    suspend fun createImportedMediaItems(uris: List<Uri>): List<MediaItem> = withContext(Dispatchers.IO) {
        uris.mapIndexed { idx, uri ->
            val name = queryDisplayName(uri) ?: "Imported_${idx + 1}.jpg"
            val mime = resolver.getType(uri) ?: "image/jpeg"
            val isVid = mime.startsWith("video/")
            val now = System.currentTimeMillis()
            MediaItem(
                id = -(uri.toString().hashCode().toLong().let { if (it == 0L) (idx + 1).toLong() else kotlin.math.abs(it) }),
                uri = uri,
                displayName = name,
                mimeType = mime,
                mediaKind = when {
                    isVid -> MediaKind.VIDEO
                    mime.equals("image/gif", ignoreCase = true) -> MediaKind.GIF
                    else -> MediaKind.PHOTO
                },
                bucketId = "picked_session",
                bucketName = "Selected Media",
                relativePath = "Selected/",
                volumeName = "picker",
                dateTakenMillis = now,
                dateAddedMillis = now,
                dateModifiedMillis = now,
                hasCaptureDate = false,
                sizeBytes = queryFileSize(uri),
                width = 0,
                height = 0
            )
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
    }

    private fun queryFileSize(uri: Uri): Long {
        return try {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) { 0L }
    }

    fun getAppCacheSizeBytes(): Long {
        fun dirSize(f: File): Long {
            if (!f.exists()) return 0L
            if (f.isFile) return f.length()
            return f.listFiles()?.sumOf { dirSize(it) } ?: 0L
        }
        return dirSize(context.cacheDir)
    }

    fun clearSafeAppCache(): Long {
        val before = getAppCacheSizeBytes()
        context.cacheDir.listFiles()?.forEach { child ->
            // Safe cache clearing: never touches MediaStore originals or Private Locker filesDir/vault
            child.deleteRecursively()
        }
        return before
    }
}
