package com.example.data.model

import android.net.Uri

enum class MediaKind {
    PHOTO,
    VIDEO,
    GIF,
    MOTION_PHOTO,
    RAW
}

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED Black")
}

enum class AccentMode(val label: String) {
    DEFAULT("Default Blue"),
    DYNAMIC("Dynamic Color"),
    CURATED("Curated Preset"),
    CUSTOM("Custom Color")
}

enum class CuratedAccent(val label: String, val previewHex: Long) {
    BLUE("Blue", 0xFF1A73E8),
    GREEN("Green", 0xFF1E8E3E),
    PURPLE("Purple", 0xFF7B57E0),
    PINK("Pink", 0xFFD81B60),
    ORANGE("Orange", 0xFFE37400),
    TEAL("Teal", 0xFF00897B),
    NEUTRAL("Neutral Gray", 0xFF5F6368)
}

enum class PrivateAlbumVisibility(val label: String, val description: String) {
    VISIBLE("Visible in Albums", "Shown inside the More section on the Albums tab."),
    HIDDEN_FROM_ALBUMS("Hidden from Albums", "Hidden from Albums. Always accessible from Privacy & Security settings."),
    GESTURE_ACCESS("Gesture Access", "Hidden from Albums. Long-press the Albums title or open from Privacy & Security settings.")
}

enum class CreationType(val id: String, val label: String) {
    EDITED_PHOTO("edited_photo", "Edited Photos"),
    EDITED_VIDEO("edited_video", "Edited Videos"),
    COLLAGE("collage", "Collages"),
    GIF("gif", "GIFs"),
    MOVIE("movie", "Movies"),
    STITCH("stitch", "Stitches"),
    PDF("pdf", "PDFs"),
    CONTACT_SHEET("contact_sheet", "Contact Sheets"),
    EXTRACTED_FRAME("extracted_frame", "Extracted Frames"),
    BATCH_EXPORT("batch_export", "Batch Exports"),
    OTHER("other", "Other Creations");

    companion object {
        fun fromId(id: String): CreationType = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

enum class DocumentCategory(val id: String, val label: String) {
    SCREENSHOTS("screenshots", "Screenshots"),
    IDENTITY("identity", "Identity"),
    RECEIPTS("receipts", "Receipts"),
    INVOICES_BILLS("invoices_bills", "Invoices & Bills"),
    PAYMENT_BANKING("payment_banking", "Payment & Banking"),
    NOTES("notes", "Notes"),
    BOOKS_STUDY("books_study", "Books & Study Material"),
    FORMS_APPLICATIONS("forms_applications", "Forms & Applications"),
    CERTIFICATES("certificates", "Certificates"),
    TICKETS_BOOKINGS("tickets_bookings", "Tickets & Bookings"),
    EVENT_INFO("event_info", "Event Information"),
    MENUS("menus", "Menus"),
    RECIPES("recipes", "Recipes"),
    WORK_OFFICE("work_office", "Work & Office"),
    MEDICAL_HEALTH("medical_health", "Medical & Health"),
    SOCIAL_CHATS("social_chats", "Social & Chats"),
    QR_BARCODES("qr_barcodes", "QR & Barcodes"),
    OTHER_DOCUMENTS("other_documents", "Other Documents");

    companion object {
        fun fromId(id: String): DocumentCategory = entries.firstOrNull { it.id == id } ?: OTHER_DOCUMENTS
    }
}

enum class TimelineMode {
    DAYS, MONTHS, YEARS, ALL
}

enum class SortOrder(val label: String) {
    DATE_TAKEN_DESC("Newest Captured"),
    DATE_TAKEN_ASC("Oldest Captured"),
    DATE_ADDED_DESC("Recently Added"),
    DATE_MODIFIED_DESC("Recently Modified"),
    SIZE_DESC("Largest First"),
    NAME_ASC("Name (A–Z)")
}

enum class GridLayoutStyle {
    SQUARE, ASPECT_RATIO
}

enum class GridSpacingMode(val dpValue: Int) {
    EDGE_TO_EDGE(1),
    COMPACT(3),
    COMFORTABLE(8)
}

enum class AlbumKind {
    PINNED_RECENT,
    PINNED_CAMERA,
    PINNED_VIDEOS,
    PINNED_SCREENSHOTS,
    PINNED_FAVORITES,
    PINNED_MOTION,
    MAP_VIRTUAL,
    PHYSICAL_FOLDER,
    VIRTUAL_ALBUM,
    SMART_ALBUM,
    MEDIA_TYPE
}

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val mediaKind: MediaKind,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val volumeName: String,
    val dateTakenMillis: Long,
    val dateAddedMillis: Long,
    val dateModifiedMillis: Long,
    val hasCaptureDate: Boolean,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMillis: Long = 0L,
    val orientation: Int = 0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val placeLabel: String? = null,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val isHidden: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedExpiresMillis: Long? = null,
    val motionVideoOffset: Long = -1L,
    val motionVideoLength: Long = -1L,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val isScreenshot: Boolean = false,
    val isCameraPhoto: Boolean = false,
    val isScreenRecording: Boolean = false,
    val isPanorama: Boolean = false,
    val isHdr: Boolean = false,
    val isUltraHdr: Boolean = false,
    val isPortrait: Boolean = false,
    val isSlowMotion: Boolean = false,
    val isTimeLapse: Boolean = false,
    val isEdited: Boolean = false,
    val isAnimatedWebp: Boolean = false,
    val hasTransparency: Boolean = false,
    val ocrText: String = "",
    val qrCodes: String = "",
    val userTags: List<String> = emptyList(),
    val userDescription: String = ""
) {
    val isVideo: Boolean get() = mediaKind == MediaKind.VIDEO
    val isMotionPhoto: Boolean get() = mediaKind == MediaKind.MOTION_PHOTO || motionVideoOffset > 0L
    val isGif: Boolean get() = mediaKind == MediaKind.GIF || mimeType.equals("image/gif", ignoreCase = true)
    val isRaw: Boolean get() = mediaKind == MediaKind.RAW
    val megapixels: Double get() = (width.toLong() * height.toLong()) / 1_000_000.0
    val isHighResolution: Boolean get() = !isVideo && megapixels >= 12.0
    val is4kVideo: Boolean get() = isVideo && (maxOf(width, height) >= 3840 && maxOf(width, height) < 7680)
    val is8kVideo: Boolean get() = isVideo && maxOf(width, height) >= 7680
    val isLongVideo: Boolean get() = isVideo && durationMillis >= 5 * 60 * 1000L
    val isShortVideo: Boolean get() = isVideo && durationMillis in 1L..30_000L

    /**
     * Date priority:
     * 1. Valid original capture date (dateTakenMillis)
     * 2. Date added (dateAddedMillis)
     * 3. Modification date only when better metadata is unavailable
     */
    val effectiveDateMillis: Long
        get() = when {
            dateTakenMillis > 0L -> dateTakenMillis
            dateAddedMillis > 0L -> dateAddedMillis
            else -> dateModifiedMillis
        }
}

data class AlbumCollection(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val coverUri: Uri?,
    val mediaCount: Int,
    val totalSizeBytes: Long = 0L,
    val kind: AlbumKind,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val isExcludedTimeline: Boolean = false,
    val isExcludedSearch: Boolean = false,
    val isExcludedMemories: Boolean = false,
    val isExcludedIndexing: Boolean = false,
    val isExcludedBackup: Boolean = false,
    val folderPath: String = "",
    val volumeName: String = ""
)

data class SearchFilterState(
    val query: String = "",
    val mediaKindFilter: MediaKind? = null,
    val favoritesOnly: Boolean = false,
    val personGroupId: Long? = null,
    val categoryId: String? = null,
    val bucketId: String? = null,
    val placeQuery: String = "",
    val cameraQuery: String = "",
    val minSizeMb: Int = 0,
    val minDurationSec: Int = 0,
    val yearFilter: Int? = null,
    val monthFilter: Int? = null,
    val hasOcrTextOnly: Boolean = false,
    val hasQrCodeOnly: Boolean = false,
    val motionOnly: Boolean = false,
    val gifOnly: Boolean = false
)

data class DuplicateGroup(
    val groupId: String,
    val title: String,
    val isExact: Boolean,
    val items: List<MediaItem>,
    val recoverableBytes: Long
)

data class StorageStats(
    val totalCount: Int = 0,
    val photoCount: Int = 0,
    val videoCount: Int = 0,
    val totalBytes: Long = 0L,
    val photoBytes: Long = 0L,
    val videoBytes: Long = 0L,
    val screenshotBytes: Long = 0L,
    val motionPhotoBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val privateLockerBytes: Long = 0L,
    val recentlyDeletedBytes: Long = 0L,
    val appCacheBytes: Long = 0L,
    val localIndexBytes: Long = 0L,
    val recoverableBytes: Long = 0L,
    val folderBreakdown: List<Pair<String, Long>> = emptyList(),
    val volumeBreakdown: List<Pair<String, Long>> = emptyList()
)

data class LocationCluster(
    val id: String,
    val label: String,
    val centerLat: Double,
    val centerLon: Double,
    val items: List<MediaItem>,
    val photoCount: Int,
    val videoCount: Int,
    val isManualLabel: Boolean = false
)
