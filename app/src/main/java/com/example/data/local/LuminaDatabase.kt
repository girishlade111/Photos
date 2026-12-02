package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        CreationRecordEntity::class,
        DocumentClassificationEntity::class,
        LocalModelEntity::class,
        BackupRecordEntity::class,
        OrgHistoryEntity::class,
        SearchHistoryEntity::class,
        EditorPresetEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LuminaDatabase : RoomDatabase() {
    abstract fun galleryDao(): GalleryDao

    companion object {
        @Volatile
        private var INSTANCE: LuminaDatabase? = null

        /**
         * Explicit non-destructive Room migration from v1 to v2.
         * Preserves all user tables (virtual albums, metadata overrides, private vault, people, memories, backups)
         * while adding Creations, Document Classifications, Local Models, and Private Album folder metadata.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE private_vault_items ADD COLUMN originalBucketId TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE private_vault_items ADD COLUMN originalBucketName TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE private_vault_items ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS creation_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        mediaId INTEGER,
                        outputUri TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        creationType TEXT NOT NULL,
                        sourceMediaIdsCsv TEXT NOT NULL,
                        outputPath TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS document_classifications (
                        mediaId INTEGER PRIMARY KEY NOT NULL,
                        categoryId TEXT NOT NULL,
                        confidence REAL NOT NULL,
                        sourceLevel TEXT NOT NULL,
                        isUserVerified INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS local_models (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        modelType TEXT NOT NULL,
                        repoId TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        mmprojFileName TEXT NOT NULL,
                        quantization TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        estimatedRamMb INTEGER NOT NULL,
                        localPath TEXT NOT NULL,
                        mmprojLocalPath TEXT NOT NULL,
                        sha256 TEXT NOT NULL,
                        status TEXT NOT NULL,
                        downloadedBytes INTEGER NOT NULL,
                        isCustomImport INTEGER NOT NULL,
                        isEnabled INTEGER NOT NULL,
                        compatibilityNote TEXT NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): LuminaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuminaDatabase::class.java,
                    "lumina_gallery.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
