package me.ri3d.dashboard.page.settings

import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.Dot
import me.ri3d.dashboard.page.Page
import me.ri3d.dashboard.page.Toggle
import me.ri3d.dashboard.page.button
import me.ri3d.dashboard.page.live
import me.ri3d.dashboard.page.scroll
import me.ri3d.dashboard.page.segments
import me.ri3d.dashboard.page.tick

/** The parts of the settings, as they stand in the list on the left. */
enum class Section(val title: Int, val icon: String, val open: (HomeActivity) -> Page) {
    GENERAL(R.string.general, Icon.SLIDERS, ::GeneralPage),
    PLACES(R.string.home_screen, Icon.SQUARES, { PlacesPage(it) }),
    LOOK(R.string.look, Icon.BRUSH, ::LookPage),
    CAR(R.string.car_data, Icon.CAR, ::CarDataPage),
    WEATHER(R.string.weather, Icon.CLOUD, ::WeatherPage),
    PROFILES(R.string.profiles, Icon.PERSON, ::ProfilesPage),
    THEMES(R.string.themes, Icon.PICTURE, ::ThemesPage),
    BACKUP(R.string.backup, Icon.DOWNLOAD, ::BackupPage),
    DIAGNOSTICS(R.string.diagnostics, Icon.PULSE, ::DiagnosticsPage),
}

/** One page of the settings, with the list of all parts on its left. */
abstract class SettingsPage(home: HomeActivity, private val section: Section) : Page(home) {
    /** What stands above the page. */
    protected open val title: String get() = s(section.title)

    override fun look() = Look(Looks.NIGHT, home.app.look().accent)

    protected val wide get() = home.form == Form.WIDE

    /** Where the page begins beside the list, and what it leaves free on the right. */
    protected val from: Float get() = if (wide) 320f else 304f
    protected val edge: Float get() = if (wide) 56f else 40f

    final override fun Box.build() {
        setBackgroundColor(kit.colors.sky)
        area(kit.colors.ground, Place(left = 0, top = 0, bottom = 0, w = 264))
        scroll(Place(left = 0, top = 0, bottom = 0, w = 264)) {
            row(Place(left = 16, top = 24, w = 248, h = 72), 14) {
                pad(kit, 12, 0)
                icon(Icon.BACK, 32, 1.8)
                text(s(R.string.settings), 28, Weight.SEMI)
                tap(s(R.string.back_from, s(R.string.settings))) { home.goHome() }
            }
            box(size(h = 10))
            for (part in Section.entries) row(Place(left = 16, w = 248, h = 62), 16) {
                val on = part == section
                ground(Plate(kit).round(18, 0, 0, 18).apply { fill = if (on) kit.colors.sky else 0 })
                pad(kit, 16, 0)
                val ink = if (on) kit.colors.text else kit.colors.muted
                icon(part.icon, 28, 1.7, ink)
                text(s(part.title), 24, if (on) Weight.SEMI else Weight.MEDIUM, ink, place = size(grow = 1)).shrinks()
                isSelected = on
                tap(s(part.title)) { if (part != section || title != s(section.title)) home.swap(part.open(home)) }
            }
        }
        content()
        row(Place(left = from, right = edge, top = 28, h = 64), 24) {
            text(title, 46, Weight.SEMI, place = size(grow = 1)).shrinks()
            actions()
        }
    }

    protected abstract fun Box.content()

    /** The buttons at the upper right. */
    protected open fun Stack.actions() = Unit

    /** A button at the upper right. */
    protected fun Stack.action(name: String, icon: String, main: Boolean = false, tap: () -> Unit) = button(
        name, if (main) 24 else 23, size(h = 64), 18, if (main) kit.colors.text else kit.colors.ground,
        if (main) kit.colors.ground else kit.colors.text, if (main) 0 else kit.colors.edge, icon, tap = tap,
    ).apply { pad(kit, 22, 0, 28, 0) }

    /** A column that takes [part] of the width, in the units of the design's wide screen. One that [fills] is as high as the screen. */
    protected class Column(val part: Float, val fills: Boolean = false, val content: Stack.() -> Unit)

    /**
     * Columns beside each other, each as high as it needs to be. A narrower screen has room for two: the later ones
     * then follow under the second. On the smallest everything stands in one.
     */
    protected fun Box.columns(vararg columns: Column) {
        val gap = 56f
        val groups = when (home.form) {
            Form.WIDE -> columns.map { listOf(it) }
            Form.SQUARE -> if (columns.size == 1) listOf(columns.toList()) else listOf(listOf(columns[0]), columns.drop(1))
            Form.COMPACT -> listOf(columns.toList())
        }
        val room = kit.screen.w - from - edge - gap * (groups.size - 1)
        val whole = columns.sumOf { it.part.toDouble() }.toFloat()
        var left = from
        for (group in groups) {
            val w = if (wide) room * group[0].part / whole else room / groups.size
            scroll(Place(left = left, top = 96, bottom = 0, w = w)) {
                for ((i, column) in group.withIndex()) {
                    if (i > 0) box(size(h = 20))
                    column.content(this)
                }
                // So that the last row does not stick to the edge when there is more than fits.
                box(size(h = 28))
            }.isFillViewport = group.any { it.fills }
            left += w + gap
        }
    }

    // ---- The rows

    protected fun Stack.head(text: String) = text(text, 20, Weight.SEMI, kit.colors.muted, 26, Place(top = 13, bottom = 7, w = FILL)).shrinks()

    /** A row with a line above it. What stands at its end comes from [end]. */
    protected fun Host.entry(title: String, sub: String = "", high: Number = 112, ink: Int = kit.colors.text, tap: (() -> Unit)? = null, end: Stack.() -> Unit = {}): Box =
        box(size(w = FILL, h = high)) {
            area(Shop.DIVIDER, Place(left = 0, right = 0, top = 0, h = 1))
            row(Place(left = 0, right = 0, top = 1, bottom = 0), 16) {
                column(size(grow = 1), 2) {
                    text(title, 25, Weight.SEMI, ink, 30, size(w = FILL)).shrinks().tag = "title"
                    if (sub.isNotEmpty()) text(sub, 19, Weight.REGULAR, kit.colors.muted, 24, size(w = FILL)).shrinks().tag = "sub"
                }
                end()
            }
            if (tap != null) tap(listOf(title, sub).filter { it.isNotBlank() }.joinToString(", "), tap)
        }

    /** The second line of a row, for what changes while the page is open. */
    protected val View.sub: Label get() = findViewWithTag("sub")

    protected fun Host.switch(title: String, sub: String = "", high: Number = 112, on: () -> Boolean, change: (Boolean) -> Unit): Box {
        lateinit var toggle: Toggle
        val row = entry(title, sub, high, tap = {
            change(!on())
            live.changed()
        }) { toggle = put(Toggle(kit)) }
        row.live {
            toggle.on = on()
            isSelected = toggle.on
        }
        return row
    }

    protected fun Host.more(title: String, sub: String = "", high: Number = 112, tap: () -> Unit): Box =
        entry(title, sub, high, tap = tap) { icon(Icon.RIGHT, 30, 2.2, kit.colors.muted) }

    /** A row that takes something away. */
    protected fun Host.danger(title: String, high: Number = 112, icon: String = Icon.BIN, tap: () -> Unit): Box =
        entry(title, "", high, Shop.DANGER, tap) { icon(icon, 30, if (icon == Icon.CROSS) 2.2 else 2, Shop.DANGER) }

    protected fun Host.choice(title: String, names: List<String>, high: Number = 112, at: () -> Int, pick: (Int) -> Unit): Box = entry(title, "", high) {
        segments(size(h = 64), names, fill = kit.colors.ground) {
            pick(it)
            live.changed()
        }.live { this.at = at() }
    }

    /** One of several, with a round mark at its end. */
    protected fun Host.option(title: String, sub: String = "", on: () -> Boolean, pick: () -> Unit): Box {
        lateinit var dot: Dot
        val row = entry(title, sub, 88, tap = {
            pick()
            live.changed()
        }) { dot = put(Dot(kit)) }
        row.live {
            dot.on = on()
            isSelected = dot.on
        }
        return row
    }

    /** A value of the car with a tick: whether the page "Car" shows it. */
    protected fun Host.ticked(title: String, value: () -> String, on: () -> Boolean, change: (Boolean) -> Unit): Box {
        lateinit var mark: Box
        val row = entry(title, "", 88, tap = {
            change(!on())
            live.changed()
        }) {
            text("", 24, Weight.MEDIUM, kit.colors.muted, side = Label.Side.END).even().live { text = value() }
            mark = tick()
        }
        row.live {
            mark.tick(on())
            isSelected = on()
        }
        return row
    }

    protected fun Host.note(text: String, size: Number = 21, line: Number = 29, top: Number = 14, color: Int = kit.colors.muted, lines: Int = 12, bottom: Number = 0): Label =
        text(text, size, Weight.REGULAR, color, line, Place(top = top, bottom = bottom, w = FILL), lines = lines)
}
