package me.ri3d.dashboard.look

import android.R.attr
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View

/** The ground of a button, tile or card: a colour, round corners, maybe a line around it. */
class Plate(kit: Kit) : Drawable() {
    private val unit = kit.unit
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val outline = Path()
    private var radii = FloatArray(4)
    private var pressed = false
    private var focused = false

    var fill = 0
        set(value) {
            field = value
            invalidateSelf()
        }
    var edge = 0
        set(value) {
            field = value
            invalidateSelf()
        }

    /** The width of the line around it, in units of the design. */
    var border = 2f
    var dashed = false

    /** The ring that shows where a knob or the arrow keys stand. */
    var ring = kit.colors.text

    /** Round corners: top left, top right, bottom right, bottom left. */
    fun round(a: Number, b: Number = a, c: Number = a, d: Number = a): Plate {
        radii = floatArrayOf(a.toFloat() * unit, b.toFloat() * unit, c.toFloat() * unit, d.toFloat() * unit)
        return this
    }

    override fun draw(canvas: Canvas) {
        if (fill ushr 24 != 0) {
            paint.style = Paint.Style.FILL
            paint.color = fill
            shape(canvas, 0f)
        }
        if (pressed) {
            paint.style = Paint.Style.FILL
            paint.color = ring.fade(PRESSED)
            shape(canvas, 0f)
        }
        if (edge ushr 24 != 0 && border > 0) line(canvas, edge, border, dashed)
        if (focused) line(canvas, ring, FOCUS, false)
    }

    private fun line(canvas: Canvas, color: Int, units: Float, dashed: Boolean) {
        val width = units * unit
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.color = color
        // Chrome draws a dash twice as long as the line is wide, and a gap of about the same.
        paint.pathEffect = if (dashed) DashPathEffect(floatArrayOf(width * 2.1f, width * 1.6f), 0f) else null
        shape(canvas, width / 2, dashed)
        paint.pathEffect = null
    }

    private fun shape(canvas: Canvas, inset: Float, asPath: Boolean = false) {
        area.set(bounds)
        area.inset(inset, inset)
        val most = minOf(area.width(), area.height()) / 2
        fun corner(i: Int) = (radii[i] - inset).coerceIn(0f, most.coerceAtLeast(0f))
        val even = radii.all { it == radii[0] }
        when {
            even && !asPath -> corner(0).let { canvas.drawRoundRect(area, it, it, paint) }
            else -> {
                outline.rewind()
                outline.addRoundRect(area, FloatArray(8) { corner(it / 2) }, Path.Direction.CW)
                canvas.drawPath(outline, paint)
            }
        }
    }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val pressed = attr.state_pressed in state
        val focused = attr.state_focused in state && attr.state_window_focused in state
        if (pressed == this.pressed && focused == this.focused) return false
        this.pressed = pressed
        this.focused = focused
        invalidateSelf()
        return true
    }

    override fun getPadding(padding: Rect) = false
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val PRESSED = 0.14f
        const val FOCUS = 5f
    }
}

@Suppress("DEPRECATION")
fun View.ground(drawable: Drawable?) = setBackgroundDrawable(drawable)

/** Gives a view a [Plate]. */
fun <V : View> V.plate(kit: Kit, fill: Int, radius: Number, edge: Int = 0, border: Number = 2): V {
    ground(Plate(kit).round(radius).also {
        it.fill = fill
        it.edge = edge
        it.border = border.toFloat()
    })
    return this
}

val View.plate: Plate get() = background as Plate

/** The colour in which a plate shows a touch, where the colour of the text would not stand out. */
fun <V : View> V.ring(color: Int): V {
    plate.ring = color
    return this
}
