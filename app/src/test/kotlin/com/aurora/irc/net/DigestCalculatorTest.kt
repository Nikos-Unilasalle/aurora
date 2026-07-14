package com.aurora.irc.net

import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DigestCalculatorTest {

    private val since = Instant.ofEpochSecond(1_000)

    private fun line(sender: String, text: String, epochSec: Long, self: Boolean = false, system: Boolean = false) =
        ChatLine(
            id = epochSec,
            sender = sender,
            text = text,
            at = Instant.ofEpochSecond(epochSec),
            isSelf = self,
            isSystem = system,
        )

    @Test
    fun `counts only fresh, non-self, non-system lines`() {
        val lines = mapOf(
            "#chan" to listOf(
                line("bob", "old", 500),        // before since — excluded
                line("me", "mine", 1100, self = true), // self — excluded
                line("*", "joined", 1100, system = true), // system — excluded
                line("bob", "new one", 1100),
                line("carol", "new two", 1200),
            ),
        )

        val digest = DigestCalculator.compute(lines, since, nick = "me")

        assertEquals(1, digest.size)
        assertEquals(2, digest[0].messageCount)
    }

    @Test
    fun `flags mention when the nick appears`() {
        val lines = mapOf(
            "#chan" to listOf(line("bob", "hey me, ping", 1100)),
        )

        val digest = DigestCalculator.compute(lines, since, nick = "me")

        assertTrue(digest[0].mentioned)
    }

    @Test
    fun `ranks top senders by message count`() {
        val lines = mapOf(
            "#chan" to listOf(
                line("bob", "1", 1100),
                line("bob", "2", 1150),
                line("carol", "3", 1200),
            ),
        )

        val digest = DigestCalculator.compute(lines, since, nick = "me")

        assertEquals("bob" to 2, digest[0].topSenders.first())
    }

    @Test
    fun `sorts mentioned conversations first`() {
        val lines = mapOf(
            "#quiet" to listOf(line("bob", "a", 1100), line("bob", "b", 1150), line("bob", "c", 1200)),
            "#loud" to listOf(line("bob", "me around?", 1100)),
        )

        val digest = DigestCalculator.compute(lines, since, nick = "me")

        assertEquals("#loud", digest.first().target) // mentioned wins over count
    }

    @Test
    fun `returns empty when nothing is fresh`() {
        val lines = mapOf("#chan" to listOf(line("bob", "old", 500)))

        assertTrue(DigestCalculator.compute(lines, since, nick = "me").isEmpty())
    }
}
