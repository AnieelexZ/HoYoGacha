package com.hoyogacha.app

import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateDownloadState
import com.hoyogacha.app.data.remote.AppUpdateDownloader
import com.hoyogacha.app.data.remote.AppUpdateInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AppUpdateDownloaderTest {

    private val fastlyUrl =
        "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk"
    private val cdnUrl =
        "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk"
    private val githubUrl =
        "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.4.0/app-release-v2.4.0.apk"

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private fun sampleUpdateInfo(
        bytes: ByteArray,
        sha256: String = sha256Hex(bytes),
        mirrors: List<String> = listOf(fastlyUrl, cdnUrl),
        downloadUrl: String = githubUrl
    ): AppUpdateInfo {
        return AppUpdateInfo(
            tagName = "v2.4.0",
            releaseName = "HoYo Wish v2.4.0",
            publishedDate = "2027-01-02",
            releaseUrl = "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.4.0",
            releaseNotes = "- 支持应用内更新",
            apkName = "app-release-v2.4.0.apk",
            apkSizeBytes = bytes.size.toLong(),
            apkDownloadUrl = downloadUrl,
            apkSha256 = sha256,
            apkMirrorUrls = mirrors
        )
    }

    @Test
    fun downloadApk_fallsBackToNextMirrorWhenFirstFailsAndVerifiesSha256() = runBlocking {
        val tempDir = Files.createTempDirectory("apk-dl-fallback-").toFile()
        try {
            val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
            val info = sampleUpdateInfo(payload)
            val attemptedUrls = mutableListOf<String>()

            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val url = chain.request().url.toString()
                    attemptedUrls += url
                    when (url) {
                        fastlyUrl -> throw IOException("Simulated Fastly timeout")
                        cdnUrl -> Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(payload.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                            .build()

                        else -> error("Unexpected fallback url: $url")
                    }
                }
                .build()

            val downloader = AppUpdateDownloader(
                updatesDir = tempDir,
                httpClient = client,
                clock = System::currentTimeMillis,
                urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
            )
            val observedStates = mutableListOf<AppUpdateDownloadState>()
            val result = downloader.downloadApk(info) { observedStates += it }

            assertTrue(result is AppUpdateDownloadState.ReadyToInstall)
            val ready = result as AppUpdateDownloadState.ReadyToInstall
            assertEquals("v2.4.0", ready.tagName)
            val file = File(ready.apkFilePath)
            assertTrue(file.isFile)
            assertEquals(payload.size.toLong(), file.length())
            assertEquals(listOf(fastlyUrl, cdnUrl), attemptedUrls)
            assertTrue(observedStates.any { it is AppUpdateDownloadState.Verifying })
            assertTrue(tempDir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_blocksTamperedPayloadAndFallsBackOrFails() = runBlocking {
        val tempDir = Files.createTempDirectory("apk-dl-tamper-").toFile()
        try {
            val legitPayload = "LEGIT-APK-BYTES-v2.4.0".toByteArray()
            val tamperedPayload = "EVIL-APK-BYTES-v2.4.0!".toByteArray()
            assertEquals(legitPayload.size, tamperedPayload.size)

            val info = sampleUpdateInfo(
                bytes = legitPayload,
                sha256 = sha256Hex(legitPayload),
                mirrors = listOf(fastlyUrl),
                downloadUrl = githubUrl
            )

            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(tamperedPayload.toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                }
                .build()

            val downloader = AppUpdateDownloader(
                updatesDir = tempDir,
                httpClient = client,
                clock = System::currentTimeMillis,
                urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
            )
            val result = downloader.downloadApk(info) {}

            assertTrue(result is AppUpdateDownloadState.Failed)
            assertTrue((result as AppUpdateDownloadState.Failed).message.contains("SHA-256"))
            assertTrue(tempDir.listFiles().orEmpty().isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_reusesValidCachedApkWithoutNetworkCall() = runBlocking {
        val tempDir = Files.createTempDirectory("apk-dl-cache-").toFile()
        try {
            val payload = "CACHED-APK-CONTENT-v2.4.0".toByteArray()
            val info = sampleUpdateInfo(payload)
            val cachedFile = File(tempDir, "HoYoWish_v2.4.0.apk")
            cachedFile.writeBytes(payload)

            val networkCalls = AtomicInteger(0)
            val client = OkHttpClient.Builder()
                .addInterceptor {
                    networkCalls.incrementAndGet()
                    error("Network should not be called when cache is valid")
                }
                .build()

            val downloader = AppUpdateDownloader(
                updatesDir = tempDir,
                httpClient = client,
                clock = System::currentTimeMillis,
                urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
            )
            val result = downloader.downloadApk(info) {}

            assertTrue(result is AppUpdateDownloadState.ReadyToInstall)
            assertEquals(cachedFile.absolutePath, (result as AppUpdateDownloadState.ReadyToInstall).apkFilePath)
            assertEquals(0, networkCalls.get())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_cleansUpPartFileWhenCancelledMidStream() = runBlocking {
        val tempDir = Files.createTempDirectory("apk-dl-cancel-").toFile()
        try {
            val payload = ByteArray(64 * 1024) { 7 }
            val info = sampleUpdateInfo(payload, mirrors = listOf(fastlyUrl), downloadUrl = "")
            val firstChunkWritten = CountDownLatch(1)
            val releaseRead = CountDownLatch(1)

            val slowBody = object : okhttp3.ResponseBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength() = payload.size.toLong()
                override fun source(): BufferedSource {
                    val delegate = Buffer().write(payload)
                    return object : ForwardingSource(delegate) {
                        var servedFirst = false
                        override fun read(sink: Buffer, byteCount: Long): Long {
                            if (!servedFirst) {
                                servedFirst = true
                                val n = super.read(sink, 4096)
                                firstChunkWritten.countDown()
                                return n
                            }
                            releaseRead.await(5, TimeUnit.SECONDS)
                            return super.read(sink, byteCount)
                        }
                    }.buffer()
                }
            }

            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(slowBody)
                        .build()
                }
                .build()

            val downloader = AppUpdateDownloader(
                updatesDir = tempDir,
                httpClient = client,
                clock = System::currentTimeMillis,
                urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
            )

            var caughtCancel = false
            val job = launch(Dispatchers.IO) {
                try {
                    downloader.downloadApk(info) {}
                } catch (_: CancellationException) {
                    caughtCancel = true
                }
            }

            assertTrue(firstChunkWritten.await(3, TimeUnit.SECONDS))
            job.cancel()
            releaseRead.countDown()
            job.join()

            assertTrue(caughtCancel)
            assertFalse(File(tempDir, "HoYoWish_v2.4.0.apk.part").exists())
            assertFalse(File(tempDir, "HoYoWish_v2.4.0.apk").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadApk_rejectsTextAndJsonContentTypesAndFallsBack() = runBlocking {
        val tempDir = Files.createTempDirectory("apk-dl-ctype-").toFile()
        try {
            val payload = "VALID-APK-BINARY-v2.4.1".toByteArray()
            val info = sampleUpdateInfo(
                bytes = payload,
                mirrors = listOf(fastlyUrl, cdnUrl),
                downloadUrl = githubUrl
            )
            val attemptedUrls = mutableListOf<String>()

            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val url = chain.request().url.toString()
                    attemptedUrls += url
                    when (url) {
                        fastlyUrl -> Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "text/plain; charset=utf-8")
                            .body("CDN error text".toResponseBody("text/plain".toMediaType()))
                            .build()

                        cdnUrl -> Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/json")
                            .body("{\"error\":\"rate_limited\"}".toResponseBody("application/json".toMediaType()))
                            .build()

                        githubUrl -> Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/octet-stream")
                            .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                            .build()

                        else -> error("Unexpected url: $url")
                    }
                }
                .build()

            val downloader = AppUpdateDownloader(
                updatesDir = tempDir,
                httpClient = client,
                clock = System::currentTimeMillis,
                urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
            )
            val result = downloader.downloadApk(info) {}

            assertTrue(result is AppUpdateDownloadState.ReadyToInstall)
            assertEquals(listOf(fastlyUrl, cdnUrl, githubUrl), attemptedUrls)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
