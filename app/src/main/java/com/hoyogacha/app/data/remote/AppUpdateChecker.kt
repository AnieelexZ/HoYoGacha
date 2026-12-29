package com.hoyogacha.app.data.remote

import androidx.compose.runtime.Immutable
import com.hoyogacha.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Immutable
data class AppUpdateInfo(
    val tagName: String,
    val releaseName: String,
    val publishedDate: String,
    val releaseUrl: String,
    val releaseNotes: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val apkDownloadUrl: String,
    val apkSha256: String
)

@Immutable
sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val latestTag: String, val checkedAtMillis: Long) : AppUpdateState
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateState
    data class Error(val message: String, val releasesPageUrl: String = AppUpdateChecker.RELEASES_PAGE_URL) : AppUpdateState
}

/**
 * Manual-only formal Release update checker against GitHub Releases API.
 * Uses zero extra Android permissions: delegates APK download to the system browser.
 */
class AppUpdateChecker(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {
    suspend fun checkLatestFormalRelease(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): AppUpdateState = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "HoYoGacha/$currentVersion (Android; +$REPO_URL)")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429) {
                    return@withContext AppUpdateState.Error("GitHub 请求过于频繁，请稍后再试")
                }
                if (resp.code == 404) {
                    return@withContext AppUpdateState.Error("暂未找到正式版发布记录")
                }
                if (!resp.isSuccessful) {
                    return@withContext AppUpdateState.Error("检查更新失败 (HTTP ${resp.code})")
                }
                val raw = resp.body?.string().orEmpty()
                parseLatestRelease(raw, currentVersion)
            }
        } catch (_: Exception) {
            AppUpdateState.Error("连接 GitHub 失败，请检查网络后重试")
        }
    }

    companion object {
        const val REPO_URL = "https://github.com/AnieelexZ/HoYoGacha"
        const val RELEASES_PAGE_URL = "$REPO_URL/releases"
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/AnieelexZ/HoYoGacha/releases/latest"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun parseLatestRelease(
            rawJson: String,
            currentVersion: String,
            nowMillis: Long = System.currentTimeMillis()
        ): AppUpdateState {
            return try {
                val root = json.parseToJsonElement(rawJson).jsonObject
                val draft = (root["draft"] as? JsonPrimitive)?.booleanOrNull == true
                val prerelease = (root["prerelease"] as? JsonPrimitive)?.booleanOrNull == true
                if (draft || prerelease) {
                    return AppUpdateState.Error("未检测到正式版发布")
                }
                val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (tagName.isBlank()) {
                    return AppUpdateState.Error("发布版本号为空，请稍后重试")
                }

                if (!isNewerVersion(tagName, currentVersion)) {
                    return AppUpdateState.UpToDate(latestTag = tagName, checkedAtMillis = nowMillis)
                }

                val releaseName = root["name"]?.jsonPrimitive?.contentOrNull?.trim()
                    .takeUnless { it.isNullOrBlank() } ?: "HoYoGacha $tagName"
                val rawHtmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val releaseUrl = sanitizeRepoUrl(rawHtmlUrl, fallback = RELEASES_PAGE_URL)
                val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val publishedDate = publishedAt.substringBefore('T').ifBlank { publishedAt }
                val body = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

                val assets = root["assets"] as? JsonArray ?: JsonArray(emptyList())
                val apkObj = assets
                    .mapNotNull { it as? JsonObject }
                    .let { list ->
                        list.firstOrNull {
                            val name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            name.startsWith("app-release-", ignoreCase = true) &&
                                name.endsWith(".apk", ignoreCase = true)
                        } ?: list.firstOrNull {
                            it["name"]?.jsonPrimitive?.contentOrNull.orEmpty().endsWith(".apk", ignoreCase = true)
                        }
                    }

                val apkName = apkObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val apkSizeBytes = apkObj?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
                val rawDownloadUrl = apkObj?.get("browser_download_url")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val apkDownloadUrl = if (rawDownloadUrl.isNotBlank()) {
                    sanitizeRepoUrl(rawDownloadUrl, fallback = releaseUrl)
                } else {
                    releaseUrl
                }
                val rawDigest = apkObj?.get("digest")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val apkSha256 = rawDigest.removePrefix("sha256:").removePrefix("SHA256:").trim()

                AppUpdateState.UpdateAvailable(
                    AppUpdateInfo(
                        tagName = tagName,
                        releaseName = releaseName,
                        publishedDate = publishedDate,
                        releaseUrl = releaseUrl,
                        releaseNotes = body,
                        apkName = apkName,
                        apkSizeBytes = apkSizeBytes,
                        apkDownloadUrl = apkDownloadUrl,
                        apkSha256 = apkSha256
                    )
                )
            } catch (_: Exception) {
                AppUpdateState.Error("解析更新信息失败，请前往 GitHub 查看")
            }
        }

        internal fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
            return compareVersions(remoteTag, currentVersion) > 0
        }

        internal fun compareVersions(v1: String, v2: String): Int {
            val a = parseVersionParts(v1)
            val b = parseVersionParts(v2)
            val maxLen = maxOf(a.numbers.size, b.numbers.size)
            for (i in 0 until maxLen) {
                val n1 = a.numbers.getOrElse(i) { 0 }
                val n2 = b.numbers.getOrElse(i) { 0 }
                if (n1 != n2) return n1.compareTo(n2)
            }
            // Same numeric core: formal release (empty preRelease) > pre-release
            return when {
                a.preRelease.isEmpty() && b.preRelease.isEmpty() -> 0
                a.preRelease.isEmpty() -> 1
                b.preRelease.isEmpty() -> -1
                else -> a.preRelease.compareTo(b.preRelease, ignoreCase = true)
            }
        }

        private data class ParsedVersion(val numbers: List<Int>, val preRelease: String)

        private fun parseVersionParts(raw: String): ParsedVersion {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val hyphenIdx = cleaned.indexOf('-')
            val (coreRaw, preRaw) = if (hyphenIdx >= 0) {
                cleaned.substring(0, hyphenIdx) to cleaned.substring(hyphenIdx + 1)
            } else {
                val alphaIdx = cleaned.indexOfFirst { it.isLetter() }
                if (alphaIdx >= 0) {
                    cleaned.substring(0, alphaIdx) to cleaned.substring(alphaIdx)
                } else {
                    cleaned to ""
                }
            }
            val nums = coreRaw.split('.').mapNotNull { it.trim().toIntOrNull() }
            return ParsedVersion(numbers = nums.ifEmpty { listOf(0) }, preRelease = preRaw.trim())
        }

        private fun sanitizeRepoUrl(rawUrl: String, fallback: String): String {
            return if (rawUrl.startsWith("$REPO_URL/")) rawUrl else fallback
        }
    }
}
