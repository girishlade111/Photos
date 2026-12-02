package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GalleryDao {
    // Virtual Albums
    @Query("SELECT * FROM virtual_albums ORDER BY isPinned DESC, sortOrderIndex ASC, createdAtMillis DESC")
    fun observeVirtualAlbums(): Flow<List<VirtualAlbumEntity>>

    @Query("SELECT * FROM virtual_albums")
    suspend fun getAllVirtualAlbums(): List<VirtualAlbumEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVirtualAlbum(album: VirtualAlbumEntity): Long

    @Query("DELETE FROM virtual_albums WHERE id = :albumId")
    suspend fun deleteVirtualAlbum(albumId: Long)

    @Query("SELECT * FROM album_media_cross_ref")
    fun observeAlbumMemberships(): Flow<List<AlbumMediaCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addMediaToVirtualAlbum(ref: AlbumMediaCrossRef)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId AND mediaId = :mediaId")
    suspend fun removeMediaFromVirtualAlbum(albumId: Long, mediaId: Long)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId")
    suspend fun clearVirtualAlbum(albumId: Long)

    // Metadata Overrides & Local Index Cache
    @Query("SELECT * FROM media_metadata_overrides")
    fun observeMetadataOverrides(): Flow<List<MediaMetadataOverrideEntity>>

    @Query("SELECT * FROM media_metadata_overrides WHERE mediaId = :mediaId")
    suspend fun getMetadataOverride(mediaId: Long): MediaMetadataOverrideEntity?

    @Query("SELECT * FROM media_metadata_overrides")
    suspend fun getAllMetadataOverrides(): List<MediaMetadataOverrideEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadataOverride(entity: MediaMetadataOverrideEntity)

    @Query("UPDATE media_metadata_overrides SET ocrText = ''")
    suspend fun clearAllOcrText()

    @Query("UPDATE media_metadata_overrides SET lastIndexedMillis = 0, exactSha256 = '', perceptualDHash = 0, blurScore = -1.0, ocrText = '', qrCodes = ''")
    suspend fun resetAllDerivedIndexes()

    // Physical Folder Configs & Pinned Covers
    @Query("SELECT * FROM folder_configs")
    fun observeFolderConfigs(): Flow<List<FolderConfigEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolderConfig(config: FolderConfigEntity)

    @Query("SELECT * FROM pinned_cover_overrides")
    fun observePinnedCovers(): Flow<List<PinnedCoverOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedCover(cover: PinnedCoverOverrideEntity)

    @Query("DELETE FROM pinned_cover_overrides")
    suspend fun clearPinnedCovers()

    // People & Pets
    @Query("SELECT * FROM person_groups ORDER BY isMe DESC, name ASC, id ASC")
    fun observePersonGroups(): Flow<List<PersonGroupEntity>>

    @Query("SELECT * FROM person_groups")
    suspend fun getAllPersonGroups(): List<PersonGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPersonGroup(group: PersonGroupEntity): Long

    @Query("DELETE FROM person_groups WHERE id = :groupId")
    suspend fun deletePersonGroup(groupId: Long)

    @Query("SELECT * FROM person_media_cross_ref")
    fun observePersonMediaRefs(): Flow<List<PersonMediaCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersonMediaRef(ref: PersonMediaCrossRef)

    @Query("DELETE FROM person_media_cross_ref WHERE groupId = :groupId AND mediaId = :mediaId")
    suspend fun removePersonMediaRef(groupId: Long, mediaId: Long)

    @Query("UPDATE person_media_cross_ref SET groupId = :targetGroupId WHERE groupId = :sourceGroupId")
    suspend fun reassignPersonMedia(sourceGroupId: Long, targetGroupId: Long)

    @Query("DELETE FROM person_media_cross_ref WHERE groupId IN (SELECT id FROM person_groups WHERE isPet = :isPet)")
    suspend fun clearPersonRefsByType(isPet: Boolean)

    @Query("DELETE FROM person_groups WHERE isPet = :isPet")
    suspend fun clearPersonGroupsByType(isPet: Boolean)

    // Smart Categories
    @Query("SELECT * FROM smart_categories ORDER BY isPinned DESC, groupName ASC, name ASC")
    fun observeSmartCategories(): Flow<List<SmartCategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSmartCategory(category: SmartCategoryEntity)

    @Query("DELETE FROM smart_categories WHERE id = :categoryId AND isCustom = 1")
    suspend fun deleteCustomSmartCategory(categoryId: String)

    @Query("SELECT * FROM smart_category_media_cross_ref")
    fun observeSmartCategoryRefs(): Flow<List<SmartCategoryMediaCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSmartCategoryRef(ref: SmartCategoryMediaCrossRef)

    @Query("DELETE FROM smart_category_media_cross_ref WHERE categoryId = :categoryId AND mediaId = :mediaId")
    suspend fun removeSmartCategoryRef(categoryId: String, mediaId: Long)

    @Query("DELETE FROM smart_category_media_cross_ref WHERE isUserVerified = 0")
    suspend fun clearAutoSmartCategoryRefs()

    // Memories
    @Query("SELECT * FROM memories ORDER BY startMillis DESC")
    fun observeMemories(): Flow<List<MemoryCollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: MemoryCollectionEntity)

    @Query("DELETE FROM memories WHERE id = :memoryId")
    suspend fun deleteMemory(memoryId: String)

    @Query("SELECT * FROM memory_media_cross_ref ORDER BY sortOrder ASC")
    fun observeMemoryMediaRefs(): Flow<List<MemoryMediaCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemoryMediaRef(ref: MemoryMediaCrossRef)

    @Query("DELETE FROM memory_media_cross_ref WHERE memoryId = :memoryId")
    suspend fun clearMemoryMedia(memoryId: String)

    @Query("DELETE FROM memory_media_cross_ref WHERE memoryId = :memoryId AND mediaId = :mediaId")
    suspend fun removeMediaFromMemory(memoryId: String, mediaId: Long)

    // Unified Private Album Vault
    @Query("SELECT * FROM private_vault_albums ORDER BY createdAtMillis DESC")
    fun observeVaultAlbums(): Flow<List<PrivateVaultAlbumEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultAlbum(album: PrivateVaultAlbumEntity): Long

    @Query("DELETE FROM private_vault_albums WHERE id = :albumId")
    suspend fun deleteVaultAlbum(albumId: Long)

    @Query("SELECT * FROM private_vault_items ORDER BY addedAtMillis DESC")
    fun observeVaultItems(): Flow<List<PrivateVaultItemEntity>>

    @Query("SELECT * FROM private_vault_items")
    suspend fun getAllVaultItems(): List<PrivateVaultItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultItem(item: PrivateVaultItemEntity): Long

    @Query("UPDATE private_vault_items SET isFavorite = :isFavorite WHERE id = :itemId")
    suspend fun updateVaultItemFavorite(itemId: Long, isFavorite: Boolean)

    @Query("DELETE FROM private_vault_items WHERE id = :itemId")
    suspend fun deleteVaultItem(itemId: Long)

    // Creations Virtual Collection
    @Query("SELECT * FROM creation_records ORDER BY createdAtMillis DESC")
    fun observeCreationRecords(): Flow<List<CreationRecordEntity>>

    @Query("SELECT * FROM creation_records ORDER BY createdAtMillis DESC")
    suspend fun getAllCreationRecords(): List<CreationRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCreationRecord(record: CreationRecordEntity): Long

    @Query("DELETE FROM creation_records WHERE id = :id")
    suspend fun deleteCreationRecord(id: Long)

    // Offline Document Classifications (18 categories)
    @Query("SELECT * FROM document_classifications")
    fun observeDocumentClassifications(): Flow<List<DocumentClassificationEntity>>

    @Query("SELECT * FROM document_classifications WHERE mediaId = :mediaId")
    suspend fun getDocumentClassification(mediaId: Long): DocumentClassificationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentClassification(classification: DocumentClassificationEntity)

    @Query("DELETE FROM document_classifications WHERE mediaId = :mediaId")
    suspend fun deleteDocumentClassification(mediaId: Long)

    @Query("DELETE FROM document_classifications WHERE isUserVerified = 0")
    suspend fun clearAutoDocumentClassifications()

    // Optional Local Models
    @Query("SELECT * FROM local_models ORDER BY isCustomImport ASC, name ASC")
    fun observeLocalModels(): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models")
    suspend fun getAllLocalModels(): List<LocalModelEntity>

    @Query("SELECT * FROM local_models WHERE id = :id")
    suspend fun getLocalModel(id: String): LocalModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalModel(model: LocalModelEntity)

    @Query("DELETE FROM local_models WHERE id = :id")
    suspend fun deleteLocalModel(id: String)

    // Backup Records
    @Query("SELECT * FROM backup_records ORDER BY backedUpAtMillis DESC")
    fun observeBackupRecords(): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records WHERE provider = :provider")
    suspend fun getBackupRecordsByProvider(provider: String): List<BackupRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackupRecord(record: BackupRecordEntity)

    @Query("DELETE FROM backup_records WHERE provider = :provider")
    suspend fun clearBackupRecordsForProvider(provider: String)

    // Organization History
    @Query("SELECT * FROM org_history ORDER BY timestampMillis DESC LIMIT 100")
    fun observeOrgHistory(): Flow<List<OrgHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrgHistory(entry: OrgHistoryEntity): Long

    @Update
    suspend fun updateOrgHistory(entry: OrgHistoryEntity)

    // Search History
    @Query("SELECT * FROM search_history ORDER BY timestampMillis DESC LIMIT 20")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // Editor Presets
    @Query("SELECT * FROM editor_presets ORDER BY createdAtMillis DESC")
    fun observeEditorPresets(): Flow<List<EditorPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEditorPreset(preset: EditorPresetEntity): Long

    @Query("DELETE FROM editor_presets WHERE id = :id")
    suspend fun deleteEditorPreset(id: Long)
}
