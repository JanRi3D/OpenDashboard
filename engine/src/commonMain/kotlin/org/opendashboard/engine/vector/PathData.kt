package org.opendashboard.engine.vector

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/** A path the engine cannot read. [offset] counts characters from the start of the path's text. */
internal class PathError(val problem: String, val offset: Int) : Exception(problem)

/**
 * An outline as a painter needs it: a row of whole numbers, each step's number followed by its points.
 * Coordinates are in 1/1024 of the path's own unit. Arcs and relative steps of the source are already
 * converted, so a painter has to know five steps only.
 */
class PathData internal constructor(val steps: IntArray) {
    companion object {
        /** x y */
        const val MOVE = 0

        /** x y */
        const val LINE = 1

        /** x1 y1 x y */
        const val QUAD = 2

        /** x1 y1 x2 y2 x y */
        const val CUBIC = 3
        const val CLOSE = 4

        /** Units of [steps] per unit of the path. */
        const val UNITS = 1024

        fun stepLength(step: Int): Int = when (step) {
            MOVE, LINE -> 2
            QUAD -> 4
            CUBIC -> 6
            else -> 0
        }
    }
}

/** Collects the steps of a path, with an optional transform applied to every point. */
internal class PathBuilder {
    private var steps = IntArray(64)
    private var size = 0
    var overflow = false
        private set

    // x' = a x + c y + e, y' = b x + d y + f
    var a = 1.0
    var b = 0.0
    var c = 0.0
    var d = 1.0
    var e = 0.0
    var f = 0.0

    private fun put(v: Int) {
        if (size == steps.size) steps = steps.copyOf(size * 2)
        steps[size++] = v
    }

    private fun step(v: Int) {
        if (size > MAX_STEPS) overflow = true else put(v)
    }

    private fun point(x: Double, y: Double) {
        if (overflow) return
        put(q(a * x + c * y + e))
        put(q(b * x + d * y + f))
    }

    private fun q(v: Double): Int {
        val scaled = floor(v * PathData.UNITS + 0.5)
        return if (scaled > LIMIT) LIMIT.toInt() else if (scaled < -LIMIT) -LIMIT.toInt() else if (scaled.isNaN()) 0 else scaled.toInt()
    }

    fun move(x: Double, y: Double) {
        step(PathData.MOVE)
        point(x, y)
    }

    fun line(x: Double, y: Double) {
        step(PathData.LINE)
        point(x, y)
    }

    fun quad(x1: Double, y1: Double, x: Double, y: Double) {
        step(PathData.QUAD)
        point(x1, y1)
        point(x, y)
    }

    fun cubic(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double) {
        step(PathData.CUBIC)
        point(x1, y1)
        point(x2, y2)
        point(x, y)
    }

    fun close() = step(PathData.CLOSE)

    fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double) {
        val kx = rx * KAPPA
        val ky = ry * KAPPA
        move(cx + rx, cy)
        cubic(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry)
        cubic(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy)
        cubic(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry)
        cubic(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy)
        close()
    }

    fun rect(x: Double, y: Double, w: Double, h: Double, rx: Double, ry: Double) {
        if (!(rx > 0.0) || !(ry > 0.0)) {
            move(x, y)
            line(x + w, y)
            line(x + w, y + h)
            line(x, y + h)
            close()
            return
        }
        val kx = rx * (1.0 - KAPPA)
        val ky = ry * (1.0 - KAPPA)
        move(x + rx, y)
        line(x + w - rx, y)
        cubic(x + w - kx, y, x + w, y + ky, x + w, y + ry)
        line(x + w, y + h - ry)
        cubic(x + w, y + h - ky, x + w - kx, y + h, x + w - rx, y + h)
        line(x + rx, y + h)
        cubic(x + kx, y + h, x, y + h - ky, x, y + h - ry)
        line(x, y + ry)
        cubic(x, y + ky, x + kx, y, x + rx, y)
        close()
    }

    /** An arc the way SVG writes it: from the current point to an end point on an ellipse. */
    fun arc(x0: Double, y0: Double, rxIn: Double, ryIn: Double, degrees: Double, large: Boolean, sweep: Boolean, x: Double, y: Double) {
        var rx = if (rxIn < 0.0) -rxIn else rxIn
        var ry = if (ryIn < 0.0) -ryIn else ryIn
        if (x0 == x && y0 == y) return
        if (rx == 0.0 || ry == 0.0) {
            line(x, y)
            return
        }
        val phi = degrees * Trig.PI / 180.0
        val cos = Trig.cos(phi)
        val sin = Trig.sin(phi)
        val dx = (x0 - x) / 2.0
        val dy = (y0 - y) / 2.0
        val px = cos * dx + sin * dy
        val py = -sin * dx + cos * dy
        val lambda = px * px / (rx * rx) + py * py / (ry * ry)
        if (lambda > 1.0) {
            val s = sqrt(lambda)
            rx *= s
            ry *= s
        }
        val den = rx * rx * py * py + ry * ry * px * px
        var k = (rx * rx * ry * ry - den) / den
        k = if (k > 0.0) sqrt(k) else 0.0
        if (large == sweep) k = -k
        val cpx = k * rx * py / ry
        val cpy = -k * ry * px / rx
        val cx = cos * cpx - sin * cpy + (x0 + x) / 2.0
        val cy = sin * cpx + cos * cpy + (y0 + y) / 2.0
        val start = Trig.atan2((py - cpy) / ry, (px - cpx) / rx)
        var delta = Trig.atan2((-py - cpy) / ry, (-px - cpx) / rx) - start
        if (sweep && delta < 0.0) delta += 2.0 * Trig.PI
        if (!sweep && delta > 0.0) delta -= 2.0 * Trig.PI
        val turn = if (delta < 0.0) -delta else delta
        val parts = ceil(turn / (Trig.PI / 2.0) - 1e-9).toInt().coerceIn(1, 4)
        val step = delta / parts
        val t = 4.0 / 3.0 * Trig.sin(step / 4.0) / Trig.cos(step / 4.0)
        var ca = Trig.cos(start)
        var sa = Trig.sin(start)
        for (i in 1..parts) {
            val cb = Trig.cos(start + step * i)
            val sb = Trig.sin(start + step * i)
            val x1 = rx * (ca - t * sa)
            val y1 = ry * (sa + t * ca)
            val x2 = rx * (cb + t * sb)
            val y2 = ry * (sb - t * cb)
            val ex = if (i == parts) x else cx + cos * rx * cb - sin * ry * sb
            val ey = if (i == parts) y else cy + sin * rx * cb + cos * ry * sb
            cubic(cx + cos * x1 - sin * y1, cy + sin * x1 + cos * y1, cx + cos * x2 - sin * y2, cy + sin * x2 + cos * y2, ex, ey)
            ca = cb
            sa = sb
        }
    }

    fun build(): PathData = PathData(steps.copyOf(size))

    private companion object {
        const val KAPPA = 0.5522847498307936
        const val MAX_STEPS = 40_000
        const val LIMIT = 100_000_000.0
    }
}

/** Reads path data as SVG writes it: `M 4 4 h 16 v 16 z`. All commands are known. */
internal class PathParser(private val s: String, private val out: PathBuilder) {
    private var i = 0

    fun parse() {
        var x = 0.0
        var y = 0.0
        var startX = 0.0
        var startY = 0.0
        // The last control point, for the commands that continue a curve smoothly.
        var controlX = 0.0
        var controlY = 0.0
        var previous = ' '
        var command = ' '
        skip()
        while (i < s.length) {
            val c = s[i]
            if (c in 'a'..'z' || c in 'A'..'Z') {
                command = c
                i++
            } else if (command == ' ') {
                throw PathError("A path starts with the command M or m", i)
            } else if (command == 'Z' || command == 'z') {
                throw PathError("Nothing can follow 'z' but another command", i)
            } else if (command == 'M') {
                command = 'L'
            } else if (command == 'm') {
                command = 'l'
            }
            if (previous == ' ' && command != 'M' && command != 'm') throw PathError("A path starts with the command M or m", i)
            val relative = command in 'a'..'z'
            val ox = if (relative) x else 0.0
            val oy = if (relative) y else 0.0
            val upper = if (relative) command - 32 else command
            when (upper) {
                'M' -> {
                    x = ox + number()
                    y = oy + number()
                    startX = x
                    startY = y
                    out.move(x, y)
                }

                'L' -> {
                    x = ox + number()
                    y = oy + number()
                    out.line(x, y)
                }

                'H' -> {
                    x = ox + number()
                    out.line(x, y)
                }

                'V' -> {
                    y = oy + number()
                    out.line(x, y)
                }

                'C' -> {
                    val x1 = ox + number()
                    val y1 = oy + number()
                    controlX = ox + number()
                    controlY = oy + number()
                    x = ox + number()
                    y = oy + number()
                    out.cubic(x1, y1, controlX, controlY, x, y)
                }

                'S' -> {
                    val smooth = previous == 'C' || previous == 'S'
                    val x1 = if (smooth) 2.0 * x - controlX else x
                    val y1 = if (smooth) 2.0 * y - controlY else y
                    controlX = ox + number()
                    controlY = oy + number()
                    x = ox + number()
                    y = oy + number()
                    out.cubic(x1, y1, controlX, controlY, x, y)
                }

                'Q' -> {
                    controlX = ox + number()
                    controlY = oy + number()
                    x = ox + number()
                    y = oy + number()
                    out.quad(controlX, controlY, x, y)
                }

                'T' -> {
                    val smooth = previous == 'Q' || previous == 'T'
                    controlX = if (smooth) 2.0 * x - controlX else x
                    controlY = if (smooth) 2.0 * y - controlY else y
                    x = ox + number()
                    y = oy + number()
                    out.quad(controlX, controlY, x, y)
                }

                'A' -> {
                    val rx = number()
                    val ry = number()
                    val turn = number()
                    val large = flag()
                    val sweep = flag()
                    val ex = ox + number()
                    val ey = oy + number()
                    out.arc(x, y, rx, ry, turn, large, sweep, ex, ey)
                    x = ex
                    y = ey
                }

                'Z' -> {
                    out.close()
                    x = startX
                    y = startY
                }

                else -> throw PathError("'$command' is not a path command", i - 1)
            }
            previous = upper
            skip()
            if (out.overflow) throw PathError("The path is too long", i)
        }
    }

    private fun skip() {
        while (i < s.length && (s[i] == ' ' || s[i] == ',' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
    }

    private fun flag(): Boolean {
        skip()
        if (i >= s.length || (s[i] != '0' && s[i] != '1')) throw PathError("An arc needs a flag here, 0 or 1", i)
        return s[i++] == '1'
    }

    private fun number(): Double {
        skip()
        val start = i
        if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
        var digits = 0
        while (i < s.length && s[i] in '0'..'9') {
            i++
            digits++
        }
        if (i < s.length && s[i] == '.') {
            i++
            while (i < s.length && s[i] in '0'..'9') {
                i++
                digits++
            }
        }
        if (digits == 0) throw PathError("A number is missing here", start)
        if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
            val mark = i
            i++
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            val first = i
            while (i < s.length && s[i] in '0'..'9') i++
            if (i == first) i = mark
        }
        val v = s.substring(start, i).toDouble()
        if (v.isNaN() || v > 1.0e7 || v < -1.0e7) throw PathError("The number is out of range", start)
        return v
    }
}
