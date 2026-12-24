package me.ri3d.dashboard.page

import android.content.Intent
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Files
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Things
import me.ri3d.dashboard.live.Apps
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.WRAP
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.ground
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.settings.PlacesPage
import me.ri3d.dashboard.page.settings.SettingsPage

/** One app in a grid: its sign on a plate, its name under it. */
fun Host.app(page: Page, app: Apps.App, high: Number, top: Number, plate: Number, radius: Number, sign: Number, under: Number, tap: () -> Unit): Box =
    box(size(h = high)) {
        val home = page.home
        ground(Plate(kit).round(18))
        box(Place(top = top, w = plate, h = plate, align = Gravity.CENTER_HORIZONTAL)) {
            plate(kit, kit.colors.tile, radius)
            val large = app.glyph == null || home.app.things.picture(app.key()) != null
            put(Sign(page, kit, sign.toFloat() * if (large) 1.24f else 1f), Place(align = Gravity.CENTER)).live { show(app) }
        }
        text(home.nameOf(app), 23, Weight.MEDIUM, line = 28, place = Place(left = 6, right = 6, top = top.toFloat() + plate.toFloat() + under.toFloat()), side = Label.Side.CENTER).shrinks()
        tap(home.nameOf(app), tap)
    }

private fun Page.found(text: String): List<Apps.App> {
    val want = text.trim().lowercase()
    return home.app.apps.all.filter { want.isEmpty() || want in home.nameOf(it).lowercase() }
}

/** Every app on the radio. */
class AppsPage(home: HomeActivity) : Page(home) {
    override val bar = true
    private var find = ""

    override fun Box.build() {
        setBackgroundColor(kit.colors.ground)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 40
        head(this, s(R.string.all_apps), at(edge, 26, h = 72))
        val field = if (wide) 420 else 330
        text(s(R.string.hold_an_app), 23, Weight.MEDIUM, kit.colors.muted, 28, Place(right = edge + field + 40, top = 48))
        search(Place(right = edge, top = 26, w = field, h = 72), s(R.string.search), find) {
            find = it
            live.changed()
        }
        scroll(Place(left = edge, right = edge, top = 118, bottom = 0)) {
            part(size(w = FILL), { find to home.app.apps.all.map { it.id to prefs.appName(it.id) } }) {
                val apps = found(find)
                if (apps.isEmpty()) text(if (find.isBlank()) s(R.string.reading_apps) else s(R.string.no_app_has_this_name), 28, Weight.REGULAR, line = 38, place = at(0, 14))
                else grid(((kit.screen.w - 2 * edge + 12) / 227).toInt(), 12, 0) {
                    for (app in apps) app(this@AppsPage, app, 212, 28, 116, 30, 63, 12) { home.launch(app) }.setOnLongClickListener {
                        home.open(AppMenu(home, app))
                        true
                    }
                }
            }
        }
    }
}

/** A window over the page, in the middle of the screen. */
abstract class Dialog(home: HomeActivity) : Page(home) {
    override val layer = Layer.DIALOG
    private val under = home.base

    /** Over the settings it has their colours, everywhere else those of the sky. */
    override fun look(): Look = if (under is SettingsPage) under.look() else super.look()

    /** A tap beside the window closes it. */
    open val leaves = true

    protected fun Box.window(w: Number, h: Number, content: Box.() -> Unit) {
        setBackgroundColor(SCRIM)
        tap(s(R.string.close)) { if (leaves) home.close(this@Dialog) }
        val wide = minOf(w.toFloat(), kit.screen.w - 48)
        val high = if (h.toFloat() > 0) minOf(h.toFloat(), kit.screen.h - 32) else h.toFloat()
        box(Place(w = wide, h = high, align = Gravity.CENTER)) {
            plate(kit, kit.colors.sky, 32, kit.colors.edge)
            isClickable = true
            content()
        }
    }

    companion object {
        const val SCRIM = 0xCC030A0A.toInt()
    }
}

/** What can be done with an app, after holding it. */
class AppMenu(home: HomeActivity, private val app: Apps.App) : Dialog(home) {
    override fun Box.build() = window(960, 550) {
        box(at(42, 38, 96, 96)) {
            plate(kit, kit.colors.ground, 25)
            put(Sign(this@AppMenu, kit, if (app.glyph == null) 66 else 53), Place(align = Gravity.CENTER)).live { show(app) }
        }
        text(home.nameOf(app), 48, Weight.SEMI, line = 58, place = Place(left = 162, right = 306, top = 57)).shrinks()
        button(s(R.string.open), 32, Place(right = 42, top = 40, w = 240, h = 92), 22, kit.colors.text, kit.colors.ground) {
            home.close(this@AppMenu)
            home.launch(app)
        }
        grid(2, 12, 12, Place(left = 42, right = 42, top = 160)) {
            fun choice(icon: String, title: Int, sub: Int, open: () -> Unit) =
                tile(TileStyle.CHOICE, size(h = 108), Fact(icon, s(title), s(sub), open), kit.colors.ground)
            choice(Icon.STAR, R.string.put_in_the_bar, R.string.always_at_the_bottom, ::intoTheBar)
            choice(Icon.FOLDER, R.string.put_in_a_folder, R.string.tools_or_a_new_one) { home.swap(IntoFolder(home, app)) }
            choice(Icon.PENCIL, R.string.another_name, R.string.only_shown_here) {
                home.swap(NamePage(home, s(R.string.another_name), home.nameOf(app)) { prefs.appName(app.id, it.takeIf { it.isNotBlank() && it != app.label }) })
            }
            choice(Icon.PICTURE, R.string.another_picture, R.string.png_jpeg_webp, ::picture)
            choice(Icon.GEAR, R.string.details_in_android, R.string.storage_permissions_stop) {
                home.close(this@AppMenu)
                home.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Apps.packageUri(app.packageName)))
            }
            // An app that came with the radio cannot be removed.
            if (!app.system) choice(Icon.BIN, R.string.remove_the_app, R.string.android_asks_once_more) {
                home.close(this@AppMenu)
                home.start(Intent(Intent.ACTION_DELETE, Apps.packageUri(app.packageName)))
            }
        }
    }

    private fun intoTheBar() {
        home.close(this)
        val key = app.key()
        if (Slot.APPS.any { prefs.slot(it) == key }) return home.hint(R.string.it_is_in_the_bar)
        val free = Slot.APPS.find { home.thing(prefs.slot(it)) == null }
        if (free == null) home.open(PlacesPage(home, Slot.APP1)) else {
            prefs.slot(free, key)
            home.hint(R.string.it_is_in_the_bar)
            live.changed()
        }
    }

    private fun picture() {
        home.close(this)
        Files.open(home, listOf("image/*"), listOf("png", "jpg", "jpeg", "webp")) { file ->
            val picture = Files.picture(file, 192)
            if (picture == null) home.hint(R.string.no_picture_in_it) else {
                home.app.things.keepPicture(app.key(), picture)
                home.redraw()
            }
        }
    }
}

/** Asks for a name. */
class NamePage(home: HomeActivity, private val title: String, private val start: String, private val most: Int = 24, private val done: (String) -> Unit) : Dialog(home) {
    override fun Box.build() = window(760, WRAP) {
        (layoutParams as FrameLayout.LayoutParams).run {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = kit.px(40)
        }
        var name = start
        fun finish() {
            home.close(this@NamePage)
            done(name.trim())
            home.redraw()
        }
        column(Place(left = 0, right = 0), 24) {
            pad(kit, 40, 34)
            text(title, 40, Weight.SEMI, line = 48)
            lateinit var field: Field
            box(size(w = FILL, h = 84)) {
                plate(kit, kit.colors.ground, 18, kit.colors.edge)
                field = put(Field(kit, 30, "", start, most, ::finish) { name = it }, Place(left = 28, right = 28, top = 0, bottom = 0))
            }
            row(size(w = FILL, h = 84), 12) {
                button(s(R.string.cancel), 26, size(h = FILL, grow = 1), 20, kit.colors.ground, kit.colors.text, kit.colors.edge) { home.close(this@NamePage) }
                button(s(R.string.use_this_name), 26, size(h = FILL, grow = 1), 20, kit.colors.text, kit.colors.ground) { finish() }
            }
            field.showKeys()
        }
    }
}

/** The folders an app can go into. */
class IntoFolder(home: HomeActivity, private val app: Apps.App) : Dialog(home) {
    override fun Box.build() = window(860, WRAP) {
        column(Place(left = 0, right = 0), 12) {
            pad(kit, 40, 34)
            text(s(R.string.put_in_a_folder), 40, Weight.SEMI, line = 48, place = Place(bottom = 12))
            grid(2, 12) {
                val things = home.app.things
                for (folder in things.folders().take(7)) {
                    val fact = Fact(Icon.FOLDER, folder.name, home.words.apps(folder.apps.size)) {
                        if (app.id !in folder.apps) things.keep(Things.Folder(folder.id, folder.name, folder.apps + app.id))
                        home.close(this@IntoFolder)
                        home.hint(R.string.it_is_in_the_folder, folder.name)
                    }
                    tile(TileStyle.CHOICE, size(h = 108), fact, kit.colors.ground)
                }
                tile(TileStyle.CHOICE, size(h = 108), Fact(Icon.PLUS, s(R.string.new_folder), s(R.string.several_apps)) {
                    val folder = things.keep(Things.Folder(0, s(R.string.tools), listOf(app.id)))
                    home.swap(FolderEditPage(home, folder.id, null))
                }, kit.colors.ground)
            }
        }
    }
}

/** An open folder: it slides up over the page, the bar stays. */
class FolderPage(home: HomeActivity, private val number: Int) : Page(home) {
    override val layer = Layer.SHEET

    override fun shape() = home.app.things.folder(number)?.let { folder -> folder.name to folder.apps.filter { home.app.apps[it] != null } }

    override fun Box.build() {
        val folder = home.app.things.folder(number) ?: return
        val apps = folder.apps.mapNotNull { home.app.apps[it] }
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 40
        sheet(this, 356, s(R.string.close_the_folder)) {
            val side = if (wide) 400 else 330
            val room = kit.screen.w - 2 * edge - side - 32
            val large = apps.size <= if (wide) 4 else 3
            val columns = if (large) apps.size.coerceAtLeast(3) else (room / 170).toInt()
            scroll(at(edge, 48, room, 308)) {
                if (apps.isEmpty()) text(s(R.string.this_folder_is_empty), 28, Weight.REGULAR, kit.colors.muted, 38, Place(top = 40, w = FILL), lines = 2)
                grid(columns, if (large) 32 else 12, 8) {
                    for (app in apps) (
                        if (large) box(size(h = 280)) {
                            ground(Plate(kit).round(18))
                            box(Place(top = 43, w = 140, h = 140, align = Gravity.CENTER_HORIZONTAL)) {
                                plate(kit, kit.colors.tile, 36)
                                put(Sign(this@FolderPage, kit, if (app.glyph == null) 96 else 77), Place(align = Gravity.CENTER)).live { show(app) }
                            }
                            text(home.nameOf(app), 28, Weight.MEDIUM, line = 34, place = Place(left = 0, right = 0, top = 203), side = Label.Side.CENTER).shrinks()
                            tap(home.nameOf(app)) { home.launch(app) }
                        } else app(this@FolderPage, app, 150, 6, 96, 25, 53, 10) { home.launch(app) }
                        ).setOnLongClickListener {
                        home.open(AppMenu(home, app))
                        true
                    }
                }
            }
            column(Place(right = edge, top = 48, w = side), 12) {
                text(folder.name, 48, Weight.SEMI, line = 56, place = Place(bottom = 32, w = FILL)).shrinks()
                fun action(icon: String, stroke: Number, name: Int) = row(size(w = FILL, h = 84), 18) {
                    plate(kit, kit.colors.tile, 18, kit.colors.edge)
                    pad(kit, 28)
                    icon(icon, 30, stroke)
                    text(s(name), 25, Weight.MEDIUM, place = size(grow = 1)).shrinks()
                    tap(s(name)) { home.standing { home.open(FolderEditPage(home, number, null)) } }
                }
                action(Icon.PLUS, 1.8, R.string.add_an_app)
                action(Icon.PENCIL, 1.7, R.string.change_this_folder)
            }
        }
    }
}

/** An area that comes from below and leaves the bar free. */
fun Page.sheet(over: Box, high: Number, close: String, content: Box.() -> Unit) = over.run {
    setBackgroundColor(0x94030A0A.toInt())
    tap(close) { home.back() }
    box(Place(left = 0, right = 0, bottom = 0, h = high)) {
        ground(Plate(kit).round(28, 28, 0, 0).apply { fill = kit.colors.ground })
        isClickable = true
        box(Place(top = 0, w = 144, h = 44, align = Gravity.CENTER_HORIZONTAL)) {
            icon(Icon.DOWN, 34, 2, kit.colors.muted, Place(align = Gravity.CENTER))
            tap(close) { home.back() }
        }
        content()
    }
}

/** Chooses what a place in the bar holds. */
class PickPage(home: HomeActivity, private val slot: Slot) : Page(home) {
    private var find = ""

    private fun choose(key: String) {
        prefs.slot(slot, key)
        home.close(this)
        // Where the bar cannot be seen, nothing else would tell that it worked.
        if (slot.isApp && key.isNotEmpty() && !home.base.bar) home.hint(R.string.it_is_in_the_bar)
        live.changed()
    }

    override fun Box.build() {
        setBackgroundColor(kit.colors.ground)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 40
        val left = if (wide) 500 else 380
        head(this, s(R.string.what_goes_here), at(edge, 26, h = 72))
        search(Place(right = edge, top = 26, w = if (wide) 420 else 330, h = 72), s(R.string.search), find) {
            find = it
            live.changed()
        }
        text(s(R.string.not_a_single_app), 24, Weight.MEDIUM, kit.colors.muted, 32, at(edge, 116))
        column(at(edge, 160, left), 12) {
            tile(TileStyle.CHOICE, size(w = FILL, h = 108), Fact(Icon.FOLDER, s(R.string.new_folder), s(R.string.several_apps)) {
                val folder = home.app.things.keep(Things.Folder(0, s(R.string.tools), emptyList()))
                home.swap(FolderEditPage(home, folder.id, slot))
            })
            tile(TileStyle.CHOICE, size(w = FILL, h = 108), Fact(Icon.TURN_RIGHT, s(R.string.inside_an_app), s(R.string.route_contact_playlist)) {
                Links.ask(home) { key -> choose(key) }
            })
            tile(TileStyle.CHOICE, size(w = FILL, h = 108), Fact(Icon.EMPTY, s(R.string.leave_it_empty)) { choose("") })
            // Folders that are not in the bar can come back.
            for (folder in home.app.things.folders().filter { f -> Slot.APPS.none { prefs.slot(it) == "folder:${f.id}" } }.take(1)) {
                tile(TileStyle.CHOICE, size(w = FILL, h = 108), Fact(Icon.FOLDER, folder.name, home.words.apps(folder.apps.size)) { choose("folder:${folder.id}") })
            }
        }
        val from = edge + left + 48
        text(s(R.string.an_app), 24, Weight.MEDIUM, kit.colors.muted, 32, at(from, 116))
        scroll(Place(left = from, right = edge, top = 160, bottom = 0)) {
            part(size(w = FILL), { find to home.app.apps.all.map { it.id } }) {
                val apps = found(find)
                if (apps.isEmpty()) text(s(R.string.no_app_has_this_name), 28, Weight.REGULAR, line = 38, place = at(0, 12))
                else grid(((kit.screen.w - from - edge + 12) / 200).toInt(), 12, 8) {
                    for (app in apps) app(this@PickPage, app, 158, 9, 100, 26, 54, 12) { choose(app.key()) }
                }
            }
        }
    }
}

/** What a folder is called and which apps are in it. Everything holds at once. */
class FolderEditPage(home: HomeActivity, private val number: Int, private val slot: Slot?) : Page(home) {
    private var find = ""
    private val folder get() = home.app.things.folder(number)

    override fun closed() {
        val folder = folder ?: return
        if (folder.apps.isEmpty()) home.app.things.removeFolder(number)
        else if (slot != null) prefs.slot(slot, "folder:$number")
        live.changed()
    }

    override fun Box.build() {
        setBackgroundColor(kit.colors.ground)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 40
        val left = if (wide) 500 else 380
        val things = home.app.things
        head(this, s(R.string.what_goes_in_this_folder), at(edge, 26, h = 72))
        search(Place(right = edge, top = 26, w = if (wide) 420 else 330, h = 72), s(R.string.search), find) {
            find = it
            live.changed()
        }
        text(s(R.string.its_name), 24, Weight.MEDIUM, kit.colors.muted, 32, at(edge, 116))
        column(at(edge, 160, left), 12) {
            box(size(w = FILL, h = 84)) {
                plate(kit, kit.colors.tile, 18, kit.colors.edge)
                put(Field(kit, 28, s(R.string.tools), folder?.name.orEmpty(), 20) { name ->
                    folder?.let { things.keep(Things.Folder(number, name.trim().ifEmpty { s(R.string.tools) }, it.apps)) }
                }, Place(left = 28, right = 28, top = 0, bottom = 0))
            }
            button(s(R.string.done), 28, size(w = FILL, h = 84), 18, kit.colors.text, kit.colors.ground) { home.back() }
            row(size(w = FILL, h = 84), 18) {
                pad(kit, 28)
                plate(kit, 0, 18)
                val danger = if (kit.colors.light) 0xFFA33022.toInt() else Shop.DANGER
                icon(Icon.BIN, 30, 1.7, danger)
                text(s(R.string.remove_this_folder), 25, Weight.MEDIUM, danger, place = size(grow = 1)).shrinks()
                tap(s(R.string.remove_this_folder)) {
                    things.removeFolder(number)
                    home.goHome()
                }
            }
        }
        val from = edge + left + 48
        text("", 24, Weight.MEDIUM, kit.colors.muted, 32, at(from, 116)).live { text = home.words.apps(folder?.apps?.size ?: 0) }
        scroll(Place(left = from, right = edge, top = 160, bottom = 0)) {
            part(size(w = FILL), { find to home.app.apps.all.map { it.id } }) {
                val apps = found(find)
                if (apps.isEmpty()) text(s(R.string.no_app_has_this_name), 28, Weight.REGULAR, line = 38, place = at(0, 12))
                else grid(((kit.screen.w - from - edge + 12) / 200).toInt(), 12, 8) {
                    for (app in apps) app(this@FolderEditPage, app, 158, 9, 100, 26, 54, 12) {
                        folder?.let { things.keep(Things.Folder(number, it.name, if (app.id in it.apps) it.apps - app.id else it.apps + app.id)) }
                        live.changed()
                    }.run {
                        val mark = tick(Place(top = 0, w = 40, h = 40, align = Gravity.CENTER_HORIZONTAL, left = 48))
                        live {
                            val on = folder?.apps?.contains(app.id) == true
                            mark.shown = on
                            mark.tick(on)
                            isSelected = on
                        }
                    }
                }
            }
        }
    }
}

/** For what takes both eyes: it waits until the car stands. */
fun HomeActivity.standing(then: () -> Unit) = if (app.live.car.moves) hint(R.string.only_while_standing) else then()
