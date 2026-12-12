package com.blinkcatch.app.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.blinkcatch.app.BlinkCatchApp
import com.blinkcatch.app.MainActivity
import com.blinkcatch.app.R
import com.blinkcatch.app.utils.HttpFetchUtils
import com.blinkcatch.app.utils.LinkedInExtractor
import com.blinkcatch.app.utils.PinterestExtractor
import com.blinkcatch.app.utils.RedditExtractor
import com.blinkcatch.app.utils.ThreadsExtractor
import com.blinkcatch.app.utils.UrlExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class DownloadService : Service() {

    companion object {
        const val EXTRA_URL = "extra_video_url"
        const val EXTRA_FORMAT = "extra_video_format"
        const val EXTRA_TITLE = "extra_video_title"
        const val EXTRA_IS_AUDIO = "extra_is_audio"
        const val EXTRA_DIRECT_URL = "extra_direct_url"

        private const val PROGRESS_NOTIFICATION_ID = 1001
        private const val TAG = "DownloadService"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

        fun startDownload(
            context: Context,
            url: String,
            formatSpec: String,
            title: String? = null,
            isAudio: Boolean = false,
            directUrl: String? = null
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_FORMAT, formatSpec)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_IS_AUDIO, isAudio)
                if (!directUrl.isNullOrBlank()) {
                    putExtra(EXTRA_DIRECT_URL, directUrl)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private lateinit var notificationManager: NotificationManager
    private val activeDownloads = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra(EXTRA_URL)
        val format = intent?.getStringExtra(EXTRA_FORMAT) ?: "best"
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Media"
        val isAudio = intent?.getBooleanExtra(EXTRA_IS_AUDIO, false) ?: false
        val directUrl = intent?.getStringExtra(EXTRA_DIRECT_URL)

        if (url.isNullOrBlank()) {
            if (activeDownloads.get() <= 0) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        activeDownloads.incrementAndGet()

        // Start Foreground immediately with high visibility notification
        val initialNotification = buildProgressNotification(title, 0, "Starting download...")
        startForeground(PROGRESS_NOTIFICATION_ID, initialNotification.build())

        serviceScope.launch {
            try {
                BlinkCatchApp.ensureInitialized(applicationContext)
                downloadMedia(url, format, title, isAudio, directUrl)
            } finally {
                if (activeDownloads.decrementAndGet() <= 0) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    } else {
                        stopForeground(true)
                    }
                    stopSelf()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun downloadMedia(
        url: String,
        format: String,
        title: String,
        isAudio: Boolean,
        directUrl: String? = null,
        hasRetried: Boolean = false
    ) {
        val downloadFolder = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Lanv AI"
        )
        if (!downloadFolder.exists()) {
            downloadFolder.mkdirs()
        }

        val isInstagram = UrlExtractor.isInstagramUrl(url)
        val isReddit = UrlExtractor.isRedditUrl(url)
        val isThreads = UrlExtractor.isThreadsUrl(url)
        val isLinkedIn = UrlExtractor.isLinkedInUrl(url)
        val isPinterest = UrlExtractor.isPinterestUrl(url)

        // Direct image links (outside Pinterest) are saved as-is instead of going
        // through yt-dlp, which has no extractor for a bare image URL.
        if (!isPinterest && format == "photo" && isImageUrl(url)) {
            if (downloadPinterestPhotos(listOf(url), title, downloadFolder, referer = null)) {
                return
            }
            handleDownloadError(title, "Could not download this image.")
            return
        }

        when {
            isThreads -> downloadThreadsMedia(
                originalUrl = url,
                format = format,
                title = title,
                isAudio = isAudio,
                preResolvedStreamUrl = directUrl,
                downloadFolder = downloadFolder,
                hasRetried = hasRetried
            )
            isReddit -> downloadRedditMedia(
                originalUrl = url,
                format = format,
                title = title,
                isAudio = isAudio,
                preResolvedStreamUrl = directUrl,
                downloadFolder = downloadFolder,
                hasRetried = hasRetried
            )
            isLinkedIn -> downloadLinkedInMedia(
                originalUrl = url,
                format = format,
                title = title,
                isAudio = isAudio,
                preResolvedStreamUrl = directUrl,
                downloadFolder = downloadFolder,
                hasRetried = hasRetried
            )
            isPinterest -> downloadPinterestMedia(
                originalUrl = url,
                format = format,
                title = title,
                isAudio = isAudio,
                preResolvedStreamUrl = directUrl,
                downloadFolder = downloadFolder,
                hasRetried = hasRetried
            )
            else -> downloadStandardMedia(
                url = url,
                format = format,
                title = title,
                isAudio = isAudio,
                useDesktopUserAgent = !isInstagram,
                downloadFolder = downloadFolder,
                hasRetried = hasRetried
            )
        }
    }

    private fun downloadThreadsMedia(
        originalUrl: String,
        format: String,
        title: String,
        isAudio: Boolean,
        preResolvedStreamUrl: String?,
        downloadFolder: File,
        hasRetried: Boolean
    ) {
        val extracted = if (preResolvedStreamUrl.isNullOrBlank()) {
            updateProgressNotification(title, 0, "Resolving Threads stream...")
            ThreadsExtractor.extract(originalUrl)
        } else {
            null
        }

        val streamUrl = preResolvedStreamUrl ?: extracted?.videoUrl
        val effectiveTitle = resolveDisplayTitle(title, extracted?.title, "Threads Media")

        if (!streamUrl.isNullOrBlank()) {
            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(effectiveTitle, "Threads_Video")
            )
            val outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s"
            val existingFiles = snapshotFiles(downloadFolder)

            try {
                executeYoutubeDl(
                    targetUrl = streamUrl,
                    outputTemplate = outputTemplate,
                    format = if (isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = true,
                    referer = "https://www.threads.com/",
                    notificationTitle = effectiveTitle
                )
                handleDownloadSuccess(effectiveTitle, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (e: Exception) {
                Log.w(TAG, "YoutubeDL failed on resolved Threads stream, trying HTTP fallback: ${e.message}")
                if (!isAudio) {
                    val destFile = File(downloadFolder, "$baseName.mp4")
                    val downloaded = HttpFetchUtils.downloadBinaryFile(
                        fileUrl = streamUrl,
                        destinationFile = destFile,
                        headers = mapOf(
                            "User-Agent" to DESKTOP_USER_AGENT,
                            "Referer" to "https://www.threads.com/"
                        )
                    ) { pct ->
                        updateProgressNotification(effectiveTitle, pct, "$pct%")
                    }
                    if (downloaded) {
                        handleDownloadSuccess(effectiveTitle, destFile, isAudio = false)
                        return
                    }
                }
                handleDownloadError(effectiveTitle, e.message ?: "Failed to download Threads video")
                return
            }
        }

        // Fallback: try yt-dlp directly on the Threads URL (supports future OTA yt-dlp updates)
        try {
            val existingFiles = snapshotFiles(downloadFolder)
            executeYoutubeDl(
                targetUrl = originalUrl,
                outputTemplate = "${downloadFolder.absolutePath}/%(title).80B.%(ext)s",
                format = format,
                isAudio = isAudio,
                useDesktopUserAgent = false,
                notificationTitle = effectiveTitle
            )
            handleDownloadSuccess(effectiveTitle, detectNewFile(downloadFolder, existingFiles), isAudio)
        } catch (e: Exception) {
            Log.e(TAG, "Threads download failed: ${e.message}", e)
            if (!hasRetried && tryUpdateEngine(effectiveTitle)) {
                downloadMedia(originalUrl, format, effectiveTitle, isAudio, preResolvedStreamUrl, hasRetried = true)
                return
            }
            handleDownloadError(
                effectiveTitle,
                "Could not extract video from Threads post (may be text/image-only or private)."
            )
        }
    }

    private fun downloadRedditMedia(
        originalUrl: String,
        format: String,
        title: String,
        isAudio: Boolean,
        preResolvedStreamUrl: String?,
        downloadFolder: File,
        hasRetried: Boolean
    ) {
        val canonicalUrl = RedditExtractor.resolveCanonicalUrl(originalUrl)
        val existingFiles = snapshotFiles(downloadFolder)

        // If ShareActivity already fell back to a direct Reddit stream URL, use it immediately
        if (!preResolvedStreamUrl.isNullOrBlank()) {
            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(title, "Reddit_Video")
            )
            val isAdaptive = preResolvedStreamUrl.contains(".m3u8", ignoreCase = true) ||
                preResolvedStreamUrl.contains(".mpd", ignoreCase = true)
            try {
                executeYoutubeDl(
                    targetUrl = preResolvedStreamUrl,
                    outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                    format = if (isAdaptive || isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = false,
                    notificationTitle = title
                )
                handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Direct Reddit stream download failed, retrying canonical URL: ${e.message}")
            }
        }

        // Primary path: let yt-dlp's RedditIE handle the canonical URL without Chrome UA override
        try {
            executeYoutubeDl(
                targetUrl = canonicalUrl,
                outputTemplate = "${downloadFolder.absolutePath}/%(title).80B.%(ext)s",
                format = format,
                isAudio = isAudio,
                useDesktopUserAgent = false,
                notificationTitle = title
            )
            handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
            return
        } catch (primaryEx: Exception) {
            Log.w(TAG, "yt-dlp Reddit primary extraction failed: ${primaryEx.message}")
        }

        // Secondary path: native Reddit JSON extractor -> direct v.redd.it HLS/DASH/MP4 via yt-dlp
        updateProgressNotification(title, 0, "Trying Reddit JSON fallback...")
        val extracted = RedditExtractor.extract(canonicalUrl)
        val fallbackStream = extracted?.bestStreamUrl
        if (extracted != null && !fallbackStream.isNullOrBlank()) {
            val effectiveTitle = resolveDisplayTitle(title, extracted.title, "Reddit Media")
            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(effectiveTitle, "Reddit_Video")
            )
            try {
                executeYoutubeDl(
                    targetUrl = fallbackStream,
                    outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                    format = if (extracted.isAdaptivePlaylist || isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = false,
                    notificationTitle = effectiveTitle
                )
                handleDownloadSuccess(effectiveTitle, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Reddit JSON fallback stream failed: ${fallbackEx.message}", fallbackEx)
                if (!isAudio && !extracted.isAdaptivePlaylist && fallbackStream.contains(".mp4", ignoreCase = true)) {
                    val destFile = File(downloadFolder, "$baseName.mp4")
                    if (HttpFetchUtils.downloadBinaryFile(fallbackStream, destFile) { pct ->
                            updateProgressNotification(effectiveTitle, pct, "$pct%")
                        }) {
                        handleDownloadSuccess(effectiveTitle, destFile, isAudio = false)
                        return
                    }
                }
            }
        }

        if (!hasRetried && tryUpdateEngine(title)) {
            downloadMedia(canonicalUrl, format, title, isAudio, directUrl = null, hasRetried = true)
            return
        }

        handleDownloadError(title, "Failed to extract Reddit media (post may be blocked, private, or image-only)")
    }

    private fun downloadLinkedInMedia(
        originalUrl: String,
        format: String,
        title: String,
        isAudio: Boolean,
        preResolvedStreamUrl: String?,
        downloadFolder: File,
        hasRetried: Boolean
    ) {
        val canonicalUrl = LinkedInExtractor.resolveCanonicalUrl(originalUrl)
        val existingFiles = snapshotFiles(downloadFolder)

        if (!preResolvedStreamUrl.isNullOrBlank()) {
            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(title, "LinkedIn_Video")
            )
            try {
                executeYoutubeDl(
                    targetUrl = preResolvedStreamUrl,
                    outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                    format = if (isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = true,
                    referer = "https://www.linkedin.com/",
                    notificationTitle = title
                )
                handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Direct LinkedIn stream download failed, retrying canonical URL: ${e.message}")
            }
        }

        // Primary path: yt-dlp LinkedIn extractor
        try {
            executeYoutubeDl(
                targetUrl = canonicalUrl,
                outputTemplate = "${downloadFolder.absolutePath}/%(title).80B.%(ext)s",
                format = format,
                isAudio = isAudio,
                useDesktopUserAgent = true,
                notificationTitle = title
            )
            handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
            return
        } catch (primaryEx: Exception) {
            Log.w(TAG, "yt-dlp LinkedIn primary extraction failed: ${primaryEx.message}")
        }

        // Secondary path: public HTML data-sources / og:video fallback
        updateProgressNotification(title, 0, "Trying LinkedIn HTML fallback...")
        val extracted = LinkedInExtractor.extract(canonicalUrl)
        if (extracted != null) {
            val effectiveTitle = resolveDisplayTitle(title, extracted.title, "LinkedIn Media")
            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(effectiveTitle, "LinkedIn_Video")
            )
            try {
                executeYoutubeDl(
                    targetUrl = extracted.videoUrl,
                    outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                    format = if (isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = true,
                    referer = "https://www.linkedin.com/",
                    notificationTitle = effectiveTitle
                )
                handleDownloadSuccess(effectiveTitle, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (fallbackEx: Exception) {
                Log.w(TAG, "YoutubeDL failed on LinkedIn fallback stream: ${fallbackEx.message}")
                if (!isAudio && !extracted.videoUrl.contains(".m3u8", ignoreCase = true)) {
                    val destFile = File(downloadFolder, "$baseName.mp4")
                    if (HttpFetchUtils.downloadBinaryFile(
                            fileUrl = extracted.videoUrl,
                            destinationFile = destFile,
                            headers = mapOf(
                                "User-Agent" to DESKTOP_USER_AGENT,
                                "Referer" to "https://www.linkedin.com/"
                            )
                        ) { pct -> updateProgressNotification(effectiveTitle, pct, "$pct%") }
                    ) {
                        handleDownloadSuccess(effectiveTitle, destFile, isAudio = false)
                        return
                    }
                }
            }
        }

        if (!hasRetried && tryUpdateEngine(title)) {
            downloadMedia(canonicalUrl, format, title, isAudio, directUrl = null, hasRetried = true)
            return
        }

        handleDownloadError(title, "Failed to extract LinkedIn video (post may require login or contain no video)")
    }

    private fun downloadPinterestMedia(
        originalUrl: String,
        format: String,
        title: String,
        isAudio: Boolean,
        preResolvedStreamUrl: String?,
        downloadFolder: File,
        hasRetried: Boolean
    ) {
        val canonicalUrl = PinterestExtractor.resolveCanonicalUrl(originalUrl)
        val existingFiles = snapshotFiles(downloadFolder)

        // If ShareActivity already resolved a direct pinimg stream or photo, use it immediately
        if (!preResolvedStreamUrl.isNullOrBlank()) {
            if (!isAudio && isImageUrl(preResolvedStreamUrl)) {
                if (downloadPinterestPhotos(listOf(preResolvedStreamUrl), title, downloadFolder)) {
                    return
                }
            }

            val baseName = resolveUniqueBaseName(
                downloadFolder,
                UrlExtractor.sanitizeFileName(title, "Pinterest_Video")
            )
            val isAdaptive = preResolvedStreamUrl.contains(".m3u8", ignoreCase = true) ||
                preResolvedStreamUrl.contains(".mpd", ignoreCase = true)
            try {
                executeYoutubeDl(
                    targetUrl = preResolvedStreamUrl,
                    outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                    format = if (isAdaptive || isAudio) format else "best",
                    isAudio = isAudio,
                    useDesktopUserAgent = true,
                    referer = "https://www.pinterest.com/",
                    notificationTitle = title
                )
                handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Direct Pinterest stream download failed, retrying canonical URL: ${e.message}")
            }
        }

        // Primary path: yt-dlp Pinterest extractor on the canonical pin URL
        try {
            executeYoutubeDl(
                targetUrl = canonicalUrl,
                outputTemplate = "${downloadFolder.absolutePath}/%(title).80B.%(ext)s",
                format = format,
                isAudio = isAudio,
                useDesktopUserAgent = true,
                notificationTitle = title
            )
            handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
            return
        } catch (primaryEx: Exception) {
            Log.w(TAG, "yt-dlp Pinterest primary extraction failed: ${primaryEx.message}")
        }

        // Secondary path: JSON-LD / OpenGraph HTML fallback -> direct pinimg stream or photos
        updateProgressNotification(title, 0, "Trying Pinterest HTML fallback...")
        val extracted = PinterestExtractor.extract(canonicalUrl)
        if (extracted != null) {
            val effectiveTitle = resolveDisplayTitle(title, extracted.title, "Pinterest Media")
            val fallbackVideoUrl = extracted.videoUrl

            if (fallbackVideoUrl.isNullOrBlank()) {
                if (!isAudio && downloadPinterestPhotos(extracted.imageUrls, effectiveTitle, downloadFolder)) {
                    return
                }
            } else {
                val baseName = resolveUniqueBaseName(
                    downloadFolder,
                    UrlExtractor.sanitizeFileName(effectiveTitle, "Pinterest_Video")
                )
                val isAdaptive = fallbackVideoUrl.contains(".m3u8", ignoreCase = true) ||
                    fallbackVideoUrl.contains(".mpd", ignoreCase = true)

                try {
                    executeYoutubeDl(
                        targetUrl = fallbackVideoUrl,
                        outputTemplate = "${downloadFolder.absolutePath}/$baseName.%(ext)s",
                        format = if (isAdaptive || isAudio) format else "best",
                        isAudio = isAudio,
                        useDesktopUserAgent = true,
                        referer = "https://www.pinterest.com/",
                        notificationTitle = effectiveTitle
                    )
                    handleDownloadSuccess(effectiveTitle, detectNewFile(downloadFolder, existingFiles), isAudio)
                    return
                } catch (fallbackEx: Exception) {
                    Log.w(TAG, "YoutubeDL failed on Pinterest fallback stream: ${fallbackEx.message}")
                    if (!isAudio && !isAdaptive && fallbackVideoUrl.contains(".mp4", ignoreCase = true)) {
                        val destFile = File(downloadFolder, "$baseName.mp4")
                        if (HttpFetchUtils.downloadBinaryFile(
                                fileUrl = fallbackVideoUrl,
                                destinationFile = destFile,
                                headers = mapOf(
                                    "User-Agent" to DESKTOP_USER_AGENT,
                                    "Referer" to "https://www.pinterest.com/"
                                )
                            ) { pct -> updateProgressNotification(effectiveTitle, pct, "$pct%") }
                        ) {
                            handleDownloadSuccess(effectiveTitle, destFile, isAudio = false)
                            return
                        }
                    }
                }
            }
        }

        if (!hasRetried && tryUpdateEngine(title)) {
            downloadMedia(canonicalUrl, format, title, isAudio, directUrl = null, hasRetried = true)
            return
        }

        handleDownloadError(title, "Failed to extract Pinterest media (pin may be private or removed)")
    }

    private fun isImageUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".jpg") ||
            path.endsWith(".jpeg") ||
            path.endsWith(".png") ||
            path.endsWith(".webp") ||
            path.endsWith(".gif")
    }

    private fun imageExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".png") -> "png"
            path.endsWith(".webp") -> "webp"
            path.endsWith(".gif") -> "gif"
            else -> "jpg"
        }
    }

    private fun downloadPinterestPhotos(
        photoUrls: List<String>,
        title: String,
        downloadFolder: File,
        referer: String? = "https://www.pinterest.com/"
    ): Boolean {
        val uniqueUrls = photoUrls.distinct().filter { isImageUrl(it) }
        if (uniqueUrls.isEmpty()) return false

        val baseName = UrlExtractor.sanitizeFileName(title, "Pinterest_Photo")
        val savedFiles = mutableListOf<File>()

        for ((index, photoUrl) in uniqueUrls.withIndex()) {
            val suffix = if (uniqueUrls.size > 1) "_${index + 1}" else ""
            val fileName = resolveUniqueBaseName(downloadFolder, "$baseName$suffix")
            val destFile = File(downloadFolder, "$fileName.${imageExtension(photoUrl)}")
            val statusPrefix = if (uniqueUrls.size > 1) {
                "Photo ${index + 1}/${uniqueUrls.size}"
            } else {
                "Downloading photo"
            }

            updateProgressNotification(title, 0, "$statusPrefix...")
            val headers = buildMap {
                put("User-Agent", DESKTOP_USER_AGENT)
                put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (!referer.isNullOrBlank()) {
                    put("Referer", referer)
                }
            }
            val success = HttpFetchUtils.downloadBinaryFile(
                fileUrl = photoUrl,
                destinationFile = destFile,
                headers = headers
            ) { pct ->
                updateProgressNotification(title, pct, "$statusPrefix: $pct%")
            }

            if (success) {
                savedFiles.add(destFile)
            } else {
                destFile.delete()
            }
        }

        if (savedFiles.isEmpty()) return false

        handlePhotoDownloadSuccess(title, savedFiles)
        return true
    }

    private fun handlePhotoDownloadSuccess(title: String, files: List<File>) {
        MediaScannerConnection.scanFile(
            applicationContext,
            files.map { it.absolutePath }.toTypedArray(),
            files.map { imageMimeType(it) }.toTypedArray()
        ) { path, uri ->
            Log.d(TAG, "MediaScanner registered: $path -> $uri")
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val completionId = (System.currentTimeMillis() % 100000).toInt() + 2000
        val completedNotification = NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Download Complete! ✅")
            .setContentText(
                if (files.size == 1) "🖼️ $title" else "🖼️ $title (${files.size} photos)"
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(completionId, completedNotification)
    }

    private fun imageMimeType(file: File): String {
        return when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "image/jpeg"
        }
    }

    private fun downloadStandardMedia(
        url: String,
        format: String,
        title: String,
        isAudio: Boolean,
        useDesktopUserAgent: Boolean,
        downloadFolder: File,
        hasRetried: Boolean
    ) {
        val existingFiles = snapshotFiles(downloadFolder)
        try {
            executeYoutubeDl(
                targetUrl = url,
                outputTemplate = "${downloadFolder.absolutePath}/%(title).80B.%(ext)s",
                format = format,
                isAudio = isAudio,
                useDesktopUserAgent = useDesktopUserAgent,
                notificationTitle = title
            )
            handleDownloadSuccess(title, detectNewFile(downloadFolder, existingFiles), isAudio)
        } catch (e: Exception) {
            Log.e(TAG, "Download failed: ${e.message}", e)
            if (!hasRetried && tryUpdateEngine(title)) {
                downloadMedia(url, format, title, isAudio, directUrl = null, hasRetried = true)
                return
            }
            handleDownloadError(title, e.message ?: "Failed to extract/download media")
        }
    }

    private fun executeYoutubeDl(
        targetUrl: String,
        outputTemplate: String,
        format: String,
        isAudio: Boolean,
        useDesktopUserAgent: Boolean,
        referer: String? = null,
        notificationTitle: String
    ) {
        var lastProgress = -1
        val request = YoutubeDLRequest(targetUrl).apply {
            addOption("-o", outputTemplate)
            addOption("--restrict-filenames")
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--no-check-certificates")
            addOption("--no-warnings")
            addOption("--no-update")
            addOption("--add-header", "Accept-Language: en-US,en;q=0.9")

            if (useDesktopUserAgent) {
                addOption("--user-agent", DESKTOP_USER_AGENT)
            }
            if (!referer.isNullOrBlank()) {
                addOption("--referer", referer)
            }

            if (isAudio) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", if (format == "best") "best" else "$format/best")
                addOption("--merge-output-format", "mp4")
            }
        }

        YoutubeDL.getInstance().execute(request) { progress, etaInSeconds, _ ->
            val currentProgress = progress.toInt()
            if (currentProgress != lastProgress && currentProgress in 0..100) {
                lastProgress = currentProgress
                val etaText = if (etaInSeconds > 0) " (ETA: ${etaInSeconds}s)" else ""
                updateProgressNotification(notificationTitle, currentProgress, "$currentProgress%$etaText")
            }
        }
    }

    private fun tryUpdateEngine(title: String): Boolean {
        return try {
            Log.i(TAG, "Extraction failed, auto-updating YoutubeDL engine and retrying...")
            updateProgressNotification(title, 0, "Updating engine rules...")
            YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
            true
        } catch (updateEx: Exception) {
            Log.e(TAG, "Auto-update retry failed: ${updateEx.message}")
            false
        }
    }

    private fun updateProgressNotification(title: String, progress: Int, statusText: String) {
        val updated = buildProgressNotification(title, progress, statusText)
        notificationManager.notify(PROGRESS_NOTIFICATION_ID, updated.build())
    }

    private fun snapshotFiles(folder: File): Set<String> {
        return folder.listFiles()?.map { it.absolutePath }?.toSet() ?: emptySet()
    }

    private fun detectNewFile(folder: File, existingFiles: Set<String>): File? {
        val newFiles = folder.listFiles()?.filter {
            it.absolutePath !in existingFiles && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
        } ?: emptyList()
        return newFiles.firstOrNull() ?: folder.listFiles()?.maxByOrNull { it.lastModified() }
    }

    private fun resolveUniqueBaseName(folder: File, desiredBase: String): String {
        val existingNames = folder.listFiles()?.map { it.nameWithoutExtension }?.toSet() ?: emptySet()
        if (desiredBase !in existingNames) return desiredBase
        return "${desiredBase}_${System.currentTimeMillis() % 100000}"
    }

    private fun resolveDisplayTitle(providedTitle: String, extractedTitle: String?, genericDefault: String): String {
        val isGeneric = providedTitle.isBlank() ||
            providedTitle == genericDefault ||
            providedTitle == "Media" ||
            providedTitle.endsWith(" Media")
        return if (isGeneric && !extractedTitle.isNullOrBlank()) extractedTitle else providedTitle
    }

    private fun handleDownloadSuccess(title: String, file: File?, isAudio: Boolean) {
        // Register file with Android MediaStore so it immediately appears in Gallery & Music players
        file?.let { target ->
            val extension = target.extension.lowercase()
            val mimeType = when {
                isAudio || extension == "mp3" -> "audio/mpeg"
                extension == "jpg" || extension == "jpeg" -> "image/jpeg"
                extension == "png" -> "image/png"
                extension == "webp" -> "image/webp"
                extension == "gif" -> "image/gif"
                else -> "video/mp4"
            }
            MediaScannerConnection.scanFile(
                applicationContext,
                arrayOf(target.absolutePath),
                arrayOf(mimeType)
            ) { path, uri ->
                Log.d(TAG, "MediaScanner registered: $path -> $uri")
            }
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Completion notification with distinct ID so it NEVER disappears when service stops
        val completionId = (System.currentTimeMillis() % 100000).toInt() + 2000
        val isImageFile = file?.extension?.lowercase()?.let {
            it in setOf("jpg", "jpeg", "png", "webp", "gif")
        } ?: false
        val completedNotification = NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Download Complete! ✅")
            .setContentText(
                when {
                    isAudio -> "🎵 $title (Saved as MP3)"
                    isImageFile -> "🖼️ $title"
                    else -> "🎬 $title"
                }
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(completionId, completedNotification)
    }

    private fun handleDownloadError(title: String, errorMsg: String) {
        val errorId = (System.currentTimeMillis() % 100000).toInt() + 3000
        val errorNotification = NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Download Failed ❌")
            .setContentText("$title: $errorMsg")
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(errorId, errorNotification)
    }

    private fun buildProgressNotification(
        title: String,
        progress: Int,
        statusText: String
    ): NotificationCompat.Builder {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Downloading: $title")
            .setContentText(statusText)
            .setProgress(100, progress, progress <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
