package com.aurora.irc.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aurora.irc.ConnectionState
import com.aurora.irc.net.ChatUiState
import com.aurora.irc.ui.theme.AuroraPinkLight
import com.aurora.irc.ui.theme.AuroraTealLight
import com.aurora.irc.ui.theme.AuroraVioletLight
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

/** Gradient used for the user's own bubbles — Aurora's signature. */
private val SelfBubbleBrush = Brush.linearGradient(
    listOf(AuroraTealLight, AuroraVioletLight),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: (String) -> Unit,
    onSelectTarget: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val lines = state.currentLines

    LaunchedEffect(state.currentTarget, lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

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
        Column(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(lines, key = { it.id }) { line ->
                    if (line.isSystem) SystemLine(line) else MessageBubble(line)
                }
            }
            MessageInput(onSend = onSend, enabled = state.connection == ConnectionState.CONNECTED)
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

@Composable
private fun MessageBubble(line: ChatLine) {
    val alignment = if (line.isSelf) Alignment.End else Alignment.Start
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (line.isSelf) 18.dp else 4.dp,
        bottomEnd = if (line.isSelf) 4.dp else 18.dp,
    )

    Column(Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (!line.isSelf) {
            Text(
                line.sender,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = nickColor(line.sender, darkTheme = false),
                modifier = Modifier.padding(start = 14.dp, bottom = 2.dp),
            )
        }
        val bubbleModifier = Modifier
            .widthIn(max = 300.dp)
            .background(
                brush =
                    if (line.isSelf) SelfBubbleBrush
                    else Brush.linearGradient(
                        listOf(nickPastel(line.sender), nickPastel(line.sender)),
                    ),
                shape = shape,
            )
        val textColor = if (line.isSelf) Color.White else Color(0xFF241F35)

        Box(bubbleModifier) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val body = if (line.isAction) "✳ ${line.sender} ${line.text}" else line.text
                Text(body, color = textColor, style = MaterialTheme.typography.bodyLarge)
                Text(
                    timeFmt.format(line.at),
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SystemLine(line: ChatLine) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            line.text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun MessageInput(onSend: (String) -> Unit, enabled: Boolean) {
    var text by rememberSaveable { mutableStateOf("") }

    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (enabled) "Message" else "Connexion…") },
                enabled = enabled,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                maxLines = 5,
            )
            IconButton(
                enabled = enabled,
                onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) {
                        onSend(trimmed)
                        text = ""
                    }
                },
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Envoyer",
                    tint = if (enabled) AuroraPinkLight else MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private fun statusLabel(state: ChatUiState): String {
    val typing = state.currentTyping
    if (typing.isNotEmpty()) return typingLabel(typing)
    val members = state.currentTarget?.let { state.memberCount[it] }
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
