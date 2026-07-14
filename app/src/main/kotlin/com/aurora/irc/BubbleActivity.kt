package com.aurora.irc

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aurora.irc.data.AuroraPrefs
import com.aurora.irc.data.PrefsRepository
import com.aurora.irc.data.ThemeMode
import com.aurora.irc.net.IrcRepository
import com.aurora.irc.ui.chat.ConversationView
import com.aurora.irc.ui.theme.AuroraTheme

/**
 * Floating conversation window shown inside an Android chat bubble.
 *
 * Launched from the bubble metadata of a conversation notification with
 * `aurora://conversation/<target>` as data. One document per conversation
 * (documentLaunchMode="always" in the manifest).
 */
class BubbleActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent?.data?.lastPathSegment?.let(Uri::decode)
        if (target.isNullOrEmpty()) {
            finish()
            return
        }
        setContent {
            val prefs by PrefsRepository.flow.collectAsState(initial = AuroraPrefs())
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
                BubbleConversation(target, prefs.imagePreviews)
            }
        }
    }
}

@Composable
private fun BubbleConversation(target: String, showImagePreviews: Boolean) {
    val state by IrcRepository.ui.collectAsState()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Text(
                target,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
            ConversationView(
                lines = state.linesByTarget[target].orEmpty(),
                enabled = state.connection == ConnectionState.CONNECTED,
                onSend = { text, replyTo -> IrcRepository.sendTo(target, text, replyTo = replyTo) },
                showImagePreviews = showImagePreviews,
                nickSuggestions = state.membersByTarget[target].orEmpty().map { it.nick },
                onToggleReaction = { msgid, emoji ->
                    IrcRepository.toggleReaction(target, msgid, emoji)
                },
            )
        }
    }
}
