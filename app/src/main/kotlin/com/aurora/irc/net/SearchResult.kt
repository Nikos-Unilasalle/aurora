package com.aurora.irc.net

import com.aurora.irc.ui.chat.ChatLine

/** A message-search hit: the conversation it belongs to plus the matched line. */
data class SearchResult(
    val target: String,
    val line: ChatLine,
)
