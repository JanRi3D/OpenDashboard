package me.ri3d.opendashboard.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Decides whether the launcher's own pages can take over a theme's colours. They are the way out of a theme that
 * went wrong, so they have to stay readable whatever the theme does.
 */
object Contrast {
    /** The ratio of WCAG 2: 1 for equal colours, 21 for black on white. Colours are ARGB. */
    fun ratio(a: Int, b: Int): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    /** [color] gives a colour token of the theme, or null if it has none of that name. */
    fun allows(color: (String) -> Int?): Boolean {
        fun pair(front: String, back: String, least: Double): Boolean {
            val f = color(front) ?: return false
            val b = color(back) ?: return false
            return opaque(f) && opaque(b) && ratio(f, b) >= least
        }
        return pair("ink", "ground", 4.0) && pair("dim", "ground", 2.5) && pair("ink", "surface", 4.0) &&
            pair("dim", "surface", 2.5) && pair("onAccent", "accent", 3.0)
    }

    private fun opaque(c: Int) = c ushr 24 == 0xFF

    private fun luminance(c: Int): Double = 0.2126 * linear(c shr 16) + 0.7152 * linear(c shr 8) + 0.0722 * linear(c)

    private fun linear(channel: Int): Double {
        val v = (channel and 0xFF) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
}
