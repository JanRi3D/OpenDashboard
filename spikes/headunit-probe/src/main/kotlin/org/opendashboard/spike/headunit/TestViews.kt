package org.opendashboard.spike.headunit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** A thin strip in the menu that records what kind of canvas Android hands to a View. */
class CanvasProbeView(context: Context) : View(context) {
    override fun onDraw(canvas: Canvas) {
        CanvasInfo.hardwareAccelerated = canvas.isHardwareAccelerated
        CanvasInfo.maxBitmapWidth = canvas.maximumBitmapWidth
        CanvasInfo.maxBitmapHeight = canvas.maximumBitmapHeight
    }
}

/**
 * Draws a one-pixel line on every edge of the area the app was given, marks in the corners,
 * and a grid with pixel labels. If an edge or corner is missing on the panel, the unit crops the app.
 */
class ScreenTestView(context: Context) : View(context) {
    var onSize: ((Int, Int) -> Unit)? = null
    private val line = Paint().apply { color = Color.WHITE; strokeWidth = 1f; isAntiAlias = false }
    private val grid = Paint().apply { color = 0xFF303030.toInt(); strokeWidth = 1f; isAntiAlias = false }
    private val mark = Paint().apply { color = 0xFF00E676.toInt(); isAntiAlias = false }
    private val text = Paint().apply { color = 0xFFA0A0A0.toInt(); textSize = 18f; isAntiAlias = true }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        onSize?.invoke(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        canvas.drawColor(Color.BLACK)
        var x = 100
        while (x < w) {
            canvas.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), grid)
            canvas.drawText(x.toString(), x + 4f, 40f, text)
            x += 100
        }
        var y = 100
        while (y < h) {
            canvas.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), grid)
            canvas.drawText(y.toString(), 24f, y - 4f, text)
            y += 100
        }
        // Edge lines exactly on the outermost pixel rows and columns.
        canvas.drawRect(0f, 0f, w.toFloat(), 1f, line)
        canvas.drawRect(0f, h - 1f, w.toFloat(), h.toFloat(), line)
        canvas.drawRect(0f, 0f, 1f, h.toFloat(), line)
        canvas.drawRect(w - 1f, 0f, w.toFloat(), h.toFloat(), line)
        // Corner marks, 20 pixels square, 2 pixels in from each corner.
        val s = 20f
        canvas.drawRect(2f, 2f, 2f + s, 2f + s, mark)
        canvas.drawRect(w - 2f - s, 2f, w - 2f, 2f + s, mark)
        canvas.drawRect(2f, h - 2f - s, 2f + s, h - 2f, mark)
        canvas.drawRect(w - 2f - s, h - 2f - s, w - 2f, h - 2f, mark)
    }
}

/** Counts how many fingers the panel reports at the same time. */
class TouchTestView(context: Context) : View(context) {
    var maxSeen = 0
        private set
    var onChange: ((Int) -> Unit)? = null
    private val xs = FloatArray(16)
    private val ys = FloatArray(16)
    private var active = 0
    private val ring = Paint().apply { color = 0xFF70B8FF.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f; isAntiAlias = true }
    private val text = Paint().apply { color = Color.WHITE; textSize = 28f; isAntiAlias = true }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        active = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0 else minOf(event.pointerCount, xs.size)
        for (i in 0 until active) {
            xs[i] = event.getX(i)
            ys[i] = event.getY(i)
        }
        if (active > maxSeen) {
            maxSeen = active
            onChange?.invoke(maxSeen)
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        for (i in 0 until active) {
            canvas.drawCircle(xs[i], ys[i], 60f, ring)
            canvas.drawText((i + 1).toString(), xs[i] - 8f, ys[i] - 70f, text)
        }
    }
}
