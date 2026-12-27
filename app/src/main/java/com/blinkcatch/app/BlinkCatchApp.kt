package com.blinkcatch.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.blinkcatch.app.service.EngineLock
import com.blinkcatch.app.utils.DownloadHistory
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BlinkCatchApp : Application() {

    companion object {
        /** Finished / failed downloads. */
        const val CHANNEL_ID = "lanv_downloads"
        /** Ongoing progress — low importance so it never buzzes. */
        const val CHANNEL_PROGRESS_ID = "lanv_download_progress"
        private const val TAG = "LANVAI"

        private val initDeferred = CompletableDeferred<Boolean>()
        private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Suspends until yt-dlp and FFmpeg are ready. Returns false if setup failed. */
        suspend fun ensureInitialized(context: android.content.Context): Boolean {
            if (!initDeferred.isCompleted) start(context.applicationContext)
            return initDeferred.await()
        }

        @Volatile
        private var started = false

        @Synchronized
        private fun start(context: android.content.Context) {
            if (started) return
            started = true
            appScope.launch {
                try {
                    YoutubeDL.getInstance().init(context)
                    FFmpeg.getInstance().init(context)
                    initDeferred.complete(true)
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to initialize the download engine: ${e.message}", e)
                    initDeferred.complete(false)
                    return@launch
                }
                EngineLock.updateIfDue(context)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        DownloadHistory.init(this)
        createNotificationChannels()
        start(applicationContext)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_download_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = getString(R.string.channel_download_desc)
                enableVibration(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS_ID, getString(R.string.channel_progress_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.channel_progress_desc)
                setShowBadge(false)
            }
        )
        // Remove the channel left over from older builds.
        manager.deleteNotificationChannel("faizit_downloads_v1")
    }
}
