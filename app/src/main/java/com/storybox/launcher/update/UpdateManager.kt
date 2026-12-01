package com.storybox.launcher.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
    val mirrorUrls: List<String>,
    val sourceLabel: String
)

object UpdateManager {

    private const val REPO = "tab16360/CloudEar"
    private const val RAW_VERSION_URL = "https://raw.githubusercontent.com/$REPO/main/version.json"

    private val metadataSources = listOf(
        "jsDelivr CDN" to "https://cdn.jsdelivr.net/gh/$REPO@main/version.json",
        "gh-proxy 加速" to "https://gh-proxy.com/$RAW_VERSION_URL",
        "ghfast 加速" to "https://ghfast.top/$RAW_VERSION_URL",
        "GitHub 直连" to RAW_VERSION_URL
    )

    private val mirrorPrefixes = listOf(
        "gh-proxy 加速" to "https://gh-proxy.com/",
        "ghfast 加速" to "https://ghfast.top/",
        "ghproxy 加速" to "https://ghproxy.net/",
        "GitHub 直连" to ""
    )

    private val checkClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCurrentVersionInfo(context: Context): Pair<Int, String> {
        return try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode
            }
            code to (pi.versionName ?: "1.0.0")
        } catch (_: Exception) {
            1 to "1.0.0"
        }
    }

    /**
     * Multi-source update check with domestic CDN & proxy fallback.
     * Must be called on a background thread.
     */
    fun checkLatestRelease(): ReleaseInfo? {
        for ((label, url) in metadataSources) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "CloudEar-Updater")
                    .header("Cache-Control", "no-cache")
                    .build()
                checkClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string()?.trim() ?: return@use
                    if (!body.startsWith("{")) return@use
                    val obj = JSONObject(body)
                    val versionCode = obj.optInt("versionCode", 0)
                    val versionName = obj.optString("versionName", "")
                    val apkUrl = obj.optString("apkUrl", "")
                    if (versionCode > 0 && versionName.isNotEmpty() && apkUrl.isNotEmpty()) {
                        val mirrors = mutableListOf<String>()
                        val arr = obj.optJSONArray("mirrorUrls")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val m = arr.optString(i).trim()
                                if (m.isNotEmpty()) mirrors.add(m)
                            }
                        }
                        return ReleaseInfo(
                            versionCode = versionCode,
                            versionName = versionName,
                            apkUrl = apkUrl,
                            sha256 = obj.optString("sha256", "").trim().lowercase(),
                            notes = obj.optString("notes", ""),
                            mirrorUrls = mirrors,
                            sourceLabel = label
                        )
                    }
                }
            } catch (_: Exception) {
                // Try next source
            }
        }
        return checkViaGitHubApiFallback()
    }

    private fun checkViaGitHubApiFallback(): ReleaseInfo? {
        return try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO/releases/latest")
                .header("User-Agent", "CloudEar-Updater")
                .build()
            checkClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val obj = JSONObject(resp.body?.string() ?: return null)
                val tag = obj.optString("tag_name", "").removePrefix("v")
                val body = obj.optString("body", "")
                val assets = obj.optJSONArray("assets") ?: return null
                var apkUrl = ""
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val dl = a.optString("browser_download_url", "")
                    if (dl.endsWith(".apk")) {
                        apkUrl = dl
                        break
                    }
                }
                if (tag.isEmpty() || apkUrl.isEmpty()) return null
                ReleaseInfo(
                    versionCode = parseSemverToCode(tag),
                    versionName = tag,
                    apkUrl = apkUrl,
                    sha256 = "",
                    notes = body,
                    mirrorUrls = emptyList(),
                    sourceLabel = "GitHub API"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isNewer(remote: ReleaseInfo, currentCode: Int, currentName: String): Boolean {
        if (remote.versionCode > currentCode && remote.versionCode < 10000) return true
        return compareVersionName(remote.versionName, currentName) > 0
    }

    private fun compareVersionName(a: String, b: String): Int {
        val pa = a.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseSemverToCode(ver: String): Int {
        val parts = ver.split(".").map { it.toIntOrNull() ?: 0 }
        val major = parts.getOrElse(0) { 0 }
        val minor = parts.getOrElse(1) { 0 }
        val patch = parts.getOrElse(2) { 0 }
        return major * 10000 + minor * 100 + patch
    }

    /**
     * Downloads the APK trying custom mirrors -> domestic proxies -> direct GitHub.
     * Verifies ZIP header and optional SHA-256.
     */
    fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloaded: Long, total: Long, mirrorLabel: String) -> Unit
    ): Result<File> {
        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean previous APKs
        updateDir.listFiles()?.forEach { it.delete() }
        val targetFile = File(updateDir, "CloudEar-v${release.versionName}.apk")

        val candidates = mutableListOf<Pair<String, String>>()
        release.mirrorUrls.forEachIndexed { idx, url ->
            candidates.add("镜像源 ${idx + 1}" to url)
        }
        for ((label, prefix) in mirrorPrefixes) {
            candidates.add(label to (prefix + release.apkUrl))
        }

        var lastError = "所有下载线路均失败，请检查网络后重试"
        for ((label, url) in candidates) {
            try {
                onProgress(0L, -1L, label)
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "CloudEar-Updater")
                    .build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "$label 返回 HTTP ${resp.code}"
                        return@use
                    }
                    val body = resp.body ?: return@use
                    val total = body.contentLength()
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    var validZip = false

                    body.byteStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            var firstChunk = true
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                if (firstChunk) {
                                    firstChunk = false
                                    // APK is a ZIP archive and must start with 'PK' (0x50 0x4B)
                                    validZip = read >= 2 && buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte()
                                    if (!validZip) break
                                }
                                output.write(buf, 0, read)
                                digest.update(buf, 0, read)
                                downloaded += read
                                onProgress(downloaded, total, label)
                            }
                        }
                    }

                    if (!validZip || downloaded < 500_000L) {
                        targetFile.delete()
                        lastError = "$label 返回了无效文件，已切换线路"
                        return@use
                    }

                    if (release.sha256.isNotEmpty()) {
                        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actualSha.equals(release.sha256, ignoreCase = true)) {
                            targetFile.delete()
                            lastError = "$label 文件校验不匹配，已切换线路"
                            return@use
                        }
                    }

                    return Result.success(targetFile)
                }
            } catch (e: Exception) {
                targetFile.delete()
                lastError = "$label 连接失败：${e.message ?: "超时"}"
            }
        }
        return Result.failure(Exception(lastError))
    }

    /**
     * Triggers system APK installer. Returns false if unknown-sources permission is needed first.
     */
    fun installApk(activity: Activity, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}")
            )
            activity.startActivity(intent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
        return true
    }
}
