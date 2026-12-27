package com.blinkcatch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkcatch.app.model.FormatPresets
import com.blinkcatch.app.model.VideoFormatItem
import com.blinkcatch.app.model.VideoMetadata
import com.blinkcatch.app.ui.chat.ChatColors

@Composable
fun QuickDownloadSheet(
    platform: String,
    isLoading: Boolean,
    metadata: VideoMetadata?,
    errorMessage: String?,
    photoMode: Boolean = false,
    onDismiss: () -> Unit,
    onDownloadSelected: (VideoFormatItem) -> Unit
) {
    val formats = if (photoMode) listOf(FormatPresets.photoFormat) else FormatPresets.defaultFormats
    var selectedId by remember(photoMode) { mutableStateOf(formats.first().id) }
    val selected = formats.firstOrNull { it.id == selectedId } ?: formats.first()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(ChatColors.Background)
                .border(1.dp, ChatColors.Border, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                // Swallow taps inside the sheet so they don't reach the dismiss layer behind it.
                .pointerInput(Unit) { detectTapGestures { } }
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(ChatColors.Border)
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ChatColors.Primary.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(platform, color = ChatColors.Primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Lanv AI",
                    color = ChatColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = ChatColors.TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (isLoading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(color = ChatColors.Primary, strokeWidth = 3.dp)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Reading the link…", color = ChatColors.TextSecondary, fontSize = 13.sp)
                }
            } else {
                SheetBody(
                    metadata = metadata,
                    errorMessage = errorMessage,
                    photoMode = photoMode,
                    formats = formats,
                    selected = selected,
                    onSelect = { selectedId = it },
                    onDownloadSelected = onDownloadSelected
                )
            }
        }
    }
}

@Composable
private fun SheetBody(
    metadata: VideoMetadata?,
    errorMessage: String?,
    photoMode: Boolean,
    formats: List<VideoFormatItem>,
    selected: VideoFormatItem,
    onSelect: (String) -> Unit,
    onDownloadSelected: (VideoFormatItem) -> Unit
) {
    Column {
        if (metadata != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ChatColors.Surface)
                    .border(1.dp, ChatColors.Border, RoundedCornerShape(16.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 78.dp, height = 58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ChatColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!metadata.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = metadata.thumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Default.VideoLibrary, null, tint = ChatColors.Primary, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metadata.title,
                        color = ChatColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOf(metadata.uploader, metadata.durationText).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(sub, color = ChatColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                color = ChatColors.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        Text(
            text = if (photoMode) "PHOTO" else "CHOOSE QUALITY",
            color = ChatColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            formats.forEach { format ->
                FormatRow(format, selected = format.id == selected.id) { onSelect(format.id) }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ChatColors.PrimaryGradient)
                .clickable { onDownloadSelected(selected) },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Download, null, tint = Color.Black, modifier = Modifier.size(19.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        selected.id == "photo" -> "Download Photo"
                        selected.isAudioOnly -> "Download MP3"
                        else -> "Download ${selected.label.substringBefore(' ')}"
                    },
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun FormatRow(format: VideoFormatItem, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) ChatColors.Primary.copy(alpha = 0.08f) else ChatColors.Surface)
            .border(1.dp, if (selected) ChatColors.Primary.copy(alpha = 0.85f) else ChatColors.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when {
                format.id == "photo" -> Icons.Default.Image
                format.isAudioOnly -> Icons.Default.MusicNote
                else -> Icons.Default.VideoLibrary
            },
            contentDescription = null,
            tint = if (selected) ChatColors.Primary else ChatColors.TextMuted,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                format.label,
                color = ChatColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(format.description, color = ChatColors.TextMuted, fontSize = 11.sp)
        }
        if (selected) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = ChatColors.Primary, modifier = Modifier.size(19.dp))
        } else {
            Box(modifier = Modifier.size(17.dp).border(1.dp, ChatColors.Border, CircleShape))
        }
    }
}
