package com.aurora.irc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MembershipTest {

    @Test
    fun `parses an op prefix`() {
        val member = Member.parse("@alice")

        assertEquals("alice", member.nick)
        assertEquals('@', member.prefix)
    }

    @Test
    fun `parses a plain nick without prefix`() {
        val member = Member.parse("bob")

        assertEquals("bob", member.nick)
        assertNull(member.prefix)
    }

    @Test
    fun `multi-prefix keeps the strongest`() {
        val member = Member.parse("@+carol")

        assertEquals("carol", member.nick)
        assertEquals('@', member.prefix)
    }

    @Test
    fun `owners rank before ops before plain members`() {
        val owner = Member.parse("~o")
        val op = Member.parse("@o")
        val plain = Member.parse("o")

        assertTrue(owner.rank < op.rank)
        assertTrue(op.rank < plain.rank)
    }
}
