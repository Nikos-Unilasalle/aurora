package com.aurora.irc

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CtcpTest {

    @Test
    fun `decodes a CTCP ACTION as an emote`() {
        val raw = "${Char(1)}ACTION waves${Char(1)}"

        val body = decodeMessageBody(raw)

        assertTrue(body.isAction)
        assertEquals("waves", body.text)
    }

    @Test
    fun `leaves plain text untouched`() {
        val body = decodeMessageBody("just a normal line")

        assertFalse(body.isAction)
        assertEquals("just a normal line", body.text)
    }

    @Test
    fun `encodeAction round-trips through decode`() {
        val decoded = decodeMessageBody(encodeAction("dances"))

        assertTrue(decoded.isAction)
        assertEquals("dances", decoded.text)
    }

    @Test
    fun `sasl plain response is base64 of nul-delimited creds`() {
        val response = saslPlainResponse("alice", "s3cret")

        val decoded = String(Base64.getDecoder().decode(response), Charsets.UTF_8)
        assertEquals("${Char(0)}alice${Char(0)}s3cret", decoded)
    }
}
