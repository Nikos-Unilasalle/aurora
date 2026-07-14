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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurora.irc.data.AuroraPrefs
import com.aurora.irc.data.PrefsRepository
import com.aurora.irc.data.ThemeMode
import com.aurora.irc.net.ChatViewModel
import com.aurora.irc.net.IrcForegroundService
import com.aurora.irc.net.IrcRepository
import com.aurora.irc.net.Phase
import com.aurora.irc.ui.chat.ChatScreen
import com.aurora.irc.ui.connect.ConnectScreen
import com.aurora.irc.ui.settings.SettingsScreen
import com.aurora.irc.ui.theme.AuroraTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        setContent { AuroraApp() }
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
    val prefs by PrefsRepository.flow.collectAsState(initial = AuroraPrefs())
    val context = LocalContext.current
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val darkTheme = when (prefs.theme) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    AuroraTheme(
        darkTheme = darkTheme,
        dynamicColor = prefs.dynamicColor,
        amoled = prefs.amoled,
    ) {
        when {
            showSettings -> SettingsScreen(
                prefs = prefs,
                isConnected = state.phase == Phase.CHAT,
                onBack = { showSettings = false },
                onThemeChange = PrefsRepository::setTheme,
                onAmoledChange = PrefsRepository::setAmoled,
                onDynamicColorChange = PrefsRepository::setDynamicColor,
                onImagePreviewsChange = PrefsRepository::setImagePreviews,
                onDisconnect = {
                    viewModel.disconnect()
                    showSettings = false
                },
            )

            state.phase == Phase.CONNECT_FORM -> ConnectScreen(
                isConnecting = state.connection == ConnectionState.CONNECTING,
                initialNick = prefs.nick,
                initialChannel = prefs.channel,
                onConnect = { nick, channel ->
                    PrefsRepository.setIdentity(nick, channel)
                    // The service pins the process so the socket survives backgrounding.
                    context.startForegroundService(
                        Intent(context, IrcForegroundService::class.java),
                    )
                    viewModel.connect(nick, channel)
                },
            )

            else -> ChatScreen(
                state = state,
                onSend = viewModel::send,
                onSelectTarget = viewModel::selectTarget,
                onOpenSettings = { showSettings = true },
                showImagePreviews = prefs.imagePreviews,
            )
        }
    }
}
