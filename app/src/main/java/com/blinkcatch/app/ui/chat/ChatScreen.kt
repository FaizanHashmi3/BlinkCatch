package com.blinkcatch.app.ui.chat

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.blinkcatch.app.R
import com.blinkcatch.app.service.DownloadJobState
import com.blinkcatch.app.service.DownloadTracker
import com.blinkcatch.app.service.JobStatus
import com.blinkcatch.app.utils.UrlExtractor

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onMenuClick: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDownload: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onCancelJob: (String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val jobs by DownloadTracker.jobs.collectAsState()
    val listState = rememberLazyListState()
    val lastMessage = state.messages.lastOrNull()
    val lastJobStatus = (lastMessage as? ChatMessage.AssistantOptions)?.jobId?.let { jobs[it]?.status }

    // Keep the newest message's actions (download button / status) in view, including when
    // the card grows because a download started or finished.
    LaunchedEffect(state.messages.size, lastMessage, lastJobStatus) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.size)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatColors.Background)
    ) {
        ChatTopBar(
            onMenuClick = onMenuClick,
            onOpenDownloads = onOpenDownloads
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AmbientGlow()

            if (state.messages.isEmpty()) {
                EmptyHero()
                Sparkle(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 30.dp, bottom = 18.dp)
                        .size(26.dp),
                    color = ChatColors.Primary.copy(alpha = 0.22f)
                )
                Sparkle(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 62.dp, bottom = 56.dp)
                        .size(12.dp),
                    color = ChatColors.TextMuted.copy(alpha = 0.22f)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageItem(
                            message = message,
                            job = (message as? ChatMessage.AssistantOptions)?.jobId?.let { jobs[it] },
                            onSelectOption = viewModel::selectOption,
                            onDownload = onDownload,
                            onOpenDownloads = onOpenDownloads,
                            onOpenFile = onOpenFile,
                            onCancelJob = onCancelJob,
                            onRetry = viewModel::resetDownload
                        )
                    }
                    item(key = "bottom-spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }

        Composer(
            input = state.input,
            isBusy = state.isBusy,
            canClear = state.messages.isNotEmpty(),
            onInputChange = viewModel::setInput,
            onSend = viewModel::send,
            onHowItWorks = viewModel::showHowItWorks,
            onSupportedPlatforms = viewModel::showSupportedPlatforms,
            onClearChat = viewModel::newChat
        )
    }
}

@Composable
private fun ChatTopBar(
    onMenuClick: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(64.dp)
            .padding(horizontal = 10.dp)
    ) {
        IconButton(
            onClick = onMenuClick,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(44.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "Open menu",
                tint = ChatColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onMenuClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_lanv_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = "Lanv AI",
                color = ChatColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
        }

        IconButton(
            onClick = onOpenDownloads,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(44.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = "Downloads",
                tint = ChatColors.TextPrimary,
                modifier = Modifier.size(23.dp)
            )
        }
    }
}

@Composable
private fun AmbientGlow() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(ChatColors.Primary.copy(alpha = 0.055f), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.08f),
                radius = size.maxDimension * 0.72f
            )
        )
    }
}

@Composable
private fun EmptyHero() {
    val compact = LocalConfiguration.current.screenWidthDp < 380
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 26.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Hello.",
            style = TextStyle(
                brush = ChatColors.PrimaryGradient,
                fontSize = if (compact) 38.sp else 44.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.5).sp
            )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "I can help you\ndownload anything.",
            color = ChatColors.TextPrimary,
            fontSize = if (compact) 36.sp else 44.sp,
            lineHeight = if (compact) 40.sp else 48.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.4).sp
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Paste a link from YouTube, Instagram, Pinterest, TikTok, Reddit, X and more.",
            color = ChatColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
        Spacer(modifier = Modifier.height(26.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Sparkle(modifier = Modifier.size(14.dp), color = ChatColors.Primary.copy(alpha = 0.65f))
            Text(
                text = "Videos, photos and audio — just paste a link.",
                color = ChatColors.TextMuted,
                fontSize = 11.5.sp
            )
        }
    }
}

@Composable
private fun MessageItem(
    message: ChatMessage,
    job: DownloadJobState?,
    onSelectOption: (String, String) -> Unit,
    onDownload: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFile: (String) -> Unit,
    onCancelJob: (String) -> Unit,
    onRetry: (String) -> Unit
) {
    when (message) {
        is ChatMessage.User -> UserMessage(message)
        is ChatMessage.Thinking -> ThinkingMessage(message)
        is ChatMessage.AssistantText -> AssistantTextMessage(message)
        is ChatMessage.AssistantInfo -> AssistantInfoCard(message)
        is ChatMessage.AssistantNotice -> AssistantNoticeCard(message, onOpenDownloads)
        is ChatMessage.AssistantError -> AssistantErrorCard(message)
        is ChatMessage.AssistantOptions -> AssistantOptionsCard(
            message = message,
            job = job,
            onSelectOption = onSelectOption,
            onDownload = onDownload,
            onOpenFile = onOpenFile,
            onOpenDownloads = onOpenDownloads,
            onCancelJob = onCancelJob,
            onRetry = onRetry
        )
    }
}

@Composable
private fun UserMessage(message: ChatMessage.User) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomEnd = 6.dp,
                        bottomStart = 20.dp
                    )
                )
                .background(ChatColors.SurfaceElevated)
                .border(
                    width = 1.dp,
                    color = ChatColors.Border,
                    shape = RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomEnd = 6.dp,
                        bottomStart = 20.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.text,
                color = ChatColors.TextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AssistantRow(content: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        ChatAvatar(size = 28.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            content = content
        )
    }
}

@Composable
private fun ChatAvatar(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(ChatColors.SurfaceElevated)
            .border(
                width = 1.dp,
                color = ChatColors.Primary.copy(alpha = 0.35f),
                shape = RoundedCornerShape(size * 0.28f)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_lanv_logo),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier
                .fillMaxSize(0.78f)
                .clip(RoundedCornerShape(size * 0.22f))
        )
    }
}

@Composable
private fun ThinkingMessage(message: ChatMessage.Thinking) {
    AssistantRow {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShimmerText(
                text = "Thinking…",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = message.status,
            color = ChatColors.TextSecondary,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(9.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { index ->
                ThinkingDot(index)
            }
        }
    }
}

@Composable
private fun ThinkingDot(index: Int) {
    val transition = rememberInfiniteTransition(label = "thinking-dot-$index")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, delayMillis = index * 160),
            repeatMode = RepeatMode.Reverse
        ),
        label = "thinking-dot-alpha-$index"
    )
    Box(
        modifier = Modifier
            .size(4.dp)
            .clip(CircleShape)
            .background(ChatColors.Primary.copy(alpha = alpha))
    )
}

@Composable
private fun ShimmerText(
    text: String,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer-progress"
    )
    val widthPx = with(LocalDensity.current) { 180.dp.toPx() }
    val brush = Brush.linearGradient(
        colors = listOf(
            ChatColors.Primary.copy(alpha = 0.45f),
            ChatColors.Primary,
            ChatColors.Secondary,
            ChatColors.Primary,
            ChatColors.Primary.copy(alpha = 0.45f)
        ),
        start = Offset(-widthPx * 3f + progress * widthPx * 8f, 0f),
        end = Offset(progress * widthPx * 8f, 0f)
    )
    Text(
        text = text,
        style = TextStyle(
            brush = brush,
            fontSize = fontSize,
            fontWeight = fontWeight
        )
    )
}

@Composable
private fun AssistantTextMessage(message: ChatMessage.AssistantText) {
    AssistantRow {
        Text(
            text = message.text,
            color = ChatColors.TextPrimary,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
    }
}

@Composable
private fun AssistantErrorCard(message: ChatMessage.AssistantError) {
    AssistantRow {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ChatColors.ErrorBackground)
                .border(
                    width = 1.dp,
                    color = ChatColors.Error.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = ChatColors.Error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message.title,
                    color = ChatColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message.message,
                color = ChatColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun AssistantInfoCard(message: ChatMessage.AssistantInfo) {
    AssistantRow {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ChatColors.Surface)
                .border(
                    width = 1.dp,
                    color = ChatColors.Border,
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = ChatColors.Primary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message.title,
                    color = ChatColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message.body,
                color = ChatColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
private fun AssistantNoticeCard(
    message: ChatMessage.AssistantNotice,
    onOpenDownloads: () -> Unit
) {
    AssistantRow {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ChatColors.Success.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = ChatColors.Success.copy(alpha = 0.3f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = ChatColors.Success,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Download started",
                    color = ChatColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message.text,
                color = ChatColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            if (message.showDownloads) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "View downloads",
                    color = ChatColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable(onClick = onOpenDownloads)
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun AssistantOptionsCard(
    message: ChatMessage.AssistantOptions,
    job: DownloadJobState?,
    onSelectOption: (String, String) -> Unit,
    onDownload: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onCancelJob: (String) -> Unit,
    onRetry: (String) -> Unit
) {
    AssistantRow {
        PreviewCard(message)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "CHOOSE QUALITY",
            color = ChatColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        message.options.forEach { option ->
            OptionRow(
                option = option,
                selected = option.id == message.selectedOptionId,
                enabled = message.downloadState == ChatDownloadState.IDLE,
                onClick = { onSelectOption(message.id, option.id) }
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (!message.note.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = ChatColors.TextMuted,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = message.note,
                    color = ChatColors.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        if (message.downloadState == ChatDownloadState.STARTED && message.jobId != null) {
            JobStatusCard(
                job = job,
                onOpenFile = onOpenFile,
                onOpenDownloads = onOpenDownloads,
                onCancel = { onCancelJob(message.jobId) },
                onRetry = { onRetry(message.id) }
            )
        } else {
            DownloadButton(message = message, onDownload = onDownload)
        }
    }
}

@Composable
private fun JobStatusCard(
    job: DownloadJobState?,
    onOpenFile: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val status = job?.status ?: JobStatus.QUEUED
    val accent = when (status) {
        JobStatus.DONE -> ChatColors.Success
        JobStatus.FAILED -> ChatColors.Error
        JobStatus.CANCELLED -> ChatColors.TextMuted
        else -> ChatColors.Primary
    }
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.3f), shape)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (status) {
                JobStatus.DONE -> Icon(Icons.Default.CheckCircle, null, tint = accent, modifier = Modifier.size(18.dp))
                JobStatus.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = accent, modifier = Modifier.size(18.dp))
                JobStatus.CANCELLED -> Icon(Icons.Default.Close, null, tint = accent, modifier = Modifier.size(18.dp))
                else -> CircularProgressIndicator(modifier = Modifier.size(16.dp), color = accent, strokeWidth = 2.dp)
            }
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = when (status) {
                    JobStatus.QUEUED -> "Waiting to start…"
                    JobStatus.RUNNING -> "Downloading"
                    JobStatus.DONE -> "Saved to Downloads/Lanv AI"
                    JobStatus.FAILED -> "Download failed"
                    JobStatus.CANCELLED -> "Download cancelled"
                },
                color = ChatColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (status == JobStatus.RUNNING && (job?.statusText?.isNotBlank() == true)) {
                Text(
                    text = job.statusText,
                    color = ChatColors.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }

        if (job?.isActive != false) {
            Spacer(modifier = Modifier.height(10.dp))
            val progress = job?.progress ?: -1
            if (progress in 0..100) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = ChatColors.Primary,
                    trackColor = ChatColors.Border
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = ChatColors.Primary,
                    trackColor = ChatColors.Border
                )
            }
        }

        if (status == JobStatus.FAILED && !job?.error.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = job?.error.orEmpty(),
                color = ChatColors.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (status) {
                JobStatus.QUEUED, JobStatus.RUNNING ->
                    SmallActionButton("Cancel", primary = false, onClick = onCancel)
                JobStatus.DONE -> {
                    val path = job?.savedPaths?.firstOrNull()
                    if (path != null) SmallActionButton("Open", primary = true) { onOpenFile(path) }
                    SmallActionButton("All downloads", primary = false, onClick = onOpenDownloads)
                }
                JobStatus.FAILED, JobStatus.CANCELLED ->
                    SmallActionButton("Try again", primary = true, onClick = onRetry)
            }
        }
    }
}

@Composable
private fun SmallActionButton(label: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                if (primary) Modifier.background(ChatColors.PrimaryGradient)
                else Modifier.background(ChatColors.Surface).border(1.dp, ChatColors.Border, shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (primary) Color.Black else ChatColors.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PreviewCard(message: ChatMessage.AssistantOptions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ChatColors.Surface)
            .border(
                width = 1.dp,
                color = ChatColors.Border,
                shape = RoundedCornerShape(16.dp)
            )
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
            if (!message.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = message.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    imageVector = Icons.Default.VideoLibrary,
                    contentDescription = null,
                    tint = ChatColors.Primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = message.title,
                color = ChatColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = message.subtitle.ifBlank { UrlExtractor.extractHost(message.resolvedUrl) },
                color = ChatColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ChatColors.Primary.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = message.platform,
                        color = ChatColors.Primary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                message.durationText?.takeIf { it.isNotBlank() }?.let { duration ->
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = duration,
                        color = ChatColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionRow(
    option: ChatOption,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) ChatColors.Primary.copy(alpha = 0.85f) else ChatColors.Border,
        label = "option-border"
    )
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) ChatColors.Primary.copy(alpha = 0.08f) else ChatColors.Surface,
        label = "option-background"
    )
    val shape = RoundedCornerShape(13.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    if (selected) ChatColors.Primary.copy(alpha = 0.16f)
                    else Color.White.copy(alpha = 0.04f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = optionIcon(option),
                contentDescription = null,
                tint = if (selected) ChatColors.Primary else ChatColors.TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                color = ChatColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(
                text = option.description,
                color = ChatColors.TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (selected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = ChatColors.Primary,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .border(1.dp, ChatColors.Border, CircleShape)
            )
        }
    }
}

@Composable
private fun DownloadButton(
    message: ChatMessage.AssistantOptions,
    onDownload: (String) -> Unit
) {
    val starting = message.downloadState == ChatDownloadState.STARTING
    val selected = message.options.firstOrNull { it.id == message.selectedOptionId }
    val label = when {
        selected?.isPhoto == true -> "Download Photo"
        selected?.isAudioOnly == true -> "Download MP3"
        else -> "Download ${selected?.label?.substringBefore(' ') ?: "Now"}"
    }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(ChatColors.PrimaryGradient)
            .clickable(enabled = !starting) { onDownload(message.id) },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (starting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    color = Color.Black,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (starting) "Starting download…" else label,
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun optionIcon(option: ChatOption): ImageVector {
    return when {
        option.isPhoto -> Icons.Default.Image
        option.isAudioOnly -> Icons.Default.MusicNote
        else -> Icons.Default.VideoLibrary
    }
}

@Composable
private fun Composer(
    input: String,
    isBusy: Boolean,
    canClear: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onHowItWorks: () -> Unit,
    onSupportedPlatforms: () -> Unit,
    onClearChat: () -> Unit
) {
    var plusMenuOpen by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val canSend = input.isNotBlank() && !isBusy
    val shape = RoundedCornerShape(30.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ChatColors.Background.copy(alpha = 0.98f),
                        ChatColors.Background
                    )
                )
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 14.dp)
            .padding(top = 4.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(shape)
                .background(ChatColors.Surface)
                .border(width = 1.dp, color = ChatColors.Border, shape = shape)
                .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box {
                IconButton(
                    onClick = { plusMenuOpen = true },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "More options",
                        tint = ChatColors.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                DropdownMenu(
                    expanded = plusMenuOpen,
                    onDismissRequest = { plusMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Paste from clipboard") },
                        leadingIcon = {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                        },
                        onClick = {
                            plusMenuOpen = false
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isBlank()) {
                                Toast.makeText(
                                    context,
                                    "Clipboard is empty",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                onInputChange(clip)
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("How it works") },
                        leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                        onClick = {
                            plusMenuOpen = false
                            onHowItWorks()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Supported platforms") },
                        leadingIcon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                        onClick = {
                            plusMenuOpen = false
                            onSupportedPlatforms()
                        }
                    )
                    if (canClear) {
                        DropdownMenuItem(
                            text = { Text("Clear conversation") },
                            leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                            onClick = {
                                plusMenuOpen = false
                                onClearChat()
                            }
                        )
                    }
                }
            }

            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp, vertical = 10.dp)
                    .onPreviewKeyEvent { event ->
                        // Hardware keyboards: Enter sends, Shift+Enter adds a new line.
                        if (event.key == Key.Enter && !event.isShiftPressed) {
                            if (event.type == KeyEventType.KeyDown && canSend) {
                                onSend()
                                focusManager.clearFocus()
                            }
                            true
                        } else {
                            false
                        }
                    },
                textStyle = TextStyle(
                    color = ChatColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                ),
                cursorBrush = SolidColor(ChatColors.Primary),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Send,
                    keyboardType = KeyboardType.Uri,
                    autoCorrect = false
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (canSend) {
                            onSend()
                            focusManager.clearFocus()
                        }
                    }
                ),
                decorationBox = { innerTextField ->
                    Box {
                        if (input.isBlank()) {
                            Text(
                                text = "Paste a video, reel or pin link…",
                                color = ChatColors.TextMuted,
                                fontSize = 15.sp,
                                maxLines = 2
                            )
                        }
                        innerTextField()
                    }
                }
            )

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSend) ChatColors.PrimaryGradient
                        else SolidColor(Color(0xFF2A2A2C))
                    )
                    .clickable(enabled = canSend) {
                        onSend()
                        focusManager.clearFocus()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = ChatColors.Primary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send",
                        tint = if (canSend) Color.Black else ChatColors.TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Lanv AI fetches only content you have the right to save.",
                color = ChatColors.TextMuted.copy(alpha = 0.9f),
                fontSize = 10.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(5.dp))
            Sparkle(
                modifier = Modifier.size(11.dp),
                color = ChatColors.Primary.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun Sparkle(modifier: Modifier, color: Color) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w / 2f, 0f)
            quadraticBezierTo(w / 2f, h / 2f, w, h / 2f)
            quadraticBezierTo(w / 2f, h / 2f, w / 2f, h)
            quadraticBezierTo(w / 2f, h / 2f, 0f, h / 2f)
            quadraticBezierTo(w / 2f, h / 2f, w / 2f, 0f)
            close()
        }
        drawPath(path = path, color = color)
    }
}
