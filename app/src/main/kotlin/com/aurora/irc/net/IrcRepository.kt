package com.aurora.irc.net

import android.content.Context
import com.aurora.irc.ConnectionState
import com.aurora.irc.IrcEvent
import com.aurora.irc.IrcSession
import com.aurora.irc.Member
import com.aurora.irc.ServerConfig
import com.aurora.irc.TypingState
import com.aurora.irc.data.AuroraDb
import com.aurora.irc.data.FavoriteChannel
import com.aurora.irc.data.FavoriteDao
import com.aurora.irc.data.MessageDao
import com.aurora.irc.data.toChatLine
import com.aurora.irc.data.toEntity
import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A highlight: someone said our nick in a channel or DM'd us. */
data class Mention(val target: String, val sender: String, val text: String)

/**
 * Process-wide owner of the IRC connection.
 *
 * Lives outside any ViewModel so the [IrcForegroundService] can keep the
 * socket alive while the Activity (and its ViewModels) are destroyed in the
 * background. The ViewModel is a thin facade over this object.
 */
object IrcRepository {

    private const val HOST = "irc.libera.chat"
    private const val PORT = 6697
    private const val MAX_LINES_PER_TARGET = 500
    private const val BACKOFF_START_MS = 2_000L
    private const val BACKOFF_MAX_MS = 30_000L
    private const val HISTORY_LOAD_LIMIT = 200
    private const val HISTORY_RETENTION_MS = 30L * 24 * 60 * 60 * 1000 // 30 days
    private const val CHATHISTORY_FETCH = 50
    private const val DEDUP_WINDOW_SEC = 2L
    private const val MAX_INBOX = 100

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _ui = MutableStateFlow(ChatUiState())
    val ui: StateFlow<ChatUiState> = _ui.asStateFlow()

    /** Highlights, for the service to surface as notifications. */
    private val _mentions = MutableSharedFlow<Mention>(extraBufferCapacity = 16)
    val mentions: SharedFlow<Mention> = _mentions.asSharedFlow()

    /** Server channel browser (LIST). */
    private val _channelList = MutableStateFlow(ChannelListState())
    val channelList: StateFlow<ChannelListState> = _channelList.asStateFlow()

    /** Latest WHOIS result, for the member detail sheet. */
    private val _whois = MutableSharedFlow<IrcEvent.Whois>(extraBufferCapacity = 8)
    val whois: SharedFlow<IrcEvent.Whois> = _whois.asSharedFlow()

    /** Pinned channels, streamed from the DB. */
    val favorites: Flow<List<FavoriteChannel>>
        get() = favoriteDao?.all() ?: emptyFlow()

    /** Aggregated highlights across all conversations (newest first). */
    private val _mentionInbox = MutableStateFlow<List<MentionItem>>(emptyList())
    val mentionInbox: StateFlow<List<MentionItem>> = _mentionInbox.asStateFlow()

    /** Per-conversation summary of activity while the app was backgrounded. */
    private val _digest = MutableStateFlow<List<DigestEntry>>(emptyList())
    val digest: StateFlow<List<DigestEntry>> = _digest.asStateFlow()

    /** Set by the Activity; mention notifications only fire when it's false. */
    @Volatile var isAppVisible: Boolean = false
        private set

    @Volatile private var awaySince: Long = 0

    /** Called when the app becomes visible — builds the "while you were away" digest. */
    fun onForeground() {
        val since = awaySince
        isAppVisible = true
        if (since > 0) computeDigest(since)
    }

    /** Called when the app is backgrounded — starts the away clock. */
    fun onBackground() {
        isAppVisible = false
        awaySince = System.currentTimeMillis()
    }

    fun clearDigest() {
        _digest.value = emptyList()
    }

    private val nextId = AtomicLong(0)

    @Volatile private var session: IrcSession? = null
    @Volatile private var wantConnected = false
    @Volatile private var backoffMs = BACKOFF_START_MS
    private var connectJob: Job? = null

    @Volatile private var dao: MessageDao? = null
    @Volatile private var favoriteDao: FavoriteDao? = null
    @Volatile private var connectedAtMs: Long = 0
    @Volatile private var hadSession = false
    private val historyLoaded: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    // --- Public API -----------------------------------------------------------

    /** Called once from the Application; opens the DB and prunes old lines. */
    fun initialize(context: Context) {
        if (dao != null) return
        val db = AuroraDb.get(context)
        val messages = db.messages()
        dao = messages
        favoriteDao = db.favorites()
        scope.launch {
            runCatching { messages.prune(System.currentTimeMillis() - HISTORY_RETENTION_MS) }
        }
    }

    // --- Channel browser / search / favorites --------------------------------

    /** Fire a LIST request; [elist] is an optional server-side ELIST filter. */
    fun requestChannelList(elist: String? = null) {
        val s = session ?: return
        _channelList.value = ChannelListState(loading = true, lastQuery = elist.orEmpty())
        scope.launch { runCatching { s.listChannels(elist) } }
    }

    fun requestWhois(nick: String) {
        val s = session ?: return
        scope.launch { runCatching { s.whois(nick) } }
    }

    /** Full-text search over stored history. Empty query returns nothing. */
    suspend fun searchMessages(query: String, limit: Int = 100): List<SearchResult> {
        val d = dao ?: return emptyList()
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        // Prefix-match the final token; escape quotes for the FTS MATCH grammar.
        val match = trimmed.replace("\"", "").split(Regex("\\s+"))
            .joinToString(" ") { "$it*" }
        return runCatching { d.search(match, limit) }.getOrDefault(emptyList())
            .map { SearchResult(it.target, it.toChatLine(nextId.getAndIncrement())) }
    }

    fun toggleFavorite(channel: String, isFavorite: Boolean) {
        val d = favoriteDao ?: return
        scope.launch {
            runCatching {
                if (isFavorite) d.add(FavoriteChannel(channel, System.currentTimeMillis()))
                else d.remove(channel)
            }
        }
    }

    fun connect(nick: String, firstChannel: String) {
        val cleanNick = nick.trim()
        val cleanChannel = normalizeChannel(firstChannel)
        if (cleanNick.isEmpty() || cleanChannel == null) return

        wantConnected = true
        connectedAtMs = System.currentTimeMillis()
        _ui.update {
            it.copy(
                phase = Phase.CHAT,
                nick = cleanNick,
                connection = ConnectionState.CONNECTING,
                targets = listOf(cleanChannel),
                currentTarget = cleanChannel,
                lastError = null,
            )
        }
        connectJob?.cancel()
        connectJob = scope.launch { runConnectLoop(cleanNick) }
        loadHistory(cleanChannel)
    }

    fun disconnect() {
        wantConnected = false
        scope.launch { runCatching { session?.quit("Aurora — bye") } }
        connectJob?.cancel()
        historyLoaded.clear()
        hadSession = false
        _ui.update {
            ChatUiState() // Fresh state: back to the connect form, history dropped.
        }
    }

    fun selectTarget(target: String) {
        _ui.update { it.copy(currentTarget = target) }
        markMentionsRead(target)
    }

    /**
     * Open a conversation that may not be in the tab list yet (a DM from WHOIS,
     * a search result): register the target, select it, and load its history.
     */
    fun openConversation(target: String) {
        ensureTarget(target, select = true)
        loadHistory(target)
        markMentionsRead(target)
    }

    /** Send user input to the current target: plain message or slash command. */
    fun send(input: String) {
        val target = _ui.value.currentTarget ?: return
        val s = session ?: return
        when {
            input.startsWith("/join ") -> scope.launch {
                runCatching {
                    normalizeChannel(input.removePrefix("/join "))?.let { s.join(it) }
                }.onFailure { e -> appendSystem(target, "send failed: ${e.message}") }
            }
            input.startsWith("/nick ") -> scope.launch {
                runCatching { s.changeNick(input.removePrefix("/nick ").trim()) }
                    .onFailure { e -> appendSystem(target, "send failed: ${e.message}") }
            }
            input.startsWith("/me ") -> sendTo(target, input.removePrefix("/me "), isAction = true)
            else -> sendTo(target, input)
        }
    }

    /**
     * Send a message to an explicit target (notification inline reply, bubble).
     * Echoes locally right away so callers can re-render synchronously.
     */
    fun sendTo(target: String, text: String, isAction: Boolean = false) {
        val s = session ?: return
        ensureTarget(target)
        appendSelfEcho(target, text, isAction)
        scope.launch {
            runCatching {
                if (isAction) s.sendAction(target, text) else s.sendMessage(target, text)
            }.onFailure { e -> appendSystem(target, "send failed: ${e.message}") }
        }
    }

    // --- Connect loop -----------------------------------------------------------

    private suspend fun runConnectLoop(nick: String) {
        while (wantConnected) {
            val channels = _ui.value.targets.filter { it.startsWith("#") }
            val config = ServerConfig(
                host = HOST,
                port = PORT,
                nick = nick,
                realName = "Aurora IRC",
                autoJoin = channels,
            )
            val s = IrcSession(config)
            session = s
            runCatching { s.events().collect(::onEvent) }
                .onFailure { e -> appendSystem(_ui.value.currentTarget, "error: ${e.message}") }
            session = null
            if (!wantConnected) break
            _ui.update { it.copy(connection = ConnectionState.RECONNECTING) }
            appendSystem(_ui.value.currentTarget, "reconnecting in ${backoffMs / 1000}s…")
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(BACKOFF_MAX_MS)
        }
    }

    // --- Event handling ---------------------------------------------------------

    private fun onEvent(event: IrcEvent) {
        when (event) {
            is IrcEvent.Connecting ->
                _ui.update { it.copy(connection = ConnectionState.CONNECTING) }

            is IrcEvent.Registered -> {
                backoffMs = BACKOFF_START_MS
                val isReconnect = hadSession
                hadSession = true
                _ui.update { it.copy(connection = ConnectionState.CONNECTED, nick = event.nick) }
                appendSystem(_ui.value.currentTarget, "connected to $HOST as ${event.nick}")
                if (isReconnect) requestMissedHistory()
            }

            is IrcEvent.ChatMessage -> {
                val line = ChatLine(
                    id = nextId.getAndIncrement(),
                    sender = event.sender,
                    text = event.text,
                    at = event.at,
                    isSelf = event.isSelf,
                    isAction = event.isAction,
                    isNotice = event.isNotice,
                )
                // Replayed history (chathistory) overlaps what we already
                // show; drop near-identical lines instead of doubling them.
                if (!isDuplicate(event.target, line)) {
                    appendLine(event.target, line)
                    maybeEmitMention(event)
                }
                clearTyping(event.target, event.sender)
                ensureTarget(event.target)
            }

            is IrcEvent.Joined -> {
                if (event.isSelf) {
                    ensureTarget(event.channel, select = true)
                    appendSystem(event.channel, "you joined ${event.channel}")
                } else {
                    appendSystem(event.channel, "${event.nick} joined")
                    addMember(event.channel, event.nick)
                }
            }

            is IrcEvent.Parted -> {
                if (event.isSelf) {
                    removeTarget(event.channel)
                } else {
                    appendSystem(event.channel, "${event.nick} left")
                    removeMember(event.channel, event.nick)
                }
            }

            is IrcEvent.Quit -> {
                _ui.value.targets.forEach { t ->
                    clearTyping(t, event.nick)
                    removeMember(t, event.nick)
                }
            }

            is IrcEvent.NickChanged -> {
                if (event.to == session?.currentNick) _ui.update { it.copy(nick = event.to) }
                _ui.value.targets.forEach { t ->
                    renameMember(t, event.from, event.to)
                    appendSystem(t, "${event.from} is now ${event.to}")
                }
            }

            is IrcEvent.Names -> {
                val members = event.nicks.map { Member.parse(it) }.sortedWith(memberOrder)
                _ui.update {
                    it.copy(membersByTarget = it.membersByTarget + (event.channel to members))
                }
            }

            is IrcEvent.Topic -> appendSystem(event.channel, "topic: ${event.topic}")

            is IrcEvent.ChannelListItem ->
                _channelList.update {
                    it.copy(items = it.items + ChannelInfo(event.channel, event.users, event.topic))
                }

            is IrcEvent.ChannelListEnd ->
                _channelList.update { it.copy(loading = false) }

            is IrcEvent.Whois -> _whois.tryEmit(event)

            is IrcEvent.Typing -> {
                val add = event.state == TypingState.ACTIVE
                _ui.update { state ->
                    val current = state.typingByTarget[event.target].orEmpty()
                    val updated = if (add) current + event.nick else current - event.nick
                    state.copy(typingByTarget = state.typingByTarget + (event.target to updated))
                }
            }

            is IrcEvent.ServerError -> {
                _ui.update { it.copy(lastError = event.message) }
                appendSystem(_ui.value.currentTarget, "server: ${event.message}")
            }

            is IrcEvent.Disconnected ->
                _ui.update { it.copy(connection = ConnectionState.DISCONNECTED) }

            is IrcEvent.Motd -> Unit // Skipped: too noisy for a phone screen.
        }
    }

    /** DMs always count as mentions; channel messages only when our nick appears. */
    private fun maybeEmitMention(event: IrcEvent.ChatMessage) {
        if (event.isSelf || event.isNotice) return
        val nick = _ui.value.nick
        if (nick.isEmpty()) return
        val isDm = !event.target.startsWith("#")
        val highlighted = Regex("\\b${Regex.escape(nick)}\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(event.text)
        if (isDm || highlighted) {
            _mentions.tryEmit(Mention(event.target, event.sender, event.text))
            addToInbox(event)
        }
    }

    private fun addToInbox(event: IrcEvent.ChatMessage) {
        val item = MentionItem(
            id = nextId.getAndIncrement(),
            target = event.target,
            sender = event.sender,
            text = event.text,
            at = event.at,
            read = isAppVisible && _ui.value.currentTarget == event.target,
        )
        _mentionInbox.update { (listOf(item) + it).take(MAX_INBOX) }
    }

    /** Mark a conversation's mentions as read (called when it's opened). */
    private fun markMentionsRead(target: String) {
        _mentionInbox.update { list ->
            if (list.none { it.target == target && !it.read }) list
            else list.map { if (it.target == target) it.copy(read = true) else it }
        }
    }

    fun markAllMentionsRead() {
        _mentionInbox.update { list -> list.map { it.copy(read = true) } }
    }

    /** Summarize per conversation what arrived after [sinceMs] (epoch millis). */
    private fun computeDigest(sinceMs: Long) {
        val since = Instant.ofEpochMilli(sinceMs)
        val myNick = _ui.value.nick
        val entries = _ui.value.linesByTarget.mapNotNull { (target, lines) ->
            val fresh = lines.filter { !it.isSystem && !it.isSelf && it.at.isAfter(since) }
            if (fresh.isEmpty()) return@mapNotNull null
            val mentioned = myNick.isNotEmpty() && fresh.any {
                Regex("\\b${Regex.escape(myNick)}\\b", RegexOption.IGNORE_CASE)
                    .containsMatchIn(it.text)
            }
            val topSenders = fresh.groupingBy { it.sender }.eachCount()
                .entries.sortedByDescending { it.value }.take(3)
                .map { it.key to it.value }
            DigestEntry(target, fresh.size, mentioned, topSenders)
        }.sortedWith(compareByDescending<DigestEntry> { it.mentioned }.thenByDescending { it.messageCount })
        _digest.value = entries
    }

    // --- State helpers ------------------------------------------------------------

    /** Local echo, unless the server echoes for us (IRCv3 echo-message). */
    private fun appendSelfEcho(target: String, text: String, isAction: Boolean) {
        if ("echo-message" in (session?.activeCaps ?: emptySet())) return
        appendLine(
            target,
            ChatLine(
                id = nextId.getAndIncrement(),
                sender = _ui.value.nick,
                text = text,
                at = Instant.now(),
                isSelf = true,
                isAction = isAction,
            ),
        )
    }

    private fun appendSystem(target: String?, text: String) {
        if (target == null) return
        appendLine(
            target,
            ChatLine(
                id = nextId.getAndIncrement(),
                sender = "*",
                text = text,
                at = Instant.now(),
                isSystem = true,
            ),
        )
    }

    /** After a reconnect, ask the server to replay what we missed. */
    private fun requestMissedHistory() {
        val s = session ?: return
        if (!s.supportsChatHistory) return
        val channels = _ui.value.targets.filter { it.startsWith("#") }
        scope.launch {
            channels.forEach { channel ->
                runCatching { s.requestHistory(channel, CHATHISTORY_FETCH) }
            }
        }
    }

    /** Same sender + text within [DEDUP_WINDOW_SEC] of an existing line. */
    private fun isDuplicate(target: String, line: ChatLine): Boolean =
        _ui.value.linesByTarget[target].orEmpty().any { existing ->
            !existing.isSystem &&
                existing.sender == line.sender &&
                existing.text == line.text &&
                kotlin.math.abs(existing.at.epochSecond - line.at.epochSecond) <= DEDUP_WINDOW_SEC
        }

    private fun appendLine(target: String, line: ChatLine) {
        _ui.update { state ->
            val existing = state.linesByTarget[target].orEmpty()
            // Replayed history can arrive out of order; keep chronology
            // (stable sort: equal timestamps preserve arrival order).
            val appended = (existing + line)
                .sortedBy { it.at }
                .takeLast(MAX_LINES_PER_TARGET)
            state.copy(linesByTarget = state.linesByTarget + (target to appended))
        }
        persist(target, line)
    }

    /** Chat lines are stored; system lines (joins/parts/status) are ephemeral. */
    private fun persist(target: String, line: ChatLine) {
        if (line.isSystem) return
        val d = dao ?: return
        scope.launch { runCatching { d.insert(line.toEntity(target)) } }
    }

    /**
     * Prepend stored history (from before this connection) the first time a
     * conversation opens this session.
     */
    private fun loadHistory(target: String) {
        val d = dao ?: return
        if (!historyLoaded.add(target)) return
        scope.launch {
            val stored = runCatching {
                d.recentBefore(target, connectedAtMs, HISTORY_LOAD_LIMIT)
            }.getOrElse { return@launch }
            if (stored.isEmpty()) return@launch
            // recentBefore returns newest-first; flip to chronological.
            val history = stored.asReversed().map { it.toChatLine(nextId.getAndIncrement()) }
            _ui.update { state ->
                val live = state.linesByTarget[target].orEmpty()
                val merged = (history + live).takeLast(MAX_LINES_PER_TARGET)
                state.copy(linesByTarget = state.linesByTarget + (target to merged))
            }
        }
    }

    private fun ensureTarget(target: String, select: Boolean = false) {
        _ui.update { state ->
            val targets =
                if (target in state.targets) state.targets else state.targets + target
            state.copy(
                targets = targets,
                currentTarget = if (select) target else state.currentTarget ?: target,
            )
        }
        loadHistory(target)
    }

    private fun removeTarget(target: String) {
        _ui.update { state ->
            val targets = state.targets - target
            state.copy(
                targets = targets,
                currentTarget =
                    if (state.currentTarget == target) targets.firstOrNull() else state.currentTarget,
                linesByTarget = state.linesByTarget - target,
            )
        }
    }

    private fun clearTyping(target: String, nick: String) {
        _ui.update { state ->
            val current = state.typingByTarget[target] ?: return@update state
            state.copy(typingByTarget = state.typingByTarget + (target to (current - nick)))
        }
    }

    private val memberOrder = compareBy<Member> { it.rank }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.nick }

    private fun addMember(channel: String, nick: String) {
        _ui.update { state ->
            val current = state.membersByTarget[channel] ?: return@update state
            if (current.any { it.nick.equals(nick, true) }) return@update state
            val updated = (current + Member(nick, null)).sortedWith(memberOrder)
            state.copy(membersByTarget = state.membersByTarget + (channel to updated))
        }
    }

    private fun removeMember(channel: String, nick: String) {
        _ui.update { state ->
            val current = state.membersByTarget[channel] ?: return@update state
            val updated = current.filterNot { it.nick.equals(nick, true) }
            state.copy(membersByTarget = state.membersByTarget + (channel to updated))
        }
    }

    private fun renameMember(channel: String, from: String, to: String) {
        _ui.update { state ->
            val current = state.membersByTarget[channel] ?: return@update state
            if (current.none { it.nick.equals(from, true) }) return@update state
            val updated = current
                .map { if (it.nick.equals(from, true)) it.copy(nick = to) else it }
                .sortedWith(memberOrder)
            state.copy(membersByTarget = state.membersByTarget + (channel to updated))
        }
    }

    private fun normalizeChannel(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("#")) trimmed else "#$trimmed"
    }
}
