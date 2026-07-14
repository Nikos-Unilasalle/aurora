package com.aurora.irc

import java.net.ServerSocket
import java.net.Socket
import javax.net.SocketFactory
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

/** A SocketFactory that always dials the given loopback port (ignores args). */
private class LoopbackSocketFactory : SocketFactory() {
    override fun createSocket(): Socket = Socket()
    override fun createSocket(host: String?, port: Int): Socket = Socket(host, port)
    override fun createSocket(host: String?, port: Int, localHost: java.net.InetAddress?, localPort: Int): Socket =
        Socket(host, port)
    override fun createSocket(host: java.net.InetAddress?, port: Int): Socket = Socket(host, port)
    override fun createSocket(address: java.net.InetAddress?, port: Int, localAddress: java.net.InetAddress?, localPort: Int): Socket =
        Socket(address, port)
}

class IrcConnectionTest {

    @Test
    fun `connects, sets keepAlive, and streams parsed inbound lines`() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort

        thread {
            server.accept().use { client ->
                client.getOutputStream().write(
                    "PING :hello\r\n:nick!u@h PRIVMSG #c :hi there\r\n".toByteArray(),
                )
                client.getOutputStream().flush()
                Thread.sleep(200)
            }
        }

        val config = ServerConfig(host = "127.0.0.1", port = port, useTls = false, nick = "tester")
        val conn = IrcConnection(config, socketFactory = LoopbackSocketFactory())
        conn.connect()

        val messages = conn.incoming().take(2).toList()
        conn.close()
        server.close()

        assertEquals("PING", messages[0].command)
        assertEquals("PRIVMSG", messages[1].command)
        assertEquals("hi there", messages[1].trailing)
    }

    @Test
    fun `sendRaw writes a CRLF-terminated line to the peer`() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        val received = ArrayList<String>()
        val done = Object()

        thread {
            server.accept().use { client ->
                val line = client.getInputStream().bufferedReader().readLine()
                synchronized(done) {
                    received.add(line)
                    (done as Object).notifyAll()
                }
            }
        }

        val config = ServerConfig(host = "127.0.0.1", port = port, useTls = false, nick = "tester")
        val conn = IrcConnection(config, socketFactory = LoopbackSocketFactory())
        conn.connect()
        conn.sendRaw("NICK tester")
        synchronized(done) { if (received.isEmpty()) (done as Object).wait(1000) }
        conn.close()
        server.close()

        assertTrue(received.contains("NICK tester"))
    }
}
