package com.aurora.irc.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aurora.irc.net.MentionItem
import com.aurora.irc.ui.chat.nickColor
import com.aurora.irc.ui.chat.nickPastel
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val fmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.systemDefault())

/** Every highlight and DM across all conversations, in one place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MentionInboxScreen(
    mentions: List<MentionItem>,
    onBack: () -> Unit,
    onMarkAllRead: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Mentions") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(onClick = onMarkAllRead) {
                        Icon(Icons.Filled.DoneAll, contentDescription = "Tout marquer lu")
                    }
                },
            )
        },
    ) { padding ->
        if (mentions.isEmpty()) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(32.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Aucune mention pour l'instant", color = MaterialTheme.colorScheme.outline)
            }
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(mentions, key = { it.id }) { item ->
                    MentionRow(item) { onOpen(item.target) }
                }
            }
        }
    }
}

@Composable
private fun MentionRow(item: MentionItem, onClick: () -> Unit) {
    val background =
        if (item.read) Color.Transparent else nickPastel(item.target).copy(alpha = 0.35f)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(background)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = nickPastel(item.sender), shape = CircleShape) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                Text(
                    item.sender.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF241F35),
                )
            }
        }
        Column(Modifier.padding(start = 12.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${item.sender} → ${item.target}",
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                    color = nickColor(item.sender, darkTheme = false),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    fmt.format(item.at),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Text(
                item.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
