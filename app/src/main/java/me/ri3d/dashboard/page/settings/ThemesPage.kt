package me.ri3d.dashboard.page.settings

import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Files
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Theme
import me.ri3d.dashboard.keep.Themes
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.Mini
import me.ri3d.dashboard.page.SurePage
import me.ri3d.dashboard.page.ThemePage
import me.ri3d.dashboard.page.standing

/** Whole looks, made by the user or by others. */
class ThemesPage(home: HomeActivity) : SettingsPage(home, Section.THEMES) {
    private val themes get() = home.app.themes

    override fun shape() = themes.all.map { it.id to it.version } to themes.current.id

    override fun Stack.actions() {
        action(s(R.string.open_a_theme_file), Icon.UPLOAD, true) { home.standing { ThemePage.open(home) } }
    }

    override fun Box.content() = columns(
        Column(1028f) {
            head(s(R.string.tap_one_to_use))
            val room = when (home.form) {
                Form.WIDE -> (kit.screen.w - from - edge - 56) * 1028 / 1488
                Form.SQUARE -> (kit.screen.w - from - edge - 56) / 2
                Form.COMPACT -> kit.screen.w - from - edge
            }
            val columns = if (home.form == Form.SQUARE) 1 else 2
            val card = (room - 16 * (columns - 1)) / columns
            val high = card * (if (wide) 0.375f else 0.5625f)
            grid(columns, 16, 16) {
                for (theme in themes.all) box(size(h = high + 103)) {
                    val on = theme.id == themes.current.id
                    ground(Plate(kit).round(20).apply {
                        fill = kit.colors.ground
                        edge = if (on) kit.colors.text else kit.colors.edge
                        border = 3f
                    })
                    isSelected = on
                    put(Mini(this@ThemesPage, kit, Look(theme.palette(home.app.hour()), theme.accent(theme.tint)), theme.layout, card), at(3, 3, card - 6, high)) { clip(17, false) }
                    text(theme.name, 28, Weight.SEMI, line = 34, place = Place(left = 27, right = 24, top = high + 19)).shrinks()
                    text(if (theme.id.isEmpty()) s(R.string.built_in) else s(if (theme.studio) R.string.made_in_the_studio else R.string.version_n, theme.version), 21, Weight.REGULAR, kit.colors.muted, 27, Place(left = 27, right = 24, top = high + 53)).shrinks()
                    tap(theme.name) {
                        if (!on) home.standing {
                            themes.choose(theme)
                            home.redraw()
                            live.changed()
                        }
                    }
                }
            }
            note(s(R.string.about_themes), top = 22)
        },
        Column(460f) {
            val theme = themes.current
            head(theme.name)
            more(s(R.string.colours_and_home_screen)) { home.swap(LookPage(home)) }
            more(s(R.string.save_as_a_file), s(R.string.to_open_in_the_studio)) { save(theme) }
            if (theme.id.isNotEmpty()) danger(s(R.string.remove_this_theme)) {
                home.open(SurePage(home, s(R.string.remove_this_theme_question), s(R.string.you_can_open_it_again)) {
                    themes.remove(theme)
                    home.redraw()
                    live.changed()
                })
            }
        },
    )

    /** Saves the theme together with what the profile has changed about it. */
    private fun save(theme: Theme) {
        val slots = Slot.entries.mapNotNull { slot ->
            val value = prefs.slot(slot)
            val kind = if (slot.isApp) value?.removePrefix("app:")?.let { home.app.apps[it]?.glyph?.name } else value?.takeIf { !it.startsWith("app:") }
            kind?.takeIf { it.isNotEmpty() }?.let { slot to it }
        }.toMap()
        val name = if (theme.id.isEmpty()) s(R.string.my_theme) else theme.name
        val file = name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "theme" } + Themes.END
        Files.save(home, file, "application/json") {
            Theme(theme.id, name, theme.version, theme.palettes, theme.accents, prefs.layout, prefs.tint, slots).asText()
        }
    }
}
