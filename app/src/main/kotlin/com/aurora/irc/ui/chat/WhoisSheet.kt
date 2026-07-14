package com.aurora.irc.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aurora.irc.IrcEvent

/** Bottom sheet showing a WHOIS result, with a shortcut to open a DM. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhoisSheet(
    whois: IrcEvent.Whois,
    onDismiss: () -> Unit,
    onOpenDm: (String) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Text(
                whois.nick,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = nickColor(whois.nick, darkTheme = false),
            )
            whois.realName?.let { Field("Nom", it) }
            whois.account?.let { Field("Compte", it) }
            whois.server?.let { Field("Serveur", it) }
            whois.idleSeconds?.let { Field("Inactif", formatIdle(it)) }
            if (whois.channels.isNotEmpty()) {
                Field("Canaux", whois.channels.joinToString(" "))
            }
            Button(
                onClick = { onOpenDm(whois.nick); onDismiss() },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Text("Message privé")
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun formatIdle(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return when {
        h > 0 -> "${h}h ${m}min"
        m > 0 -> "${m}min ${s}s"
        else -> "${s}s"
    }
}
