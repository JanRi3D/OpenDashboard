package org.opendashboard.engine.text

import kotlin.math.abs
import kotlin.math.floor

/**
 * Turns numbers into text the same way on every runtime.
 *
 * The platforms' own conversions differ ("1.0" on the JVM, "1" in JavaScript, exponents at different sizes),
 * and a text is part of the display list that must be identical everywhere. So the engine writes digits
 * itself, using only floating-point operations that are exactly defined.
 *
 * Rounding is half away from zero on the decimal the caller asks for, as people expect from a display:
 * 0.5 becomes 1 and -0.5 becomes -1. A value that rounds to zero is written without a minus sign.
 *
 * Not safe for use from several threads at once; the engine is single-threaded.
 */
class Decimal {
    private val buf = CharArray(40)

    /**
     * Appends [value] with exactly [decimals] digits after the point (0 to 9).
     * Returns false and appends nothing when the value cannot be written exactly: not a number, infinite,
     * or so large that its digits would be invented.
     */
    fun appendFixed(sb: StringBuilder, value: Double, decimals: Int): Boolean {
        val pos = digits(value, decimals)
        if (pos < 0) return false
        sb.appendRange(buf, pos, buf.size)
        return true
    }

    /**
     * Appends [value] with up to [maxDecimals] digits after the point and no trailing zeros:
     * 87 gives "87", 7.5 gives "7.5", 0.1 + 0.2 gives "0.3". This is how a number appears when a theme
     * puts it into a text without choosing a format.
     */
    fun appendShort(sb: StringBuilder, value: Double, maxDecimals: Int = 3): Boolean {
        val pos = digits(value, maxDecimals)
        if (pos < 0) return false
        var end = buf.size
        if (maxDecimals > 0) {
            while (buf[end - 1] == '0') end--
            if (buf[end - 1] == '.') end--
        }
        sb.appendRange(buf, pos, end)
        return true
    }

    /** Writes the digits to the end of the buffer and returns where they start, or -1. */
    private fun digits(value: Double, decimals: Int): Int {
        var scale = 1.0
        for (i in 0 until decimals) scale *= 10.0
        var scaled = abs(value) * scale
        // From 2^52 on a floating-point number is whole already, and adding a half would round it up.
        if (scaled < WHOLE_FROM) scaled = floor(scaled + 0.5)
        // The comparison is false for NaN as well. Up to 2^53 every digit is exact.
        if (!(scaled <= MAX_EXACT)) return -1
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
        return pos
    }

    companion object {
        const val MAX_EXACT = 9007199254740992.0
        private const val WHOLE_FROM = 4503599627370496.0

        /** Appends a whole number from 0 to 99 with two digits, as clocks need. */
        fun appendTwoDigits(sb: StringBuilder, value: Int) {
            sb.append(('0'.code + value / 10 % 10).toChar())
            sb.append(('0'.code + value % 10).toChar())
        }

        /** Half away from zero, the engine's one rounding rule for values. */
        fun round(value: Double): Double = if (value < 0.0) -floor(-value + 0.5) else floor(value + 0.5)
    }
}
