package com.aurora.irc.net

import com.aurora.irc.ui.chat.ChatLine
import kotlin.math.abs

/**
 * Detects a replayed message (IRCv3 chathistory) that duplicates one already
 * shown: same sender and text within a small time window. Pure/testable.
 */
object MessageDedup {

    fun isDuplicate(existing: List<ChatLine>, line: ChatLine, windowSeconds: Long): Boolean =
        existing.any { prior ->
            !prior.isSystem &&
                prior.sender == line.sender &&
                prior.text == line.text &&
                abs(prior.at.epochSecond - line.at.epochSecond) <= windowSeconds
        }
}
