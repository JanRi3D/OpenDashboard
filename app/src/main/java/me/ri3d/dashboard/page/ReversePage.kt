package me.ri3d.dashboard.page

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.mix
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.look.ring
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text

/** Opens by itself in reverse gear and shows the room behind the car, or the one in [front] when the car asks for it. */
class ReversePage(home: HomeActivity, private val front: Boolean = false) : Page(home) {
    override val bar = true

    /** The room at each sensor: 0 very close, 1 close, 2 some room, more is free. */
    private val room get() = (if (front) Signal.AHEAD else Signal.SENSORS).map { live.car.int(it, 4) }

    override fun Box.build() {
        setBackgroundColor(kit.colors.sky)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56f else 40f
        val half = kit.screen.moreH / 2
        val down = kit.screen.moreH
        head(this, s(if (front) R.string.parking else R.string.reversing), at(edge, 24, h = 72))
        // The drawing is as large as the room beside the words allows.
        val size = if (kit.screen.form == Form.COMPACT) .75f else 1f
        val middle = if (wide) 1236 + kit.screen.moreW / 2 else kit.screen.w - 436 * size
        val red = if (kit.colors.light) rgb(0xB5281A) else rgb(0xFF8A78)
        val amber = if (kit.colors.light) rgb(0x8A4B00) else rgb(0xFFB063)
        fun color(room: Int) = if (room <= 0) red else if (room <= 2) amber else kit.colors.text
        fun word(room: Int) = s(
            when (room) {
                0 -> R.string.very_close
                1 -> R.string.close_by
                2 -> R.string.some_room
                else -> R.string.free_behind
            },
        )
        put(Rear(kit, size, front), at(middle - 460 * size, 60 + half, 920 * size, 420 * size)).live { room = this@ReversePage.room }
        text(s(R.string.your_car), 26, Weight.MEDIUM, line = 32, place = at(middle - 120, 60 + half + if (front) 420 * size - 74 * size - 32 else 74 * size, 240), side = Label.Side.CENTER)

        val large = if (wide) 124 else if (size < 1) 64 else 84
        text("", large, Weight.SEMI, line = large, spacing = -.02, place = at(edge - 6, 138 + half)).live {
            val least = room.min()
            text = word(least)
            color = color(least)
        }
        text("", if (wide) 32 else 26, Weight.REGULAR, line = 40, place = at(edge, 138 + half + large * 1.05f)).live {
            val room = room
            val least = room.min()
            text = if (least > 2) "" else s(
                when (room.indexOf(least)) {
                    0 -> if (front) R.string.ahead_left else R.string.behind_left
                    3 -> if (front) R.string.ahead_right else R.string.behind_right
                    else -> if (front) R.string.ahead_middle else R.string.behind_middle
                },
            )
        }
        if (wide) for (left in listOf(true, false)) {
            text("", 34, Weight.SEMI, line = 42, place = at(if (left) middle - 690 else middle + 450, (if (front) 222 else 276) + half, 240), side = if (left) Label.Side.END else Label.Side.START).live {
                val value = room[if (left) 0 else 3]
                text = if (value > 2) "" else word(value)
                color = color(value)
            }
        }
        row(Place(left = edge, top = (if (wide) 452 else 420) + down, h = if (wide) 104 else 92), if (wide) 35 else 20) {
            fun action(icon: String, size: Number, stroke: Number, gap: Number, name: Int, text: Number, main: Boolean, tap: () -> Unit) = row(size(h = -1), gap) {
                gravity = Gravity.CENTER
                val ink = if (main) kit.look.accent.ink else kit.colors.text
                plate(kit, if (main) kit.look.main else kit.colors.tile, 28, if (main) 0 else kit.colors.edge).ring(ink)
                pad(kit, if (main) 38 else 34, 0, if (main) 48 else 42, 0)
                icon(icon, size, stroke, ink)
                text(s(name), text, Weight.SEMI, ink)
                tap(s(name), tap)
            }
            action(Icon.CROSS, 42, 1.9, 22, R.string.hide_this, if (wide) 38 else 32, true) { home.back() }
            if (home.app.apps.of(Glyph.DASHCAM) != null) {
                action(Icon.CAMERA, 40, 1.8, 20, R.string.cameras, if (wide) 32 else 28, false) { home.openKind(Glyph.DASHCAM) }
            }
        }
    }

    /** The car from above, with the room behind it in three steps and four directions. The room in front is its reflection. */
    private class Rear(private val kit: Kit, private val size: Float, private val front: Boolean) : View(kit.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val area = RectF()
        private val free = if (kit.colors === Looks.NIGHT) rgb(0x1F4342) else kit.colors.sky.mix(kit.colors.edge, .45f)

        var room: List<Int> = emptyList()
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }

        override fun onDraw(canvas: Canvas) {
            if (front) canvas.scale(1f, -1f, 0f, height / 2f)
            // The middle of all circles lies above the drawing, 96 over the edge of the page.
            val x = width / 2f
            val y = -kit.of(156 * size)
            fun arc(radius: Float, from: Float, to: Float) {
                val r = kit.of(radius * size)
                area.set(x - r, y - r, x + r, y + r)
                canvas.drawArc(area, from, to - from, false, paint)
            }
            paint.color = kit.colors.text
            paint.strokeWidth = kit.of(6 * size)
            arc(286f, 44f, 136f)
            paint.strokeWidth = kit.of(46 * size)
            for (zone in 0..2) for (sensor in 0..3) {
                paint.color = if (room.getOrNull(sensor) != zone) free else if (zone == 0) rgb(0xFF6B57) else rgb(0xFFB063)
                val (from, to) = SPANS[sensor]
                arc(372f + 78 * zone, from, to)
            }
        }

        private companion object {
            /** Where the four directions begin and end, in degrees from the right, seen from above. */
            val SPANS = listOf(121f to 139f, 95f to 111f, 69f to 85f, 41f to 59f)
        }
    }
}
