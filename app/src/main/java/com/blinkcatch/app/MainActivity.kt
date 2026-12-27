package com.blinkcatch.app

import android.Manifest
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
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
import com.blinkcatch.app.ui.chat.ChatColors
import com.blinkcatch.app.ui.chat.ChatDrawer
import com.blinkcatch.app.ui.chat.ChatScreen
import com.blinkcatch.app.ui.chat.ChatViewModel
import com.blinkcatch.app.ui.chat.DownloadsPane
import com.blinkcatch.app.ui.chat.HistoryRow
import com.blinkcatch.app.ui.chat.buildDownloadRows
import com.blinkcatch.app.ui.theme.LanvAITheme
import com.blinkcatch.app.utils.AppUpdater
import com.blinkcatch.app.utils.DeepLink
import com.blinkcatch.app.utils.DeepLinkRequest
import com.blinkcatch.app.utils.DownloadFileManager
import com.blinkcatch.app.utils.DownloadHistory
import com.blinkcatch.app.utils.DownloadedMediaItem
import com.blinkcatch.app.utils.HistoryEntry
import com.blinkcatch.app.utils.StorageAccess
import com.blinkcatch.app.utils.UpdateInfo
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    /** Link handed over by the website (lanvai://download?...), consumed once by the chat. */
    private var pendingLink by mutableStateOf<DeepLinkRequest?>(null)

    /** In-app update: the download being fetched, and an APK waiting for install permission. */
    private var updateDownloadId = -1L
    private var updateApk: File? = null
    private var installAfterPermission = false

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id == -1L || id != updateDownloadId) return
            updateDownloadId = -1L
            if (AppUpdater.isDownloadSuccessful(context, id)) {
                installUpdate()
            } else {
                Toast.makeText(context, "Update download failed. Check your connection and try again.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        ContextCompat.registerReceiver(
            this,
            updateReceiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )

        // Only on a fresh start; after rotation the same intent would otherwise be replayed.
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            LanvAITheme {
                MainAppScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from "Install unknown apps" settings: finish installing if allowed now.
        if (installAfterPermission && AppUpdater.canInstall(this)) {
            installAfterPermission = false
            installUpdate()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(updateReceiver) }
        super.onDestroy()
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

    private fun startUpdateDownload(info: UpdateInfo) {
        updateApk = AppUpdater.apkFile(this, info.version)
        updateDownloadId = runCatching { AppUpdater.startDownload(this, info) }.getOrDefault(-1L)
        val message = if (updateDownloadId != -1L) {
            "Downloading LANV AI v${info.version}… you'll be asked to install it"
        } else {
            "Couldn't start the update download"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        if (updateDownloadId != -1L) watchUpdateDownload(updateDownloadId)
    }

    /**
     * Android 14+ doesn't reliably deliver DownloadManager's completion broadcast to apps, so the
     * download is also polled while LANV AI is open. Whichever notices first triggers the install.
     */
    private fun watchUpdateDownload(id: Long) {
        lifecycleScope.launch {
            while (updateDownloadId == id) {
                delay(1000)
                when (withContext(Dispatchers.IO) { AppUpdater.downloadStatus(this@MainActivity, id) }) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        if (updateDownloadId == id) {
                            updateDownloadId = -1L
                            installUpdate()
                        }
                    }
                    DownloadManager.STATUS_FAILED, null -> {
                        if (updateDownloadId == id) {
                            updateDownloadId = -1L
                            Toast.makeText(this@MainActivity, "Update download failed. Check your connection and try again.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun installUpdate() {
        val apk = updateApk ?: return
        if (!AppUpdater.canInstall(this)) {
            installAfterPermission = true
            Toast.makeText(this, "Allow LANV AI to install updates, then come back", Toast.LENGTH_LONG).show()
            AppUpdater.openInstallPermissionSettings(this)
            return
        }
        if (!AppUpdater.install(this, apk)) {
            Toast.makeText(this, "Couldn't open the installer", Toast.LENGTH_LONG).show()
        }
    }

    @Composable
    private fun MainAppScreen() {
        val context = LocalContext.current
        val chatViewModel: ChatViewModel = viewModel()
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val jobs by DownloadTracker.jobs.collectAsState()
        val history by DownloadHistory.entries.collectAsState()
        val autoDownload by chatViewModel.autoDownload.collectAsState()

        var showDownloads by rememberSaveable { mutableStateOf(false) }
        var rows by remember { mutableStateOf(listOf<HistoryRow>()) }
        var orphans by remember { mutableStateOf(listOf<DownloadedMediaItem>()) }
        var isUpdatingEngine by remember { mutableStateOf(false) }
        var isCheckingUpdate by remember { mutableStateOf(false) }
        var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
        var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
        var rowToDelete by remember { mutableStateOf<HistoryRow?>(null) }
        var orphanToDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }
        var confirmClearHistory by remember { mutableStateOf(false) }

        fun refreshRows() {
            scope.launch {
                val (newRows, newOrphans) = withContext(Dispatchers.IO) { buildDownloadRows(DownloadHistory.entries.value) }
                rows = newRows
                orphans = newOrphans
            }
        }

        LaunchedEffect(showDownloads, history) {
            if (showDownloads) refreshRows()
        }

        val notificationPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted) {
                Toast.makeText(context, "You'll still see progress inside LANV AI", Toast.LENGTH_SHORT).show()
            }
        }

        val storagePermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            val action = pendingAction
            pendingAction = null
            if (granted) {
                action?.invoke()
            } else {
                Toast.makeText(context, "Storage access is needed to save files to Downloads", Toast.LENGTH_LONG).show()
            }
        }

        /** Runs [action] once saving to Downloads is allowed (Android 10 and older ask first). */
        fun withStorage(action: () -> Unit) {
            if (StorageAccess.needsPermission(context)) {
                pendingAction = action
                storagePermission.launch(StorageAccess.PERMISSION)
            } else {
                action()
            }
        }

        fun checkForUpdate(userInitiated: Boolean) {
            if (isCheckingUpdate) return
            isCheckingUpdate = true
            scope.launch {
                val latest = withContext(Dispatchers.IO) { AppUpdater.fetchLatest() }
                isCheckingUpdate = false
                when {
                    latest == null -> if (userInitiated) {
                        Toast.makeText(context, "Couldn't check for updates. Check your internet connection.", Toast.LENGTH_LONG).show()
                    }
                    AppUpdater.isNewer(latest.version, BuildConfig.VERSION_NAME) -> availableUpdate = latest
                    userInitiated -> Toast.makeText(
                        context,
                        "You're on the latest version (v${BuildConfig.VERSION_NAME})",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (AppUpdater.isAutoCheckDue(context)) checkForUpdate(userInitiated = false)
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

        // One-tap: once a link is understood the download starts on its own.
        LaunchedEffect(autoDownload) {
            val messageId = autoDownload ?: return@LaunchedEffect
            chatViewModel.consumeAutoDownload()
            withStorage { chatViewModel.startDownload(messageId) }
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

        fun retry(entry: HistoryEntry) = withStorage {
            runCatching {
                DownloadService.startDownload(
                    context = context,
                    url = entry.sourceUrl,
                    formatSpec = entry.formatSpec,
                    title = entry.title,
                    isAudio = entry.isAudio,
                    sourceUrl = entry.sourceUrl
                )
            }.onSuccess {
                DownloadHistory.remove(entry.id)
                Toast.makeText(context, "Retrying…", Toast.LENGTH_SHORT).show()
            }
        }

        fun copyLink(url: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Link", url))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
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
                    isCheckingUpdate = isCheckingUpdate,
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
                    onCheckForUpdates = { checkForUpdate(userInitiated = true) },
                    versionName = BuildConfig.VERSION_NAME
                )
            }
        ) {
            if (showDownloads) {
                DownloadsPane(
                    rows = rows,
                    orphans = orphans,
                    jobs = jobs,
                    onBack = { showDownloads = false },
                    onClearHistory = { confirmClearHistory = true },
                    onOpen = { path -> DownloadFileManager.openFile(context, File(path)) },
                    onShare = { path -> DownloadFileManager.shareFile(context, File(path)) },
                    onCopyLink = { url -> copyLink(url) },
                    onRetry = { entry -> retry(entry) },
                    onDelete = { row -> rowToDelete = row },
                    onDeleteOrphan = { item -> orphanToDelete = item },
                    onCancelJob = { jobId -> DownloadService.cancel(context, jobId) }
                )
            } else {
                ChatScreen(
                    viewModel = chatViewModel,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onOpenDownloads = { showDownloads = true },
                    onDownload = { messageId, optionId -> withStorage { chatViewModel.startDownload(messageId, optionId) } },
                    onOpenFile = { path -> DownloadFileManager.openFile(context, File(path)) },
                    onCancelJob = { jobId -> DownloadService.cancel(context, jobId) }
                )
            }
        }

        availableUpdate?.let { info ->
            ConfirmDialog(
                title = "Update available",
                text = "LANV AI v${info.version} is ready (you have v${BuildConfig.VERSION_NAME}). Update now? Your downloads stay as they are.",
                confirmLabel = "Update",
                dismissLabel = "Later",
                destructive = false,
                onConfirm = {
                    availableUpdate = null
                    startUpdateDownload(info)
                },
                onDismiss = { availableUpdate = null }
            )
        }

        rowToDelete?.let { row ->
            val hasFile = row.existingPath != null
            ConfirmDialog(
                title = if (hasFile) "Delete this download?" else "Remove from history?",
                text = if (hasFile) "“${row.entry.title}” will be deleted from your phone and removed from history."
                else "“${row.entry.title}” will be removed from your download history.",
                confirmLabel = if (hasFile) "Delete" else "Remove",
                onConfirm = {
                    rowToDelete = null
                    row.existingPath?.let { DownloadFileManager.deleteFile(context, File(it)) }
                    DownloadHistory.remove(row.entry.id)
                },
                onDismiss = { rowToDelete = null }
            )
        }

        orphanToDelete?.let { item ->
            ConfirmDialog(
                title = "Delete this file?",
                text = "“${item.name}” will be removed from your phone.",
                confirmLabel = "Delete",
                onConfirm = {
                    orphanToDelete = null
                    DownloadFileManager.deleteFile(context, item.file)
                    refreshRows()
                },
                onDismiss = { orphanToDelete = null }
            )
        }

        if (confirmClearHistory) {
            ConfirmDialog(
                title = "Clear download history?",
                text = "This clears the list of links. Your downloaded files stay on your phone.",
                confirmLabel = "Clear",
                onConfirm = {
                    confirmClearHistory = false
                    DownloadHistory.clearFinished()
                },
                onDismiss = { confirmClearHistory = false }
            )
        }
    }

    @Composable
    private fun ConfirmDialog(
        title: String,
        text: String,
        confirmLabel: String,
        dismissLabel: String = "Cancel",
        destructive: Boolean = true,
        onConfirm: () -> Unit,
        onDismiss: () -> Unit
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = ChatColors.SurfaceElevated,
            title = { Text(title, color = ChatColors.TextPrimary) },
            text = { Text(text, color = ChatColors.TextSecondary) },
            confirmButton = {
                TextButton(onClick = onConfirm) {
                    Text(confirmLabel, color = if (destructive) ChatColors.Error else ChatColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(dismissLabel, color = ChatColors.TextPrimary) }
            }
        )
    }
}
