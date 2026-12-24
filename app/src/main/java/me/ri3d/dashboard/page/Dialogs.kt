package me.ri3d.dashboard.page

import android.view.Gravity
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Backup
import me.ri3d.dashboard.keep.Files
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Theme
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.WRAP
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text

/** A window that always has the colours of the settings, wherever it opens. */
abstract class SettingsDialog(home: HomeActivity) : Dialog(home) {
    override fun look() = Look(Looks.NIGHT, home.app.look().accent)

    /** The two answers. The one that changes something for good has the warning colour. */
    protected fun Box.answers(keep: String, act: String, place: Place, danger: Boolean, tap: () -> Unit) = row(place, 12) {
        button(keep, 26, size(h = 84, grow = 1), 20, if (danger) kit.colors.text else kit.colors.ground, if (danger) kit.colors.ground else kit.colors.text, if (danger) 0 else kit.colors.edge) {
            home.close(this@SettingsDialog)
        }
        button(act, 26, size(h = 84, grow = 1), 20, if (danger) kit.colors.sky else kit.colors.text, if (danger) Shop.DANGER else kit.colors.ground, if (danger) Shop.DANGER_EDGE else 0) {
            home.close(this@SettingsDialog)
            tap()
        }
    }
}

/** Asks before something is gone for good. */
class SurePage(
    home: HomeActivity, private val title: String, private val about: String, private val yes: Int = R.string.remove, private val then: () -> Unit,
) : SettingsDialog(home) {
    override fun Box.build() = window(760, WRAP) {
        column(Place(w = FILL)) {
            pad(kit, 42, 34, 42, 42)
            text(title, 36, Weight.SEMI, line = 44, place = size(w = FILL)).shrinks()
            text(about, 25, Weight.REGULAR, Shop.SOFT, 32, Place(top = 14, w = FILL), lines = 4)
            box(Place(top = 26, w = FILL, h = 84)) {
                answers(s(R.string.keep_it), s(yes), Place(w = FILL, h = 84), true, then)
            }
        }
    }
}

/** Shows what is in a backup, before it replaces anything. */
class RestorePage(home: HomeActivity, private val backup: Backup, private val usb: Boolean) : SettingsDialog(home) {
    override fun Box.build() = window(860, WRAP) {
        column(Place(w = FILL)) {
            pad(kit, 42, 38, 42, 42)
            text(s(R.string.restore_this_backup), 40, Weight.SEMI, line = 48, place = size(w = FILL)).shrinks()
            val time = "${words.day(backup.at)}, ${words.time(backup.at)}"
            text(s(if (usb) R.string.from_the_stick else R.string.from_this_device, time), 24, Weight.REGULAR, kit.colors.muted, 32, Place(top = 6, bottom = 20, w = FILL)).shrinks()
            fun line(name: Int, what: List<String>) = box(size(w = FILL, h = 61)) {
                area(Shop.DIVIDER, Place(left = 0, right = 0, top = 0, h = 1))
                row(Place(left = 0, right = 0, top = 1, bottom = 0), 24) {
                    text(s(name), 24, Weight.REGULAR, kit.colors.muted, place = size(grow = 1))
                    text(what.joinToString(", ").ifEmpty { s(R.string.none) }, 25, Weight.SEMI).widest(kit.px(560)).shrinks()
                }
            }
            line(R.string.profiles, backup.names.map { it.ifEmpty { s(R.string.everyday) } })
            line(R.string.themes, backup.themeNames())
            text(s(R.string.profiles_are_replaced), 24, Weight.REGULAR, line = 33, place = Place(top = 20, w = FILL), lines = 4)
            box(Place(top = 28, w = FILL, h = 84)) {
                answers(s(R.string.keep_what_i_have), s(R.string.replace_my_profiles), Place(w = FILL, h = 84), true) {
                    Backup.restore(home.app, backup)
                    prefs.welcomed = true
                    home.begin(HomePage(home))
                    home.redraw()
                    home.app.sources.look()
                    home.hint(R.string.backup_is_back)
                }
            }
        }
    }
}

/** Shows a theme that was opened from a file, before it is used. */
class ThemePage(home: HomeActivity, private val text: String, private val theme: Theme, private val usb: Boolean) : SettingsDialog(home) {
    private var apps = true

    override fun Box.build() {
        val wide = kit.screen.form == Form.WIDE
        val look = Look(theme.palette(home.app.hour()), theme.accent(theme.tint))
        if (wide) window(1280, 394) {
            put(Mini(this@ThemePage, kit, look, theme.layout), at(42, 38, 640, 240)) { clip(18, true) }
            appsToo(Place(left = 42, top = 296, w = 640, h = 56))
            column(Place(left = 722, right = 42, top = 38)) { about() }
            box(Place(left = 722, right = 42, bottom = 42, h = 84)) { choice() }
        } else window(1040, WRAP) {
            column(Place(w = FILL), 24) {
                pad(kit, 42, 38, 42, 42)
                row(size(w = FILL), 32) {
                    gravity = Gravity.TOP
                    put(Mini(this@ThemePage, kit, look, theme.layout), size(w = 400, h = 225)) { clip(18, true) }
                    column(size(grow = 1)) { about() }
                }
                box(size(w = FILL, h = 56)) { appsToo(Place(w = FILL, h = FILL)) }
                box(size(w = FILL, h = 84)) { choice() }
            }
        }
    }

    private fun Stack.about() {
        text(theme.name, 48, Weight.SEMI, line = 56, place = size(w = FILL)).shrinks()
        text(s(if (usb) R.string.version_from_the_stick else if (theme.studio) R.string.made_in_the_studio else R.string.version_n, theme.version), 24, Weight.REGULAR, kit.colors.muted, 32, Place(top = 4, w = FILL))
        text(s(R.string.checked_and_fits), 24, Weight.REGULAR, line = 33, place = Place(top = 18, w = FILL), lines = 4)
    }

    private fun Box.appsToo(place: Place) = row(place, 16) {
        column(size(grow = 1), 2) {
            text(s(R.string.also_use_its_apps), 25, Weight.SEMI, line = 30, place = size(w = FILL)).shrinks()
            text(s(R.string.for_the_places), 19, Weight.REGULAR, kit.colors.muted, 24, size(w = FILL)).shrinks()
        }
        put(Toggle(kit)).live { on = apps }
        tap(s(R.string.also_use_its_apps)) {
            apps = !apps
            live.changed()
        }
    }

    private fun Box.choice() = answers(s(R.string.not_now), s(R.string.use_this_theme), Place(w = FILL, h = 84), false) {
        val themes = home.app.themes
        val kept = themes.keep(text)
        themes.choose(kept)
        if (apps) use(kept)
        home.begin(HomePage(home))
        home.redraw()
    }

    /** Puts the theme's kinds of apps into the bar, as far as this device has them. */
    private fun use(theme: Theme) {
        if (Slot.APPS.none { it in theme.slots }) return
        for (slot in Slot.APPS) {
            val glyph = Glyph.entries.find { it.name == theme.slots[slot] }
            prefs.slot(slot, glyph?.let { home.app.apps.of(it) }?.key() ?: "")
        }
        theme.slots[Slot.GO]?.let { prefs.slot(Slot.GO, it) }
    }

    companion object {
        /** Reads the file and shows what is in it, or says why it cannot be used. */
        fun open(home: HomeActivity) = Files.open(home, listOf("*/*"), listOf("odtheme", "json")) { file ->
            try {
                val text = file.text()
                home.open(ThemePage(home, text, Theme.read(text, ""), file.usb))
            } catch (e: Exception) {
                Log.write("Themes", "Cannot use ${file.name}", e)
                home.hint(R.string.not_a_theme)
            }
        }
    }
}

/** A list of files, for radios on which Android has none of its own. */
class FilesPage(home: HomeActivity, private val extensions: List<String>, private val then: (Files.Found) -> Unit) : Dialog(home) {
    private var found: List<Files.Found>? = null

    override fun opened() = Files.find(home, extensions) {
        found = it
        live.changed()
    }

    override fun shape() = found?.size

    override fun Box.build() = window(960, 600) {
        text(s(R.string.choose_a_file), 40, Weight.SEMI, line = 48, place = Place(left = 42, right = 280, top = 36)).shrinks()
        button(s(R.string.cancel), 24, Place(right = 42, top = 28, w = 200, h = 64), 18, kit.colors.ground, kit.colors.text, kit.colors.edge) { home.close(this@FilesPage) }
        val files = found
        scroll(Place(left = 42, right = 42, top = 116, bottom = 0)) {
            if (files.isNullOrEmpty()) text(if (files == null) s(R.string.looking) else s(R.string.no_such_file, extensions.joinToString(", ") { ".$it" }), 26, Weight.REGULAR, kit.colors.muted, 36, Place(top = 12, w = FILL), lines = 4)
            for (file in files.orEmpty()) box(size(w = FILL, h = 96)) {
                area(if (kit.colors.light) kit.colors.line else Shop.DIVIDER, Place(left = 0, right = 0, top = 0, h = 1))
                row(Place(left = 0, right = 0, top = 1, bottom = 0), 20) {
                    column(size(grow = 1), 2) {
                        text(file.name, 25, Weight.SEMI, line = 30, place = size(w = FILL)).shrinks()
                        text("${words.day(file.at)}, ${s(if (file.usb) R.string.usb_stick else R.string.this_device)}", 19, Weight.REGULAR, kit.colors.muted, 24, size(w = FILL)).shrinks()
                    }
                }
                tap(file.name) {
                    home.close(this@FilesPage)
                    then(file)
                }
            }
        }
    }
}
