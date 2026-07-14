package com.aurora.irc

/**
 * Everything needed to connect to and register on one IRC network.
 *
 * Immutable — build once from user settings, pass down.
 */
data class ServerConfig(
    val host: String,
    val port: Int = 6697,
    val useTls: Boolean = true,
    val nick: String,
    val username: String = nick,
    val realName: String = nick,
    /** Optional SASL PLAIN credentials; when null, SASL is skipped. */
    val sasl: SaslCredentials? = null,
    /** Channels to auto-join once registered. */
    val autoJoin: List<String> = emptyList(),
    /** IRCv3 capabilities to request when the server offers them. */
    val requestedCaps: Set<String> = DEFAULT_CAPS,
) {
    companion object {
        val DEFAULT_CAPS = setOf(
            "sasl",
            "server-time",
            "message-tags",
            "account-tag",
            "away-notify",
            "chghost",
            "extended-join",
            "multi-prefix",
            "echo-message",
            "batch",
            "labeled-response",
            "draft/chathistory",
            "draft/message-tags",
            "draft/react",
            "draft/reply",
        )
    }
}

data class SaslCredentials(val user: String, val password: String)
