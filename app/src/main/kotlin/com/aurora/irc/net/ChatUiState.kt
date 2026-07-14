package com.aurora.irc.net

import com.aurora.irc.ConnectionState
import com.aurora.irc.Member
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
    val membersByTarget: Map<String, List<Member>> = emptyMap(),
    val topicByTarget: Map<String, String> = emptyMap(),
    /** msgid of the last line the user has read, per target — drives the unread divider. */
    val lastReadIdByTarget: Map<String, Long> = emptyMap(),
    val lastError: String? = null,
) {
    val currentLines: List<ChatLine>
        get() = currentTarget?.let { linesByTarget[it] }.orEmpty()

    val currentTyping: List<String>
        get() = currentTarget?.let { typingByTarget[it] }.orEmpty().toList()

    val currentMembers: List<Member>
        get() = currentTarget?.let { membersByTarget[it] }.orEmpty()

    val currentTopic: String?
        get() = currentTarget?.let { topicByTarget[it] }

    /** Members are the source of truth for the count; falls back to size. */
    fun memberCount(target: String): Int? = membersByTarget[target]?.size

    /** Runtime id of the first unread line in [target], or null if all read. */
    fun firstUnreadId(target: String): Long? {
        val lastRead = lastReadIdByTarget[target] ?: return null
        return linesByTarget[target]?.firstOrNull { it.id > lastRead && !it.isSelf }?.id
    }
}
