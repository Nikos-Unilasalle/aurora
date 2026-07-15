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
    private val whoisBuffer = LinkedHashMap<String, WhoisAccumulator>()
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

    suspend fun sendMessage(target: String, text: String, replyTo: String? = null) {
        val tag = replyToTag(replyTo)
        connection.sendRaw("${tag}PRIVMSG $target :$text")
    }

    suspend fun sendAction(target: String, text: String) =
        connection.sendRaw("PRIVMSG $target :${encodeAction(text)}")

    suspend fun sendNotice(target: String, text: String) =
        connection.sendRaw("NOTICE $target :$text")

    /** Set (or clear) a channel topic. */
    suspend fun setTopic(channel: String, topic: String) =
        connection.sendRaw("TOPIC $channel :$topic")

    /**
     * React to a message (IRCv3 draft/react over TAGMSG). Empty [emoji]
     * retracts a prior reaction. No-op without message-tags.
     */
    suspend fun sendReaction(target: String, msgid: String, emoji: String) {
        if ("message-tags" !in enabledCaps) return
        connection.sendRaw("@+draft/reply=$msgid;+draft/react=$emoji TAGMSG $target")
    }

    /** Build the leading `@+draft/reply=<id> ` tag when replying, else empty. */
    private fun replyToTag(replyTo: String?): String =
        if (replyTo.isNullOrBlank() || "message-tags" !in enabledCaps) ""
        else "@+draft/reply=$replyTo "

    suspend fun join(channel: String, key: String? = null) =
        connection.sendRaw(if (key == null) "JOIN $channel" else "JOIN $channel $key")

    suspend fun part(channel: String, reason: String? = null) =
        connection.sendRaw(if (reason == null) "PART $channel" else "PART $channel :$reason")

    suspend fun changeNick(nick: String) = connection.sendRaw("NICK $nick")

    suspend fun quit(reason: String = "Aurora") = connection.sendRaw("QUIT :$reason")

    /**
     * Request the server channel list. [elist] is an optional ELIST filter the
     * server evaluates itself (e.g. ">50" for min users, "*term*" for a mask),
     * cutting a 50k-channel dump down before it reaches the phone.
     */
    suspend fun listChannels(elist: String? = null) =
        connection.sendRaw(if (elist.isNullOrBlank()) "LIST" else "LIST $elist")

    suspend fun whois(nick: String) = connection.sendRaw("WHOIS $nick")

    /** Ask the server for a fresh member list of [channel] (replies via NAMES). */
    suspend fun requestNames(channel: String) = connection.sendRaw("NAMES $channel")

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
            "KICK" -> emitKick(msg, at, emit)
            "INVITE" -> emitInvite(msg, at, emit)
            "MODE" -> emitMode(msg, at, emit)
            "NICK" -> handleNick(msg, at, emit)
            "TOPIC" -> msg.trailing?.let { emit(IrcEvent.Topic(msg.params.first(), it, at)) }
            "TAGMSG" -> handleTagmsg(msg, at, emit)
            "ERROR" -> emit(IrcEvent.ServerError(msg.trailing ?: "server error", at))
            RPL_WELCOME -> handleWelcome(msg, at, emit)
            RPL_NAMREPLY -> bufferNames(msg)
            RPL_ENDOFNAMES -> flushNames(msg, at, emit)
            RPL_TOPIC -> msg.trailing?.let { emit(IrcEvent.Topic(msg.params[1], it, at)) }
            RPL_LIST -> emitListItem(msg, at, emit)
            RPL_LISTEND -> emit(IrcEvent.ChannelListEnd(at))
            RPL_WHOISUSER -> accumulateWhoisUser(msg)
            RPL_WHOISSERVER -> accumulateWhois(msg) { it.copy(server = msg.params.getOrNull(2)) }
            RPL_WHOISIDLE -> accumulateWhois(msg) {
                it.copy(idleSeconds = msg.params.getOrNull(2)?.toLongOrNull())
            }
            RPL_WHOISCHANNELS -> accumulateWhoisChannels(msg)
            RPL_WHOISACCOUNT -> accumulateWhois(msg) { it.copy(account = msg.params.getOrNull(2)) }
            RPL_ENDOFWHOIS -> flushWhois(msg, at, emit)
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
                msgid = msg.tags["msgid"] ?: msg.tags["draft/msgid"],
                replyTo = msg.tags["+draft/reply"] ?: msg.tags["+reply"],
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

    private fun emitKick(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        // KICK <channel> <target> [:reason]
        val channel = msg.params.getOrNull(0) ?: return
        val target = msg.params.getOrNull(1) ?: return
        emit(
            IrcEvent.Kicked(
                channel = channel,
                target = target,
                by = nickOf(msg),
                reason = msg.trailing,
                isSelf = target.equals(currentNick, true),
                at = at,
            ),
        )
    }

    private fun emitInvite(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        // INVITE <nick> <channel> — channel may be the last param or trailing.
        val channel = msg.params.getOrNull(1) ?: msg.trailing ?: return
        emit(IrcEvent.Invited(channel, nickOf(msg), at))
    }

    private fun emitMode(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        // MODE <target> <modestring> [args...]; only channel modes are surfaced.
        val target = msg.params.getOrNull(0) ?: return
        if (!target.startsWith("#")) return
        val modes = msg.params.getOrNull(1) ?: return
        val args = msg.params.drop(2)
        // Prefix modes grant/remove op/voice/etc., so the roster must refresh.
        val affectsMembers = modes.any { it in PREFIX_MODES }
        emit(IrcEvent.ModeChanged(target, nickOf(msg), modes, args, affectsMembers, at))
    }

    private fun handleNick(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val from = nickOf(msg)
        val to = msg.params.firstOrNull() ?: msg.trailing ?: return
        if (from.equals(currentNick, true)) currentNick = to
        emit(IrcEvent.NickChanged(from, to, at))
    }

    private fun handleTagmsg(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        // TAGMSG carries client-only tags: reactions and typing both arrive here.
        val react = msg.tags["+draft/react"] ?: msg.tags["+react"]
        if (react != null) {
            emitReaction(msg, react, at, emit)
            return
        }
        emitTyping(msg, at, emit)
    }

    private fun emitReaction(msg: IrcMessage, emoji: String, at: Instant, emit: (IrcEvent) -> Unit) {
        val target = msg.params.firstOrNull() ?: return
        val msgid = msg.tags["+draft/reply"] ?: msg.tags["+reply"] ?: return
        val sender = nickOf(msg)
        emit(
            IrcEvent.Reaction(
                target = if (target.equals(currentNick, true)) sender else target,
                msgid = msgid,
                emoji = emoji,
                sender = sender,
                isSelf = sender.equals(currentNick, true),
                add = emoji.isNotEmpty(),
                at = at,
            ),
        )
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

    private var nickAttempt = 0

    private suspend fun handleNickInUse(emit: (IrcEvent) -> Unit, at: Instant) {
        if (registered) return
        nickAttempt++
        if (nickAttempt > MAX_NICK_ATTEMPTS) {
            emit(IrcEvent.ServerError("nickname unavailable after $MAX_NICK_ATTEMPTS tries", at))
            return
        }
        // Grow a distinct candidate each try: nick_, nick__, then nick_3…
        currentNick = when (nickAttempt) {
            1 -> "${config.nick}_"
            2 -> "${config.nick}__"
            else -> "${config.nick}_$nickAttempt"
        }
        connection.sendRaw("NICK $currentNick")
    }

    private fun emitListItem(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        // 322: <client> <channel> <#users> :<topic>
        val channel = msg.params.getOrNull(1) ?: return
        val users = msg.params.getOrNull(2)?.toIntOrNull() ?: 0
        emit(IrcEvent.ChannelListItem(channel, users, msg.trailing.orEmpty(), at))
    }

    private fun accumulateWhoisUser(msg: IrcMessage) {
        // 311: <client> <nick> <user> <host> * :<realname>
        val nick = msg.params.getOrNull(1) ?: return
        accumulate(nick) { it.copy(realName = msg.trailing) }
    }

    private fun accumulateWhoisChannels(msg: IrcMessage) {
        // 319: <client> <nick> :<space-separated channels with prefixes>
        val nick = msg.params.getOrNull(1) ?: return
        val channels = msg.trailing.orEmpty().split(' ').filter { it.isNotBlank() }
        accumulate(nick) { it.copy(channels = it.channels + channels) }
    }

    private fun accumulateWhois(msg: IrcMessage, transform: (WhoisAccumulator) -> WhoisAccumulator) {
        val nick = msg.params.getOrNull(1) ?: return
        accumulate(nick, transform)
    }

    private fun accumulate(nick: String, transform: (WhoisAccumulator) -> WhoisAccumulator) {
        val current = whoisBuffer[nick] ?: WhoisAccumulator(nick)
        whoisBuffer[nick] = transform(current)
    }

    private fun flushWhois(msg: IrcMessage, at: Instant, emit: (IrcEvent) -> Unit) {
        val nick = msg.params.getOrNull(1) ?: return
        val acc = whoisBuffer.remove(nick) ?: WhoisAccumulator(nick)
        emit(
            IrcEvent.Whois(
                nick = acc.nick,
                realName = acc.realName,
                account = acc.account,
                server = acc.server,
                idleSeconds = acc.idleSeconds,
                channels = acc.channels,
                at = at,
            ),
        )
    }

    private fun nickOf(msg: IrcMessage): String = msg.source?.nick ?: msg.source?.raw ?: "*"

    private fun timestampOf(msg: IrcMessage): Instant =
        msg.serverTime?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.now()

    private companion object {
        const val RPL_WELCOME = "001"
        const val RPL_WHOISUSER = "311"
        const val RPL_WHOISSERVER = "312"
        const val RPL_WHOISIDLE = "317"
        const val RPL_ENDOFWHOIS = "318"
        const val RPL_WHOISCHANNELS = "319"
        const val RPL_LIST = "322"
        const val RPL_LISTEND = "323"
        const val RPL_WHOISACCOUNT = "330"
        const val RPL_TOPIC = "332"
        const val RPL_NAMREPLY = "353"
        const val RPL_ENDOFNAMES = "366"
        const val RPL_MOTDSTART = "375"
        const val RPL_MOTD = "372"
        const val RPL_ENDOFMOTD = "376"
        const val ERR_NICKNAMEINUSE = "433"
        const val MAX_NICK_ATTEMPTS = 5
        // Standard PREFIX modes (op, admin, owner, halfop, voice).
        const val PREFIX_MODES = "ovaqh"
        const val SASL_LOGGED_IN = "900"
        const val SASL_SUCCESS = "903"
        const val SASL_FAILED = "904"
        const val SASL_TOOLONG = "905"
        const val SASL_ABORTED = "906"
    }
}

/** Mutable scratch used to gather WHOIS numerics before emitting one event. */
private data class WhoisAccumulator(
    val nick: String,
    val realName: String? = null,
    val account: String? = null,
    val server: String? = null,
    val idleSeconds: Long? = null,
    val channels: List<String> = emptyList(),
)
