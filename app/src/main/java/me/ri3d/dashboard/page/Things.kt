package me.ri3d.dashboard.page

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Things
import me.ri3d.dashboard.live.Apps
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.IconView
import me.ri3d.dashboard.look.Kit

/** Something that can be opened from a place in the bar: an app, a folder, or a link into an app. */
class Thing(val key: String, val name: String, val app: Apps.App? = null, val folder: Things.Folder? = null, val link: Things.Link? = null)

fun Apps.App.key() = "app:$id"

/** The name the user gave the app, or the one it brought. */
fun HomeActivity.nameOf(app: Apps.App): String = this.app.prefs.appName(app.id) ?: if (app.glyph == Glyph.SETTINGS) words[R.string.android_settings] else app.label

/** What a place holds; null when it is empty, or when what it held is gone. */
fun HomeActivity.thing(key: String?): Thing? {
    if (key.isNullOrEmpty()) return null
    val what = key.substringAfter(':')
    return when (key.substringBefore(':')) {
        "app" -> app.apps[what]?.let { Thing(key, nameOf(it), app = it) }
        "folder" -> what.toIntOrNull()?.let { app.things.folder(it) }?.let { Thing(key, it.name, folder = it) }
        "link" -> what.toIntOrNull()?.let { app.things.link(it) }?.let { Thing(key, it.name, link = it, app = app.apps.ofPackage(it.packageName)) }
        else -> null
    }
}

fun HomeActivity.open(thing: Thing) {
    when {
        thing.folder != null -> open(FolderPage(this, thing.folder.id))
        thing.link != null -> Links.start(this, thing.link.intent)
        thing.app != null -> launch(thing.app)
    }
}

fun HomeActivity.launch(app: Apps.App) {
    this.app.prefs.lastApp = app.id
    if (app.glyph == Glyph.AUTO) startAuto() else start(this.app.apps.intent(app.id))
}

/** Opens the first app of a kind; without one the list of all apps, so that the user can point to it. */
fun HomeActivity.openKind(glyph: Glyph) = app.apps.of(glyph)?.let { launch(it) } ?: open(AppsPage(this))

fun HomeActivity.profileName(): String = app.prefs.profileName.ifEmpty { words[R.string.everyday] }

/** What the main button does. */
class Go(val name: String, val icon: String, val auto: Boolean, val open: () -> Unit)

fun Page.go(): Go {
    val chosen = prefs.slot(Slot.GO)
    val apps = home.app.apps
    val app = when (chosen) {
        null, "", AUTO -> null
        LAST -> apps[prefs.lastApp]
        else -> Glyph.entries.find { it.name == chosen }?.let { apps.of(it) } ?: home.thing(chosen)?.app
    } ?: return Go(s(if (live.autoRuns) R.string.return_to_android_auto else R.string.start_android_auto), Icon.WHEEL, true) { home.startAuto() }
    return Go(s(R.string.open_app, home.nameOf(app)), app.glyph?.icon ?: Icon.ARROW, false) { home.launch(app) }
}

/** The main button starts the app that was used last. */
const val LAST = "last"

/** The main button starts Android Auto. */
const val AUTO = "auto"

/** Opens Android Auto, or goes back to it. */
fun HomeActivity.startAuto() {
    val auto = app.apps.of(Glyph.AUTO) ?: return hint(R.string.no_android_auto)
    val intent = app.apps.intent(auto.id)
    if (app.live.autoRuns && auto.packageName == OPEN_AUTO) {
        // As a home screen, OpenAuto shows the running projection instead of its own first page.
        start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(ComponentName.unflattenFromString(auto.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } else start(intent)
}

const val OPEN_AUTO = "me.ri3d.openauto"

/** What stands for an app or a folder: a sign of the design, the app's own picture, or the first four of a folder. */
class Sign(private val page: Page, private val kit: Kit, private val size: Number) : View(kit.context) {
    private class Part(val path: String?, val color: Int, val picture: Drawable?)

    private var parts: List<Part> = emptyList()
    private val signs = HashMap<String, IconView>()
    private val side = kit.px(size)
    private var shown: Any? = null
    private var many = false

    fun show(thing: Thing?) {
        val apps = thing?.folder?.apps?.take(4) ?: emptyList()
        val key = listOf(thing?.key, apps, picture(thing?.key), thing?.app?.let(::own), apps.map { id -> page.home.app.apps[id]?.let(::own) })
        if (key == shown) return
        shown = key
        many = thing?.folder != null && picture(thing.key) == null
        parts = when {
            thing == null -> emptyList()
            picture(thing.key) != null -> listOf(Part(null, 0, BitmapDrawable(resources, picture(thing.key))))
            thing.folder != null -> apps.mapNotNull { id -> page.home.app.apps[id]?.let { part(it) } }
            thing.app != null -> listOf(part(thing.app))
            else -> listOf(Part(Icon.ARROW, kit.colors.text, null))
        }
        invalidate()
    }

    fun show(app: Apps.App) = show(Thing(app.key(), "", app = app))

    /** The app's own picture, if it is needed. */
    private fun own(app: Apps.App): Drawable? = if (app.glyph == null) page.home.app.apps.picture(app.id) else null

    private fun picture(key: String?): Bitmap? = key?.let { page.home.app.things.picture(it) }

    private fun part(app: Apps.App): Part {
        val own = picture(app.key())
        val glyph = app.glyph
        return when {
            own != null -> Part(null, 0, BitmapDrawable(resources, own))
            glyph != null -> Part(glyph.icon, if (kit.colors.light) glyph.light else glyph.dark, null)
            else -> Part(null, 0, page.home.app.apps.picture(app.id))
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(side, side)

    override fun onDraw(canvas: Canvas) {
        if (!many) return parts.firstOrNull()?.let { draw(canvas, it, 0, 0, side) } ?: Unit
        // Four small ones, as in the design: 23 of 53, with 7 between them.
        val small = side * 23 / 53
        val step = side - small
        for ((i, part) in parts.withIndex()) draw(canvas, part, i % 2 * step, i / 2 * step, small)
    }

    private fun draw(canvas: Canvas, part: Part, x: Int, y: Int, side: Int) {
        part.picture?.let {
            it.setBounds(x, y, x + side, y + side)
            it.draw(canvas)
            return
        }
        val path = part.path ?: return
        val icon = signs.getOrPut("$path $side") { IconView(kit, side / kit.unit, if (path == Icon.ARROW) 2 else 0).also { it.path = path } }
        icon.color = part.color
        icon.layout(0, 0, side, side)
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        icon.draw(canvas)
        canvas.restore()
    }
}
