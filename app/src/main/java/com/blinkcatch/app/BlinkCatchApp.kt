package com.blinkcatch.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BlinkCatchApp : Application() {

    companion object {
        const val CHANNEL_ID = "faizit_downloads_v1"
        private const val TAG = "FaizItApp"

        @Volatile
        private var initDeferred = CompletableDeferred<Boolean>()

        /**
         * Suspends until YoutubeDL and FFmpeg have completed initial setup.
         * Safe to call from Activities or Services on cold start.
         */
        suspend fun ensureInitialized(context: android.content.Context): Boolean {
            return initDeferred.await()
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        initDeferred = CompletableDeferred()

        // Asynchronously initialize YoutubeDL & FFmpeg so app starts in milliseconds
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
                Log.d(TAG, "YoutubeDL & FFmpeg initialized successfully")
                initDeferred.complete(true)

                // Auto-update YoutubeDL engine to latest upstream version on background start
                try {
                    val updateStatus = YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                    Log.d(TAG, "YoutubeDL engine updated: $updateStatus")
                } catch (updateEx: Exception) {
                    Log.w(TAG, "YoutubeDL auto-update on start skipped: ${updateEx.message}")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to initialize YoutubeDL: ${e.message}", e)
                initDeferred.complete(false)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = getString(R.string.channel_download_name)
            val descriptionText = getString(R.string.channel_download_desc)
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(true)
                enableVibration(false)
            }
            val notificationManager: NotificationManager =
                getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
}
