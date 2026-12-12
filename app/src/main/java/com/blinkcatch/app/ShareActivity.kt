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
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.blinkcatch.app.model.VideoMetadata
import com.blinkcatch.app.service.DownloadService
import com.blinkcatch.app.ui.components.QuickDownloadSheet
import com.blinkcatch.app.ui.theme.BlinkCatchTheme
import com.blinkcatch.app.utils.LinkedInExtractor
import com.blinkcatch.app.utils.PinterestExtractor
import com.blinkcatch.app.utils.RedditExtractor
import com.blinkcatch.app.utils.ThreadsExtractor
import com.blinkcatch.app.utils.UrlExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val targetUrl = UrlExtractor.extractUrl(sharedText)

        if (targetUrl.isNullOrBlank()) {
            Toast.makeText(this, "No valid video link found in shared content", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val platform = UrlExtractor.getPlatformName(targetUrl)

        setContent {
            BlinkCatchTheme {
                var isLoading by remember { mutableStateOf(true) }
                var metadata by remember { mutableStateOf<VideoMetadata?>(null) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var resolvedDownloadUrl by remember { mutableStateOf(targetUrl) }
                var resolvedDirectUrl by remember { mutableStateOf<String?>(null) }
                var isPhotoPost by remember { mutableStateOf(false) }

                // Check notification permission for Android 13+
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* proceed */ }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (ContextCompat.checkSelfPermission(this@ShareActivity, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                LaunchedEffect(targetUrl) {
                    try {
                        val fetchedMeta = withContext(Dispatchers.IO) {
                            when {
                                UrlExtractor.isThreadsUrl(targetUrl) -> {
                                    val threadsMedia = ThreadsExtractor.extract(targetUrl)
                                    if (threadsMedia != null) {
                                        resolvedDirectUrl = threadsMedia.videoUrl
                                        VideoMetadata(
                                            title = threadsMedia.title,
                                            uploader = threadsMedia.uploader,
                                            durationText = "",
                                            thumbnailUrl = threadsMedia.thumbnailUrl,
                                            webUrl = targetUrl
                                        )
                                    } else {
                                        BlinkCatchApp.ensureInitialized(applicationContext)
                                        fetchViaYoutubeDl(targetUrl, platform)
                                    }
                                }
                                UrlExtractor.isRedditUrl(targetUrl) -> {
                                    val canonicalUrl = RedditExtractor.resolveCanonicalUrl(targetUrl)
                                    resolvedDownloadUrl = canonicalUrl
                                    BlinkCatchApp.ensureInitialized(applicationContext)
                                    try {
                                        fetchViaYoutubeDl(canonicalUrl, platform)
                                    } catch (_: Exception) {
                                        val redditMedia = RedditExtractor.extract(canonicalUrl)
                                            ?: throw IllegalStateException("Reddit video unavailable")
                                        resolvedDirectUrl = redditMedia.bestStreamUrl
                                        VideoMetadata(
                                            title = redditMedia.title,
                                            uploader = redditMedia.uploader,
                                            durationText = if (redditMedia.durationSeconds > 0) "${redditMedia.durationSeconds}s" else "",
                                            thumbnailUrl = redditMedia.thumbnailUrl,
                                            webUrl = canonicalUrl
                                        )
                                    }
                                }
                                UrlExtractor.isLinkedInUrl(targetUrl) -> {
                                    val canonicalUrl = LinkedInExtractor.resolveCanonicalUrl(targetUrl)
                                    resolvedDownloadUrl = canonicalUrl
                                    BlinkCatchApp.ensureInitialized(applicationContext)
                                    try {
                                        fetchViaYoutubeDl(canonicalUrl, platform)
                                    } catch (_: Exception) {
                                        val linkedInMedia = LinkedInExtractor.extract(canonicalUrl)
                                            ?: throw IllegalStateException("LinkedIn video unavailable")
                                        resolvedDirectUrl = linkedInMedia.videoUrl
                                        VideoMetadata(
                                            title = linkedInMedia.title,
                                            uploader = linkedInMedia.uploader,
                                            durationText = "",
                                            thumbnailUrl = linkedInMedia.thumbnailUrl,
                                            webUrl = canonicalUrl
                                        )
                                    }
                                }
                                UrlExtractor.isPinterestUrl(targetUrl) -> {
                                    val canonicalUrl = PinterestExtractor.resolveCanonicalUrl(targetUrl)
                                    resolvedDownloadUrl = canonicalUrl
                                    BlinkCatchApp.ensureInitialized(applicationContext)
                                    try {
                                        fetchViaYoutubeDl(canonicalUrl, platform)
                                    } catch (_: Exception) {
                                        val pinterestMedia = PinterestExtractor.extract(canonicalUrl)
                                            ?: throw IllegalStateException("Pinterest media unavailable")
                                        resolvedDirectUrl = pinterestMedia.primaryUrl
                                        isPhotoPost = pinterestMedia.isPhoto
                                        VideoMetadata(
                                            title = pinterestMedia.title,
                                            uploader = pinterestMedia.uploader,
                                            durationText = "",
                                            thumbnailUrl = pinterestMedia.thumbnailUrl,
                                            webUrl = canonicalUrl
                                        )
                                    }
                                }
                                else -> {
                                    BlinkCatchApp.ensureInitialized(applicationContext)
                                    fetchViaYoutubeDl(targetUrl, platform)
                                }
                            }
                        }
                        metadata = fetchedMeta
                        isLoading = false
                    } catch (e: Exception) {
                        isLoading = false
                        errorMessage = when {
                            UrlExtractor.isThreadsUrl(targetUrl) ->
                                "Could not preview this Threads post (it may be text/image-only or private). Tap below to retry download."
                            UrlExtractor.isPinterestUrl(targetUrl) ->
                                "Could not preview this Pinterest pin (it may be private or removed). Tap below to retry download."
                            else ->
                                "Could not fetch preview. Tap below to download directly."
                        }
                    }
                }

                QuickDownloadSheet(
                    url = targetUrl,
                    platform = platform,
                    isLoading = isLoading,
                    metadata = metadata,
                    errorMessage = errorMessage,
                    photoMode = isPhotoPost,
                    onDismiss = { finish() },
                    onDownloadSelected = { selectedFormat ->
                        val mediaTitle = metadata?.title
                            ?: if (isPhotoPost) "Pinterest Photo" else "Media ($platform)"
                        DownloadService.startDownload(
                            context = this@ShareActivity,
                            url = resolvedDownloadUrl,
                            formatSpec = selectedFormat.formatSpec,
                            title = mediaTitle,
                            isAudio = selectedFormat.isAudioOnly,
                            directUrl = resolvedDirectUrl
                        )
                        val typeText = when {
                            selectedFormat.isAudioOnly -> "audio"
                            isPhotoPost -> "photo"
                            else -> "video"
                        }
                        Toast.makeText(
                            this@ShareActivity,
                            "Downloading $typeText in background...",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    }
                )
            }
        }
    }

    private fun fetchViaYoutubeDl(url: String, platform: String): VideoMetadata {
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-check-certificates")
            addOption("--no-warnings")
            addOption("--no-update")
            addOption("--add-header", "Accept-Language: en-US,en;q=0.9")
        }
        val info = YoutubeDL.getInstance().getInfo(request)
        return VideoMetadata(
            title = info.title ?: "Online Video",
            uploader = info.uploader ?: platform,
            durationText = if (info.duration > 0) "${info.duration}s" else "",
            thumbnailUrl = info.thumbnail,
            webUrl = url
        )
    }
}
