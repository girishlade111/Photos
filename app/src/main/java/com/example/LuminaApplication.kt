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
import com.example.engine.ExternalIntegrationEngine
import com.example.engine.LocalIntelligenceEngine
import com.example.engine.MediaStoreRepository
import com.example.engine.MotionPhotoEngine
import com.example.engine.PrivateVaultEngine

class LuminaApplication : Application(), ImageLoaderFactory {

    lateinit var database: LuminaDatabase
        private set
    lateinit var preferences: UserPreferencesRepository
        private set
    lateinit var mediaRepository: MediaStoreRepository
        private set
    lateinit var motionPhotoEngine: MotionPhotoEngine
        private set
    lateinit var intelligenceEngine: LocalIntelligenceEngine
        private set
    lateinit var privateVaultEngine: PrivateVaultEngine
        private set
    lateinit var externalIntegrationEngine: ExternalIntegrationEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = LuminaDatabase.getInstance(this)
        preferences = UserPreferencesRepository(this)
        motionPhotoEngine = MotionPhotoEngine(this)
        mediaRepository = MediaStoreRepository(this, motionPhotoEngine)
        intelligenceEngine = LocalIntelligenceEngine(this, database, motionPhotoEngine)
        privateVaultEngine = PrivateVaultEngine(this, database)
        externalIntegrationEngine = ExternalIntegrationEngine(this, database, preferences)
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
            .crossfade(180)
            .respectCacheHeaders(false)
            .build()
    }
}
