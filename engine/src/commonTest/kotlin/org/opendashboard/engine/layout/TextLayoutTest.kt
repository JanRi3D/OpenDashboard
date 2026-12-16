package org.opendashboard.engine.layout

import org.opendashboard.engine.readFixture
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Text layout with Outfit Regular at size 100, where one design unit is ten font units.
 * The expected widths were computed independently with fontTools: glyph widths plus pair kerning.
 */
class TextLayoutTest {
    private val regular = FontFile(readFixture("fonts/Outfit-Regular.ttf"))
    private val layouter = TextLayouter()
    private val block = TextBlock()
    private val plain = TextStyle(regular, 100.0)
    private val pangram = "The quick brown fox jumps over the lazy dog"

    private fun layout(
        text: String,
        style: TextStyle = plain,
        maxWidth: Double = TextLayouter.UNBOUNDED,
        maxLines: Int = 0,
        ellipsis: Boolean = false,
    ): TextBlock {
        layouter.layout(text, style, maxWidth, maxLines, ellipsis, block)
        return block
    }

    private fun assertNear(expected: Double, actual: Double, what: String = "") {
        assertTrue(abs(expected - actual) < 1e-9, "$what expected $expected but was $actual")
    }

    private fun lineText(b: TextBlock, line: Int): String {
        val sb = StringBuilder()
        for (i in b.lineStart[line] until b.lineStart[line + 1]) sb.append(b.codePoints[i].toChar())
        return sb.toString()
    }

    private fun lines(b: TextBlock): List<String> = (0 until b.lineCount).map { lineText(b, it) }

    @Test
    fun measuresWithPairKerning() {
        assertNear(223.3, layout("12:47").width)
        assertNear(363.1, layout("AVATAR").width) // 403.1 without kerning
        assertNear(106.0, layout("To").width)
        assertNear(638.1, layout("Range 420 km").width)
        assertNear(1947.8, layout(pangram).width)
        assertEquals(1, block.lineCount)
        assertEquals(43, block.glyphCount)
        assertNear(126.0, block.height)
        assertNear(126.0, block.lineHeight)
        assertNear(100.0, block.firstBaseline)
        assertEquals(0, block.missingGlyphs)
        assertFalse(block.truncated)
        assertFalse(block.needsPlatformShaping)
    }

    @Test
    fun placesEveryGlyph() {
        val b = layout("AVA")
        assertEquals(listOf(1, 99, 1), b.glyphs.take(3))
        assertEquals(listOf(65, 86, 65), b.codePoints.take(3))
        val a = regular.advance(1)
        val v = regular.advance(99)
        assertNear(0.0, b.x[0])
        assertNear((a - 95) / 10.0, b.x[1])
        assertNear((a - 95 + v + regular.kerning(99, 1)) / 10.0, b.x[2])
        assertNear((a - 95 + v + regular.kerning(99, 1) + a) / 10.0, b.width)
    }

    @Test
    fun addsTrackingBetweenCharactersOnly() {
        // Five characters have four gaps: 2233 - 4 * 20 font units.
        assertNear(215.3, layout("12:47", TextStyle(regular, 100.0, tracking = -0.02)).width)
        assertNear(98.1, layout("W", TextStyle(regular, 100.0, tracking = 0.5)).width)
    }

    @Test
    fun fixedWidthDigitsDoNotMoveAndAreNotKerned() {
        val style = TextStyle(regular, 100.0, tabularDigits = true)
        val b = layout("12:47", style)
        assertNear(289.5, b.width)
        // Each digit is centred in a cell 65.6 wide; the colon keeps its own width and no kerning.
        assertNear(15.45, b.x[0])
        assertNear(71.35, b.x[1])
        assertNear(131.2, b.x[2])
        assertNear(161.2, b.x[3])
        assertNear(230.45, b.x[4])
        // Every minute of a day: the colon and the line end never move.
        for (minute in 0 until 1440) {
            val hours = minute / 60
            val minutes = minute % 60
            val text = "${hours / 10}${hours % 10}:${minutes / 10}${minutes % 10}"
            layout(text, style)
            if (abs(block.width - 289.5) > 1e-9 || abs(block.x[2] - 131.2) > 1e-9) {
                assertEquals("289.5 / 131.2", "${block.width} / ${block.x[2]}", text)
            }
        }
        // Without it the width changes from minute to minute.
        assertTrue(abs(layout("11:11").width - layout("00:00").width) > 50.0)
    }

    @Test
    fun usesTheLineHeightOfTheStyle() {
        val b = layout("12:47", TextStyle(regular, 128.0, lineHeight = 1.0))
        assertNear(128.0, b.lineHeight)
        assertNear(128.0, b.height)
        // The font's own height (1.26 of the size) is centred in the line.
        assertNear((128.0 - 161.28) / 2.0 + 128.0, b.firstBaseline)
        assertNear(2233 * 0.128, b.width)
    }

    @Test
    fun changesCaseBeforeMeasuring() {
        val b = layout("Range", TextStyle(regular, 100.0, case = TextStyle.CASE_UPPER))
        assertEquals("RANGE", lineText(b, 0))
        assertEquals("speed", lineText(layout("SPEED", TextStyle(regular, 100.0, case = TextStyle.CASE_LOWER)), 0))
    }

    @Test
    fun breaksLinesAtSpaces() {
        val b = layout(pangram, maxWidth = 500.0)
        assertEquals(listOf("The quick ", "brown fox ", "jumps over ", "the lazy ", "dog"), lines(b))
        // The space at the end of a line hangs and does not count.
        assertNear(422.7, b.lineWidth[0])
        assertNear(445.3, b.lineWidth[1])
        assertNear(481.4, b.lineWidth[2])
        assertNear(342.5, b.lineWidth[3])
        assertNear(172.7, b.lineWidth[4])
        assertNear(481.4, b.width)
        assertNear(5 * 126.0, b.height)
        assertEquals(43, b.glyphCount)
        // Every line starts at zero.
        for (line in 0 until b.lineCount) assertNear(0.0, b.x[b.lineStart[line]])
        assertFalse(b.truncated)
    }

    @Test
    fun aLineThatFitsExactlyIsNotBroken() {
        // Measured, then laid out again at exactly the measured width: this is what a box that hugs its text does.
        for (text in listOf("The quick", pangram, "Range 420 km", "12:47")) {
            for (size in listOf(100.0, 128.0, 24.0, 17.3, 88.0 * 0.8)) {
                val style = TextStyle(regular, size, tracking = -0.02)
                val measured = layout(text, style).width
                assertEquals(1, layout(text, style, maxWidth = measured).lineCount, "$text at $size")
            }
        }
        assertEquals(2, layout("The quick", maxWidth = 422.6).lineCount)
        assertEquals(listOf("The ", "quick"), lines(block))
    }

    @Test
    fun breaksAfterHyphensAndInsideWordsThatAreTooLong() {
        val hyphen = layout("well-known fact", maxWidth = 300.0)
        assertEquals(listOf("well-", "known ", "fact"), lines(hyphen))
        assertNear(217.7, hyphen.lineWidth[0])
        assertNear(288.0, hyphen.lineWidth[1])
        assertNear(180.5, hyphen.lineWidth[2])

        val long = layout("WWWWWWWW", maxWidth = 250.0)
        assertEquals(listOf("WW", "WW", "WW", "WW"), lines(long))
        assertNear(193.4, long.lineWidth[0])
        assertNear(193.4, long.lineWidth[3])

        // A no-break space keeps its neighbours on one line; an ordinary space would break after "quick".
        assertEquals(listOf("The ", "quick\u00A0brown ", "fox"), lines(layout("The quick\u00A0brown fox", maxWidth = 600.0)))
        assertEquals(listOf("The quick ", "brown fox"), lines(layout("The quick brown fox", maxWidth = 600.0)))

        // Narrower than one character: still one character per line, never an endless loop.
        assertEquals(3, layout("WWW", maxWidth = 1.0).lineCount)
    }

    @Test
    fun keepsLineBreaksOfTheText() {
        assertEquals(listOf("A", "B"), lines(layout("A\nB")))
        assertEquals(listOf("A", "", "B"), lines(layout("A\r\n\r\nB")))
        assertNear(0.0, block.lineWidth[1])
        assertNear(3 * 126.0, block.height)
        assertEquals(listOf("A", ""), lines(layout("A\n")))
    }

    @Test
    fun anEmptyTextStillOccupiesOneLine() {
        val b = layout("")
        assertEquals(1, b.lineCount)
        assertEquals(0, b.glyphCount)
        assertNear(0.0, b.width)
        assertNear(126.0, b.height)
        assertEquals(0, b.lineStart[1])
    }

    @Test
    fun cutsWithAnEllipsis() {
        val b = layout(pangram, maxWidth = 500.0, maxLines = 2, ellipsis = true)
        assertTrue(b.truncated)
        assertEquals(listOf("The quick ", "brown fo…"), lines(b))
        // "brown fox" would leave no room for the mark, so the x goes as well.
        assertNear(471.4, b.lineWidth[1])
        assertNear(396.4, b.x[b.glyphCount - 1])
        assertNear(471.4, b.width)
        assertNear(2 * 126.0, b.height)

        val single = layout("Range 420 km", maxWidth = 400.0, maxLines = 1, ellipsis = true)
        assertEquals(listOf("Range…"), lines(single))
        assertNear(359.6, single.width)

        val fits = layout("Range 420 km", maxWidth = 700.0, maxLines = 1, ellipsis = true)
        assertFalse(fits.truncated)
        assertEquals(listOf("Range 420 km"), lines(fits))
    }

    @Test
    fun dropsLinesWithoutAnEllipsis() {
        val b = layout(pangram, maxWidth = 500.0, maxLines = 2)
        assertTrue(b.truncated)
        assertEquals(listOf("The quick ", "brown fox "), lines(b))
        assertEquals(20, b.glyphCount)
        assertNear(445.3, b.width)

        assertTrue(layout("A\nB", maxLines = 1).truncated)
        assertEquals(listOf("A"), lines(block))
        assertTrue(layout("A\n\nB", maxLines = 2, ellipsis = true).truncated)
        assertEquals(listOf("A", "…"), lines(block))
    }

    @Test
    fun cutsFixedWidthDigitsByTheirCells() {
        val style = TextStyle(regular, 100.0, tabularDigits = true)
        val b = layout("12:47 12:47", style, maxWidth = 350.0, maxLines = 1, ellipsis = true)
        assertEquals(listOf("12:4…"), lines(b))
        assertNear(298.9, b.width)
    }

    @Test
    fun usesThreeDotsWhenTheFontHasNoEllipsis() {
        val font = FontFile(readFixture("fonts/ODTest-KernTable.ttf"))
        assertFalse(font.hasGlyph(0x2026))
        val b = layout("Range 420 km", TextStyle(font, 100.0), maxWidth = 400.0, maxLines = 1, ellipsis = true)
        assertEquals(listOf("Range..."), lines(b))
        assertNear(371.6, b.width)
    }

    @Test
    fun breaksBetweenChineseCharactersAndCountsMissingGlyphs() {
        val b = layout("東京都港区", maxWidth = 150.0)
        assertEquals(5, b.missingGlyphs)
        assertEquals(3, b.lineCount)
        assertEquals(listOf(0, 2, 4, 5), b.lineStart.take(4))
        assertNear(137.2, b.lineWidth[0])
        assertFalse(b.needsPlatformShaping)
    }

    @Test
    fun takesTheWidthOfForeignCharactersFromThePlatform() {
        val own = FontFile(readFixture("fonts/Outfit-Regular.ttf"))
        val asked = ArrayList<Int>()
        own.foreignWidth = { asked.add(it); if (it == 0x6771) 1.0 else Double.NaN }
        val text = layout("東東a", TextStyle(own, 100.0)).width
        assertEquals(listOf(0x6771), asked)
        assertNear(200.0 + layout("a", TextStyle(own, 100.0)).width, text)
        // What the platform cannot tell keeps the width of the font's "missing" glyph.
        val unknown = layout("京", TextStyle(own, 100.0)).width
        assertNear(layout("京", TextStyle(regular, 100.0)).width, unknown)
    }

    @Test
    fun flagsScriptsItCannotShape() {
        assertTrue(layout("مرحبا").needsPlatformShaping)
        assertTrue(layout("שלום").needsPlatformShaping)
        assertTrue(layout("สวัสดี").needsPlatformShaping)
        assertFalse(layout("Ελληνικά Кириллица").needsPlatformShaping)
    }

    @Test
    fun readsCharactersOutsideTheBasicPlaneAsOne() {
        val b = layout("a😀b")
        assertEquals(3, b.glyphCount)
        assertEquals(0x1F600, b.codePoints[1])
        assertEquals(1, b.missingGlyphs)
    }

    @Test
    fun reusesTheBlockForLongerAndShorterTexts() {
        val long = "0123456789 ".repeat(40)
        assertEquals(440, layout(long).glyphCount)
        assertEquals(40, layout(long, maxWidth = 700.0).lineCount)
        assertEquals(2, layout("To").glyphCount)
        assertNear(106.0, block.width)
        assertEquals(1, block.lineCount)
    }
}
