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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurora.irc.IrcEvent
import com.aurora.irc.data.AuroraPrefs
import com.aurora.irc.data.PrefsRepository
import com.aurora.irc.data.ThemeMode
import com.aurora.irc.net.ChatViewModel
import com.aurora.irc.net.IrcForegroundService
import com.aurora.irc.net.IrcRepository
import com.aurora.irc.net.Phase
import com.aurora.irc.ui.channels.ChannelBrowserScreen
import com.aurora.irc.ui.chat.ChatScreen
import com.aurora.irc.ui.chat.WhoisSheet
import com.aurora.irc.ui.connect.ConnectScreen
import com.aurora.irc.ui.insights.DigestScreen
import com.aurora.irc.ui.insights.MediaGalleryScreen
import com.aurora.irc.ui.insights.MentionInboxScreen
import com.aurora.irc.ui.search.SearchScreen
import com.aurora.irc.ui.settings.SettingsScreen
import com.aurora.irc.ui.theme.AuroraTheme

private enum class Route { CHAT, SETTINGS, CHANNELS, SEARCH, MENTIONS, DIGEST, GALLERY }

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
        IrcRepository.onForeground()
    }

    override fun onPause() {
        IrcRepository.onBackground()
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
    val channelList by viewModel.channelList.collectAsState()
    val favorites by viewModel.favorites.collectAsState(initial = emptyList())
    val mentionInbox by viewModel.mentionInbox.collectAsState()
    val digest by viewModel.digest.collectAsState()
    val context = LocalContext.current
    val unreadMentions = mentionInbox.count { !it.read }

    var route by rememberSaveable { mutableStateOf(Route.CHAT) }
    var whois by remember { mutableStateOf<IrcEvent.Whois?>(null) }
    // (target, text, epochMillis) of a search result to scroll to, once.
    var focus by remember { mutableStateOf<Triple<String, String, Long>?>(null) }

    // Surface WHOIS results as a bottom sheet.
    LaunchedEffect(Unit) {
        viewModel.whois.collect { whois = it }
    }

    // Push highlight keywords into the repository so mentions honor them.
    LaunchedEffect(prefs.highlightKeywords) {
        IrcRepository.highlightKeywords = prefs.highlightKeywords
    }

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
            state.phase == Phase.CONNECT_FORM -> ConnectScreen(
                isConnecting = state.connection == ConnectionState.CONNECTING,
                initialNick = prefs.nick,
                initialChannel = prefs.channel,
                initialSaslAccount = prefs.saslAccount,
                initialSaslPassword = prefs.saslPassword,
                onConnect = { nick, channel, saslAccount, saslPassword ->
                    PrefsRepository.setIdentity(nick, channel)
                    PrefsRepository.setSasl(saslAccount, saslPassword)
                    context.startForegroundService(
                        Intent(context, IrcForegroundService::class.java),
                    )
                    viewModel.connect(nick, channel, saslAccount, saslPassword)
                },
            )

            route == Route.SETTINGS -> SettingsScreen(
                prefs = prefs,
                isConnected = state.phase == Phase.CHAT,
                onBack = { route = Route.CHAT },
                onThemeChange = PrefsRepository::setTheme,
                onAmoledChange = PrefsRepository::setAmoled,
                onDynamicColorChange = PrefsRepository::setDynamicColor,
                onImagePreviewsChange = PrefsRepository::setImagePreviews,
                onHighlightsChange = PrefsRepository::setHighlightKeywords,
                onDisconnect = {
                    viewModel.disconnect()
                    route = Route.CHAT
                },
            )

            route == Route.CHANNELS -> ChannelBrowserScreen(
                state = channelList,
                favorites = favorites.map { it.channel }.toSet(),
                onBack = { route = Route.CHAT },
                onSearch = { elist -> viewModel.requestChannelList(elist) },
                onJoin = { channel ->
                    viewModel.openChannel(channel)
                    route = Route.CHAT
                },
                onToggleFavorite = viewModel::toggleFavorite,
            )

            route == Route.SEARCH -> SearchScreen(
                onBack = { route = Route.CHAT },
                onSearch = viewModel::searchMessages,
                channels = channelList.items.map { it.channel to it.users },
                nicks = state.membersByTarget.values.flatten().map { it.nick }.distinct(),
                onOpenResult = { result ->
                    viewModel.openConversation(result.target)
                    focus = Triple(result.target, result.line.text, result.line.at.toEpochMilli())
                    route = Route.CHAT
                },
                onOpenChannel = { channel ->
                    viewModel.openChannel(channel)
                    route = Route.CHAT
                },
                onOpenNick = { nick ->
                    viewModel.openConversation(nick)
                    route = Route.CHAT
                },
            )

            route == Route.MENTIONS -> MentionInboxScreen(
                mentions = mentionInbox,
                onBack = { route = Route.CHAT },
                onMarkAllRead = viewModel::markAllMentionsRead,
                onOpen = { target ->
                    viewModel.openConversation(target)
                    route = Route.CHAT
                },
            )

            route == Route.DIGEST -> DigestScreen(
                entries = digest,
                onBack = { viewModel.clearDigest(); route = Route.CHAT },
                onOpen = { target ->
                    viewModel.openConversation(target)
                    viewModel.clearDigest()
                    route = Route.CHAT
                },
            )

            route == Route.GALLERY -> MediaGalleryScreen(
                target = state.currentTarget.orEmpty(),
                lines = state.currentLines,
                onBack = { route = Route.CHAT },
            )

            else -> ChatScreen(
                state = state,
                onSend = viewModel::sendInput,
                onSelectTarget = viewModel::selectTarget,
                onOpenSettings = { route = Route.SETTINGS },
                onOpenChannels = {
                    if (channelList.items.isEmpty()) viewModel.requestChannelList(">2")
                    route = Route.CHANNELS
                },
                onOpenSearch = { route = Route.SEARCH },
                onOpenMentions = { route = Route.MENTIONS },
                onOpenDigest = { route = Route.DIGEST },
                onOpenGallery = { route = Route.GALLERY },
                onWhois = viewModel::requestWhois,
                onRefreshMembers = viewModel::refreshMembers,
                onToggleReaction = viewModel::toggleReaction,
                onSetTopic = viewModel::setTopic,
                onLeaveTarget = viewModel::leaveTarget,
                onTyping = viewModel::sendTyping,
                onErrorShown = viewModel::clearError,
                unreadMentions = unreadMentions,
                hasDigest = digest.isNotEmpty(),
                focusText = focus?.takeIf { it.first == state.currentTarget }?.second,
                focusAtMillis = focus?.takeIf { it.first == state.currentTarget }?.third,
                onFocusConsumed = { focus = null },
                showImagePreviews = prefs.imagePreviews,
            )
        }

        whois?.let { result ->
            WhoisSheet(
                whois = result,
                onDismiss = { whois = null },
                onOpenDm = { nick ->
                    viewModel.openConversation(nick)
                    route = Route.CHAT
                },
            )
        }
    }
}
