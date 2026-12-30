package com.budgetwidget.app.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.budgetwidget.app.BuildConfig
import com.budgetwidget.app.logging.ErrorLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object GitHubUpdater {

    private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun shouldRunAutoCheck(lastCheckMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return (nowMillis - lastCheckMillis) >= CHECK_INTERVAL_MS
    }

    suspend fun checkForUpdate(repoSlug: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanSlug = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        if (!cleanSlug.contains("/")) {
            return@withContext UpdateCheckResult.Error("Repository must be in 'owner/repo' format.")
        }

        val url = "https://api.github.com/repos/$cleanSlug/releases/latest"
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "BudgetWidget-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "GitHub API returned HTTP ${response.code}"
                    ErrorLogger.log("GitHubUpdater", "$msg for $cleanSlug")
                    return@withContext UpdateCheckResult.Error(msg)
                }

                val bodyStr = response.body?.string().orEmpty()
                val json = JSONObject(bodyStr)
                val tagName = json.optString("tag_name", "").trim()
                val remoteVersion = tagName.removePrefix("v").removePrefix("V")
                val releaseNotes = json.optString("body", "")
                val htmlUrl = json.optString("html_url", "https://github.com/$cleanSlug/releases")

                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "").ifBlank { null }
                            break
                        }
                    }
                }

                if (remoteVersion.isBlank()) {
                    return@withContext UpdateCheckResult.Error("Latest release has no valid version tag.")
                }

                val current = BuildConfig.VERSION_NAME.substringBefore("-")
                if (isNewerVersion(remoteVersion, current)) {
                    UpdateCheckResult.UpdateAvailable(
                        ReleaseInfo(
                            versionName = remoteVersion,
                            tagName = tagName,
                            releaseNotes = releaseNotes,
                            apkDownloadUrl = apkUrl,
                            htmlUrl = htmlUrl
                        )
                    )
                } else {
                    UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }
            }
        } catch (t: Throwable) {
            ErrorLogger.log("GitHubUpdater", "Failed checking updates for $cleanSlug", t)
            UpdateCheckResult.Error(t.message ?: "Network error while checking for updates")
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val apkFile = File(updatesDir, "budget_widget_update.apk")

            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "BudgetWidget-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed with HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK response body")
                val totalBytes = body.contentLength()

                body.byteStream().use { input ->
                    apkFile.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var copied = 0L
                        var read = input.read(buffer)
                        while (read >= 0) {
                            output.write(buffer, 0, read)
                            copied += read
                            if (totalBytes > 0L) {
                                onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                            read = input.read(buffer)
                        }
                    }
                }
            }

            withContext(Dispatchers.Main) {
                launchPackageInstaller(context, apkFile)
            }
        }.onFailure { err ->
            ErrorLogger.log("GitHubUpdater", "APK download/install failed", err)
        }
    }

    private fun launchPackageInstaller(context: Context, apkFile: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
    }

    fun isNewerVersion(remote: String, local: String): Boolean {
        val rParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}
