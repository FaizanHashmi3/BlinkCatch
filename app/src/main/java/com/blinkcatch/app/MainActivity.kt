package com.blinkcatch.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blinkcatch.app.ui.chat.ChatDrawer
import com.blinkcatch.app.ui.chat.ChatScreen
import com.blinkcatch.app.ui.chat.ChatViewModel
import com.blinkcatch.app.ui.chat.DownloadsPane
import com.blinkcatch.app.ui.theme.BlinkCatchTheme
import com.blinkcatch.app.utils.DownloadFileManager
import com.blinkcatch.app.utils.DownloadedMediaItem
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            BlinkCatchTheme(darkTheme = true, dynamicColor = false) {
                MainAppScreen()
            }
        }
    }

    @Composable
    fun MainAppScreen() {
        val context = LocalContext.current
        val chatViewModel: ChatViewModel = viewModel()
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()

        var showDownloads by rememberSaveable { mutableStateOf(false) }
        var downloadedFiles by remember { mutableStateOf(listOf<DownloadedMediaItem>()) }
        var isUpdatingEngine by remember { mutableStateOf(false) }

        fun refreshFiles() {
            downloadedFiles = DownloadFileManager.getDownloadedFiles()
        }

        LaunchedEffect(showDownloads) {
            if (showDownloads) refreshFiles()
        }

        val permissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted) {
                Toast.makeText(
                    context,
                    "Notification permission is needed for download progress",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        fun updateEngine() {
            if (isUpdatingEngine) return
            isUpdatingEngine = true
            lifecycleScope.launch {
                try {
                    val status = withContext(Dispatchers.IO) {
                        BlinkCatchApp.ensureInitialized(applicationContext)
                        YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                    }
                    Toast.makeText(context, "Engine updated: $status", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        "Update failed: ${e.message ?: "unknown error"}",
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    isUpdatingEngine = false
                }
            }
        }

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
                        refreshFiles()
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
                    onGetApp = {
                        scope.launch { drawerState.close() }
                        openReleasePage(context)
                    }
                )
            }
        ) {
            if (showDownloads) {
                DownloadsPane(
                    files = downloadedFiles,
                    onBack = { showDownloads = false },
                    onRefresh = { refreshFiles() },
                    onOpen = { item -> DownloadFileManager.openFile(context, item.file) },
                    onShare = { item -> DownloadFileManager.shareFile(context, item.file) },
                    onDelete = { item ->
                        DownloadFileManager.deleteFile(context, item.file)
                        refreshFiles()
                    }
                )
            } else {
                ChatScreen(
                    viewModel = chatViewModel,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onProfileClick = { scope.launch { drawerState.open() } },
                    onOpenDownloads = {
                        refreshFiles()
                        showDownloads = true
                    },
                    onGetApp = { openReleasePage(context) }
                )
            }
        }
    }

    private fun openReleasePage(context: android.content.Context) {
        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://github.com/FaizanHashmi3/BlinkCatch/releases/tag/v1.0.0")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Could not open the download page", Toast.LENGTH_SHORT).show()
        }
    }
}
