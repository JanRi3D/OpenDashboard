package me.ri3d.dashboard.look

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.min

/** Draws one of the paths of [Icon]. A [stroke] of 0 fills it. */
class IconView(kit: Kit, size: Number, private val stroke: Number) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (stroke.toFloat() > 0) {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    private val side = kit.px(size)
    private var drawn: Path? = null
    private var drawnFor = 0

    var path: String = ""
        set(value) {
            if (field == value) return
            field = value
            drawn = null
            invalidate()
        }

    var color: Int
        get() = paint.color
        set(value) {
            if (paint.color == value) return
            paint.color = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(resolveSize(side, widthMeasureSpec), resolveSize(side, heightMeasureSpec))

    override fun onDraw(canvas: Canvas) {
        if (path.isEmpty()) return
        val size = min(width, height)
        if (drawn == null || drawnFor != size) {
            // The path itself is brought to size. Older graphics chips would enlarge a small picture of it instead.
            val scale = size / FIELD
            drawn = shape(path).sized(scale)
            drawnFor = size
            paint.strokeWidth = stroke.toFloat() * scale
        }
        val x = (width - size) / 2f
        val y = (height - size) / 2f
        canvas.translate(x, y)
        canvas.drawPath(drawn!!, paint)
        canvas.translate(-x, -y)
    }

    companion object {
        const val FIELD = 24f
        private val shapes = HashMap<String, Path>()

        fun shape(path: String): Path = shapes.getOrPut(path) {
            SvgPath.toPath(path).apply { fillType = Path.FillType.EVEN_ODD }
        }
    }
}
