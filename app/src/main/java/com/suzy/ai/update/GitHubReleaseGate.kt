package com.suzy.ai.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.suzy.ai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.io.File
import java.io.FileInputStream
import java.net.URL
import java.security.MessageDigest

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val changelog: String,
    val apkDownloadUrl: String,
    val htmlUrl: String,
    val isMandatory: Boolean,
    val isNewerThanCurrent: Boolean
)

object GitHubReleaseGate {

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val cleanRemote = remoteTag.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        val cleanCurrent = currentVersion.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        if (cleanRemote.isBlank()) return false

        val remoteParts = cleanRemote.split(".").mapNotNull { segment ->
            segment.trim().takeWhile { it.isDigit() }.toIntOrNull()
        }
        val currentParts = cleanCurrent.split(".").mapNotNull { segment ->
            segment.trim().takeWhile { it.isDigit() }.toIntOrNull()
        }
        if (remoteParts.isEmpty()) return false

        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val remoteNum = remoteParts.getOrElse(i) { 0 }
            val currentNum = currentParts.getOrElse(i) { 0 }
            if (remoteNum > currentNum) return true
            if (remoteNum < currentNum) return false
        }
        return false
    }

    suspend fun checkLatestRelease(owner: String, repo: String): Result<GitHubReleaseInfo> = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        if (cleanOwner.isBlank() || cleanRepo.isBlank()) {
            return@withContext Result.failure(IllegalStateException("GitHub owner/repo not configured"))
        }
        try {
            val url = URL("https://api.github.com/repos/$cleanOwner/$cleanRepo/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SuzyAI-Android")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("GitHub API HTTP $code"))
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val name = json.optString("name").ifBlank { tag }
            val notes = json.optString("body").ifBlank { "No changelog provided." }
            val htmlUrl = json.optString("html_url")
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val n = a.optString("name")
                    if (n.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url")
                        break
                    }
                }
            }
            val isNewer = isNewerVersion(tag, BuildConfig.VERSION_NAME)
            val isOptional = notes.contains("[optional]", ignoreCase = true)

            Result.success(
                GitHubReleaseInfo(
                    tagName = tag,
                    releaseName = name,
                    changelog = notes.take(600),
                    apkDownloadUrl = apkUrl,
                    htmlUrl = htmlUrl,
                    isMandatory = !isOptional,
                    isNewerThanCurrent = isNewer
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openDownloadUrl(context: Context, info: GitHubReleaseInfo) {
        val target = info.apkDownloadUrl.ifBlank { info.htmlUrl }
        if (target.isBlank()) return
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
        }
    }


    fun computeFileSha256(file: File): String {
        if (!file.exists()) return ""
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8192)
                var read: Int
                while (fis.read(buf).also { read = it } != -1) {
                    digest.update(buf, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    fun verifyApkIntegrity(context: Context, apkFile: File, expectedSha256: String? = null): Result<String> {
        if (!apkFile.exists() || apkFile.length() < 1024L) {
            return Result.failure(IllegalStateException("APK file is missing or incomplete"))
        }
        val actualSha = computeFileSha256(apkFile)
        if (!expectedSha256.isNullOrBlank() && !actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
            return Result.failure(IllegalStateException("SHA-256 checksum mismatch! Expected $expectedSha256"))
        }
        val pkgInfo = try {
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } catch (_: Exception) { null }
        if (pkgInfo == null) {
            return Result.failure(IllegalStateException("Unable to parse APK package archive"))
        }
        if (pkgInfo.packageName != context.packageName) {
            return Result.failure(IllegalStateException("Package ID mismatch: ${pkgInfo.packageName} != ${context.packageName}"))
        }
        return Result.success("Verified ${pkgInfo.packageName} (v${pkgInfo.versionName}) • SHA-256: ${actualSha.take(12)}...")
    }
}
