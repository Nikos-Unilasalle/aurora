package com.aurora.irc.net

/**
 * Decides whether an incoming message highlights the user.
 *
 * Pure and Android-free so it can be unit-tested. Uses IRC-aware word
 * boundaries: a nick may contain `[]\`_^{|}-`, which a naive `\b` regex would
 * mis-handle, so we check the surrounding characters ourselves.
 */
object MentionMatcher {

    /** Characters that can appear inside an IRC nick — a match must not be flanked by these. */
    private const val NICK_CHARS =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789[]\\`_^{|}-"

    /** True if [text] mentions the user's [nick] or any of [keywords] as a whole token. */
    fun isHighlight(text: String, nick: String, keywords: List<String> = emptyList()): Boolean {
        val words = (listOf(nick) + keywords).filter { it.isNotBlank() }
        return words.any { containsToken(text, it) }
    }

    private fun containsToken(text: String, token: String): Boolean {
        var from = 0
        while (true) {
            val idx = text.indexOf(token, from, ignoreCase = true)
            if (idx < 0) return false
            val before = idx - 1
            val after = idx + token.length
            val leftOk = before < 0 || text[before] !in NICK_CHARS
            val rightOk = after >= text.length || text[after] !in NICK_CHARS
            if (leftOk && rightOk) return true
            from = idx + 1
        }
    }
}
