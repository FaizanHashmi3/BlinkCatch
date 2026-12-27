package com.blinkcatch.app.utils

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class MediaKind { VIDEO, AUDIO, IMAGE, OTHER }

data class DownloadedMediaItem(
    val file: File,
    val name: String,
    val sizeFormatted: String,
    val dateFormatted: String,
    val kind: MediaKind,
    val extension: String
) {
    val isAudio: Boolean get() = kind == MediaKind.AUDIO
}

object DownloadFileManager {

    const val FOLDER_NAME = "Lanv AI"

    private val AUDIO = setOf("mp3", "m4a", "wav", "aac", "opus", "ogg", "flac")
    private val IMAGE = setOf("jpg", "jpeg", "png", "webp", "gif")
    private val VIDEO = setOf("mp4", "mkv", "webm", "mov", "3gp", "m4v")

    val downloadFolder: File
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            FOLDER_NAME
        )

    fun kindOf(file: File): MediaKind = when (file.extension.lowercase()) {
        in AUDIO -> MediaKind.AUDIO
        in IMAGE -> MediaKind.IMAGE
        in VIDEO -> MediaKind.VIDEO
        else -> MediaKind.OTHER
    }

    fun mimeTypeFor(file: File): String = when (file.extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        else -> "video/mp4"
    }

    /** Lists finished downloads, newest first. Call off the main thread. */
    fun getDownloadedFiles(): List<DownloadedMediaItem> {
        val folder = downloadFolder
        if (!folder.isDirectory) return emptyList()

        val files = folder.listFiles { file ->
            file.isFile && !file.name.startsWith(".") &&
                !file.name.endsWith(".part") && !file.name.endsWith(".ytdl") && file.length() > 0
        } ?: return emptyList()

        val dateFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        return files
            .sortedByDescending { it.lastModified() }
            .map { file ->
                DownloadedMediaItem(
                    file = file,
                    name = file.nameWithoutExtension,
                    sizeFormatted = formatFileSize(file.length()),
                    dateFormatted = dateFormat.format(Date(file.lastModified())),
                    kind = kindOf(file),
                    extension = file.extension.uppercase()
                )
            }
    }

    private fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.provider", file)

    /** An ACTION_VIEW intent for [file], or null if it can't be shared. */
    fun viewIntent(context: Context, file: File): Intent? = try {
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri(context, file), mimeTypeFor(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } catch (_: Exception) {
        null
    }

    fun openFile(context: Context, file: File) {
        if (!file.exists()) {
            Toast.makeText(context, "This file was moved or deleted", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = viewIntent(context, file)
        try {
            if (intent == null) throw IllegalStateException()
            context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, file: File) {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeTypeFor(file)
                putExtra(Intent.EXTRA_STREAM, contentUri(context, file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Couldn't share this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteFile(context: Context, file: File): Boolean {
        val deleted = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        if (deleted) {
            // Tell the gallery the file is gone so it doesn't show a broken thumbnail.
            MediaScannerConnection.scanFile(context.applicationContext, arrayOf(file.absolutePath), null, null)
            Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Couldn't delete this file", Toast.LENGTH_SHORT).show()
        }
        return deleted
    }

    private fun formatFileSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
        }
    }
}
