package com.hoyogacha.app

import com.hoyogacha.app.data.remote.AppUpdateChecker
import com.hoyogacha.app.data.remote.AppUpdateState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun compareVersions_handlesFormalVsPrereleaseAndMultiDigitSegments() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.7.0", "1.7.0-rc2"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.10.0", "1.9.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.8.0", "1.7.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("1.7.1", "1.7.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.7.0", "1.7.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.6.0", "1.7.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.7.0-rc2", "1.7.0"))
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
}
