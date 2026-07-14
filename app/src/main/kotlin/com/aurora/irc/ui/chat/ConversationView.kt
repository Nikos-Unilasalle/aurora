package com.aurora.irc.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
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

private val InkOnPastel = Color(0xFF241F35)

/**
 * One conversation: scrolling message list + input bar.
 * Shared between the full-screen chat and the notification bubble.
 */
@Composable
fun ConversationView(
    lines: List<ChatLine>,
    enabled: Boolean,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    showImagePreviews: Boolean = true,
    nickSuggestions: List<String> = emptyList(),
) {
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(lines, key = { it.id }) { line ->
                if (line.isSystem) SystemLine(line) else MessageBubble(line, showImagePreviews)
            }
        }
        MessageInput(onSend = onSend, enabled = enabled, nickSuggestions = nickSuggestions)
    }
}

@Composable
private fun MessageBubble(line: ChatLine, showImagePreviews: Boolean) {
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
        val textColor = if (line.isSelf) Color.White else InkOnPastel
        val linkColor = if (line.isSelf) Color.White else AuroraVioletLight

        Box(bubbleModifier) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val body = if (line.isAction) "✳ ${line.sender} ${line.text}" else line.text
                MessageText(body, color = textColor, linkColor = linkColor)
                if (showImagePreviews) {
                    firstImageUrl(line.text)?.let { url -> InlineImage(url) }
                }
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

@Composable
private fun MessageInput(
    onSend: (String) -> Unit,
    enabled: Boolean,
    nickSuggestions: List<String>,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var completion by remember { mutableStateOf<Completion?>(null) }

    fun complete() {
        if (nickSuggestions.isEmpty()) return
        val current = completion
        // Repeated Tab on our own last insertion cycles through matches.
        if (current != null && current.rendered == text && current.matches.size > 1) {
            val idx = (current.index + 1) % current.matches.size
            val rendered = current.prefixText + current.matches[idx] +
                suffixFor(current.prefixText)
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

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding(),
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

/** IRC convention: a nick starting a line gets ": ", mid-line just a space. */
private fun suffixFor(prefixText: String): String = if (prefixText.isBlank()) ": " else " "
