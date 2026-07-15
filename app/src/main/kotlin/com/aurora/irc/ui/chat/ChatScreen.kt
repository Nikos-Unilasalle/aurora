package com.aurora.irc.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aurora.irc.ConnectionState
import com.aurora.irc.net.ChatUiState
import com.aurora.irc.ui.theme.AuroraPinkLight
import com.aurora.irc.ui.theme.AuroraTealLight
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: (text: String, replyTo: String?) -> Unit,
    onSelectTarget: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenMentions: () -> Unit,
    onOpenDigest: () -> Unit,
    onOpenGallery: () -> Unit,
    onWhois: (String) -> Unit,
    onRefreshMembers: (channel: String) -> Unit,
    onToggleReaction: (target: String, msgid: String, emoji: String) -> Unit,
    onSetTopic: (channel: String, topic: String) -> Unit,
    onLeaveTarget: (target: String) -> Unit,
    onTyping: (com.aurora.irc.TypingState) -> Unit,
    onErrorShown: () -> Unit,
    unreadMentions: Int = 0,
    hasDigest: Boolean = false,
    focusText: String? = null,
    focusAtMillis: Long? = null,
    onFocusConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
    showImagePreviews: Boolean = true,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isChannel = state.currentTarget?.startsWith("#") == true
    var menuOpen by remember { mutableStateOf(false) }
    val snackbarHost = remember { SnackbarHostState() }

    // Surface server/send errors as a transient snackbar, then clear.
    LaunchedEffect(state.lastError) {
        state.lastError?.let {
            snackbarHost.showSnackbar(it)
            onErrorShown()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isChannel,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(300.dp)) {
                MemberList(
                    channel = state.currentTarget.orEmpty(),
                    members = state.currentMembers,
                    onWhois = { nick ->
                        scope.launch { drawerState.close() }
                        onWhois(nick)
                    },
                    onRefresh = { state.currentTarget?.let(onRefreshMembers) },
                    modifier = Modifier.fillMaxHeight(),
                )
            }
        },
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHost) },
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    state.currentTarget ?: "Aurora",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    statusLabel(state),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor(state),
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = onOpenSearch) {
                                Icon(Icons.Filled.Search, contentDescription = "Rechercher")
                            }
                            IconButton(onClick = onOpenChannels) {
                                Icon(Icons.Filled.Explore, contentDescription = "Explorer")
                            }
                            if (isChannel) {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Filled.Group, contentDescription = "Membres")
                                }
                            }
                            OverflowMenu(
                                expanded = menuOpen,
                                onToggle = { menuOpen = it },
                                unreadMentions = unreadMentions,
                                hasDigest = hasDigest,
                                showGallery = isChannel,
                                currentTarget = state.currentTarget,
                                onOpenMentions = onOpenMentions,
                                onOpenDigest = onOpenDigest,
                                onOpenGallery = onOpenGallery,
                                onLeaveTarget = onLeaveTarget,
                                onOpenSettings = onOpenSettings,
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )
                    if (state.targets.size > 1) {
                        TargetChips(state, onSelectTarget)
                    }
                    if (isChannel && state.currentTopic != null) {
                        TopicBanner(
                            channel = state.currentTarget.orEmpty(),
                            topic = state.currentTopic.orEmpty(),
                            onSetTopic = onSetTopic,
                        )
                    }
                }
            },
        ) { padding ->
            ConversationView(
                lines = state.currentLines,
                enabled = state.connection == ConnectionState.CONNECTED,
                onSend = onSend,
                modifier = Modifier.padding(padding),
                showImagePreviews = showImagePreviews,
                nickSuggestions = state.currentMembers.map { it.nick },
                firstUnreadId = state.currentTarget?.let { state.firstUnreadId(it) },
                onToggleReaction = { msgid, emoji ->
                    state.currentTarget?.let { onToggleReaction(it, msgid, emoji) }
                },
                onTyping = onTyping,
                focusText = focusText,
                focusAtMillis = focusAtMillis,
                onFocusConsumed = onFocusConsumed,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopicBanner(
    channel: String,
    topic: String,
    onSetTopic: (String, String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember(topic) { mutableStateOf(topic) }

    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (editing) {
                androidx.compose.material3.OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Sujet") },
                    singleLine = false,
                )
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.TextButton(onClick = { editing = false; draft = topic }) {
                        Text("Annuler")
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        onSetTopic(channel, draft.trim()); editing = false
                    }) { Text("Enregistrer") }
                }
            } else {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        topic,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clickable { expanded = !expanded },
                    )
                    IconButton(onClick = { editing = true }) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = "Modifier le sujet",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    expanded: Boolean,
    onToggle: (Boolean) -> Unit,
    unreadMentions: Int,
    hasDigest: Boolean,
    showGallery: Boolean,
    currentTarget: String?,
    onOpenMentions: () -> Unit,
    onOpenDigest: () -> Unit,
    onOpenGallery: () -> Unit,
    onLeaveTarget: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    BadgedBox(
        badge = { if (unreadMentions > 0) Badge { Text("$unreadMentions") } },
    ) {
        IconButton(onClick = { onToggle(true) }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Plus")
        }
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { onToggle(false) }) {
        DropdownMenuItem(
            text = {
                val label = if (unreadMentions > 0) "Mentions ($unreadMentions)" else "Mentions"
                Text(label)
            },
            onClick = { onToggle(false); onOpenMentions() },
        )
        if (hasDigest) {
            DropdownMenuItem(
                text = { Text("Pendant ton absence") },
                onClick = { onToggle(false); onOpenDigest() },
            )
        }
        if (showGallery) {
            DropdownMenuItem(
                text = { Text("Galerie média") },
                onClick = { onToggle(false); onOpenGallery() },
            )
        }
        if (currentTarget != null) {
            val isChannel = currentTarget.startsWith("#")
            DropdownMenuItem(
                text = { Text(if (isChannel) "Quitter $currentTarget" else "Fermer la conversation") },
                onClick = { onToggle(false); onLeaveTarget(currentTarget) },
            )
        }
        DropdownMenuItem(
            text = { Text("Réglages") },
            onClick = { onToggle(false); onOpenSettings() },
        )
    }
}

@Composable
private fun TargetChips(state: ChatUiState, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        state.targets.forEach { target ->
            val selected = target == state.currentTarget
            FilterChip(
                selected = selected,
                onClick = { onSelect(target) },
                label = { Text(target) },
                shape = RoundedCornerShape(16.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = nickPastelEdge(target),
                    selectedLabelColor = Color(0xFF241F35),
                    containerColor = nickPastel(target).copy(alpha = 0.5f),
                ),
            )
        }
    }
}

private fun statusLabel(state: ChatUiState): String {
    val typing = state.currentTyping
    if (typing.isNotEmpty()) return typingLabel(typing)
    val members = state.currentTarget?.let { state.memberCount(it) }
    return when (state.connection) {
        ConnectionState.CONNECTED ->
            if (members != null) "$members membres" else "connecté"
        ConnectionState.CONNECTING -> "connexion…"
        ConnectionState.RECONNECTING -> "reconnexion…"
        ConnectionState.REGISTERING -> "enregistrement…"
        ConnectionState.DISCONNECTED -> "hors ligne"
    }
}

@Composable
private fun statusColor(state: ChatUiState): Color = when (state.connection) {
    ConnectionState.CONNECTED -> AuroraTealLight
    ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.outline
    else -> AuroraPinkLight
}

private fun typingLabel(nicks: List<String>): String = when (nicks.size) {
    1 -> "${nicks[0]} écrit…"
    2 -> "${nicks[0]} et ${nicks[1]} écrivent…"
    else -> "${nicks.size} personnes écrivent…"
}
