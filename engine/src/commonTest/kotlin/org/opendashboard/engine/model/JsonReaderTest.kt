package org.opendashboard.engine.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonReaderTest {
    private fun number(text: String): Double = (JsonReader.parse(text) as JsonNumber).value

    private fun failsAt(text: String): Int = assertFailsWith<JsonSyntaxError> { JsonReader.parse(text) }.offset

    @Test
    fun readsEveryKindOfValue() {
        val root = JsonReader.parse("""{"a": [1, -2.5, true, false, null, "x"], "b": {}}""") as JsonObject
        assertEquals(listOf("a", "b"), root.keys)
        val a = root["a"] as JsonArray
        assertEquals(6, a.size)
        assertEquals(1.0, (a[0] as JsonNumber).value)
        assertEquals(-2.5, (a[1] as JsonNumber).value)
        assertEquals(true, (a[2] as JsonBoolean).value)
        assertEquals(false, (a[3] as JsonBoolean).value)
        assertIs<JsonNull>(a[4])
        assertEquals("x", (a[5] as JsonString).value)
        assertEquals(0, (root["b"] as JsonObject).size)
        assertNull(root["c"])
    }

    @Test
    fun keepsPositions() {
        val text = "{\n  \"box\": { \"left\": 12 }\n}"
        val root = JsonReader.parse(text) as JsonObject
        val box = root["box"] as JsonObject
        val source = SourceFile("pages/home.json", text)
        assertEquals(4, root.keyOffset("box"))
        assertEquals(2, source.lineOf(root.keyOffset("box")))
        assertEquals(3, source.columnOf(root.keyOffset("box")))
        assertEquals(2, source.lineOf(box["left"]!!.offset))
        assertEquals(20, source.columnOf(box["left"]!!.offset))
        assertEquals(1, source.lineOf(0))
        assertEquals(3, source.lineOf(text.length - 1))
    }

    @Test
    fun readsEscapes() {
        val s = (JsonReader.parse("\"a\\n\\t\\\"\\\\\\/\\u00e9\\ud83d\\ude00\"") as JsonString).value
        assertEquals("a\n\t\"\\/\u00e9\ud83d\ude00", s)
    }

    @Test
    fun readsNumbersExactly() {
        assertEquals(0.0, number("0"))
        assertEquals(128.0, number("128"))
        assertEquals(-0.02, number("-0.02"))
        assertEquals(0.23, number("0.23"))
        assertEquals(1.15, number("1.15"))
        assertEquals(2.2, number("2.2"))
        assertEquals(1e3, number("1e3"))
        assertEquals(1.5e-7, number("1.5E-7"))
        assertEquals(123456789012345.0, number("123456789012345"))
        assertEquals(0.000123, number("0.000123"))
        // Too many digits for the exact path: the runtime's own conversion is used.
        assertEquals(0.1234567890123456789, number("0.1234567890123456789"))
        assertEquals(12345678901234567890.0, number("12345678901234567890"))
        assertEquals(1e300, number("1e300"))
    }

    @Test
    fun refusesWhatIsNotJson() {
        assertEquals(0, failsAt(""))
        assertEquals(1, failsAt("{"))
        assertEquals(7, failsAt("""{"a":1,}"""))
        assertEquals(3, failsAt("[1,]"))
        assertEquals(4, failsAt("[1] 2"))
        assertEquals(1, failsAt("01"))
        assertEquals(2, failsAt("1."))
        assertEquals(0, failsAt("1e999"))
        assertEquals(0, failsAt("// comment\n1"))
        assertEquals(0, failsAt("nul"))
        assertEquals(1, failsAt("{a:1}"))
        assertEquals(3, failsAt("\"a\\x\""))
        assertEquals(2, failsAt("\"a\nb\""))
    }

    @Test
    fun refusesDuplicateNames() {
        val e = assertFailsWith<JsonSyntaxError> { JsonReader.parse("""{"id": 1, "id": 2}""") }
        assertEquals(10, e.offset)
        assertTrue(e.problem.contains("\"id\""))
        // More than eight members switches to the set-based check.
        val many = (0 until 12).joinToString(",") { "\"k$it\":0" }
        assertFailsWith<JsonSyntaxError> { JsonReader.parse("{$many,\"k3\":1}") }
    }

    @Test
    fun refusesExtremeNesting() {
        val ok = "[".repeat(JsonReader.MAX_DEPTH) + "]".repeat(JsonReader.MAX_DEPTH)
        assertIs<JsonArray>(JsonReader.parse(ok))
        val tooDeep = "[".repeat(JsonReader.MAX_DEPTH + 1) + "]".repeat(JsonReader.MAX_DEPTH + 1)
        assertFailsWith<JsonSyntaxError> { JsonReader.parse(tooDeep) }
        // A file of nothing but opening brackets must end with an error, not with a stack overflow.
        assertFailsWith<JsonSyntaxError> { JsonReader.parse("[".repeat(100_000)) }
    }

    @Test
    fun reportsSyntaxErrorsAsFindings() {
        val source = SourceFile("theme.json", "{\n  \"tokens\": [1,\n}")
        val diagnostics = Diagnostics()
        assertNull(JsonReader.parse(source, diagnostics))
        assertEquals(1, diagnostics.errorCount)
        val d = diagnostics.items[0]
        assertEquals("json.syntax", d.code)
        assertEquals(3, d.line)
        assertEquals(1, d.column)
        assertEquals("theme.json:3:1: error [json.syntax] Unexpected character '}' where a value was expected.", d.toString())
    }

    @Test
    fun toleratesAByteOrderMark() {
        assertIs<JsonObject>(JsonReader.parse("\uFEFF{}"))
    }

    @Test
    fun keepsTheListOfFindingsBounded() {
        val diagnostics = Diagnostics(limit = 3)
        repeat(10) { diagnostics.error("x", "y", null) }
        assertEquals(3, diagnostics.items.size)
        assertEquals(7, diagnostics.dropped)
        assertEquals(10, diagnostics.errorCount)
    }
}
