package com.blinkcatch.app.utils

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

data class UpdateInfo(val version: String, val apkUrl: String)

/**
 * Checks the latest published release and installs it in-app, so users never land on GitHub.
 */
object AppUpdater {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/FaizanHashmi3/BlinkCatch/releases/latest"
    private const val APK_MIME = "application/vnd.android.package-archive"
    private const val PREFS = "app_updater"
    private const val KEY_LAST_AUTO_CHECK = "last_auto_check"
    private const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** Fetches the newest release. Returns null on network/parse failure. Call off the main thread. */
    fun fetchLatest(): UpdateInfo? {
        val result = HttpFetchUtils.fetchText(
            LATEST_RELEASE_API,
            mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "LANVAI-Android"
            )
        ) ?: return null
        if (result.statusCode !in 200..299) return null
        return runCatching {
            val json = JSONObject(result.body)
            val version = json.getString("tag_name").removePrefix("v").trim()
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                ?: return null
            UpdateInfo(version, apk.getString("browser_download_url"))
        }.getOrNull()
    }

    /** True when [latest] (e.g. "1.2.0") is a higher version than [current]. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = parse(latest)
        val b = parse(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parse(version: String): List<Int> =
        version.trim().removePrefix("v").split('.', '-', '+')
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /** Background checks run at most once a day. */
    fun isAutoCheckDue(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val due = System.currentTimeMillis() - prefs.getLong(KEY_LAST_AUTO_CHECK, 0L) >= AUTO_CHECK_INTERVAL_MS
        if (due) prefs.edit().putLong(KEY_LAST_AUTO_CHECK, System.currentTimeMillis()).apply()
        return due
    }

    fun apkFile(context: Context, version: String): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "LANVAI-$version.apk")

    /** Starts downloading the update with Android's download manager. Returns the download id. */
    fun startDownload(context: Context, info: UpdateInfo): Long {
        val target = apkFile(context, info.version)
        target.parentFile?.mkdirs()
        target.delete()
        val request = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("LANV AI update v${info.version}")
            .setDescription("Downloading the latest version")
            .setMimeType(APK_MIME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    /** DownloadManager.STATUS_* for the download, or null if it no longer exists (e.g. cancelled). */
    fun downloadStatus(context: Context, downloadId: Long): Int? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return runCatching {
            manager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
                if (!cursor.moveToFirst()) return null
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            }
        }.getOrNull()
    }

    /** True if the download finished successfully. */
    fun isDownloadSuccessful(context: Context, downloadId: Long): Boolean =
        downloadStatus(context, downloadId) == DownloadManager.STATUS_SUCCESSFUL

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the "Install unknown apps" setting for LANV AI. */
    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** Hands the downloaded APK to Android's installer. */
    fun install(context: Context, apk: File): Boolean {
        if (!apk.exists() || apk.length() == 0L) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
