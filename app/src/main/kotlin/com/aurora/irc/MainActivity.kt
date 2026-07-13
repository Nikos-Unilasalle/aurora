package com.aurora.irc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurora.irc.net.ChatViewModel
import com.aurora.irc.net.Phase
import com.aurora.irc.ui.chat.ChatScreen
import com.aurora.irc.ui.connect.ConnectScreen
import com.aurora.irc.ui.theme.AuroraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // Aurora leads with its bright multicolor light theme; dynamic
            // Material You and dark mode become user options later.
            AuroraTheme(darkTheme = false, dynamicColor = false) {
                AuroraApp()
            }
        }
    }
}

@Composable
private fun AuroraApp(viewModel: ChatViewModel = viewModel()) {
    val state by viewModel.ui.collectAsState()

    when (state.phase) {
        Phase.CONNECT_FORM -> ConnectScreen(
            isConnecting = state.connection == ConnectionState.CONNECTING,
            onConnect = viewModel::connect,
        )
        Phase.CHAT -> ChatScreen(
            state = state,
            onSend = viewModel::send,
            onSelectTarget = viewModel::selectTarget,
        )
    }
}
