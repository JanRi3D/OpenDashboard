package me.ri3d.opendashboard.render

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import org.opendashboard.engine.scene.Ops
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.vector.PathData
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Where a painter finds the pictures a display list names. */
interface Pictures {
    /** A picture of the theme by its position in the theme, or null while it is not there. */
    fun ofTheme(index: Int): Bitmap?

    /** A picture of the launcher, such as an app's icon, or null while it is not there. */
    fun ofHost(id: Int): Bitmap?
}

/**
 * Carries out a display list on a Canvas (spec/format/display-list.md). It decides nothing about a theme's look;
 * the browser's painter has the same rules.
 *
 * One painter belongs to one theme. Drawing creates no objects apart from outlines, shadows and gradients,
 * which are kept.
 */
class Painter(private val theme: Theme, private val fonts: Array<Typeface>, private val pictures: Pictures) {
    /** Device pixels per design unit. */
    var scale: Float = 1f
        set(value) {
            if (field == value) return
            field = value
            keptPaths.clear()
            shadows.clear()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val rect = RectF()
    private val path = Path()
    private val matrix = Matrix()
    private val radii = FloatArray(8)
    private val chars = CharArray(2)

    private val keptPaths = HashMap<Long, Path>()
    private val shadows = HashMap<String, Bitmap>()

    // Rounded clips on old Android: the corners are cut out of a separate surface when the clip ends.
    private val clipCorners = ArrayList<Path?>()
    private var gradient: Shader? = null

    fun draw(canvas: Canvas, ops: IntArray, size: Int) {
        val k = scale / 64f
        clipCorners.clear()
        gradient = null
        var i = 0
        while (i < size) {
            val op = ops[i]
            when (op) {
                Ops.RECT -> {
                    snap(ops, i + 1, k)
                    canvas.drawRect(rect, filled(ops[i + 5]))
                }

                Ops.ROUND_RECT -> {
                    snap(ops, i + 1, k)
                    roundRect(canvas, ops, i + 5, k, 0f, filled(ops[i + 9]))
                }

                Ops.ELLIPSE -> {
                    rect.set(ops[i + 1] * k, ops[i + 2] * k, (ops[i + 1] + ops[i + 3]) * k, (ops[i + 2] + ops[i + 4]) * k)
                    canvas.drawOval(rect, filled(ops[i + 5]))
                }

                Ops.STROKE_RECT -> strokeRect(canvas, ops, i, k)

                Ops.STROKE_ELLIPSE -> {
                    rect.set(ops[i + 1] * k, ops[i + 2] * k, (ops[i + 1] + ops[i + 3]) * k, (ops[i + 2] + ops[i + 4]) * k)
                    lined(ops[i + 6], max(1f, ops[i + 5] * k), 0, 0)
                    canvas.drawOval(rect, stroke)
                }

                Ops.LINE -> line(canvas, ops, i, k)
                Ops.GLYPHS -> glyphs(canvas, ops, i, k)
                Ops.CLIP -> clip(canvas, ops, i, k)
                Ops.CLIP_END -> {
                    val corners = if (clipCorners.isEmpty()) null else clipCorners.removeAt(clipCorners.size - 1)
                    if (corners != null) canvas.drawPath(corners, erase)
                    canvas.restore()
                }

                Ops.PUSH -> {
                    canvas.save()
                    val px = ops[i + 5] * k
                    val py = ops[i + 6] * k
                    canvas.translate(ops[i + 1] * k + px, ops[i + 2] * k + py)
                    canvas.rotate(ops[i + 4] / 64f)
                    canvas.scale(ops[i + 3] / 65536f, ops[i + 3] / 65536f)
                    canvas.translate(-px, -py)
                }

                Ops.POP -> canvas.restore()
                Ops.ARC -> {
                    rect.set(ops[i + 1] * k, ops[i + 2] * k, (ops[i + 1] + ops[i + 3]) * k, (ops[i + 2] + ops[i + 4]) * k)
                    lined(ops[i + 9], max(1f, ops[i + 7] * k), ops[i + 8], 0)
                    canvas.drawArc(rect, ops[i + 5] / 64f - 90f, ops[i + 6] / 64f, false, stroke)
                }

                Ops.PATH -> {
                    val paint = filled(ops[i + 7])
                    val p = path(ops[i + 1], ops[i + 4], ops[i + 5])
                    p.fillType = if (ops[i + 6] != 0) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                    placed(canvas, p, ops[i + 2] * k, ops[i + 3] * k, paint)
                }

                Ops.STROKE_PATH -> {
                    lined(ops[i + 9], max(1f, ops[i + 6] * k), ops[i + 7], ops[i + 8])
                    placed(canvas, path(ops[i + 1], ops[i + 4], ops[i + 5]), ops[i + 2] * k, ops[i + 3] * k, stroke)
                }

                Ops.IMAGE -> image(canvas, ops, i, k)
                Ops.SHADOW -> shadow(canvas, ops, i, k)
                Ops.GRADIENT -> gradient = gradient(ops, i, k)
            }
            if (op != Ops.GRADIENT && gradient != null) {
                gradient = null
                fill.shader = null
                stroke.shader = null
            }
            i += 1 + Ops.argumentCount(ops, i)
        }
    }

    private fun whole(v: Float): Float = floor(v + 0.5f)

    /** Boxes start and end at whole device pixels, so their edges are sharp. None gets thinner than one pixel. */
    private fun snap(ops: IntArray, at: Int, k: Float) {
        val l = whole(ops[at] * k)
        val t = whole(ops[at + 1] * k)
        rect.set(l, t, max(l + 1f, whole((ops[at] + ops[at + 2]) * k)), max(t + 1f, whole((ops[at + 1] + ops[at + 3]) * k)))
    }

    private fun filled(color: Int): Paint {
        val g = gradient
        if (g != null) {
            fill.shader = g
            fill.color = OPAQUE
        } else {
            fill.color = color
        }
        return fill
    }

    private fun lined(color: Int, width: Float, cap: Int, join: Int) {
        stroke.strokeWidth = width
        stroke.strokeCap = if (cap == 1) Paint.Cap.ROUND else if (cap == 2) Paint.Cap.SQUARE else Paint.Cap.BUTT
        stroke.strokeJoin = if (join == 1) Paint.Join.ROUND else if (join == 2) Paint.Join.BEVEL else Paint.Join.MITER
        val g = gradient
        if (g != null) {
            stroke.shader = g
            stroke.color = OPAQUE
        } else {
            stroke.color = color
        }
    }

    /** Draws [rect] with the four radii that start at [at]. [more] is added to each radius that is not zero. */
    private fun roundRect(canvas: Canvas, ops: IntArray, at: Int, k: Float, more: Float, paint: Paint) {
        if (ops[at] == ops[at + 1] && ops[at] == ops[at + 2] && ops[at] == ops[at + 3]) {
            val r = min(ops[at] * k + more, min(rect.width(), rect.height()) / 2f)
            canvas.drawRoundRect(rect, r, r, paint)
        } else {
            path.rewind()
            radii(ops, at, k, more)
            path.addRoundRect(rect, radii, Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
    }

    private fun radii(ops: IntArray, at: Int, k: Float, more: Float) {
        for (c in 0 until 4) {
            val r = if (ops[at + c] > 0) max(0f, ops[at + c] * k + more) else 0f
            radii[2 * c] = r
            radii[2 * c + 1] = r
        }
    }

    private fun strokeRect(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        // The outer edge lies on whole pixels and the line is a whole number of pixels wide.
        val half = ops[i + 9] / 2f
        val width = max(1f, whole(ops[i + 9] * k))
        val l = whole((ops[i + 1] - half) * k)
        val t = whole((ops[i + 2] - half) * k)
        val r = whole((ops[i + 1] + ops[i + 3] + half) * k)
        val b = whole((ops[i + 2] + ops[i + 4] + half) * k)
        if (r - l < width || b - t < width) return
        rect.set(l + width / 2f, t + width / 2f, r - width / 2f, b - width / 2f)
        lined(ops[i + 10], width, 0, 0)
        roundRect(canvas, ops, i + 5, k, 0f, stroke)
    }

    private fun line(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        val x1 = ops[i + 1] * k
        val y1 = ops[i + 2] * k
        val x2 = ops[i + 3] * k
        val y2 = ops[i + 4] * k
        val width = ops[i + 5] * k
        if (ops[i + 1] == ops[i + 3] || ops[i + 2] == ops[i + 4]) {
            val w = max(1f, whole(width))
            if (ops[i + 1] == ops[i + 3]) {
                val l = whole(x1 - w / 2f)
                rect.set(l, whole(min(y1, y2)), l + w, whole(max(y1, y2)))
            } else {
                val t = whole(y1 - w / 2f)
                rect.set(whole(min(x1, x2)), t, whole(max(x1, x2)), t + w)
            }
            canvas.drawRect(rect, filled(ops[i + 6]))
        } else {
            lined(ops[i + 6], max(1f, width), 0, 0)
            canvas.drawLine(x1, y1, x2, y2, stroke)
        }
    }

    /**
     * One character at a time at whole device pixels: the engine decides where it goes, Android only draws its
     * shape (variant S of the Phase 0 text spike; final choice after the head-unit session).
     */
    private fun glyphs(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        val size = ops[i + 2] * k
        text.typeface = fonts[ops[i + 1]]
        text.textSize = size
        val g = gradient
        if (g != null) {
            text.shader = g
            text.color = OPAQUE
        } else {
            text.color = ops[i + 3]
        }
        val y = whole(ops[i + 4] * k)
        val count = ops[i + 5]
        // Old Android keeps letters in a small texture and leaves out the ones that do not fit.
        val asOutline = size > LARGEST_LETTER
        for (n in 0 until count) {
            val at = i + 6 + 3 * n
            val x = whole(ops[at + 2] * k)
            val length = Character.toChars(ops[at + 1], chars, 0)
            if (asOutline) {
                text.getTextPath(chars, 0, length, x, y, path)
                canvas.drawPath(path, text)
            } else {
                canvas.drawText(chars, 0, length, x, y, text)
            }
        }
        if (g != null) text.shader = null
    }

    private fun clip(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        snap(ops, i + 1, k)
        val rounded = ops[i + 5] > 0 || ops[i + 6] > 0 || ops[i + 7] > 0 || ops[i + 8] > 0
        if (!rounded) {
            canvas.save()
            canvas.clipRect(rect)
            clipCorners.add(null)
            return
        }
        radii(ops, i + 5, k, 0f)
        if (Build.VERSION.SDK_INT >= 18) {
            canvas.save()
            path.rewind()
            path.addRoundRect(rect, radii, Path.Direction.CW)
            canvas.clipPath(path)
            clipCorners.add(null)
        } else {
            // Before Android 4.3 a hardware canvas cannot clip to a path.
            Surfaces.save(canvas, rect)
            canvas.clipRect(rect)
            val corners = Path()
            corners.fillType = Path.FillType.EVEN_ODD
            corners.addRect(rect, Path.Direction.CW)
            corners.addRoundRect(rect, radii, Path.Direction.CW)
            clipCorners.add(corners)
        }
    }

    private fun placed(canvas: Canvas, p: Path, x: Float, y: Float, paint: Paint) {
        val px = whole(x)
        val py = whole(y)
        val g = gradient
        if (g != null) {
            // The gradient is given in the scene's place, the outline is drawn in its own.
            matrix.setTranslate(-px, -py)
            g.getLocalMatrix(base)
            base.postConcat(matrix)
            g.setLocalMatrix(base)
        }
        canvas.translate(px, py)
        canvas.drawPath(p, paint)
        canvas.translate(-px, -py)
    }

    private val base = Matrix()

    /** An outline of the theme in device pixels, at the given factors. */
    private fun path(index: Int, factorX: Int, factorY: Int): Path {
        val key = (index.toLong() shl 48) xor (factorX.toLong() shl 24) xor factorY.toLong()
        keptPaths[key]?.let { return it }
        val sx = scale * factorX / 65536f / PathData.UNITS
        val sy = scale * factorY / 65536f / PathData.UNITS
        val s = theme.paths[index].steps
        val out = Path()
        var i = 0
        while (i < s.size) {
            when (s[i]) {
                PathData.MOVE -> out.moveTo(s[i + 1] * sx, s[i + 2] * sy)
                PathData.LINE -> out.lineTo(s[i + 1] * sx, s[i + 2] * sy)
                PathData.QUAD -> out.quadTo(s[i + 1] * sx, s[i + 2] * sy, s[i + 3] * sx, s[i + 4] * sy)
                PathData.CUBIC -> out.cubicTo(s[i + 1] * sx, s[i + 2] * sy, s[i + 3] * sx, s[i + 4] * sy, s[i + 5] * sx, s[i + 6] * sy)
                else -> out.close()
            }
            i += 1 + PathData.stepLength(s[i])
        }
        if (keptPaths.size > 400) keptPaths.clear()
        keptPaths[key] = out
        return out
    }

    private fun image(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        val bitmap = (if (ops[i + 1] == 0) pictures.ofTheme(ops[i + 2]) else pictures.ofHost(ops[i + 2])) ?: return
        val x = ops[i + 3] * k
        val y = ops[i + 4] * k
        val w = ops[i + 5] * k
        val h = ops[i + 6] * k
        if (w <= 0f || h <= 0f || ops[i + 9] <= 0 || ops[i + 10] <= 0) return
        snap(ops, i + 7, k)
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        matrix.setScale(w / bitmap.width, h / bitmap.height)
        matrix.postTranslate(x, y)
        shader.setLocalMatrix(matrix)
        fill.shader = shader
        fill.color = OPAQUE
        fill.alpha = ops[i + 15]
        roundRect(canvas, ops, i + 11, k, 0f, fill)
        fill.shader = null
        fill.alpha = 255
    }

    private fun gradient(ops: IntArray, i: Int, k: Float): Shader {
        val count = ops[i + 6]
        val at = FloatArray(count) { ops[i + 7 + 2 * it] / 65536f }
        val colors = IntArray(count) { ops[i + 8 + 2 * it] }
        val x1 = ops[i + 2] * k
        val y1 = ops[i + 3] * k
        val x2 = ops[i + 4] * k
        val y2 = ops[i + 5] * k
        if (ops[i + 1] == 0) return LinearGradient(x1, y1, x2, y2, colors, at, Shader.TileMode.CLAMP)
        val shader = RadialGradient(0f, 0f, 1f, colors, at, Shader.TileMode.CLAMP)
        matrix.setScale(max(0.01f, x2), max(0.01f, y2))
        matrix.postTranslate(x1, y1)
        shader.setLocalMatrix(matrix)
        return shader
    }

    /** A soft shadow is drawn once into a small bitmap and then only stretched and coloured. */
    private fun shadow(canvas: Canvas, ops: IntArray, i: Int, k: Float) {
        val w = ops[i + 3] * k
        val h = ops[i + 4] * k
        val blur = ops[i + 9] * k
        if (w < 1f || h < 1f) return
        if (blur < 1f) {
            snap(ops, i + 1, k)
            roundRect(canvas, ops, i + 5, k, 0f, filled(ops[i + 10]))
            return
        }
        // Softness hides a coarser picture: one pixel of it covers up to a sixth of the blur.
        val shrink = max(1f, min(8f, blur / 6f))
        val key = "${ops[i + 3]} ${ops[i + 4]} ${ops[i + 5]} ${ops[i + 6]} ${ops[i + 7]} ${ops[i + 8]} ${ops[i + 9]}"
        var bitmap = shadows[key]
        if (bitmap == null) {
            val bw = ((w + 2 * blur) / shrink).toInt() + 1
            val bh = ((h + 2 * blur) / shrink).toInt() + 1
            if (bw.toLong() * bh > MOST_SHADOW_PIXELS) return
            bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = OPAQUE
            // The browser's meaning of "blur": a bell curve whose deviation is half of it.
            val radius = max(0.1f, (blur / shrink / 2f - 0.5f) / 0.57735f)
            paint.maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
            val p = Path()
            radii(ops, i + 5, k / shrink, 0f)
            p.addRoundRect(RectF(blur / shrink, blur / shrink, (blur + w) / shrink, (blur + h) / shrink), radii, Path.Direction.CW)
            Canvas(bitmap).drawPath(p, paint)
            bitmap = bitmap.extractAlpha()
            if (shadows.size > 60) shadows.clear()
            shadows[key] = bitmap
        }
        rect.set(ops[i + 1] * k - blur, ops[i + 2] * k - blur, ops[i + 1] * k - blur + bitmap.width * shrink, ops[i + 2] * k - blur + bitmap.height * shrink)
        fill.color = ops[i + 10]
        canvas.drawBitmap(bitmap, null, rect, fill)
    }

    private object Surfaces {
        /** The flag-less variant exists only since Android 5; the older one is gone from the newest SDK's blessing. */
        @Suppress("DEPRECATION")
        @SuppressLint("WrongConstant")
        fun save(canvas: Canvas, bounds: RectF) {
            canvas.saveLayer(bounds, null, Canvas.ALL_SAVE_FLAG)
        }
    }

    private companion object {
        const val OPAQUE = 0xFF shl 24
        const val LARGEST_LETTER = 200f
        const val MOST_SHADOW_PIXELS = 1_000_000L
    }
}
