package me.ri3d.dashboard.page.settings

import android.view.Gravity
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.solid
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.AUTO
import me.ri3d.dashboard.page.LAST
import me.ri3d.dashboard.page.PickPage
import me.ri3d.dashboard.page.Show
import me.ri3d.dashboard.page.Sign
import me.ri3d.dashboard.page.Thing
import me.ri3d.dashboard.page.key
import me.ri3d.dashboard.page.live
import me.ri3d.dashboard.page.nameOf
import me.ri3d.dashboard.page.part
import me.ri3d.dashboard.page.showIn
import me.ri3d.dashboard.page.standing
import me.ri3d.dashboard.page.thing

/** What stands where on the home screen. */
class PlacesPage(home: HomeActivity, private var slot: Slot = Slot.UPPER) : SettingsPage(home, Section.PLACES) {
    override fun Stack.actions() {
        action(s(R.string.as_it_was_designed), Icon.AGAIN) {
            home.standing {
                for (slot in Slot.entries) prefs.slot(slot, null)
                live.changed()
            }
        }
    }

    override fun Box.content() = columns(
        Column(980f) {
            head(s(R.string.tap_a_place_to_change))
            if (wide) {
                // Drawn for a width of 980, and as wide as the column.
                val factor = (kit.screen.w - from - edge - 56) * 980 / 1488 / 980
                box(size(w = FILL, h = 368 * factor)) { wide(factor) }
            } else {
                val factor = (if (home.form == Form.SQUARE) (kit.screen.w - from - edge - 56) / 2 else kit.screen.w - from - edge) / 640
                box(size(w = FILL, h = 360 * factor)) { narrow(factor) }
            }
            box(size(h = 22))
            note(s(R.string.about_places), top = 0).widest(kit.px(900))
        },
        Column(508f) {
            part(size(w = FILL), { listOf(slot, home.app.apps.all.map { it.id }, home.app.things.folders().map { it.id to it.name }) }) {
                put(Stack(kit, true, 0), size(w = FILL)) { choices() }
            }
        },
    )

    private fun Box.wide(factor: Float) {
        plate(kit, kit.colors.ground, 20)
        box(at(0, 0, 376 * factor, 300 * factor)) { ground(Plate(kit).round(20, 0, 0, 0).apply { fill = Shop.PREVIEW }) }
        fun spot(slot: Slot, x: Int, y: Int, w: Int, h: Int, size: Int) = place(slot, at(x * factor, y * factor, w * factor, h * factor), size * factor)
        spot(Slot.SKY, 29, 49, 318, 151, 31)
        spot(Slot.GO, 29, 212, 318, 67, 26)
        spot(Slot.UPPER, 404, 49, 245, 151, 21)
        spot(Slot.LEFT, 404, 212, 118, 67, 21)
        spot(Slot.RIGHT, 531, 212, 118, 67, 21)
        spot(Slot.SIDE, 678, 49, 274, 231, 21)
        spot(Slot.BAR_LEFT, 87, 308, 162, 51, 21)
        for ((i, app) in Slot.APPS.withIndex()) app(app, at((264 + 62 * i) * factor, 307 * factor, 54 * factor, 54 * factor), 32 * factor)
        icon(Icon.SQUARES, 28 * factor, 1.7, kit.colors.muted, at(579 * factor, 320 * factor))
        spot(Slot.BAR_RIGHT, 618, 308, 334, 51, 21)
    }

    private fun Box.narrow(factor: Float) {
        plate(kit, kit.colors.ground, 20)
        box(at(0, 0, 400 * factor, 294 * factor)) { ground(Plate(kit).round(20, 0, 0, 0).apply { fill = Shop.PREVIEW }) }
        fun spot(slot: Slot, x: Int, y: Int, w: Int, h: Int, size: Int) = place(slot, at(x * factor, y * factor, w * factor, h * factor), size * factor)
        spot(Slot.SKY, 26, 44, 348, 152, 30)
        spot(Slot.GO, 26, 208, 348, 66, 26)
        spot(Slot.LEFT, 416, 44, 204, 70, 20)
        spot(Slot.UPPER, 416, 124, 204, 70, 20)
        spot(Slot.RIGHT, 416, 204, 204, 70, 20)
        spot(Slot.BAR_LEFT, 62, 303, 136, 48, 20)
        for ((i, app) in Slot.APPS.take(3).withIndex()) app(app, at((214 + 56 * i) * factor, 303 * factor, 48 * factor, 48 * factor), 28 * factor)
        icon(Icon.SQUARES, 24 * factor, 1.7, kit.colors.muted, at(390 * factor, 315 * factor))
        spot(Slot.BAR_RIGHT, 430, 303, 190, 48, 20)
    }

    /** The two lines around a place: it is chosen, or it can be. */
    private fun Box.frame(slot: Slot, dashed: Boolean) = live {
        val on = this@PlacesPage.slot == slot
        isSelected = on
        plate.dashed = dashed && !on
        plate.border = if (on) 3f else 2f
        plate.edge = if (on) kit.colors.text else if (dashed) kit.colors.text.fade(0.5f) else 0
    }

    private fun Box.place(slot: Slot, place: Place, size: Float) = box(place) {
        val main = slot == Slot.GO
        plate(kit, if (main) kit.look.main else if (slot == Slot.SKY) 0 else kit.colors.tile, 14)
        text("", size, Weight.SEMI, if (main) kit.look.accent.ink else kit.colors.text, 26, Place(w = FILL, align = Gravity.CENTER), lines = 2, side = Label.Side.CENTER).shrinks().run {
            pad(kit, 8, 0)
            live { text = holds(slot) }
        }
        frame(slot, !main && slot != Slot.BAR_LEFT && slot != Slot.BAR_RIGHT)
        tap(s(name(slot))) { choose(slot) }
    }

    private fun Box.app(slot: Slot, place: Place, size: Float) = box(place) {
        plate(kit, kit.colors.tile, 14)
        val sign = put(Sign(this@PlacesPage, kit, size), Place(align = Gravity.CENTER))
        val folder = solid(Icon.FILES, size, place = Place(align = Gravity.CENTER))
        live {
            val thing = home.thing(prefs.slot(slot))
            sign.show(thing?.takeIf { it.folder == null })
            folder.path = if (thing?.folder != null) Icon.FILES else ""
        }
        frame(slot, false)
        tap(title(slot)) { choose(slot) }
    }

    private fun choose(slot: Slot) {
        this.slot = slot
        live.changed()
    }

    private fun name(slot: Slot): Int = when (slot) {
        Slot.SKY -> R.string.place_sky
        Slot.GO -> R.string.main_button
        Slot.UPPER -> if (wide) R.string.place_upper else R.string.place_second
        Slot.LEFT -> if (wide) R.string.place_left else R.string.place_first
        Slot.RIGHT -> if (wide) R.string.place_right else R.string.place_third
        Slot.SIDE -> R.string.place_side
        Slot.BAR_LEFT -> R.string.place_bar_left
        Slot.BAR_RIGHT -> R.string.place_bar_right
        else -> R.string.app_n
    }

    private fun title(slot: Slot) = if (slot.isApp) s(R.string.app_n, slot.ordinal - Slot.APP1.ordinal + 1) else s(name(slot))

    private fun holds(slot: Slot): String = if (slot != Slot.GO) s(showIn(slot).label) else GO.find { it.first == (prefs.slot(slot) ?: AUTO) }?.let { s(it.second) } ?: s(R.string.android_auto)

    /** Everything that fits into the chosen place. */
    private fun Stack.choices() {
        val slot = slot
        head(title(slot))
        if (slot == Slot.GO) {
            for ((value, label) in GO) option(s(label), on = { (prefs.slot(slot) ?: AUTO) == value }) { home.standing { prefs.slot(slot, value) } }
            return
        }
        if (!slot.isApp) {
            for (show in Show.choices(slot)) option(s(show.label), on = { showIn(slot) == show }) { home.standing { prefs.slot(slot, show.name) } }
            return
        }
        // First what stands in the bar already, then folders and links, then every other app.
        val apps = home.app.apps.all
        val things = Slot.APPS.mapNotNull { home.thing(prefs.slot(it)) } +
            home.app.things.folders().map { Thing("folder:${it.id}", it.name, folder = it) } +
            apps.sortedBy { if (it.glyph != null && it.glyph != Glyph.SETTINGS) 0 else 1 }.map { Thing(it.key(), home.nameOf(it), app = it) }
        for (thing in things.distinctBy { it.key }) option(thing.name, on = { prefs.slot(slot) == thing.key }) { home.standing { prefs.slot(slot, thing.key) } }
        option(s(R.string.leave_it_empty), on = { prefs.slot(slot).isNullOrEmpty() }) { home.standing { prefs.slot(slot, "") } }
        more(s(R.string.folder_or_inside_an_app), high = 88) { home.standing { home.open(PickPage(home, slot)) } }
    }

    private companion object {
        val GO = listOf(
            AUTO to R.string.android_auto, Glyph.MAPS.name to R.string.maps, LAST to R.string.app_used_last,
            Glyph.RADIO.name to R.string.radio, Glyph.MUSIC.name to R.string.music,
        )
    }
}
