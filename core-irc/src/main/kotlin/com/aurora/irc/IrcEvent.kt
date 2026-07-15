package com.aurora.irc

import java.time.Instant

/**
 * High-level, UI-friendly events produced by [IrcSession] from raw messages.
 *
 * The UI layer consumes these; it should never need to see an [IrcMessage].
 */
sealed interface IrcEvent {
    /** Wall-clock time of the event (server-time tag when present, else local). */
    val at: Instant

    data class Connecting(override val at: Instant) : IrcEvent
    data class Registered(val nick: String, override val at: Instant) : IrcEvent

    /** A channel or private message. [target] is a channel (#foo) or our nick for a DM. */
    data class ChatMessage(
        val target: String,
        val sender: String,
        val text: String,
        val isNotice: Boolean = false,
        val isAction: Boolean = false,
        val isSelf: Boolean = false,
        /** IRCv3 message id (msgid tag), used for replies and reactions. */
        val msgid: String? = null,
        /** msgid this message replies to (+draft/reply), if any. */
        val replyTo: String? = null,
        val tags: Map<String, String> = emptyMap(),
        override val at: Instant,
    ) : IrcEvent

    /**
     * An emoji reaction to a message (IRCv3 draft/react via TAGMSG).
     * [add] is false when the reaction is retracted (empty react value).
     */
    data class Reaction(
        val target: String,
        val msgid: String,
        val emoji: String,
        val sender: String,
        val isSelf: Boolean,
        val add: Boolean,
        override val at: Instant,
    ) : IrcEvent

    data class Joined(val channel: String, val nick: String, val isSelf: Boolean, override val at: Instant) : IrcEvent
    data class Parted(val channel: String, val nick: String, val reason: String?, val isSelf: Boolean, override val at: Instant) : IrcEvent

    /** Someone (possibly us) was kicked from a channel. */
    data class Kicked(
        val channel: String,
        val target: String,
        val by: String,
        val reason: String?,
        val isSelf: Boolean,
        override val at: Instant,
    ) : IrcEvent

    /** We were invited to a channel. */
    data class Invited(val channel: String, val by: String, override val at: Instant) : IrcEvent

    /** A channel mode changed (e.g. +o a nick, +m the channel). */
    data class ModeChanged(
        val channel: String,
        val by: String,
        val modes: String,
        val args: List<String>,
        /** True if any prefix mode (op/voice/…) changed, so members need a refresh. */
        val affectsMembers: Boolean,
        override val at: Instant,
    ) : IrcEvent
    data class Quit(val nick: String, val reason: String?, override val at: Instant) : IrcEvent
    data class NickChanged(val from: String, val to: String, override val at: Instant) : IrcEvent
    data class Names(val channel: String, val nicks: List<String>, override val at: Instant) : IrcEvent
    data class Topic(val channel: String, val topic: String, override val at: Instant) : IrcEvent
    data class Motd(val line: String, override val at: Instant) : IrcEvent

    /** Someone started/stopped typing (IRCv3 +typing client tag). */
    data class Typing(val target: String, val nick: String, val state: TypingState, override val at: Instant) : IrcEvent

    /** One entry of a server channel-list (LIST) response. */
    data class ChannelListItem(
        val channel: String,
        val users: Int,
        val topic: String,
        override val at: Instant,
    ) : IrcEvent

    data class ChannelListEnd(override val at: Instant) : IrcEvent

    /** Result of a WHOIS, accumulated across numerics and emitted on 318. */
    data class Whois(
        val nick: String,
        val realName: String? = null,
        val account: String? = null,
        val server: String? = null,
        val idleSeconds: Long? = null,
        val channels: List<String> = emptyList(),
        override val at: Instant,
    ) : IrcEvent

    data class ServerError(val message: String, override val at: Instant) : IrcEvent
    data class Disconnected(val cause: String?, override val at: Instant) : IrcEvent
}

enum class TypingState { ACTIVE, PAUSED, DONE }

/** Connection lifecycle, distinct from per-message events. */
enum class ConnectionState { DISCONNECTED, CONNECTING, REGISTERING, CONNECTED, RECONNECTING }
