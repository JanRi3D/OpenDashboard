package me.ri3d.dashboard.page

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.provider.Settings
import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Theme
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Hour
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.SvgPath
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.look.ring
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.sized
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.settings.AdaptersPage
import me.ri3d.dashboard.page.settings.BackupPage
import me.ri3d.dashboard.page.settings.CarDataPage
import me.ri3d.dashboard.page.settings.GeneralPage
import me.ri3d.dashboard.page.settings.ThisCarPage
import me.ri3d.dashboard.page.settings.WeatherPage
import me.ri3d.dashboard.page.settings.chooseHome
import me.ri3d.dashboard.page.settings.saveReport

/** The sign of the app: a sun going down behind the road. */
class Logo(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var parts: List<Pair<Path, Int>> = emptyList()

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        parts = PARTS.map { (path, color) -> SvgPath.toPath(path).sized(w / 100f, h / 100f) to rgb(color) }
    }

    override fun onDraw(canvas: Canvas) {
        for ((path, color) in parts) {
            paint.color = color
            canvas.drawPath(path, paint)
        }
    }

    private companion object {
        val PARTS = listOf(
            "M0.25,45 A50,50 0 0 1 75,6.45 L48,45 Z" to 0xFFB063,
            "M82.4,11.6 A50,50 0 0 1 99.75,45 L59,45 Z" to 0xFFB063,
            "M0.16,54 H99.84 A50,50 0 0 1 0.16,54 Z" to 0xFF8047,
        )
    }
}

/** What the pages for a beginning, and for a new beginning, have in common: the sky with a headline and one button. */
abstract class StartPage(home: HomeActivity) : Page(home) {
    protected val wide get() = home.form == Form.WIDE

    /** Where the sky ends. */
    protected fun Box.sky(until: Float) {
        setBackgroundColor(kit.colors.ground)
        area(kit.colors.sky, Place(left = 0, top = 0, bottom = 0, w = until))
        val edge = if (wide) 56 else 40
        put(Logo(kit.context), at(edge, 40, 36, 36))
        text(s(R.string.app_name), 30, Weight.SEMI, place = at(edge + 50, 40))
    }

    /** The one button that matters. */
    protected fun Box.main(icon: String, name: String, tap: () -> Unit) = row(Place(left = if (wide) 56 else 40, bottom = if (wide) 56 else 48, h = if (wide) 104 else 92), if (wide) 22 else 18) {
        val ink = kit.look.accent.ink
        plate(kit, kit.look.main, 28).ring(ink)
        pad(kit, if (wide) 38 else 28, 0, if (wide) 48 else 34, 0)
        icon(icon, if (wide) 42 else 36, 1.9, ink)
        text(name, if (wide) 38 else 30, Weight.SEMI, ink)
        tap(name, tap)
    }

    protected fun Box.corner(vararg buttons: Pair<String, () -> Unit>) = row(Place(right = if (wide) 56 else 40, top = 28, h = 72), 12) {
        for ((name, tap) in buttons) button(name, 24, size(w = if (wide) 244 else 190, h = 72), 18, kit.colors.tile, kit.colors.text, kit.colors.edge, tap = tap)
    }
}

/** The first page after the app was installed. */
class WelcomePage(home: HomeActivity) : StartPage(home) {
    override fun back(): Boolean {
        prefs.welcomed = true
        return false
    }

    private fun leave() {
        prefs.welcomed = true
        home.goHome()
    }

    override fun Box.build() {
        val screen = kit.screen
        val sky = if (wide) 1200 + screen.moreW * 0.6f else screen.w - 480
        sky(sky)
        val edge = if (wide) 56 else 40
        text(s(R.string.your_new_home_screen), if (wide) 84 else 56, Weight.SEMI, line = if (wide) 101 else 68, spacing = -.01, place = at(edge, if (wide) 126 else 104, sky - edge - 24)).shrinks()
        val w = if (wide) 720f else minOf(sky - 2 * edge, (screen.h - 380) * 16 / 9)
        box(at(edge, if (wide) 252 + screen.moreH / 2 else 196, w, w * if (wide) 0.375f else 0.5625f)) {
            plate(kit, kit.colors.text, 24)
            // As in the design, by daylight whatever the hour.
            put(Mini(this@WelcomePage, kit, Look(home.app.themes.palette(Hour.DAY), home.app.look().accent), prefs.layout), Place(left = 3, right = 3, top = 3, bottom = 3)) { clip(21, true) }
        }
        main(Icon.HOME, s(R.string.use_it_from_now_on)) {
            chooseHome(home)
            leave()
        }
        corner(s(R.string.settings) to { home.open(GeneralPage(home)) }, s(R.string.skip) to ::leave)
        val left = sky + 40
        text(s(R.string.or_set_up_first), 23, Weight.MEDIUM, kit.colors.muted, 32, at(left, if (wide) 118 else 120))
        column(Place(left = left, right = edge, top = 162, bottom = if (wide) 56 else 48), 12) {
            fun choice(icon: String, title: Int, sub: Int, open: () -> Unit) = tile(TileStyle.CHOICE, size(w = FILL, grow = 1), Fact(icon, s(title), s(sub), open))
            choice(Icon.SQUARES, R.string.choose_your_apps, R.string.five_places) { home.open(PickPage(home, Slot.APPS.find { prefs.slot(it).isNullOrEmpty() } ?: Slot.APP1)) }
            choice(Icon.CAR, R.string.connect_your_car, R.string.for_speed_and_fuel) { home.open(ConnectPage(home)) }
            choice(Icon.CLOUD, R.string.show_the_weather, R.string.choose_a_place_first) { home.open(WeatherPage(home)) }
            choice(Icon.UPLOAD, R.string.bring_back_a_backup, R.string.from_usb_or_this_device) { home.open(BackupPage(home)) }
        }
    }
}

/** The way to the values of the car, for those who have never heard of a diagnostic socket. */
class ConnectPage(home: HomeActivity, way: Way? = null) : StartPage(home) {
    enum class Way { RADIO, BLUETOOTH, WIFI, POSITION }

    /** Without a wish, the page begins with what is there. */
    private var way = way ?: if (home.app.sources.radioFound) Way.RADIO else Way.BLUETOOTH

    override fun shape() = way to home.app.sources.radioFound

    override fun Box.build() {
        val sky = if (wide) 792 + kit.screen.moreW / 3 else if (kit.screen.form == Form.SQUARE) 430f else 410f
        sky(sky)
        val found = home.app.sources.radioFound
        text(s(R.string.connect_your_car_large), if (wide) 88 else 60, Weight.SEMI, line = if (wide) 106 else 72, spacing = -.01, place = at(if (wide) 56 else 40, 126, sky - 60), lines = 3)
        when (way) {
            Way.RADIO -> main(Icon.CAR, s(R.string.read_the_car)) {
                prefs.radioCar = true
                home.app.sources.look()
                home.swap(ThisCarPage(home))
            }
            Way.BLUETOOTH, Way.WIFI -> main(Icon.SEARCH, s(R.string.find_the_adapter)) { home.swap(AdaptersPage(home)) }
            Way.POSITION -> main(Icon.POSITION, s(R.string.use_the_position)) {
                home.permit(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) { allowed ->
                    if (!allowed) return@permit home.hint(R.string.android_does_not_allow_it)
                    prefs.gps = true
                    home.app.sources.look()
                    home.swap(CarDataPage(home))
                }
            }
        }
        corner(s(R.string.car_data) to { home.swap(CarDataPage(home)) }, s(R.string.not_now) to { home.back() })
        val left = sky + 40
        val edge = if (wide) 56 else 40
        if (wide) {
            val part = (kit.screen.w - left - edge - 32) / 2
            text(s(R.string.what_do_you_have), 23, Weight.MEDIUM, kit.colors.muted, 32, at(left, 122))
            column(Place(left = left, top = 166, bottom = 40, w = part), 12) { for (way in Way.entries) choice(way, found, size(w = FILL, grow = 1)) }
            text(s(R.string.then_do_this), 23, Weight.MEDIUM, kit.colors.muted, 32, at(left + part + 32, 122))
            column(at(left + part + 32, 166, part), 18) { steps(found) }
            text(note(), 22, Weight.REGULAR, kit.colors.muted, 30, Place(left = left + part + 32, right = edge, bottom = 40), lines = 4)
        } else scroll(Place(left = left, right = edge, top = 116, bottom = 0)) {
            text(s(R.string.what_do_you_have), 23, Weight.MEDIUM, kit.colors.muted, 32, Place(bottom = 10))
            grid(2, 12, 12) { for (way in Way.entries) choice(way, found, size(h = 108)) }
            text(s(R.string.then_do_this), 23, Weight.MEDIUM, kit.colors.muted, 32, Place(top = 22, bottom = 10))
            column(size(w = FILL), 12) { steps(found) }
            text(note(), 22, Weight.REGULAR, kit.colors.muted, 30, Place(top = 18, bottom = 28, w = FILL), lines = 4)
        }
    }

    private fun Host.choice(way: Way, found: Boolean, place: Place) {
        val on = way == this@ConnectPage.way
        val (icon, title, sub) = when (way) {
            Way.RADIO -> Triple(Icon.CAR, R.string.the_radio_itself, if (found) R.string.it_knows_the_car else R.string.not_found_so_far)
            Way.BLUETOOTH -> Triple(Icon.BLUETOOTH, R.string.bluetooth_adapter, R.string.elm_in_the_socket)
            Way.WIFI -> Triple(Icon.WIFI, R.string.wifi_adapter, R.string.if_the_radio_keeps_bluetooth)
            Way.POSITION -> Triple(Icon.POSITION, R.string.no_adapter, R.string.speed_from_the_position_only)
        }
        val fact = Fact(icon, s(title), s(sub)) {
            this@ConnectPage.way = way
            live.changed()
        }
        tile(if (wide) CONNECT else NARROW, place, fact, if (on) kit.colors.text else kit.colors.tile, if (on) kit.colors.text else kit.colors.edge).run {
            isSelected = on
            // As in the design, both lines have the same colour here.
            if (on) colors(kit.colors.tile, kit.colors.tile) else colors(kit.colors.text, kit.colors.text)
        }
    }

    private fun Stack.steps(found: Boolean) {
        val steps = when (way) {
            Way.RADIO -> if (found) listOf(R.string.switch_on_the_ignition, R.string.read_what_the_radio_knows, R.string.then_try_together)
            else listOf(R.string.switch_on_the_ignition, R.string.some_radios_share, R.string.shows_as_soon_as)
            Way.BLUETOOTH -> listOf(R.string.plug_the_adapter_in, R.string.switch_on_the_ignition, R.string.pair_it)
            Way.WIFI -> listOf(R.string.plug_the_adapter_in, R.string.switch_on_the_ignition, R.string.connect_to_its_wifi)
            Way.POSITION -> listOf(R.string.allow_the_position, R.string.drive_a_little)
        }
        for ((i, step) in steps.withIndex()) row(size(w = FILL)) {
            gravity = Gravity.TOP
            text("${i + 1}.", 27, Weight.MEDIUM, line = 37, place = size(w = 30)).even()
            text(s(step), 27, Weight.MEDIUM, line = 37, place = size(grow = 1), lines = 4)
        }
    }

    private fun note() = s(
        when (way) {
            Way.RADIO -> R.string.reading_changes_nothing
            Way.POSITION -> R.string.position_comes_late
            else -> R.string.socket_is_only_read
        },
    )

    private companion object {
        val CONNECT = TileStyle(24, 38, 24, 28, 34, 22, 28, 0, 22)
        val NARROW = TileStyle(18, 34, 16, 25, 31, 20, 24, 0, 20, lines = 2)
    }
}

/** Needs neither a theme nor any source. It appears when the app has stopped twice in a row. */
class RescuePage(home: HomeActivity) : StartPage(home) {
    override fun look() = Look(Looks.NIGHT, Looks.AMBER)

    override fun back() = home.app.rescue

    override fun Box.build() {
        val app = home.app
        val sky = if (wide) 792 + kit.screen.moreW / 3 else if (kit.screen.form == Form.SQUARE) 470f else 430f
        sky(sky)
        val edge = if (wide) 56 else 40
        val why = when {
            !app.rescue -> R.string.when_nothing_else_works
            prefs.theme.isNotEmpty() -> R.string.the_theme_stopped_twice
            else -> R.string.the_app_stopped_twice
        }
        text(s(why), if (wide) 26 else 22, Weight.REGULAR, line = 34, place = at(edge, 126, sky - edge - 20)).shrinks()
        text(s(R.string.rescue_screen), if (wide) 84 else 56, Weight.SEMI, line = if (wide) 101 else 68, spacing = -.01, place = at(edge, 168, sky - edge - 20)).shrinks()
        text(s(R.string.still_there), if (wide) 28 else 24, Weight.REGULAR, line = if (wide) 36 else 32, place = at(edge, if (wide) 283 else 248, sky - edge - 20), lines = 3)
        main(Icon.AGAIN, s(R.string.start_with, Theme.BUILT_IN)) {
            prefs.theme = ""
            prefs.forgetLook()
            app.reports.forget()
            app.themes.use()
            if (app.rescue) {
                app.rescue = false
                app.sources.start()
            }
            home.begin(HomePage(home))
        }
        if (!app.rescue) corner(s(R.string.back) to { home.back() })
        text(s(R.string.or_help_yourself), 24, Weight.MEDIUM, kit.colors.muted, 32, at(sky + 40, 122))
        val left = sky + 40
        val part = (kit.screen.w - left - edge - if (wide) 32 else 12) / 2
        val high = (kit.screen.h - 166 - 40 - 12) / 2
        for ((i, choice) in listOf(
            Fact(Icon.SQUARES, s(R.string.all_apps), s(R.string.without_any_theme)) { home.open(AppsPage(home)) },
            Fact(Icon.SLIDERS, s(R.string.android_settings), s(R.string.wifi_bluetooth_apps)) { home.start(Intent(Settings.ACTION_SETTINGS)) },
            Fact(Icon.HOME, s(R.string.another_home_screen), s(R.string.give_it_back)) { chooseHome(home) },
            Fact(Icon.FILE, s(R.string.save_a_report), s(R.string.for_a_question)) { saveReport(home, "report", ".txt") { app.reports.report() } },
        ).withIndex()) {
            tile(if (wide) TileStyle.CHOICE else TileStyle(20, 34, 16, 24, 30, 19, 25, 0, 22, lines = 2), at(left + i % 2 * (part + if (wide) 32 else 12), 166 + i / 2 * (high + 12), part, high), choice)
        }
    }
}
