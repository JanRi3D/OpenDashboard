package me.ri3d.dashboard.look

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.roundToInt

enum class Weight(val file: String) { REGULAR("Regular"), MEDIUM("Medium"), SEMI("SemiBold") }

class Fonts(context: Context) {
    private val faces = Weight.entries.map {
        Typeface.createFromAsset(context.assets, "fonts/Barlow-${it.file}.ttf")
    }

    operator fun get(weight: Weight): Typeface = faces[weight.ordinal]
}

/** The three shapes of a radio's screen, each with the size its pages are designed for. */
enum class Form(val w: Float, val h: Float) { WIDE(1920f, 720f), SQUARE(1280f, 720f), COMPACT(800f, 480f) }

/** The screen in units of the design. It is never smaller than its [form], but often a little wider or higher. */
class Screen(val form: Form, val w: Float, val h: Float, val unit: Float, private val base: Form = form) {
    /** What there is more than the design asked for; less than nothing on the smallest screens, see [scaled]. */
    val moreW get() = w - base.w
    val moreH get() = h - base.h

    /** The smallest screen for a page that is designed for the [Form.SQUARE] one, with everything a little smaller. */
    fun scaled(factor: Float) = Screen(form, w / factor, h / factor, unit * factor, Form.SQUARE)

    companion object {
        fun of(width: Int, height: Int): Screen {
            val ratio = width / height.toFloat()
            val form = when {
                ratio >= 2.2f -> Form.WIDE
                ratio < 1.2f || height < 560 -> Form.COMPACT
                else -> Form.SQUARE
            }
            val unit = minOf(width / form.w, height / form.h)
            return Screen(form, width / unit, height / unit, unit)
        }
    }
}

/**
 * What a view needs to draw itself: the size of a unit of the design in pixels, the fonts, the colours of the moment.
 * All sizes in the pages are units of the design. On a radio with 1920 × 720 pixels, one unit is one pixel.
 */
class Kit(val context: Context, val fonts: Fonts, val screen: Screen, val look: Look) {
    val unit: Float get() = screen.unit
    val colors: Palette get() = look.palette

    fun px(units: Number): Int = (units.toFloat() * unit).roundToInt()

    fun of(units: Number): Float = units.toFloat() * unit
}

/** Where a view stands in a [Box], or how it takes part in a [Stack]. All in units of the design. */
class Place(
    val left: Number? = null,
    val top: Number? = null,
    val right: Number? = null,
    val bottom: Number? = null,
    val w: Number = WRAP,
    val h: Number = WRAP,
    val grow: Number = 0,
    val align: Int = 0,
) {
    companion object {
        const val WRAP = -2
        const val FILL = -1
    }
}

const val WRAP = Place.WRAP
const val FILL = Place.FILL

fun at(left: Number, top: Number, w: Number = WRAP, h: Number = WRAP) = Place(left = left, top = top, w = w, h = h)

/** The size in a row or column; [grow] shares what is left over. */
fun size(w: Number = WRAP, h: Number = WRAP, grow: Number = 0, align: Int = 0) =
    Place(w = w, h = h, grow = grow, align = align)

fun fill() = Place(w = FILL, h = FILL)

/** A view that others are put into. */
interface Host {
    val kit: Kit
    fun params(place: Place): ViewGroup.LayoutParams
}

fun <V : View> Host.put(view: V, place: Place = Place(), then: V.() -> Unit = {}): V {
    (this as ViewGroup).addView(view, params(place))
    view.then()
    return view
}

private fun Kit.side(value: Number): Int = value.toFloat().let { if (it == -1f || it == -2f) it.toInt() else px(it) }

/** Places its children by their distance to its edges. */
open class Box(final override val kit: Kit) : FrameLayout(kit.context), Host {
    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun params(place: Place): ViewGroup.LayoutParams {
        val left = place.left
        val top = place.top
        val right = place.right
        val bottom = place.bottom
        val stretchX = left != null && right != null
        val stretchY = top != null && bottom != null
        // Both edges are rounded, not edge and size, so that neighbours never leave a gap at odd scales.
        fun length(from: Number?, size: Number): Int {
            val length = size.toFloat()
            return if (length < 0) length.toInt() else kit.px((from?.toFloat() ?: 0f) + length) - kit.px(from ?: 0)
        }
        return LayoutParams(
            if (stretchX) LayoutParams.MATCH_PARENT else length(left ?: right, place.w),
            if (stretchY) LayoutParams.MATCH_PARENT else length(top ?: bottom, place.h),
        ).apply {
            val x = if (left == null && right != null) Gravity.RIGHT else 0
            val y = if (top == null && bottom != null) Gravity.BOTTOM else 0
            gravity = if (x or y or place.align == 0) {
                Gravity.LEFT or Gravity.TOP
            } else {
                (if (x != 0) x else place.align and Gravity.HORIZONTAL_GRAVITY_MASK).let { if (it == 0) Gravity.LEFT else it } or
                    (if (y != 0) y else place.align and Gravity.VERTICAL_GRAVITY_MASK).let { if (it == 0) Gravity.TOP else it }
            }
            leftMargin = kit.px(left ?: 0)
            topMargin = kit.px(top ?: 0)
            rightMargin = kit.px(right ?: 0)
            bottomMargin = kit.px(bottom ?: 0)
        }
    }
}

/** Puts its children one after the other, with a gap between those that are shown. */
open class Stack(final override val kit: Kit, vertical: Boolean, gap: Number) : LinearLayout(kit.context), Host {
    init {
        orientation = if (vertical) VERTICAL else HORIZONTAL
        gravity = if (vertical) Gravity.LEFT else Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        clipChildren = false
        clipToPadding = false
        val space = kit.px(gap)
        if (space > 0) {
            showDividers = SHOW_DIVIDER_MIDDLE
            dividerDrawable = GradientDrawable().apply {
                setColor(0)
                setSize(space, space)
            }
        }
    }

    override fun params(place: Place): ViewGroup.LayoutParams {
        val vertical = orientation == VERTICAL
        val grow = place.grow.toFloat()
        return LayoutParams(
            if (grow > 0 && !vertical && place.w.toInt() == WRAP) 0 else kit.side(place.w),
            if (grow > 0 && vertical && place.h.toInt() == WRAP) 0 else kit.side(place.h),
            grow,
        ).apply {
            gravity = if (place.align == 0) -1 else place.align
            leftMargin = kit.px(place.left ?: 0)
            topMargin = kit.px(place.top ?: 0)
            rightMargin = kit.px(place.right ?: 0)
            bottomMargin = kit.px(place.bottom ?: 0)
        }
    }
}

/** Puts its children into columns of the same width. A row is as high as its highest child. */
class Grid(override val kit: Kit, private val columns: Int, gapX: Number, gapY: Number = gapX) : ViewGroup(kit.context), Host {
    private val gapX = kit.of(gapX)
    private val gapY = kit.of(gapY)

    init {
        clipChildren = false
        clipToPadding = false
    }

    override fun params(place: Place) = LayoutParams(kit.side(place.w), kit.side(place.h))

    private fun column() = (measuredWidth - paddingLeft - paddingRight - gapX * (columns - 1)) / columns

    private fun rows() = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }.chunked(columns)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 0)
        val wide = MeasureSpec.makeMeasureSpec(column().roundToInt(), MeasureSpec.EXACTLY)
        val rows = rows()
        for (view in rows.flatten()) {
            val high = view.layoutParams.height
            view.measure(wide, if (high >= 0) MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        }
        val high = rows.sumOf { row -> row.maxOf { it.measuredHeight } } + gapY * maxOf(0, rows.size - 1)
        setMeasuredDimension(measuredWidth, resolveSize(high.roundToInt() + paddingTop + paddingBottom, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val step = column() + gapX
        var top = paddingTop.toFloat()
        for (row in rows()) {
            for ((i, view) in row.withIndex()) {
                val left = (paddingLeft + i * step).roundToInt()
                view.layout(left, top.roundToInt(), left + view.measuredWidth, top.roundToInt() + view.measuredHeight)
            }
            top += row.maxOf { it.measuredHeight } + gapY
        }
    }
}

fun Host.grid(columns: Int, gapX: Number, gapY: Number = gapX, place: Place = Place(w = FILL), build: Grid.() -> Unit): Grid =
    put(Grid(kit, columns, gapX, gapY), place, build)

fun Host.box(place: Place = Place(), build: Box.() -> Unit = {}): Box = put(Box(kit), place, build)

fun Host.row(place: Place = Place(), gap: Number = 0, build: Stack.() -> Unit = {}): Stack =
    put(Stack(kit, false, gap), place, build)

fun Host.column(place: Place = Place(), gap: Number = 0, build: Stack.() -> Unit = {}): Stack =
    put(Stack(kit, true, gap), place, build)

fun Host.text(
    text: String,
    size: Number,
    weight: Weight = Weight.MEDIUM,
    color: Int = kit.colors.text,
    line: Number = 0,
    place: Place = Place(),
    spacing: Number = 0,
    lines: Int = 1,
    side: Label.Side = Label.Side.START,
): Label = put(Label(kit), place) {
    type(size, weight, line, spacing)
    lines(lines)
    this.color = color
    this.side = side
    this.text = text
}

/** An icon drawn with a line of the width [stroke], measured on its own field of 24 by 24. */
fun Host.icon(path: String, size: Number, stroke: Number, color: Int = kit.colors.text, place: Place = Place()): IconView =
    put(IconView(kit, size, stroke), place) {
        this.color = color
        this.path = path
    }

/** A filled icon. */
fun Host.solid(path: String, size: Number, color: Int = kit.colors.text, place: Place = Place()): IconView =
    icon(path, size, 0, color, place)

/** An area of one colour, or a line. */
fun Host.area(color: Int, place: Place): View = put(View(kit.context), place) { setBackgroundColor(color) }

fun View.pad(kit: Kit, horizontal: Number, vertical: Number = 0) =
    setPadding(kit.px(horizontal), kit.px(vertical), kit.px(horizontal), kit.px(vertical))

fun View.pad(kit: Kit, left: Number, top: Number, right: Number, bottom: Number) =
    setPadding(kit.px(left), kit.px(top), kit.px(right), kit.px(bottom))

/** Shown or gone; says whether something changed. */
var View.shown: Boolean
    get() = visibility == View.VISIBLE
    set(value) {
        val wanted = if (value) View.VISIBLE else View.GONE
        if (visibility != wanted) visibility = wanted
    }

/** What a tap does. The view gets a pressed state and a name for people who listen instead of look. */
fun <V : View> V.tap(name: String? = null, action: () -> Unit): V {
    if (name != null) contentDescription = name
    isFocusable = true
    setOnClickListener { action() }
    return this
}
