package com.aurora.irc

/**
 * Parses and serializes IRC protocol lines per RFC 1459 + IRCv3 message-tags.
 *
 * Pure, stateless, allocation-light. No I/O — feed it lines, get [IrcMessage].
 */
object IrcParser {

    private const val TAG_PREFIX = '@'
    private const val SOURCE_PREFIX = ':'

    /** IRCv3 tag-value unescape table: escaped char -> real char. */
    private val UNESCAPE = mapOf(
        ':' to ';', 's' to ' ', '\\' to '\\', 'r' to '\r', 'n' to '\n',
    )

    /** IRCv3 tag-value escape table: real char -> escaped char. */
    private val ESCAPE = mapOf(
        ';' to ':', ' ' to 's', '\\' to '\\', '\r' to 'r', '\n' to 'n',
    )

    /**
     * Parse one raw line (without trailing CRLF) into an [IrcMessage].
     *
     * @throws IrcParseException on a structurally invalid line (empty / no command).
     */
    fun parse(line: String): IrcMessage {
        var rest = line.trimEnd('\r', '\n')
        if (rest.isEmpty()) throw IrcParseException("empty line")

        val tags = if (rest[0] == TAG_PREFIX) {
            val end = rest.indexOf(' ')
            if (end < 0) throw IrcParseException("tags without command: $line")
            val parsed = parseTags(rest.substring(1, end))
            rest = rest.substring(end + 1).trimStart(' ')
            parsed
        } else emptyMap()

        val source = if (rest.isNotEmpty() && rest[0] == SOURCE_PREFIX) {
            val end = rest.indexOf(' ')
            if (end < 0) throw IrcParseException("source without command: $line")
            val raw = rest.substring(1, end)
            rest = rest.substring(end + 1).trimStart(' ')
            Prefix.parse(raw)
        } else null

        val (command, params) = parseCommandAndParams(rest, line)
        return IrcMessage(tags = tags, source = source, command = command, params = params)
    }

    private fun parseCommandAndParams(input: String, original: String): Pair<String, List<String>> {
        if (input.isEmpty()) throw IrcParseException("missing command: $original")
        val params = mutableListOf<String>()
        var i = 0
        // Command token.
        val cmdEnd = input.indexOf(' ', i).let { if (it < 0) input.length else it }
        val command = input.substring(i, cmdEnd).uppercase()
        if (command.isEmpty()) throw IrcParseException("missing command: $original")
        i = cmdEnd

        while (i < input.length) {
            // Skip the single separating space.
            while (i < input.length && input[i] == ' ') i++
            if (i >= input.length) break
            if (input[i] == SOURCE_PREFIX) {
                // Trailing param: everything after ':' verbatim, spaces included.
                params.add(input.substring(i + 1))
                break
            }
            val end = input.indexOf(' ', i).let { if (it < 0) input.length else it }
            params.add(input.substring(i, end))
            i = end
        }
        return command to params
    }

    private fun parseTags(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (pair in raw.split(';')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq < 0) {
                out[pair] = ""
            } else {
                out[pair.substring(0, eq)] = unescapeTagValue(pair.substring(eq + 1))
            }
        }
        return out
    }

    private fun unescapeTagValue(value: String): String {
        if ('\\' !in value) return value
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                sb.append(UNESCAPE[value[i + 1]] ?: value[i + 1])
                i += 2
            } else if (c == '\\') {
                // Lone trailing backslash is dropped per spec.
                i++
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun escapeTagValue(value: String): String {
        val sb = StringBuilder(value.length)
        for (c in value) sb.append(ESCAPE[c]?.let { "\\$it" } ?: c)
        return sb.toString()
    }

    /** Serialize a message back to a wire line (no trailing CRLF). */
    fun serialize(msg: IrcMessage): String {
        val sb = StringBuilder()
        if (msg.tags.isNotEmpty()) {
            sb.append(TAG_PREFIX)
            msg.tags.entries.joinTo(sb, ";") { (k, v) ->
                if (v.isEmpty()) k else "$k=${escapeTagValue(v)}"
            }
            sb.append(' ')
        }
        msg.source?.let { sb.append(SOURCE_PREFIX).append(it.raw).append(' ') }
        sb.append(msg.command)
        msg.params.forEachIndexed { idx, p ->
            val isLast = idx == msg.params.lastIndex
            sb.append(' ')
            if (isLast && (p.isEmpty() || ' ' in p || p.startsWith(SOURCE_PREFIX))) {
                sb.append(SOURCE_PREFIX)
            }
            sb.append(p)
        }
        return sb.toString()
    }
}

class IrcParseException(message: String) : RuntimeException(message)
