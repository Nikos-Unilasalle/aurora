package com.aurora.irc.ui.chat

import java.time.Instant

/** One rendered row in a conversation. UI-facing projection of an IRC event. */
data class ChatLine(
    val id: Long,
    val sender: String,
    val text: String,
    val at: Instant,
    val isSelf: Boolean = false,
    val isAction: Boolean = false,
    val isNotice: Boolean = false,
    /** System lines (joins/parts/topic) render centered and muted, not as bubbles. */
    val isSystem: Boolean = false,
    /** IRCv3 message id, used to target replies and reactions. */
    val msgid: String? = null,
    /** msgid of the message this one replies to (renders a quoted preview). */
    val replyTo: String? = null,
    /** Emoji -> count of reactions on this message. */
    val reactions: Map<String, Int> = emptyMap(),
    /** Emoji this user has personally reacted with (for highlight + toggle). */
    val myReactions: Set<String> = emptySet(),
)
