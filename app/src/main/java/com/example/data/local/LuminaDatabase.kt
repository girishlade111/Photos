package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VirtualAlbumEntity::class,
        AlbumMediaCrossRef::class,
        MediaMetadataOverrideEntity::class,
        FolderConfigEntity::class,
        PinnedCoverOverrideEntity::class,
        PersonGroupEntity::class,
        PersonMediaCrossRef::class,
        SmartCategoryEntity::class,
        SmartCategoryMediaCrossRef::class,
        MemoryCollectionEntity::class,
        MemoryMediaCrossRef::class,
        PrivateVaultAlbumEntity::class,
        PrivateVaultItemEntity::class,
        BackupRecordEntity::class,
        OrgHistoryEntity::class,
        SearchHistoryEntity::class,
        EditorPresetEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LuminaDatabase : RoomDatabase() {
    abstract fun galleryDao(): GalleryDao

    companion object {
        @Volatile
        private var INSTANCE: LuminaDatabase? = null

        fun getInstance(context: Context): LuminaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuminaDatabase::class.java,
                    "lumina_gallery.db"
                ).fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
