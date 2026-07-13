package com.aurora.irc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.aurora.irc.ui.chat.ChatLine
import com.aurora.irc.ui.chat.ChatScreen
import com.aurora.irc.ui.theme.AuroraTheme
import java.time.Instant

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            AuroraTheme(darkTheme = dark) {
                val lines = remember { mutableStateListOf(*sampleLines().toTypedArray()) }
                ChatScreen(
                    channel = "#aurora",
                    lines = lines,
                    typingNicks = listOf("nova"),
                    darkTheme = dark,
                    onSend = { text ->
                        lines.add(
                            ChatLine(
                                id = (lines.maxOfOrNull { it.id } ?: 0L) + 1,
                                sender = "you",
                                text = text,
                                at = Instant.now(),
                                isSelf = true,
                            ),
                        )
                    },
                )
            }
        }
    }
}

private fun sampleLines(): List<ChatLine> = listOf(
    ChatLine(0, "system", "You joined #aurora", Instant.now(), isSystem = true),
    ChatLine(1, "nova", "hey! welcome to Aurora ✨", Instant.now(), isSelf = false),
    ChatLine(2, "quark", "finally an IRC client that doesn't look like 1998", Instant.now()),
    ChatLine(3, "you", "the dynamic color is wild, it matches my wallpaper", Instant.now(), isSelf = true),
    ChatLine(4, "nova", "waves", Instant.now(), isAction = true),
)
