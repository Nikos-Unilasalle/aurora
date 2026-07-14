package com.aurora.irc.net

import java.time.Instant

/** A highlight captured for the mentions inbox (persisted in memory this session). */
data class MentionItem(
    val id: Long,
    val target: String,
    val sender: String,
    val text: String,
    val at: Instant,
    val read: Boolean = false,
)

/** Per-conversation summary of what happened while the app was backgrounded. */
data class DigestEntry(
    val target: String,
    val messageCount: Int,
    val mentioned: Boolean,
    val topSenders: List<Pair<String, Int>>,
)
