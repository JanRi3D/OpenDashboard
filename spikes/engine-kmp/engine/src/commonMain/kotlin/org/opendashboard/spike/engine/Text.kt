package org.opendashboard.spike.engine

import kotlin.math.abs
import kotlin.math.floor

/** What the engine needs from a font. Spike 0.3 adds an implementation that reads a real font file. */
internal interface FontMetrics {
    val unitsPerEm: Int

    /** Above the baseline, in font units. */
    val ascent: Int

    /** Below the baseline, in font units, positive. */
    val descent: Int

    /** The advance every digit gets when fixed-width digits are asked for. */
    val digitAdvance: Int

    fun glyph(codePoint: Int): Int

    fun advance(codePoint: Int): Int
}

/**
 * Stands in for a font file in spike 0.2: plausible advances, computed from the character code.
 * The digit one is narrower than the other digits, so fixed-width digits have something to correct.
 */
internal class SyntheticFont(weight: Int) : FontMetrics {
    private val bold = weight / 10
    override val unitsPerEm = 2048
    override val ascent = 1900
    override val descent = 500
    override val digitAdvance = 1100 + bold

    override fun glyph(codePoint: Int): Int = codePoint

    override fun advance(codePoint: Int): Int = when {
        codePoint == 32 -> 520
        codePoint == 49 -> 800 + bold
        codePoint in 48..57 -> 1100 + bold
        codePoint in 65..90 -> 1300 + (codePoint % 5) * 40 + bold
        codePoint in 97..122 -> 1000 + (codePoint % 7) * 30 + bold
        codePoint < 127 -> 560 + bold
        else -> 1200 + bold
    }
}

/** Width of a node's current text in design units. */
internal fun measureText(n: Node, font: FontMetrics): Double {
    val s = n.text
    var units = 0
    for (i in s.indices) {
        val c = s[i].code
        units += if (n.tabular && c in 48..57) font.digitAdvance else font.advance(c)
    }
    return units * n.fontSize / font.unitsPerEm + s.length * (n.tracking * n.fontSize)
}

internal fun lineHeightOf(n: Node, font: FontMetrics): Double =
    if (n.lineHeight > 0.0) n.lineHeight * n.fontSize else (font.ascent + font.descent) * n.fontSize / font.unitsPerEm

/**
 * The one formatting function of the miniature: a number with a fixed count of decimals.
 * Written with 64-bit floating-point operations only, so the JVM and JavaScript produce the same text.
 * The platforms' own number formatting differs ("1.0" against "1") and is not used anywhere.
 */
internal class FixedFormatter {
    private val buf = CharArray(24)

    fun append(sb: StringBuilder, value: Double, decimals: Int) {
        var scale = 1.0
        for (i in 0 until decimals) scale *= 10.0
        var scaled = floor(abs(value) * scale + 0.5)
        // Also catches NaN and infinity. Above 2^53 the digits would not be exact.
        if (!(scaled <= 9007199254740992.0)) {
            sb.append('—')
            return
        }
        val negative = value < 0.0 && scaled != 0.0
        var pos = buf.size
        var produced = 0
        while (true) {
            val q = floor(scaled / 10.0)
            buf[--pos] = ('0'.code + (scaled - q * 10.0).toInt()).toChar()
            produced++
            scaled = q
            if (produced == decimals) buf[--pos] = '.'
            if (scaled == 0.0 && produced > decimals) break
        }
        if (negative) buf[--pos] = '-'
        sb.appendRange(buf, pos, buf.size)
    }
}
