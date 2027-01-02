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
import com.hoyogacha.app.data.local.RedeemCodeCacheStore
import com.hoyogacha.app.data.local.UserPreferencesStore
import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateDownloader
import com.hoyogacha.app.data.remote.CheckInRemoteClient
import com.hoyogacha.app.data.remote.DailyNoteRemoteClient
import com.hoyogacha.app.data.remote.GachaApiClient
import com.hoyogacha.app.data.remote.ItemIconRepository
import com.hoyogacha.app.data.remote.PassportRemoteClient
import com.hoyogacha.app.data.remote.RedeemCodeRemoteClient
import com.hoyogacha.app.data.remote.ZzzOfficialGachaRemoteClient
import com.hoyogacha.app.data.repository.GachaRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class HoYoGachaApplication : Application(), ImageLoaderFactory {

    /**
     * Single shared OkHttpClient base so all remote clients and Coil reuse the same
     * ConnectionPool, Dispatcher thread pool, and HTTP/2 connections via newBuilder().
     */
    val sharedHttpClient: OkHttpClient by lazy { OkHttpClient() }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: GachaRepository by lazy {
        GachaRepository(
            dao = database.gachaDao(),
            apiClient = GachaApiClient(
                sharedHttpClient.newBuilder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .callTimeout(35, TimeUnit.SECONDS)
                    .build()
            )
        )
    }

    val iconRepository: ItemIconRepository by lazy {
        ItemIconRepository(
            context = this,
            httpClient = sharedHttpClient.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .build()
        )
    }

    val userPreferencesStore: UserPreferencesStore by lazy { UserPreferencesStore(this) }

    val passportSessionStore: PassportSessionStore by lazy { PassportSessionStore(this) }

    val dailyNoteCacheStore: DailyNoteCacheStore by lazy { DailyNoteCacheStore(this) }

    val checkInCacheStore: CheckInCacheStore by lazy { CheckInCacheStore(this) }

    val redeemCodeCacheStore: RedeemCodeCacheStore by lazy { RedeemCodeCacheStore(this) }

    val passportRemoteClient: PassportRemoteClient by lazy {
        PassportRemoteClient(
            sharedHttpClient.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
        )
    }

    val zzzOfficialGachaRemoteClient: ZzzOfficialGachaRemoteClient by lazy {
        ZzzOfficialGachaRemoteClient(
            passportRemoteClient = passportRemoteClient,
            httpClient = sharedHttpClient.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
        )
    }

    val dailyNoteRemoteClient: DailyNoteRemoteClient by lazy {
        DailyNoteRemoteClient(
            passportRemoteClient = passportRemoteClient,
            httpClient = sharedHttpClient.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .build()
        )
    }

    val checkInRemoteClient: CheckInRemoteClient by lazy {
        CheckInRemoteClient(
            passportRemoteClient = passportRemoteClient,
            dailyNoteRemoteClient = dailyNoteRemoteClient,
            httpClient = sharedHttpClient.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                .build()
        )
    }

    val redeemCodeRemoteClient: RedeemCodeRemoteClient by lazy {
        RedeemCodeRemoteClient(
            sharedHttpClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .callTimeout(12, TimeUnit.SECONDS)
                .build()
        )
    }

    val appUpdateChecker: AppUpdateChecker by lazy {
        AppUpdateChecker(
            sharedHttpClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
        )
    }

    val appUpdateDownloader: AppUpdateDownloader by lazy {
        AppUpdateDownloader(
            context = this,
            baseHttpClient = sharedHttpClient
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Trigger async SharedPreferences XML preload without touching Room, Keystore, or icon cache
        userPreferencesStore
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { sharedHttpClient }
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
