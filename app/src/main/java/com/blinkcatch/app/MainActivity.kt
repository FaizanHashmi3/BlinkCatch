package com.blinkcatch.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blinkcatch.app.service.DownloadService
import com.blinkcatch.app.service.DownloadTracker
import com.blinkcatch.app.service.EngineLock
import com.blinkcatch.app.service.JobStatus
import com.blinkcatch.app.ui.chat.ChatColors
import com.blinkcatch.app.ui.chat.ChatDrawer
import com.blinkcatch.app.ui.chat.ChatScreen
import com.blinkcatch.app.ui.chat.ChatViewModel
import com.blinkcatch.app.ui.chat.DownloadsPane
import com.blinkcatch.app.ui.theme.LanvAITheme
import com.blinkcatch.app.utils.DeepLink
import com.blinkcatch.app.utils.DeepLinkRequest
import com.blinkcatch.app.utils.DownloadFileManager
import com.blinkcatch.app.utils.DownloadedMediaItem
import com.blinkcatch.app.utils.StorageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    companion object {
        const val RELEASES_URL = "https://github.com/FaizanHashmi3/BlinkCatch/releases/latest"
    }

    /** Link handed over by the website (lanvai://download?...), consumed once by the chat. */
    private var pendingLink by mutableStateOf<DeepLinkRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        // Only on a fresh start; after rotation the same intent would otherwise be replayed.
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            LanvAITheme {
                MainAppScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            DeepLink.parse(intent.dataString)?.let { pendingLink = it }
        }
    }

    @Composable
    private fun MainAppScreen() {
        val context = LocalContext.current
        val chatViewModel: ChatViewModel = viewModel()
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val jobs by DownloadTracker.jobs.collectAsState()

        var showDownloads by rememberSaveable { mutableStateOf(false) }
        var downloadedFiles by remember { mutableStateOf(listOf<DownloadedMediaItem>()) }
        var isUpdatingEngine by remember { mutableStateOf(false) }
        var pendingDownloadId by remember { mutableStateOf<String?>(null) }
        var fileToDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }

        fun refreshFiles() {
            scope.launch {
                downloadedFiles = withContext(Dispatchers.IO) { DownloadFileManager.getDownloadedFiles() }
            }
        }

        val finishedCount = jobs.values.count { it.status == JobStatus.DONE }
        LaunchedEffect(showDownloads, finishedCount) {
            if (showDownloads) refreshFiles()
        }

        val incomingLink = pendingLink
        LaunchedEffect(incomingLink) {
            if (incomingLink == null) return@LaunchedEffect
            // Do all the work before clearing the key: clearing it restarts (cancels) this effect.
            chatViewModel.openExternalLink(incomingLink.url, incomingLink.quality)
            showDownloads = false
            scope.launch { drawerState.close() }
            pendingLink = null
        }

        val notificationPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted) {
                Toast.makeText(context, "You'll still see progress inside Lanv AI", Toast.LENGTH_SHORT).show()
            }
        }

        val storagePermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            val messageId = pendingDownloadId
            pendingDownloadId = null
            if (granted && messageId != null) {
                chatViewModel.startDownload(messageId)
            } else if (!granted) {
                Toast.makeText(context, "Storage access is needed to save files to Downloads", Toast.LENGTH_LONG).show()
            }
        }

        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        fun requestDownload(messageId: String) {
            if (StorageAccess.needsPermission(context)) {
                pendingDownloadId = messageId
                storagePermission.launch(StorageAccess.PERMISSION)
            } else {
                chatViewModel.startDownload(messageId)
            }
        }

        fun updateEngine() {
            if (isUpdatingEngine) return
            isUpdatingEngine = true
            scope.launch {
                val message = try {
                    val updated = withContext(Dispatchers.IO) {
                        BlinkCatchApp.ensureInitialized(applicationContext)
                        EngineLock.update(applicationContext)
                    }
                    val version = withContext(Dispatchers.IO) { EngineLock.versionName(applicationContext) }
                    if (updated) "Download engine updated${version?.let { " to $it" } ?: ""}"
                    else "Download engine is already up to date"
                } catch (e: Exception) {
                    "Couldn't update right now. Check your internet connection."
                }
                isUpdatingEngine = false
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }

        // On the chat screen, Back backgrounds the app instead of destroying it, so the
        // conversation survives (Android otherwise finishes it when opened from a link).
        BackHandler(enabled = !drawerState.isOpen && !showDownloads) { moveTaskToBack(true) }
        BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
        BackHandler(enabled = showDownloads && !drawerState.isOpen) { showDownloads = false }

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            scrimColor = Color.Black.copy(alpha = 0.65f),
            drawerContent = {
                ChatDrawer(
                    isUpdatingEngine = isUpdatingEngine,
                    onNewChat = {
                        scope.launch { drawerState.close() }
                        showDownloads = false
                        chatViewModel.newChat()
                    },
                    onDownloads = {
                        scope.launch { drawerState.close() }
                        showDownloads = true
                    },
                    onHowItWorks = {
                        scope.launch { drawerState.close() }
                        showDownloads = false
                        chatViewModel.showHowItWorks()
                    },
                    onSupportedPlatforms = {
                        scope.launch { drawerState.close() }
                        showDownloads = false
                        chatViewModel.showSupportedPlatforms()
                    },
                    onUpdateEngine = { updateEngine() },
                    onCheckForUpdates = {
                        scope.launch { drawerState.close() }
                        openUrl(context, RELEASES_URL)
                    },
                    versionName = BuildConfig.VERSION_NAME
                )
            }
        ) {
            if (showDownloads) {
                DownloadsPane(
                    files = downloadedFiles,
                    activeJobs = jobs.values.filter { it.isActive },
                    onBack = { showDownloads = false },
                    onRefresh = { refreshFiles() },
                    onOpen = { item -> DownloadFileManager.openFile(context, item.file) },
                    onShare = { item -> DownloadFileManager.shareFile(context, item.file) },
                    onDelete = { item -> fileToDelete = item },
                    onCancelJob = { jobId -> DownloadService.cancel(context, jobId) }
                )
            } else {
                ChatScreen(
                    viewModel = chatViewModel,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onOpenDownloads = { showDownloads = true },
                    onDownload = { messageId -> requestDownload(messageId) },
                    onOpenFile = { path -> DownloadFileManager.openFile(context, File(path)) },
                    onCancelJob = { jobId -> DownloadService.cancel(context, jobId) }
                )
            }
        }

        fileToDelete?.let { item ->
            AlertDialog(
                onDismissRequest = { fileToDelete = null },
                containerColor = ChatColors.SurfaceElevated,
                title = { Text("Delete this file?", color = ChatColors.TextPrimary) },
                text = { Text("“${item.name}” will be removed from your phone.", color = ChatColors.TextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        fileToDelete = null
                        DownloadFileManager.deleteFile(context, item.file)
                        refreshFiles()
                    }) { Text("Delete", color = ChatColors.Error) }
                },
                dismissButton = {
                    TextButton(onClick = { fileToDelete = null }) { Text("Cancel", color = ChatColors.TextPrimary) }
                }
            )
        }
    }

    private fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "No browser found to open the link", Toast.LENGTH_SHORT).show()
        }
    }
}
