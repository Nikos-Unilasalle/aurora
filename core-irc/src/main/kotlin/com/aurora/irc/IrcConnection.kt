package com.aurora.irc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

/**
 * Raw IRC transport: a (TLS) TCP socket that frames CRLF-delimited lines.
 *
 * Lifecycle is explicit so the caller can [connect] and immediately [send]
 * capability negotiation before draining [incoming]. Knows nothing about IRC
 * semantics — that lives in [IrcSession]. Blocking I/O stays on [Dispatchers.IO].
 */
class IrcConnection(
    private val config: ServerConfig,
    private val socketFactory: SocketFactory? = null,
) {
    private companion object {
        const val CRLF = "\r\n"
        const val CONNECT_TIMEOUT_MS = 15_000
        // 512-byte classic limit + 8191 bytes of tags per IRCv3.
        const val MAX_LINE = 8703
    }

    @Volatile private var socket: Socket? = null
    @Volatile private var reader: BufferedReader? = null
    @Volatile private var writer: BufferedWriter? = null
    private val writeLock = Any()

    /** Open the socket and TLS session. Suspends on [Dispatchers.IO]. */
    suspend fun connect() = withContext(Dispatchers.IO) {
        val factory = socketFactory
            ?: if (config.useTls) SSLSocketFactory.getDefault() else SocketFactory.getDefault()
        val sock = factory.createSocket()
        sock.connect(InetSocketAddress(config.host, config.port), CONNECT_TIMEOUT_MS)
        socket = sock
        reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
    }

    /**
     * Stream inbound messages until the peer closes the stream or the collector
     * is cancelled. Malformed lines are skipped rather than aborting the stream.
     */
    fun incoming(): Flow<IrcMessage> = flow {
        val r = reader ?: error("connect() first")
        while (true) {
            val line = r.readLine() ?: break
            if (line.isEmpty()) continue
            val parsed = runCatching { IrcParser.parse(line) }.getOrNull() ?: continue
            emit(parsed)
        }
    }.flowOn(Dispatchers.IO)

    suspend fun sendRaw(line: String) = withContext(Dispatchers.IO) {
        val w = writer ?: error("not connected")
        val clamped = if (line.length > MAX_LINE) line.substring(0, MAX_LINE) else line
        synchronized(writeLock) {
            w.write(clamped)
            w.write(CRLF)
            w.flush()
        }
    }

    suspend fun send(message: IrcMessage) = sendRaw(IrcParser.serialize(message))

    fun close() {
        runCatching { writer?.flush() }
        runCatching { socket?.close() }
        reader = null
        writer = null
        socket = null
    }
}
