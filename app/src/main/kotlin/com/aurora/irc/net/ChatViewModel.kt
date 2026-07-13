package com.aurora.irc.net

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aurora.irc.ConnectionState
import com.aurora.irc.IrcEvent
import com.aurora.irc.IrcSession
import com.aurora.irc.ServerConfig
import com.aurora.irc.TypingState
import com.aurora.irc.ui.chat.ChatLine
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Bridges one [IrcSession] (Libera.Chat) to the Compose UI.
 *
 * Owns the connect/reconnect loop: exponential backoff, re-join of open
 * channels after a drop, and translation of [IrcEvent]s into immutable
 * [ChatUiState] updates.
 */
class ChatViewModel : ViewModel() {

    private companion object {
        const val HOST = "irc.libera.chat"
        const val PORT = 6697
        const val MAX_LINES_PER_TARGET = 500
        const val BACKOFF_START_MS = 2_000L
        const val BACKOFF_MAX_MS = 30_000L
    }

    private val _ui = MutableStateFlow(ChatUiState())
    val ui: StateFlow<ChatUiState> = _ui.asStateFlow()

    private val nextId = AtomicLong(0)

    @Volatile private var session: IrcSession? = null
    @Volatile private var wantConnected = false
    @Volatile private var backoffMs = BACKOFF_START_MS
    private var connectJob: Job? = null

    // --- Public API -----------------------------------------------------------

    fun connect(nick: String, firstChannel: String) {
        val cleanNick = nick.trim()
        val cleanChannel = normalizeChannel(firstChannel)
        if (cleanNick.isEmpty() || cleanChannel == null) return

        wantConnected = true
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
        connectJob = viewModelScope.launch { runConnectLoop(cleanNick) }
    }

    fun disconnect() {
        wantConnected = false
        viewModelScope.launch { runCatching { session?.quit("Aurora — bye") } }
        connectJob?.cancel()
        _ui.update { it.copy(phase = Phase.CONNECT_FORM, connection = ConnectionState.DISCONNECTED) }
    }

    fun selectTarget(target: String) = _ui.update { it.copy(currentTarget = target) }

    /** Send user input: plain message, or a small set of slash commands. */
    fun send(input: String) {
        val target = _ui.value.currentTarget ?: return
        val s = session ?: return
        viewModelScope.launch {
            runCatching {
                when {
                    input.startsWith("/join ") -> {
                        normalizeChannel(input.removePrefix("/join "))?.let { s.join(it) }
                    }
                    input.startsWith("/nick ") -> s.changeNick(input.removePrefix("/nick ").trim())
                    input.startsWith("/me ") -> {
                        val text = input.removePrefix("/me ")
                        s.sendAction(target, text)
                        appendSelfEcho(target, text, isAction = true)
                    }
                    else -> {
                        s.sendMessage(target, input)
                        appendSelfEcho(target, input, isAction = false)
                    }
                }
            }.onFailure { e ->
                appendSystem(target, "send failed: ${e.message}")
            }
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
                _ui.update { it.copy(connection = ConnectionState.CONNECTED, nick = event.nick) }
                appendSystem(_ui.value.currentTarget, "connected to $HOST as ${event.nick}")
            }

            is IrcEvent.ChatMessage -> {
                appendLine(
                    event.target,
                    ChatLine(
                        id = nextId.getAndIncrement(),
                        sender = event.sender,
                        text = event.text,
                        at = event.at,
                        isSelf = event.isSelf,
                        isAction = event.isAction,
                        isNotice = event.isNotice,
                    ),
                )
                clearTyping(event.target, event.sender)
                ensureTarget(event.target)
            }

            is IrcEvent.Joined -> {
                if (event.isSelf) {
                    ensureTarget(event.channel, select = true)
                    appendSystem(event.channel, "you joined ${event.channel}")
                } else {
                    appendSystem(event.channel, "${event.nick} joined")
                    bumpMembers(event.channel, +1)
                }
            }

            is IrcEvent.Parted -> {
                if (event.isSelf) {
                    removeTarget(event.channel)
                } else {
                    appendSystem(event.channel, "${event.nick} left")
                    bumpMembers(event.channel, -1)
                }
            }

            is IrcEvent.Quit ->
                _ui.value.targets.forEach { t -> clearTyping(t, event.nick) }

            is IrcEvent.NickChanged -> {
                if (event.to == session?.currentNick) _ui.update { it.copy(nick = event.to) }
                _ui.value.targets.forEach { t ->
                    appendSystem(t, "${event.from} is now ${event.to}")
                }
            }

            is IrcEvent.Names ->
                _ui.update {
                    it.copy(memberCount = it.memberCount + (event.channel to event.nicks.size))
                }

            is IrcEvent.Topic -> appendSystem(event.channel, "topic: ${event.topic}")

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

    private fun appendLine(target: String, line: ChatLine) {
        _ui.update { state ->
            val existing = state.linesByTarget[target].orEmpty()
            val appended = (existing + line).takeLast(MAX_LINES_PER_TARGET)
            state.copy(linesByTarget = state.linesByTarget + (target to appended))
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

    private fun bumpMembers(channel: String, delta: Int) {
        _ui.update { state ->
            val count = state.memberCount[channel] ?: return@update state
            state.copy(memberCount = state.memberCount + (channel to (count + delta).coerceAtLeast(0)))
        }
    }

    private fun normalizeChannel(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("#")) trimmed else "#$trimmed"
    }

    override fun onCleared() {
        wantConnected = false
        viewModelScope.launch { runCatching { session?.quit() } }
    }
}
