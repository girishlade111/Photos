package com.example

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.LuminaDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.engine.DocumentClassifierEngine
import com.example.engine.ExternalIntegrationEngine
import com.example.engine.LocalIntelligenceEngine
import com.example.engine.LocalModelManager
import com.example.engine.MediaStoreRepository
import com.example.engine.MotionPhotoEngine
import com.example.engine.PrivateVaultEngine

class LuminaApplication : Application(), ImageLoaderFactory {

    val database: LuminaDatabase by lazy { LuminaDatabase.getInstance(this) }
    val preferences: UserPreferencesRepository by lazy { UserPreferencesRepository(this) }
    val motionPhotoEngine: MotionPhotoEngine by lazy { MotionPhotoEngine(this) }
    val mediaRepository: MediaStoreRepository by lazy { MediaStoreRepository(this, motionPhotoEngine) }
    val documentClassifierEngine: DocumentClassifierEngine by lazy { DocumentClassifierEngine() }
    val intelligenceEngine: LocalIntelligenceEngine by lazy { LocalIntelligenceEngine(this, database, motionPhotoEngine) }
    val privateVaultEngine: PrivateVaultEngine by lazy { PrivateVaultEngine(this, database) }
    val externalIntegrationEngine: ExternalIntegrationEngine by lazy { ExternalIntegrationEngine(this, database, preferences) }
    val localModelManager: LocalModelManager by lazy { LocalModelManager(this, database) }

    override fun onCreate() {
        super.onCreate()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("lumina_thumb_cache"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .crossfade(160)
            .respectCacheHeaders(false)
            .build()
    }
}
