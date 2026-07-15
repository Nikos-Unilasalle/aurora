package com.aurora.irc.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aurora.irc.Member

/** Roster of a channel: rank badge + colored nick, tap to WHOIS. */
@Composable
fun MemberList(
    channel: String,
    members: List<Member>,
    onWhois: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$channel · ${members.size}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = "Rafraîchir")
            }
        }
        LazyColumn {
            items(members, key = { it.nick }) { member ->
                MemberRow(member) { onWhois(member.nick) }
            }
        }
    }
}

@Composable
private fun MemberRow(member: Member, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Surface(color = nickPastel(member.nick), shape = CircleShape) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    Text(
                        member.nick.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF241F35),
                    )
                }
            }
        }
        member.prefix?.let { prefix ->
            Text(
                prefix.toString(),
                modifier = Modifier.padding(start = 8.dp),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            member.nick,
            modifier = Modifier.padding(start = if (member.prefix != null) 4.dp else 8.dp),
            color = nickColor(member.nick, darkTheme = false),
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
