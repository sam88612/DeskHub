package com.deskhub.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.deskhub.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L
)

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val isNewer: Boolean
)

class AppUpdateManager(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestRelease(
        repo: String,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRepo = repo.trim().removePrefix("https://github.com/").trim('/')
            require(cleanRepo.contains("/")) { "仓库格式应为 owner/repo，例如 sam88612/DeskHub" }

            val isCamEdition = BuildConfig.APPLICATION_ID.endsWith(".cam")
            val request = Request.Builder()
                .url("https://api.github.com/repos/$cleanRepo/releases?per_page=50")
                .addHeader("Accept", "application/vnd.github+json")
                .addHeader("Cache-Control", "no-cache")
                .addHeader("User-Agent", "DeskHub-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 404) {
                    error("未找到 GitHub Release，请确认仓库 $cleanRepo 已发布版本且为公开仓库")
                }
                if (!resp.isSuccessful) {
                    error("检查更新失败 (HTTP ${resp.code})")
                }
                val allReleases = json.decodeFromString<List<GitHubReleaseDto>>(raw)
                    .filter { !it.draft && !it.prerelease }

                val matchingReleases = allReleases.filter { rel ->
                    val hasApk = rel.assets.any { it.name.endsWith(".apk", ignoreCase = true) }
                    if (!hasApk) return@filter false
                    if (isCamEdition) {
                        rel.tagName.startsWith("cam-v", ignoreCase = true)
                    } else {
                        !rel.tagName.startsWith("cam-", ignoreCase = true) &&
                            rel.tagName.startsWith("v", ignoreCase = true)
                    }
                }

                // Always pick the SINGLE HIGHEST version number so updating jumps straight to the newest APK in 1 step!
                val dto = matchingReleases.maxWithOrNull { a, b ->
                    compareVersions(a.tagName, b.tagName)
                } ?: error(
                    if (isCamEdition) "尚未找到 DeskHub Cam (cam-v*) 版本"
                    else "尚未找到 DeskHub 正式版本"
                )

                val apkAsset = dto.assets.firstOrNull {
                    it.name.endsWith(".apk", ignoreCase = true) && !it.name.contains("latest", ignoreCase = true)
                } ?: dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?: error("最新 Release (${dto.tagName}) 中未找到 APK 附件")

                val currentNorm = normalizeVersion(currentVersionName)
                val remoteVersion = normalizeVersion(dto.tagName)
                val newer = compareVersions(remoteVersion, currentNorm) > 0

                val newerCount = matchingReleases.count {
                    compareVersions(normalizeVersion(it.tagName), currentNorm) > 0
                }
                val skippedPrefix = if (newer && newerCount > 1) {
                    "已自動略過 ${newerCount - 1} 個中間版本，一次直升最新版 v$remoteVersion\n\n"
                } else {
                    ""
                }

                ReleaseInfo(
                    tagName = dto.tagName,
                    versionName = remoteVersion,
                    title = dto.name.ifBlank { dto.tagName },
                    releaseNotes = (skippedPrefix + dto.body.trim()).trim(),
                    publishedAt = dto.publishedAt,
                    htmlUrl = dto.htmlUrl,
                    apkDownloadUrl = apkAsset.browserDownloadUrl,
                    apkSizeBytes = apkAsset.size,
                    isNewer = newer
                )
            }
        }
    }

    suspend fun downloadApk(
        downloadUrl: String,
        onProgress: (percent: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "DeskHub-update.apk")
            if (target.exists()) target.delete()

            val request = Request.Builder()
                .url(downloadUrl)
                .addHeader("Cache-Control", "no-cache")
                .addHeader("User-Agent", "DeskHub-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("下载 APK 失败 (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("服务器返回空文件内容")
                val total = body.contentLength()

                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastReported = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }
            onProgress(100)
            target
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(apkFile: File): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    companion object {
        internal fun normalizeVersion(raw: String): String {
            return raw.trim()
                .removePrefix("cam-")
                .removePrefix("CAM-")
                .removePrefix("v")
                .removePrefix("V")
        }

        /**
         * Compares dot-separated numeric versions (e.g. "1.0.2" vs "1.0.0").
         * Returns > 0 if [a] > [b], 0 if equal, < 0 if [a] < [b].
         */
        internal fun compareVersions(a: String, b: String): Int {
            val aParts = normalizeVersion(a).split(".", "-", "+")
                .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val bParts = normalizeVersion(b).split(".", "-", "+")
                .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
            val maxLen = maxOf(aParts.size, bParts.size)
            for (i in 0 until maxLen) {
                val av = aParts.getOrElse(i) { 0 }
                val bv = bParts.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
        }
    }
}
