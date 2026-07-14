package com.aurora.irc.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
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
    onSend: (String) -> Unit,
    onSelectTarget: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChannels: () -> Unit,
    onOpenSearch: () -> Unit,
    onWhois: (String) -> Unit,
    modifier: Modifier = Modifier,
    showImagePreviews: Boolean = true,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isChannel = state.currentTarget?.startsWith("#") == true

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
                    modifier = Modifier.fillMaxHeight(),
                )
            }
        },
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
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
                            IconButton(onClick = onOpenSettings) {
                                Icon(Icons.Filled.Settings, contentDescription = "Réglages")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )
                    if (state.targets.size > 1) {
                        TargetChips(state, onSelectTarget)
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
            )
        }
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
