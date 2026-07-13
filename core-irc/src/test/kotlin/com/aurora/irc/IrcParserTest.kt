package com.aurora.irc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IrcParserTest {

    @Test
    fun `parses a bare command with no source or params`() {
        val msg = IrcParser.parse("PING")

        assertEquals("PING", msg.command)
        assertTrue(msg.params.isEmpty())
        assertNull(msg.source)
        assertTrue(msg.tags.isEmpty())
    }

    @Test
    fun `uppercases the command token`() {
        assertEquals("PRIVMSG", IrcParser.parse("privmsg #chan :hi").command)
    }

    @Test
    fun `parses source prefix into nick user host`() {
        val msg = IrcParser.parse(":nick!user@host.example PRIVMSG #chan :hello world")

        val src = msg.source!!
        assertEquals("nick", src.nick)
        assertEquals("user", src.user)
        assertEquals("host.example", src.host)
        assertTrue(src.isUser)
    }

    @Test
    fun `treats a dotted bare prefix as a server not a nick`() {
        val msg = IrcParser.parse(":irc.example.net 001 alice :Welcome")

        assertNull(msg.source!!.nick)
        assertEquals(false, msg.source!!.isUser)
    }

    @Test
    fun `keeps trailing parameter spaces intact`() {
        val msg = IrcParser.parse("PRIVMSG #chan :hello there, world")

        assertEquals(listOf("#chan", "hello there, world"), msg.params)
        assertEquals("hello there, world", msg.trailing)
    }

    @Test
    fun `splits multiple middle params before trailing`() {
        val msg = IrcParser.parse(":s 353 alice = #chan :alice bob carol")

        assertEquals(listOf("alice", "=", "#chan", "alice bob carol"), msg.params)
    }

    @Test
    fun `parses message tags with and without values`() {
        val msg = IrcParser.parse("@id=123;mobile PRIVMSG #chan :yo")

        assertEquals("123", msg.tags["id"])
        assertEquals("", msg.tags["mobile"])
    }

    @Test
    fun `unescapes tag values per ircv3`() {
        val msg = IrcParser.parse("@k=a\\sb\\:c\\\\d PING")

        assertEquals("a b;c\\d", msg.tags["k"])
    }

    @Test
    fun `exposes server-time tag`() {
        val msg = IrcParser.parse("@time=2026-07-13T10:00:00.000Z PING")

        assertEquals("2026-07-13T10:00:00.000Z", msg.serverTime)
    }

    @Test
    fun `trailing param may itself start with a colon`() {
        val msg = IrcParser.parse("PRIVMSG #chan ::-) smiley")

        assertEquals(":-) smiley", msg.trailing)
    }

    @Test
    fun `round-trips a tagged message with trailing spaces`() {
        val line = "@id=42 :nick!u@h PRIVMSG #chan :hello world"

        val reparsed = IrcParser.serialize(IrcParser.parse(line))

        assertEquals(line, reparsed)
    }

    @Test
    fun `escapes tag values on serialize`() {
        val msg = IrcMessage(tags = mapOf("k" to "a b;c"), command = "PING")

        assertEquals("@k=a\\sb\\:c PING", IrcParser.serialize(msg))
    }

    @Test
    fun `rejects an empty line`() {
        assertFailsWith<IrcParseException> { IrcParser.parse("") }
    }

    @Test
    fun `rejects tags with no command`() {
        assertFailsWith<IrcParseException> { IrcParser.parse("@only=tags") }
    }
}
