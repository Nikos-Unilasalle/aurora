package com.aurora.irc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurora.irc.net.ChatViewModel
import com.aurora.irc.net.IrcForegroundService
import com.aurora.irc.net.IrcRepository
import com.aurora.irc.net.Phase
import com.aurora.irc.ui.chat.ChatScreen
import com.aurora.irc.ui.connect.ConnectScreen
import com.aurora.irc.ui.theme.AuroraTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        setContent {
            // Aurora leads with its bright multicolor light theme; dynamic
            // Material You and dark mode become user options later.
            AuroraTheme(darkTheme = false, dynamicColor = false) {
                AuroraApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        IrcRepository.isAppVisible = true
    }

    override fun onPause() {
        IrcRepository.isAppVisible = false
        super.onPause()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun AuroraApp(viewModel: ChatViewModel = viewModel()) {
    val state by viewModel.ui.collectAsState()
    val context = LocalContext.current

    when (state.phase) {
        Phase.CONNECT_FORM -> ConnectScreen(
            isConnecting = state.connection == ConnectionState.CONNECTING,
            onConnect = { nick, channel ->
                // The service pins the process so the socket survives backgrounding.
                context.startForegroundService(
                    Intent(context, IrcForegroundService::class.java),
                )
                viewModel.connect(nick, channel)
            },
        )
        Phase.CHAT -> ChatScreen(
            state = state,
            onSend = viewModel::send,
            onSelectTarget = viewModel::selectTarget,
        )
    }
}
