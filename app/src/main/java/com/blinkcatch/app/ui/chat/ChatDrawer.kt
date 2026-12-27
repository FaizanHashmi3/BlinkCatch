package com.blinkcatch.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blinkcatch.app.R

@Composable
fun ChatDrawer(
    isUpdatingEngine: Boolean,
    isCheckingUpdate: Boolean,
    onNewChat: () -> Unit,
    onDownloads: () -> Unit,
    onHowItWorks: () -> Unit,
    onSupportedPlatforms: () -> Unit,
    onUpdateEngine: () -> Unit,
    onCheckForUpdates: () -> Unit,
    versionName: String
) {
    ModalDrawerSheet(
        modifier = Modifier.width(312.dp),
        drawerContainerColor = ChatColors.Background,
        drawerContentColor = ChatColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ChatColors.SurfaceElevated)
                        .border(
                            width = 1.dp,
                            color = ChatColors.Primary.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lanv_logo),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier
                            .fillMaxSize(0.78f)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "LANV AI",
                        color = ChatColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = "AI media downloader",
                        color = ChatColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            DrawerItem(
                icon = Icons.Default.AddComment,
                label = "New chat",
                onClick = onNewChat
            )
            DrawerItem(
                icon = Icons.Default.Folder,
                label = "Downloads",
                onClick = onDownloads
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = ChatColors.Border)
            Spacer(modifier = Modifier.height(12.dp))

            DrawerItem(
                icon = Icons.Default.Info,
                label = "How it works",
                onClick = onHowItWorks
            )
            DrawerItem(
                icon = Icons.Default.Link,
                label = "Supported platforms",
                onClick = onSupportedPlatforms
            )
            DrawerItem(
                icon = Icons.Default.SystemUpdate,
                label = if (isUpdatingEngine) "Updating download engine…" else "Update download engine",
                onClick = onUpdateEngine,
                enabled = !isUpdatingEngine,
                trailing = {
                    if (isUpdatingEngine) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = ChatColors.Primary,
                            strokeWidth = 2.dp
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.weight(1f))
            HorizontalDivider(color = ChatColors.Border)
            Spacer(modifier = Modifier.height(10.dp))

            DrawerItem(
                icon = Icons.Default.Download,
                label = if (isCheckingUpdate) "Checking for updates…" else "Check for app updates",
                onClick = onCheckForUpdates,
                enabled = !isCheckingUpdate,
                trailing = {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = ChatColors.Primary,
                            strokeWidth = 2.dp
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "LANV AI v$versionName",
                color = ChatColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Only download content you have the right to save.",
                color = ChatColors.TextMuted,
                fontSize = 10.5.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun DrawerItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) ChatColors.TextSecondary else ChatColors.TextMuted,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            color = if (enabled) ChatColors.TextPrimary else ChatColors.TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}
