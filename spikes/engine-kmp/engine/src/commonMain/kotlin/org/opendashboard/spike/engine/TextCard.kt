@file:OptIn(ExperimentalJsExport::class)

package org.opendashboard.spike.engine

import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/**
 * Spike 0.3: the text test card.
 *
 * The engine places every glyph itself and writes the result as JSON made of integers only, so the
 * JVM and JavaScript must produce the same text byte for byte. The painters on Android and in the
 * browser read that JSON and draw it three ways (see the candidates in the Phase 0 plan).
 *
 * Positions are in sixty-fourths of a design unit. Outlines are in half font units, y up.
 */
private const val CARD_WIDTH = 1220
private const val CARD_HEIGHT = 390
private const val LANE = 40

/** Digit handling of a sample. */
private const val DIGITS_NORMAL = "normal" // the font's default digits with their own widths
private const val DIGITS_CELL = "cell" // default digits, each centred in a cell as wide as the widest digit
private const val DIGITS_TNUM = "tnum" // the font's own fixed-width digit glyphs, reached through its 'tnum' feature

private class Sample(
    val id: String,
    val style: String,
    val font: Int,
    val size: Double,
    val tracking: Double,
    val digits: String,
    val text: String,
    val x: Double,
    val baseline: Double,
    /** True: the glyphs are spread over three lines, so that each can be measured without touching its neighbours. */
    val lanes: Boolean,
)

@JsExport
fun textCardJson(extraLight: ByteArray, regular: ByteArray, medium: ByteArray): String {
    val names = arrayOf("Outfit-ExtraLight", "Outfit-Regular", "Outfit-Medium")
    val weights = intArrayOf(200, 400, 500)
    val fonts = arrayOf(Sfnt(extraLight), Sfnt(regular), Sfnt(medium))
    val body = "Zügig über die Brücke: café, señor, 20 °C"

    val samples = ArrayList<Sample>()
    // Clock: 128 units, weight 200, tight tracking, three ways of handling digits.
    samples.add(Sample("clock-normal", "clock", 0, 128.0, -0.02, DIGITS_NORMAL, "12:47", 20.0, 112.0, false))
    samples.add(Sample("clock-cell", "clock", 0, 128.0, -0.02, DIGITS_CELL, "12:47", 420.0, 112.0, false))
    samples.add(Sample("clock-tnum", "clock", 0, 128.0, -0.02, DIGITS_TNUM, "12:47", 820.0, 112.0, false))
    // Readings: 88 units, weight 200.
    var x = 20.0
    for (text in arrayOf("88", "104", "7.5")) {
        samples.add(Sample("reading-cell-$text", "reading", 0, 88.0, -0.02, DIGITS_CELL, text, x, 216.0, false))
        samples.add(Sample("reading-tnum-$text", "reading", 0, 88.0, -0.02, DIGITS_TNUM, text, x + 600.0, 216.0, false))
        x += 190.0
    }
    // Captions: small, medium weight, wide tracking, capitals. Body: 24 units, regular.
    // Each once as it would appear, and once spread over three lanes for measuring.
    for (lanes in booleanArrayOf(false, true)) {
        val suffix = if (lanes) "-lanes" else ""
        samples.add(Sample("caption-RANGE$suffix", "caption", 2, 20.0, 0.12, DIGITS_NORMAL, "RANGE", 20.0, 258.0, lanes))
        samples.add(Sample("caption-FUEL$suffix", "caption", 2, 20.0, 0.12, DIGITS_NORMAL, "FUEL", 140.0, 258.0, lanes))
        samples.add(Sample("body$suffix", "body", 1, 24.0, 0.0, DIGITS_NORMAL, body, 260.0, 258.0, lanes))
    }

    val used = Array(fonts.size) { LinkedHashSet<Int>() }
    val sb = StringBuilder()
    sb.append("{\"width\":").append(CARD_WIDTH).append(",\"height\":").append(CARD_HEIGHT).append(",\"samples\":[")
    for ((index, s) in samples.withIndex()) {
        val font = fonts[s.font]
        if (index > 0) sb.append(',')
        sb.append("\n{\"id\":\"").append(s.id).append("\",\"style\":\"").append(s.style)
            .append("\",\"font\":").append(s.font)
            .append(",\"size\":").append(q(s.size))
            .append(",\"tracking\":").append(q(s.tracking * s.size))
            .append(",\"digits\":\"").append(s.digits)
            .append("\",\"lanes\":").append(s.lanes)
            .append(",\"text\":[")
        for (i in s.text.indices) {
            if (i > 0) sb.append(',')
            sb.append(s.text[i].code)
        }
        sb.append("],\"x\":").append(q(s.x)).append(",\"baseline\":").append(q(s.baseline)).append(",\"glyphs\":[")
        val track = s.tracking * s.size
        val upm = font.unitsPerEm
        var pen = 0
        for (i in s.text.indices) {
            val c = s.text[i].code
            var glyph = font.glyph(c)
            var cell = font.advanceOfGlyph(glyph)
            var inset = 0.0
            if (c in 48..57) {
                if (s.digits == DIGITS_CELL) {
                    val own = cell
                    cell = font.digitAdvance
                    inset = (cell - own) * s.size / (2.0 * upm)
                } else if (s.digits == DIGITS_TNUM) {
                    glyph = font.substitute("tnum", glyph)
                    cell = font.advanceOfGlyph(glyph)
                }
            }
            used[s.font].add(glyph)
            val gx = s.x + pen * s.size / upm + i * track + inset
            val gy = s.baseline + (if (s.lanes) (1 + i % 3) * LANE else 0)
            if (i > 0) sb.append(',')
            // character, glyph, x, baseline
            sb.append('[').append(c).append(',').append(glyph).append(',').append(q(gx)).append(',').append(q(gy)).append(']')
            pen += cell
        }
        sb.append("],\"advance\":").append(q(pen * s.size / upm + s.text.length * track)).append('}')
    }
    sb.append("],\n\"fonts\":[")
    for (f in fonts.indices) {
        val font = fonts[f]
        if (f > 0) sb.append(',')
        sb.append("\n{\"name\":\"").append(names[f]).append("\",\"weight\":").append(weights[f])
            .append(",\"unitsPerEm\":").append(font.unitsPerEm)
            .append(",\"ascent\":").append(font.ascent).append(",\"descent\":").append(font.descent).append(",\"lineGap\":").append(font.lineGap)
            .append(",\"typoAscent\":").append(font.typoAscent).append(",\"typoDescent\":").append(font.typoDescent)
            .append(",\"winAscent\":").append(font.winAscent).append(",\"winDescent\":").append(font.winDescent)
            .append(",\"useTypoMetrics\":").append(font.useTypoMetrics)
            .append(",\"capHeight\":").append(font.capHeight).append(",\"xHeight\":").append(font.xHeight)
            .append(",\"digitCell\":").append(font.digitAdvance)
            .append(",\"glyphs\":{")
        var first = true
        for (glyph in used[f]) {
            if (!first) sb.append(',')
            first = false
            sb.append("\n\"").append(glyph).append("\":{\"advance\":").append(font.advanceOfGlyph(glyph)).append(",\"box\":[")
            val box = font.bounds(glyph)
            if (box != null) sb.append(box[0]).append(',').append(box[1]).append(',').append(box[2]).append(',').append(box[3])
            sb.append("],\"path\":[")
            val path = font.outline(glyph)
            for (k in path.indices) {
                if (k > 0) sb.append(',')
                sb.append(path[k])
            }
            sb.append("]}")
        }
        sb.append("}}")
    }
    sb.append("]}\n")
    return sb.toString()
}

/**
 * The jitter check: every minute of a day as a clock text. Returns how many of the 1,440 texts have
 * a different total advance or a different position for the colon or any digit cell than "00:00".
 * [mode] is "normal", "cell" or "tnum". With fixed-width digits the answer must be zero.
 */
@JsExport
fun clockJitter(fontBytes: ByteArray, mode: String): Int {
    val font = Sfnt(fontBytes)
    val size = 128.0
    val track = -0.02 * size
    var reference: IntArray? = null
    var different = 0
    for (minute in 0 until 1440) {
        val h = minute / 60
        val m = minute % 60
        val text = charArrayOf('0' + h / 10, '0' + h % 10, ':', '0' + m / 10, '0' + m % 10)
        val cells = IntArray(text.size + 1)
        var pen = 0
        for (i in text.indices) {
            val c = text[i].code
            var glyph = font.glyph(c)
            var cell = font.advanceOfGlyph(glyph)
            if (c in 48..57) {
                if (mode == DIGITS_CELL) {
                    cell = font.digitAdvance
                } else if (mode == DIGITS_TNUM) {
                    glyph = font.substitute("tnum", glyph)
                    cell = font.advanceOfGlyph(glyph)
                }
            }
            cells[i] = q(pen * size / font.unitsPerEm + i * track)
            pen += cell
        }
        cells[text.size] = q(pen * size / font.unitsPerEm + text.size * track)
        val ref = reference
        if (ref == null) reference = cells else if (!ref.contentEquals(cells)) different++
    }
    return different
}

/** What the reader found in a font file, as one line of text. Used to probe files of other formats. */
@JsExport
fun describeFont(fontBytes: ByteArray): String = try {
    val f = Sfnt(fontBytes)
    "unitsPerEm=${f.unitsPerEm} ascent=${f.ascent} descent=${f.descent} lineGap=${f.lineGap} " +
        "typo=${f.typoAscent}/${f.typoDescent}/${f.typoLineGap} win=${f.winAscent}/${f.winDescent} useTypoMetrics=${f.useTypoMetrics} " +
        "glyphs=${f.glyphCount} trueTypeOutlines=${f.hasTrueTypeOutlines} cffOutlines=${f.hasCffOutlines} advanceA=${f.advance(65)} digitCell=${f.digitAdvance}"
} catch (e: ThemeError) {
    "refused: ${e.message}"
}

/** How many characters of [text] the font has no glyph for. */
@JsExport
fun missingGlyphs(fontBytes: ByteArray, text: String): Int {
    val f = Sfnt(fontBytes)
    var missing = 0
    for (c in text) if (c != ' ' && f.glyph(c.code) == 0) missing++
    return missing
}

/** The sum of the advances of [text] in font units, without kerning. To check whether a platform really used a given file. */
@JsExport
fun advanceSum(fontBytes: ByteArray, text: String): Int {
    val f = Sfnt(fontBytes)
    var sum = 0
    for (c in text) sum += f.advance(c.code)
    return sum
}
