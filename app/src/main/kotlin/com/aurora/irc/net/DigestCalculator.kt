package com.aurora.irc.net

import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant

/**
 * Builds the "while you were away" digest from in-memory conversation lines.
 * Pure and Android-free for testability.
 */
object DigestCalculator {

    private const val TOP_SENDERS = 3

    fun compute(
        linesByTarget: Map<String, List<ChatLine>>,
        since: Instant,
        nick: String,
    ): List<DigestEntry> =
        linesByTarget.mapNotNull { (target, lines) ->
            val fresh = lines.filter { !it.isSystem && !it.isSelf && it.at.isAfter(since) }
            if (fresh.isEmpty()) return@mapNotNull null

            val mentioned = nick.isNotEmpty() && fresh.any { MentionMatcher.isHighlight(it.text, nick) }
            val topSenders = fresh.groupingBy { it.sender }.eachCount()
                .entries.sortedByDescending { it.value }.take(TOP_SENDERS)
                .map { it.key to it.value }

            DigestEntry(target, fresh.size, mentioned, topSenders)
        }.sortedWith(
            compareByDescending<DigestEntry> { it.mentioned }.thenByDescending { it.messageCount },
        )
}
