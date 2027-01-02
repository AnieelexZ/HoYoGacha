package com.hoyogacha.app.data.remote

import androidx.compose.runtime.Immutable
import com.hoyogacha.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URLDecoder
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
    val apkSha256: String,
    val apkMirrorUrls: List<String> = emptyList()
) {
    val preferredDownloadUrls: List<String>
        get() = (apkMirrorUrls + listOf(apkDownloadUrl))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}

@Immutable
sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val latestTag: String, val checkedAtMillis: Long) : AppUpdateState
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateState
    data class Error(val message: String, val releasesPageUrl: String = AppUpdateChecker.RELEASES_PAGE_URL) : AppUpdateState
}

internal enum class UpdateSourceKind {
    STATIC_MANIFEST,
    GITHUB_REDIRECT
}

internal data class UpdateSource(
    val name: String,
    val url: String,
    val kind: UpdateSourceKind = UpdateSourceKind.STATIC_MANIFEST
)

/**
 * Manual-only formal Release update checker backed by static metadata mirrors
 * (Gitee -> Fastly jsDelivr -> jsDelivr CDN -> GitHub Pages -> GitHub /releases/latest 302).
 *
 * Avoids unauthenticated GitHub REST API (60 req/hr/IP limit) and uses zero extra
 * Android permissions by delegating APK downloads to the system browser.
 */
class AppUpdateChecker internal constructor(
    private val httpClient: OkHttpClient,
    private val sources: List<UpdateSource>,
    private val clock: () -> Long
) {
    constructor(
        httpClient: OkHttpClient = defaultHttpClient()
    ) : this(
        httpClient = httpClient,
        sources = DEFAULT_UPDATE_SOURCES,
        clock = System::currentTimeMillis
    )

    private data class CachedCheck(
        val currentVersion: String,
        val currentVersionCode: Int,
        val cachedAtMillis: Long,
        val state: AppUpdateState
    )

    private val noRedirectClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    @Volatile
    private var cachedCheck: CachedCheck? = null

    suspend fun checkLatestFormalRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        forceRefresh: Boolean = false
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val now = clock()
        if (!forceRefresh) {
            val cached = cachedCheck
            if (cached != null &&
                cached.currentVersion == currentVersion &&
                cached.currentVersionCode == currentVersionCode &&
                now - cached.cachedAtMillis in 0 until CACHE_TTL_MILLIS
            ) {
                return@withContext cached.state
            }
        }

        for (source in sources) {
            currentCoroutineContext().ensureActive()
            val candidate = when (source.kind) {
                UpdateSourceKind.STATIC_MANIFEST -> fetchStaticManifest(
                    source = source,
                    currentVersion = currentVersion,
                    currentVersionCode = currentVersionCode,
                    nowMillis = now
                )

                UpdateSourceKind.GITHUB_REDIRECT -> fetchGitHubRedirect(
                    source = source,
                    currentVersion = currentVersion,
                    nowMillis = now
                )
            }
            if (candidate is AppUpdateState.UpdateAvailable || candidate is AppUpdateState.UpToDate) {
                cachedCheck = CachedCheck(
                    currentVersion = currentVersion,
                    currentVersionCode = currentVersionCode,
                    cachedAtMillis = now,
                    state = candidate
                )
                return@withContext candidate
            }
        }

        AppUpdateState.Error("暂时无法连接更新源，请检查网络后重试")
    }

    private fun fetchStaticManifest(
        source: UpdateSource,
        currentVersion: String,
        currentVersionCode: Int,
        nowMillis: Long
    ): AppUpdateState? {
        return try {
            val req = Request.Builder()
                .url(source.url)
                .header("Accept", "application/json, text/plain;q=0.9, */*;q=0.1")
                .header("User-Agent", buildUserAgent(currentVersion))
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                if (!resp.request.url.isHttps) return null
                val finalPath = resp.request.url.encodedPath.lowercase()
                if (finalPath.contains("/login") || finalPath.contains("/sign_in")) {
                    return null
                }
                val raw = readBoundedBody(resp)?.trim().orEmpty()
                if (raw.isEmpty() || !raw.startsWith('{')) {
                    return null
                }
                val parsed = parseUpdatePayload(
                    rawJson = raw,
                    currentVersion = currentVersion,
                    currentVersionCode = currentVersionCode,
                    nowMillis = nowMillis
                )
                if (parsed is AppUpdateState.Error) null else parsed
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchGitHubRedirect(
        source: UpdateSource,
        currentVersion: String,
        nowMillis: Long
    ): AppUpdateState? {
        return try {
            val req = Request.Builder()
                .url(source.url)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
                .header("User-Agent", buildUserAgent(currentVersion))
                .get()
                .build()

            noRedirectClient.newCall(req).execute().use { resp ->
                if (resp.code !in 300..399) return null
                val location = resp.header("Location")?.trim().orEmpty()
                if (location.isBlank()) return null
                val parsed = parseRedirectLocation(
                    location = location,
                    currentVersion = currentVersion,
                    nowMillis = nowMillis
                )
                if (parsed is AppUpdateState.Error) null else parsed
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val REPO_URL = "https://github.com/AnieelexZ/HoYoGacha"
        const val RELEASES_PAGE_URL = "$REPO_URL/releases"
        const val LATEST_RELEASE_PAGE_URL = "$REPO_URL/releases/latest"

        const val GITEE_METADATA_URL =
            "https://gitee.com/AnieelexZ/hoyogacha-update/raw/main/latest.json"
        const val FASTLY_JSDELIVR_METADATA_URL =
            "https://fastly.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/latest.json"
        const val CDN_JSDELIVR_METADATA_URL =
            "https://cdn.jsdelivr.net/gh/AnieelexZ/HoYoGacha@gh-pages/latest.json"
        const val GITHUB_PAGES_METADATA_URL =
            "https://anieelexz.github.io/HoYoGacha/latest.json"

        internal const val CACHE_TTL_MILLIS = 5L * 60 * 1000
        private const val MAX_RESPONSE_BYTES = 256L * 1024

        internal val DEFAULT_UPDATE_SOURCES = listOf(
            UpdateSource("Gitee", GITEE_METADATA_URL, UpdateSourceKind.STATIC_MANIFEST),
            UpdateSource("Fastly jsDelivr", FASTLY_JSDELIVR_METADATA_URL, UpdateSourceKind.STATIC_MANIFEST),
            UpdateSource("jsDelivr CDN", CDN_JSDELIVR_METADATA_URL, UpdateSourceKind.STATIC_MANIFEST),
            UpdateSource("GitHub Pages", GITHUB_PAGES_METADATA_URL, UpdateSourceKind.STATIC_MANIFEST),
            UpdateSource("GitHub Redirect", LATEST_RELEASE_PAGE_URL, UpdateSourceKind.GITHUB_REDIRECT)
        )

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        private fun buildUserAgent(currentVersion: String): String =
            "HoYoWish/$currentVersion (Android; +$REPO_URL)"

        private fun readBoundedBody(resp: Response, maxBytes: Long = MAX_RESPONSE_BYTES): String? {
            val body = resp.body ?: return null
            val contentLength = body.contentLength()
            if (contentLength > maxBytes) return null
            val source = body.source()
            source.request(maxBytes + 1)
            val buffer = source.buffer
            if (buffer.size > maxBytes) return null
            return buffer.clone().readUtf8()
        }

        internal fun parseLatestRelease(
            rawJson: String,
            currentVersion: String,
            nowMillis: Long = System.currentTimeMillis()
        ): AppUpdateState = parseUpdatePayload(
            rawJson = rawJson,
            currentVersion = currentVersion,
            currentVersionCode = 0,
            nowMillis = nowMillis
        )

        internal fun parseUpdatePayload(
            rawJson: String,
            currentVersion: String,
            currentVersionCode: Int = 0,
            nowMillis: Long = System.currentTimeMillis()
        ): AppUpdateState {
            return try {
                val root = json.parseToJsonElement(rawJson).jsonObject
                if (root.containsKey("tagName")) {
                    parseStaticManifest(root, currentVersion, currentVersionCode, nowMillis)
                } else {
                    parseGitHubReleaseObject(root, currentVersion, nowMillis)
                }
            } catch (_: Exception) {
                AppUpdateState.Error("解析更新信息失败，请前往 GitHub 查看")
            }
        }

        private fun parseStaticManifest(
            root: JsonObject,
            currentVersion: String,
            currentVersionCode: Int,
            nowMillis: Long
        ): AppUpdateState {
            val draft = (root["draft"] as? JsonPrimitive)?.booleanOrNull == true
            val prerelease = (root["prerelease"] as? JsonPrimitive)?.booleanOrNull == true
            val tagName = root["tagName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (draft || prerelease || isPrereleaseTag(tagName)) {
                return AppUpdateState.Error("未检测到正式版发布")
            }
            if (tagName.isBlank()) {
                return AppUpdateState.Error("发布版本号为空，请稍后重试")
            }

            val remoteVersionCode = root["versionCode"]?.jsonPrimitive?.intOrNull ?: 0
            if (!isNewerVersion(tagName, currentVersion, remoteVersionCode, currentVersionCode)) {
                return AppUpdateState.UpToDate(latestTag = tagName, checkedAtMillis = nowMillis)
            }

            val releaseName = root["releaseName"]?.jsonPrimitive?.contentOrNull?.trim()
                .takeUnless { it.isNullOrBlank() } ?: "HoYo Wish $tagName"
            val rawReleaseUrl = root["releaseUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val releaseUrl = sanitizeRepoUrl(rawReleaseUrl, fallback = RELEASES_PAGE_URL)
            val publishedAt = root["publishedAt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val publishedDate = publishedAt.substringBefore('T').ifBlank { publishedAt }
            val releaseNotes = root["releaseNotes"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

            val apkName = root["apkName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val apkSizeBytes = (root["apkSizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L)
            val rawDownloadUrl = root["apkDownloadUrl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val apkDownloadUrl = if (rawDownloadUrl.isNotBlank()) {
                sanitizeRepoUrl(rawDownloadUrl, fallback = releaseUrl)
            } else {
                releaseUrl
            }
            val rawSha256 = root["apkSha256"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val apkSha256 = rawSha256.removePrefix("sha256:").removePrefix("SHA256:").trim()
            val apkMirrorUrls = (root["apkMirrorUrls"] as? JsonArray)
                ?.mapNotNull { element ->
                    val raw = (element as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (raw.isEmpty()) null else sanitizeDownloadUrl(raw)
                }
                ?.distinct()
                .orEmpty()

            return AppUpdateState.UpdateAvailable(
                AppUpdateInfo(
                    tagName = tagName,
                    releaseName = releaseName,
                    publishedDate = publishedDate,
                    releaseUrl = releaseUrl,
                    releaseNotes = releaseNotes,
                    apkName = apkName,
                    apkSizeBytes = apkSizeBytes,
                    apkDownloadUrl = apkDownloadUrl,
                    apkSha256 = apkSha256,
                    apkMirrorUrls = apkMirrorUrls
                )
            )
        }

        private fun parseGitHubReleaseObject(
            root: JsonObject,
            currentVersion: String,
            nowMillis: Long
        ): AppUpdateState {
            val draft = (root["draft"] as? JsonPrimitive)?.booleanOrNull == true
            val prerelease = (root["prerelease"] as? JsonPrimitive)?.booleanOrNull == true
            val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (draft || prerelease || isPrereleaseTag(tagName)) {
                return AppUpdateState.Error("未检测到正式版发布")
            }
            if (tagName.isBlank()) {
                return AppUpdateState.Error("发布版本号为空，请稍后重试")
            }

            if (!isNewerVersion(tagName, currentVersion)) {
                return AppUpdateState.UpToDate(latestTag = tagName, checkedAtMillis = nowMillis)
            }

            val releaseName = root["name"]?.jsonPrimitive?.contentOrNull?.trim()
                .takeUnless { it.isNullOrBlank() } ?: "HoYo Wish $tagName"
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

            return AppUpdateState.UpdateAvailable(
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
        }

        internal fun parseRedirectLocation(
            location: String,
            currentVersion: String,
            nowMillis: Long = System.currentTimeMillis()
        ): AppUpdateState {
            val cleaned = location.trim().substringBefore('?').substringBefore('#')
            val prefixAbs = "$REPO_URL/releases/tag/"
            val prefixRel = "/AnieelexZ/HoYoGacha/releases/tag/"
            val rawTag = when {
                cleaned.startsWith(prefixAbs) -> cleaned.removePrefix(prefixAbs)
                cleaned.startsWith(prefixRel) -> cleaned.removePrefix(prefixRel)
                else -> return AppUpdateState.Error("未检测到正式版发布")
            }.substringBefore('/').trim()

            val tagName = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag).trim()
            if (tagName.isBlank() ||
                tagName.contains('/') ||
                tagName.contains('\\') ||
                tagName.contains("..") ||
                isPrereleaseTag(tagName)
            ) {
                return AppUpdateState.Error("未检测到正式版发布")
            }

            if (!isNewerVersion(tagName, currentVersion)) {
                return AppUpdateState.UpToDate(latestTag = tagName, checkedAtMillis = nowMillis)
            }

            val releaseUrl = sanitizeRepoUrl("$prefixAbs$tagName", fallback = RELEASES_PAGE_URL)
            return AppUpdateState.UpdateAvailable(
                AppUpdateInfo(
                    tagName = tagName,
                    releaseName = "HoYo Wish $tagName",
                    publishedDate = "",
                    releaseUrl = releaseUrl,
                    releaseNotes = "已检测到新正式版，请前往 GitHub 发布页查看详细更新说明并下载安装包。",
                    apkName = "",
                    apkSizeBytes = 0L,
                    apkDownloadUrl = releaseUrl,
                    apkSha256 = ""
                )
            )
        }

        internal fun isNewerVersion(
            remoteTag: String,
            currentVersion: String,
            remoteVersionCode: Int = 0,
            currentVersionCode: Int = 0
        ): Boolean {
            val semverCmp = compareVersions(remoteTag, currentVersion)
            if (semverCmp != 0) return semverCmp > 0
            return remoteVersionCode > 0 && currentVersionCode > 0 && remoteVersionCode > currentVersionCode
        }

        internal fun isPrereleaseTag(tag: String): Boolean {
            return parseVersionParts(tag).preRelease.isNotEmpty()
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

        internal fun sanitizeRepoUrl(rawUrl: String, fallback: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isISOControl() || it == '\\' }) {
                return fallback
            }
            // Reject raw/encoded dot-segments or encoded slashes before OkHttp normalizes them
            val lower = trimmed.lowercase()
            if (lower.contains("%2f") || lower.contains("%5c")) {
                return fallback
            }
            val parsed = trimmed.toHttpUrlOrNull() ?: return fallback
            if (!parsed.isHttps || !parsed.host.equals("github.com", ignoreCase = true)) {
                return fallback
            }
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
                return fallback
            }
            val rawPath = parsed.encodedPath
            if (rawPath.split('/').any { seg ->
                    val decoded = runCatching { URLDecoder.decode(seg, "UTF-8") }.getOrDefault(seg)
                    decoded == "." || decoded == ".." || decoded.contains('/') || decoded.contains('\\')
                }
            ) {
                return fallback
            }
            val segments = parsed.pathSegments
            if (segments.size < 3 ||
                segments[0] != "AnieelexZ" ||
                segments[1] != "HoYoGacha" ||
                segments[2] != "releases"
            ) {
                return fallback
            }
            return parsed.toString()
        }

        internal fun sanitizeDownloadUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isISOControl() || it == '\\' }) {
                return null
            }
            val lower = trimmed.lowercase()
            if (lower.contains("%2f") || lower.contains("%5c") || lower.contains("..")) {
                return null
            }
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            if (!parsed.isHttps) return null
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null

            val rawPath = parsed.encodedPath
            if (rawPath.split('/').any { seg ->
                    val decoded = runCatching { URLDecoder.decode(seg, "UTF-8") }.getOrDefault(seg)
                    decoded == "." || decoded == ".." || decoded.contains('/') || decoded.contains('\\')
                }
            ) {
                return null
            }

            val host = parsed.host.lowercase()
            val segments = parsed.pathSegments
            val allowed = when (host) {
                "fastly.jsdelivr.net", "cdn.jsdelivr.net" ->
                    segments.size >= 5 &&
                        segments[0] == "gh" &&
                        segments[1] == "AnieelexZ" &&
                        segments[2] == "HoYoGacha@gh-pages" &&
                        segments[3] == "apk" &&
                        segments.last().isNotEmpty()

                "anieelexz.github.io" ->
                    segments.size >= 3 &&
                        segments[0] == "HoYoGacha" &&
                        segments[1] == "apk" &&
                        segments.last().isNotEmpty()

                "github.com" ->
                    segments.size >= 4 &&
                        segments[0] == "AnieelexZ" &&
                        segments[1] == "HoYoGacha" &&
                        segments[2] == "releases" &&
                        segments.last().isNotEmpty()

                else -> false
            }
            return if (allowed) parsed.toString() else null
        }
    }
}
