package com.aurora.irc

/**
 * A single parsed IRC protocol message.
 *
 * Wire format (IRCv3): `[@tags] [:source] COMMAND [params...] [:trailing]`
 *
 * Immutable value type — never mutate, always copy.
 */
data class IrcMessage(
    val tags: Map<String, String> = emptyMap(),
    val source: Prefix? = null,
    val command: String,
    val params: List<String> = emptyList(),
) {
    /** Last parameter, conventionally the human-readable text of PRIVMSG/NOTICE etc. */
    val trailing: String?
        get() = params.lastOrNull()

    /** `server-time` tag parsed lazily by callers; raw ISO-8601 string if present. */
    val serverTime: String?
        get() = tags["time"]

    companion object
}

/**
 * Message source prefix: either a server name or `nick!user@host`.
 */
data class Prefix(
    val raw: String,
    val nick: String? = null,
    val user: String? = null,
    val host: String? = null,
) {
    /** True when this looks like a user (has a nick), false for a bare server name. */
    val isUser: Boolean get() = nick != null

    companion object {
        fun parse(raw: String): Prefix {
            val bang = raw.indexOf('!')
            val at = raw.indexOf('@')
            return when {
                bang >= 0 && at > bang -> Prefix(
                    raw = raw,
                    nick = raw.substring(0, bang),
                    user = raw.substring(bang + 1, at),
                    host = raw.substring(at + 1),
                )
                at >= 0 -> Prefix(
                    raw = raw,
                    nick = raw.substring(0, at),
                    host = raw.substring(at + 1),
                )
                // No user/host separators: treat as nick if it has no dot, else a server.
                raw.contains('.') -> Prefix(raw = raw)
                else -> Prefix(raw = raw, nick = raw)
            }
        }
    }
}
