package me.ri3d.dashboard.page

import android.graphics.Color
import android.view.Gravity
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Song
import me.ri3d.dashboard.look.Art
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.Dial
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.IconView
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Screen
import me.ri3d.dashboard.look.Strip
import me.ri3d.dashboard.look.Ticks
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.look.ring
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.solid
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.settings.GeneralPage
import me.ri3d.dashboard.page.settings.PlacesPage
import me.ri3d.dashboard.page.settings.ProfilesPage
import me.ri3d.dashboard.page.settings.WeatherPage

/** The home screen, in the arrangement the user has chosen. */
class HomePage(home: HomeActivity) : Page(home) {
    /** The measures of the large part on the left: the clock or the speed, and the main button. */
    private class Sky(
        val w: Float, val edge: Float, val date: Float, val dateTop: Float, val phone: Float,
        val clock: Float, val clockLeft: Float, val clockTop: Float,
        val time: Float, val timeLine: Float, val timeTop: Float, val timeGap: Float,
        val speed: Float, val speedLeft: Float, val speedTop: Float, val unit: Float, val unitGap: Float,
        val steps: Int, val tickBottom: Float, val tick: Float, val tall: Float,
        val goTop: Float, val goHigh: Float, val goRadius: Float, val goIcon: Float, val goGap: Float, val goText: Float, val goArrow: Float,
        val warn: Float, val warnTop: Float, val warnLeft: Float, val warnTitle: Float, val warnTitleTop: Float,
        val warnSub: Float, val warnSubTop: Float, val check: Float,
    )

    override val bar = true
    private val facts = Facts(this)

    override fun screen(screen: Screen) = screen
    private val car get() = live.car
    private val wide get() = home.form == Form.WIDE

    /** Narrow screens have one arrangement of their own. */
    private val layout get() = if (wide) prefs.layout else Layout.LARGE

    /** Whether the music has a place above the bar. */
    val showsMusic get() = layout == Layout.ALL && showIn(Slot.SIDE) == Show.MUSIC

    private val warns get() = live.warning != null

    /** The large place shows the speed, not the time. */
    private val speeds: Boolean
        get() = car.knows(Signal.SPEED) && when (showIn(Slot.SKY)) {
            Show.SPEED -> true
            Show.CLOCK, Show.RANGE -> false
            else -> layout == Layout.SCALE || layout == Layout.ROUND || car.moves || !prefs.parkedClock
        }

    /** What stands in the upper middle: the next turn takes the place of the weather. */
    private val turns get() = live.route != null

    private val most get() = if (prefs.miles) 140 else 200

    override fun look(): Look = home.app.look().let { if (warns) Look(Looks.WARNING, it.accent) else it }

    override fun shape() = listOf(
        layout, warns, speeds, turns, live.autoRuns, prefs.miles, live.phone != null && prefs.showPhone, car.hasSource,
        listOf(Slot.SKY, Slot.UPPER, Slot.LEFT, Slot.RIGHT, Slot.SIDE).map { showIn(it) }, prefs.slot(Slot.GO), prefs.lastApp,
        facts.weatherOn, live.weather == null, live.song?.radio, live.song?.length == 0, live.song?.list?.size, live.trip == null,
        car.knows(Signal.RANGE), car.knows(Signal.FUEL), Slot.APPS.all { prefs.slot(it) == null },
    )

    override fun Box.build() {
        setBackgroundColor(kit.colors.ground)
        when (kit.screen.form) {
            Form.SQUARE -> narrow(SQUARE, 832f, 408f, 24f, 80f, 116f, 138f, 12f, TileStyle.SQUARE, 26, 30)
            Form.COMPACT -> narrow(COMPACT, 522f, 254f, 14f, 53f, 77f, 90f, 8f, TileStyle.COMPACT, 19, 22)
            Form.WIDE -> when (layout) {
                Layout.ALL -> allInOne()
                Layout.LARGE -> large()
                Layout.SCALE -> scale()
                Layout.ROUND -> dial()
            }
        }
    }

    // ---- The arrangements

    private fun Box.allInOne() {
        val more = kit.screen.moreW
        val down = kit.screen.moreH
        val shift = more / 3
        sky(ALL, ALL.w + shift)

        val left = 792 + shift
        val room = 480 + more - shift
        val upper = showIn(Slot.UPPER)
        if (turns) turn(left, 28 + down / 2, room) else block(upper, left, 28 + down / 2, room)

        val lower = listOf(showIn(Slot.LEFT), showIn(Slot.RIGHT).let { if (turns && upper == Show.WEATHER) Show.WEATHER else it })
            .filter { it != Show.NOTHING }.distinct()
        val top = 416 + down
        when {
            lower.isEmpty() -> Unit
            !car.hasSource && lower.all { it in FROM_CAR } -> tile(TileStyle.WIDE, at(left, top, room, 132), facts.of(Show.RANGE))
            lower.size == 1 -> tile(TileStyle.WIDE, at(left, top, room, 132), facts.of(lower[0])).live { show(facts.of(lower[0])) }
            else -> {
                val half = (room - 16) / 2
                for ((i, show) in lower.withIndex()) small(at(left + i * (half + 16), top, half, 132), show)
            }
        }

        buttons(Place(right = 56, top = 28, w = 536, h = 80), 16, 20)
        val side = showIn(Slot.SIDE)
        if (side == Show.MUSIC) music(1328 + more) else if (side != Show.NOTHING) block(side, 1328 + more, 136 + down / 2, 536f)
    }

    private fun Box.large() {
        val more = kit.screen.moreW
        sky(LARGE, LARGE.w + more * 2 / 3)
        val w = 568 + more / 3
        buttons(Place(right = 56, top = 28, w = w, h = 80), 14, 20)
        three(Place(right = 56, w = w), 124f, 133f, 14f, TileStyle.LARGE)
    }

    /** The two narrow forms: like the large arrangement, with less beside it. */
    private fun Box.narrow(sky: Sky, left: Float, w: Float, top: Float, high: Float, tiles: Float, tileHigh: Float, gap: Float, style: TileStyle, text: Int, icon: Int) {
        val more = kit.screen.moreW
        sky(sky, sky.w + more * 2 / 3)
        val place = Place(right = kit.screen.form.w - left - w, w = w + more / 3)
        button(
            s(R.string.settings), text, Place(right = place.right, w = place.w, top = top, h = high), style.radius, kit.colors.tile, kit.colors.text, kit.colors.edge,
            Icon.GEAR, icon, 1.8, if (kit.screen.form == Form.COMPACT) 10 else 16,
        ) { home.open(GeneralPage(home)) }
        three(place, tiles, tileHigh, gap, style)
    }

    /** Three tiles, one above the other. On higher screens they grow. */
    private fun Box.three(place: Place, top: Float, high: Float, gap: Float, style: TileStyle) {
        val tall = high + kit.screen.moreH / 3
        val shows = listOf(
            showIn(Slot.LEFT), showIn(Slot.UPPER),
            if (turns) Show.TURN else showIn(Slot.RIGHT).let { if (!car.hasSource && it in FROM_CAR) null else it },
        )
        val roomy = Facts(this@HomePage, true)
        for ((i, show) in shows.withIndex()) {
            fun fact(): Fact = when {
                show != null -> roomy.of(show)
                Slot.APPS.all { prefs.slot(it) == null } -> Fact(Icon.SQUARES, s(R.string.choose_your_apps), s(R.string.five_places)) { home.open(PlacesPage(home)) }
                else -> roomy.of(Show.MUSIC)
            }
            if (show == Show.NOTHING) continue
            tile(style, Place(right = place.right, w = place.w, top = top + i * (tall + gap), h = tall), fact()).live { show(fact()) }
        }
    }

    private fun Box.scale() {
        setBackgroundColor(kit.colors.sky)
        val more = kit.screen.moreW
        val half = kit.screen.moreH / 2
        val down = kit.screen.moreH
        header(speeds || warns)
        if (warns) warning(135f, 56f, 150 + half, 225f, 104f, 109f, 136 + half, 40f, 54f, 245 + half)
        when {
            !speeds -> if (!warns) {
                sizedClock(300f, at(46, 142 + half))
                if (!car.hasSource) tile(TileStyle.WAY, Place(right = 56, w = 560, top = 150 + half, h = 130), facts.of(Show.RANGE))
            }
            else -> {
                if (!warns) text("", 220, Weight.SEMI, line = 176, spacing = -.02, place = at(46, 132 + half)).even().tail(40, 14).live {
                    text = words.speedNumber(car.speed).toString()
                    unitText = words.speedUnit
                }
                val right = 1864 + more
                val most = most
                put(Ticks(kit, most, 10, 56f, right, 62f, 32f, 58f), Place(left = 0, right = 0, top = 330 + half, h = 66)).live { part = part() }
                for (speed in 0..most step 20) {
                    val x = 56 + (right - 56) * speed / most
                    val side = if (speed == 0) Label.Side.START else if (speed == most) Label.Side.END else Label.Side.CENTER
                    val left = if (speed == 0) x else if (speed == most) x - 80 else x - 40
                    text(speed.toString(), 22, Weight.MEDIUM, kit.colors.muted, 26, at(left, 404 + half, 80), side = side)
                }
                if (turns && !warns) turnBlock(at(790 + more / 2, 150 + half), 124, 32, 92, 74, 41, 14, 44)
                if (!warns) range(Place(right = 56, w = 400, top = 150 + half, h = 155))
            }
        }
        pill(Place(left = 56, top = 460 + down, h = 100), 46, 21, 38, 38, 44)
    }

    private fun Box.dial() {
        setBackgroundColor(kit.colors.sky)
        val half = kit.screen.moreH / 2
        val down = kit.screen.moreH
        val middle = 960 + kit.screen.moreW / 2
        header(speeds || warns)
        if (!speeds) sizedClock(300f, at(middle - 400, 196 + half, 800), Label.Side.CENTER)
        else {
            put(Dial(kit, most, 20), at(middle - 360, 110 + half, 720, 360 + Dial.FOOT)).live { part = part() }
            text("", 236, Weight.SEMI, line = 190, spacing = -.02, place = at(middle - 300, 270 + half, 600), side = Label.Side.CENTER).even()
                .live { text = words.speedNumber(car.speed).toString() }
            text(words.speedUnit, 32, Weight.MEDIUM, kit.colors.muted, 38, at(middle - 300, 480 + half, 600), side = Label.Side.CENTER)
        }
        when {
            warns -> warning(81f, 56f, 198 + half, 171f, 62f, 65f, 190 + half, 24f, 32f, 255 + half)
            turns -> turnBlock(at(56, 196 + half), 112, 29, 84, 67, 38, 13, 40)
        }
        if (warns) Unit
        else if (car.hasSource) range(Place(right = 56, w = 400, top = 396 + down, h = 155))
        else tile(TileStyle.WAY, Place(right = 56, w = 500, top = 426 + down, h = 130), facts.of(Show.RANGE))
        pill(Place(left = 56, top = 452 + down, h = 104), 43, 20, 36, 0, 41)
    }

    // ---- The large part on the left

    private fun Box.sky(style: Sky, w: Float) = box(Place(left = 0, top = 0, bottom = 0, w = w)) {
        setBackgroundColor(kit.colors.sky)
        val half = kit.screen.moreH / 2
        val down = kit.screen.moreH
        val short = kit.screen.form == Form.COMPACT
        val room = w - 2 * style.edge
        val small = speeds || warns || showIn(Slot.SKY) == Show.RANGE && car.knows(Signal.RANGE)
        if (small) row(at(style.edge, style.timeTop, h = style.timeLine), style.timeGap) {
            time(style.time, style.timeLine)
            second(style.date, short)
        } else second(style.date, short, at(style.edge, style.dateTop))
        if (live.phone != null && prefs.showPhone) phone(Place(right = style.edge, top = style.dateTop), style.date, style.phone)

        val line = style.clock * .8f
        when {
            warns -> warning(
                style.warn, style.edge, style.warnTop + half, style.warnLeft, style.warnTitle, style.warnTitle * 1.05f, style.warnTitleTop + half,
                style.warnSub, style.warnSub * 1.35f, style.warnSubTop + half,
            )
            small -> {
                val shows = !speeds
                val label = text("", style.speed, Weight.SEMI, line = style.speed * .8f, spacing = -.025, place = at(style.speedLeft, style.speedTop + half, room))
                    .even().tail(style.unit, style.unitGap)
                label.live {
                    text = if (shows) car[Signal.RANGE]?.let { words.distanceNumber(it) } ?: "–" else words.speedNumber(car.speed).toString()
                    unitText = if (shows) words.distanceUnit else words.speedUnit
                }
                val bottom = style.tickBottom + half
                val high = style.tall + 4
                put(Ticks(kit, style.steps, 5, style.edge, style.edge + room, high - 2, style.tick, style.tall), at(0, bottom - high + 2, w, high)).live {
                    part = if (shows) (car[Signal.FUEL] ?: 0f) / 100 else part()
                }
            }
            else -> clock(style.clock, line, at(style.clockLeft, style.clockTop + half, w - style.clockLeft))
        }
        main(at(style.edge, style.goTop + down, room, style.goHigh), style.goRadius, style.goIcon, style.goGap, style.goText, style.goArrow, style.check, 0)
    }

    private fun part(): Float = words.speedNumber(car.speed) / most.toFloat()

    private fun Host.time(size: Number, line: Number) = text("", size, Weight.SEMI, line = line).even().live { text = words.time(live.clock()) }

    /** The date; in its place the speed, while the car warns. */
    private fun Host.second(size: Number, short: Boolean, place: Place = Place()) = text("", size, Weight.MEDIUM, kit.colors.muted, place = place).live {
        text = if (warns && car.knows(Signal.SPEED)) words.speed(car.speed) else words.date(live.clock(), short)
    }

    private fun Box.sizedClock(size: Float, place: Place, side: Label.Side = Label.Side.START) = clock(size, size * .8f, place, side)

    private fun Box.clock(size: Float, line: Float, place: Place, side: Label.Side = Label.Side.START) =
        text("", size, Weight.SEMI, line = line, spacing = -.025, place = place, side = side).let { if (wide) it.even() else it }.live { text = words.time(live.clock()) }

    private fun Host.phone(place: Place, size: Float, icon: Float) = row(place, if (wide) 12 else size * 2 / 5) {
        icon(Icon.BLUETOOTH, icon, 1.8)
        text("", size, Weight.MEDIUM).live { text = live.phone.orEmpty() }
    }

    private fun Box.warning(
        icon: Float, left: Float, top: Float, textLeft: Float, title: Float, titleLine: Float, titleTop: Float, sub: Float, subLine: Float, subTop: Float,
    ) {
        val signal = live.warning ?: return
        icon(Icon.WARNING, icon, 1.5, place = at(left, top))
        val room = if (layout == Layout.ROUND && wide) 470f else FILL
        text(s(Facts.name(signal)), title, Weight.SEMI, line = titleLine, spacing = -.02, place = at(textLeft, titleTop, room)).shrinks()
        text(s(Facts.advice(signal)), sub, Weight.MEDIUM, line = subLine, place = at(textLeft, subTop, room)).shrinks()
    }

    /** The main button: Android Auto, or what the user has put there. While the car warns, it takes the warning away. */
    private fun Host.main(place: Place, radius: Number, icon: Number, gap: Number, text: Number, arrow: Number, check: Number, pad: Number) = row(place, gap) {
        gravity = Gravity.CENTER
        pad(kit, pad, 0, if (pad.toInt() == 0) 0 else 48, 0)
        val go = go()
        val ink = if (warns) rgb(0x3A0A06) else kit.look.accent.ink
        val name = if (warns) s(R.string.got_it) else go.name
        plate(kit, if (warns) Color.WHITE else kit.look.main, radius).ring(ink)
        if (warns) icon(Icon.CHECK, check, 2, ink) else solid(go.icon, icon, ink)
        text(name, text, Weight.SEMI, ink).shrinks()
        if (!warns && go.auto && live.autoRuns && arrow.toInt() > 0) icon(Icon.ARROW, arrow, 2, ink)
        tap(name) {
            if (warns) {
                live.seen = live.warning
                live.changed()
            } else go().open()
        }
    }

    private fun Box.pill(place: Place, icon: Number, gap: Number, text: Number, arrow: Number, check: Number) = main(place, 28, icon, gap, text, arrow, check, 38)

    /** The line at the top of the two arrangements that fill the whole screen. */
    private fun Box.header(withTime: Boolean) {
        if (withTime) row(at(56, 30, h = 60), 18) {
            time(44, 60)
            second(24, false)
        } else second(24, false, at(56, 45.5))
        row(Place(right = 56, top = 24, h = 72), 0) {
            fun link(icon: String, open: (() -> Unit)?, text: () -> String) = row(size(h = FILL), 10) {
                icon(icon, 25, 1.8)
                text("", 24, Weight.MEDIUM).live { this.text = text() }
                pad(kit, 0, 0, 32, 0)
                if (open != null) tap(null, open)
            }
            if (live.phone != null && prefs.showPhone) link(Icon.BLUETOOTH, null) { live.phone.orEmpty() }
            link(Icon.PERSON, { home.open(ProfilesPage(home)) }) { home.profileName() }
            row(size(h = 72), 14) {
                plate(kit, kit.colors.tile, 20, kit.colors.edge)
                pad(kit, 24)
                val sign = icon("", 31, 1.7)
                val name = text("", 24, Weight.SEMI)
                live {
                    val fact = facts.weather(true)
                    sign.path = fact.icon
                    name.text = fact.title
                }
                tap(s(R.string.weather)) { home.open(WeatherPage(home)) }
            }
            box(Place(left = 12, w = 72, h = 72)) {
                plate(kit, kit.colors.tile, 20, kit.colors.edge)
                icon(Icon.GEAR, 33, 1.7, place = Place(align = Gravity.CENTER))
                tap(s(R.string.settings)) { home.open(GeneralPage(home)) }
            }
        }
    }

    // ---- Settings and profile

    private fun Box.buttons(place: Place, gap: Number, radius: Number) = row(place, gap) {
        button(s(R.string.settings), 26, size(h = FILL, grow = 1), radius, kit.colors.tile, kit.colors.text, kit.colors.edge, Icon.GEAR, 30, 1.8, 16, 12) {
            home.open(GeneralPage(home))
        }
        button(home.profileName(), 26, size(h = FILL, grow = 1), radius, kit.colors.tile, kit.colors.text, kit.colors.edge, Icon.PERSON, 30, 1.8, 16, 12) {
            home.open(ProfilesPage(home))
        }
    }

    // ---- What stands in the middle and on the right

    private fun Box.small(place: Place, show: Show) = column(place, 2) {
        plate(kit, kit.colors.tile, 24, kit.colors.edge)
        gravity = Gravity.CENTER_VERTICAL
        pad(kit, 28, 0, 16, 0)
        val title = text("", 38, Weight.SEMI, line = 44, place = size(w = FILL)).shrinks()
        val sub = text("", 24, Weight.MEDIUM, kit.colors.muted, 30, size(w = FILL)).shrinks()
        live {
            val fact = facts.of(show)
            title.text = fact.title
            sub.text = fact.sub
            tap("${fact.title}, ${fact.sub}", fact.open)
        }
    }

    private fun Box.block(show: Show, left: Float, top: Float, room: Float) {
        when (show) {
            Show.WEATHER -> weather(left, top, room)
            Show.RANGE -> if (car.hasSource) range(at(left, top + 116, room, 155)) else tile(TileStyle.WIDE, at(left, top + 96, room, 132), facts.of(Show.RANGE))
            Show.TRIP -> number(left, top, room, s(R.string.this_trip), { live.trip?.let { words.way(it.km) } ?: "–" }) {
                live.trip?.let { "${words.duration(it.seconds)}, ${words.speed(it.average)}" } ?: s(R.string.it_counts_by_itself)
            }
            Show.CLOCK -> number(left, top, room, s(R.string.clock), { words.time(live.clock()) }) { words.date(live.clock()) }
            else -> Unit
        }
    }

    private fun Box.number(left: Float, top: Float, room: Float, label: String, value: () -> String, sub: () -> String) {
        text(label, 26, Weight.MEDIUM, kit.colors.muted, 60, at(left, top))
        text("", 112, Weight.SEMI, line = 96, spacing = -.02, place = at(left, top + 102, room)).even().shrinks().live { text = value() }
        text("", 26, Weight.MEDIUM, kit.colors.muted, 32, at(left, top + 222, room)).shrinks().live { text = sub() }
    }

    private fun Box.weather(left: Float, top: Float, room: Float) {
        val weather = live.weather
        if (!facts.weatherOn || weather == null) {
            tile(TileStyle.WIDE, at(left, top + 96, room, 132), facts.of(Show.WEATHER)).live { show(facts.of(Show.WEATHER)) }
            return
        }
        text(prefs.weatherPlace, 26, Weight.MEDIUM, kit.colors.muted, 60, at(left, top, room))
        box(at(left, top + 80, room, 280)) {
            icon("", 128, 1.7, place = at(-10, 6)).live { live.weather?.let { path = facts.sky(it) } }
            text("", 112, Weight.SEMI, line = 96, spacing = -.02, place = at(148, 22, room - 148)).even().tail(30, 30).shrinks().live {
                live.weather?.let {
                    text = words.degrees(it.degrees)
                    unitText = s(facts.name(it))
                }
            }
            row(at(0, 174, room)) {
                for (i in 0..3) column(size(grow = 1), 4) {
                    text("", 24, Weight.MEDIUM, kit.colors.muted, 30, size(w = FILL)).even().live { text = live.weather?.hours?.getOrNull(i)?.let { words.time(it.time) }.orEmpty() }
                    text("", 34, Weight.SEMI, line = 40, place = size(w = FILL)).even().live { text = live.weather?.hours?.getOrNull(i)?.let { words.degrees(it.degrees) }.orEmpty() }
                }
            }
            tap(s(R.string.weather)) { home.open(WeatherPage(home)) }
        }
    }

    private fun Box.turn(left: Float, top: Float, room: Float) {
        text(s(R.string.next_turn), 26, Weight.MEDIUM, kit.colors.muted, 60, at(left, top))
        box(at(left, top + 80, room, 280)) {
            icon("", 150, 1.9, place = at(-31, 7)).live { path = live.route?.icon.orEmpty() }
            text("", 124, Weight.SEMI, line = 99, spacing = -.02, place = at(149, 9.5, room - 149)).even().tail(54, 19).shrinks().live {
                text = live.route?.distance.orEmpty()
                unitText = live.route?.unit.orEmpty()
            }
            text("", 40, Weight.SEMI, line = 46, place = at(0, 186, room)).shrinks().live { text = live.route?.let { it.road.ifEmpty { it.action } }.orEmpty() }
            text("", 26, Weight.MEDIUM, kit.colors.muted, 32, at(0, 236, room)).live { text = live.route?.takeIf { it.road.isNotEmpty() }?.action.orEmpty() }
            tap(s(R.string.next_turn)) { home.startAuto() }
        }
    }

    /** The next turn, beside the long scale and the round dial. */
    private fun Box.turnBlock(place: Place, icon: Number, gap: Number, size: Number, line: Number, unit: Number, unitGap: Number, between: Number) = row(place, gap) {
        icon("", icon, 2).live { path = live.route?.icon.orEmpty() }
        column(size(w = if (layout == Layout.ROUND) 380 else 420), between) {
            text("", size, Weight.SEMI, line = line, spacing = -.02, place = size(w = FILL)).even().tail(unit, unitGap).live {
                text = live.route?.distance.orEmpty()
                unitText = live.route?.unit.orEmpty()
            }
            text("", 26, Weight.MEDIUM, kit.colors.muted, 32, size(w = FILL)).live { text = live.route?.let { it.road.ifEmpty { it.action } }.orEmpty() }
        }
        tap(s(R.string.next_turn)) { home.startAuto() }
    }

    /** How far it still goes: a line that grows emptier. */
    private fun Box.range(place: Place) {
        val range = car.knows(Signal.RANGE)
        val fuel = car.knows(Signal.FUEL)
        if (!range && !fuel) return
        box(place) {
            text(s(if (range) R.string.range else R.string.fuel), 24, Weight.MEDIUM, kit.colors.muted, 30, at(0, 0))
            if (range && fuel) text("", 24, Weight.MEDIUM, kit.colors.muted, 30, Place(right = 0, top = 0)).live { text = s(R.string.percent_fuel, car.int(Signal.FUEL)) }
            text("", 104, Weight.SEMI, line = 83, spacing = -.02, place = at(0, 42, FILL)).even().tail(34, 12).live {
                text = if (range) car[Signal.RANGE]?.let { words.distanceNumber(it) } ?: "–" else car.int(Signal.FUEL).toString()
                unitText = if (range) words.distanceUnit else "%"
            }
            if (fuel) put(Strip(kit), Place(left = 0, right = 0, top = 150, h = 5)).live { part = car.int(Signal.FUEL) / 100f }
            tap(s(R.string.car)) { home.open(CarPage(home)) }
        }
    }

    private fun Box.music(left: Float) {
        val half = kit.screen.moreH / 2
        val down = kit.screen.moreH
        val song = live.song
        fun open() = home.open(MusicPage(home))
        box(at(left, 132 + half, 536, 196)) {
            put(Art(kit, 24, if (song?.radio == true) Icon.RADIO else Icon.NOTE), at(0, 0, 196, 196)).apply {
                if (song?.radio == true) iconPart = 104 / 196f
            }.live { picture = live.song?.art }
            column(Place(left = 226, right = 0, align = Gravity.CENTER_VERTICAL)) {
                val album = text("", 24, Weight.MEDIUM, kit.colors.muted, 30, size(w = FILL))
                val title = text("", 42, Weight.SEMI, line = 47, spacing = -.01, lines = 2, place = Place(top = 6, w = FILL))
                val artist = text("", 27, Weight.MEDIUM, line = 34, lines = if (song?.radio == true) 2 else 1, place = Place(top = 4, w = FILL))
                live {
                    val now: Song? = live.song
                    album.text = if (now == null) s(R.string.music) else now.album
                    album.shown = album.text.isNotEmpty()
                    title.text = now?.title ?: s(R.string.nothing_is_playing)
                    artist.text = if (now == null) s(R.string.choose_a_source) else now.artist
                    artist.shown = artist.text.isNotEmpty()
                }
            }
            tap(s(R.string.music), ::open)
        }
        val buttons = Place(left = left, top = 416 + down, w = 536, h = 132)
        if (song == null) {
            row(buttons, 16) {
                source(Icon.RADIO, R.string.radio) { home.openKind(Glyph.RADIO) }
                source(Icon.BLUETOOTH, R.string.bluetooth) { home.openKind(Glyph.BLUETOOTH) }
                source(Icon.NOTE, R.string.music) { home.openKind(Glyph.MUSIC) }
            }
            return
        }
        val stations = song.radio && song.list.size in 2..24
        if (stations) {
            put(Strip(kit), at(left, 350 + half + down / 4, 536, 6)).live {
                pieces = live.song?.list?.size ?: 0
                at = live.song?.index ?: -1
            }
            text("", 22, Weight.MEDIUM, kit.colors.muted, 28, at(left, 363 + half + down / 4, 536)).live {
                text = live.song?.let { s(R.string.station_of, it.index + 1, it.list.size) }.orEmpty()
            }
        } else if (song.length > 0) {
            put(Strip(kit), at(left, 350 + half + down / 4, 536, 6)).live { live.song?.let { part = it.now.toFloat() / maxOf(1, it.length) } }
            text("", 22, Weight.MEDIUM, kit.colors.muted, 28, at(left, 363 + half + down / 4, 200)).even().live { text = live.song?.let { words.length(it.now) }.orEmpty() }
            text("", 22, Weight.MEDIUM, kit.colors.muted, 28, at(left + 336, 363 + half + down / 4, 200), side = Label.Side.END).even().live { text = live.song?.let { words.length(it.length) }.orEmpty() }
        }
        row(buttons, 16) {
            fun key(path: String, icon: Number, name: Int, tap: () -> Unit) = box(size(h = FILL, grow = 1)) {
                plate(kit, kit.colors.tile, 24, kit.colors.edge)
                tag = solid(path, icon, place = Place(align = Gravity.CENTER))
                tap(s(name), tap)
            }
            val music = home.app.sources.music
            key(Icon.PREVIOUS, 52, R.string.previous_track) { music.previous() }
            key(Icon.PLAY, 56, R.string.play) { music.toggle() }.live {
                val plays = live.song?.playing == true
                (tag as IconView).path = if (plays) Icon.PAUSE else Icon.PLAY
                contentDescription = s(if (plays) R.string.pause else R.string.play)
            }
            key(Icon.NEXT, 52, R.string.next_track) { music.next() }
        }
    }

    private fun Host.source(icon: String, name: Int, tap: () -> Unit) = column(size(h = FILL, grow = 1), 10) {
        plate(kit, kit.colors.tile, 24, kit.colors.edge)
        gravity = Gravity.CENTER
        icon(icon, 44, 1.7)
        text(s(name), 24, Weight.SEMI, line = 30)
        tap(s(name), tap)
    }

    private companion object {
        val FROM_CAR = setOf(Show.RANGE, Show.DOORS, Show.RPM)

        val ALL = Sky(
            736f, 56f, 26f, 42.5f, 28f, 262f, 47f, 140f, 44f, 60f, 28f, 18f, 230f, 47f, 110f, 44f, 18f,
            50, 372f, 24f, 44f, 416f, 132f, 32f, 50f, 23f, 42f, 42f, 88f, 179f, 178f, 68f, 170f, 26f, 241f, 48f,
        )
        val LARGE = Sky(
            1240f, 56f, 26f, 42.5f, 28f, 300f, 46f, 112f, 44f, 60f, 28f, 18f, 230f, 46f, 110f, 48f, 20f,
            100, 372f, 24f, 44f, 416f, 132f, 32f, 62f, 29f, 52f, 52f, 161f, 184.5f, 251f, 124f, 168f, 47f, 298f, 60f,
        )
        val SQUARE = Sky(
            800f, 52f, 25f, 45f, 27f, 268f, 44f, 142f, 42f, 58f, 31f, 18f, 230f, 44f, 112f, 45f, 18f,
            50, 374f, 24f, 44f, 416f, 132f, 30f, 56f, 26f, 48f, 48f, 100f, 172f, 176f, 74f, 166f, 28f, 246f, 54f,
        )
        val COMPACT = Sky(
            500f, 28f, 18f, 28f, 19f, 168f, 23f, 96f, 29f, 38f, 20f, 12f, 144f, 23f, 80f, 29f, 12f,
            50, 246f, 17f, 31f, 274f, 82f, 20f, 35f, 16f, 30f, 30f, 66f, 118f, 110f, 48f, 112f, 19f, 166f, 32f,
        )
    }
}
