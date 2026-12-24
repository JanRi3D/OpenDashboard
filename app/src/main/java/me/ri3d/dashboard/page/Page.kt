package me.ri3d.dashboard.page

import android.view.View
import android.view.ViewParent
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.live.Live
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Screen
import me.ri3d.dashboard.look.put

/**
 * One page of the app. [build] describes it once; what changes while it is open is written with [live],
 * and what changes its arrangement goes into [shape].
 */
abstract class Page(val home: HomeActivity) {
    enum class Layer {
        /** Fills the screen, or what the bar leaves of it. */
        PAGE,
        /** Slides over the page and leaves the bar free. */
        SHEET,
        /** Lies over everything. */
        DIALOG,
    }

    open val layer = Layer.PAGE

    /** Whether the bar stays under the page. */
    open val bar = false

    val prefs: Prefs get() = home.app.prefs
    val live: Live get() = home.app.live
    val words: Words get() = home.words

    open fun look(): Look = home.app.look()

    /** The size of a unit. On small screens a page gets smaller units, so that it has room for about as much as on others. */
    open fun screen(screen: Screen): Screen = if (screen.form == Form.COMPACT) screen.scaled(0.72f) else screen

    /** As soon as this is no longer equal, the page is built anew. */
    open fun shape(): Any? = null

    protected abstract fun Box.build()

    /** The way back within the page, if there is one. */
    open fun back(): Boolean = false

    open fun opened() = Unit

    open fun closed() = Unit

    fun s(id: Int, vararg values: Any): String = words.get(id, *values)

    /** The view of the page. The activity asks for it when the page comes to the front. */
    fun view(kit: Kit): Part = Part(kit, { shape() }) { build() }
}

/** A part of a page that is built anew as soon as its [key] changes. */
class Part(kit: Kit, private val key: () -> Any?, private val content: Box.() -> Unit) : Box(kit) {
    private val updates = ArrayList<() -> Unit>()
    private var built: Any? = this

    /** Shows what is true now. */
    fun refresh() {
        val key = key()
        if (key != built) {
            built = key
            updates.clear()
            removeAllViews()
            content()
        } else {
            for (i in updates.indices) updates.getOrNull(i)?.invoke()
        }
    }

    fun add(update: () -> Unit) {
        updates += update
    }
}

/** A part of a page with a [key] of its own, so that the rest stays as it is when the part changes. */
fun Host.part(place: Place = Place(), key: () -> Any?, content: Box.() -> Unit): Part {
    val part = put(Part(kit, key, content), place)
    part.live { refresh() }
    return part
}

/** Keeps a view up to date: [update] runs now, and again whenever something in [Live] or the settings changed. */
fun <V : View> V.live(update: V.() -> Unit): V {
    var above: ViewParent? = parent
    while (above != null && above !is Part) above = above.parent
    (above as Part? ?: error("Only views on a page can be kept up to date")).add { update() }
    update()
    return this
}

fun Page.unknown(): String = s(R.string.unknown)
