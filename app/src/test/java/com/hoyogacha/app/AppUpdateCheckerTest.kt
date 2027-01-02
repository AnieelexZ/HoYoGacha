package com.hoyogacha.app

import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.data.remote.UpdateSource
import com.hoyogacha.app.data.remote.UpdateSourceKind
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class AppUpdateCheckerTest {

    @Test
    fun compareVersions_handlesFormalVsPrereleaseAndMultiDigitSegments() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.7.0", "1.7.0-rc2"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.10.0", "1.9.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.8.0", "1.7.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.7.1", "1.7.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v2.0.3", "2.0.3", remoteVersionCode = 204, currentVersionCode = 203))
        assertFalse(AppUpdateChecker.isNewerVersion("v2.0.3", "2.0.3", remoteVersionCode = 203, currentVersionCode = 203))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.7.0", "1.7.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.6.0", "1.7.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.7.0-rc2", "1.7.0"))
    }

    @Test
    fun parseStaticManifest_detectsNewerFormalReleaseAndSanitizesUrls() {
        val manifestJson = """
            {
              "schemaVersion": 1,
              "tagName": "v2.1.0",
              "versionName": "2.1.0",
              "versionCode": 210,
              "releaseName": "HoYo Wish v2.1.0",
              "publishedAt": "2026-12-30T10:15:00Z",
              "releaseUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.1.0",
              "releaseNotes": "### 更新内容\n- 改为多源静态检查更新",
              "apkName": "app-release-v2.1.0.apk",
              "apkSizeBytes": 2250000,
              "apkDownloadUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.1.0/app-release-v2.1.0.apk",
              "apkSha256": "abcdef0123456789"
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseUpdatePayload(
            rawJson = manifestJson,
            currentVersion = "2.0.3",
            currentVersionCode = 203
        )
        assertTrue(result is AppUpdateState.UpdateAvailable)
        val info = (result as AppUpdateState.UpdateAvailable).info
        assertEquals("v2.1.0", info.tagName)
        assertEquals("2026-12-30", info.publishedDate)
        assertEquals("app-release-v2.1.0.apk", info.apkName)
        assertEquals(2250000L, info.apkSizeBytes)
        assertEquals("abcdef0123456789", info.apkSha256)
        assertEquals(
            "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.1.0/app-release-v2.1.0.apk",
            info.apkDownloadUrl
        )

        val spoofManifest = """
            {
              "schemaVersion": 1,
              "tagName": "v2.1.0",
              "versionCode": 210,
              "releaseUrl": "https://evil.example/fake",
              "apkDownloadUrl": "https://evil.example/trojan.apk"
            }
        """.trimIndent()
        val spoofed = AppUpdateChecker.parseUpdatePayload(spoofManifest, "2.0.3", 203) as AppUpdateState.UpdateAvailable
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, spoofed.info.releaseUrl)
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, spoofed.info.apkDownloadUrl)
    }

    @Test
    fun parseStaticManifest_rejectsPrereleaseTags() {
        val preManifest = """
            {
              "schemaVersion": 1,
              "tagName": "v2.1.0-rc1",
              "versionCode": 210
            }
        """.trimIndent()
        assertTrue(AppUpdateChecker.parseUpdatePayload(preManifest, "2.0.3", 203) is AppUpdateState.Error)
    }

    @Test
    fun parseLatestRelease_detectsNewerFormalReleaseAndParsesAsset() {
        val sampleJson = """
            {
              "tag_name": "v1.8.0",
              "name": "HoYoGacha v1.8.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-30T10:15:00Z",
              "html_url": "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v1.8.0",
              "body": "### 更新内容\n- 新增每日签到\n- 新增检查更新",
              "assets": [
                {
                  "name": "app-release-v1.8.0.apk",
                  "size": 2250000,
                  "digest": "sha256:abcdef0123456789",
                  "browser_download_url": "https://github.com/AnieelexZ/HoYoGacha/releases/download/v1.8.0/app-release-v1.8.0.apk"
                }
              ]
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseLatestRelease(sampleJson, currentVersion = "1.7.0")
        assertTrue(result is AppUpdateState.UpdateAvailable)
        val info = (result as AppUpdateState.UpdateAvailable).info
        assertEquals("v1.8.0", info.tagName)
        assertEquals("2026-12-30", info.publishedDate)
        assertEquals("app-release-v1.8.0.apk", info.apkName)
        assertEquals(2250000L, info.apkSizeBytes)
        assertEquals("abcdef0123456789", info.apkSha256)
        assertEquals(
            "https://github.com/AnieelexZ/HoYoGacha/releases/download/v1.8.0/app-release-v1.8.0.apk",
            info.apkDownloadUrl
        )
    }

    @Test
    fun parseLatestRelease_returnsUpToDateWhenSameOrOlder() {
        val sampleJson = """
            {
              "tag_name": "v1.7.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v1.7.0",
              "assets": []
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseLatestRelease(sampleJson, currentVersion = "1.7.0")
        assertTrue(result is AppUpdateState.UpToDate)
        assertEquals("v1.7.0", (result as AppUpdateState.UpToDate).latestTag)
    }

    @Test
    fun parseLatestRelease_rejectsPrereleaseDraftAndExternalUrls() {
        val preJson = """{"tag_name":"v1.9.0-rc1","draft":false,"prerelease":true}"""
        assertTrue(AppUpdateChecker.parseLatestRelease(preJson, "1.7.0") is AppUpdateState.Error)

        val draftJson = """{"tag_name":"v1.9.0","draft":true,"prerelease":false}"""
        assertTrue(AppUpdateChecker.parseLatestRelease(draftJson, "1.7.0") is AppUpdateState.Error)

        val spoofUrlJson = """
            {
              "tag_name": "v1.9.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://evil.example/release",
              "assets": [
                {
                  "name": "app-release-v1.9.0.apk",
                  "size": 100,
                  "browser_download_url": "https://evil.example/malware.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateChecker.parseLatestRelease(spoofUrlJson, "1.7.0") as AppUpdateState.UpdateAvailable
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, parsed.info.releaseUrl)
        assertEquals(AppUpdateChecker.RELEASES_PAGE_URL, parsed.info.apkDownloadUrl)
    }

    @Test
    fun parseRedirectLocation_extractsTagAndRejectsInvalidOrPrerelease() {
        val newer = AppUpdateChecker.parseRedirectLocation(
            location = "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.1.0",
            currentVersion = "2.0.3"
        )
        assertTrue(newer is AppUpdateState.UpdateAvailable)
        val info = (newer as AppUpdateState.UpdateAvailable).info
        assertEquals("v2.1.0", info.tagName)
        assertEquals("https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.1.0", info.releaseUrl)

        val upToDate = AppUpdateChecker.parseRedirectLocation(
            location = "/AnieelexZ/HoYoGacha/releases/tag/v2.0.3?ref=latest",
            currentVersion = "2.0.3"
        )
        assertTrue(upToDate is AppUpdateState.UpToDate)
        assertEquals("v2.0.3", (upToDate as AppUpdateState.UpToDate).latestTag)

        assertTrue(
            AppUpdateChecker.parseRedirectLocation(
                location = "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.1.0-rc1",
                currentVersion = "2.0.3"
            ) is AppUpdateState.Error
        )
        assertTrue(
            AppUpdateChecker.parseRedirectLocation(
                location = "https://evil.example/AnieelexZ/HoYoGacha/releases/tag/v9.9.9",
                currentVersion = "2.0.3"
            ) is AppUpdateState.Error
        )
    }

    @Test
    fun checkLatestFormalRelease_fallsBackAcrossMirrorsAndUsesCache() = runBlocking {
        val callCount = AtomicInteger(0)
        val now = AtomicLong(1_000_000L)
        val validManifest = """
            {
              "schemaVersion": 1,
              "tagName": "v2.1.0",
              "versionCode": 210,
              "releaseUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.1.0",
              "apkDownloadUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.1.0/app-release-v2.1.0.apk"
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount.incrementAndGet()
                val url = chain.request().url.toString()
                when (url) {
                    "https://mirror1.test/latest.json" -> {
                        // Simulate Gitee returning HTML login page
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("<!DOCTYPE html><html><body>Login</body></html>".toResponseBody("text/html".toMediaType()))
                            .build()
                    }

                    "https://mirror2.test/latest.json" -> {
                        throw IOException("Simulated network timeout")
                    }

                    "https://mirror3.test/latest.json" -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(validManifest.toResponseBody("application/json".toMediaType()))
                            .build()
                    }

                    else -> error("Unexpected url: $url")
                }
            }
            .build()

        val checker = AppUpdateChecker(
            httpClient = client,
            sources = listOf(
                UpdateSource("Mirror1", "https://mirror1.test/latest.json", UpdateSourceKind.STATIC_MANIFEST),
                UpdateSource("Mirror2", "https://mirror2.test/latest.json", UpdateSourceKind.STATIC_MANIFEST),
                UpdateSource("Mirror3", "https://mirror3.test/latest.json", UpdateSourceKind.STATIC_MANIFEST)
            ),
            clock = { now.get() }
        )

        val first = checker.checkLatestFormalRelease(currentVersion = "2.0.3", currentVersionCode = 203)
        assertTrue(first is AppUpdateState.UpdateAvailable)
        assertEquals("v2.1.0", (first as AppUpdateState.UpdateAvailable).info.tagName)
        assertEquals(3, callCount.get())

        // Second check within TTL hits in-memory cache (no new HTTP requests)
        now.addAndGet(60_000L)
        val cached = checker.checkLatestFormalRelease(currentVersion = "2.0.3", currentVersionCode = 203)
        assertTrue(cached is AppUpdateState.UpdateAvailable)
        assertEquals(3, callCount.get())

        // After TTL expires, performs a fresh check
        now.addAndGet(AppUpdateChecker.CACHE_TTL_MILLIS + 1_000L)
        val refreshed = checker.checkLatestFormalRelease(currentVersion = "2.0.3", currentVersionCode = 203)
        assertTrue(refreshed is AppUpdateState.UpdateAvailable)
        assertEquals(6, callCount.get())
    }

    @Test
    fun checkLatestFormalRelease_fallsBackToGitHub302WhenAllStaticMirrorsFail() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when (url) {
                    "https://mirror1.test/latest.json" -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(403)
                            .message("Forbidden")
                            .body("rate limited".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }

                    AppUpdateChecker.LATEST_RELEASE_PAGE_URL -> {
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.2.0")
                            .body("".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }

                    else -> error("Unexpected url: $url")
                }
            }
            .build()

        val checker = AppUpdateChecker(
            httpClient = client,
            sources = listOf(
                UpdateSource("Mirror1", "https://mirror1.test/latest.json", UpdateSourceKind.STATIC_MANIFEST),
                UpdateSource("Redirect", AppUpdateChecker.LATEST_RELEASE_PAGE_URL, UpdateSourceKind.GITHUB_REDIRECT)
            ),
            clock = { 10_000L }
        )

        val result = checker.checkLatestFormalRelease(currentVersion = "2.0.3", currentVersionCode = 203)
        assertTrue(result is AppUpdateState.UpdateAvailable)
        assertEquals("v2.2.0", (result as AppUpdateState.UpdateAvailable).info.tagName)
    }

    @Test
    fun parseStaticManifest_parsesAndSanitizesApkMirrorUrls() {
        val manifestJson = """
            {
              "schemaVersion": 1,
              "tagName": "v2.4.0",
              "versionCode": 240,
              "releaseUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/tag/v2.4.0",
              "apkName": "app-release-v2.4.0.apk",
              "apkSizeBytes": 2300000,
              "apkDownloadUrl": "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.4.0/app-release-v2.4.0.apk",
              "apkMirrorUrls": [
                "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://anieelexz.github.io/HoYoGacha/apk/app-release-v2.4.0.apk",
                "https://evil.example/gh/AnieelexZ/HoYoGacha@gh-pages/apk/fake.apk",
                "http://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/http-downgrade.apk",
                "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/../latest.json",
                "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk"
              ],
              "apkSha256": "0123456789abcdef"
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseUpdatePayload(manifestJson, "2.4.0-rc2", 233)
        assertTrue(result is AppUpdateState.UpdateAvailable)
        val info = (result as AppUpdateState.UpdateAvailable).info
        assertEquals(
            listOf(
                "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://anieelexz.github.io/HoYoGacha/apk/app-release-v2.4.0.apk"
            ),
            info.apkMirrorUrls
        )
        assertEquals(
            listOf(
                "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
                "https://anieelexz.github.io/HoYoGacha/apk/app-release-v2.4.0.apk",
                "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.4.0/app-release-v2.4.0.apk"
            ),
            info.preferredDownloadUrls
        )
    }

    @Test
    fun sanitizeDownloadUrl_enforcesStrictWhitelistAndBlocksTraversal() {
        val allowed = listOf(
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
            "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app-release-v2.4.0.apk",
            "https://anieelexz.github.io/HoYoGacha/apk/app-release-v2.4.0.apk",
            "https://github.com/AnieelexZ/HoYoGacha/releases/download/v2.4.0/app-release-v2.4.0.apk"
        )
        for (url in allowed) {
            assertEquals(url, AppUpdateChecker.sanitizeDownloadUrl(url))
        }

        val blocked = listOf(
            "",
            "http://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app.apk",
            "https://user:pass@fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app.apk",
            "https://fastly.jsdelivr.net/gh/OtherUser/HoYoGacha@gh-pages/apk/app.apk",
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@main/apk/app.apk",
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/",
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/..%2fsecret.apk",
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/sub%5capp.apk",
            "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/../app.apk",
            "https://anieelexz.github.io/OtherRepo/apk/app.apk",
            "https://github.com/AnieelexZ/OtherRepo/releases/download/v2.4.0/app.apk",
            "https://evil.example/app-release-v2.4.0.apk",
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/apk/app.apk\nX-Inject: 1"
        )
        for (url in blocked) {
            assertEquals("Expected null for: $url", null, AppUpdateChecker.sanitizeDownloadUrl(url))
        }
    }
}
