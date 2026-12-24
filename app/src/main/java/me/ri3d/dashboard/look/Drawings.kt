package me.ri3d.dashboard.look

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The speed as a row of strokes: [steps] small ones, every [long]th of them a long one. Up to the speed they shine.
 * Drawn from [left] to [right] on the line [bottom], in units of the design from the corner of the view.
 */
class Ticks(
    private val kit: Kit,
    private val steps: Int,
    private val long: Int,
    private val left: Float,
    private val right: Float,
    private val bottom: Float,
    private val small: Float,
    private val tall: Float,
) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shorts = lines(false)
    private val longs = lines(true)

    /** From 0 to 1. */
    var part = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private fun lines(tall: Boolean): FloatArray {
        val out = ArrayList<Float>()
        for (i in 0..steps) if ((i % long == 0) == tall) {
            val x = kit.of(left + (right - left) * i / steps)
            out += x
            out += kit.of(bottom)
            out += x
            out += kit.of(bottom - if (tall) this.tall else small)
        }
        return out.toFloatArray()
    }

    override fun onDraw(canvas: Canvas) {
        draw(canvas, kit.colors.tick, 2.4f, 3.6f)
        if (part <= 0) return
        canvas.save()
        canvas.clipRect(0f, 0f, kit.of(left + 3 + (right - left) * part.coerceAtMost(1f)), height.toFloat())
        draw(canvas, kit.look.main, 3.6f, 5f)
        canvas.restore()
    }

    private fun draw(canvas: Canvas, color: Int, thin: Float, thick: Float) {
        paint.color = color
        paint.strokeWidth = kit.of(thin)
        canvas.drawLines(shorts, paint)
        paint.strokeWidth = kit.of(thick)
        canvas.drawLines(longs, paint)
    }
}

/** The speed as half a circle, with a needle. The middle of the circle is the middle of the lower edge. */
class Dial(private val kit: Kit, private val most: Int, private val step: Int) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = kit.fonts[Weight.SEMI]
        textSize = kit.of(24)
        textAlign = Paint.Align.CENTER
    }
    private val shorts = lines(false)
    private val longs = lines(true)

    var part = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Four numbers for each stroke, in pixels from the middle of the circle. */
    private fun lines(tall: Boolean): Array<FloatArray> {
        val count = most / 2
        return (0..count).filter { (it * 2 % step == 0) == tall }.map { i ->
            val angle = PI + PI * i / count
            val inner = if (tall) 316 else 326
            floatArrayOf(
                kit.of(cos(angle) * inner), kit.of(sin(angle) * inner),
                kit.of(cos(angle) * 340), kit.of(sin(angle) * 340), i / count.toFloat(),
            )
        }.toTypedArray()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(width / 2f, height - kit.of(FOOT))
        draw(canvas, shorts, kit.colors.tick, 2.4f, 1f)
        draw(canvas, longs, kit.colors.tick, 3.6f, 1f)
        if (part > 0) {
            draw(canvas, shorts, kit.look.main, 3.4f, part)
            draw(canvas, longs, kit.look.main, 4.6f, part)
        }
        words.color = kit.colors.muted
        for (speed in 0..most step step) {
            val angle = PI + PI * speed / most
            canvas.drawText(
                Label.even(speed.toString()), kit.of(cos(angle) * 296),
                kit.of(sin(angle) * 296 + 8 - if (speed == 0 || speed == most) 9 else 0), words,
            )
        }
        canvas.rotate(180 * part.coerceIn(0f, 1f))
        paint.color = kit.colors.text
        paint.strokeWidth = kit.of(5)
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(-kit.of(350), 0f, -kit.of(306), 0f, paint)
        paint.strokeCap = Paint.Cap.BUTT
        canvas.restore()
    }

    private fun draw(canvas: Canvas, lines: Array<FloatArray>, color: Int, thick: Float, until: Float) {
        paint.color = color
        paint.strokeWidth = kit.of(thick)
        for (line in lines) if (line[4] <= until) canvas.drawLine(line[0], line[1], line[2], line[3], paint)
    }

    companion object {
        /** So much room is left under the middle, for the ends of the strokes and the needle. */
        const val FOOT = 6
    }
}

/** How much of something there is: a thin line, filled from the left. */
class Strip(private val kit: Kit, private val empty: Int = kit.colors.tick, private val full: Int = kit.colors.text) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()

    /** From 0 to 1. */
    var part = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** More than 0 cuts the line into pieces, of which only number [at] is filled: the stations of a radio. */
    var pieces = 0
    var at = -1
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val round = height / 2f
        if (pieces > 0) {
            val gap = kit.of(8)
            val wide = (width - gap * (pieces - 1)) / pieces
            for (i in 0 until pieces) {
                val x = i * (wide + gap)
                bar(canvas, x, x + wide, round, if (i == at) full else empty)
            }
            return
        }
        bar(canvas, 0f, width.toFloat(), round, empty)
        val to = (width * part.coerceIn(0f, 1f)).roundToInt()
        if (to > 0) bar(canvas, 0f, maxOf(to.toFloat(), height.toFloat()), round, full)
    }

    private fun bar(canvas: Canvas, from: Float, to: Float, round: Float, color: Int) {
        paint.color = color
        area.set(from, 0f, to, height.toFloat())
        canvas.drawRoundRect(area, round, round, paint)
    }
}
