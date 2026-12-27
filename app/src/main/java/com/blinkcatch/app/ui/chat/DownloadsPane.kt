package com.blinkcatch.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkcatch.app.service.DownloadJobState
import com.blinkcatch.app.utils.DownloadFileManager
import com.blinkcatch.app.utils.DownloadedMediaItem
import com.blinkcatch.app.utils.HistoryEntry
import com.blinkcatch.app.utils.HistoryStatus
import com.blinkcatch.app.utils.MediaKind
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A history entry plus file facts gathered off the main thread. */
data class HistoryRow(
    val entry: HistoryEntry,
    val existingPath: String?,
    val sizeText: String?,
    val extension: String?
)

/** Builds rows (and lists leftover files without history) — does disk I/O, call off the main thread. */
fun buildDownloadRows(entries: List<HistoryEntry>): Pair<List<HistoryRow>, List<DownloadedMediaItem>> {
    val rows = entries.map { entry ->
        val existing = entry.filePaths.map(::File).firstOrNull { it.exists() }
        HistoryRow(
            entry = entry,
            existingPath = existing?.absolutePath,
            sizeText = existing?.let { formatSize(it.length()) },
            extension = existing?.extension?.uppercase()
        )
    }
    val known = entries.flatMap { it.filePaths }.toSet()
    val orphans = DownloadFileManager.getDownloadedFiles().filter { it.file.absolutePath !in known }
    return rows to orphans
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        mb >= 1024 -> String.format(Locale.US, "%.1f GB", mb / 1024)
        mb >= 1 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", (bytes / 1024.0).coerceAtLeast(1.0))
    }
}

private val dateFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

private fun displayLink(url: String): String =
    url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')

@Composable
fun DownloadsPane(
    rows: List<HistoryRow>,
    orphans: List<DownloadedMediaItem>,
    jobs: Map<String, DownloadJobState>,
    onBack: () -> Unit,
    onClearHistory: () -> Unit,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onRetry: (HistoryEntry) -> Unit,
    onDelete: (HistoryRow) -> Unit,
    onDeleteOrphan: (DownloadedMediaItem) -> Unit,
    onCancelJob: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatColors.Background)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(64.dp)
                .padding(horizontal = 8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).size(44.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = ChatColors.TextPrimary, modifier = Modifier.size(22.dp))
            }
            Text(
                text = "Downloads",
                color = ChatColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
            if (rows.any { it.entry.status != HistoryStatus.ACTIVE }) {
                IconButton(onClick = onClearHistory, modifier = Modifier.align(Alignment.CenterEnd).size(44.dp)) {
                    Icon(Icons.Default.DeleteSweep, "Clear history", tint = ChatColors.TextSecondary, modifier = Modifier.size(22.dp))
                }
            }
        }

        if (rows.isEmpty() && orphans.isEmpty()) {
            EmptyDownloads(onStart = onBack)
        } else LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (rows.isNotEmpty()) {
                item { SectionLabel("HISTORY · SAVED TO DOWNLOADS/LANV AI") }
                items(rows, key = { it.entry.id }) { row ->
                    HistoryItem(
                        row = row,
                        job = jobs[row.entry.id],
                        onOpen = onOpen,
                        onShare = onShare,
                        onCopyLink = onCopyLink,
                        onRetry = onRetry,
                        onDelete = onDelete,
                        onCancel = onCancelJob
                    )
                }
            }
            if (orphans.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    SectionLabel("OTHER FILES IN DOWNLOADS/LANV AI")
                }
                items(orphans, key = { it.file.absolutePath }) { item ->
                    OrphanItem(
                        item = item,
                        onOpen = { onOpen(item.file.absolutePath) },
                        onShare = { onShare(item.file.absolutePath) },
                        onDelete = { onDeleteOrphan(item) }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = ChatColors.TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp
    )
}

private fun iconFor(entry: HistoryEntry, extension: String?): ImageVector = when {
    entry.isAudio || extension in setOf("MP3", "M4A", "OPUS") -> Icons.Default.MusicNote
    entry.isPhoto || extension in setOf("JPG", "JPEG", "PNG", "WEBP", "GIF") -> Icons.Default.Image
    else -> Icons.Default.VideoLibrary
}

@Composable
private fun HistoryItem(
    row: HistoryRow,
    job: DownloadJobState?,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onRetry: (HistoryEntry) -> Unit,
    onDelete: (HistoryRow) -> Unit,
    onCancel: (String) -> Unit
) {
    val entry = row.entry
    val active = entry.status == HistoryStatus.ACTIVE
    val saved = entry.status == HistoryStatus.DONE && row.existingPath != null
    val failed = entry.status == HistoryStatus.FAILED
    val accent = when {
        active -> ChatColors.Primary
        saved -> ChatColors.Primary
        failed -> ChatColors.Error
        else -> ChatColors.TextMuted
    }
    val shape = RoundedCornerShape(16.dp)
    val date = dateFormat.format(Date(entry.createdAt))
    val statusLine = when {
        active -> job?.statusText?.takeIf { it.isNotBlank() } ?: "Waiting to start…"
        saved -> listOfNotNull(row.extension, row.sizeText, date).joinToString(" · ")
        entry.status == HistoryStatus.DONE -> "File removed from phone · $date"
        failed -> "Failed · ${entry.error ?: "Couldn't download"}"
        else -> "Cancelled · $date"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ChatColors.Surface)
            .border(1.dp, if (active) ChatColors.Primary.copy(alpha = 0.35f) else ChatColors.Border, shape)
            .clickable(enabled = saved) { row.existingPath?.let(onOpen) }
            .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (failed) Icons.Default.ErrorOutline else iconFor(entry, row.extension),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    color = ChatColors.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onCopyLink(entry.sourceUrl) }
                        .padding(vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = ChatColors.Primary, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = displayLink(entry.sourceUrl),
                        color = ChatColors.Primary.copy(alpha = 0.9f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusLine,
                    color = if (failed) ChatColors.Error.copy(alpha = 0.9f) else ChatColors.TextMuted,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when {
                active -> RowAction(Icons.Default.Close, "Cancel download") { onCancel(entry.id) }
                saved -> {
                    RowAction(Icons.Default.Share, "Share") { row.existingPath?.let(onShare) }
                    RowAction(Icons.Default.Delete, "Delete", tint = ChatColors.Error) { onDelete(row) }
                }
                else -> {
                    RowAction(Icons.Default.Refresh, "Retry", tint = ChatColors.Primary) { onRetry(entry) }
                    RowAction(Icons.Default.Delete, "Remove", tint = ChatColors.Error) { onDelete(row) }
                }
            }
        }

        if (active) {
            Spacer(modifier = Modifier.height(9.dp))
            val progress = job?.progress ?: -1
            val barModifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(4.dp).clip(CircleShape)
            if (progress in 0..100) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = barModifier, color = ChatColors.Primary, trackColor = ChatColors.Border)
            } else {
                LinearProgressIndicator(modifier = barModifier, color = ChatColors.Primary, trackColor = ChatColors.Border)
            }
        }
    }
}

@Composable
private fun RowAction(icon: ImageVector, description: String, tint: Color = ChatColors.TextSecondary, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun OrphanItem(
    item: DownloadedMediaItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ChatColors.Surface)
            .border(1.dp, ChatColors.Border, shape)
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(ChatColors.Primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (item.kind) {
                    MediaKind.AUDIO -> Icons.Default.MusicNote
                    MediaKind.IMAGE -> Icons.Default.Image
                    else -> Icons.Default.VideoLibrary
                },
                contentDescription = null,
                tint = ChatColors.Primary,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, color = ChatColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                "${item.extension} · ${item.sizeFormatted} · ${item.dateFormatted}",
                color = ChatColors.TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        RowAction(Icons.Default.Share, "Share", onClick = onShare)
        RowAction(Icons.Default.Delete, "Delete", tint = ChatColors.Error, onClick = onDelete)
    }
}

@Composable
private fun EmptyDownloads(onStart: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(ChatColors.Surface)
                    .border(1.dp, ChatColors.Border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.FolderOpen, null, tint = ChatColors.TextMuted, modifier = Modifier.size(34.dp))
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text("No downloads yet", color = ChatColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Every link you download shows up here, with the file it saved.",
                color = ChatColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(ChatColors.PrimaryGradient)
                    .clickable(onClick = onStart)
                    .padding(horizontal = 22.dp, vertical = 13.dp)
            ) {
                Text("Start a download", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
