package org.opendashboard.spike.toolchain

/**
 * A small hand-written JSON reader, the alternative to a library that spike 0.1 compares against.
 * Pure Kotlin without platform calls, so the same file can be compiled for JavaScript in spike 0.2.
 *
 * Produces LinkedHashMap, ArrayList, String, Double, Boolean and null.
 * Errors carry the character offset, which is what located validation messages need.
 */
class MiniJson private constructor(private val s: String) {
    private var i = 0

    class ParseError(message: String, val offset: Int) : Exception("$message at offset $offset")

    companion object {
        fun parse(text: String): Any? {
            val p = MiniJson(text)
            p.ws()
            val v = p.value()
            p.ws()
            if (p.i != text.length) p.fail("unexpected trailing characters")
            return v
        }
    }

    private fun fail(message: String): Nothing = throw ParseError(message, i)

    private fun ws() {
        while (i < s.length) {
            val c = s[i]
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++ else break
        }
    }

    private fun value(): Any? {
        if (i >= s.length) fail("unexpected end of input")
        val c = s[i]
        return when {
            c == '{' -> obj()
            c == '[' -> arr()
            c == '"' -> str()
            c == 't' -> literal("true", true)
            c == 'f' -> literal("false", false)
            c == 'n' -> literal("null", null)
            c == '-' || (c in '0'..'9') -> num()
            else -> fail("unexpected character '$c'")
        }
    }

    private fun literal(word: String, v: Any?): Any? {
        if (!s.startsWith(word, i)) fail("invalid literal")
        i += word.length
        return v
    }

    private fun obj(): Map<String, Any?> {
        i++
        val m = LinkedHashMap<String, Any?>()
        ws()
        if (i < s.length && s[i] == '}') {
            i++
            return m
        }
        while (true) {
            ws()
            if (i >= s.length || s[i] != '"') fail("expected a string key")
            val k = str()
            ws()
            if (i >= s.length || s[i] != ':') fail("expected ':'")
            i++
            ws()
            if (m.containsKey(k)) fail("duplicate key \"$k\"")
            m[k] = value()
            ws()
            if (i >= s.length) fail("unterminated object")
            val c = s[i++]
            if (c == ',') continue
            if (c == '}') return m
            i--
            fail("expected ',' or '}'")
        }
    }

    private fun arr(): List<Any?> {
        i++
        val l = ArrayList<Any?>()
        ws()
        if (i < s.length && s[i] == ']') {
            i++
            return l
        }
        while (true) {
            ws()
            l.add(value())
            ws()
            if (i >= s.length) fail("unterminated array")
            val c = s[i++]
            if (c == ',') continue
            if (c == ']') return l
            i--
            fail("expected ',' or ']'")
        }
    }

    private fun str(): String {
        i++
        val start = i
        // Fast path: no escapes, the string is a plain slice of the input.
        while (i < s.length) {
            val c = s[i]
            if (c == '"') {
                val r = s.substring(start, i)
                i++
                return r
            }
            if (c == '\\') break
            if (c < ' ') fail("control character in string")
            i++
        }
        if (i >= s.length) fail("unterminated string")
        val sb = StringBuilder(s.substring(start, i))
        while (true) {
            if (i >= s.length) fail("unterminated string")
            val c = s[i++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (i >= s.length) fail("unterminated escape")
                    when (val e = s[i++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (i + 4 > s.length) fail("incomplete unicode escape")
                            var code = 0
                            for (k in 0 until 4) {
                                val h = s[i + k]
                                val d = when (h) {
                                    in '0'..'9' -> h - '0'
                                    in 'a'..'f' -> h - 'a' + 10
                                    in 'A'..'F' -> h - 'A' + 10
                                    else -> fail("invalid unicode escape")
                                }
                                code = code * 16 + d
                            }
                            i += 4
                            sb.append(code.toChar())
                        }
                        else -> {
                            i--
                            fail("invalid escape '\\$e'")
                        }
                    }
                }
                c < ' ' -> {
                    i--
                    fail("control character in string")
                }
                else -> sb.append(c)
            }
        }
    }

    private fun num(): Double {
        val start = i
        if (s[i] == '-') i++
        if (i >= s.length) fail("incomplete number")
        if (s[i] == '0') {
            i++
        } else if (s[i] in '1'..'9') {
            while (i < s.length && s[i] in '0'..'9') i++
        } else {
            fail("invalid number")
        }
        if (i < s.length && s[i] == '.') {
            i++
            val d = i
            while (i < s.length && s[i] in '0'..'9') i++
            if (i == d) fail("invalid number")
        }
        if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
            i++
            if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
            val d = i
            while (i < s.length && s[i] in '0'..'9') i++
            if (i == d) fail("invalid number")
        }
        return s.substring(start, i).toDouble()
    }
}

/** Counts every value in a parsed tree, to check that two readers saw the same document. */
fun countJsonValues(v: Any?): Int = when (v) {
    is Map<*, *> -> 1 + v.values.sumOf { countJsonValues(it) }
    is List<*> -> 1 + v.sumOf { countJsonValues(it) }
    else -> 1
}
