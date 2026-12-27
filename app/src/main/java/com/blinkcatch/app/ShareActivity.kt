package com.blinkcatch.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.blinkcatch.app.model.FormatPresets
import com.blinkcatch.app.service.DownloadService
import com.blinkcatch.app.utils.ChatLinkInspector
import com.blinkcatch.app.utils.LinkCheck
import com.blinkcatch.app.utils.StorageAccess

/**
 * Share → LANV AI: starts the download straight away in the best quality (one tap, no questions)
 * and gets out of the way. Progress shows in the notification and inside the app.
 */
class ShareActivity : ComponentActivity() {

    private var target: LinkCheck.Valid? = null

    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            askNotificationsThenStart()
        } else {
            Toast.makeText(this, "Storage access is needed to save to Downloads", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    // The download starts either way; notifications only add a progress bar.
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        startAndFinish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        when (val check = sharedText?.let { ChatLinkInspector.inspect(it) }) {
            is LinkCheck.Valid -> target = check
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

        if (savedInstanceState != null) return // a permission dialog is already showing
        if (StorageAccess.needsPermission(this)) {
            storagePermission.launch(StorageAccess.PERMISSION)
        } else {
            askNotificationsThenStart()
        }
    }

    private fun askNotificationsThenStart() {
        val needsNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifications) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startAndFinish()
        }
    }

    private fun startAndFinish() {
        val link = target ?: return finish()
        val format = if (link.isDirectImage) FormatPresets.photoFormat else FormatPresets.bestFormat
        try {
            DownloadService.startDownload(
                context = this,
                url = link.cleanUrl,
                formatSpec = format.formatSpec,
                title = if (link.isDirectImage) "Image" else "${link.platform} video",
                isAudio = false,
                sourceUrl = link.cleanUrl
            )
            Toast.makeText(this, "Downloading in best quality… Open LANV AI to see progress", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Couldn't start the download. Please try again.", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
