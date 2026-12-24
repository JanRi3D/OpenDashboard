package me.ri3d.dashboard.look

import android.graphics.Matrix
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The same path in another size. Android 4 takes a path that was copied, or written by the font, for a list of plain
 * rectangles, and draws nothing. A path that was closed once, even while it was empty, is drawn as what it is.
 */
fun Path.sized(wide: Float = 1f, high: Float = wide): Path {
    val from = this
    return Path().apply {
        close()
        addPath(from, Matrix().apply { setScale(wide, high) })
        fillType = from.fillType
    }
}

/** Reads the `d` of an SVG path. */
object SvgPath {
    /** Where the strokes go. Android's Path is one, the tests bring their own. */
    interface Pen {
        fun move(x: Float, y: Float)
        fun line(x: Float, y: Float)
        fun curve(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float)
        fun close()
    }

    fun toPath(d: String): Path {
        val path = Path()
        read(d, object : Pen {
            override fun move(x: Float, y: Float) = path.moveTo(x, y)
            override fun line(x: Float, y: Float) = path.lineTo(x, y)
            override fun curve(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) =
                path.cubicTo(x1, y1, x2, y2, x, y)
            override fun close() = path.close()
        })
        return path
    }

    fun read(d: String, pen: Pen) {
        val input = Numbers(d)
        var x = 0f
        var y = 0f
        var startX = 0f
        var startY = 0f
        // The control point before, for the shorthands S and T.
        var controlX = 0f
        var controlY = 0f
        var last = ' '
        var command = input.command() ?: return
        while (true) {
            val relative = command.isLowerCase()
            val baseX = if (relative) x else 0f
            val baseY = if (relative) y else 0f
            when (command.uppercaseChar()) {
                'M' -> {
                    x = baseX + input.next()
                    y = baseY + input.next()
                    startX = x
                    startY = y
                    pen.move(x, y)
                }
                'L' -> {
                    x = baseX + input.next()
                    y = baseY + input.next()
                    pen.line(x, y)
                }
                'H' -> {
                    x = baseX + input.next()
                    pen.line(x, y)
                }
                'V' -> {
                    y = baseY + input.next()
                    pen.line(x, y)
                }
                'C', 'S' -> {
                    val smooth = command.uppercaseChar() == 'S'
                    val mirrored = smooth && last in "CS"
                    val x1 = if (!smooth) baseX + input.next() else if (mirrored) 2 * x - controlX else x
                    val y1 = if (!smooth) baseY + input.next() else if (mirrored) 2 * y - controlY else y
                    controlX = baseX + input.next()
                    controlY = baseY + input.next()
                    x = baseX + input.next()
                    y = baseY + input.next()
                    pen.curve(x1, y1, controlX, controlY, x, y)
                }
                'Q', 'T' -> {
                    val fromX = x
                    val fromY = y
                    if (command.uppercaseChar() == 'Q') {
                        controlX = baseX + input.next()
                        controlY = baseY + input.next()
                    } else {
                        val mirrored = last in "QT"
                        controlX = if (mirrored) 2 * x - controlX else x
                        controlY = if (mirrored) 2 * y - controlY else y
                    }
                    x = baseX + input.next()
                    y = baseY + input.next()
                    pen.curve(
                        fromX + (controlX - fromX) * 2 / 3, fromY + (controlY - fromY) * 2 / 3,
                        x + (controlX - x) * 2 / 3, y + (controlY - y) * 2 / 3, x, y,
                    )
                }
                'A' -> {
                    val rx = input.next()
                    val ry = input.next()
                    val turned = input.next()
                    val large = input.flag()
                    val sweep = input.flag()
                    val toX = baseX + input.next()
                    val toY = baseY + input.next()
                    arc(pen, x, y, rx, ry, turned, large, sweep, toX, toY)
                    x = toX
                    y = toY
                }
                'Z' -> {
                    pen.close()
                    x = startX
                    y = startY
                }
                else -> throw IllegalArgumentException("Unknown command $command in $d")
            }
            last = command.uppercaseChar()
            // Numbers that follow without a new letter repeat the command; after a move they are lines.
            command = input.command()
                ?: if (input.done) return else if (command == 'M') 'L' else if (command == 'm') 'l' else command
        }
    }

    /** The conversion of appendix B.2.4 of the SVG specification, cut into pieces of at most a quarter turn. */
    private fun arc(
        pen: Pen, x0: Float, y0: Float, rx0: Float, ry0: Float, turned: Float,
        large: Boolean, sweep: Boolean, x: Float, y: Float,
    ) {
        if (x0 == x && y0 == y) return
        if (rx0 == 0f || ry0 == 0f) return pen.line(x, y)
        val phi = turned * PI / 180
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val dx = (x0 - x) / 2.0
        val dy = (y0 - y) / 2.0
        val x1 = cosPhi * dx + sinPhi * dy
        val y1 = -sinPhi * dx + cosPhi * dy
        var rx = abs(rx0).toDouble()
        var ry = abs(ry0).toDouble()
        val tooSmall = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry)
        if (tooSmall > 1) {
            rx *= sqrt(tooSmall)
            ry *= sqrt(tooSmall)
        }
        val above = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1
        val below = rx * rx * y1 * y1 + ry * ry * x1 * x1
        val factor = sqrt(maxOf(0.0, above / below)) * if (large == sweep) -1 else 1
        val cx1 = factor * rx * y1 / ry
        val cy1 = -factor * ry * x1 / rx
        val cx = cosPhi * cx1 - sinPhi * cy1 + (x0 + x) / 2.0
        val cy = sinPhi * cx1 + cosPhi * cy1 + (y0 + y) / 2.0
        val from = atan2((y1 - cy1) / ry, (x1 - cx1) / rx)
        var angle = atan2((-y1 - cy1) / ry, (-x1 - cx1) / rx) - from
        if (sweep && angle < 0) angle += 2 * PI
        if (!sweep && angle > 0) angle -= 2 * PI

        val pieces = ceil(abs(angle) / (PI / 2) - 1e-6).toInt().coerceAtLeast(1)
        val step = angle / pieces
        val reach = 4.0 / 3 * tan(step / 4)
        var a = from
        repeat(pieces) { i ->
            val b = a + step
            fun px(u: Double, v: Double) = (cx + cosPhi * rx * u - sinPhi * ry * v).toFloat()
            fun py(u: Double, v: Double) = (cy + sinPhi * rx * u + cosPhi * ry * v).toFloat()
            val u1 = cos(a) - reach * sin(a)
            val v1 = sin(a) + reach * cos(a)
            val u2 = cos(b) + reach * sin(b)
            val v2 = sin(b) - reach * cos(b)
            val end = i == pieces - 1
            pen.curve(
                px(u1, v1), py(u1, v1), px(u2, v2), py(u2, v2),
                if (end) x else px(cos(b), sin(b)), if (end) y else py(cos(b), sin(b)),
            )
            a = b
        }
    }

    private class Numbers(private val text: String) {
        private var at = 0

        val done: Boolean
            get() {
                while (at < text.length && (text[at] == ' ' || text[at] == ',' || text[at] == '\n')) at++
                return at >= text.length
            }

        /** The next letter, or null if a number comes first. */
        fun command(): Char? = if (!done && text[at].isLetter()) text[at++] else null

        /** The flags of an arc may stand right next to each other. */
        fun flag(): Boolean {
            check(!done) { "The path ends too early: $text" }
            return text[at++] == '1'
        }

        fun next(): Float {
            check(!done) { "The path ends too early: $text" }
            val from = at
            if (text[at] == '-' || text[at] == '+') at++
            var point = false
            while (at < text.length && (text[at].isDigit() || text[at] == '.' && !point)) {
                if (text[at] == '.') point = true
                at++
            }
            if (at < text.length && text[at] == 'e') {
                at++
                if (text[at] == '-') at++
                while (at < text.length && text[at].isDigit()) at++
            }
            return text.substring(from, at).toFloat()
        }
    }
}
