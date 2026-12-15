package org.opendashboard.engine.layout

import org.opendashboard.engine.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontFileTest {
    private val regularBytes = readFixture("fonts/Outfit-Regular.ttf")
    private val regular = FontFile(regularBytes)

    @Test
    fun readsTheNumbersThatDefineALine() {
        assertEquals(1000, regular.unitsPerEm)
        assertEquals(1000, regular.ascent)
        assertEquals(260, regular.descent)
        assertEquals(0, regular.lineGap)
        assertEquals(694, regular.capHeight)
        assertEquals(475, regular.xHeight)
        assertEquals(411, regular.glyphCount)
        assertTrue(regular.hasTrueTypeOutlines)
        assertFalse(regular.hasCffOutlines)
        assertFalse(regular.isVariable)
    }

    @Test
    fun mapsCharactersToGlyphs() {
        assertEquals(1, regular.glyph('A'.code))
        assertEquals(99, regular.glyph('V'.code))
        assertEquals(272, regular.glyph('1'.code))
        assertEquals(301, regular.glyph(' '.code))
        assertEquals(141, regular.glyph(0xE9))
        assertTrue(regular.hasGlyph(0x2026))
        assertFalse(regular.hasGlyph(0x6771), "the font has no Chinese characters")
        assertEquals(0, regular.glyph(-1))
        assertEquals(0, regular.glyph(0x10FFFF))
        assertEquals(0, regular.glyph(0x1F600))
        // Asking twice goes through the small cache and gives the same answer.
        assertEquals(1, regular.glyph('A'.code))
    }

    @Test
    fun readsWidths() {
        val digits = (0..9).map { regular.advance(regular.glyph('0'.code + it)) }
        assertEquals(listOf(656, 347, 541, 538, 598, 541, 564, 525, 550, 564), digits)
        assertEquals(656, regular.digitAdvance)
        assertEquals(208, regular.advance(regular.glyph(' '.code)))
        assertEquals(686, regular.advance(0), "the 'missing' glyph has a width of its own")
        assertEquals(0, regular.advance(-1))
        assertEquals(0, regular.advance(100_000))
    }

    /** Every pair of printable ASCII characters, against values computed independently with fontTools. */
    @Test
    fun findsPairKerningInBothTablesAndThroughExtensions() {
        val expected = HashMap<String, HashMap<Int, Int>>()
        var current = HashMap<Int, Int>()
        for (line in readFixture("fonts/kerning-expected.txt").decodeToString().split('\n')) {
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("font ")) {
                current = HashMap()
                expected[line.substring(5).trim()] = current
                continue
            }
            val parts = line.trim().split(' ')
            current[parts[0].toInt() * 256 + parts[1].toInt()] = parts[2].toInt()
        }
        val sources = mapOf(
            "Outfit-Regular.ttf" to "GPOS",
            "Outfit-ExtraLight.ttf" to "GPOS",
            "Outfit-Medium.ttf" to "GPOS",
            "ODTest-KernTable.ttf" to "kern",
            "ODTest-Extension.ttf" to "GPOS",
        )
        assertEquals(sources.keys, expected.keys)
        for ((file, pairs) in expected) {
            val font = FontFile(readFixture("fonts/$file"))
            assertEquals(sources[file], font.kerningSource, file)
            var kerned = 0
            // Twice: the second round is answered from the cache and must say the same.
            repeat(2) {
                for (a in 0x20..0x7E) {
                    for (b in 0x20..0x7E) {
                        val want = pairs[a * 256 + b] ?: 0
                        val got = font.kerning(font.glyph(a), font.glyph(b))
                        if (got != want) {
                            assertEquals(want, got, "$file: kerning of '${a.toChar()}' and '${b.toChar()}'")
                        }
                        if (got != 0) kerned++
                    }
                }
            }
            assertEquals(pairs.size * 2, kerned, file)
            assertTrue(pairs.size > 1000, "$file: only ${pairs.size} pairs")
        }
    }

    @Test
    fun knowsTheRulesOfTheOlderKernTable() {
        val font = FontFile(readFixture("fonts/ODTest-KernTable.ttf"))
        fun kerning(a: Char, b: Char) = font.kerning(font.glyph(a.code), font.glyph(b.code))
        assertEquals(-95, regular.kerning(regular.glyph('A'.code), regular.glyph('V'.code)))
        assertEquals(-105, kerning('A', 'V'), "two subtables add up; 'minimum' and vertical ones are ignored")
        assertEquals(-1, kerning('T', 'o'), "a subtable marked 'override' replaces the earlier value")
        assertEquals(12, kerning('o', 'o'))
    }

    @Test
    fun addsUpEveryLookupOfTheKernFeature() {
        val font = FontFile(readFixture("fonts/ODTest-Extension.ttf"))
        // -131 from the font's own lookup, -33 from a second lookup whose records start with a placement.
        assertEquals(-164, font.kerning(font.glyph('T'.code), font.glyph('o'.code)))
        assertEquals(-131, regular.kerning(regular.glyph('T'.code), regular.glyph('o'.code)))
    }

    @Test
    fun kerningOfGlyphsThatDoNotExistIsZero() {
        assertEquals(0, regular.kerning(-1, 5))
        assertEquals(0, regular.kerning(5, 70_000))
        assertEquals(0, regular.kerning(0, 0))
        assertEquals(0, regular.kerning(65535, 65535))
    }

    @Test
    fun refusesFilesThatAreNotFonts() {
        assertFailsWith<FontError> { FontFile(ByteArray(0)) }
        assertFailsWith<FontError> { FontFile(ByteArray(11)) }
        assertFailsWith<FontError> { FontFile(ByteArray(4096)) }
        assertFailsWith<FontError> { FontFile("{\"not\": \"a font\"}".encodeToByteArray()) }
        val woff = assertFailsWith<FontError> { FontFile("wOFF".encodeToByteArray() + ByteArray(64)) }
        assertTrue(woff.problem.contains(".woff"))
        val collection = assertFailsWith<FontError> { FontFile("ttcf".encodeToByteArray() + ByteArray(64)) }
        assertTrue(collection.problem.contains(".ttc"))
    }

    @Test
    fun refusesOrSurvivesTruncatedFiles() {
        var refused = 0
        for (length in intArrayOf(12, 13, 100, 300, 1000, 5000, 20000, 40000, regularBytes.size - 1)) {
            if (!opensAndAnswers(regularBytes.copyOf(length))) refused++
        }
        assertTrue(refused >= 8, "only $refused truncated files were refused")
    }

    /**
     * Damaged files: random bytes changed in a real font. Whatever the damage, the reader either refuses the
     * file with a FontError or answers every question without throwing. A fixed seed makes the run repeatable.
     */
    @Test
    fun refusesOrSurvivesDamagedFiles() {
        var seed = 20261215
        fun next(bound: Int): Int {
            seed = seed * 1103515245 + 12345
            return ((seed ushr 8) and 0x7FFFFF) % bound
        }
        var opened = 0
        for (round in 0 until 400) {
            val bytes = regularBytes.copyOf()
            // Some rounds damage the first bytes, where the directory and the small tables are.
            val area = if (round % 2 == 0) 2048 else bytes.size
            repeat(1 + next(8)) { bytes[next(area)] = next(256).toByte() }
            if (opensAndAnswers(bytes)) opened++
        }
        assertTrue(opened > 20, "the test should also reach fonts that still open ($opened did)")
    }

    private fun opensAndAnswers(bytes: ByteArray): Boolean {
        val font = try {
            FontFile(bytes)
        } catch (e: FontError) {
            return false
        }
        var sum = font.digitAdvance
        for (c in 0x20..0x17F) {
            val g = font.glyph(c)
            sum += font.advance(g)
            sum += font.kerning(g, font.glyph(c + 1))
        }
        sum += font.glyph(0x4E00) + font.glyph(0x1F600) + font.kerning(0, font.glyphCount - 1)
        return sum != Int.MIN_VALUE
    }
}
