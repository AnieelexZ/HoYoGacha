package com.hoyogacha.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.hoyogacha.app.data.local.AppDatabase
import com.hoyogacha.app.data.local.CheckInCacheStore
import com.hoyogacha.app.data.local.DailyNoteCacheStore
import com.hoyogacha.app.data.local.PassportSessionStore
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.CheckInRemoteClient
import com.hoyogacha.app.data.remote.DailyNoteRemoteClient
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.data.remote.ZzzOfficialGachaRemoteClient
import com.hoyogacha.app.data.repository.GachaRepository

class HoYoGachaApplication : Application(), ImageLoaderFactory {

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: GachaRepository by lazy { GachaRepository(database.gachaDao()) }

    val iconRepository: ItemIconRepository by lazy { ItemIconRepository(this) }

    val userPreferencesStore: UserPreferencesStore by lazy { UserPreferencesStore(this) }

    val passportSessionStore: PassportSessionStore by lazy { PassportSessionStore(this) }

    val dailyNoteCacheStore: DailyNoteCacheStore by lazy { DailyNoteCacheStore(this) }

    val checkInCacheStore: CheckInCacheStore by lazy { CheckInCacheStore(this) }

    val passportRemoteClient: PassportRemoteClient by lazy { PassportRemoteClient() }

    val zzzOfficialGachaRemoteClient: ZzzOfficialGachaRemoteClient by lazy {
        ZzzOfficialGachaRemoteClient(passportRemoteClient)
    }

    val dailyNoteRemoteClient: DailyNoteRemoteClient by lazy { DailyNoteRemoteClient(passportRemoteClient) }

    val checkInRemoteClient: CheckInRemoteClient by lazy {
        CheckInRemoteClient(passportRemoteClient, dailyNoteRemoteClient)
    }

    val appUpdateChecker: AppUpdateChecker by lazy { AppUpdateChecker() }

    override fun onCreate() {
        super.onCreate()
        // Trigger async SharedPreferences XML preload without touching Room, Keystore, or icon cache
        userPreferencesStore
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(24L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
