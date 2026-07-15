package com.aurora.irc.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.aurora.irc.TypingState
import com.aurora.irc.ui.theme.AuroraPinkLight
import com.aurora.irc.ui.theme.AuroraSun
import com.aurora.irc.ui.theme.AuroraTealLight
import com.aurora.irc.ui.theme.AuroraVioletLight
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

private val SelfBubbleBrush = Brush.linearGradient(listOf(AuroraTealLight, AuroraVioletLight))
private val InkOnPastel = Color(0xFF241F35)
private val QUICK_REACTIONS = listOf("👍", "❤️", "😂", "🎉", "👀")

/**
 * One conversation: scrolling message list + input bar.
 * Shared between the full-screen chat and the notification bubble.
 */
@Composable
fun ConversationView(
    lines: List<ChatLine>,
    enabled: Boolean,
    onSend: (text: String, replyToMsgid: String?) -> Unit,
    modifier: Modifier = Modifier,
    showImagePreviews: Boolean = true,
    nickSuggestions: List<String> = emptyList(),
    firstUnreadId: Long? = null,
    onToggleReaction: (msgid: String, emoji: String) -> Unit = { _, _ -> },
    onTyping: (TypingState) -> Unit = {},
    focusText: String? = null,
    focusAtMillis: Long? = null,
    onFocusConsumed: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    var replyingTo by remember { mutableStateOf<ChatLine?>(null) }
    var highlightId by remember { mutableStateOf<Long?>(null) }

    // Resolve reply targets and reaction lookups by msgid.
    val byMsgid = remember(lines) { lines.mapNotNull { l -> l.msgid?.let { it to l } }.toMap() }

    // Auto-scroll to newest, unless a search focus is pending.
    LaunchedEffect(lines.size) {
        if (focusText == null && lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    // Jump to and flash a message opened from search.
    LaunchedEffect(focusText, focusAtMillis, lines.size) {
        if (focusText == null) return@LaunchedEffect
        val idx = lines.indexOfFirst {
            it.text == focusText && it.at.toEpochMilli() == focusAtMillis
        }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
            highlightId = lines[idx].id
            onFocusConsumed()
            kotlinx.coroutines.delay(2500)
            highlightId = null
        }
    }

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(lines, key = { it.id }) { line ->
                if (line.id == firstUnreadId) UnreadDivider()
                when {
                    line.isSystem -> SystemLine(line)
                    else -> MessageBubble(
                        line = line,
                        parent = line.replyTo?.let { byMsgid[it] },
                        showImagePreviews = showImagePreviews,
                        highlighted = line.id == highlightId,
                        onReply = { replyingTo = line },
                        onToggleReaction = onToggleReaction,
                    )
                }
            }
        }
        replyingTo?.let { ReplyPreviewBar(it) { replyingTo = null } }
        MessageInput(
            enabled = enabled,
            nickSuggestions = nickSuggestions,
            onTyping = onTyping,
            onSend = { text ->
                onSend(text, replyingTo?.msgid)
                replyingTo = null
            },
        )
    }
}

@Composable
private fun UnreadDivider() {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = AuroraPinkLight)
        Text(
            "nouveaux messages",
            style = MaterialTheme.typography.labelSmall,
            color = AuroraPinkLight,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        HorizontalDivider(Modifier.weight(1f), color = AuroraPinkLight)
    }
}

@Composable
private fun MessageBubble(
    line: ChatLine,
    parent: ChatLine?,
    showImagePreviews: Boolean,
    highlighted: Boolean,
    onReply: () -> Unit,
    onToggleReaction: (String, String) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val alignment = if (line.isSelf) Alignment.End else Alignment.Start
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (line.isSelf) 18.dp else 4.dp,
        bottomEnd = if (line.isSelf) 4.dp else 18.dp,
    )

    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) Modifier.background(
                    AuroraSun.copy(alpha = 0.28f),
                    RoundedCornerShape(12.dp),
                ) else Modifier,
            ),
        horizontalAlignment = alignment,
    ) {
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
                    else Brush.linearGradient(listOf(nickPastel(line.sender), nickPastel(line.sender))),
                shape = shape,
            )
            // pointerInput (not clickable) so a tap on a link or image is
            // consumed by that child first; only long-press on the bubble opens
            // the menu, and there's no ripple swallowing child taps.
            .pointerInput(line.id) {
                detectTapGestures(onLongPress = { menuOpen = true })
            }
        val textColor = if (line.isSelf) Color.White else InkOnPastel
        val linkColor = if (line.isSelf) Color.White else AuroraVioletLight

        Box {
            Box(bubbleModifier) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    parent?.let { QuotedReply(it, textColor) }
                    val body = if (line.isAction) "✳ ${line.sender} ${line.text}" else line.text
                    MessageText(body, color = textColor, linkColor = linkColor)
                    if (showImagePreviews) firstImageUrl(line.text)?.let { InlineImage(it) }
                    Text(
                        timeFmt.format(line.at),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.6f),
                        modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                    )
                }
            }
            ReactionMenu(
                expanded = menuOpen,
                canReact = line.msgid != null,
                onDismiss = { menuOpen = false },
                onReply = { menuOpen = false; onReply() },
                onReact = { emoji ->
                    menuOpen = false
                    line.msgid?.let { onToggleReaction(it, emoji) }
                },
            )
        }
        if (line.reactions.isNotEmpty()) {
            ReactionChips(line) { emoji -> line.msgid?.let { onToggleReaction(it, emoji) } }
        }
    }
}

@Composable
private fun QuotedReply(parent: ChatLine, onColor: Color) {
    Row(
        Modifier
            .padding(bottom = 4.dp)
            .background(onColor.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Box(Modifier.width(3.dp).heightIn(min = 28.dp).background(onColor.copy(alpha = 0.5f)))
        Column(Modifier.padding(start = 8.dp)) {
            Text(
                parent.sender,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = onColor.copy(alpha = 0.8f),
            )
            Text(
                parent.text,
                style = MaterialTheme.typography.labelSmall,
                color = onColor.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReactionChips(line: ChatLine, onToggle: (String) -> Unit) {
    Row(
        Modifier.padding(top = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        line.reactions.forEach { (emoji, count) ->
            val mine = emoji in line.myReactions
            Surface(
                color = if (mine) AuroraVioletLight.copy(alpha = 0.25f)
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onToggle(emoji) }
                    .then(
                        if (mine) Modifier.border(1.dp, AuroraVioletLight, RoundedCornerShape(12.dp))
                        else Modifier,
                    ),
            ) {
                Text(
                    "$emoji $count",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun ReactionMenu(
    expanded: Boolean,
    canReact: Boolean,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (canReact) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                QUICK_REACTIONS.forEach { emoji ->
                    TextButton(onClick = { onReact(emoji) }) { Text(emoji) }
                }
            }
        }
        DropdownMenuItem(
            text = { Text("Répondre") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = onReply,
        )
    }
}

@Composable
private fun ReplyPreviewBar(line: ChatLine, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.Reply,
                contentDescription = null,
                tint = AuroraVioletLight,
            )
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    "Réponse à ${line.sender}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = AuroraVioletLight,
                )
                Text(
                    line.text,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onCancel) { Text("Annuler") }
        }
    }
}

@Composable
private fun InlineImage(url: String) {
    val uriHandler = LocalUriHandler.current
    AsyncImage(
        model = url,
        contentDescription = "Image partagée",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { uriHandler.openUri(url) },
    )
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

private data class Completion(
    val prefixText: String,
    val matches: List<String>,
    val index: Int,
    val rendered: String,
)

private data class SlashCommand(val name: String, val hint: String)

private val SLASH_COMMANDS = listOf(
    SlashCommand("/join", "rejoindre un canal"),
    SlashCommand("/nick", "changer de pseudo"),
    SlashCommand("/me", "action /me"),
    SlashCommand("/msg", "message privé"),
    SlashCommand("/whois", "infos sur un pseudo"),
    SlashCommand("/topic", "définir le sujet"),
    SlashCommand("/names", "rafraîchir les membres"),
    SlashCommand("/part", "quitter le canal"),
    SlashCommand("/quit", "se déconnecter"),
)

@Composable
private fun MessageInput(
    onSend: (String) -> Unit,
    enabled: Boolean,
    nickSuggestions: List<String>,
    onTyping: (TypingState) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var completion by remember { mutableStateOf<Completion?>(null) }
    var lastActiveSentMs by remember { mutableStateOf(0L) }

    // IRCv3 +typing: throttle ACTIVE to at most once per 3s (a TAGMSG per
    // keystroke would risk a flood kick); DONE fires 4s after the last edit.
    LaunchedEffect(text) {
        if (text.isBlank() || text.startsWith("/")) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (now - lastActiveSentMs > 3000) {
            onTyping(TypingState.ACTIVE)
            lastActiveSentMs = now
        }
        kotlinx.coroutines.delay(4000)
        onTyping(TypingState.DONE)
    }

    fun complete() {
        if (nickSuggestions.isEmpty()) return
        val current = completion
        if (current != null && current.rendered == text && current.matches.size > 1) {
            val idx = (current.index + 1) % current.matches.size
            val rendered = current.prefixText + current.matches[idx] + suffixFor(current.prefixText)
            text = rendered
            completion = current.copy(index = idx, rendered = rendered)
            return
        }
        if (text.isEmpty() || text.endsWith(" ")) return
        val lastSpace = text.lastIndexOf(' ')
        val prefixText = text.substring(0, lastSpace + 1)
        val base = text.substring(lastSpace + 1)
        val matches = nickSuggestions.filter { it.startsWith(base, ignoreCase = true) }
        if (matches.isEmpty()) return
        val rendered = prefixText + matches[0] + suffixFor(prefixText)
        text = rendered
        completion = Completion(prefixText, matches, 0, rendered)
    }

    // Fuzzy slash-command palette: shown while typing "/word" with no space yet.
    val slashMatches = remember(text) {
        if (text.startsWith("/") && !text.contains(' ') && text.length > 1) {
            val q = text.drop(1)
            SLASH_COMMANDS.filter { it.name.drop(1).contains(q, ignoreCase = true) }
        } else emptyList()
    }

    Column(Modifier.navigationBarsPadding().imePadding()) {
        if (slashMatches.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column {
                    slashMatches.forEach { cmd ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { text = "${cmd.name} " }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                cmd.name,
                                fontWeight = FontWeight.SemiBold,
                                color = AuroraVioletLight,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                cmd.hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        }
                    }
                }
            }
        }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = text,
                onValueChange = { text = it; completion = null },
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Tab && event.type == KeyEventType.KeyDown) {
                            complete(); true
                        } else false
                    },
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
            if (nickSuggestions.isNotEmpty()) {
                TextButton(onClick = { complete() }, enabled = enabled) { Text("Tab") }
            }
            IconButton(
                enabled = enabled,
                onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) {
                        onSend(trimmed)
                        onTyping(TypingState.DONE)
                        lastActiveSentMs = 0L
                        text = ""
                        completion = null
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
}

/** IRC convention: a nick starting a line gets ": ", mid-line just a space. */
private fun suffixFor(prefixText: String): String = if (prefixText.isBlank()) ": " else " "
