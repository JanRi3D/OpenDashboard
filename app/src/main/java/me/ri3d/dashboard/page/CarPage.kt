package me.ri3d.dashboard.page

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Strip
import me.ri3d.dashboard.look.SvgPath
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.sized
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.settings.CarDataPage
import kotlin.math.roundToInt

/** Everything about the car. Only what this car tells or lets change is shown. */
class CarPage(home: HomeActivity) : Page(home) {
    enum class Tab(val label: Int) { STATUS(R.string.status), SEATS(R.string.seats), WINDOWS(R.string.windows), LIGHT(R.string.light), MORE(R.string.more) }

    override val bar = true
    var tab = Tab.STATUS
    private val car get() = live.car
    private val names = SignalWords(this)

    private fun tabs() = Tab.entries.filter {
        when (it) {
            Tab.STATUS -> true
            Tab.SEATS -> car.knowsAny(Signal.entries.filter { s -> s.kind == Signal.Kind.SEATS })
            Tab.WINDOWS -> car.knowsAny(OPENINGS)
            Tab.LIGHT -> car.knowsAny(Signal.entries.filter { s -> s.kind == Signal.Kind.LIGHT })
            Tab.MORE -> car.knowsAny(Signal.EXTRAS + HABITS + CAMERAS + Signal.PLACE)
        }
    }

    override fun shape() = listOf(tab, tabs(), Signal.entries.filter { car.knows(it) }, car.hasSource, if (tab == Tab.MORE) PLACES.map { home.app.sources.placeKept(it) } else null)

    private fun set(signal: Signal, value: Int) = home.app.sources.change(home, signal, value.toFloat())

    override fun Box.build() {
        val tabs = tabs()
        if (tab !in tabs) tab = Tab.STATUS
        setBackgroundColor(kit.colors.ground)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 40
        if (tab == Tab.LIGHT) put(Glow(kit), Place(left = 0, right = 0, top = 0, bottom = 0)).live {
            color = car.int(Signal.LIGHT_COLOR, 0xFFB063)
            level = car.int(Signal.LIGHT_LEVEL, 70) / 100f
        }
        when (tab) {
            Tab.STATUS -> status(wide, edge)
            Tab.SEATS -> seats(wide, edge)
            Tab.WINDOWS -> windows(wide, edge)
            Tab.LIGHT -> light(wide, edge)
            Tab.MORE -> more(wide, edge)
        }
        head(this, s(R.string.car), at(edge, 24, h = 72))
        if (tabs.size > 1) segments(
            Place(top = 24, h = 72, align = Gravity.CENTER_HORIZONTAL), tabs.map { s(it.label) }, if (wide) 25 else 23, 20, 16, if (wide) 150 else if (tabs.size > 4) 96 else 120, if (wide) 26 else if (tabs.size > 4) 12 else 18, kit.colors.tile,
        ) {
            tab = tabs[it]
            live.changed()
        }.at = tabs.indexOf(tab)
        row(Place(right = edge, top = 24, h = 72), 12) {
            plate(kit, kit.colors.tile, 18, kit.colors.edge)
            pad(kit, 26, 0, 28, 0)
            icon(Icon.SLIDERS, 28, 1.8)
            text(s(R.string.car_data), 24, Weight.SEMI)
            tap(s(R.string.car_data)) { home.open(CarDataPage(home)) }
        }
    }

    // ---- Status

    private fun Box.status(wide: Boolean, edge: Int) {
        if (!car.hasSource) {
            tile(TileStyle.WIDE, at(edge, 166, 560, 132), Fact(Icon.CAR, s(R.string.connect_your_car), s(R.string.for_speed_and_fuel)) { home.open(ConnectPage(home)) })
            return
        }
        val values = VALUES.filter { car.knows(it) }
        val tyres = Signal.TYRES.filter { car.knows(it) }
        val doors = Signal.DOORS.filter { car.knows(it) }
        val gauge = car.knows(Signal.RANGE) || car.knows(Signal.FUEL)
        if (values.isEmpty() && tyres.isEmpty() && doors.isEmpty() && !gauge) {
            text(s(R.string.car_says_nothing), 28, Weight.REGULAR, kit.colors.muted, 38, Place(left = edge, right = edge, top = 150), lines = 3)
            return
        }
        if (wide) {
            val more = kit.screen.moreW
            if (gauge) gauge(at(56, 164, 330 + more / 6))
            val left = if (gauge) 500 + more / 6 else 56f
            if (tyres.isEmpty() && doors.isEmpty()) scroll(Place(left = left, right = 56, top = 130, bottom = 0)) { grid(2, 56, 0) { for (value in values) value(value) } }
            else {
                scroll(Place(left = left, right = 650 + more / 4, top = 118, bottom = 0)) { checks(tyres, doors, 64) }
                scroll(Place(right = 56, w = 480 + more / 4, top = 130, bottom = 0)) {
                    for (value in values) value(value, value != values[0])
                    warnings()
                }
            }
        } else scroll(Place(left = edge, right = edge, top = 112, bottom = 0)) {
            row(size(w = FILL), 48) {
                gravity = Gravity.TOP
                if (gauge) box(size(w = 330, h = 262)) { gauge(at(0, 20, 330)) }
                column(size(grow = 1)) {
                    for (value in values) value(value, value != values[0])
                    warnings()
                }
            }
            checks(tyres, doors, 64)
            pad(kit, 0, 0, 0, 24)
        }
    }

    private fun Box.gauge(place: Place) = box(place) {
        val range = car.knows(Signal.RANGE)
        text(s(if (range) R.string.range else R.string.fuel), 25, Weight.REGULAR, kit.colors.muted, 32, at(0, 0))
        text("", 116, Weight.SEMI, line = 116, spacing = -.015, place = at(-4, 31.5, FILL)).tail(38, 12).shrinks().live {
            text = if (range) car[Signal.RANGE]?.let { words.distanceNumber(it) }.orEmpty() else car.int(Signal.FUEL).toString()
            unitText = if (range) words.distanceUnit else "%"
        }
        if (!car.knows(Signal.FUEL)) return@box
        put(Strip(kit, kit.colors.edge), Place(left = 0, right = 0, top = 199, h = 5)).live { part = car.int(Signal.FUEL) / 100f }
        if (range) text("", 25, Weight.REGULAR, line = 32, place = at(0, 218)).live { text = s(R.string.percent_fuel, car.int(Signal.FUEL)) }
    }

    private fun Stack.checks(tyres: List<Signal>, doors: List<Signal>, high: Int) {
        for ((title, signals) in listOf(R.string.tyres to tyres, R.string.doors to doors)) {
            if (signals.isEmpty()) continue
            text(s(title), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(top = if (title == R.string.doors && tyres.isNotEmpty()) 28 else 0, bottom = 12, w = FILL))
            grid(2, 56, 0) {
                for ((i, signal) in signals.withIndex()) box(size(h = high)) {
                    if (i > 1) area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
                    row(Place(left = 0, right = 0, top = 0, bottom = 0), 10) {
                        text(s(Facts.name(signal)), 25, Weight.REGULAR, kit.colors.muted, place = size(grow = 1)).shrinks()
                        val icon = icon("", 24, 2.6)
                        val word = text("", 25, Weight.SEMI)
                        live {
                            val bad = car.on(signal)
                            icon.path = if (bad) Icon.WARNING else Icon.CHECK
                            word.text = names.said(signal, if (bad) 2f else 0f)
                        }
                    }
                }
            }
        }
    }

    private fun Host.value(signal: Signal, line: Boolean = true) = entry(names.name(signal).let { if (signal == Signal.RPM) s(R.string.engine) else it }, line) {
        car[signal]?.let { names.value(signal, it) } ?: ("–" to "")
    }

    private fun Host.warnings() = if (!prefs.on("car.warnings", true)) Unit else entry(s(R.string.warnings), true) {
        val warnings = Signal.WARNINGS.filter { car.on(it) }
        val faults = car.int(Signal.FAULTS)
        (if (warnings.isNotEmpty()) warnings.joinToString(", ") { s(Facts.name(it)) } else if (faults > 0) s(R.string.n_faults, faults) else s(R.string.none)) to ""
    }.let { }

    private fun Host.entry(name: String, line: Boolean, value: () -> Pair<String, String>) = box(size(w = FILL, h = 68)) {
        if (line) area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
        row(Place(left = 0, right = 0, top = 5, bottom = 0), 16) {
            text(name, 25, Weight.REGULAR, kit.colors.muted, 38, Place(top = 3))
            text("", 31, Weight.SEMI, line = 38, place = size(grow = 1), side = Label.Side.END).even().tail(22, 7).shrinks().live {
                val (number, unit) = value()
                text = number
                unitText = unit
            }
        }
    }

    // ---- Seats

    private fun Box.seats(wide: Boolean, edge: Int) {
        val driver = listOf(Signal.HEAT_LEFT, Signal.VENT_LEFT, Signal.RUB_LEFT, Signal.PROGRAMME_LEFT)
        val passenger = listOf(Signal.HEAT_RIGHT, Signal.VENT_RIGHT, Signal.RUB_RIGHT, Signal.PROGRAMME_RIGHT)
        val front = listOf(R.string.driver to driver, R.string.passenger to passenger)
        val rear = listOf(
            R.string.rear_left to listOf(Signal.HEAT_RL, Signal.VENT_RL),
            R.string.rear_right to listOf(Signal.HEAT_RR, Signal.VENT_RR),
        )
        val twoRows = rear.any { car.knowsAny(it.second) }
        val more = listOf(Signal.WHEEL, Signal.WARM_ITSELF, Signal.COOL_ITSELF, Signal.ENTRY).filter { car.knows(it) }
        fun Stack.controls(seat: Pair<Int, List<Signal>>, keys: List<Signal> = seat.second) {
            val shown = keys.filter { car.knows(it) }
            if (shown.isEmpty()) return
            text(s(seat.first), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(top = if (childCount > 0) 18 else 0, bottom = if (twoRows) 6 else 12))
            for ((i, signal) in shown.withIndex()) levels(signal, i > 0, seat.second, if (twoRows) 88 else 104)
        }
        scroll(Place(left = edge, right = edge, top = 118, bottom = 0)) {
            grid(if (wide) 3 else 2, if (wide) 64 else 40, 12) {
                // Keep both rows of heating and ventilation together. Massage controls can follow below.
                for ((i, seat) in front.withIndex()) if (car.knowsAny(seat.second) || car.knowsAny(rear[i].second)) column {
                    if (!twoRows) controls(seat) else {
                        controls(seat, seat.second.take(2))
                        controls(rear[i])
                        controls(seat, seat.second.drop(2))
                    }
                }
                if (more.isNotEmpty()) column {
                    text(s(R.string.more_comfort), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(bottom = 12))
                    for ((i, signal) in more.withIndex()) switch(
                        signal, i > 0, 104,
                        when (signal) {
                            Signal.WARM_ITSELF -> s(R.string.below_in_the_car, words.degreesNumber(10f), words.degreeUnit)
                            Signal.COOL_ITSELF -> s(R.string.above_in_the_car, words.degreesNumber(26f), words.degreeUnit)
                            Signal.ENTRY -> s(R.string.seat_moves_back)
                            else -> ""
                        },
                    )
                }
            }
        }
    }

    private fun Stack.levels(signal: Signal, line: Boolean, seat: List<Signal>, height: Int) = box(size(w = FILL, h = height)) {
        if (line) area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
        row(Place(left = 0, right = 0, top = 0, bottom = 0), 18) {
            val (path, name) = when (seat.indexOf(signal)) {
                0 -> Icon.HEAT to R.string.heating
                1 -> Icon.AIR to R.string.cooling
                2 -> Icon.MASSAGE to R.string.massage
                else -> Icon.SLIDERS to R.string.programme
            }
            icon(path, 34, 1.8)
            text(s(name), 26, Weight.SEMI, line = 32, place = size(grow = 1)).shrinks()
            val programme = signal == seat.getOrNull(3)
            segments(size(h = 72), if (programme) listOf("1", "2", "3", "4") else listOf(s(R.string.off), "1", "2", "3"), 24, 19, 15, 78, 8, kit.colors.tile) {
                home.app.sources.change(home, signal, it.toFloat()) {
                    // A translator can need a second request. ADAYO has already set both levels.
                    val other = if (signal == seat[0]) seat[1] else if (signal == seat[1]) seat[0] else null
                    if (it > 0 && other != null && car.on(other)) set(other, 0)
                }
            }.live { at = car.int(signal, -1) }
        }
    }

    private fun Host.switch(signal: Signal, line: Boolean, high: Int, sub: String = "") = box(size(w = FILL, h = high)) {
        if (line) area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
        row(Place(left = 0, right = 0, top = 0, bottom = 0), 20) {
            column(size(grow = 1), 2) {
                text(names.name(signal), 26, Weight.SEMI, line = 32, place = size(w = FILL)).shrinks()
                if (sub.isNotEmpty()) text(sub, 21, Weight.REGULAR, kit.colors.muted, 27, size(w = FILL)).shrinks()
            }
            put(Toggle(kit, 92, 50, 38, kit.colors.muted)).live { on = car.on(signal) }
        }
        tap(names.name(signal)) { set(signal, if (car.on(signal)) 0 else 1) }
        live { isSelected = car.on(signal) }
    }

    // ---- Windows

    private fun Box.windows(wide: Boolean, edge: Int) {
        val windows = Signal.WINDOWS.filter { car.knows(it) }
        val more = kit.screen.moreW / 3
        val three = listOf(R.string.closed, R.string.a_little, R.string.open_state).map { s(it) }
        fun Host.windows() = grid(2, 56, if (wide) 48 else 24) {
            for (window in windows) column {
                text(s(Facts.name(window)), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(bottom = 12))
                segments(size(w = FILL, h = if (wide) 116 else 96), three, if (wide) 28 else 24, 19, 15, if (wide) 180 else 120, 8, kit.colors.tile) { set(window, it) }.live { at = car.int(window, -1) }
            }
        }

        fun Stack.others() {
            var line = false
            fun choice(name: Int, names: List<String>, at: () -> Int, pick: (Int) -> Unit) = box(size(w = FILL, h = 104)) {
                if (line) area(kit.colors.line, Place(left = 0, right = 0, top = 0, h = 1))
                line = true
                row(Place(left = 0, right = 0, top = 0, bottom = 0), 16) {
                    text(s(name), 26, Weight.SEMI, line = 32, place = size(grow = 1)).shrinks()
                    segments(size(h = 72), names, 24, 19, 15, 100, 16, kit.colors.tile, pick = pick).live { this.at = at() }
                }
            }
            if (windows.size > 1) choice(R.string.all_windows, three, { windows.map { car.int(it, -1) }.distinct().singleOrNull() ?: -1 }) { at -> for (window in windows) set(window, at) }
            if (car.knows(Signal.ROOF)) choice(R.string.sunroof, three, { car.int(Signal.ROOF) }) { set(Signal.ROOF, it) }
            if (car.knows(Signal.SHADE)) choice(R.string.sunshade, listOf(three[0], three[2]), { car.int(Signal.SHADE) }) { set(Signal.SHADE, it) }
            if (car.knows(Signal.MIRRORS)) choice(R.string.mirrors, listOf(s(R.string.folded), s(R.string.out)), { car.int(Signal.MIRRORS) }) { set(Signal.MIRRORS, it) }
            if (windows.isNotEmpty() || car.knows(Signal.ROOF) || car.knows(Signal.SHADE)) text(s(R.string.look_before), 21, Weight.REGULAR, kit.colors.muted, 27, Place(top = 6, w = FILL), lines = 2)
        }
        if (wide) {
            box(Place(left = 56, w = 1196 + more * 2, top = 136 + kit.screen.moreH / 2)) { windows() }
            column(Place(right = 56, w = 500 + more, top = 118 + kit.screen.moreH / 2)) { others() }
        } else scroll(Place(left = edge, right = edge, top = 112, bottom = 0)) {
            windows()
            others()
            pad(kit, 0, 0, 0, 24)
        }
    }

    // ---- Light

    private fun Box.light(wide: Boolean, edge: Int) {
        fun Host.head(name: Int) = text(s(name), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(bottom = 12, w = FILL))
        fun Stack.colors() {
            head(R.string.colour)
            val disc = if (wide) 76 else if (kit.screen.form == Form.SQUARE) 70 else 58
            row(size(w = FILL, h = disc)) {
                for ((i, named) in COLORS.withIndex()) {
                    val (name, color) = named
                    if (i > 0) box(size(grow = 1))
                    box(size(disc, disc)) {
                        ground(Plate(kit).round(disc / 2).apply { border = 3f })
                        box(Place(w = disc - 18, h = disc - 18, align = Gravity.CENTER)) { ground(Plate(kit).round(disc / 2 - 9).apply { fill = rgb(color) }) }
                        tap(s(name)) { set(Signal.LIGHT_COLOR, color) }
                    }.live {
                        val on = car.int(Signal.LIGHT_COLOR) == color
                        plate.edge = if (on) kit.colors.text else 0
                        isSelected = on
                    }
                }
            }
            put(Rainbow(kit) { part, _ -> set(Signal.LIGHT_COLOR, Rainbow.color(part) and 0xFFFFFF) }, Place(top = 34, w = FILL, h = 64)).run {
                contentDescription = s(R.string.any_other_colour)
                live { part = Rainbow.part(rgb(car.int(Signal.LIGHT_COLOR, 0xFFB063))) }
            }
        }

        fun Stack.level() {
            if (car.knows(Signal.LIGHT_LEVEL)) {
                head(R.string.brightness)
                put(Level(kit, "", 20) { part, _ -> set(Signal.LIGHT_LEVEL, (part * 100).roundToInt()) }, size(w = FILL, h = 80)).run {
                    contentDescription = s(R.string.brightness)
                    live { part = car.int(Signal.LIGHT_LEVEL) / 100f }
                }
            }
            val places = listOf(Signal.LIGHT_DASH to R.string.dashboard, Signal.LIGHT_DOORS to R.string.doors, Signal.LIGHT_ROOF to R.string.roof).filter { car.knows(it.first) }
            if (places.isEmpty()) return
            text(s(R.string.where), 24, Weight.MEDIUM, kit.colors.muted, 34, Place(top = 18, bottom = 10, w = FILL))
            row(size(w = FILL, h = 76), 12) {
                for ((signal, name) in places) text(s(name), 25, Weight.SEMI, place = size(h = FILL, grow = 1), side = Label.Side.CENTER).shrinks().run {
                    plate(kit, 0, 18)
                    pad(kit, 10)
                    tap(s(name)) { set(signal, if (car.on(signal)) 0 else 1) }
                    live {
                        val on = car.on(signal)
                        isSelected = on
                        color = if (on) kit.colors.ground else kit.colors.text
                        plate.fill = if (on) kit.colors.text else kit.colors.tile
                        plate.edge = if (on) kit.colors.text else kit.colors.edge
                    }
                }
            }
        }

        fun Stack.others() {
            for ((i, signal) in listOf(Signal.LIGHT_MUSIC, Signal.LIGHT_WELCOME, Signal.LIGHT_OUTSIDE).filter { car.knows(it) }.withIndex()) {
                switch(signal, i > 0, if (signal == Signal.LIGHT_WELCOME) 92 else 88, if (signal == Signal.LIGHT_WELCOME) s(R.string.when_you_unlock) else "")
            }
        }
        val top = 290 + kit.screen.moreH / 2
        val more = kit.screen.moreW / 3
        if (wide) {
            if (car.knows(Signal.LIGHT_COLOR)) column(at(56, top, 692 + more)) { colors() }
            column(at(812 + more, top, 488 + more)) { level() }
            column(Place(right = 56, top = top, w = 500 + more)) { others() }
        } else scroll(Place(left = edge, right = edge, top = 220, bottom = 0)) {
            grid(2, 40, 24) {
                if (car.knows(Signal.LIGHT_COLOR)) column { colors() }
                column { level() }
                column { others() }
            }
            pad(kit, 0, 0, 0, 24)
        }
    }

    // ---- More

    /** What is set once and then left alone, and what only does something for a moment. */
    private fun Box.more(wide: Boolean, edge: Int) = scroll(Place(left = edge, right = edge, top = 118, bottom = 0)) {
        fun Stack.title(name: Int) = text(s(name), 24, Weight.MEDIUM, kit.colors.muted, 36, Place(top = if (childCount > 0) 18 else 0, bottom = 12, w = FILL))
        fun Stack.switches(name: Int, signals: List<Signal>) {
            title(name)
            for ((i, signal) in signals.withIndex()) switch(signal, i > 0, 92, HINTS[signal]?.let { s(it) }.orEmpty())
        }
        grid(if (wide) 3 else 2, if (wide) 64 else 40, 24) {
            for ((name, all) in listOf(R.string.climate to Signal.EXTRAS, R.string.locks_and_mirrors to HABITS)) {
                val signals = all.filter { car.knows(it) }
                if (signals.isNotEmpty()) column { switches(name, signals) }
            }
            val cameras = CAMERAS.filter { car.knows(it) }
            if (car.knows(Signal.PLACE) || cameras.isNotEmpty()) column {
                if (car.knows(Signal.PLACE)) {
                    title(R.string.seat_and_mirrors)
                    for (place in PLACES) place(place)
                    text(s(R.string.seat_moves_in_park), 21, Weight.REGULAR, kit.colors.muted, 27, Place(top = 6, w = FILL), lines = 2)
                }
                if (cameras.isNotEmpty()) {
                    title(R.string.cameras)
                    for (signal in cameras) choice(Place(w = FILL, h = 76, bottom = 12), names.name(signal), { car.on(signal) }) { set(signal, 1) }
                }
            }
        }
        pad(kit, 0, 0, 0, 24)
    }

    /** One saved position: to go there, and to keep the one of now instead. */
    private fun Stack.place(place: Int) = row(size(w = FILL, h = 92), 12) {
        val kept = home.app.sources.placeKept(place)
        text(s(R.string.position_n, place), 26, Weight.SEMI, line = 32, place = size(grow = 1)).shrinks()
        if (kept) choice(size(w = 150, h = 68), s(R.string.go_there), { car.int(Signal.PLACE) == place }, "${s(R.string.go_there)}, ${s(R.string.position_n, place)}") { set(Signal.PLACE, place) }
        choice(size(w = 150, h = 68), s(R.string.save), { false }, "${s(R.string.save)}, ${s(R.string.position_n, place)}") {
            val save = {
                home.hint(if (home.app.sources.keepPlace(place)) R.string.position_saved else R.string.no_answer_yet)
                live.changed()
            }
            if (kept) home.open(SurePage(home, s(R.string.replace_position, place), s(R.string.replace_position_about), R.string.replace, save)) else save()
        }
    }

    private fun Host.choice(place: Place, name: String, on: () -> Boolean, says: String = name, pick: () -> Unit) =
        text(name, 24, Weight.SEMI, place = place, side = Label.Side.CENTER).shrinks().run {
            plate(kit, 0, 18)
            pad(kit, 10)
            tap(says, pick)
            live {
                val now = on()
                isSelected = now
                color = if (now) kit.colors.ground else kit.colors.text
                plate.fill = if (now) kit.colors.text else kit.colors.tile
                plate.edge = if (now) kit.colors.text else kit.colors.edge
            }
        }

    /** A dashboard at night, seen from the driver's seat, with the line of light that is being chosen. */
    private class Glow(private val kit: Kit) : View(kit.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        private val area = Rect()
        private var picture: Bitmap? = null
        private var edge = Path()
        private var board = Path()

        var color = 0
            set(value) {
                if (field == value) return
                field = value
                picture = null
                invalidate()
            }
        var level = 0f
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }

        override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
            picture = null
            edge = SvgPath.toPath(EDGE).sized(w / 1920f, kit.unit)
            board = SvgPath.toPath(BOARD).sized(w / 1920f, kit.unit)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(kit.colors.sky)
            paint.style = Paint.Style.FILL
            paint.color = kit.colors.ground
            canvas.drawPath(board, paint)
            canvas.drawRect(0f, kit.of(580), width.toFloat(), height.toFloat(), paint)
            val picture = picture ?: soften().also { picture = it }
            soft.alpha = (255 * level).roundToInt()
            area.set(0, 0, width, kit.px(HIGH))
            canvas.drawBitmap(picture, null, area, soft)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.of(6)
            paint.color = rgb(color).fade(level)
            canvas.drawPath(edge, paint)
        }

        /** The light itself. It is so soft that a quarter of the size is enough, and older chips cannot blur themselves. */
        private fun soften(): Bitmap {
            val scale = 4f
            val out = Bitmap.createBitmap((1920 / scale).toInt(), (HIGH / scale).toInt(), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.scale(1 / scale, 1 / scale)
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            brush.shader = LinearGradient(0f, 180f, 0f, 400f, rgb(color).fade(.34f), rgb(color).fade(0f), Shader.TileMode.CLAMP)
            canvas.drawPath(SvgPath.toPath(BOARD), brush)
            brush.shader = null
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 34f
            brush.color = rgb(color).fade(.55f)
            brush.maskFilter = BlurMaskFilter(44f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(SvgPath.toPath("M-60 231Q960 141 1980 231"), brush)
            return out
        }

        private companion object {
            const val HIGH = 420
            const val EDGE = "M-20 228Q960 145 1940 228"
            const val BOARD = "M0 226Q960 146 1920 226V588H0z"
        }
    }

    companion object {
        /** What stands in the list, in its order. */
        val VALUES = listOf(
            Signal.GEAR, Signal.RPM, Signal.COOLANT, Signal.OIL, Signal.INSIDE, Signal.OUTSIDE, Signal.VOLTAGE, Signal.CHARGE, Signal.USE, Signal.TOTAL,
            Signal.CLIMATE_POWER, Signal.PM25, Signal.TEMP_REAR,
        )
        private val OPENINGS = Signal.WINDOWS + Signal.ROOF + Signal.SHADE + Signal.MIRRORS
        private val HABITS = listOf(Signal.LOCK_DRIVING, Signal.LOCK_AGAIN, Signal.LOCK_SOUND, Signal.RAIN, Signal.MIRRORS_FOLD, Signal.MIRRORS_TILT)
        private val CAMERAS = Signal.entries.filter { it.kind == Signal.Kind.CAMERAS }
        private val PLACES = 1..3
        private val HINTS = mapOf(
            Signal.AQS to R.string.keeps_bad_air_out, Signal.ECO to R.string.saves_energy, Signal.LOCK_DRIVING to R.string.as_soon_as_you_drive,
            Signal.LOCK_AGAIN to R.string.if_no_door_was_opened, Signal.RAIN to R.string.if_it_begins_to_rain, Signal.MIRRORS_FOLD to R.string.when_you_lock,
            Signal.MIRRORS_TILT to R.string.in_reverse_gear,
        )
        private val COLORS = listOf(
            R.string.white to 0xFFF1DC, R.string.amber to 0xFFB063, R.string.red to 0xFF5A4A, R.string.pink to 0xFF6FB1,
            R.string.violet to 0xA98BFF, R.string.blue to 0x5B9DFF, R.string.mint to 0x6FE3CB, R.string.green to 0x7BD977,
        )
    }
}
