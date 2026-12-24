package me.ri3d.dashboard.look

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** A picture with round corners. Without a picture it shows an icon on a plate. */
class Art(private val kit: Kit, radius: Number, private val icon: String = Icon.NOTE) : View(kit.context) {
    private val radius = kit.of(radius)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val matrix = Matrix()
    private var symbol: IconView? = null

    /** How much of the area the icon takes, and how thick it is drawn. */
    var iconPart = 0.49f
    var iconStroke = 1.4f

    var picture: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            paint.shader = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            fit()
            invalidate()
        }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = fit()

    private fun fit() {
        val picture = picture ?: return
        if (width == 0) return
        val scale = max(width / picture.width.toFloat(), height / picture.height.toFloat())
        matrix.setScale(scale, scale)
        matrix.postTranslate((width - picture.width * scale) / 2, (height - picture.height * scale) / 2)
        paint.shader?.setLocalMatrix(matrix)
    }

    override fun onDraw(canvas: Canvas) {
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        if (picture != null) {
            canvas.drawRoundRect(area, radius, radius, paint)
            return
        }
        plain.color = kit.colors.tile
        canvas.drawRoundRect(area, radius, radius, plain)
        val side = (min(width, height) * iconPart).toInt()
        val view = symbol(side)
        view.layout(0, 0, side, side)
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        view.draw(canvas)
        canvas.restore()
    }

    /** Only made when it is needed: most of the time there is a picture. */
    private fun symbol(side: Int) = symbol ?: IconView(kit, side / kit.unit, iconStroke).also {
        it.path = icon
        it.color = kit.colors.muted
        symbol = it
    }
}
