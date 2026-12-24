package me.ri3d.dashboard.page

import android.view.Gravity
import android.view.View
import android.widget.ScrollView
import me.ri3d.dashboard.R
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Host
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.IconView
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.WRAP
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text

/** How a tile with an icon and two lines is measured. */
class TileStyle(
    val pad: Number, val icon: Number, val gap: Number, val title: Number, val titleLine: Number,
    val sub: Number, val subLine: Number, val between: Number, val radius: Number, val stroke: Number = 1.6, val lines: Int = 1,
) {
    companion object {
        /** On the home screen with the large clock. */
        val LARGE = TileStyle(32, 46, 28, 38, 44, 24, 30, 2, 24)
        val SQUARE = TileStyle(28, 42, 22, 34, 40, 22, 29, 0, 22, 1.7)
        val COMPACT = TileStyle(18, 30, 14, 24, 29, 17, 22, 0, 15, 1.7)
        /** In the middle of the home screen, before anything is set up. */
        val WIDE = TileStyle(28, 46, 28, 38, 44, 24, 30, 2, 24)
        /** The way to a car, beside the long scale and the round dial. */
        val WAY = TileStyle(34, 44, 24, 28, 35, 22, 28, 0, 24, 1.7)
        /** One of several things to choose from, on a page or in a dialog. */
        val CHOICE = TileStyle(28, 38, 24, 28, 34, 22, 28, 0, 22)
    }
}

/** What a tile shows. */
class Fact(val icon: String, val title: String, val sub: String = "", val open: () -> Unit = {})

/** A tile with an icon, a line that matters and one that explains it. */
fun Host.tile(style: TileStyle, place: Place, fact: Fact, fill: Int = kit.colors.tile, edge: Int = kit.colors.edge): Tile =
    put(Tile(kit, style), place) {
        plate(kit, fill, style.radius, edge)
        show(fact)
    }

class Tile(kit: Kit, style: TileStyle) : Stack(kit, false, style.gap) {
    private val sign: IconView
    private val title: Label
    private val sub: Label

    init {
        pad(kit, style.pad)
        sign = icon("", style.icon, style.stroke)
        val lines = column(size(grow = 1), style.between)
        title = lines.text("", style.title, Weight.SEMI, line = style.titleLine, place = size(w = FILL)).shrinks()
        sub = lines.text("", style.sub, Weight.MEDIUM, kit.colors.muted, style.subLine, size(w = FILL), lines = style.lines).shrinks()
    }

    fun show(fact: Fact) {
        sign.path = fact.icon
        sign.shown = fact.icon.isNotEmpty()
        title.text = fact.title
        sub.text = fact.sub
        sub.shown = fact.sub.isNotEmpty()
        tap(listOf(fact.title, fact.sub).filter { it.isNotEmpty() }.joinToString(", "), fact.open)
    }

    fun colors(ink: Int, second: Int) {
        sign.color = ink
        title.color = ink
        sub.color = second
    }
}

/** A round button with a filled icon, as for the music in the bar. */
fun Host.round(path: String, across: Number, icon: Number, name: String, place: Place = size(across, across), stroke: Number = 0, tap: () -> Unit): Box =
    boxed(across, across.toFloat() / 2, place, name, tap) { this.icon(path, icon, stroke, kit.colors.text, Place(align = Gravity.CENTER)) }

private fun Host.boxed(across: Number, radius: Number, place: Place, name: String, tap: () -> Unit, content: Box.() -> Unit): Box =
    put(Box(kit), if (place.w == WRAP) size(across, across) else place) {
        plate(kit, kit.colors.tile, radius)
        tap(name, tap)
        content()
    }

/** A button of one line, with an icon before it if [icon] is given. */
fun Host.button(
    text: String, size: Number, place: Place, radius: Number, fill: Int, ink: Int, edge: Int = 0,
    icon: String = "", iconSize: Number = 26, stroke: Number = 2, gap: Number = 12, pad: Number = 22, tap: () -> Unit,
): Stack = row(place, gap) {
    gravity = Gravity.CENTER
    pad(kit, pad)
    plate(kit, fill, radius, edge)
    if (icon.isNotEmpty()) icon(icon, iconSize, stroke, ink)
    text(text, size, Weight.SEMI, ink).shrinks()
    tap(text, tap)
}

/** The head of a page: an arrow back and the name. */
fun Page.head(host: Host, title: String, place: Place) = host.row(place, 16) {
    icon(Icon.BACK, 36, 1.8)
    text(title, 36, Weight.SEMI)
    tap(s(R.string.back_from, title)) { home.back() }
}

/** A page that can be higher than the screen. */
fun Host.scroll(place: Place, content: Stack.() -> Unit): ScrollView =
    put(ScrollView(kit.context), place) {
        isVerticalScrollBarEnabled = false
        isFillViewport = false
        clipToPadding = false
        overScrollMode = View.OVER_SCROLL_NEVER
        val inside = Stack(kit, true, 0)
        addView(inside, android.widget.FrameLayout.LayoutParams(FILL, WRAP))
        inside.content()
    }
