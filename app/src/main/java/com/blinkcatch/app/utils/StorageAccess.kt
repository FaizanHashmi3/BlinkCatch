package com.blinkcatch.app.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Android 10 and older need WRITE_EXTERNAL_STORAGE to save into the public Downloads folder.
 * Android 11+ lets apps create their own files there without any permission.
 */
object StorageAccess {

    const val PERMISSION = Manifest.permission.WRITE_EXTERNAL_STORAGE

    fun needsPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, PERMISSION) != PackageManager.PERMISSION_GRANTED
    }
}
