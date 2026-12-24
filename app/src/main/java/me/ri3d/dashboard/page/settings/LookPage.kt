package me.ri3d.dashboard.page.settings

import android.view.Gravity
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.keep.Tint
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Hour
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.Mini
import me.ri3d.dashboard.page.live

/** The colours and the arrangement of the home screen. */
class LookPage(home: HomeActivity) : SettingsPage(home, Section.LOOK) {
    override fun shape() = prefs.hour to prefs.tint

    override fun Box.content() = columns(
        Column(788f) {
            head(s(R.string.time_of_day))
            grid(if (home.form == Form.SQUARE) 3 else 5, 12, 12) {
                for ((value, name) in HOURS) box(size(h = 68)) {
                    plate(kit, 0, 18)
                    val label = text(s(name), 23, Weight.SEMI, place = Place(w = FILL, align = Gravity.CENTER), side = Label.Side.CENTER).shrinks()
                    label.pad(kit, 8, 0)
                    tap(s(name)) {
                        prefs.hour = value
                        live.changed()
                    }
                    live {
                        val on = prefs.hour == value
                        isSelected = on
                        plate.fill = if (on) kit.colors.text else kit.colors.ground
                        plate.edge = if (on) kit.colors.text else kit.colors.edge
                        label.color = if (on) kit.colors.ground else kit.colors.text
                    }
                }
            }
            note(s(R.string.about_by_itself), 19, 25, 10)
            // Narrower screens have one arrangement of their own.
            if (wide) {
                head(s(R.string.home_screen))
                val cards = (kit.screen.w - from - edge - 56) * 788 / 1488
                val card = (cards - 3 * 12) / 4
                grid(4, 12, 12) {
                    val high = (card - 4) * 0.375f
                    // They only show the arrangement, so they keep the colours of the page around them.
                    val look = Look(home.app.themes.palette(Hour.NIGHT), home.app.themes.accent(Tint.AMBER))
                    for ((layout, name) in LAYOUTS) box(size(h = 55 + high)) {
                        frame { prefs.layout == layout }
                        put(Mini(this@LookPage, kit, look, layout, card - 4), at(3, 3.5, card - 6, high)) { clip(15, false) }
                        text(s(name), 22, Weight.MEDIUM, line = 46, place = Place(left = 6, right = 6, bottom = 5), side = Label.Side.CENTER).shrinks()
                        tap(s(name)) {
                            prefs.layout = layout
                            live.changed()
                        }
                    }
                }
            }
            head(s(R.string.accent_colour))
            grid(3, 12, 12) {
                for ((tint, name) in TINTS) row(size(h = 92), if (home.form == Form.SQUARE) 10 else 14) {
                    gravity = Gravity.CENTER
                    frame { prefs.tint == tint }
                    pad(kit, 10, 0)
                    val disc = if (home.form == Form.SQUARE) 28 else 40
                    box(size(disc, disc)) { ground(Plate(kit).round(disc / 2).apply { fill = home.app.themes.accent(tint).top }) }
                    text(s(name), 22, Weight.MEDIUM).shrinks()
                    tap(s(name)) {
                        prefs.tint = tint
                        live.changed()
                    }
                }
            }
            box(size(h = 14))
            switch(s(R.string.large_clock), s(R.string.speed_takes_its_place), on = { prefs.parkedClock }) { prefs.parkedClock = it }
        },
        Column(700f) {
            head(s(R.string.this_is_how_it_looks))
            val w = when (home.form) {
                Form.WIDE -> (kit.screen.w - from - edge - 56) * 700 / 1488
                Form.SQUARE -> (kit.screen.w - from - edge - 56) / 2
                Form.COMPACT -> kit.screen.w - from - edge
            }
            box(size(w = FILL, h = w * if (wide) 0.375f else 0.5625f)) {
                put(Mini(this@LookPage, kit, home.app.look(), prefs.layout), Place(w = FILL, h = FILL)) { clip(20, true) }.live {
                    look = home.app.look()
                    layout = prefs.layout
                }
            }
            head(s(R.string.more))
            more(s(R.string.change_the_theme), s(R.string.themes_made_by)) { home.swap(ThemesPage(home)) }
            more(s(R.string.move_things), s(R.string.which_goes_where)) { home.swap(PlacesPage(home)) }
        },
    )

    private fun View.frame(on: () -> Boolean) {
        ground(Plate((this as Host).kit).round(18).apply {
            fill = kit.colors.ground
            border = 3f
        })
        live {
            isSelected = on()
            plate.edge = if (isSelected) kit.colors.text else kit.colors.edge
        }
    }

    private companion object {
        val HOURS = listOf("" to R.string.by_itself, "dawn" to R.string.dawn, "day" to R.string.day, "dusk" to R.string.dusk, "night" to R.string.night)
        val LAYOUTS = listOf(Layout.ALL to R.string.all_in_one, Layout.LARGE to R.string.large, Layout.SCALE to R.string.scale, Layout.ROUND to R.string.round)
        val TINTS = listOf(Tint.AMBER to R.string.amber, Tint.MINT to R.string.mint, Tint.BLUE to R.string.sky_blue)
    }
}

fun nameOf(layout: Layout) = when (layout) {
    Layout.ALL -> R.string.all_in_one
    Layout.LARGE -> R.string.large
    Layout.SCALE -> R.string.scale
    Layout.ROUND -> R.string.round
}

fun nameOf(tint: Tint) = when (tint) {
    Tint.AMBER -> R.string.amber
    Tint.MINT -> R.string.mint
    Tint.BLUE -> R.string.sky_blue
}
