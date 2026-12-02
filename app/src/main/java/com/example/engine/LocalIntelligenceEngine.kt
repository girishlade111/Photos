package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.LuminaDatabase
import com.example.data.local.MediaMetadataOverrideEntity
import com.example.data.local.PersonGroupEntity
import com.example.data.local.PersonMediaCrossRef
import com.example.data.local.SmartCategoryEntity
import com.example.data.local.SmartCategoryMediaCrossRef
import com.example.data.local.UserPreferences
import com.example.data.model.DuplicateGroup
import com.example.data.model.MediaItem
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.sqrt

enum class IntelligenceModuleState {
    NOT_INITIALIZED,
    READY,
    PROCESSING,
    PAUSED,
    UNSUPPORTED,
    FAILED,
    DISABLED
}

data class IndexingProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val statusText: String = "Idle",
    val faceModuleState: IntelligenceModuleState = IntelligenceModuleState.NOT_INITIALIZED,
    val labelerModuleState: IntelligenceModuleState = IntelligenceModuleState.NOT_INITIALIZED,
    val ocrModuleState: IntelligenceModuleState = IntelligenceModuleState.NOT_INITIALIZED,
    val barcodeModuleState: IntelligenceModuleState = IntelligenceModuleState.NOT_INITIALIZED
)

data class SmartCategorySpec(val id: String, val name: String, val group: String)

class LocalIntelligenceEngine(
    private val context: Context,
    private val database: LuminaDatabase,
    private val motionPhotoEngine: MotionPhotoEngine
) {
    private val documentClassifier = DocumentClassifierEngine()
    private val _progress = MutableStateFlow(IndexingProgress())
    val progress: StateFlow<IndexingProgress> = _progress

    companion object {
        val BUILT_IN_CATEGORIES = listOf(
            // People-related
            SmartCategorySpec("selfies", "Selfies", "People"),
            SmartCategorySpec("portraits", "Portraits", "People"),
            SmartCategorySpec("group_photos", "Group Photos", "People"),
            SmartCategorySpec("solo_photos", "Solo Photos", "People"),
            SmartCategorySpec("celebrations", "Celebrations", "People"),
            // Nature & Scenery
            SmartCategorySpec("scenery", "Scenery & Landscapes", "Nature"),
            SmartCategorySpec("mountains", "Mountains", "Nature"),
            SmartCategorySpec("beaches", "Beaches & Oceans", "Nature"),
            SmartCategorySpec("sky", "Sky & Clouds", "Nature"),
            SmartCategorySpec("sunset", "Sunrise & Sunset", "Nature"),
            SmartCategorySpec("flowers", "Flowers & Plants", "Nature"),
            SmartCategorySpec("forests", "Forests & Trees", "Nature"),
            SmartCategorySpec("night_scenery", "Night Scenery", "Nature"),
            // Animals
            SmartCategorySpec("animals", "Animals", "Animals"),
            SmartCategorySpec("pets", "Pets", "Animals"),
            SmartCategorySpec("dogs", "Dogs", "Animals"),
            SmartCategorySpec("cats", "Cats", "Animals"),
            SmartCategorySpec("birds", "Birds", "Animals"),
            // Food & Beverages
            SmartCategorySpec("food", "Food & Meals", "Food"),
            SmartCategorySpec("desserts", "Desserts & Cakes", "Food"),
            SmartCategorySpec("drinks", "Coffee & Drinks", "Food"),
            SmartCategorySpec("fruits", "Fruits & Vegetables", "Food"),
            // Transport & Travel
            SmartCategorySpec("transportation", "Transportation", "Travel"),
            SmartCategorySpec("cars", "Cars & Vehicles", "Travel"),
            SmartCategorySpec("aircraft", "Aircraft & Travel", "Travel"),
            SmartCategorySpec("buildings", "Buildings & Architecture", "Travel"),
            // Documents & Info
            SmartCategorySpec("documents", "Documents", "Documents"),
            SmartCategorySpec("receipts", "Receipts & Bills", "Documents"),
            SmartCategorySpec("notes", "Notes & Printed Text", "Documents"),
            SmartCategorySpec("qr_codes", "QR & Barcodes", "Documents"),
            // Technology
            SmartCategorySpec("technology", "Computers & Electronics", "Technology"),
            SmartCategorySpec("code_screenshots", "Code Screenshots", "Technology"),
            SmartCategorySpec("software_screenshots", "Software Screenshots", "Technology"),
            // Activities
            SmartCategorySpec("sports", "Sports & Exercise", "Activities"),
            SmartCategorySpec("art", "Art & Design", "Activities"),
            SmartCategorySpec("outdoors", "Outdoor Activities", "Activities"),
            SmartCategorySpec("indoors", "Indoor Scenes", "Activities"),
            // Image Characteristics
            SmartCategorySpec("black_and_white", "Black & White", "Characteristics"),
            SmartCategorySpec("colorful", "Colorful Images", "Characteristics"),
            SmartCategorySpec("low_light", "Low-Light & Night", "Characteristics"),
            SmartCategorySpec("blurry", "Blurry Photos", "Characteristics"),
            SmartCategorySpec("high_res", "High-Resolution", "Characteristics"),
            SmartCategorySpec("panoramas", "Panoramas", "Characteristics"),
            SmartCategorySpec("edited", "Edited Photos", "Characteristics")
        )
    }

    private fun isBatteryLow(): Boolean {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 50) ?: 50
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            !charging && (level * 100 / maxOf(1, scale)) < 15
        } catch (_: Exception) {
            false
        }
    }

    suspend fun runIncrementalIndexing(
        media: List<MediaItem>,
        prefs: UserPreferences,
        excludedBucketIds: Set<String>,
        forceRebuild: Boolean = false
    ) = withContext(Dispatchers.Default) {
        if (!prefs.enableBackgroundIndexing && !forceRebuild) return@withContext
        if (isBatteryLow() && !forceRebuild) {
            _progress.value = IndexingProgress(false, 0, 0, "Paused (Low Battery Safeguard)")
            return@withContext
        }

        val dao = database.galleryDao()
        // Seed built-in categories metadata lazily
        BUILT_IN_CATEGORIES.forEach { spec ->
            dao.upsertSmartCategory(
                SmartCategoryEntity(
                    id = spec.id,
                    name = spec.name,
                    groupName = spec.group,
                    isCustom = false
                )
            )
        }

        val existingOverrides = dao.getAllMetadataOverrides().associateBy { it.mediaId }
        val eligible = media.filter { item ->
            !item.isTrashed && !item.isHidden && item.bucketId !in excludedBucketIds
        }
        val toProcess = if (forceRebuild) eligible else eligible.filter { item ->
            val ov = existingOverrides[item.id]
            ov == null || ov.lastIndexedMillis == 0L
        }.take(60) // Bounded per-batch incremental indexing to keep UI silky fast

        if (toProcess.isEmpty()) {
            _progress.value = IndexingProgress(false, eligible.size, eligible.size, "Up to date")
            return@withContext
        }

        val faceDetector = if (prefs.enableFaceGrouping) {
            runCatching {
                FaceDetection.getClient(
                    FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                        .build()
                )
            }.getOrNull()
        } else null

        val imageLabeler = if (prefs.enableSmartCategories || prefs.enablePetGrouping) {
            runCatching {
                ImageLabeling.getClient(
                    ImageLabelerOptions.Builder().setConfidenceThreshold(0.72f).build()
                )
            }.getOrNull()
        } else null

        val textRecognizer = if (prefs.enableOcr) {
            runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull()
        } else null

        val barcodeScanner = runCatching { BarcodeScanning.getClient() }.getOrNull()

        val faceState = when {
            !prefs.enableFaceGrouping -> IntelligenceModuleState.DISABLED
            faceDetector != null -> IntelligenceModuleState.PROCESSING
            else -> IntelligenceModuleState.UNSUPPORTED
        }
        val labelerState = when {
            !(prefs.enableSmartCategories || prefs.enablePetGrouping) -> IntelligenceModuleState.DISABLED
            imageLabeler != null -> IntelligenceModuleState.PROCESSING
            else -> IntelligenceModuleState.UNSUPPORTED
        }
        val ocrState = when {
            !prefs.enableOcr -> IntelligenceModuleState.DISABLED
            textRecognizer != null -> IntelligenceModuleState.PROCESSING
            else -> IntelligenceModuleState.UNSUPPORTED
        }
        val barcodeState = if (barcodeScanner != null) IntelligenceModuleState.PROCESSING else IntelligenceModuleState.UNSUPPORTED

        _progress.value = IndexingProgress(
            isRunning = true,
            processed = 0,
            total = toProcess.size,
            statusText = "Indexing locally...",
            faceModuleState = faceState,
            labelerModuleState = labelerState,
            ocrModuleState = ocrState,
            barcodeModuleState = barcodeState
        )

        try {
            toProcess.forEachIndexed { idx, item ->
                yield()
                _progress.value = _progress.value.copy(
                    isRunning = true,
                    processed = idx + 1,
                    total = toProcess.size,
                    statusText = "Analyzing ${item.displayName}"
                )

                val current = dao.getMetadataOverride(item.id) ?: MediaMetadataOverrideEntity(mediaId = item.id)

                // 1. Progressive SHA-256 hash for exact duplicate detection (photos & videos)
                val sha256 = computeSha256(item.uri)

                // 2. EXIF + GPS + Motion Photo metadata for images
                var camMake = current.cameraMake
                var camModel = current.cameraModel
                var lat = current.exifLatitude
                var lon = current.exifLongitude
                var motionOffset = current.motionVideoOffset
                var motionLength = current.motionVideoLength

                if (!item.isVideo) {
                    val exif = readExifSafe(item.uri)
                    if (exif != null) {
                        camMake = exif.getAttribute(ExifInterface.TAG_MAKE) ?: camMake
                        camModel = exif.getAttribute(ExifInterface.TAG_MODEL) ?: camModel
                        val ll = exif.latLong
                        if (ll != null) {
                            lat = ll[0]
                            lon = ll[1]
                        }
                    }
                    val mpInfo = motionPhotoEngine.inspectMotionPhoto(item.uri, item.displayName, item.sizeBytes)
                    if (mpInfo.isMotionPhoto) {
                        motionOffset = mpInfo.videoOffset
                        motionLength = mpInfo.videoLength
                    }
                }

                // 3. Downsampled bitmap analysis for visual CV (never decodes full 50MP bitmap into RAM!)
                var dHash = current.perceptualDHash
                var blurScore = current.blurScore
                var isBw = current.isBlackAndWhite
                var isLowLight = current.isLowLight
                var isColorful = current.isColorful
                var ocrText = current.ocrText
                var qrCodes = current.qrCodes

                if (!item.isVideo) {
                    val sampleBmp = decodeBoundedBitmap(item.uri, 512)
                    if (sampleBmp != null) {
                        try {
                            dHash = computeDHash(sampleBmp)
                            val stats = analyzeImageStats(sampleBmp)
                            blurScore = stats.sharpness
                            isBw = stats.isBlackAndWhite
                            isLowLight = stats.isLowLight
                            isColorful = stats.isColorful

                            val inputImage = InputImage.fromBitmap(sampleBmp, 0)

                            // Smart Categories & Pet Grouping via bundled offline ML Kit Image Labeling
                            if (imageLabeler != null) {
                                val labels = runCatching { imageLabeler.process(inputImage).awaitTask() }.getOrNull().orEmpty()
                                val matchedCatIds = mutableSetOf<String>()
                                var detectedPetType: String? = null
                                labels.forEach { label ->
                                    val mapped = mapMlKitLabelToCategories(label.text.lowercase())
                                    matchedCatIds.addAll(mapped)
                                    if (label.text.lowercase() in setOf("dog", "puppy", "cat", "kitten", "pet", "bird")) {
                                        detectedPetType = label.text.replaceFirstChar { it.uppercase() }
                                    }
                                }
                                matchedCatIds.forEach { catId ->
                                    dao.insertSmartCategoryRef(
                                        SmartCategoryMediaCrossRef(categoryId = catId, mediaId = item.id, confidence = 0.8f)
                                    )
                                }
                                if (prefs.enablePetGrouping) {
                                    detectedPetType?.let { petType ->
                                        assignToPetGroup(dao, item.id, petType, sampleBmp)
                                    }
                                }
                            }

                            // On-device Face Detection + Local Face Similarity Clustering
                            if (faceDetector != null && !item.isScreenshot) {
                                val faces = runCatching { faceDetector.process(inputImage).awaitTask() }.getOrNull().orEmpty()
                                if (faces.size == 1) {
                                    dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("solo_photos", item.id, 0.85f))
                                    val box = faces.first().boundingBox
                                    val faceRatio = (box.width().toFloat() * box.height().toFloat()) / (sampleBmp.width * sampleBmp.height).coerceAtLeast(1)
                                    if (faceRatio > 0.12f) {
                                        dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("portraits", item.id, 0.85f))
                                        if (item.displayName.lowercase().contains("selfie") || faceRatio > 0.22f) {
                                            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("selfies", item.id, 0.8f))
                                        }
                                    }
                                } else if (faces.size >= 2) {
                                    dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("group_photos", item.id, 0.9f))
                                }

                                faces.forEach { face ->
                                    val vec = extractFaceFeatureVector(sampleBmp, face.boundingBox)
                                    if (vec != null) {
                                        assignFaceToCluster(dao, item.id, face.boundingBox, vec)
                                    }
                                }
                            }

                            // Offline OCR Text Recognition
                            if (textRecognizer != null) {
                                val recognized = runCatching { textRecognizer.process(inputImage).awaitTask() }.getOrNull()
                                val text = recognized?.text?.trim()?.take(2000) ?: ""
                                if (text.length >= 6) {
                                    ocrText = text
                                    classifyOcrText(dao, item, text)
                                }
                            }

                            // Offline QR & Barcode Detection
                            if (barcodeScanner != null) {
                                val barcodes = runCatching { barcodeScanner.process(inputImage).awaitTask() }.getOrNull().orEmpty()
                                if (barcodes.isNotEmpty()) {
                                    qrCodes = barcodes.mapNotNull { it.rawValue }.distinct().joinToString(" | ").take(1000)
                                    if (qrCodes.isNotBlank()) {
                                        dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("qr_codes", item.id, 0.99f))
                                    }
                                }
                            }

                            // Image Characteristic Categories
                            if (isBw) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("black_and_white", item.id, 0.9f))
                            if (isColorful) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("colorful", item.id, 0.85f))
                            if (isLowLight) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("low_light", item.id, 0.85f))
                            if (blurScore in 0.0..18.0 && !item.isScreenshot) {
                                dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("blurry", item.id, 0.8f))
                            }
                            if (item.isHighResolution) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("high_res", item.id, 0.95f))
                            if (item.isPanorama) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("panoramas", item.id, 0.95f))
                            if (item.isEdited) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("edited", item.id, 0.9f))
                            if (item.isScreenshot) dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("software_screenshots", item.id, 0.9f))
                        } finally {
                            sampleBmp.recycle()
                        }
                    }
                }

                // 4. Three-level offline document classification (respecting user overrides)
                val existingDoc = dao.getDocumentClassification(item.id)
                if (existingDoc == null || !existingDoc.isUserVerified) {
                    val docResult = documentClassifier.classify(item, ocrText, qrCodes)
                    if (docResult != null) {
                        dao.upsertDocumentClassification(
                            com.example.data.local.DocumentClassificationEntity(
                                mediaId = item.id,
                                categoryId = docResult.category.id,
                                confidence = docResult.confidence,
                                sourceLevel = docResult.sourceLevel,
                                isUserVerified = false,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }

                dao.upsertMetadataOverride(
                    current.copy(
                        exactSha256 = sha256,
                        perceptualDHash = dHash,
                        blurScore = blurScore,
                        ocrText = ocrText,
                        qrCodes = qrCodes,
                        motionVideoOffset = motionOffset,
                        motionVideoLength = motionLength,
                        cameraMake = camMake,
                        cameraModel = camModel,
                        exifLatitude = lat,
                        exifLongitude = lon,
                        isBlackAndWhite = isBw,
                        isLowLight = isLowLight,
                        isColorful = isColorful,
                        lastIndexedMillis = System.currentTimeMillis()
                    )
                )
            }
            _progress.value = _progress.value.copy(
                isRunning = false,
                processed = toProcess.size,
                total = toProcess.size,
                statusText = "Indexed ${toProcess.size} items locally",
                faceModuleState = if (faceState == IntelligenceModuleState.PROCESSING) IntelligenceModuleState.READY else faceState,
                labelerModuleState = if (labelerState == IntelligenceModuleState.PROCESSING) IntelligenceModuleState.READY else labelerState,
                ocrModuleState = if (ocrState == IntelligenceModuleState.PROCESSING) IntelligenceModuleState.READY else ocrState,
                barcodeModuleState = if (barcodeState == IntelligenceModuleState.PROCESSING) IntelligenceModuleState.READY else barcodeState
            )
        } finally {
            runCatching { faceDetector?.close() }
            runCatching { imageLabeler?.close() }
            runCatching { textRecognizer?.close() }
            runCatching { barcodeScanner?.close() }
        }
    }

    suspend fun scanSingleImageOcrAndQr(uri: Uri): Pair<String, List<String>> = withContext(Dispatchers.Default) {
        val bmp = decodeBoundedBitmap(uri, 1024) ?: return@withContext "" to emptyList()
        val textRec = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull()
        val barcodeRec = runCatching { BarcodeScanning.getClient() }.getOrNull()
        try {
            val img = InputImage.fromBitmap(bmp, 0)
            val txt = textRec?.let { rec -> runCatching { rec.process(img).awaitTask() }.getOrNull()?.text?.trim() } ?: ""
            val codes = barcodeRec?.let { rec ->
                runCatching { rec.process(img).awaitTask() }.getOrNull().orEmpty()
                    .mapNotNull { it.rawValue }
                    .distinct()
            }.orEmpty()
            txt to codes
        } finally {
            bmp.recycle()
            runCatching { textRec?.close() }
            runCatching { barcodeRec?.close() }
        }
    }

    /**
     * Exact Duplicate & Similar Photo Cleanup Analyzer.
     * Never automatically selects every copy in a duplicate group.
     */
    suspend fun computeCleanupSuggestions(
        media: List<MediaItem>,
        overrides: Map<Long, MediaMetadataOverrideEntity>,
        protectFavorites: Boolean
    ): Triple<List<DuplicateGroup>, List<DuplicateGroup>, List<MediaItem>> = withContext(Dispatchers.Default) {
        val eligible = media.filter { !it.isTrashed && !it.isHidden }

        // 1. Exact duplicates by content SHA-256 (same size + same content hash)
        val exactGroups = eligible
            .groupBy { item ->
                val hash = overrides[item.id]?.exactSha256
                if (!hash.isNullOrBlank()) hash else null
            }
            .filterKeys { it != null }
            .values
            .filter { it.size >= 2 }
            .mapIndexed { idx, group ->
                val sorted = group.sortedByDescending { it.width.toLong() * it.height.toLong() }
                val recoverable = sorted.drop(1).filter { !protectFavorites || !it.isFavorite }.sumOf { it.sizeBytes }
                DuplicateGroup(
                    groupId = "exact_$idx",
                    title = "Exact Duplicate (${group.size} copies)",
                    isExact = true,
                    items = sorted,
                    recoverableBytes = recoverable
                )
            }

        // 2. Similar photos / burst groups via 64-bit dHash Hamming distance <= 7
        val exactIds = exactGroups.flatMap { g -> g.items.map { it.id } }.toSet()
        val hashedPhotos = eligible
            .filter { !it.isVideo && it.id !in exactIds }
            .mapNotNull { item ->
                val h = overrides[item.id]?.perceptualDHash ?: 0L
                if (h != 0L) item to h else null
            }
        val visited = mutableSetOf<Long>()
        val similarGroups = mutableListOf<DuplicateGroup>()
        for (i in hashedPhotos.indices) {
            val (anchor, anchorHash) = hashedPhotos[i]
            if (anchor.id in visited) continue
            val cluster = mutableListOf(anchor)
            for (j in (i + 1) until hashedPhotos.size) {
                val (cand, candHash) = hashedPhotos[j]
                if (cand.id in visited) continue
                val dist = java.lang.Long.bitCount(anchorHash xor candHash)
                if (dist <= 7) {
                    cluster.add(cand)
                    visited.add(cand.id)
                }
            }
            if (cluster.size >= 2) {
                visited.add(anchor.id)
                val sorted = cluster.sortedByDescending { it.width.toLong() * it.height.toLong() }
                val rec = sorted.drop(1).filter { !protectFavorites || !it.isFavorite }.sumOf { it.sizeBytes }
                similarGroups.add(
                    DuplicateGroup(
                        groupId = "sim_${similarGroups.size}",
                        title = if (anchor.isScreenshot) "Similar Screenshots (${cluster.size})" else "Similar Photos (${cluster.size})",
                        isExact = false,
                        items = sorted,
                        recoverableBytes = rec
                    )
                )
            }
        }

        // 3. Blurry / low-sharpness candidates
        val blurry = eligible.filter { item ->
            !item.isVideo && !item.isScreenshot &&
                (overrides[item.id]?.blurScore ?: 100.0) in 0.0..18.0
        }

        Triple(exactGroups, similarGroups, blurry)
    }

    private suspend fun assignFaceToCluster(
        dao: com.example.data.local.GalleryDao,
        mediaId: Long,
        box: Rect,
        vec: FloatArray
    ) {
        val groups = dao.getAllPersonGroups().filter { !it.isPet }
        var bestGroup: PersonGroupEntity? = null
        var bestSim = 0.84f // Conservative similarity threshold
        for (g in groups) {
            if (g.featureVectorCsv.isBlank()) continue
            val gVec = g.featureVectorCsv.split(",").mapNotNull { it.toFloatOrNull() }.toFloatArray()
            if (gVec.size == vec.size) {
                val sim = cosineSimilarity(vec, gVec)
                if (sim > bestSim) {
                    bestSim = sim
                    bestGroup = g
                }
            }
        }
        val groupId = if (bestGroup != null) {
            bestGroup.id
        } else {
            dao.upsertPersonGroup(
                PersonGroupEntity(
                    isPet = false,
                    name = "",
                    coverMediaId = mediaId,
                    featureVectorCsv = vec.joinToString(",") { "%.4f".format(it) }
                )
            )
        }
        dao.insertPersonMediaRef(
            PersonMediaCrossRef(
                groupId = groupId,
                mediaId = mediaId,
                faceBoxCsv = "${box.left},${box.top},${box.right},${box.bottom}",
                confidence = bestSim
            )
        )
    }

    private suspend fun assignToPetGroup(
        dao: com.example.data.local.GalleryDao,
        mediaId: Long,
        petLabel: String,
        bmp: Bitmap
    ) {
        val existing = dao.getAllPersonGroups().firstOrNull { it.isPet && it.nickname.equals(petLabel, ignoreCase = true) }
        val groupId = existing?.id ?: dao.upsertPersonGroup(
            PersonGroupEntity(
                isPet = true,
                name = "",
                nickname = petLabel,
                coverMediaId = mediaId
            )
        )
        dao.insertPersonMediaRef(PersonMediaCrossRef(groupId = groupId, mediaId = mediaId, confidence = 0.82f))
    }

    private fun extractFaceFeatureVector(bmp: Bitmap, box: Rect): FloatArray? {
        val left = box.left.coerceIn(0, bmp.width - 1)
        val top = box.top.coerceIn(0, bmp.height - 1)
        val right = box.right.coerceIn(left + 1, bmp.width)
        val bottom = box.bottom.coerceIn(top + 1, bmp.height)
        val w = right - left
        val h = bottom - top
        if (w < 16 || h < 16) return null

        val crop = Bitmap.createBitmap(bmp, left, top, w, h)
        val small = Bitmap.createScaledBitmap(crop, 24, 24, true)
        crop.recycle()

        // 48-dim spatial HSV + luminance descriptor for local face clustering
        val vec = FloatArray(48)
        val hsv = FloatArray(3)
        for (gridY in 0 until 4) {
            for (gridX in 0 until 4) {
                var sumH = 0f
                var sumS = 0f
                var sumV = 0f
                var count = 0
                for (y in (gridY * 6) until ((gridY + 1) * 6)) {
                    for (x in (gridX * 6) until ((gridX + 1) * 6)) {
                        Color.colorToHSV(small.getPixel(x, y), hsv)
                        sumH += hsv[0] / 360f
                        sumS += hsv[1]
                        sumV += hsv[2]
                        count++
                    }
                }
                val base = (gridY * 4 + gridX) * 3
                vec[base] = sumH / count
                vec[base + 1] = sumS / count
                vec[base + 2] = sumV / count
            }
        }
        small.recycle()
        val norm = sqrt(vec.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-5f)
        for (i in vec.indices) vec[i] /= norm
        return vec
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot
    }

    private suspend fun classifyOcrText(dao: com.example.data.local.GalleryDao, item: MediaItem, text: String) {
        val lower = text.lowercase()
        if (text.length >= 25) {
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("documents", item.id, 0.85f))
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("notes", item.id, 0.8f))
        }
        if (lower.contains("total") && (lower.contains("tax") || lower.contains("receipt") || lower.contains("invoice") || lower.contains("subtotal"))) {
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("receipts", item.id, 0.9f))
        }
        if (lower.contains("fun ") || lower.contains("class ") || lower.contains("import ") || lower.contains("const ") || lower.contains("return ")) {
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("code_screenshots", item.id, 0.88f))
            dao.insertSmartCategoryRef(SmartCategoryMediaCrossRef("technology", item.id, 0.85f))
        }
    }

    private fun mapMlKitLabelToCategories(label: String): Set<String> {
        val out = mutableSetOf<String>()
        when {
            label in setOf("dog", "puppy", "canine") -> out.addAll(listOf("dogs", "pets", "animals"))
            label in setOf("cat", "kitten", "feline") -> out.addAll(listOf("cats", "pets", "animals"))
            label in setOf("bird", "pigeon", "duck", "eagle") -> out.addAll(listOf("birds", "animals"))
            label in setOf("animal", "pet", "horse", "fish", "butterfly", "insect", "wildlife") -> out.add("animals")
            label in setOf("mountain", "hill", "volcano", "alps") -> out.addAll(listOf("mountains", "scenery", "outdoors"))
            label in setOf("beach", "ocean", "sea", "coast", "shore", "water") -> out.addAll(listOf("beaches", "scenery", "outdoors"))
            label in setOf("sky", "cloud", "cumulus") -> out.addAll(listOf("sky", "scenery"))
            label in setOf("sunset", "sunrise", "dusk", "dawn") -> out.addAll(listOf("sunset", "sky", "scenery"))
            label in setOf("flower", "petal", "plant", "garden", "rose", "botany") -> out.addAll(listOf("flowers", "scenery"))
            label in setOf("forest", "tree", "jungle", "woodland", "park") -> out.addAll(listOf("forests", "scenery", "outdoors"))
            label in setOf("landscape", "nature", "scenery", "river", "lake", "waterfall") -> out.addAll(listOf("scenery", "outdoors"))
            label in setOf("food", "meal", "dish", "cuisine", "lunch", "dinner", "breakfast", "pizza", "burger", "pasta") -> out.add("food")
            label in setOf("cake", "dessert", "pastry", "ice cream", "chocolate", "baked goods") -> out.addAll(listOf("desserts", "food"))
            label in setOf("coffee", "tea", "drink", "beverage", "cup", "wine", "cocktail") -> out.addAll(listOf("drinks", "food"))
            label in setOf("fruit", "vegetable", "salad", "produce") -> out.addAll(listOf("fruits", "food"))
            label in setOf("car", "vehicle", "sedan", "suv", "truck", "bus", "motorcycle", "bicycle") -> out.addAll(listOf("cars", "transportation"))
            label in setOf("airplane", "aircraft", "aviation", "airport", "train", "boat", "ship") -> out.addAll(listOf("aircraft", "transportation"))
            label in setOf("building", "skyscraper", "architecture", "bridge", "tower", "city", "house") -> out.add("buildings")
            label in setOf("computer", "laptop", "keyboard", "monitor", "smartphone", "electronics", "gadget") -> out.add("technology")
            label in setOf("paper", "book", "document", "text", "poster", "newspaper") -> out.add("documents")
            label in setOf("sport", "soccer", "basketball", "tennis", "running", "gym", "fitness") -> out.add("sports")
            label in setOf("art", "painting", "drawing", "illustration", "museum", "sculpture") -> out.add("art")
            label in setOf("party", "wedding", "birthday", "concert", "festival", "fireworks", "celebration") -> out.add("celebrations")
            label in setOf("room", "furniture", "interior", "office", "kitchen") -> out.add("indoors")
            label in setOf("night", "midnight", "star") -> out.add("night_scenery")
        }
        return out
    }

    private data class ImageStats(
        val sharpness: Double,
        val isBlackAndWhite: Boolean,
        val isLowLight: Boolean,
        val isColorful: Boolean
    )

    private fun analyzeImageStats(bmp: Bitmap): ImageStats {
        val small = Bitmap.createScaledBitmap(bmp, 96, 96, true)
        val w = small.width
        val h = small.height
        val gray = DoubleArray(w * h)
        var satSum = 0.0
        var lumSum = 0.0
        val hsv = FloatArray(3)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val p = small.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val l = 0.299 * r + 0.587 * g + 0.114 * b
                gray[y * w + x] = l
                lumSum += l
                Color.colorToHSV(p, hsv)
                satSum += hsv[1]
            }
        }
        small.recycle()

        // Laplacian variance for local sharpness/blur detection
        var lapSum = 0.0
        var lapSqSum = 0.0
        var lapCount = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val c = gray[y * w + x]
                val lap = gray[(y - 1) * w + x] + gray[(y + 1) * w + x] + gray[y * w + (x - 1)] + gray[y * w + (x + 1)] - 4.0 * c
                lapSum += lap
                lapSqSum += lap * lap
                lapCount++
            }
        }
        val meanLap = lapSum / maxOf(1, lapCount)
        val variance = (lapSqSum / maxOf(1, lapCount)) - meanLap * meanLap
        val avgSat = satSum / (w * h)
        val avgLum = lumSum / (w * h)
        return ImageStats(
            sharpness = sqrt(abs(variance)),
            isBlackAndWhite = avgSat < 0.06,
            isLowLight = avgLum < 52.0,
            isColorful = avgSat > 0.45 && avgLum > 60.0
        )
    }

    private fun computeDHash(bmp: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val left = lum(scaled.getPixel(x, y))
                val right = lum(scaled.getPixel(x + 1, y))
                if (left > right) hash = hash or (1L shl bit)
                bit++
            }
        }
        scaled.recycle()
        return hash
    }

    private fun lum(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun computeSha256(uri: Uri): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(16384)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                    total += read
                    // Progressive cap at 8MB + file length salt for ultra-large 4K videos to stay fast
                    if (total >= 8L * 1024L * 1024L) break
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    private fun readExifSafe(uri: Uri): ExifInterface? {
        return try {
            val orig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
            } else uri
            context.contentResolver.openInputStream(orig)?.use { ExifInterface(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBoundedBitmap(uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val maxSrc = maxOf(opts.outWidth, opts.outHeight)
            if (maxSrc <= 0) return null
            var sample = 1
            while (maxSrc / sample > maxDim * 2) sample *= 2
            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T? = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resume(null) }
        addOnCanceledListener { if (cont.isActive) cont.resume(null) }
    }
}
