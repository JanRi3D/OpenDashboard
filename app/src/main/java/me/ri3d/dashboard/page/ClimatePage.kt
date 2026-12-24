package me.ri3d.dashboard.page

import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Grid
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import kotlin.math.roundToInt

/** The climate of the car. It slides over the page, the bar stays. */
class ClimatePage(home: HomeActivity) : Page(home) {
    override val layer = Layer.SHEET
    private val car get() = live.car

    private fun known() = CONTROLS.filter { car.knows(it) }

    override fun shape() = known()

    private fun set(signal: Signal, value: Int) = home.app.sources.change(home, signal, value.toFloat())

    override fun Box.build() {
        val wide = kit.screen.form == Form.WIDE
        val known = known()
        sheet(this, 440, s(R.string.close_climate)) {
            val edge = if (wide) 56 else 40
            val gap = if (wide) 32 else 20
            val temperatures = Signal.TEMP_LEFT in known || Signal.TEMP_RIGHT in known
            val left = if (wide) 500 else 290
            val start = if (temperatures) edge + left + gap else edge
            val right = if (wide) 560 else 364
            val across = !wide && Signal.AIR in known
            val height = if (across) 267 else 364
            if (temperatures) column(at(edge, 48, left, height), 12) {
                if (Signal.TEMP_LEFT in known) person(Signal.TEMP_LEFT, R.string.driver, wide)
                if (Signal.TEMP_RIGHT in known) person(Signal.TEMP_RIGHT, R.string.passenger, wide)
            }
            column(Place(left = start, right = edge + right + gap, top = 48, h = height), 12) {
                if (Signal.FAN in known) level(Signal.FAN, R.string.fan, 8)
                if (Signal.HEAT_LEFT in known) level(Signal.HEAT_LEFT, R.string.seat_heating_driver, 3)
                if (Signal.HEAT_RIGHT in known) level(Signal.HEAT_RIGHT, R.string.seat_heating_passenger, 3)
                if (!across && Signal.AIR in known) outlets(size(w = FILL, h = 85))
            }
            if (across) outlets(Place(left = edge, right = edge + right + gap, top = 327, h = 85))
            val columns = if (wide) 3 else 2
            val high = if (wide) 176 else (364 - 24) / 3
            grid(columns, 12, 12, Place(right = edge, top = 48, w = right)) {
                if (Signal.AUTO in known) button(Signal.AUTO, Icon.AUTOMATIC, R.string.automatic, high)
                if (Signal.COOL in known) button(Signal.COOL, Icon.COOLING, R.string.cooling, high)
                if (Signal.MAX in known) button(Signal.MAX, Icon.FULL_COOLING, R.string.full_cooling, high)
                if (Signal.LOOP in known) button(Signal.LOOP, Icon.RECIRCULATE, R.string.recirculate, high)
                if (Signal.FRONT in known) button(Signal.FRONT, Icon.FRONT, R.string.front_window, high)
                if (Signal.REAR in known) button(Signal.REAR, Icon.REAR_PLAIN, R.string.rear_window, high)
            }
        }
    }

    private fun Host.outlets(place: Place) = segments(
        place, SignalWords.OUTLETS.map { s(it) }, 23, 18, 14, 72, 12, kit.colors.tile,
    ) { set(Signal.AIR, it) }.live { at = car.int(Signal.AIR, -1) }

    private fun Stack.person(signal: Signal, name: Int, wide: Boolean) = box(size(w = FILL, grow = 1)) {
        plate(kit, kit.colors.tile, 18, kit.colors.edge)
        val step = if (wide) 108 else 76
        fun step(path: String, by: Int, side: Place, says: Int) = box(side) {
            ground(Plate(kit).round(14))
            icon(path, 38, 1.8, place = Place(align = Gravity.CENTER))
            tap("${s(says)}, ${s(name)}") { set(signal, car.warmer(signal, by)) }
        }
        step(Icon.MINUS, -1, Place(left = 8, top = 8, bottom = 8, w = step), R.string.cooler)
        step(Icon.PLUS, 1, Place(right = 8, top = 8, bottom = 8, w = step), R.string.warmer)
        column(Place(align = Gravity.CENTER)) {
            gravity = Gravity.CENTER_HORIZONTAL
            text("", 56, Weight.SEMI, line = 62, side = Label.Side.CENTER).even().live { text = car[signal]?.let { words.degrees(it) } ?: "–" }
            text(s(name), 21, Weight.MEDIUM, kit.colors.muted, 27)
        }
    }

    private fun Stack.level(signal: Signal, name: Int, steps: Int): View {
        val level = put(Level(kit, s(name), steps) { part, done ->
            // The car hears of every step, not only of the last one: the wind follows the finger.
            val value = (part * steps).roundToInt()
            if (done || value != car.int(signal)) set(signal, value)
        }, size(w = FILL, grow = 1))
        level.says = { part -> (part * steps).roundToInt().let { if (it == 0) s(R.string.off) else s(R.string.n_of_m, it, steps) } }
        return level.live { part = car.int(signal) / steps.toFloat() }
    }

    private fun Grid.button(signal: Signal, path: String, name: Int, high: Int) = box(size(h = high)) {
        val icon = icon(path, 38, 1.6, place = at(22, if (high > 130) 22 else 16))
        val label = text(s(name), 24, Weight.SEMI, line = if (high > 130) 32 else 28, lines = if (high > 130) 2 else 1, place = Place(left = 22, right = if (high > 130) 22 else 12, bottom = if (high > 130) 22 else 14)).shrinks()
        plate(kit, 0, 18)
        tap(s(name)) { set(signal, if (car.on(signal)) 0 else 1) }
        live {
            val on = car.on(signal)
            isSelected = on
            plate.fill = if (on) kit.colors.text else kit.colors.tile
            plate.edge = if (on) kit.colors.text else kit.colors.edge
            icon.color = if (on) kit.colors.ground else kit.colors.text
            label.color = icon.color
        }
    }

    companion object {
        val CONTROLS = Signal.entries.filter { it.kind == Signal.Kind.CLIMATE && it !in Signal.EXTRAS || it == Signal.HEAT_LEFT || it == Signal.HEAT_RIGHT }
    }
}

/** Asks once, before the first command goes to the car. */
class AllowPage(home: HomeActivity, private val signal: Signal, private val value: Float, private val allowed: () -> Unit) : Dialog(home) {
    override fun Box.build() = window(860, 446) {
        text(s(R.string.send_this_to_the_car), 40, Weight.SEMI, line = 48, place = Place(left = 42, right = 42, top = 38)).shrinks()
        tile(
            TileStyle(24, 40, 22, 28, 34, 22, 28, 0, 18), Place(left = 42, right = 42, top = 100, h = 106),
            Fact(if (signal.kind == Signal.Kind.CLIMATE) Icon.FAN else Icon.CAR, SignalWords(this@AllowPage).command(signal, value), s(R.string.from_theme_to_car, home.app.themes.name)), kit.colors.ground,
        ).colors(kit.colors.text, if (kit.colors.light) kit.colors.muted else Shop.SOFT)
        text(s(R.string.if_you_allow_it, home.app.themes.name), 24, Weight.REGULAR, line = 33, lines = 2, place = Place(left = 42, right = 42, top = 226))
        button(s(R.string.do_not_send), 26, Place(left = 42, bottom = 42, w = 384, h = 84), 20, kit.colors.ground, kit.colors.text, kit.colors.edge) { home.close(this@AllowPage) }
        button(s(R.string.allow_and_send), 26, Place(right = 42, bottom = 42, w = 380, h = 84), 20, kit.colors.text, kit.colors.ground) {
            home.close(this@AllowPage)
            prefs.mayChange = true
            allowed()
        }
    }
}
