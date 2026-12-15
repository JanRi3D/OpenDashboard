package org.opendashboard.engine.vector

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Sine, cosine and angle, computed with add, multiply, divide and square root only.
 *
 * The platforms' own functions may differ in the last bits. Curves read from an icon end up in a display
 * list that has to be the same everywhere, so the engine does not use them.
 */
internal object Trig {
    const val PI = 3.141592653589793
    private const val HALF_PI = PI / 2.0

    fun sin(x: Double): Double {
        val k = floor(x / HALF_PI + 0.5)
        val r = x - k * HALF_PI
        return when (quadrant(k)) {
            0 -> sinNear(r)
            1 -> cosNear(r)
            2 -> -sinNear(r)
            else -> -cosNear(r)
        }
    }

    fun cos(x: Double): Double = sin(x + HALF_PI)

    private fun quadrant(k: Double): Int = (k - floor(k / 4.0) * 4.0).toInt()

    /** For at most an eighth of a turn. */
    private fun sinNear(r: Double): Double {
        val s = r * r
        return r * (1.0 + s * (-1.0 / 6.0 + s * (1.0 / 120.0 + s * (-1.0 / 5040.0 + s * (1.0 / 362880.0 + s * (-1.0 / 39916800.0 + s * (1.0 / 6227020800.0)))))))
    }

    private fun cosNear(r: Double): Double {
        val s = r * r
        return 1.0 + s * (-0.5 + s * (1.0 / 24.0 + s * (-1.0 / 720.0 + s * (1.0 / 40320.0 + s * (-1.0 / 3628800.0 + s * (1.0 / 479001600.0 + s * (-1.0 / 87178291200.0)))))))
    }

    /** The angle of the point ([x], [y]) seen from the origin, from -PI to PI. */
    fun atan2(y: Double, x: Double): Double {
        if (x == 0.0 && y == 0.0) return 0.0
        val ax = if (x < 0.0) -x else x
        val ay = if (y < 0.0) -y else y
        var a = if (ay <= ax) atan(ay / ax) else HALF_PI - atan(ax / ay)
        if (x < 0.0) a = PI - a
        return if (y < 0.0) -a else a
    }

    /** For 0 to 1. Halving the angle three times makes the series short. */
    private fun atan(t: Double): Double {
        var u = t
        for (i in 0 until 3) u = u / (1.0 + sqrt(1.0 + u * u))
        val s = u * u
        return 8.0 * u * (1.0 + s * (-1.0 / 3.0 + s * (1.0 / 5.0 + s * (-1.0 / 7.0 + s * (1.0 / 9.0 + s * (-1.0 / 11.0 + s * (1.0 / 13.0 + s * (-1.0 / 15.0))))))))
    }
}
