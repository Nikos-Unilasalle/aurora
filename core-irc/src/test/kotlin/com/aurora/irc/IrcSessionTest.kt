package com.aurora.irc

import java.net.ServerSocket
import java.net.Socket
import javax.net.SocketFactory
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private class LoopbackFactory : SocketFactory() {
    override fun createSocket(): Socket = Socket()
    override fun createSocket(h: String?, p: Int): Socket = Socket(h, p)
    override fun createSocket(h: String?, p: Int, lh: java.net.InetAddress?, lp: Int): Socket = Socket(h, p)
    override fun createSocket(h: java.net.InetAddress?, p: Int): Socket = Socket(h, p)
    override fun createSocket(a: java.net.InetAddress?, p: Int, la: java.net.InetAddress?, lp: Int): Socket = Socket(a, p)
}

/** Drives a full IrcSession against a scripted fake server over loopback. */
class IrcSessionTest {

    /**
     * Serves [lines] then closes cleanly so the client sees EOF and the event
     * flow completes on its own — no blocking-read cancellation to fight.
     */
    private fun scriptedServer(port: ServerSocket, lines: List<String>) {
        thread {
            port.accept().use { client ->
                Thread.sleep(100) // let the client send its registration burst
                val out = client.getOutputStream()
                lines.forEach { out.write("$it\r\n".toByteArray()) }
                out.flush()
                client.shutdownOutput() // FIN → client reader gets a clean EOF
                Thread.sleep(200)
            }
        }
    }

    private fun collectEvents(port: Int): List<IrcEvent> {
        val config = ServerConfig(host = "127.0.0.1", port = port, useTls = false, nick = "me")
        val session = IrcSession(config, IrcConnection(config, LoopbackFactory()))
        // Connecting, Registered, the scripted event, then Disconnected (EOF).
        // take() terminates before the flow parks in awaitClose.
        return runBlocking { withTimeout(5000) { session.events().take(4).toList() } }
    }

    @Test
    fun `maps a self KICK to a Kicked event`() {
        val server = ServerSocket(0)
        scriptedServer(server, listOf(":srv 001 me :Welcome", ":op!u@h KICK #chan me :behave"))

        val events = collectEvents(server.localPort)
        server.close()

        assertTrue(events.any { it is IrcEvent.Registered })
        val kick = events.filterIsInstance<IrcEvent.Kicked>().first()
        assertEquals("#chan", kick.channel)
        assertEquals("op", kick.by)
        assertTrue(kick.isSelf)
        assertEquals("behave", kick.reason)
    }

    @Test
    fun `maps a channel op MODE and flags a member refresh`() {
        val server = ServerSocket(0)
        scriptedServer(server, listOf(":srv 001 me :Welcome", ":op!u@h MODE #chan +o alice"))

        val events = collectEvents(server.localPort)
        server.close()

        val mode = events.filterIsInstance<IrcEvent.ModeChanged>().first()
        assertEquals("#chan", mode.channel)
        assertEquals("+o", mode.modes)
        assertEquals(listOf("alice"), mode.args)
        assertTrue(mode.affectsMembers)
    }

    @Test
    fun `maps an INVITE to an Invited event`() {
        val server = ServerSocket(0)
        scriptedServer(server, listOf(":srv 001 me :Welcome", ":friend!u@h INVITE me #cool"))

        val events = collectEvents(server.localPort)
        server.close()

        val invite = events.filterIsInstance<IrcEvent.Invited>().first()
        assertEquals("#cool", invite.channel)
        assertEquals("friend", invite.by)
    }
}
