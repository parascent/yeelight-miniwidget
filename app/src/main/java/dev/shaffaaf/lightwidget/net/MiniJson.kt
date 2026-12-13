package dev.shaffaaf.lightwidget.net

/**
 * Minimal JSON reader/writer for the small Yeelight payloads.
 *
 * The app only needs to emit flat request objects and read reply objects, so a
 * dependency-free implementation keeps the JVM unit tests free of Android
 * stubs. The parser is deliberately strict: incomplete or malformed input
 * throws, and callers skip the offending line.
 */
object MiniJson {

    fun quote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        out.append(String.format("\\u%04x", ch.code))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
        return out.toString()
    }

    fun serialize(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Boolean, is Int, is Long, is Double -> value.toString()
        is List<*> -> value.joinToString(prefix = "[", postfix = "]", separator = ",") { serialize(it) }
        is Map<*, *> -> value.entries.joinToString(prefix = "{", postfix = "}", separator = ",") {
            quote(it.key.toString()) + ":" + serialize(it.value)
        }
        else -> quote(value.toString())
    }

    /** Parses one complete JSON value. Throws [IllegalArgumentException] on bad input. */
    fun parse(text: String): Any? {
        val reader = Reader(text)
        val value = reader.parseValue()
        reader.skipWhitespace()
        if (!reader.atEnd()) throw IllegalArgumentException("trailing data at ${reader.position}")
        return value
    }

    private class Reader(private val text: String) {
        var position = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (!atEnd() && text[position].isWhitespace()) position++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (atEnd()) throw IllegalArgumentException("unexpected end of input")
            return when (text[position]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                position++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                result[key] = parseValue()
                skipWhitespace()
                when {
                    peek('}') -> {
                        position++
                        return result
                    }
                    peek(',') -> position++
                    else -> throw IllegalArgumentException("expected , or } at $position")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek(']')) {
                position++
                return result
            }
            while (true) {
                result.add(parseValue())
                skipWhitespace()
                when {
                    peek(']') -> {
                        position++
                        return result
                    }
                    peek(',') -> position++
                    else -> throw IllegalArgumentException("expected , or ] at $position")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (true) {
                if (atEnd()) throw IllegalArgumentException("unterminated string")
                val ch = text[position++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (atEnd()) throw IllegalArgumentException("bad escape")
                        when (val esc = text[position++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (position + 4 > text.length) throw IllegalArgumentException("bad unicode escape")
                                out.append(text.substring(position, position + 4).toInt(16).toChar())
                                position += 4
                            }
                            else -> throw IllegalArgumentException("bad escape \\$esc")
                        }
                    }
                    else -> out.append(ch)
                }
            }
        }

        private fun parseNumber(): Any {
            val start = position
            if (peek('-')) position++
            while (!atEnd() && (text[position].isDigit() || text[position] in ".eE+-")) position++
            val raw = text.substring(start, position)
            if (raw.isEmpty() || raw == "-") throw IllegalArgumentException("bad number at $start")
            return raw.toLongOrNull() ?: raw.toDoubleOrNull()
            ?: throw IllegalArgumentException("bad number '$raw'")
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, position)) throw IllegalArgumentException("bad literal at $position")
            position += literal.length
            return value
        }

        private fun peek(ch: Char): Boolean = !atEnd() && text[position] == ch

        private fun expect(ch: Char) {
            if (!peek(ch)) throw IllegalArgumentException("expected '$ch' at $position")
            position++
        }
    }
}
