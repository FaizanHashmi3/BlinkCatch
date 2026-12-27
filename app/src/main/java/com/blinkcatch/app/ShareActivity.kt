package com.blinkcatch.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.blinkcatch.app.model.VideoFormatItem
import com.blinkcatch.app.model.VideoMetadata
import com.blinkcatch.app.service.DownloadService
import com.blinkcatch.app.service.EngineLock
import com.blinkcatch.app.ui.components.QuickDownloadSheet
import com.blinkcatch.app.ui.theme.LanvAITheme
import com.blinkcatch.app.utils.ChatLinkInspector
import com.blinkcatch.app.utils.HttpFetchUtils
import com.blinkcatch.app.utils.LinkCheck
import com.blinkcatch.app.utils.LinkedInExtractor
import com.blinkcatch.app.utils.OpenGraphParser
import com.blinkcatch.app.utils.PinterestExtractor
import com.blinkcatch.app.utils.RedditExtractor
import com.blinkcatch.app.utils.StorageAccess
import com.blinkcatch.app.utils.ThreadsExtractor
import com.blinkcatch.app.utils.UrlExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Transparent bottom sheet shown when a link is shared to Lanv AI from another app. */
class ShareActivity : ComponentActivity() {

    private class Preview(
        val metadata: VideoMetadata?,
        val downloadUrl: String,
        val directUrl: String?,
        val isPhoto: Boolean
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        val check = sharedText?.let { ChatLinkInspector.inspect(it) }

        val target = when (check) {
            is LinkCheck.Valid -> check
            is LinkCheck.Blocked -> {
                Toast.makeText(this, check.message, Toast.LENGTH_LONG).show()
                finish()
                return
            }
            else -> {
                Toast.makeText(this, "No downloadable link found in what you shared", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
        }

        val targetUrl = target.cleanUrl
        val platform = target.platform

        setContent {
            LanvAITheme {
                var isLoading by remember { mutableStateOf(true) }
                var preview by remember { mutableStateOf<Preview?>(null) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var pendingFormat by remember { mutableStateOf<VideoFormatItem?>(null) }

                fun startDownload(format: VideoFormatItem) {
                    val current = preview
                    val isPhoto = format.id == "photo"
                    val title = current?.metadata?.title
                        ?: if (isPhoto) "$platform Photo" else "$platform Media"
                    try {
                        DownloadService.startDownload(
                            context = this@ShareActivity,
                            url = current?.downloadUrl ?: targetUrl,
                            formatSpec = format.formatSpec,
                            title = title,
                            isAudio = format.isAudioOnly,
                            directUrl = current?.directUrl?.takeIf { isPhoto == current.isPhoto }
                        )
                        val what = when {
                            format.isAudioOnly -> "MP3"
                            isPhoto -> "photo"
                            else -> "video"
                        }
                        Toast.makeText(this@ShareActivity, "Downloading $what… Open Lanv AI to follow progress", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(this@ShareActivity, "Couldn't start the download. Please try again.", Toast.LENGTH_LONG).show()
                    }
                    finish()
                }

                val storagePermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    val format = pendingFormat
                    pendingFormat = null
                    if (granted && format != null) {
                        startDownload(format)
                    } else {
                        Toast.makeText(this@ShareActivity, "Storage access is needed to save to Downloads", Toast.LENGTH_LONG).show()
                    }
                }

                val notificationPermission = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this@ShareActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                LaunchedEffect(targetUrl) {
                    val result = withTimeoutOrNull(PREVIEW_TIMEOUT_MS) {
                        runCatching { loadPreview(targetUrl, platform, target.isDirectImage) }.getOrNull()
                    }
                    if (result?.metadata != null) {
                        preview = result
                    } else {
                        preview = result
                        errorMessage = "Couldn't load a preview — the post may be private. You can still try downloading it."
                    }
                    isLoading = false
                }

                QuickDownloadSheet(
                    platform = platform,
                    isLoading = isLoading,
                    metadata = preview?.metadata,
                    errorMessage = errorMessage,
                    photoMode = preview?.isPhoto == true || target.isDirectImage,
                    onDismiss = { finish() },
                    onDownloadSelected = { format ->
                        if (StorageAccess.needsPermission(this@ShareActivity)) {
                            pendingFormat = format
                            storagePermission.launch(StorageAccess.PERMISSION)
                        } else {
                            startDownload(format)
                        }
                    }
                )
            }
        }
    }

    private suspend fun loadPreview(url: String, platform: String, isDirectImage: Boolean): Preview =
        withContext(Dispatchers.IO) {
            if (isDirectImage) {
                return@withContext Preview(
                    VideoMetadata("Image", UrlExtractor.extractHost(url), "", url, url),
                    url, url, isPhoto = true
                )
            }
            when {
                UrlExtractor.isThreadsUrl(url) -> {
                    val media = ThreadsExtractor.extract(url)
                    if (media != null) {
                        Preview(VideoMetadata(media.title, media.uploader, "", media.thumbnailUrl, url), url, media.videoUrl, false)
                    } else {
                        Preview(ytdlOrWebPreview(url, platform), url, null, false)
                    }
                }
                UrlExtractor.isRedditUrl(url) -> {
                    val canonical = RedditExtractor.resolveCanonicalUrl(url)
                    val meta = ytdlPreview(canonical, platform)
                    if (meta != null) {
                        Preview(meta, canonical, null, false)
                    } else {
                        val media = RedditExtractor.extract(canonical)
                        Preview(
                            media?.let { VideoMetadata(it.title, it.uploader, durationText(it.durationSeconds.toLong()), it.thumbnailUrl, canonical) }
                                ?: webPreview(canonical, platform),
                            canonical, media?.bestStreamUrl, false
                        )
                    }
                }
                UrlExtractor.isLinkedInUrl(url) -> {
                    val canonical = LinkedInExtractor.resolveCanonicalUrl(url)
                    val meta = ytdlPreview(canonical, platform)
                    if (meta != null) {
                        Preview(meta, canonical, null, false)
                    } else {
                        val media = LinkedInExtractor.extract(canonical)
                        Preview(
                            media?.let { VideoMetadata(it.title, it.uploader, "", it.thumbnailUrl, canonical) }
                                ?: webPreview(canonical, platform),
                            canonical, media?.videoUrl, false
                        )
                    }
                }
                UrlExtractor.isPinterestUrl(url) -> {
                    val canonical = PinterestExtractor.resolveCanonicalUrl(url)
                    val pin = PinterestExtractor.extract(canonical)
                    if (pin != null) {
                        Preview(
                            VideoMetadata(pin.title, pin.uploader, "", pin.thumbnailUrl, canonical),
                            canonical,
                            if (pin.isPhoto && pin.imageUrls.size > 1) null else pin.primaryUrl,
                            pin.isPhoto
                        )
                    } else {
                        Preview(ytdlOrWebPreview(canonical, platform), canonical, null, false)
                    }
                }
                else -> Preview(ytdlOrWebPreview(url, platform), url, null, false)
            }
        }

    private suspend fun ytdlOrWebPreview(url: String, platform: String): VideoMetadata? =
        ytdlPreview(url, platform) ?: webPreview(url, platform)

    private suspend fun ytdlPreview(url: String, platform: String): VideoMetadata? {
        if (!BlinkCatchApp.ensureInitialized(applicationContext)) return null
        return withTimeoutOrNull(YTDL_TIMEOUT_MS) {
            runCatching {
                runInterruptible(Dispatchers.IO) {
                    val request = YoutubeDLRequest(url).apply {
                        addOption("--no-playlist")
                        addOption("--no-check-certificates")
                        addOption("--no-warnings")
                        addOption("--no-update")
                        addOption("--socket-timeout", "15")
                    }
                    val info = EngineLock.useEngine { YoutubeDL.getInstance().getInfo(request) }
                    VideoMetadata(
                        title = info.title?.takeIf { it.isNotBlank() } ?: "$platform video",
                        uploader = info.uploader ?: platform,
                        durationText = durationText(info.duration.toLong()),
                        thumbnailUrl = info.thumbnail,
                        webUrl = url
                    )
                }
            }.getOrNull()
        }
    }

    private fun webPreview(url: String, platform: String): VideoMetadata? {
        val result = HttpFetchUtils.fetchText(
            url,
            mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Accept-Language" to "en-US,en;q=0.9"
            )
        ) ?: return null
        if (result.statusCode !in 200..299 || result.body.isBlank()) return null
        val og = OpenGraphParser.parse(result.body, result.finalUrl)
        val title = og.title ?: return null
        return VideoMetadata(title, og.siteName ?: platform, "", og.imageUrl, url)
    }

    private fun durationText(seconds: Long): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private companion object {
        const val PREVIEW_TIMEOUT_MS = 25_000L
        const val YTDL_TIMEOUT_MS = 18_000L
    }
}
