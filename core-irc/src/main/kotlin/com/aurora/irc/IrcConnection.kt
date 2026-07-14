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
import javax.net.ssl.SSLSocket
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
        // Read timeout: a half-open socket (mobile network drop, silent server
        // death) would otherwise block readLine forever and never reconnect.
        // Servers PING well within this, so no traffic for this long = dead link.
        const val READ_TIMEOUT_MS = 240_000
        // 512-byte classic limit + 8191 bytes of tags per IRCv3.
        const val MAX_LINE = 8703
    }

    @Volatile private var socket: Socket? = null
    @Volatile private var reader: BufferedReader? = null
    @Volatile private var writer: BufferedWriter? = null
    private val writeLock = Any()

    /** Open the socket and (when configured) the verified TLS session. */
    suspend fun connect() = withContext(Dispatchers.IO) {
        // When a SocketFactory is injected (tests), use it as-is with no TLS
        // layering. Otherwise: connect a plain socket with a timeout, then wrap
        // it in TLS so we get both timeout control and hostname verification.
        val injected = socketFactory
        val sock: Socket = if (injected != null) {
            injected.createSocket().apply {
                keepAlive = true
                connect(InetSocketAddress(config.host, config.port), CONNECT_TIMEOUT_MS)
            }
        } else {
            val plain = Socket().apply {
                keepAlive = true
                connect(InetSocketAddress(config.host, config.port), CONNECT_TIMEOUT_MS)
            }
            if (config.useTls) upgradeToTls(plain) else plain
        }
        sock.soTimeout = READ_TIMEOUT_MS

        socket = sock
        reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
    }

    /**
     * Layer TLS over a connected [plain] socket with RFC 6125 hostname
     * verification (SNI + endpoint identification). Without endpoint
     * identification, SSLSocket validates the certificate chain but accepts a
     * valid cert issued for *any* host — a MITM. Handshake fails on mismatch.
     */
    private fun upgradeToTls(plain: Socket): SSLSocket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        // createSocket(socket, host, port, autoClose) sets the peer host used
        // for SNI and certificate hostname matching.
        val ssl = factory.createSocket(plain, config.host, config.port, true) as SSLSocket
        ssl.sslParameters = ssl.sslParameters.apply {
            endpointIdentificationAlgorithm = "HTTPS"
        }
        ssl.startHandshake()
        return ssl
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
