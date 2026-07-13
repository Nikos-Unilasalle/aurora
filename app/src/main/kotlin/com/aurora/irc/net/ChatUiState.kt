package com.aurora.irc.net

import com.aurora.irc.ConnectionState
import com.aurora.irc.ui.chat.ChatLine

/** Which screen the app shows. */
enum class Phase { CONNECT_FORM, CHAT }

/**
 * Whole-app UI state. Immutable — every change produces a new copy so Compose
 * recomposes predictably and no listener sees a half-updated state.
 */
data class ChatUiState(
    val phase: Phase = Phase.CONNECT_FORM,
    val connection: ConnectionState = ConnectionState.DISCONNECTED,
    val nick: String = "",
    /** Open conversations: channels (#…) and DM nicks, in open order. */
    val targets: List<String> = emptyList(),
    val currentTarget: String? = null,
    val linesByTarget: Map<String, List<ChatLine>> = emptyMap(),
    val typingByTarget: Map<String, Set<String>> = emptyMap(),
    val memberCount: Map<String, Int> = emptyMap(),
    val lastError: String? = null,
) {
    val currentLines: List<ChatLine>
        get() = currentTarget?.let { linesByTarget[it] }.orEmpty()

    val currentTyping: List<String>
        get() = currentTarget?.let { typingByTarget[it] }.orEmpty().toList()
}
