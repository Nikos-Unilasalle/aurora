package com.aurora.irc

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import java.time.Instant

/**
 * One live IRC session over a single [IrcConnection].
 *
 * Drives capability negotiation, optional SASL PLAIN auth, and registration,
 * then translates raw [IrcMessage]s into high-level [IrcEvent]s. Reconnection,
 * persistence, and multi-network handling are deliberately left to callers.
 *
 * Usage: collect [events]; call [sendMessage]/[join]/etc. from another coroutine.
 */
class IrcSession(
    private val config: ServerConfig,
    private val connection: IrcConnection = IrcConnection(config),
) {
    @Volatile var currentNick: String = config.nick
        private set

    private val offeredCaps = LinkedHashSet<String>()
    private val enabledCaps = LinkedHashSet<String>()
    private val namesBuffer = LinkedHashMap<String, MutableList<String>>()
    @Volatile private var registered = false

    /** The set of IRCv3 capabilities the server confirmed for this session. */
    val activeCaps: Set<String> get() = enabledCaps.toSet()

    /** True when the server (usually a bouncer or ergo) can replay history. */
    val supportsChatHistory: Boolean get() = "draft/chathistory" in enabledCaps

    /**
     * Connect, negotiate, register, and stream events until disconnect.
     * Cold flow — the connection opens when collection begins.
     */
    fun events(): Flow<IrcEvent> = channelFlow {
        trySend(IrcEvent.Connecting(Instant.now()))
        connection.connect()

        // Begin CAP negotiation before registering so SASL can gate CAP END.
        connection.sendRaw("CAP LS 302")
        connection.sendRaw("NICK ${config.nick}")
        connection.sendRaw("USER ${config.username} 0 * :${config.realName}")

        try {
            connection.incoming().collect { msg ->
                handle(msg) { event -> trySend(event) }
            }
            trySend(IrcEvent.Disconnected(cause = null, at = Instant.now()))
        } finally {
            connection.close()
        }
        awaitClose { connection.close() }
    }

    // --- Outbound command API -------------------------------------------------

    suspend fun sendMessage(target: String, text: String) =
        connection.sendRaw("PRIVMSG $target :$text")

    suspend fun sendAction(target: String, text: String) =
        connection.sendRaw("PRIVMSG $target :${encodeAction(text)}")

    suspend fun sendNotice(target: String, text: String) =
        connection.sendRaw("NOTICE $target :$text")

    suspend fun join(channel: String, key: String? = null) =
        connection.sendRaw(if (key == null) "JOIN $channel" else "JOIN $channel $key")

    suspend fun part(channel: String, reason: String? = null) =
        connection.sendRaw(if (reason == null) "PART $channel" else "PART $channel :$reason")

    suspend fun changeNick(nick: String) = connection.sendRaw("NICK $nick")

    suspend fun quit(reason: String = "Aurora") = connection.sendRaw("QUIT :$reason")

    /**
     * Ask the server to replay the last [limit] messages of [target]
     * (IRCv3 draft/chathistory). Replayed PRIVMSGs flow through [events]
     * like live ones, carrying their original server-time timestamps.
     * No-op when the server doesn't support it.
     */
    suspend fun requestHistory(target: String, limit: Int = 50) {
        if (!supportsChatHistory) return
        connection.sendRaw("CHATHISTORY LATEST $target * $limit")
    }

    /** Announce typing state via the IRCv3 +typing client tag (no-op if unsupported). */
    suspend fun sendTyping(target: String, state: TypingState) {
        if ("message-tags" !in enabledCaps) return
        val tag = when (state) {
            TypingState.ACTIVE -> "active"
            TypingState.PAUSED -> "paused"
            TypingState.DONE -> "done"
        }
        connection.sendRaw("@+typing=$tag TAGMSG $target")
    }

    // --- Inbound handling -----------------------------------------------------

    private suspend fun handle(msg: IrcMessage, emit: (IrcEvent) -> Unit) {
        val at = timestampOf(msg)
        when (msg.command) {
            "PING" -> connection.sendRaw("PONG :${msg.trailing ?: ""}")
            "CAP" -> handleCap(msg)
            "AUTHENTICATE" -> handleAuthenticate(msg)
            "PRIVMSG", "NOTICE" -> emitChat(msg, at, emit)
            "JOIN" -> emitJoin(msg, at, emit)
            "PART" -> emitPart(msg, at, emit)
            "QUIT" -> emit(IrcEvent.Quit(nickOf(msg), msg.trailing, at))
            "NICK" -> handleNick(msg, at, emit)
            "TOPIC" -> msg.trailing?.let { emit(IrcEvent.Topic(msg.params.first(), it, at)) }
            "TAGMSG" -> emitTyping(msg, at, emit)
            "ERROR" -> emit(IrcEvent.ServerError(msg.trailing ?: "server error", at))
            RPL_WELCOME -> handleWelcome(msg, at, emit)
            RPL_NAMREPLY -> bufferNames(msg)
            RPL_ENDOFNAMES -> flushNames(msg, at, emit)
            RPL_TOPIC -> msg.trailing?.let { emit(IrcEvent.Topic(msg.params[1], it, at)) }
            RPL_MOTD, RPL_MOTDSTART, RPL_ENDOFMOTD ->
                msg.trailing?.let { emit(IrcEvent.Motd(it, at)) }
            SASL_LOGGED_IN -> { /* wait for 903 before ending CAP */ }
            SASL_SUCCESS -> endCapNegotiation()
            SASL_FAILED, SASL_TOOLONG, SASL_ABORTED -> {
                emit(IrcEvent.ServerError("SASL authentication failed", at))
                endCapNegotiation()
            }
            ERR_NICKNAMEINUSE -> handleNickInUse(emit, at)
        }
    }

    private suspend fun handleCap(msg: IrcMessage) {
        // Params: <client> <subcommand> [*] <caps>
        val sub = msg.params.getOrNull(1) ?: return
        val capList = msg.trailing.orEmpty().split(' ').filter { it.isNotBlank() }
            .map { it.substringBefore('=') }
        when (sub) {
            "LS" -> {
                offeredCaps += capList
                val more = msg.params.getOrNull(2) == "*"
                if (!more) requestCaps()
            }
            "ACK" -> {
                enabledCaps += capList
                if (shouldStartSasl()) startSasl() else endCapNegotiation()
            }
            "NAK" -> endCapNegotiation()
            "NEW" -> { offeredCaps += capList; requestCaps() }
        }
    }

    private suspend fun requestCaps() {
        val wanted = config.requestedCaps intersect offeredCaps
        if (wanted.isEmpty()) { endCapNegotiation(); return }
        connection.sendRaw("CAP REQ :${wanted.joinToString(" ")}")
    }

    private fun shouldStartSasl(): Boolean =
        config.sasl != null && "sasl" in enabledCaps

    private suspend fun startSasl() = connection.sendRaw("AUTHENTICATE PLAIN")

    private suspend fun handleAuthenticate(msg: IrcMessage) {
        val creds = config.sasl ?: return
        if (msg.params.firstOrNull() == "+") {
            connection.sendRaw("AUTHENTICATE ${saslPlainResponse(creds.user, creds.password)}")
        }
    }

    private suspend fun endCapNegotiation() {
        if (!registered) connection.sendRaw("CAP END")
    }

    private suspend fun handleWelcome(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        registered = true
        msg.params.firstOrNull()?.let { currentNick = it }
        emit(IrcEvent.Registered(currentNick, at))
        config.autoJoin.forEach { join(it) }
    }

    private fun emitChat(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val target = msg.params.firstOrNull() ?: return
        val body = decodeMessageBody(msg.trailing.orEmpty())
        val sender = nickOf(msg)
        emit(
            IrcEvent.ChatMessage(
                target = if (target.equals(currentNick, true)) sender else target,
                sender = sender,
                text = body.text,
                isNotice = msg.command == "NOTICE",
                isAction = body.isAction,
                isSelf = sender.equals(currentNick, true),
                tags = msg.tags,
                at = at,
            ),
        )
    }

    private fun emitJoin(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val channel = msg.params.firstOrNull() ?: msg.trailing ?: return
        val nick = nickOf(msg)
        emit(IrcEvent.Joined(channel, nick, nick.equals(currentNick, true), at))
    }

    private fun emitPart(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val channel = msg.params.firstOrNull() ?: return
        val nick = nickOf(msg)
        emit(IrcEvent.Parted(channel, nick, msg.trailing, nick.equals(currentNick, true), at))
    }

    private fun handleNick(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val from = nickOf(msg)
        val to = msg.params.firstOrNull() ?: msg.trailing ?: return
        if (from.equals(currentNick, true)) currentNick = to
        emit(IrcEvent.NickChanged(from, to, at))
    }

    private fun emitTyping(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val target = msg.params.firstOrNull() ?: return
        val raw = msg.tags["+typing"] ?: return
        val state = when (raw) {
            "active" -> TypingState.ACTIVE
            "paused" -> TypingState.PAUSED
            else -> TypingState.DONE
        }
        emit(IrcEvent.Typing(target, nickOf(msg), state, at))
    }

    private fun bufferNames(msg: IrcMessage) {
        // 353: <client> <sym> <channel> :<nicks>
        val channel = msg.params.getOrNull(2) ?: return
        val nicks = msg.trailing.orEmpty().split(' ').filter { it.isNotBlank() }
        namesBuffer.getOrPut(channel) { mutableListOf() }.addAll(nicks)
    }

    private fun flushNames(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val channel = msg.params.getOrNull(1) ?: return
        val nicks = namesBuffer.remove(channel) ?: return
        emit(IrcEvent.Names(channel, nicks, at))
    }

    private suspend fun handleNickInUse(emit: (IrcEvent) -> Unit, at: Instant) {
        if (registered) return
        currentNick = "${config.nick}_"
        connection.sendRaw("NICK $currentNick")
    }

    private fun nickOf(msg: IrcMessage): String = msg.source?.nick ?: msg.source?.raw ?: "*"

    private fun timestampOf(msg: IrcMessage): Instant =
        msg.serverTime?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.now()

    private companion object {
        const val RPL_WELCOME = "001"
        const val RPL_TOPIC = "332"
        const val RPL_NAMREPLY = "353"
        const val RPL_ENDOFNAMES = "366"
        const val RPL_MOTDSTART = "375"
        const val RPL_MOTD = "372"
        const val RPL_ENDOFMOTD = "376"
        const val ERR_NICKNAMEINUSE = "433"
        const val SASL_LOGGED_IN = "900"
        const val SASL_SUCCESS = "903"
        const val SASL_FAILED = "904"
        const val SASL_TOOLONG = "905"
        const val SASL_ABORTED = "906"
    }
}
