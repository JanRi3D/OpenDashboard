package org.opendashboard.engine.theme

import kotlin.math.floor

/**
 * Colours as a theme writes them: `#RRGGBB`, or `#RRGGBBAA` with transparency.
 * Inside the engine a colour is one 32-bit number: alpha, red, green, blue.
 */
object Colors {
    const val TRANSPARENT = 0

    fun isValid(text: String): Boolean {
        if (text.length != 7 && text.length != 9) return false
        if (text[0] != '#') return false
        for (i in 1 until text.length) if (digit(text[i]) < 0) return false
        return true
    }

    /** The colour as alpha, red, green, blue. Only for a text that [isValid]. */
    fun parse(text: String): Int {
        var rgb = 0
        for (i in 1..6) rgb = (rgb shl 4) or digit(text[i])
        val alpha = if (text.length == 9) (digit(text[7]) shl 4) or digit(text[8]) else 255
        return (alpha shl 24) or rgb
    }

    /** [argb] with its alpha multiplied by [opacity], which is held between 0 and 1. */
    fun withOpacity(argb: Int, opacity: Double): Int {
        if (opacity >= 1.0) return argb
        if (!(opacity > 0.0)) return argb and 0xFFFFFF
        val alpha = floor((argb ushr 24) * opacity + 0.5).toInt()
        return (alpha shl 24) or (argb and 0xFFFFFF)
    }

    private fun digit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
