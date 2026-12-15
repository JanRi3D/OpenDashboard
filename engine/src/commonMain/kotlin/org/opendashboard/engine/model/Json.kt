package org.opendashboard.engine.model

/**
 * A JSON document as a tree in which every value knows where it stood in the text.
 * The positions are what lets a validation message point at the exact place of a problem.
 */
sealed class JsonValue(
    /** Character offset of the value's first character. */
    val offset: Int,
) {
    /** The kind of value in the words a message uses: "an object", "a number". */
    abstract val kindName: String
}

class JsonNull(offset: Int) : JsonValue(offset) {
    override val kindName: String get() = "null"
}

class JsonBoolean(offset: Int, val value: Boolean) : JsonValue(offset) {
    override val kindName: String get() = "true or false"
}

class JsonNumber(offset: Int, val value: Double) : JsonValue(offset) {
    override val kindName: String get() = "a number"
}

class JsonString(offset: Int, val value: String) : JsonValue(offset) {
    override val kindName: String get() = "a text"
}

class JsonArray(offset: Int, val items: List<JsonValue>) : JsonValue(offset) {
    override val kindName: String get() = "a list"

    val size: Int get() = items.size

    operator fun get(index: Int): JsonValue = items[index]
}

/** Members keep the order in which they were written. */
class JsonObject(
    offset: Int,
    private val names: List<String>,
    private val nameOffsets: IntArray,
    private val values: List<JsonValue>,
) : JsonValue(offset) {
    private val index = HashMap<String, Int>(names.size * 2)

    init {
        for (i in names.indices) index[names[i]] = i
    }

    override val kindName: String get() = "an object"

    val size: Int get() = names.size

    val keys: List<String> get() = names

    operator fun get(name: String): JsonValue? {
        val i = index[name] ?: return null
        return values[i]
    }

    fun has(name: String): Boolean = index.containsKey(name)

    /** Offset of the member's name, for messages about the member itself (unknown name, missing partner). */
    fun keyOffset(name: String): Int {
        val i = index[name] ?: return offset
        return nameOffsets[i]
    }

    fun nameAt(i: Int): String = names[i]

    fun valueAt(i: Int): JsonValue = values[i]

    fun keyOffsetAt(i: Int): Int = nameOffsets[i]
}

/** A JSON text that could not be read. [offset] is where reading stopped. */
class JsonSyntaxError(val problem: String, val offset: Int) : Exception("$problem at offset $offset")

/**
 * A small JSON reader written for this engine.
 *
 * - Pure Kotlin without platform calls: the same code runs in the launcher and in the Studio.
 * - Every value keeps its position.
 * - Strict: no comments, no trailing commas, no duplicate member names.
 * - Bounded: nesting deeper than [MAX_DEPTH] is refused, so a hostile file cannot exhaust the stack.
 * - Numbers written with up to 15 digits are converted with one exactly rounded operation, so they come out
 *   the same on every runtime, including old Android.
 *
 * A JSON library would do the same job at about ten times the size of this whole engine in the browser bundle
 * (Phase 0 report, section 4.2).
 */
class JsonReader private constructor(private val s: String) {
    private var i = 0
    private var depth = 0

    companion object {
        const val MAX_DEPTH = 128

        /** Reads one document. Throws [JsonSyntaxError]. */
        fun parse(text: String): JsonValue {
            val p = JsonReader(text)
            // A byte order mark at the start is tolerated; some editors on Windows write one.
            if (text.isNotEmpty() && text[0] == '﻿') p.i = 1
            p.ws()
            val v = p.value()
            p.ws()
            if (p.i != text.length) p.fail("There is unexpected text after the end of the document")
            return v
        }

        /** Reads one document and reports a syntax error as a finding. Returns null when the text is not JSON. */
        fun parse(source: SourceFile, diagnostics: Diagnostics): JsonValue? = try {
            parse(source.text)
        } catch (e: JsonSyntaxError) {
            diagnostics.error("json.syntax", e.problem + ".", source, minOf(e.offset, source.text.length))
            null
        }

        private val POWERS_OF_TEN = doubleArrayOf(
            1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11,
            1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18, 1e19, 1e20, 1e21, 1e22,
        )
    }

    private fun fail(problem: String): Nothing = throw JsonSyntaxError(problem, i)

    private fun ws() {
        while (i < s.length) {
            val c = s[i]
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') i++ else break
        }
    }

    private fun value(): JsonValue {
        if (i >= s.length) fail("The document ends where a value was expected")
        val c = s[i]
        return when {
            c == '{' -> obj()
            c == '[' -> arr()
            c == '"' -> {
                val at = i
                JsonString(at, str())
            }

            c == 't' -> {
                val at = i
                literal("true")
                JsonBoolean(at, true)
            }

            c == 'f' -> {
                val at = i
                literal("false")
                JsonBoolean(at, false)
            }

            c == 'n' -> {
                val at = i
                literal("null")
                JsonNull(at)
            }

            c == '-' || (c in '0'..'9') -> num()
            else -> fail("Unexpected character '$c' where a value was expected")
        }
    }

    private fun literal(word: String) {
        if (!s.startsWith(word, i)) fail("Unknown word where a value was expected")
        i += word.length
    }

    private fun enter() {
        if (++depth > MAX_DEPTH) fail("The document is nested more than $MAX_DEPTH levels deep")
    }

    private fun obj(): JsonObject {
        val at = i
        enter()
        i++
        val names = ArrayList<String>()
        val offsets = ArrayList<Int>()
        val values = ArrayList<JsonValue>()
        var seen: HashSet<String>? = null
        ws()
        if (i < s.length && s[i] == '}') {
            i++
            depth--
            return JsonObject(at, names, IntArray(0), values)
        }
        while (true) {
            ws()
            if (i >= s.length || s[i] != '"') fail("A member name in double quotes was expected")
            val nameAt = i
            val name = str()
            // A linear scan is faster than a set for the small objects themes consist of.
            if (names.size < 8) {
                if (names.contains(name)) duplicate(name, nameAt)
            } else {
                val set = seen ?: HashSet<String>(names).also { seen = it }
                if (!set.add(name)) duplicate(name, nameAt)
            }
            ws()
            if (i >= s.length || s[i] != ':') fail("A ':' was expected after the member name")
            i++
            ws()
            names.add(name)
            offsets.add(nameAt)
            values.add(value())
            ws()
            if (i >= s.length) fail("The document ends inside an object")
            val c = s[i]
            if (c == ',') {
                i++
                continue
            }
            if (c == '}') {
                i++
                depth--
                val offsetArray = IntArray(offsets.size)
                for (k in offsetArray.indices) offsetArray[k] = offsets[k]
                return JsonObject(at, names, offsetArray, values)
            }
            fail("A ',' or '}' was expected")
        }
    }

    private fun duplicate(name: String, at: Int): Nothing {
        i = at
        fail("The member \"$name\" appears twice in the same object")
    }

    private fun arr(): JsonArray {
        val at = i
        enter()
        i++
        val items = ArrayList<JsonValue>()
        ws()
        if (i < s.length && s[i] == ']') {
            i++
            depth--
            return JsonArray(at, items)
        }
        while (true) {
            ws()
            items.add(value())
            ws()
            if (i >= s.length) fail("The document ends inside a list")
            val c = s[i]
            if (c == ',') {
                i++
                continue
            }
            if (c == ']') {
                i++
                depth--
                return JsonArray(at, items)
            }
            fail("A ',' or ']' was expected")
        }
    }

    private fun str(): String {
        i++
        val start = i
        // Fast path: no escapes, the text is a plain slice of the input.
        while (i < s.length) {
            val c = s[i]
            if (c == '"') {
                val r = s.substring(start, i)
                i++
                return r
            }
            if (c == '\\') break
            if (c < ' ') fail("A text contains a control character; write it as an escape such as \\n")
            i++
        }
        if (i >= s.length) fail("The document ends inside a text")
        val sb = StringBuilder(s.length - start)
        sb.append(s, start, i)
        while (true) {
            if (i >= s.length) fail("The document ends inside a text")
            val c = s[i++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (i >= s.length) fail("The document ends inside an escape")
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
                            if (i + 4 > s.length) fail("A \\u escape needs four hexadecimal digits")
                            var code = 0
                            for (k in 0 until 4) {
                                val h = s[i + k]
                                val d = when (h) {
                                    in '0'..'9' -> h - '0'
                                    in 'a'..'f' -> h - 'a' + 10
                                    in 'A'..'F' -> h - 'A' + 10
                                    else -> fail("A \\u escape needs four hexadecimal digits")
                                }
                                code = code * 16 + d
                            }
                            i += 4
                            sb.append(code.toChar())
                        }

                        else -> {
                            i--
                            fail("Unknown escape '\\$e'")
                        }
                    }
                }

                c < ' ' -> {
                    i--
                    fail("A text contains a control character; write it as an escape such as \\n")
                }

                else -> sb.append(c)
            }
        }
    }

    private fun num(): JsonNumber {
        val start = i
        val negative = s[i] == '-'
        if (negative) i++
        if (i >= s.length) fail("A number is incomplete")
        // Digits are collected into one floating-point number as long as that stays exact (15 digits).
        var mantissa = 0.0
        var digits = 0
        var exponent = 0
        val intStart = i
        if (s[i] == '0') {
            i++
            if (i < s.length && s[i] in '0'..'9') fail("A number must not start with a zero")
        } else if (s[i] in '1'..'9') {
            while (i < s.length && s[i] in '0'..'9') {
                mantissa = mantissa * 10.0 + (s[i] - '0')
                digits++
                i++
            }
        } else {
            fail("A digit was expected")
        }
        if (i == intStart) fail("A digit was expected")
        if (i < s.length && s[i] == '.') {
            i++
            val d = i
            while (i < s.length && s[i] in '0'..'9') {
                mantissa = mantissa * 10.0 + (s[i] - '0')
                // Leading zeros of a number below one do not count as digits of precision.
                if (mantissa != 0.0) digits++
                exponent--
                i++
            }
            if (i == d) fail("A digit was expected after the decimal point")
        }
        val simple = digits <= 15
        if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
            i++
            var expNegative = false
            if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                expNegative = s[i] == '-'
                i++
            }
            val d = i
            var e = 0
            while (i < s.length && s[i] in '0'..'9') {
                if (e < 10000) e = e * 10 + (s[i] - '0')
                i++
            }
            if (i == d) fail("A digit was expected in the exponent")
            exponent += if (expNegative) -e else e
        }
        val value: Double
        if (simple && exponent >= -22 && exponent <= 22) {
            // Both operands are exact, so this single multiplication or division is correctly rounded
            // by every runtime that follows IEEE 754.
            val magnitude = if (exponent < 0) mantissa / POWERS_OF_TEN[-exponent] else mantissa * POWERS_OF_TEN[exponent]
            value = if (negative) -magnitude else magnitude
        } else {
            value = s.substring(start, i).toDouble()
        }
        if (value.isInfinite() || value.isNaN()) {
            i = start
            fail("A number is too large")
        }
        return JsonNumber(start, value)
    }
}
