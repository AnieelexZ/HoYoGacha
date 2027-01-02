package com.hoyogacha.app.data.remote

import android.content.Context
import androidx.compose.runtime.Immutable
import com.hoyogacha.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Immutable
sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState

    data class Downloading(
        val tagName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val sourceLabel: String
    ) : AppUpdateDownloadState

    data class Verifying(val tagName: String) : AppUpdateDownloadState

    data class ReadyToInstall(
        val tagName: String,
        val apkFilePath: String
    ) : AppUpdateDownloadState

    data class Failed(
        val tagName: String,
        val message: String
    ) : AppUpdateDownloadState
}

/**
 * Multi-mirror streaming APK downloader with SHA-256 verification and local cache reuse.
 *
 * Downloads into `<cacheDir>/updates/` so no external storage permission is required on API 26+.
 */
class AppUpdateDownloader internal constructor(
    private val updatesDir: File,
    private val httpClient: OkHttpClient,
    private val clock: () -> Long,
    private val urlSanitizer: (String) -> String?
) {
    constructor(
        context: Context,
        baseHttpClient: OkHttpClient = OkHttpClient()
    ) : this(
        updatesDir = File(context.cacheDir, UPDATES_DIR_NAME),
        httpClient = buildDownloadHttpClient(baseHttpClient),
        clock = System::currentTimeMillis,
        urlSanitizer = AppUpdateChecker::sanitizeDownloadUrl
    )

    suspend fun downloadApk(
        info: AppUpdateInfo,
        onState: (AppUpdateDownloadState) -> Unit
    ): AppUpdateDownloadState = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }

        val sanitizedTag = sanitizeTagForFilename(info.tagName)
        val targetFile = File(updatesDir, "HoYoWish_$sanitizedTag.apk")
        val partFile = File(updatesDir, "HoYoWish_$sanitizedTag.apk.part")

        if (isCachedApkValid(targetFile, info)) {
            val ready = AppUpdateDownloadState.ReadyToInstall(
                tagName = info.tagName,
                apkFilePath = targetFile.absolutePath
            )
            onState(ready)
            return@withContext ready
        }

        cleanupUpdatesDirectory()

        val candidateUrls = info.preferredDownloadUrls
            .mapNotNull { urlSanitizer(it) }
            .distinct()

        if (candidateUrls.isEmpty()) {
            val failed = AppUpdateDownloadState.Failed(
                tagName = info.tagName,
                message = "未找到受信任的安装包下载地址，请前往发布页手动下载"
            )
            onState(failed)
            return@withContext failed
        }

        var lastFailureMessage = "下载失败，请检查网络连接或改用浏览器下载"

        for (url in candidateUrls) {
            currentCoroutineContext().ensureActive()
            val sourceLabel = resolveSourceLabel(url)
            val attempt = downloadFromSingleSource(
                url = url,
                sourceLabel = sourceLabel,
                info = info,
                partFile = partFile,
                targetFile = targetFile,
                onState = onState
            )
            when (attempt) {
                is AttemptResult.Success -> {
                    val ready = AppUpdateDownloadState.ReadyToInstall(
                        tagName = info.tagName,
                        apkFilePath = attempt.file.absolutePath
                    )
                    onState(ready)
                    return@withContext ready
                }

                is AttemptResult.Failure -> {
                    deleteQuietly(partFile)
                    lastFailureMessage = attempt.message
                }
            }
        }

        val failed = AppUpdateDownloadState.Failed(
            tagName = info.tagName,
            message = lastFailureMessage
        )
        onState(failed)
        failed
    }

    private sealed interface AttemptResult {
        data class Success(val file: File) : AttemptResult
        data class Failure(val message: String) : AttemptResult
    }

    private suspend fun downloadFromSingleSource(
        url: String,
        sourceLabel: String,
        info: AppUpdateInfo,
        partFile: File,
        targetFile: File,
        onState: (AppUpdateDownloadState) -> Unit
    ): AttemptResult {
        val initialTotal = info.apkSizeBytes.coerceAtLeast(0L)
        onState(
            AppUpdateDownloadState.Downloading(
                tagName = info.tagName,
                downloadedBytes = 0L,
                totalBytes = initialTotal,
                speedBytesPerSec = 0L,
                sourceLabel = sourceLabel
            )
        )

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*;q=0.1")
            .header("User-Agent", "HoYoWish/${BuildConfig.VERSION_NAME} (Android; +${AppUpdateChecker.REPO_URL})")
            .get()
            .build()

        val call = httpClient.newCall(request)
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }

        try {
            call.execute().use { resp ->
                currentCoroutineContext().ensureActive()
                if (!resp.isSuccessful) {
                    return AttemptResult.Failure("$sourceLabel 返回状态码 ${resp.code}")
                }
                val finalUrl = resp.request.url
                if (!finalUrl.isHttps) {
                    return AttemptResult.Failure("$sourceLabel 跳转到了非 HTTPS 地址")
                }
                val finalPath = finalUrl.encodedPath.lowercase()
                if (finalPath.contains("/login") || finalPath.contains("/sign_in")) {
                    return AttemptResult.Failure("$sourceLabel 返回了登录页面")
                }
                val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                if (contentType.startsWith("text/") || contentType.startsWith("application/json")) {
                    return AttemptResult.Failure("$sourceLabel 返回了非安装包内容")
                }

                val body = resp.body ?: return AttemptResult.Failure("$sourceLabel 响应体为空")
                val contentLength = body.contentLength()
                val totalBytes = when {
                    contentLength > 0L -> contentLength
                    info.apkSizeBytes > 0L -> info.apkSizeBytes
                    else -> 0L
                }

                deleteQuietly(partFile)
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(BUFFER_SIZE_BYTES)
                var downloadedBytes = 0L
                var lastEmitTimeMs = clock()
                var lastEmitBytes = 0L
                var currentSpeedBytesPerSec = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (read > 0) {
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloadedBytes += read

                                val nowMs = clock()
                                val elapsedMs = nowMs - lastEmitTimeMs
                                if (elapsedMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                    val deltaBytes = downloadedBytes - lastEmitBytes
                                    currentSpeedBytesPerSec = if (elapsedMs > 0L) {
                                        (deltaBytes * 1000L) / elapsedMs
                                    } else {
                                        currentSpeedBytesPerSec
                                    }
                                    lastEmitTimeMs = nowMs
                                    lastEmitBytes = downloadedBytes
                                    onState(
                                        AppUpdateDownloadState.Downloading(
                                            tagName = info.tagName,
                                            downloadedBytes = downloadedBytes,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = currentSpeedBytesPerSec,
                                            sourceLabel = sourceLabel
                                        )
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }

                currentCoroutineContext().ensureActive()
                onState(AppUpdateDownloadState.Verifying(tagName = info.tagName))

                if (downloadedBytes <= 0L) {
                    return AttemptResult.Failure("$sourceLabel 下载文件为空")
                }
                if (contentLength > 0L && downloadedBytes != contentLength) {
                    return AttemptResult.Failure("$sourceLabel 下载不完整")
                }
                if (info.apkSizeBytes > 0L && downloadedBytes != info.apkSizeBytes) {
                    return AttemptResult.Failure("$sourceLabel 文件大小校验失败")
                }

                val expectedSha256 = info.apkSha256.trim()
                if (expectedSha256.isNotEmpty()) {
                    val actualSha256 = digest.digest().toLowerHex()
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        return AttemptResult.Failure("安装包 SHA-256 校验失败，已拦截并切换线路")
                    }
                }

                deleteQuietly(targetFile)
                if (!partFile.renameTo(targetFile)) {
                    return AttemptResult.Failure("保存安装包文件失败")
                }
                return AttemptResult.Success(targetFile)
            }
        } catch (ce: CancellationException) {
            call.cancel()
            deleteQuietly(partFile)
            throw ce
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            deleteQuietly(partFile)
            return AttemptResult.Failure("$sourceLabel 连接失败，已尝试切换线路")
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun isCachedApkValid(file: File, info: AppUpdateInfo): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        if (info.apkSizeBytes > 0L && file.length() != info.apkSizeBytes) return false
        val expectedSha256 = info.apkSha256.trim()
        if (expectedSha256.isNotEmpty()) {
            val actual = computeFileSha256(file) ?: return false
            if (!actual.equals(expectedSha256, ignoreCase = true)) return false
        }
        return true
    }

    private fun cleanupUpdatesDirectory() {
        val children = updatesDir.listFiles() ?: return
        for (child in children) {
            if (child.isFile && (child.name.endsWith(".apk") || child.name.endsWith(".part"))) {
                deleteQuietly(child)
            }
        }
    }

    private fun computeFileSha256(file: File): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE_BYTES)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read > 0) digest.update(buffer, 0, read)
                }
            }
            digest.digest().toLowerHex()
        }.getOrNull()
    }

    private fun deleteQuietly(file: File) {
        runCatching {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    companion object {
        internal const val UPDATES_DIR_NAME = "updates"
        internal const val PROGRESS_EMIT_INTERVAL_MS = 80L
        private const val BUFFER_SIZE_BYTES = 32 * 1024

        internal fun buildDownloadHttpClient(baseClient: OkHttpClient): OkHttpClient {
            return baseClient.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        internal fun sanitizeTagForFilename(tagName: String): String {
            val cleaned = tagName.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
            return cleaned.ifBlank { "latest" }
        }

        internal fun resolveSourceLabel(url: String): String {
            val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
            return when (host) {
                "fastly.jsdelivr.net" -> "国内高速线路 1"
                "cdn.jsdelivr.net" -> "国内高速线路 2"
                "anieelexz.github.io" -> "GitHub Pages"
                "github.com" -> "GitHub 直连"
                else -> "镜像线路"
            }
        }

        private fun ByteArray.toLowerHex(): String {
            val chars = CharArray(size * 2)
            val hexDigits = "0123456789abcdef"
            for (i in indices) {
                val v = this[i].toInt() and 0xFF
                chars[i * 2] = hexDigits[v ushr 4]
                chars[i * 2 + 1] = hexDigits[v and 0x0F]
            }
            return String(chars)
        }
    }
}
