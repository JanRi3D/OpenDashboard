package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.Template
import org.opendashboard.engine.layout.TextBlock
import org.opendashboard.engine.layout.TextStyle
import org.opendashboard.engine.model.JsonBoolean
import org.opendashboard.engine.model.JsonNumber
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonString

/** Where a property gets its value from: written out, a colour token, or computed from data. */
internal class Value private constructor(
    val kind: Int,
    val number: Double,
    val int: Int,
    val expr: Expr?,
    val template: Template?,
) {
    companion object {
        const val NUMBER = 0
        const val COLOR = 1

        /** A colour token; [int] is its index in the token table, so a palette switch needs no recompilation. */
        const val COLOR_TOKEN = 2
        const val EXPR = 3
        const val TEMPLATE = 4

        fun number(v: Double) = Value(NUMBER, v, 0, null, null)

        fun color(argb: Int) = Value(COLOR, 0.0, argb, null, null)

        fun token(index: Int) = Value(COLOR_TOKEN, 0.0, index, null, null)

        fun expr(e: Expr) = Value(EXPR, 0.0, 0, e, null)

        fun template(t: Template) = Value(TEMPLATE, 0.0, 0, null, t)
    }
}

/** The properties a rule or a binding can change while the theme runs. None of them changes a box. */
internal object Dyn {
    const val FILL = 0
    const val STROKE = 1
    const val COLOR = 2
    const val TRACK = 3
    const val OPACITY = 4
    const val VALUE = 5
    const val TEXT = 6
    const val COUNT = 7
}

/** "If this condition holds, set these properties" (theme format 4.3). */
internal class Rule(val condition: Expr, val props: IntArray, val values: Array<Value>)

/** One entry of a node's `on.tap` or `on.longPress`: an action from the fixed catalogue with its parameters. */
class Action internal constructor(val name: String, private val args: JsonObject) {
    /** The text parameter [arg], or null. */
    fun text(arg: String): String? = (args[arg] as? JsonString)?.value

    /** The number parameter [arg], or NaN. */
    fun number(arg: String): Double = (args[arg] as? JsonNumber)?.value ?: Double.NaN

    /** True if the parameter [arg] is `true`. */
    fun boolean(arg: String): Boolean = (args[arg] as? JsonBoolean)?.value ?: false

    fun has(arg: String): Boolean = args.has(arg)
}

/**
 * One node of a compiled scene: what the theme wrote, reduced to what layout and drawing need, plus the
 * results of the last layout and evaluation.
 */
class SceneNode internal constructor(val type: Int, val id: String) {
    internal var parent: SceneNode? = null
    internal var children: Array<SceneNode> = NO_CHILDREN

    // ---- box (theme format 6.1). Constants: a box never depends on data. ----
    internal val len = DoubleArray(8)
    internal val lenKind = IntArray(8)
    internal var minWidth = 0.0
    internal var maxWidth = NO_LIMIT
    internal var minHeight = 0.0
    internal var maxHeight = NO_LIMIT

    /** Width divided by height, or 0. */
    internal var aspect = 0.0
    internal var grow = 0.0

    // ---- container ----
    internal var layout = LAYOUT_FREE
    internal var gap = 0.0
    internal var align = ALIGN_START
    internal var justify = ALIGN_START
    internal var columns = 1
    internal var columnGap = 0.0
    internal var rowGap = 0.0
    internal var padTop = 0.0
    internal var padRight = 0.0
    internal var padBottom = 0.0
    internal var padLeft = 0.0
    internal var clip = false

    // ---- look ----
    internal val dyn = arrayOfNulls<Value>(Dyn.COUNT)
    internal var rules: Array<Rule>? = null
    internal var visibleWhen: Expr? = null
    internal var strokeWidth = 0.0
    internal var radiusTL = 0.0
    internal var radiusTR = 0.0
    internal var radiusBR = 0.0
    internal var radiusBL = 0.0
    internal var shape = SHAPE_RECT

    // ---- text ----
    internal var style: TextStyle? = null
    internal var fontIndex = -1
    internal var textAlign = ALIGN_START
    internal var maxLines = 1
    internal var ellipsis = true
    internal var fallback = "—"
    internal var block: TextBlock? = null
    internal var laidOutText: String? = null
    internal var laidOutLimit = -1.0

    // ---- interaction ----
    internal var onTap: Array<Action>? = null
    internal var onLongPress: Array<Action>? = null
    internal var pressed = false

    // ---- results of the last evaluation ----
    /** The node's own condition holds. [shown] also needs every node above it to be visible. */
    internal var visibleSelf = true
    internal var shown = true
    internal var curFill = 0
    internal var curStroke = 0
    internal var curColor = 0
    internal var curTrack = 0
    internal var curOpacity = 1.0
    internal var curValue = 0.0
    internal var curText = ""

    // ---- results of the last layout, in design units ----
    internal var x = 0.0
    internal var y = 0.0
    internal var w = 0.0
    internal var h = 0.0

    /** Distance from the node's top to the baseline of its first line of text; its height if it has no text. */
    internal var baseline = 0.0
    internal var absX = 0.0
    internal var absY = 0.0

    /** Left edge on the screen, in design units. */
    val left: Double get() = absX

    /** Top edge on the screen, in design units. */
    val top: Double get() = absY
    val width: Double get() = w
    val height: Double get() = h

    /** Whether the node is on screen: its own condition and those of all nodes around it hold. */
    val isShown: Boolean get() = shown

    /** The text a text node shows at the moment. */
    val text: String get() = curText

    val childCount: Int get() = children.size

    fun child(index: Int): SceneNode = children[index]

    val isInteractive: Boolean get() = onTap != null || onLongPress != null

    companion object {
        const val FRAME = 0
        const val TEXT = 1
        const val SHAPE = 2
        const val PROGRESS = 3
        const val USE = 4
        const val SLOT = 5
        const val PAGE_HOST = 6

        internal val TYPE_NAMES = arrayOf("frame", "text", "shape", "progress", "use", "slot", "pageHost")

        internal val NO_CHILDREN = arrayOf<SceneNode>()
        internal const val NO_LIMIT = 1.0e30

        // Indices into len and lenKind.
        internal const val LEFT = 0
        internal const val RIGHT = 1
        internal const val TOP = 2
        internal const val BOTTOM = 3
        internal const val CENTER_X = 4
        internal const val CENTER_Y = 5
        internal const val WIDTH = 6
        internal const val HEIGHT = 7

        internal const val LEN_NONE = 0
        internal const val LEN_UNITS = 1
        internal const val LEN_PERCENT = 2
        internal const val LEN_HUG = 3

        internal const val LAYOUT_FREE = 0
        internal const val LAYOUT_ROW = 1
        internal const val LAYOUT_COLUMN = 2
        internal const val LAYOUT_GRID = 3

        internal const val ALIGN_START = 0
        internal const val ALIGN_CENTER = 1
        internal const val ALIGN_END = 2
        internal const val ALIGN_STRETCH = 3
        internal const val ALIGN_BASELINE = 4
        internal const val JUSTIFY_BETWEEN = 3

        internal const val SHAPE_RECT = 0
        internal const val SHAPE_ELLIPSE = 1
        internal const val SHAPE_LINE = 2
    }
}
