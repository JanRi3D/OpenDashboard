package me.ri3d.dashboard.page

import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.look.Art
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Screen
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.solid
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text

/** The bar at the bottom: home, climate, the user's apps, and the trip or the music. It stays from page to page. */
class Bar(home: HomeActivity) : Page(home) {
    /** The measures of a bar. */
    private class Size(
        val edge: Number, val gap: Number, val round: Number, val homeIcon: Number,
        val step: Number, val degrees: Number, val degreeText: Number, val chevron: Number,
        val tile: Number, val radius: Number, val between: Number, val sign: Number, val grid: Number,
        val places: Int, val title: Number, val titleLine: Number, val sub: Number, val subLine: Number,
    )

    private var size = WIDE

    override fun screen(screen: Screen) = screen

    private val car get() = live.car

    /** The bar shows the trip only where the music has a place of its own above it, and that can be seen. */
    private val atRight: Show
        get() {
            val chosen = showIn(Slot.BAR_RIGHT)
            val page = home.base
            val music = page is HomePage && page.showsMusic && !home.holds(ClimatePage::class.java)
            return if (chosen == Show.TRIP && !music) Show.MUSIC else chosen
        }

    override fun shape() = listOf(
        prefs.layout == Layout.ALL, showIn(Slot.BAR_LEFT), atRight, car.knows(Signal.TEMP_LEFT), car.knows(Signal.HEAT_LEFT), car.knows(Signal.REAR),
        car.knowsAny(ClimatePage.CONTROLS),
        car.knows(Signal.INSIDE), car.knows(Signal.OUTSIDE), Slot.APPS.map { slot -> prefs.slot(slot)?.let { home.thing(it) != null } },
        live.song == null, live.trip == null,
    )

    override fun Box.build() {
        val form = kit.screen.form
        size = when (form) {
            Form.WIDE -> WIDE
            Form.SQUARE -> SQUARE
            Form.COMPACT -> COMPACT
        }
        val size = size
        val high = height(kit.screen).toFloat()
        val middle = (high + 1) / 2
        setBackgroundColor(kit.colors.ground)
        area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
        // Taps beside the buttons do not fall through to the page.
        isClickable = true

        var x = size.edge.toFloat()
        fun next(wide: Number, high: Number = wide): Place = at(x, middle - high.toFloat() / 2, wide, high).also { x += wide.toFloat() }
        fun gap(units: Number) {
            x += units.toFloat()
        }

        fun line() {
            gap(size.gap)
            area(kit.colors.edge, next(1, 48))
            gap(size.gap)
        }

        round(Icon.HOME, size.round, size.homeIcon, s(R.string.home), next(size.round), 1.8) { home.goHome() }
        gap(size.gap)

        if (climate(::next, ::gap)) {
            if (form == Form.COMPACT) gap(26) else line()
        }

        // On narrow screens there is room for three places; without the climate it is enough for more.
        val rest = if (form == Form.WIDE) Float.MAX_VALUE else kit.screen.w - x - (if (form == Form.SQUARE) 467 else 240) - size.tile.toFloat() - size.between.toFloat()
        val count = minOf(5, (rest / (size.tile.toFloat() + size.between.toFloat())).toInt().coerceAtLeast(size.places))
        val slots = Slot.APPS.take(count)
        for (slot in slots) {
            app(slot, next(size.tile))
            gap(size.between)
        }
        box(next(size.tile)) {
            plate(kit, kit.colors.tile, size.radius)
            solid(Icon.GRID, size.grid, place = Place(align = Gravity.CENTER))
            tap(s(R.string.all_apps)) { home.open(AppsPage(home)) }
        }
        if (form == Form.WIDE && Slot.APPS.all { prefs.slot(it) == null }) {
            gap(size.gap)
            val hint = text(s(R.string.tap_a_place), 24, Weight.MEDIUM, kit.colors.muted, place = at(x, middle - 40, h = 80), lines = 2).widest(kit.px(300))
            hint.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            x += hint.measuredWidth / kit.unit
        }
        if (atRight == Show.NOTHING) return
        if (form == Form.COMPACT) gap(26) else line()
        when (atRight) {
            Show.TRIP -> trip(x, middle)
            Show.CLOCK -> clock(x, middle)
            else -> song(x, middle)
        }
    }

    /** The temperature with its two arrows, and the heaters. Returns whether there was anything to show. */
    private fun Box.climate(next: (Number, Number) -> Place, gap: (Number) -> Unit): Boolean {
        val size = size
        val wide = kit.screen.form != Form.COMPACT
        val high = if (wide) 88 else 70
        val show = showIn(Slot.BAR_LEFT)
        if (show == Show.NOTHING) return false
        if (show == Show.OUTSIDE || !car.knowsAny(ClimatePage.CONTROLS)) {
            val signal = if (show == Show.TEMPERATURE && car.knows(Signal.INSIDE)) Signal.INSIDE else Signal.OUTSIDE
            if (!car.knows(signal)) return false
            column(next(if (wide) 120 else 84, high)) {
                gravity = Gravity.CENTER
                text("", size.title, Weight.SEMI, line = size.titleLine, place = size(w = FILL), side = Label.Side.CENTER).even().live {
                    text = car[signal]?.let { words.degrees(it) } ?: "–"
                }
                text(s(if (signal == Signal.INSIDE) R.string.inside else R.string.outside), size.sub, Weight.MEDIUM, kit.colors.muted, size.subLine, size(w = FILL), side = Label.Side.CENTER)
                tap { home.open(CarPage(home)) }
            }
            return true
        }

        fun step(path: String, name: Int, by: Int) = box(next(size.step, high)) {
            plate(kit, 0, 14)
            icon(path, size.chevron, 1.8, kit.colors.muted, Place(align = Gravity.CENTER))
            tap(s(name)) { home.app.sources.change(home, Signal.TEMP_LEFT, car.warmer(Signal.TEMP_LEFT, by).toFloat()) }
        }
        if (car.knows(Signal.TEMP_LEFT)) {
            step(Icon.LEFT, R.string.cooler, -1)
            text("", size.degreeText, Weight.SEMI, place = next(size.degrees, high), side = Label.Side.CENTER).even().apply {
                plate(kit, 0, 14)
                tap(s(R.string.climate)) { home.open(ClimatePage(home)) }
            }.live { text = car[Signal.TEMP_LEFT]?.let { words.degrees(it) } ?: "–" }
            step(Icon.RIGHT, R.string.warmer, 1)
        } else {
            // A manual climate or a heated seat can be available without a temperature setpoint.
            round(Icon.FAN, size.round, size.homeIcon, s(R.string.climate), next(size.round, size.round), 1.8) { home.open(ClimatePage(home)) }
        }
        if (!wide) return true
        // On the narrow bar the heaters are left to the climate page.
        if (kit.screen.form == Form.SQUARE) return true
        val heaters = listOf(Signal.HEAT_LEFT to Icon.SEAT, Signal.REAR to Icon.REAR).filter { car.knows(it.first) }
        for ((i, heater) in heaters.withIndex()) {
            gap(if (i == 0) size.gap else 12)
            val (signal, path) = heater
            box(next(80, 80)) {
                val plate = Plate(kit).round(40)
                ground(plate)
                val icon = icon(path, 38, 1.7, place = Place(align = Gravity.CENTER))
                tap(s(if (signal == Signal.REAR) R.string.rear_window_heating else R.string.seat_heating)) {
                    home.app.sources.change(home, signal, if (car.on(signal)) 0f else if (signal == Signal.REAR) 1f else 2f)
                }
                live {
                    val on = car.on(signal)
                    isSelected = on
                    plate.fill = if (on) kit.colors.text else kit.colors.tile
                    icon.color = if (on) kit.colors.ground else kit.colors.text
                }
            }
        }
        return true
    }

    private fun Box.app(slot: Slot, place: Place) {
        val held = prefs.slot(slot)
        val size = size
        // A place that was left empty on purpose stays empty.
        if (held == "") return
        box(place) {
            val thing = home.thing(held)
            if (thing == null) {
                ground(Plate(kit).round(size.radius).apply {
                    edge = kit.colors.muted
                    dashed = true
                })
                icon(Icon.PLUS, size.tile.toFloat() * 32 / 76, 1.8, place = Place(align = Gravity.CENTER))
                tap(s(R.string.empty_place)) { home.standing { home.open(PickPage(home, slot)) } }
            } else {
                plate(kit, kit.colors.tile, size.radius)
                val large = thing.app != null && thing.app.glyph == null || home.app.things.picture(thing.key) != null || thing.folder != null
                val sign = put(Sign(this@Bar, kit, size.sign.toFloat() * if (large) 53f / 42 else 1f), Place(align = Gravity.CENTER))
                live {
                    val now = home.thing(prefs.slot(slot)) ?: return@live
                    sign.show(now)
                    contentDescription = now.name
                }
                tap(thing.name) { home.thing(prefs.slot(slot))?.let { home.open(it) } }
            }
            setOnLongClickListener {
                home.standing { home.open(PickPage(home, slot)) }
                true
            }
        }
    }

    private fun Box.trip(x: Float, middle: Float) {
        if (live.trip == null) return note(x, middle, Icon.CLOCK, R.string.no_trip_yet, R.string.it_counts_by_itself) { home.open(CarPage(home)) }
        val size = size
        val narrow = kit.screen.form != Form.WIDE
        row(Place(left = x + if (narrow) 0 else 16, right = size.edge, top = middle - 44, h = 88), if (narrow) 12 else 24) {
            fun value(label: () -> String, value: () -> String) = column(size(grow = 1), 2) {
                text("", size.title, Weight.SEMI, line = size.titleLine, place = size(w = FILL)).even().shrinks().live { text = value() }
                text("", size.sub, Weight.MEDIUM, kit.colors.muted, size.subLine, size(w = FILL)).shrinks().live { text = label() }
            }
            value({ s(if (live.trip?.runs == true) R.string.on_the_road else R.string.last_trip) }) { live.trip?.let { words.duration(it.seconds) }.orEmpty() }
            value({ s(R.string.driven) }) { live.trip?.let { words.way(it.km) }.orEmpty() }
            if (!narrow) value({ s(R.string.on_average) }) { live.trip?.let { words.speed(it.average) }.orEmpty() }
            tap(s(R.string.this_trip)) { home.open(CarPage(home)) }
        }
    }

    private fun Box.clock(x: Float, middle: Float) = column(Place(left = x + 16, right = size.edge, top = middle - size.titleLine.toFloat())) {
        text("", size.title, Weight.SEMI, line = size.titleLine, place = size(w = FILL)).even().live { text = words.time(live.clock()) }
        text("", size.sub, Weight.MEDIUM, kit.colors.muted, size.subLine, size(w = FILL)).shrinks().live { text = words.date(live.clock()) }
    }

    /** A sign and two lines, where there is nothing to show yet. */
    private fun Box.note(x: Float, middle: Float, icon: String, title: Int, sub: Int, open: () -> Unit) {
        val size = size
        row(Place(left = x, right = size.edge, top = middle - size.tile.toFloat() / 2, h = size.tile), 18) {
            box(size(size.tile, size.tile)) {
                plate(kit, kit.colors.tile, 12)
                icon(icon, size.tile.toFloat() * 34 / 76, 1.7, place = Place(align = Gravity.CENTER))
            }
            column(size(grow = 1)) {
                text(s(title), size.title.toFloat() * 25 / 30, Weight.SEMI, line = 32 * size.title.toFloat() / 30, place = size(w = FILL)).shrinks()
                text(s(sub), size.sub, Weight.MEDIUM, kit.colors.muted, size.subLine, size(w = FILL)).shrinks()
            }
            tap(s(title), open)
        }
    }

    private fun Box.song(x: Float, middle: Float) {
        val size = size
        val form = kit.screen.form
        if (live.song == null) return note(x, middle, Icon.NOTE, R.string.nothing_is_playing, R.string.open_a_music_app) { home.open(MusicPage(home)) }
        val buttons = if (form == Form.COMPACT) 2 else 3
        val across = size.round.toFloat()
        val between = if (form == Form.COMPACT) 8 else 14
        val room = buttons * across + (buttons - 1) * between
        row(Place(left = x, right = size.edge.toFloat() + room + 24, top = middle - size.tile.toFloat() / 2, h = size.tile), 18) {
            put(Art(kit, 12), size(size.tile, size.tile)).live { picture = live.song?.art }
            if (form == Form.WIDE) column(size(grow = 1)) {
                text("", 25, Weight.SEMI, line = 32, place = size(w = FILL)).live { text = live.song?.title.orEmpty() }
                text("", 21, Weight.MEDIUM, kit.colors.muted, 27, size(w = FILL)).live { text = live.song?.artist.orEmpty() }
            }
            tap(s(R.string.music)) { home.open(MusicPage(home)) }
        }
        val icon = if (form == Form.COMPACT) 27 else 38
        val play = if (form == Form.COMPACT) 28 else 40
        row(Place(right = size.edge, top = middle - across / 2, h = across), between) {
            if (buttons == 3) round(Icon.PREVIOUS, across, icon, s(R.string.previous_track)) { home.app.sources.music.previous() }
            val toggle = box(size(across, across)) { plate(kit, kit.colors.tile, across / 2) }
            val sign = toggle.solid(Icon.PLAY, play, place = Place(align = Gravity.CENTER))
            toggle.tap { home.app.sources.music.toggle() }
            toggle.live {
                val plays = live.song?.playing == true
                sign.path = if (plays) Icon.PAUSE else Icon.PLAY
                contentDescription = s(if (plays) R.string.pause else R.string.play)
            }
            round(Icon.NEXT, across, icon, s(R.string.next_track)) { home.app.sources.music.next() }
        }
    }

    companion object {
        fun height(screen: Screen): Float = if (screen.form == Form.COMPACT) 96f else 132f

        private val WIDE = Size(56, 24, 84, 38, 60, 112, 40, 34, 76, 20, 12, 42, 38, 5, 30, 36, 21, 27)
        private val SQUARE = Size(52, 27, 84, 38, 60, 112, 40, 34, 76, 20, 12, 42, 38, 3, 28, 34, 20, 26)
        private val COMPACT = Size(28, 26, 58, 27, 44, 76, 27, 24, 54, 14, 8, 30, 27, 3, 20, 25, 15, 20)
    }
}
