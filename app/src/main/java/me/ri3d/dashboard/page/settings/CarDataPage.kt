package me.ri3d.dashboard.page.settings

import android.Manifest
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.live.AdayoWindow
import me.ri3d.dashboard.live.Car
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Source
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.CarPage
import me.ri3d.dashboard.page.ConnectPage
import me.ri3d.dashboard.page.Facts
import me.ri3d.dashboard.page.SignalWords
import me.ri3d.dashboard.page.button
import me.ri3d.dashboard.page.live
import me.ri3d.dashboard.page.part
import me.ri3d.dashboard.page.standing

/** Where the values of the car come from, and what it tells at the moment. */
class CarDataPage(home: HomeActivity) : SettingsPage(home, Section.CAR) {
    private val names = SignalWords(this)

    override fun Stack.actions() {
        if (prefs.obd.isEmpty()) action(s(R.string.add_an_adapter), Icon.PLUS, true) { home.open(ConnectPage(home, ConnectPage.Way.BLUETOOTH)) }
    }

    override fun shape() = prefs.obd.isEmpty()

    override fun Box.content() = columns(
        Column(948f) {
            head(s(R.string.where_it_comes_from))
            column(Place(top = 12, w = FILL), 12) {
                val sources = home.app.sources
                source(Icon.CAR, s(R.string.this_car), s(R.string.through_the_radio), {
                    if (!prefs.radioCar) Status.NONE else if (sources.radioAnswers) Status.CONNECTED else Status.WAITING
                }) { home.open(if (prefs.radioCar) ThisCarPage(home) else ConnectPage(home, ConnectPage.Way.RADIO)) }
                source(Icon.PULSE, s(R.string.obd_adapter), s(R.string.adds_coolant), {
                    if (prefs.obd.isEmpty()) Status.NONE else if (sources.adapterAnswers) Status.CONNECTED else Status.WAITING
                }) { home.open(if (prefs.obd.isEmpty()) ConnectPage(home, ConnectPage.Way.BLUETOOTH) else AdapterPage(home)) }
                source(Icon.POSITION, s(R.string.speed_from_position), s(R.string.if_nothing_else), { if (prefs.gps) Status.ON else Status.OFF }) {
                    if (prefs.gps) use(false) else home.permit(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) { if (it) use(true) else home.hint(R.string.android_does_not_allow_it) }
                }
            }
            note(s(R.string.if_several_know), top = 22)
        },
        Column(540f) {
            head(s(R.string.what_the_car_tells))
            part(size(w = FILL), { tells().map { it.first } }) {
                column(size(w = FILL)) {
                    val rows = tells()
                    if (rows.isEmpty()) note(s(if (live.car.hasSource) R.string.waiting_for_the_car else R.string.nothing_is_connected), top = 6)
                    for ((i, row) in rows.withIndex()) box(size(w = FILL, h = 76)) {
                        area(Shop.DIVIDER, Place(left = 0, right = 0, top = 0, h = 1))
                        row(Place(left = 0, right = 0, top = 1, bottom = 0), 16) {
                            text(row.first, 24, Weight.MEDIUM, kit.colors.muted, place = size(grow = 1)).shrinks()
                            text("", 27, Weight.SEMI, side = Label.Side.END).even().live { text = tells().getOrNull(i)?.second.orEmpty() }
                        }
                    }
                }
            }
        },
    )

    private fun use(gps: Boolean) {
        prefs.gps = gps
        home.app.sources.look()
        live.changed()
    }

    /** Names and values of all that is known. Doors and tyres stand for all of their kind. */
    private fun tells(): List<Pair<String, String>> {
        val car = live.car
        val out = ArrayList<Pair<String, String>>()
        fun add(signals: List<Signal>) {
            // A window that takes orders but does not say where it stands tells nothing.
            for (signal in signals) car[signal]?.takeIf { it >= 0 || signal.kind != Signal.Kind.WINDOWS }?.let { out += names.name(signal) to names.said(signal, it) }
        }
        fun all(name: Int, signals: List<Signal>, fine: Int) {
            if (!car.knowsAny(signals)) return
            val open = signals.filter { car.on(it) }
            out += s(name) to if (open.isEmpty()) s(fine) else open.joinToString(", ") { s(Facts.name(it)) }
        }
        add(FIRST)
        all(R.string.doors, Signal.DOORS, R.string.closed)
        add(THEN)
        all(R.string.tyres, Signal.TYRES, R.string.ok)
        all(R.string.warnings, Signal.WARNINGS, R.string.none)
        add(Signal.entries - (FIRST + THEN + Signal.DOORS + Signal.TYRES + Signal.WARNINGS + Signal.SENSORS + Signal.AHEAD + Signal.PARKING).toSet() - Signal.entries.filter { it.kind == Signal.Kind.CAMERAS }.toSet())
        return out
    }

    private enum class Status(val label: Int, val fine: Boolean) {
        NONE(R.string.not_connected, false), WAITING(R.string.no_answer_yet, false), CONNECTED(R.string.connected, true), OFF(R.string.off, false), ON(R.string.on, true)
    }

    private fun Stack.source(icon: String, title: String, sub: String, status: () -> Status, open: () -> Unit) = row(size(w = FILL, h = 116), 24) {
        plate(kit, kit.colors.ground, 22, kit.colors.edge)
        pad(kit, 28, 0)
        icon(icon, 38, 1.6)
        // On half of a narrow screen the state takes the place of the explanation.
        val tight = home.form == Form.SQUARE
        column(size(grow = 1)) {
            text(title, 28, Weight.SEMI, line = 34, place = size(w = FILL)).shrinks()
            text(sub, 22, Weight.MEDIUM, kit.colors.muted, 28, size(w = FILL)).shrinks().run { if (tight) live { text = s(status().label) } }
        }
        row(size(), 12) {
            val check = icon(Icon.CHECK, 26, 2.6)
            val label = text("", 22, Weight.SEMI, line = 28)
            val chevron = icon(Icon.RIGHT, 28, 2.2)
            live {
                val now = status()
                check.shown = now == Status.CONNECTED
                label.text = if (tight) "" else s(now.label)
                label.color = if (now.fine) kit.colors.text else kit.colors.muted
                chevron.color = label.color
            }
        }
        tap("$title, $sub", open)
    }

    companion object {
        private val FIRST = listOf(Signal.SPEED, Signal.RANGE, Signal.FUEL, Signal.GEAR, Signal.INSIDE, Signal.OUTSIDE)
        private val THEN = listOf(Signal.RPM, Signal.COOLANT, Signal.OIL, Signal.VOLTAGE, Signal.USE, Signal.TOTAL)
    }
}

/** What belongs to one source: whether it answers, and a tick for each value the pages take from it. */
abstract class SourcePage(home: HomeActivity, private val source: Source) : SettingsPage(home, Section.CAR) {
    protected val names = SignalWords(this)

    protected val signals: List<Signal>
        get() = live.car.said(source).keys.filter { !it.changes && it !in Signal.SENSORS && it !in Signal.AHEAD && it != Signal.PARKING && it !in Signal.WARNINGS && it !in Signal.DOORS && it !in Signal.TYRES }.sorted()

    override fun shape(): Any? = signals

    override fun Stack.actions() {
        action(s(R.string.back_to_all_sources), Icon.BACK) { home.back() }
    }

    protected fun Stack.ticks(signals: List<Signal>) {
        for (signal in signals) ticked(
            if (signal == Signal.RPM && source == Source.RADIO) s(R.string.engine) else names.name(signal),
            { live.car.said(source)[signal]?.let { names.said(signal, it) }.orEmpty() },
            { live.car.allowed(source, signal) },
        ) { on ->
            prefs.turn("from.$source.${signal.key}", on)
            // One value comes from one source: what is not taken from here comes from the other.
            val other = if (source == Source.OBD) Source.RADIO else Source.OBD
            if (live.car.said(other)[signal] != null) prefs.turn("from.$other.${signal.key}", !on)
        }
    }
}

/** The connection through the radio itself. */
class ThisCarPage(home: HomeActivity) : SourcePage(home, Source.RADIO) {
    override val title get() = s(R.string.this_car)

    override fun Box.content() = columns(
        Column(1f) {
            val sources = home.app.sources
            head(s(R.string.connection))
            entry(s(R.string.through_the_radio_short), " ") {
                icon(Icon.CHECK, 34, 2.6).live { shown = sources.radioAnswers }
            }.live { sub.text = s(if (sources.radioAnswers) R.string.connected_no_adapter else R.string.no_answer_yet) }
            sources.canReader?.let { read ->
                more(s(R.string.can_reader), s(R.string.can_read_only)) {
                    home.standing { home.open(CanReaderPage(home, read)) }
                }
            }
            more(s(R.string.try_what_works), " ") { home.standing { home.open(CarCheckPage(home)) } }.live {
                val all = CarCheckPage.tries(live.car)
                sub.text = if (all.isEmpty()) s(R.string.the_car_offers_nothing) else s(R.string.n_of_m_tried, all.count { prefs.checked(it.signal) != null }, all.size)
            }
            switch(s(R.string.ask_the_car_first), s(R.string.before_an_adapter), on = { prefs.radioFirst }) { prefs.radioFirst = it }
            sources.climateWindow?.let { window ->
                switch(s(R.string.climate_window), " ", on = { window.state == AdayoWindow.State.ON }) { on -> window.use(on) { live.changed() } }.live {
                    sub.text = s(
                        when (window.state) {
                            AdayoWindow.State.OFF -> R.string.climate_window_off
                            AdayoWindow.State.CLOSED -> R.string.climate_window_closed
                            else -> R.string.climate_window_on
                        },
                    )
                }
            }
            danger(s(R.string.disconnect), icon = Icon.CROSS) {
                // Without this app, nobody else shows the climate.
                sources.climateWindow?.use(true) { }
                prefs.radioCar = false
                sources.look()
                home.back()
            }
        },
        Column(1f) {
            head(s(R.string.what_may_change))
            for ((kind, label) in KINDS) switch(s(label), high = 84, on = { prefs.on("may.$kind", true) }) { prefs.turn("may.$kind", it) }
            note(s(R.string.can_driving), 20, 27, 18)
            note(s(R.string.safety_only_shown), 20, 27, 18)
        },
        Column(1f) {
            head(s(R.string.tick_what_shows))
            ticks(signals.filter { it in CarPage.VALUES })
            if (live.car.said(Source.RADIO).keys.any { it in Signal.WARNINGS }) ticked(s(R.string.warnings), {
                Signal.WARNINGS.filter { live.car.on(it) }.joinToString(", ") { s(Facts.name(it)) }.ifEmpty { s(R.string.none) }
            }, { prefs.on("car.warnings", true) }) { prefs.turn("car.warnings", it) }
        },
    )

    private companion object {
        val KINDS = listOf(
            Signal.Kind.CLIMATE to R.string.climate, Signal.Kind.SEATS to R.string.seats_and_wheel, Signal.Kind.LIGHT to R.string.light_in_the_cabin,
            Signal.Kind.WINDOWS to R.string.windows_and_sunroof, Signal.Kind.MIRRORS to R.string.mirrors, Signal.Kind.LOCKS to R.string.locks,
            Signal.Kind.CAMERAS to R.string.cameras,
        )
    }
}

/** An OBD adapter: which one, and what it may add. */
class AdapterPage(home: HomeActivity) : SourcePage(home, Source.OBD) {
    override val title get() = s(R.string.obd_adapter)

    override fun shape() = signals to prefs.obd

    override fun Box.content() {
        val signals = signals
        val half = minOf(signals.size, maxOf(5, (signals.size + 1) / 2))
        columns(
            Column(1f) {
                val sources = home.app.sources
                head(s(R.string.adapter))
                entry(prefs.obdName.ifEmpty { s(R.string.obd_adapter) }, " ") {
                    icon(Icon.CHECK, 34, 2.6).live { shown = sources.adapterAnswers }
                }.live {
                    val way = s(if (prefs.obd.startsWith("ip:")) R.string.wifi else R.string.bluetooth)
                    sub.text = s(if (sources.adapterAnswers) R.string.way_connected else R.string.way_no_answer, way)
                }
                switch(s(R.string.ask_this_one_first), s(R.string.for_everything), on = { !prefs.radioFirst }) { prefs.radioFirst = !it }
                more(s(R.string.choose_another_adapter), s(R.string.bluetooth_or_wifi)) { home.open(AdaptersPage(home)) }
                danger(s(R.string.disconnect), icon = Icon.CROSS) {
                    prefs.obd = ""
                    prefs.obdName = ""
                    sources.look()
                    home.back()
                }
                note(s(R.string.only_reads_here), 20, 27, 18)
            },
            Column(1f) {
                head(s(R.string.tick_what_shows))
                if (signals.isEmpty()) note(s(R.string.waiting_for_the_adapter), top = 6)
                ticks(signals.take(half))
            },
            Column(1f) {
                if (wide) box(size(h = 46))
                ticks(signals.drop(half))
            },
        )
    }
}

/** Whether something in the car did what it was told, as the user has seen it; null as long as nobody looked. */
fun Prefs.checked(signal: Signal): Boolean? = store.getString("check.${signal.key}", null)?.let { it == "yes" }

/** Tries together with the user which commands this car follows. */
class CarCheckPage(home: HomeActivity) : SettingsPage(home, Section.CAR) {
    /** One thing to try: what is sent, and what to look for. [other] is a different value, for a car that has this one already. */
    class Try(val signal: Signal, val name: Int, val value: Float, val question: Int, val other: Float = 0f)

    private val names = SignalWords(this)
    private val tries = tries(live.car)
    private var at: Try? = null
    /** Whether the one at hand has been sent. Things that move wait for a tap of their own. */
    private var sent = false
    /** What it was sent. */
    private var said = 0f

    override val title get() = s(R.string.try_what_works)

    override fun shape() = listOf(at, sent, tries.map { prefs.checked(it.signal) })

    override fun Stack.actions() {
        action(s(R.string.back_to_this_car), Icon.BACK) { home.back() }
    }

    private fun begin(next: Try?, send: Boolean) {
        at = next
        sent = false
        if (next != null && send) send() else live.changed()
    }

    private fun send() {
        val now = at ?: return
        home.standing {
            // What is so already would prove nothing: it goes away from there, and comes back before one's eyes.
            // Not the windows, though. Somebody could have a hand in there.
            val already = live.car.said(Source.RADIO)[now.signal] == now.value && now.signal.kind != Signal.Kind.WINDOWS
            val first = if (already) now.other else now.value
            home.app.sources.change(home, now.signal, first, checking = true) {
                sent = true
                said = first
                live.changed()
                if (already) home.window.decorView.postDelayed({
                    // A reset is also a test. Keep showing the first request if a stop is no longer confirmed.
                    home.app.sources.change(home, now.signal, now.value, checking = true) {
                        if (at === now) said = now.value
                    }
                }, 1500)
            }
        }
    }

    private fun answer(works: Boolean) {
        val now = at ?: return
        prefs.put("check.${now.signal.key}", if (works) "yes" else "no")
        val next = (tries.drop(tries.indexOf(now) + 1) + tries).find { prefs.checked(it.signal) == null }
        begin(next, next != null && next.signal.kind != Signal.Kind.WINDOWS && next.signal.kind != Signal.Kind.MIRRORS)
    }

    override fun Box.content() {
        // On one column the question stands above the list, where it can be seen.
        if (home.form == Form.COMPACT) columns(question(), list()) else columns(list(), question())
    }

    private fun list() = Column(560f) {
            head(s(R.string.tap_one_to_try))
            column(Place(top = 2, w = FILL), 2) {
                for (one in tries) row(size(w = FILL, h = 53), 16) {
                    val now = one === at
                    val known = prefs.checked(one.signal)
                    plate(kit, if (now) kit.colors.text else 0, 14)
                    pad(kit, 20, 0)
                    val ink = if (now) kit.colors.ground else if (known != null) kit.colors.text else kit.colors.muted
                    text(s(one.name), 24, Weight.SEMI, ink, place = size(grow = 1)).shrinks()
                    val state = if (known == true) R.string.works else if (known == false) R.string.not_in_this_car else if (now) R.string.now else 0
                    if (state != 0) text(s(state), 21, Weight.MEDIUM, ink.fade(0.8f))
                    tap(s(one.name)) { begin(one, true) }
                }
            }
            if (tries.isEmpty()) note(s(R.string.the_car_offers_nothing))
    }

    private fun question() = Column(928f) {
            box(Place(top = 20, w = FILL, h = when (home.form) {
                Form.WIDE -> 576 + kit.screen.moreH
                Form.SQUARE -> 570
                Form.COMPACT -> 470
            })) {
                plate(kit, kit.colors.ground, 32, kit.colors.edge)
                val done = at == null && tries.isNotEmpty() && tries.all { prefs.checked(it.signal) != null }
                panel(at, done)
            }
    }

    private fun Box.panel(now: Try?, done: Boolean) {
        val pad = if (wide) 46 else 32
        column(Place(left = pad, right = pad, top = 42)) {
            if (now != null && sent) text("", 24, Weight.REGULAR, kit.colors.muted, 32, Place(bottom = 16, w = FILL), lines = 2).live {
                val answer = live.car.said(Source.RADIO)[now.signal]
                text = s(R.string.was_sent, spoken(now.signal, said, true)) + " " +
                    if (answer == null || answer < 0) s(R.string.car_does_not_answer) else s(R.string.car_answers, spoken(now.signal, answer, false))
            }
            val headline = if (done) s(R.string.that_was_everything) else if (now == null) s(R.string.try_together) else if (sent) s(now.question, words.degrees(now.value)) else s(now.name)
            text(headline, if (wide) 60 else 44, Weight.SEMI, line = if (wide) 70 else 52, spacing = -.01, place = size(w = FILL), lines = 2)
            if (done) note(s(R.string.n_of_m_work, tries.count { prefs.checked(it.signal) == true }, tries.size), 26, 36, 14)
        }
        column(Place(left = pad, right = pad, bottom = 46), 26) {
            if (!done) text(s(R.string.only_while_standing_ignition), 22, Weight.REGULAR, kit.colors.muted, 30, size(w = FILL), lines = 3)
            // Three answers do not fit beside each other in half of a narrow screen.
            val tight = home.form == Form.SQUARE
            grid(if (tight && !done && sent) 2 else if (!done && sent) 3 else 1, 12, 12) {
                fun choice(name: Int, main: Boolean, tap: () -> Unit) = button(
                    s(name), 26, size(h = if (tight) 80 else 96), 20, if (main) kit.colors.text else kit.colors.ground, if (main) kit.colors.ground else kit.colors.text, if (main) 0 else kit.colors.edge, tap = tap,
                )
                when {
                    done -> choice(R.string.back_to_this_car, true) { home.back() }
                    now == null -> choice(R.string.begin, true) { begin(tries.find { prefs.checked(it.signal) == null } ?: tries.firstOrNull(), true) }
                    !sent -> choice(R.string.send_it, true) { send() }
                    else -> {
                        choice(R.string.yes_it_works, true) { answer(true) }
                        choice(R.string.no, false) { answer(false) }
                        choice(R.string.send_it_again, false) { send() }
                    }
                }
            }
        }
    }

    /** "Level 1", "22°", "On": as it stands at the beginning of a sentence or inside of it. */
    private fun spoken(signal: Signal, value: Float, begins: Boolean): String {
        val text = when (signal) {
            Signal.TEMP_LEFT -> words.degrees(value)
            Signal.FAN, Signal.HEAT_LEFT, Signal.VENT_LEFT -> return if (value < 1) lower(s(R.string.off), begins) else s(if (begins) R.string.level_n else R.string.level_n_inside, value.toInt())
            Signal.LIGHT_COLOR -> if (value.toInt() == BLUE) s(R.string.blue) else names.said(signal, value)
            Signal.WINDOW_FL, Signal.ROOF -> s(if (value < 1) R.string.closed else if (value < 2) R.string.a_little_open else R.string.open_state)
            else -> names.said(signal, value)
        }
        return lower(text, begins)
    }

    private fun lower(text: String, begins: Boolean) = if (begins) text else text.replaceFirstChar { it.lowercase(words.locale) }

    companion object {
        private const val BLUE = 0x5B9DFF
        private const val WHITE = 0xFFF1DC

        private val ALL = listOf(
            Try(Signal.TEMP_LEFT, R.string.temperature, 22f, R.string.ask_temperature, 23f),
            Try(Signal.FAN, R.string.fan, 3f, R.string.ask_fan, 1f),
            Try(Signal.COOL, R.string.cooling, 1f, R.string.ask_cooling),
            Try(Signal.HEAT_LEFT, R.string.drivers_seat_heating, 1f, R.string.ask_seat_heating),
            Try(Signal.VENT_LEFT, R.string.drivers_seat_cooling, 1f, R.string.ask_seat_cooling),
            Try(Signal.WHEEL, R.string.steering_wheel_heating, 1f, R.string.ask_wheel),
            Try(Signal.REAR, R.string.rear_window_heating, 1f, R.string.ask_rear_window),
            Try(Signal.WINDOW_FL, R.string.drivers_window, 1f, R.string.ask_window),
            Try(Signal.ROOF, R.string.sunroof, 1f, R.string.ask_roof),
            Try(Signal.SHADE, R.string.sunshade, 1f, R.string.ask_shade),
            Try(Signal.MIRRORS, R.string.mirrors, 0f, R.string.ask_mirrors, 1f),
            Try(Signal.LIGHT_COLOR, R.string.light_in_the_cabin, BLUE.toFloat(), R.string.ask_light, WHITE.toFloat()),
            Try(Signal.LIGHT_MUSIC, R.string.light_with_music, 1f, R.string.ask_music),
        )

        /** What this car offers, whether it was found to work or not. */
        fun tries(car: Car) = ALL.filter { it.signal in car.said(Source.RADIO) }
    }
}
