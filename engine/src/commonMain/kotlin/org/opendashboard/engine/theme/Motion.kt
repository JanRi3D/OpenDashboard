package org.opendashboard.engine.theme

/**
 * How a change happens over time: a duration in milliseconds and a curve. The curve is the one CSS calls
 * `cubic-bezier(x1, y1, x2, y2)`; only basic arithmetic is used, so the Studio shows the same movement.
 */
class Motion internal constructor(
    val duration: Double,
    private val x1: Double,
    private val y1: Double,
    private val x2: Double,
    private val y2: Double,
) {
    /** How far the change has come after the share [t] of its duration; both normally from 0 to 1. */
    fun ease(t: Double): Double {
        if (!(t > 0.0)) return 0.0
        if (t >= 1.0) return 1.0
        if (x1 == y1 && x2 == y2) return t
        var low = 0.0
        var high = 1.0
        for (i in 0 until 24) {
            val mid = (low + high) / 2.0
            if (curve(mid, x1, x2) < t) low = mid else high = mid
        }
        return curve((low + high) / 2.0, y1, y2)
    }

    private fun curve(u: Double, a: Double, b: Double): Double {
        val v = 1.0 - u
        return 3.0 * v * v * u * a + 3.0 * v * u * u * b + u * u * u
    }

    internal companion object {
        val EASINGS = mapOf(
            "linear" to doubleArrayOf(0.0, 0.0, 1.0, 1.0),
            "ease" to doubleArrayOf(0.25, 0.1, 0.25, 1.0),
            "ease-in" to doubleArrayOf(0.42, 0.0, 1.0, 1.0),
            "ease-out" to doubleArrayOf(0.0, 0.0, 0.58, 1.0),
            "ease-in-out" to doubleArrayOf(0.42, 0.0, 0.58, 1.0),
        )

        const val MAX_DURATION = 10_000.0
    }
}

/** A shadow token or a shadow written on a node. */
class ShadowDef internal constructor(val x: Double, val y: Double, val blur: Double, internal val color: org.opendashboard.engine.model.JsonValue)
