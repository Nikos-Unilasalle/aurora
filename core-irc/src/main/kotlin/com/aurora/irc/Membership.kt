package com.aurora.irc

/**
 * A channel member: bare nick plus the highest mode-prefix the server reported
 * (`~` owner, `&` admin, `@` op, `%` halfop, `+` voice, or none).
 */
data class Member(val nick: String, val prefix: Char?) {
    /** Sort rank — owners first, plain members last. */
    val rank: Int get() = PREFIX_ORDER.indexOf(prefix).let { if (it < 0) PREFIX_ORDER.size else it }

    companion object {
        /** Common PREFIX modes, strongest to weakest; nulls sort after all of these. */
        private val PREFIX_ORDER = listOf('~', '&', '@', '%', '+')
        private val PREFIX_CHARS = PREFIX_ORDER.toSet()

        /** Parse a NAMES token such as "@nick" or "+bob" (multi-prefix: take strongest). */
        fun parse(token: String): Member {
            var i = 0
            var strongest: Char? = null
            while (i < token.length && token[i] in PREFIX_CHARS) {
                if (strongest == null) strongest = token[i]
                i++
            }
            return Member(nick = token.substring(i), prefix = strongest)
        }
    }
}
