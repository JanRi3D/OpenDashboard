package me.ri3d.dashboard.page

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.SvgPath
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.rgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A small picture of the home screen while driving, for choosing a look. It is a drawing, not the screen itself: the
 * numbers are made up. Names are only shown where something real is known, elsewhere a bar stands for the words.
 * It is as wide as its place, or [full] units wide with the rest cut off.
 */
class Mini(private val page: Page, private val kit: Kit, look: Look, layout: Layout, private val full: Float = 0f) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
    private val area = RectF()
    private val wide = page.home.form == Form.WIDE

    var look: Look = look
        set(value) {
            if (field.palette === value.palette && field.accent === value.accent) return
            field = value
            renew()
        }
    var layout: Layout = layout
        set(value) {
            if (field == value) return
            field = value
            renew()
        }

    /** The finished picture. As the colour of a brush it gets smooth round corners, which older chips cannot cut. */
    private var picture: Bitmap? = null
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val outline = Path()
    private var corners = FloatArray(8)

    private val colors get() = look.palette

    /** Rounds the corners, all of them or only the upper ones. */
    fun clip(radius: Number, all: Boolean) {
        corners = FloatArray(8) { if (all || it < 4) kit.of(radius) else 0f }
    }

    private fun renew() {
        picture = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = renew()

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        if (picture == null) {
            val fresh = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            render(Canvas(fresh))
            brush.shader = BitmapShader(fresh, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            area.set(0f, 0f, width.toFloat(), height.toFloat())
            outline.rewind()
            outline.addRoundRect(area, corners, Path.Direction.CW)
            picture = fresh
        }
        canvas.drawPath(outline, brush)
    }

    private fun render(canvas: Canvas) {
        canvas.save()
        val scale = (if (full > 0) kit.of(full) else width.toFloat()) / if (wide) 1920f else 1280f
        canvas.scale(scale, scale)
        fill(canvas, 0f, 0f, 2000f, 740f, 0f, colors.sky)
        if (!wide) narrow(canvas) else when (layout) {
            Layout.ALL -> all(canvas)
            Layout.LARGE -> large(canvas)
            Layout.SCALE -> scale(canvas)
            Layout.ROUND -> round(canvas)
        }
        bar(canvas)
        canvas.restore()
    }

    // ---- The four arrangements

    private fun all(canvas: Canvas) = canvas.run {
        fill(this, 736f, 0f, 1184f, 588f, 0f, colors.ground)
        text(this, "14:12", 56f, 76f, 44f)
        speed(this, 46f, 292f, 236f, 318f, 54f)
        ticks(this, 50, 5, 680f, 376f, 24f, 44f)
        main(this, 56f, 416f, 624f, 132f, 32f, 94f, 455f, 2.3f, 166f, 498f, 44f)
        icon(this, Icon.TURN_RIGHT, 776f, 110f, 6f, 1.7f, colors.text)
        text(this, "350 m", 960f, 216f, 126f)
        name(this, page.live.route?.road, 792f, 334f, 42f, 390f)
        tile(this, 792f, 416f, 232f, 132f)
        text(this, "410 km", 820f, 496f, 42f)
        tile(this, 1040f, 416f, 232f, 132f)
        text(this, "4°", 1068f, 496f, 42f)
        name(this, page.prefs.weatherPlace, 1126f, 496f, 42f, 126f)
        tile(this, 1328f, 28f, 260f, 80f, 20f)
        tile(this, 1604f, 28f, 260f, 80f, 20f)
        icon(this, Icon.GEAR, 1440f, 51f, 1.45f, 1.7f, colors.text)
        icon(this, Icon.PERSON, 1716f, 51f, 1.45f, 1.7f, colors.text)
        fill(this, 1328f, 132f, 196f, 196f, 24f, ART)
        name(this, page.live.song?.title, 1554f, 248f, 44f, 310f)
        fill(this, 1328f, 350f, 536f, 7f, 3f, colors.tick)
        fill(this, 1328f, 350f, 241f, 7f, 3f, colors.text)
        for ((i, path) in listOf(Icon.PREVIOUS, Icon.PAUSE, Icon.NEXT).withIndex()) {
            tile(this, 1328f + i * 184, 416f, 168f, 132f)
            icon(this, path, 1384f + i * 184, 454f, 2.35f, 0f, colors.text)
        }
    }

    private fun large(canvas: Canvas) = canvas.run {
        fill(this, 1240f, 0f, 680f, 588f, 0f, colors.ground)
        text(this, "14:12", 56f, 76f, 44f)
        speed(this, 46f, 292f, 236f, 318f, 54f)
        ticks(this, 50, 5, 1184f, 376f, 24f, 44f)
        main(this, 56f, 416f, 1128f, 132f, 32f, 352f, 451f, 2.6f, 434f, 500f, 54f)
        tile(this, 1296f, 28f, 277f, 80f, 20f)
        tile(this, 1587f, 28f, 277f, 80f, 20f)
        icon(this, Icon.GEAR, 1417f, 51f, 1.45f, 1.7f, colors.text)
        icon(this, Icon.PERSON, 1708f, 51f, 1.45f, 1.7f, colors.text)
        for ((i, path) in listOf(Icon.FUEL, Icon.CLOUD, Icon.CAR).withIndex()) {
            tile(this, 1296f, 124f + i * 147, 568f, 133f)
            icon(this, path, 1328f, 164f + i * 147, 2.2f, 1.7f, colors.text)
        }
        text(this, "410 km", 1410f, 206f, 46f)
        text(this, "4°", 1410f, 353f, 46f)
        name(this, page.prefs.weatherPlace, 1474f, 353f, 46f, 200f)
        text(this, page.s(R.string.all_closed), 1410f, 500f, 46f)
    }

    private fun scale(canvas: Canvas) = canvas.run {
        text(this, "14:12", 56f, 76f, 44f)
        text(this, "4° ${page.prefs.weatherPlace}".trim(), 1864f, 76f, 38f, Paint.Align.RIGHT)
        speed(this, 46f, 310f, 220f, 302f, 48f)
        text(this, "410 km", 1864f, 310f, 110f, Paint.Align.RIGHT)
        ticks(this, 100, 5, 1864f, 408f, 32f, 58f)
        main(this, 56f, 460f, 480f, 100f, 28f, 94f, 486f, 2f, 158f, 524f, 40f)
    }

    private fun round(canvas: Canvas) = canvas.run {
        text(this, "14:12", 56f, 76f, 44f)
        text(this, "4° ${page.prefs.weatherPlace}".trim(), 1864f, 76f, 38f, Paint.Align.RIGHT)
        paint.style = Paint.Style.STROKE
        for (shines in listOf(false, true)) {
            paint.color = if (shines) look.main else colors.tick
            paint.strokeWidth = if (shines) 7f else 6f
            for (i in 0..if (shines) 22 else 60) {
                val angle = PI + PI * i / 60
                val inner = if (i % 5 == 0) 312 else 330
                drawLine(960 + (cos(angle) * 350).toFloat(), 480 + (sin(angle) * 350).toFloat(), 960 + (cos(angle) * inner).toFloat(), 480 + (sin(angle) * inner).toFloat(), paint)
            }
        }
        text(this, "72", 960f, 460f, 236f, Paint.Align.CENTER)
        text(this, page.words.speedUnit, 960f, 530f, 40f, Paint.Align.CENTER, Weight.MEDIUM, colors.muted)
        text(this, "410 km", 1864f, 540f, 110f, Paint.Align.RIGHT)
        main(this, 56f, 452f, 480f, 104f, 28f, 94f, 480f, 2f, 158f, 518f, 40f)
    }

    /** The one arrangement of the narrower screens. */
    private fun narrow(canvas: Canvas) = canvas.run {
        fill(this, 800f, 0f, 480f, 588f, 0f, colors.ground)
        text(this, "14:12", 52f, 76f, 44f)
        speed(this, 42f, 300f, 240f, 322f, 54f)
        ticks(this, 50, 5, 748f, 376f, 24f, 44f)
        main(this, 52f, 416f, 696f, 132f, 32f, 166f, 455f, 2.3f, 244f, 500f, 50f)
        tile(this, 832f, 24f, 408f, 80f, 20f)
        icon(this, Icon.GEAR, 1019f, 47f, 1.45f, 1.7f, colors.text)
        for ((i, path) in listOf(Icon.FUEL, Icon.CLOUD, Icon.CAR).withIndex()) {
            tile(this, 832f, 116f + i * 150, 408f, 138f)
            icon(this, path, 860f, 163f + i * 150, 1.8f, 1.7f, colors.text)
        }
        text(this, "410 km", 924f, 197f, 38f)
        text(this, "4°", 924f, 347f, 38f)
        name(this, page.prefs.weatherPlace, 976f, 347f, 38f, 160f)
        text(this, page.s(R.string.all_closed), 924f, 497f, 38f)
    }

    private fun bar(canvas: Canvas) = canvas.run {
        fill(this, 0f, 588f, 2000f, 152f, 0f, colors.ground)
        val left = if (wide) 98f else 94f
        disc(this, left, 42f, colors.tile)
        text(this, "22°", if (wide) 284f else 280f, 670f, 44f, Paint.Align.CENTER)
        if (wide) {
            disc(this, 464f, 40f, colors.text)
            disc(this, 556f, 40f, colors.tile)
        }
        val first = if (wide) 646f else 450f
        val signs = if (wide) SIGNS else SIGNS.filter { it == Glyph.MAPS || it == Glyph.PHONE || it == Glyph.EQUALISER }
        for (i in 0..signs.size) {
            fill(this, first + i * 88, 616f, 76f, 76f, 20f, colors.tile)
            signs.getOrNull(i)?.let { icon(this, it.icon, first + 21 + i * 88, 637f, 1.42f, 0f, if (colors.light) it.light else it.dark) }
        }
        if (wide && layout == Layout.ALL) {
            // The song already stands above, so the bar tells about the trip.
            for ((i, fact) in listOf("24 min" to R.string.on_the_road, "18 km" to R.string.driven, "45 km/h" to R.string.on_average).withIndex()) {
                text(this, fact.first, 1222f + i * 222, 650f, 32f)
                text(this, page.s(fact.second), 1222f + i * 222, 684f, 24f, weight = Weight.MEDIUM, color = colors.muted)
            }
            return@run
        }
        val song = if (wide) 1212f else 845f
        fill(this, song, 616f, 76f, 76f, 14f, ART)
        if (wide) {
            name(this, page.live.song?.title, 1306f, 650f, 30f, 200f)
            name(this, page.live.song?.artist, 1306f, 684f, 26f, 140f, colors.muted)
        }
        for (i in 0..2) disc(this, (if (wide) 1614f else 990f) + i * 98, 42f, colors.tile)
    }

    // ---- The pieces

    private fun speed(canvas: Canvas, x: Float, y: Float, size: Float, unitX: Float, unitSize: Float) {
        text(canvas, "72", x, y, size)
        text(canvas, page.words.speedUnit, unitX, y, unitSize, weight = Weight.MEDIUM)
    }

    private fun ticks(canvas: Canvas, steps: Int, long: Int, right: Float, bottom: Float, small: Float, tall: Float) {
        val left = if (wide) 56f else 52f
        paint.style = Paint.Style.STROKE
        for (shines in listOf(false, true)) {
            paint.color = if (shines) look.main else colors.tick
            paint.strokeWidth = if (shines) 6f else 5f
            for (i in 0..if (shines) steps * 18 / 50 else steps) {
                val x = left + (right - left) * i / steps
                canvas.drawLine(x, bottom, x, bottom - if (i % long == 0) tall else small, paint)
            }
        }
    }

    private fun main(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, round: Float, iconX: Float, iconY: Float, iconScale: Float, textX: Float, textY: Float, size: Float) {
        fill(canvas, x, y, w, h, round, look.main)
        icon(canvas, Icon.WHEEL, iconX, iconY, iconScale, 0f, look.accent.ink)
        text(canvas, page.s(R.string.start_android_auto), textX, textY, size, color = look.accent.ink, most = x + w - textX - 24)
    }

    private fun tile(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, round: Float = 24f) {
        fill(canvas, x, y, w, h, round, colors.tile)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = colors.edge
        canvas.drawRoundRect(area, round, round, paint)
    }

    private fun fill(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, round: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        area.set(x, y, x + w, y + h)
        if (round > 0) canvas.drawRoundRect(area, round, round, paint) else canvas.drawRect(area, paint)
    }

    private fun disc(canvas: Canvas, x: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawCircle(x, 654f, radius, paint)
    }

    private fun icon(canvas: Canvas, path: String, x: Float, y: Float, scale: Float, stroke: Float, color: Int) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        paint.style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = color
        canvas.drawPath(PATHS.getOrPut(path) { SvgPath.toPath(path) }, paint)
        paint.strokeCap = Paint.Cap.BUTT
        canvas.restore()
    }

    /** A name that is known, or a bar in its place. */
    private fun name(canvas: Canvas, name: String?, x: Float, y: Float, size: Float, most: Float, color: Int = colors.text) {
        if (name.isNullOrEmpty()) fill(canvas, x, y - size * 0.52f, most * 0.8f, size * 0.4f, size * 0.2f, color.fade(0.3f))
        else text(canvas, name, x, y, size, color = color, most = most)
    }

    private fun text(
        canvas: Canvas, text: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.LEFT,
        weight: Weight = Weight.SEMI, color: Int = colors.text, most: Float = 0f,
    ) {
        words.typeface = kit.fonts[weight]
        words.textSize = size
        words.textAlign = align
        words.color = color
        words.textScaleX = 1f
        var shown = Label.even(text)
        if (most > 0) {
            val long = words.measureText(shown)
            if (long > most) words.textScaleX = (most / long).coerceAtLeast(0.75f)
            if (long * 0.75f > most) shown = shown.take(words.breakText(shown, true, most, null))
        }
        canvas.drawText(shown, x, y, words)
    }

    private companion object {
        val ART = rgb(0xC4574A)
        val SIGNS = listOf(Glyph.MAPS, Glyph.RADIO, Glyph.PHONE, Glyph.DASHCAM, Glyph.EQUALISER)
        val PATHS = HashMap<String, Path>()
    }
}
