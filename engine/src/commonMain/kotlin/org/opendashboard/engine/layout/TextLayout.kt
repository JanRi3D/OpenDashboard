package org.opendashboard.engine.layout

import org.opendashboard.engine.text.CaseMap

/** How a text is set. Lengths are in design units; a design unit is one pixel at the theme's reference size. */
class TextStyle(
    val font: FontFile,
    /** Font size. */
    val size: Double,
    /** Line height as a multiple of [size]; 0 takes the height the font file states. */
    val lineHeight: Double = 0.0,
    /** Extra space between neighbouring characters, as a fraction of [size]. Negative brings them closer. */
    val tracking: Double = 0.0,
    /** Every digit takes the width of the widest digit, so a running clock does not move. */
    val tabularDigits: Boolean = false,
    /** One of [CASE_NONE], [CASE_UPPER], [CASE_LOWER]. */
    val case: Int = CASE_NONE,
) {
    companion object {
        const val CASE_NONE = 0
        const val CASE_UPPER = 1
        const val CASE_LOWER = 2
    }
}

/**
 * A laid-out text: lines of glyphs with their positions.
 *
 * Positions are in design units. A glyph's [x] counts from the left end of its own line, so the same block
 * serves left-aligned, centred and right-aligned drawing: the caller adds `(boxWidth - lineWidth) * 0, 0.5 or 1`.
 * Vertically, line `n` has its baseline at `firstBaseline + n * lineHeight` below the block's top.
 *
 * A block is reused from one layout to the next and keeps its arrays, so that laying out a changed value
 * creates no objects once the arrays are large enough.
 */
class TextBlock {
    var glyphCount: Int = 0
        internal set
    var lineCount: Int = 0
        internal set

    /** The character each glyph stands for. A painter that draws characters uses this. */
    var codePoints: IntArray = IntArray(32)
        internal set

    /** The glyph number in the font file. A painter that draws outlines uses this. */
    var glyphs: IntArray = IntArray(32)
        internal set

    /** Left edge of each glyph's own drawing origin, from the start of its line. */
    var x: DoubleArray = DoubleArray(32)
        internal set

    /** Index of the first glyph of each line; entry [lineCount] is [glyphCount]. */
    var lineStart: IntArray = IntArray(5)
        internal set

    /** Width of each line without the spaces that hang at its end. */
    var lineWidth: DoubleArray = DoubleArray(4)
        internal set

    /** Width of the widest line. */
    var width: Double = 0.0
        internal set

    /** [lineCount] times [lineHeight]. */
    var height: Double = 0.0
        internal set
    var lineHeight: Double = 0.0
        internal set

    /** Distance from the block's top to the first line's baseline. */
    var firstBaseline: Double = 0.0
        internal set

    /** The text did not fit into the lines it was allowed and was cut. */
    var truncated: Boolean = false
        internal set

    /** Characters the font has no glyph for; they are set with the font's "missing" glyph. */
    var missingGlyphs: Int = 0
        internal set

    /**
     * The text contains a script this version does not shape itself (Arabic, Hebrew, Indic scripts, Thai).
     * Such text is handed to the platform's text engine, outside the guarantee that Studio and car match.
     */
    var needsPlatformShaping: Boolean = false
        internal set

    internal fun reserveGlyphs(count: Int) {
        if (count > codePoints.size) {
            val size = maxOf(count, codePoints.size * 2)
            codePoints = codePoints.copyOf(size)
            glyphs = glyphs.copyOf(size)
            x = x.copyOf(size)
        }
    }

    internal fun reserveLines(count: Int) {
        if (count > lineWidth.size) {
            val size = maxOf(count, lineWidth.size * 2)
            lineWidth = lineWidth.copyOf(size)
            lineStart = lineStart.copyOf(size + 1)
        }
    }
}

/**
 * Places text: glyph choice, widths with pair kerning and tracking, fixed-width digits, line breaks, and
 * cutting with an ellipsis. One implementation for the launcher and the Studio, so both break and cut a text
 * at the same character (theme format 7.4).
 *
 * Version 1 shapes simply: one glyph per character, left to right.
 *
 * Line breaking, also deliberately simple:
 * - A line may break after a space, after a hyphen, and before or after a Chinese, Japanese or Korean character.
 * - A line break in the text (`\n`) always breaks.
 * - Spaces at the end of a line hang: they do not count towards its width.
 * - A word that is wider than the whole line is broken wherever the line is full.
 *
 * A text laid out again with the width it was measured at keeps its lines. Callers that round a measured
 * width to a grid must round up, or the last word moves to a new line.
 *
 * Not safe for use from several threads at once; the engine is single-threaded.
 */
class TextLayouter {
    // Per character of the text being laid out: glyph, own width, and the gap to the next character
    // (kerning plus tracking), all in font units.
    private var cp = IntArray(64)
    private var glyph = IntArray(64)
    private var advance = DoubleArray(64)
    private var gap = DoubleArray(64)
    private var offset = DoubleArray(64)
    private var count = 0

    // Per glyph already written to the block: where the pen stood, in font units. Kept so that cutting a
    // line decides with the exact numbers the line was built from.
    private var penOf = DoubleArray(64)

    /**
     * Lays [text] out into [out].
     *
     * @param maxWidth the width lines must fit into, in design units; [UNBOUNDED] for a single long line
     *   per paragraph.
     * @param maxLines the most lines to produce; 0 for no limit.
     * @param ellipsis when the text needs more than [maxLines] lines, end the last line with "…";
     *   without it the remaining lines are dropped.
     */
    fun layout(text: String, style: TextStyle, maxWidth: Double, maxLines: Int, ellipsis: Boolean, out: TextBlock) {
        val font = style.font
        val unitsPerEm = font.unitsPerEm.toDouble()
        val scale = style.size / unitsPerEm
        val tracking = style.tracking * unitsPerEm

        val natural = (font.ascent + font.descent + font.lineGap) * scale
        val lineHeight = if (style.lineHeight > 0.0) style.lineHeight * style.size else natural
        out.lineHeight = lineHeight
        // The font's own height is centred in the line, as browsers and design tools do.
        out.firstBaseline = (lineHeight - (font.ascent + font.descent) * scale) / 2.0 + font.ascent * scale
        out.truncated = false
        out.missingGlyphs = 0
        out.needsPlatformShaping = false

        val source = when (style.case) {
            TextStyle.CASE_UPPER -> CaseMap.upper(text)
            TextStyle.CASE_LOWER -> CaseMap.lower(text)
            else -> text
        }
        shape(source, style, tracking, out)

        out.glyphCount = 0
        out.lineCount = 0
        out.width = 0.0
        var start = 0
        while (true) {
            // One paragraph: up to the next line break in the text.
            var end = start
            while (end < count && cp[end] != NEWLINE) end++
            val more = breakParagraph(start, end, maxWidth, maxLines, out, scale)
            if (!more) {
                // The line limit was reached inside this paragraph or right at its end.
                val textLeft = out.truncated || end < count
                if (textLeft) {
                    out.truncated = true
                    if (ellipsis) cutLastLine(style, maxWidth, tracking, scale, out)
                }
                break
            }
            if (end >= count) break
            start = end + 1
        }
        if (out.lineCount == 0) {
            // An empty text still occupies one line, so a value that becomes empty does not collapse its row.
            out.reserveLines(1)
            out.lineStart[0] = 0
            out.lineWidth[0] = 0.0
            out.lineCount = 1
        }
        out.lineStart[out.lineCount] = out.glyphCount
        out.height = out.lineCount * lineHeight
    }

    /** Turns characters into glyphs with widths and gaps. Line breaks stay in as markers. */
    private fun shape(text: String, style: TextStyle, tracking: Double, out: TextBlock) {
        val font = style.font
        if (text.length > cp.size) {
            val size = maxOf(text.length, cp.size * 2)
            cp = IntArray(size)
            glyph = IntArray(size)
            advance = DoubleArray(size)
            gap = DoubleArray(size)
            offset = DoubleArray(size)
        }
        val cell = font.digitAdvance.toDouble()
        var n = 0
        var i = 0
        while (i < text.length) {
            var c = text[i].code
            i++
            if (c in 0xD800..0xDBFF && i < text.length) {
                val low = text[i].code
                if (low in 0xDC00..0xDFFF) {
                    c = 0x10000 + ((c - 0xD800) shl 10) + (low - 0xDC00)
                    i++
                }
            }
            if (c == 0x0D) continue // the carriage return of a Windows line end
            if (c == 0x09) c = 0x20
            if (c == NEWLINE) {
                cp[n] = NEWLINE
                glyph[n] = 0
                advance[n] = 0.0
                gap[n] = 0.0
                offset[n] = 0.0
                n++
                continue
            }
            if (c < 0x20) continue
            if (isComplexScript(c)) out.needsPlatformShaping = true
            val g = font.glyph(c)
            if (g == 0) out.missingGlyphs++
            cp[n] = c
            glyph[n] = g
            val own = (if (g == 0) font.foreignAdvance(c) else font.advance(g)).toDouble()
            if (style.tabularDigits && c in 0x30..0x39) {
                // The digit keeps its shape and is centred in a cell as wide as the widest digit.
                advance[n] = cell
                offset[n] = (cell - own) / 2.0
            } else {
                advance[n] = own
                offset[n] = 0.0
            }
            gap[n] = 0.0
            n++
        }
        count = n
        // The gap after each character: pair kerning with its neighbour, then tracking on top.
        // Fixed-width digits are never kerned (decision record 0018).
        for (k in 0 until n - 1) {
            if (cp[k] == NEWLINE || cp[k + 1] == NEWLINE) continue
            val leftFixed = style.tabularDigits && cp[k] in 0x30..0x39
            val rightFixed = style.tabularDigits && cp[k + 1] in 0x30..0x39
            val kern = if (leftFixed || rightFixed) 0 else font.kerning(glyph[k], glyph[k + 1])
            gap[k] = kern + tracking
        }
    }

    /**
     * Breaks the characters [start] until [end] into lines and appends them to [out].
     * Returns false when the line limit stopped it; [TextBlock.truncated] then says whether text was left over.
     */
    private fun breakParagraph(start: Int, end: Int, maxWidth: Double, maxLines: Int, out: TextBlock, scale: Double): Boolean {
        var lineFirst = start
        while (true) {
            if (maxLines > 0 && out.lineCount >= maxLines) {
                // Whether text after this paragraph is left over as well is for the caller to check.
                if (lineFirst < end) out.truncated = true
                return false
            }
            // Find how far this line goes.
            var pen = 0.0
            var i = lineFirst
            var breakAfter = -1 // last character after which the line may break
            var lineEnd = end
            while (i < end) {
                val right = pen + advance[i]
                // Compared in design units, with the same multiplication that produces a line's width.
                // A text laid out again at exactly the width it was measured with must not break.
                if (right * scale > maxWidth && i > lineFirst && !isSpace(cp[i])) {
                    lineEnd = if (breakAfter >= 0) breakAfter + 1 else i
                    break
                }
                if (i + 1 < end && canBreakBetween(cp[i], cp[i + 1])) breakAfter = i
                pen = right + gap[i]
                i++
            }
            appendLine(lineFirst, lineEnd, out, scale)
            if (lineEnd >= end) return true
            // A line never breaks in front of a space, so the next line starts with a visible character.
            lineFirst = lineEnd
        }
    }

    /** Appends the characters [first] until [end] as one line. */
    private fun appendLine(first: Int, end: Int, out: TextBlock, scale: Double) {
        out.reserveLines(out.lineCount + 1)
        out.reserveGlyphs(out.glyphCount + (end - first))
        if (out.codePoints.size > penOf.size) penOf = penOf.copyOf(out.codePoints.size)
        out.lineStart[out.lineCount] = out.glyphCount
        var pen = 0.0
        var width = 0.0
        var n = out.glyphCount
        for (i in first until end) {
            out.codePoints[n] = cp[i]
            out.glyphs[n] = glyph[i]
            out.x[n] = (pen + offset[i]) * scale
            penOf[n] = pen
            n++
            if (!isSpace(cp[i])) width = pen + advance[i]
            pen += advance[i] + gap[i]
        }
        out.glyphCount = n
        val lineWidth = width * scale
        out.lineWidth[out.lineCount] = lineWidth
        if (lineWidth > out.width) out.width = lineWidth
        out.lineCount++
    }

    /** Shortens the last line until it fits together with an ellipsis, and appends the ellipsis. */
    private fun cutLastLine(style: TextStyle, maxWidth: Double, tracking: Double, scale: Double, out: TextBlock) {
        val font = style.font
        val line = out.lineCount - 1
        val first = out.lineStart[line]
        // "…" if the font has it, otherwise three full stops.
        var mark = ELLIPSIS
        var markGlyph = font.glyph(ELLIPSIS)
        var marks = 1
        if (markGlyph == 0) {
            mark = 0x2E
            markGlyph = font.glyph(0x2E)
            marks = 3
        }
        val markAdvance = font.advance(markGlyph).toDouble()
        val markWidth = marks * markAdvance + (marks - 1) * tracking

        // Drop characters from the end until what is left fits together with the mark.
        // Spaces in front of the mark are dropped as well.
        var keep = out.glyphCount
        var pen = 0.0
        while (keep > first) {
            val last = keep - 1
            val c = out.codePoints[last]
            if (!isSpace(c)) {
                val g = out.glyphs[last]
                val isFixed = style.tabularDigits && c in 0x30..0x39
                val own = if (isFixed) font.digitAdvance.toDouble() else font.advance(g).toDouble()
                val kern = if (isFixed) 0 else font.kerning(g, markGlyph)
                val markAt = penOf[last] + own + kern + tracking
                if ((markAt + markWidth) * scale <= maxWidth) {
                    pen = markAt
                    break
                }
            }
            keep--
        }
        out.reserveGlyphs(keep + marks)
        var n = keep
        for (k in 0 until marks) {
            out.codePoints[n] = mark
            out.glyphs[n] = markGlyph
            out.x[n] = pen * scale
            n++
            pen += markAdvance + tracking
        }
        out.glyphCount = n
        val lineWidth = (pen - tracking) * scale
        out.lineWidth[line] = lineWidth
        var widest = 0.0
        for (k in 0 until out.lineCount) if (out.lineWidth[k] > widest) widest = out.lineWidth[k]
        out.width = widest
    }

    private fun isSpace(c: Int): Boolean = c == 0x20 || c == 0x3000

    private fun canBreakBetween(a: Int, b: Int): Boolean {
        if (isSpace(a)) return !isSpace(b)
        if (isSpace(b)) return false
        if (a == 0x2D || a == 0x2010) return true
        return isIdeographic(a) || isIdeographic(b)
    }

    private fun isIdeographic(c: Int): Boolean =
        c in 0x2E80..0x9FFF || c in 0xAC00..0xD7AF || c in 0xF900..0xFAFF || c in 0xFF00..0xFFEF || c in 0x20000..0x3FFFF

    private fun isComplexScript(c: Int): Boolean =
        c in 0x0590..0x08FF || c in 0x0900..0x109F || c in 0x1780..0x17FF || c in 0xFB1D..0xFDFF || c in 0xFE70..0xFEFF

    companion object {
        /** No width limit: every paragraph of the text stays on one line. */
        const val UNBOUNDED = 1.0e30

        private const val NEWLINE = 0x0A
        private const val ELLIPSIS = 0x2026
    }
}
