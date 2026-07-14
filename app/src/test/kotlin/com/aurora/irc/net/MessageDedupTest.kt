package com.aurora.irc.net

import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessageDedupTest {

    private fun line(sender: String, text: String, epochSec: Long, system: Boolean = false) =
        ChatLine(
            id = epochSec,
            sender = sender,
            text = text,
            at = Instant.ofEpochSecond(epochSec),
            isSystem = system,
        )

    @Test
    fun `flags same sender and text within the window`() {
        val existing = listOf(line("bob", "hi", 100))
        val replay = line("bob", "hi", 101)

        assertTrue(MessageDedup.isDuplicate(existing, replay, windowSeconds = 2))
    }

    @Test
    fun `allows same text outside the window`() {
        val existing = listOf(line("bob", "hi", 100))
        val later = line("bob", "hi", 200)

        assertFalse(MessageDedup.isDuplicate(existing, later, windowSeconds = 2))
    }

    @Test
    fun `different sender is not a duplicate`() {
        val existing = listOf(line("bob", "hi", 100))
        val other = line("carol", "hi", 100)

        assertFalse(MessageDedup.isDuplicate(existing, other, windowSeconds = 2))
    }

    @Test
    fun `system lines are never duplicates`() {
        val existing = listOf(line("*", "topic", 100, system = true))
        val same = line("*", "topic", 100, system = true)

        assertFalse(MessageDedup.isDuplicate(existing, same, windowSeconds = 2))
    }
}
