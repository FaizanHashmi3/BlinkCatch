package com.blinkcatch.app.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.blinkcatch.app.BlinkCatchApp
import com.blinkcatch.app.MainActivity
import com.blinkcatch.app.R
import com.blinkcatch.app.utils.DownloadErrors
import com.blinkcatch.app.utils.DownloadFileManager
import com.blinkcatch.app.utils.DownloadHistory
import com.blinkcatch.app.utils.HistoryEntry
import com.blinkcatch.app.utils.HistoryStatus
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Foreground service that downloads one job at a time (queued in order). Every job works inside
 * its own hidden temp folder, so the finished file is identified exactly and moved into
 * Downloads/LANV AI only once it's complete.
 */
class DownloadService : Service() {

    companion object {
        const val ACTION_DOWNLOAD = "com.blinkcatch.app.action.DOWNLOAD"
        const val ACTION_CANCEL = "com.blinkcatch.app.action.CANCEL"

        const val EXTRA_JOB_ID = "extra_job_id"
        const val EXTRA_URL = "extra_video_url"
        const val EXTRA_FORMAT = "extra_video_format"
        const val EXTRA_TITLE = "extra_video_title"
        const val EXTRA_IS_AUDIO = "extra_is_audio"
        const val EXTRA_DIRECT_URL = "extra_direct_url"

        const val PHOTO_FORMAT = "photo"

        private const val PROGRESS_NOTIFICATION_ID = 1001
        private const val TAG = "DownloadService"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val TEMP_DIR = ".lanv_tmp"

        /** Queues a download and returns its job id (used by the UI to follow progress). */
        fun startDownload(
            context: Context,
            url: String,
            formatSpec: String,
            title: String? = null,
            isAudio: Boolean = false,
            directUrl: String? = null,
            sourceUrl: String = url
        ): String {
            val jobId = UUID.randomUUID().toString()
            val safeTitle = title?.takeIf { it.isNotBlank() } ?: "Media"
            DownloadTracker.queued(jobId, safeTitle)
            DownloadHistory.add(
                HistoryEntry(
                    id = jobId,
                    sourceUrl = sourceUrl,
                    title = safeTitle,
                    platform = UrlExtractor.getPlatformName(sourceUrl),
                    formatSpec = formatSpec,
                    isAudio = isAudio,
                    status = HistoryStatus.ACTIVE
                )
            )
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_DOWNLOAD
                putExtra(EXTRA_JOB_ID, jobId)
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_FORMAT, formatSpec)
                putExtra(EXTRA_TITLE, safeTitle)
                putExtra(EXTRA_IS_AUDIO, isAudio)
                if (!directUrl.isNullOrBlank()) putExtra(EXTRA_DIRECT_URL, directUrl)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                val message = "Couldn't start the download. Open LANV AI and try again."
                DownloadTracker.failed(jobId, safeTitle, message)
                DownloadHistory.update(jobId) { it.copy(status = HistoryStatus.FAILED, error = message) }
                throw e
            }
            return jobId
        }

        fun cancel(context: Context, jobId: String) {
            val title = DownloadTracker.get(jobId)?.title ?: "Media"
            DownloadTracker.cancelled(jobId, title)
            YoutubeDL.getInstance().destroyProcessById(jobId)
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            }
            runCatching { context.startService(intent) }
        }
    }

    private class Job(
        val id: String,
        val url: String,
        val format: String,
        var title: String,
        val isAudio: Boolean,
        val directUrl: String?
    ) {
        val isPhoto: Boolean get() = format == PHOTO_FORMAT
        lateinit var workDir: File
        var lastError: String? = null
    }

    private class CancelledException : RuntimeException("cancelled")

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Mutex()
    private lateinit var notificationManager: NotificationManager

    // Only touched on the main thread (onStartCommand + finishJob), so no extra locking needed.
    private var pendingJobs = 0
    private var lastStartId = 0

    @Volatile
    private var currentJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId

        if (intent?.action == ACTION_CANCEL) {
            val jobId = intent.getStringExtra(EXTRA_JOB_ID)
            if (jobId != null) {
                DownloadTracker.cancelled(jobId, DownloadTracker.get(jobId)?.title ?: "Media")
                YoutubeDL.getInstance().destroyProcessById(jobId)
            }
            if (pendingJobs == 0) stopSelf(startId)
            return START_NOT_STICKY
        }

        val url = intent?.getStringExtra(EXTRA_URL)
        val jobId = intent?.getStringExtra(EXTRA_JOB_ID) ?: UUID.randomUUID().toString()
        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "Media"

        // A foreground service must call startForeground promptly, even for a bad request.
        startInForeground(buildProgressNotification(jobId, title, -1, "Waiting to start…"))

        if (url.isNullOrBlank()) {
            DownloadTracker.failed(jobId, title, "No link was provided.")
            if (pendingJobs == 0) stopEverything()
            return START_NOT_STICKY
        }

        val job = Job(
            id = jobId,
            url = url,
            format = intent.getStringExtra(EXTRA_FORMAT) ?: "best",
            title = title,
            isAudio = intent.getBooleanExtra(EXTRA_IS_AUDIO, false),
            directUrl = intent.getStringExtra(EXTRA_DIRECT_URL)
        )
        if (DownloadTracker.get(jobId) == null) DownloadTracker.queued(jobId, title)
        pendingJobs++

        serviceScope.launch {
            try {
                queue.withLock {
                    if (DownloadTracker.isCancelled(job.id)) {
                        DownloadHistory.update(job.id) { it.copy(status = HistoryStatus.CANCELLED) }
                    } else {
                        runJob(job)
                    }
                }
            } finally {
                withContext(Dispatchers.Main) { finishJob() }
            }
        }
        return START_NOT_STICKY
    }

    private fun finishJob() {
        pendingJobs--
        if (pendingJobs <= 0) {
            pendingJobs = 0
            stopEverything()
        }
    }

    private fun stopEverything() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    private fun startInForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PROGRESS_NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(PROGRESS_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed: ${e.message}", e)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Job lifecycle
    // ---------------------------------------------------------------------------------------

    private suspend fun runJob(job: Job) {
        currentJob = job
        progress(job, -1, "Preparing download…")

        val outputFolder = DownloadFileManager.downloadFolder
        val tempRoot = File(outputFolder, TEMP_DIR)
        job.workDir = File(tempRoot, job.id)

        try {
            if (!job.workDir.mkdirs() && !job.workDir.isDirectory) {
                throw IllegalStateException("permission denied: cannot create ${job.workDir}")
            }
            File(tempRoot, ".nomedia").takeIf { !it.exists() }?.let { runCatching { it.createNewFile() } }

            if (!BlinkCatchApp.ensureInitialized(applicationContext)) {
                throw IllegalStateException("The download engine failed to start. Restart LANV AI and try again.")
            }

            var files = attempt(job)
            if (files.isEmpty() && !DownloadTracker.isCancelled(job.id) && !job.isPhoto) {
                progress(job, -1, "Updating download engine…")
                if (EngineLock.updateAfterFailure(applicationContext)) {
                    progress(job, -1, "Retrying…")
                    files = attempt(job)
                }
            }

            if (DownloadTracker.isCancelled(job.id)) throw CancelledException()
            if (files.isEmpty()) {
                throw IllegalStateException(job.lastError ?: "Failed to extract media")
            }

            val saved = files.mapNotNull { moveToDownloads(it, outputFolder, job) }
            if (saved.isEmpty()) throw IllegalStateException("permission denied: could not save the file")

            scanFiles(saved)
            // Generic placeholders ("YouTube Media") give way to the real file name.
            if (isGenericTitle(job.title)) {
                job.title = saved.first().nameWithoutExtension.replace('_', ' ').take(120)
            }
            DownloadTracker.done(job.id, job.title, saved.map { it.absolutePath })
            DownloadHistory.update(job.id) {
                it.copy(status = HistoryStatus.DONE, title = job.title, filePaths = saved.map { f -> f.absolutePath }, error = null)
            }
            notifyComplete(job, saved)
        } catch (e: CancelledException) {
            markCancelled(job)
        } catch (e: YoutubeDL.CanceledException) {
            markCancelled(job)
        } catch (e: Exception) {
            if (DownloadTracker.isCancelled(job.id)) {
                markCancelled(job)
            } else {
                Log.e(TAG, "Job ${job.id} failed: ${e.message}", e)
                val message = DownloadErrors.friendly(e.message ?: job.lastError, UrlExtractor.getPlatformName(job.url))
                DownloadTracker.failed(job.id, job.title, message)
                DownloadHistory.update(job.id) { it.copy(status = HistoryStatus.FAILED, title = job.title, error = message) }
                notifyFailed(job, message)
            }
        } finally {
            currentJob = null
            job.workDir.deleteRecursively()
        }
    }

    private fun markCancelled(job: Job) {
        DownloadTracker.cancelled(job.id, job.title)
        DownloadHistory.update(job.id) { it.copy(status = HistoryStatus.CANCELLED, title = job.title) }
    }

    /** Runs the platform-specific strategies; returns finished files in the job's work folder. */
    private fun attempt(job: Job): List<File> {
        job.workDir.listFiles()?.forEach { it.deleteRecursively() }
        val url = job.url

        if (job.isPhoto && !UrlExtractor.isPinterestUrl(url) && isImageUrl(url)) {
            return downloadPhotos(job, listOf(url), referer = null)
        }

        return when {
            UrlExtractor.isThreadsUrl(url) -> threads(job)
            UrlExtractor.isRedditUrl(url) -> reddit(job)
            UrlExtractor.isLinkedInUrl(url) -> linkedIn(job)
            UrlExtractor.isPinterestUrl(url) -> pinterest(job)
            else -> ytdl(job, url)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Platform strategies (each returns as soon as one path produces a file)
    // ---------------------------------------------------------------------------------------

    private fun threads(job: Job): List<File> {
        val referer = "https://www.threads.com/"
        val stream = job.directUrl ?: run {
            progress(job, -1, "Reading the Threads post…")
            ThreadsExtractor.extract(job.url)?.also { adoptTitle(job, it.title) }?.videoUrl
        }
        if (!stream.isNullOrBlank()) {
            ytdl(job, stream, referer = referer, browserUa = true, directStream = true).ifNotEmpty { return it }
            if (!job.isAudio) httpVideo(job, stream, referer).ifNotEmpty { return it }
        }
        return ytdl(job, job.url)
    }

    private fun reddit(job: Job): List<File> {
        val canonical = RedditExtractor.resolveCanonicalUrl(job.url)
        job.directUrl?.let { direct ->
            ytdl(job, direct, directStream = !isAdaptive(direct)).ifNotEmpty { return it }
        }
        ytdl(job, canonical).ifNotEmpty { return it }

        progress(job, -1, "Trying another way…")
        val extracted = RedditExtractor.extract(canonical) ?: return emptyList()
        adoptTitle(job, extracted.title)
        val stream = extracted.bestStreamUrl ?: return emptyList()
        ytdl(job, stream, directStream = !extracted.isAdaptivePlaylist).ifNotEmpty { return it }
        if (!job.isAudio && !extracted.isAdaptivePlaylist) {
            return httpVideo(job, stream, referer = null)
        }
        return emptyList()
    }

    private fun linkedIn(job: Job): List<File> {
        val referer = "https://www.linkedin.com/"
        val canonical = LinkedInExtractor.resolveCanonicalUrl(job.url)
        job.directUrl?.let { direct ->
            ytdl(job, direct, referer = referer, browserUa = true, directStream = true).ifNotEmpty { return it }
        }
        ytdl(job, canonical).ifNotEmpty { return it }

        progress(job, -1, "Trying another way…")
        val extracted = LinkedInExtractor.extract(canonical) ?: return emptyList()
        adoptTitle(job, extracted.title)
        ytdl(job, extracted.videoUrl, referer = referer, browserUa = true, directStream = true).ifNotEmpty { return it }
        if (!job.isAudio && !isAdaptive(extracted.videoUrl)) {
            return httpVideo(job, extracted.videoUrl, referer)
        }
        return emptyList()
    }

    private fun pinterest(job: Job): List<File> {
        val referer = "https://www.pinterest.com/"
        val canonical = PinterestExtractor.resolveCanonicalUrl(job.url)

        job.directUrl?.let { direct ->
            if (!job.isAudio && isImageUrl(direct)) {
                downloadPhotos(job, listOf(direct), referer).ifNotEmpty { return it }
            } else if (!job.isPhoto) {
                ytdl(job, direct, referer = referer, browserUa = true, directStream = !isAdaptive(direct))
                    .ifNotEmpty { return it }
            }
        }

        if (!job.isPhoto) {
            ytdl(job, canonical).ifNotEmpty { return it }
        }

        progress(job, -1, "Reading the pin…")
        val pin = PinterestExtractor.extract(canonical) ?: return emptyList()
        adoptTitle(job, pin.title)
        val video = pin.videoUrl
        if (video.isNullOrBlank() || job.isPhoto) {
            if (job.isAudio) {
                job.lastError = "There's no video in this pin to extract audio from."
                return emptyList()
            }
            if (pin.imageUrls.isEmpty()) {
                job.lastError = "There's no photo in this pin. If it's a video, choose a video quality."
                return emptyList()
            }
            return downloadPhotos(job, pin.imageUrls, referer)
        }

        ytdl(job, video, referer = referer, browserUa = true, directStream = !isAdaptive(video)).ifNotEmpty { return it }
        if (!job.isAudio && !isAdaptive(video)) {
            return httpVideo(job, video, referer)
        }
        return emptyList()
    }

    // ---------------------------------------------------------------------------------------
    // Engines
    // ---------------------------------------------------------------------------------------

    /**
     * Downloads [targetUrl] with yt-dlp into the job folder. [directStream] means the URL is
     * already a single media file, so format filters are skipped.
     */
    private fun ytdl(
        job: Job,
        targetUrl: String,
        referer: String? = null,
        browserUa: Boolean = false,
        directStream: Boolean = false
    ): List<File> {
        if (DownloadTracker.isCancelled(job.id)) return emptyList()
        var lastProgress = Int.MIN_VALUE

        // A direct CDN stream's "title" is just a hash, so name those files after the post instead.
        val nameTemplate = if (directStream) {
            UrlExtractor.sanitizeFileName(job.title, "LANVAI_Video").replace("%", "%%")
        } else {
            "%(title).70B"
        }
        val request = YoutubeDLRequest(targetUrl).apply {
            addOption("-o", "${job.workDir.absolutePath}/$nameTemplate.%(ext)s")
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--no-part")
            addOption("--no-check-certificates")
            addOption("--no-warnings")
            addOption("--no-update")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            addOption("--socket-timeout", "30")
            addOption("--concurrent-fragments", "4")
            addOption("--add-header", "Accept-Language: en-US,en;q=0.9")
            if (browserUa) addOption("--user-agent", DESKTOP_USER_AGENT)
            if (!referer.isNullOrBlank()) addOption("--referer", referer)

            if (job.isAudio) {
                addOption("-f", "bestaudio/best")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                val format = if (directStream || job.isPhoto || job.format == "best") "best" else "${job.format}/best"
                addOption("-f", format)
                // Prefer H.264 + AAC so files play in every gallery app and older phones.
                addOption("-S", "res,vcodec:h264,acodec:m4a")
                addOption("--merge-output-format", "mp4")
            }
        }

        return try {
            EngineLock.useEngine {
                YoutubeDL.getInstance().execute(request, job.id) { pct, eta, _ ->
                    val value = pct.toInt()
                    if (value != lastProgress && value in 0..100) {
                        lastProgress = value
                        val etaText = if (eta > 0) " · ${formatEta(eta)} left" else ""
                        progress(job, value, "$value%$etaText")
                    }
                }
            }
            if (job.isAudio) progress(job, -1, "Converting to MP3…")
            finishedFiles(job.workDir)
        } catch (e: YoutubeDL.CanceledException) {
            throw CancelledException()
        } catch (e: Exception) {
            if (DownloadTracker.isCancelled(job.id)) throw CancelledException()
            Log.w(TAG, "yt-dlp failed for $targetUrl: ${e.message}")
            job.lastError = e.message
            job.workDir.listFiles()?.forEach { it.deleteRecursively() }
            emptyList()
        }
    }

    private fun httpVideo(job: Job, streamUrl: String, referer: String?): List<File> {
        val dest = File(job.workDir, UrlExtractor.sanitizeFileName(job.title, "LANVAI_Video") + ".mp4")
        val ok = HttpFetchUtils.downloadBinaryFile(
            fileUrl = streamUrl,
            destinationFile = dest,
            headers = buildMap {
                put("User-Agent", DESKTOP_USER_AGENT)
                if (referer != null) put("Referer", referer)
            },
            isCancelled = { DownloadTracker.isCancelled(job.id) }
        ) { pct -> progress(job, pct, "$pct%") }
        if (DownloadTracker.isCancelled(job.id)) throw CancelledException()
        return if (ok) listOf(dest) else emptyList()
    }

    private fun downloadPhotos(job: Job, urls: List<String>, referer: String?): List<File> {
        val photos = urls.distinct().filter { isImageUrl(it) }
        if (photos.isEmpty()) return emptyList()
        val base = UrlExtractor.sanitizeFileName(job.title, "LANVAI_Photo")
        val saved = mutableListOf<File>()

        photos.forEachIndexed { index, photoUrl ->
            val suffix = if (photos.size > 1) "_${index + 1}" else ""
            val dest = File(job.workDir, "$base$suffix.${imageExtension(photoUrl)}")
            val label = if (photos.size > 1) "Photo ${index + 1} of ${photos.size}" else "Photo"
            progress(job, -1, "$label…")
            val ok = HttpFetchUtils.downloadBinaryFile(
                fileUrl = photoUrl,
                destinationFile = dest,
                headers = buildMap {
                    put("User-Agent", DESKTOP_USER_AGENT)
                    put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    if (!referer.isNullOrBlank()) put("Referer", referer)
                },
                isCancelled = { DownloadTracker.isCancelled(job.id) }
            ) { pct -> progress(job, pct, "$label · $pct%") }
            if (DownloadTracker.isCancelled(job.id)) throw CancelledException()
            if (ok) saved += dest
        }
        if (saved.isEmpty()) job.lastError = "Could not download the photo. It may be private or removed."
        return saved
    }

    // ---------------------------------------------------------------------------------------
    // Files
    // ---------------------------------------------------------------------------------------

    private fun finishedFiles(dir: File): List<File> {
        val files = dir.listFiles()?.filter { file ->
            file.isFile && file.length() > 0 &&
                !file.name.endsWith(".part") && !file.name.endsWith(".ytdl") &&
                !file.name.contains(".temp.") && !file.name.endsWith(".tmp")
        }.orEmpty()
        // yt-dlp merges video+audio and deletes the pieces; if anything extra remains keep the main file.
        return files.maxByOrNull { it.length() }?.let { listOf(it) } ?: emptyList()
    }

    private fun moveToDownloads(source: File, folder: File, job: Job): File? {
        val extension = source.extension.lowercase().ifBlank { if (job.isAudio) "mp3" else "mp4" }
        val fallback = when {
            job.isAudio -> "LANVAI_Audio"
            isImageExtension(extension) -> "LANVAI_Photo"
            else -> "LANVAI_Video"
        }
        // yt-dlp names files after the real media title, which beats our generic placeholders.
        val base = UrlExtractor.sanitizeFileName(source.nameWithoutExtension, fallback)
        var target = File(folder, "$base.$extension")
        var counter = 2
        while (target.exists()) {
            target = File(folder, "${base}_$counter.$extension")
            counter++
        }
        if (source.renameTo(target)) return target
        return try {
            source.copyTo(target, overwrite = false)
            source.delete()
            target
        } catch (e: Exception) {
            Log.e(TAG, "Could not move ${source.name}: ${e.message}")
            target.delete()
            null
        }
    }

    private fun scanFiles(files: List<File>) {
        MediaScannerConnection.scanFile(
            applicationContext,
            files.map { it.absolutePath }.toTypedArray(),
            files.map { DownloadFileManager.mimeTypeFor(it) }.toTypedArray(),
            null
        )
    }

    private fun adoptTitle(job: Job, extracted: String?) {
        if (isGenericTitle(job.title) && !extracted.isNullOrBlank()) {
            job.title = extracted.take(120)
        }
    }

    private fun isGenericTitle(title: String): Boolean =
        title.isBlank() || title == "Media" || title.endsWith(" Media") || title.startsWith("Media (") ||
            title.endsWith(" video", ignoreCase = true) ||
            title == "Image" || title.startsWith("Pinterest Photo") || title == "Pinterest Pin"

    private fun isAdaptive(url: String): Boolean =
        url.contains(".m3u8", ignoreCase = true) || url.contains(".mpd", ignoreCase = true)

    private fun isImageUrl(url: String): Boolean =
        isImageExtension(url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase())

    private fun isImageExtension(ext: String): Boolean = ext in setOf("jpg", "jpeg", "png", "webp", "gif")

    private fun imageExtension(url: String): String {
        val ext = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
        return if (ext == "jpeg") "jpg" else ext.takeIf { isImageExtension(it) } ?: "jpg"
    }

    private fun formatEta(seconds: Long): String =
        if (seconds >= 60) "${seconds / 60}m ${seconds % 60}s" else "${seconds}s"

    private inline fun List<File>.ifNotEmpty(block: (List<File>) -> Unit) {
        if (isNotEmpty()) block(this)
    }

    // ---------------------------------------------------------------------------------------
    // Notifications
    // ---------------------------------------------------------------------------------------

    private var lastNotifiedAt = 0L

    private fun progress(job: Job, percent: Int, text: String) {
        if (DownloadTracker.isCancelled(job.id)) return
        DownloadTracker.running(job.id, job.title, percent, text)
        // Throttle notification updates; Android drops apps that post too often.
        val now = System.currentTimeMillis()
        if (now - lastNotifiedAt < 400 && percent in 1..99) return
        lastNotifiedAt = now
        runCatching {
            notificationManager.notify(PROGRESS_NOTIFICATION_ID, buildProgressNotification(job.id, job.title, percent, text))
        }
    }

    private fun buildProgressNotification(jobId: String, title: String, percent: Int, text: String): Notification {
        val queued = (DownloadTracker.activeCount() - 1).coerceAtLeast(0)
        val cancelIntent = PendingIntent.getService(
            this,
            jobId.hashCode(),
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_JOB_ID, jobId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(if (queued > 0) "$queued more in queue" else null)
            .setProgress(100, percent.coerceIn(0, 100), percent !in 0..100)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
            .addAction(0, getString(R.string.cancel), cancelIntent)
            .build()
    }

    private fun notifyComplete(job: Job, files: List<File>) {
        val first = files.first()
        val text = when {
            files.size > 1 -> "${files.size} photos saved to Downloads/LANV AI"
            job.isAudio -> "MP3 saved to Downloads/LANV AI"
            isImageExtension(first.extension.lowercase()) -> "Photo saved to Downloads/LANV AI"
            else -> "Video saved to Downloads/LANV AI"
        }
        val openIntent = DownloadFileManager.viewIntent(this, first)?.let {
            PendingIntent.getActivity(this, job.id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        } ?: openAppIntent()

        val notification = NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Download complete")
            .setContentText(job.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${job.title}\n$text"))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { notificationManager.notify(job.id.hashCode(), notification) }
    }

    private fun notifyFailed(job: Job, message: String) {
        val notification = NotificationCompat.Builder(this, BlinkCatchApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Download failed")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${job.title}\n$message"))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { notificationManager.notify(job.id.hashCode(), notification) }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    override fun onDestroy() {
        currentJob?.let { YoutubeDL.getInstance().destroyProcessById(it.id) }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
