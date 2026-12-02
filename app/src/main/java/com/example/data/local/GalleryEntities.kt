package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "virtual_albums")
data class VirtualAlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val coverUri: String? = null,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrderIndex: Int = 0,
    val isSmartAlbum: Boolean = false,
    val smartRuleJson: String = "",
    val excludeTimeline: Boolean = false,
    val excludeSearch: Boolean = false,
    val excludeMemories: Boolean = false,
    val excludeIndexing: Boolean = false,
    val excludeBackup: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "album_media_cross_ref", primaryKeys = ["albumId", "mediaId"])
data class AlbumMediaCrossRef(
    val albumId: Long,
    val mediaId: Long,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "media_metadata_overrides")
data class MediaMetadataOverrideEntity(
    @PrimaryKey val mediaId: Long,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val isArchived: Boolean = false,
    val userTagsCsv: String = "",
    val userDescription: String = "",
    val manualPlaceLabel: String = "",
    val manualCameraFlag: Boolean? = null,
    val captureDateOverrideMillis: Long? = null,
    val exactSha256: String = "",
    val perceptualDHash: Long = 0L,
    val blurScore: Double = -1.0,
    val ocrText: String = "",
    val qrCodes: String = "",
    val motionVideoOffset: Long = -1L,
    val motionVideoLength: Long = -1L,
    val cameraMake: String = "",
    val cameraModel: String = "",
    val exifLatitude: Double? = null,
    val exifLongitude: Double? = null,
    val isBlackAndWhite: Boolean = false,
    val isLowLight: Boolean = false,
    val isColorful: Boolean = false,
    val isPortraitMode: Boolean = false,
    val lastIndexedMillis: Long = 0L
)

@Entity(tableName = "folder_configs")
data class FolderConfigEntity(
    @PrimaryKey val bucketId: String,
    val customCoverUri: String? = null,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrderIndex: Int = 0,
    val excludeTimeline: Boolean = false,
    val excludeSearch: Boolean = false,
    val excludeMemories: Boolean = false,
    val excludeIndexing: Boolean = false,
    val excludeBackup: Boolean = false
)

@Entity(tableName = "pinned_cover_overrides")
data class PinnedCoverOverrideEntity(
    @PrimaryKey val pinnedKey: String,
    val coverUri: String
)

@Entity(tableName = "person_groups")
data class PersonGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isPet: Boolean = false,
    val name: String = "",
    val nickname: String = "",
    val isMe: Boolean = false,
    val isHidden: Boolean = false,
    val isExcludedFromMemories: Boolean = false,
    val coverMediaId: Long? = null,
    val featureVectorCsv: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "person_media_cross_ref", primaryKeys = ["groupId", "mediaId"])
data class PersonMediaCrossRef(
    val groupId: Long,
    val mediaId: Long,
    val faceBoxCsv: String = "",
    val confidence: Float = 1f,
    val isManual: Boolean = false
)

@Entity(tableName = "smart_categories")
data class SmartCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val groupName: String,
    val isCustom: Boolean = false,
    val isHidden: Boolean = false,
    val isPinned: Boolean = false,
    val coverMediaId: Long? = null
)

@Entity(tableName = "smart_category_media_cross_ref", primaryKeys = ["categoryId", "mediaId"])
data class SmartCategoryMediaCrossRef(
    val categoryId: String,
    val mediaId: Long,
    val confidence: Float = 0.8f,
    val isUserVerified: Boolean = false
)

@Entity(tableName = "memories")
data class MemoryCollectionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val memoryKind: String,
    val startMillis: Long,
    val endMillis: Long,
    val coverMediaId: Long?,
    val isCustom: Boolean = false,
    val isHidden: Boolean = false,
    val musicUri: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_media_cross_ref", primaryKeys = ["memoryId", "mediaId"])
data class MemoryMediaCrossRef(
    val memoryId: String,
    val mediaId: Long,
    val sortOrder: Int = 0
)

@Entity(tableName = "private_vault_albums")
data class PrivateVaultAlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "private_vault_items")
data class PrivateVaultItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalName: String,
    val mimeType: String,
    val encryptedFileName: String,
    val encryptedThumbName: String,
    val vaultAlbumId: Long? = null,
    val originalRelativePath: String = "",
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMillis: Long = 0L,
    val isMotionPhoto: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis(),
    val originalBucketId: String = "",
    val originalBucketName: String = "",
    val isFavorite: Boolean = false
)

@Entity(tableName = "creation_records")
data class CreationRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long? = null,
    val outputUri: String,
    val displayName: String,
    val mimeType: String,
    val creationType: String, // CreationType.id
    val sourceMediaIdsCsv: String = "",
    val outputPath: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "document_classifications")
data class DocumentClassificationEntity(
    @PrimaryKey val mediaId: Long,
    val categoryId: String, // DocumentCategory.id
    val confidence: Float = 0.7f,
    val sourceLevel: String = "RULES", // OCR, RULES, SCORER, USER
    val isUserVerified: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val modelType: String, // TEXT, VISION
    val repoId: String,
    val fileName: String,
    val mmprojFileName: String = "",
    val quantization: String = "Q4_K_M",
    val sizeBytes: Long = 0L,
    val estimatedRamMb: Int = 600,
    val localPath: String = "",
    val mmprojLocalPath: String = "",
    val sha256: String = "",
    val status: String = "NOT_DOWNLOADED", // NOT_DOWNLOADED, DOWNLOADING, PAUSED, DOWNLOADED, CORRUPT, FAILED
    val downloadedBytes: Long = 0L,
    val isCustomImport: Boolean = false,
    val isEnabled: Boolean = false,
    val compatibilityNote: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "backup_records")
data class BackupRecordEntity(
    @PrimaryKey val recordKey: String,
    val mediaId: Long,
    val displayName: String,
    val provider: String,
    val remoteFileId: String,
    val localSha256: String,
    val sizeBytes: Long,
    val status: String,
    val errorMessage: String = "",
    val backedUpAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "org_history")
data class OrgHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actionType: String,
    val summary: String,
    val payloadJson: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val canUndo: Boolean = true,
    val isUndone: Boolean = false
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "editor_presets")
data class EditorPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val presetType: String,
    val configJson: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)
