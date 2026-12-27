package com.blinkcatch.app.service

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * yt-dlp runs from a file that an engine update replaces. Downloads and metadata lookups take
 * the read lock (they may run together); updates take the write lock so they never swap the
 * binary underneath a running download.
 */
object EngineLock {

    private const val TAG = "EngineLock"
    private const val PREFS = "engine"
    private const val KEY_LAST_CHECK = "last_update_check"
    private const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val RETRY_CHECK_INTERVAL_MS = 30L * 60 * 1000

    private val lock = ReentrantReadWriteLock()

    fun <T> useEngine(block: () -> T): T = lock.read(block)

    /** Returns true only when a newer yt-dlp was actually installed. */
    fun update(context: Context): Boolean = lock.write {
        val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
        markChecked(context)
        Log.i(TAG, "Engine update: $status")
        status == YoutubeDL.UpdateStatus.DONE
    }

    /** Daily background check, so users don't spend data on every app launch. */
    fun updateIfDue(context: Context) {
        if (System.currentTimeMillis() - lastCheck(context) < AUTO_CHECK_INTERVAL_MS) return
        runCatching { update(context) }
            .onFailure { Log.w(TAG, "Background engine update skipped: ${it.message}") }
    }

    /** Called after an extraction failure. Rate-limited so failing links don't hammer the update server. */
    fun updateAfterFailure(context: Context): Boolean {
        if (System.currentTimeMillis() - lastCheck(context) < RETRY_CHECK_INTERVAL_MS) return false
        return runCatching { update(context) }
            .onFailure { Log.w(TAG, "Engine update after failure skipped: ${it.message}") }
            .getOrDefault(false)
    }

    fun versionName(context: Context): String? =
        runCatching { YoutubeDL.getInstance().versionName(context.applicationContext) }.getOrNull()

    private fun lastCheck(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_CHECK, 0L)

    private fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
            .apply()
    }
}
