package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.Template
import org.opendashboard.engine.layout.TextBlock
import org.opendashboard.engine.layout.TextStyle
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.theme.Motion

/** A colour that runs from one place of a box to another. Places are shares of the box, 0 to 1. */
internal class Gradient(
    val radial: Boolean,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val at: DoubleArray,
    val colors: Array<Value>,
)

/** Where a property gets its value from: written out, a colour token, or computed from data. */
internal class Value private constructor(
    val kind: Int,
    val number: Double,
    val int: Int,
    val expr: Expr?,
    val template: Template?,
    /** A [Gradient], or what a picture property shows; see [SceneNode.curPicture]. */
    val ref: Any? = null,
) {
    companion object {
        const val NUMBER = 0
        const val COLOR = 1

        /** A colour token; [int] is its index in the token table, so a palette switch needs no recompilation. */
        const val COLOR_TOKEN = 2
        const val EXPR = 3
        const val TEMPLATE = 4
        const val GRADIENT = 5
        const val PICTURE = 6

        fun number(v: Double) = Value(NUMBER, v, 0, null, null)

        fun color(argb: Int) = Value(COLOR, 0.0, argb, null, null)

        fun token(index: Int) = Value(COLOR_TOKEN, 0.0, index, null, null)

        fun expr(e: Expr) = Value(EXPR, 0.0, 0, e, null)

        fun template(t: Template) = Value(TEMPLATE, 0.0, 0, null, t)

        fun gradient(g: Gradient) = Value(GRADIENT, 0.0, 0, null, null, g)

        fun picture(p: Any) = Value(PICTURE, 0.0, 0, null, null, p)
    }
}

/** The properties a rule or a binding can change while the theme runs. None of them changes a box. */
internal object Dyn {
    const val FILL = 0
    const val STROKE = 1
    const val COLOR = 2

    /** The track of a level; for an input field the colour of its placeholder. */
    const val TRACK = 3
    const val OPACITY = 4
    const val VALUE = 5
    const val TEXT = 6
    const val ROTATE = 7
    const val SCALE = 8
    const val MOVE_X = 9
    const val MOVE_Y = 10

    /** The `icon` of an icon node and the `src` of an image node. */
    const val PICTURE = 11
    const val COUNT = 12
}

/** "If this condition holds, set these properties" (theme format 4.3). */
internal class Rule(val condition: Expr, val props: IntArray, val values: Array<Value>)

/** One entry of a node's `on.tap` or `on.longPress` as compiled: arguments may still hold bindings. */
internal class ActionDef(val name: String, val args: Map<String, Any>)

/** An action from the fixed catalogue with its parameters, ready to be carried out. */
class Action internal constructor(val name: String, private val args: Map<String, Any>) {
    /** The text parameter [arg], or null. */
    fun text(arg: String): String? = args[arg] as? String

    /** The number parameter [arg], or NaN. */
    fun number(arg: String): Double = args[arg] as? Double ?: Double.NaN

    /** True if the parameter [arg] is `true`. */
    fun boolean(arg: String): Boolean = args[arg] as? Boolean ?: false

    fun has(arg: String): Boolean = args.containsKey(arg)

    /** The parameter [arg] as a text, a number or a boolean, or null. */
    fun value(arg: String): Any? = args[arg]
}

/** A property on its way from one value to another. */
internal class Anim {
    var from = 0.0
    var to = 0.0
    var fromColor = 0
    var toColor = 0
    var start = 0.0
    var known = false
}

/** How a node appears: from which look, how long, after which delay. */
internal class Enter(val opacity: Double, val scale: Double, val moveX: Double, val moveY: Double, val motion: Motion, val delay: Double)

/** What a `repeat` or `scroll` node needs beyond what every container has. */
internal class Repeat(
    val source: Expr,
    val filter: Expr?,
    val limit: Int,
    val template: JsonValue,
    val ctx: Ctx,
    val depth: Int,
    val name: String,
) {
    var list: ListValue? = null

    /** Which items of the list are shown, in order. Only the first [count] entries count. */
    var shown = IntArray(16)
    var count = 0

    /** Compiling another copy of the template failed, so no more are tried. */
    var stuck = false
}

/**
 * One node of a compiled scene: what the theme wrote, reduced to what layout and drawing need, plus the
 * results of the last layout and evaluation.
 */
class SceneNode internal constructor(val type: Int, val id: String) {
    internal var parent: SceneNode? = null
    internal var children: Array<SceneNode> = NO_CHILDREN

    /** Whether the node and everything around it is shown. */
    val isVisible: Boolean
        get() {
            var n: SceneNode? = this
            while (n != null) {
                if (!n.shown) return false
                n = n.parent
            }
            return true
        }

    /** How the node arranges its children: free, row, column or grid. For editors. */
    val layoutName: String get() = LAYOUT_NAMES[layout]
    val paddingLeft: Double get() = padLeft
    val paddingTop: Double get() = padTop
    val paddingRight: Double get() = padRight
    val paddingBottom: Double get() = padBottom

    /** The name the author gave the node, for editors. */
    var name: String = ""
        internal set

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
    internal var repeat: Repeat? = null

    // ---- scrolling ----
    internal var scrollsX = false

    /** How far the content is moved up or to the left, from 0 to [scrollMax]. */
    internal var scroll = 0.0
    internal var scrollMax = 0.0

    // ---- look ----
    internal val dyn = arrayOfNulls<Value>(Dyn.COUNT)
    internal var rules: Array<Rule>? = null
    internal var visibleWhen: Expr? = null
    internal var strokeWidth = 0.0
    internal var strokeCap = 0
    internal var strokeJoin = 0
    internal var radiusTL = 0.0
    internal var radiusTR = 0.0
    internal var radiusBR = 0.0
    internal var radiusBL = 0.0
    internal var shape = SHAPE_RECT
    internal var shadowX = 0.0
    internal var shadowY = 0.0
    internal var shadowBlur = 0.0
    internal var shadowColor: Value? = null
    internal var pivotX = 0.5
    internal var pivotY = 0.5

    /** A shape's outline: index into the theme's paths, and the size it was drawn for (0: design units). */
    internal var path = -1
    internal var pathWidth = 0.0
    internal var pathHeight = 0.0

    /** Degrees, 0 at the top, clockwise: an arc's ends and a gauge's range. */
    internal var startAngle = 0.0
    internal var endAngle = 0.0
    internal var thickness = 0.0
    internal var direction = 0

    // ---- pictures ----
    internal var fit = 0
    internal var iconSize = 0.0
    internal var placeholder: Any? = null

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

    /** The state variable an input field edits, as its index in the theme; -1 for other nodes. */
    internal var stateIndex = -1

    // ---- interaction ----
    internal var onTap: Array<ActionDef>? = null
    internal var onLongPress: Array<ActionDef>? = null

    /** Enter on the keyboard, in an `input`. */
    internal var onSubmit: Array<ActionDef>? = null

    // ---- motion ----
    /** Indexed like [Dyn]: how the property changes. Null where it changes at once. */
    internal var motions: Array<Motion?>? = null
    internal var anims: Array<Anim?>? = null
    internal var enter: Enter? = null

    /** How the children appear one after the other, [stagger] milliseconds apart. */
    internal var enterEach: Enter? = null
    internal var stagger = 0.0

    /** When the node last appeared; NaN while it is hidden. */
    internal var since = Double.NaN

    // ---- results of the last evaluation ----
    /** The node's own condition holds. [shown] also needs every node above it to be visible. */
    internal var visibleSelf = true
    internal var shown = true
    internal var curFill = 0
    internal var curGradient: Gradient? = null
    internal var curStops = NO_STOPS
    internal var curStroke = 0
    internal var curColor = 0
    internal var curTrack = 0
    internal var curShadow = 0
    internal var curOpacity = 1.0
    internal var curValue = 0.0
    internal var curText = ""
    internal var curRotate = 0.0
    internal var curScale = 1.0
    internal var curMoveX = 0.0
    internal var curMoveY = 0.0

    /** A `VectorIcon`, the index of a picture of the theme (`Int`), an [ImageValue], or null. */
    internal var curPicture: Any? = null

    // ---- results of the last layout, in design units ----
    internal var x = 0.0
    internal var y = 0.0
    internal var w = 0.0
    internal var h = 0.0

    /** Distance from the node's top to the baseline of its first line of text; its height if it has no text. */
    internal var baseline = 0.0
    internal var absX = 0.0
    internal var absY = 0.0

    internal val transformed: Boolean
        get() = curRotate != 0.0 || curScale != 1.0 || curMoveX != 0.0 || curMoveY != 0.0

    /** Left edge on the screen, in design units. Transforms do not count. */
    val left: Double get() = absX

    /** Top edge on the screen, in design units. */
    val top: Double get() = absY
    val width: Double get() = w
    val height: Double get() = h

    /** Whether the node is on screen: its own condition and those of all nodes around it hold. */
    val isShown: Boolean get() = shown

    /** The text a text node shows at the moment. */
    val text: String get() = curText

    val typeName: String get() = TYPE_NAMES[type]

    /** The id of the node around this one; empty for the root. */
    val parentId: String get() = parent?.id ?: ""

    val childCount: Int get() = children.size

    fun child(index: Int): SceneNode = children[index]

    val isInteractive: Boolean get() = onTap != null || onLongPress != null || type == INPUT
    val hasLongPress: Boolean get() = onLongPress != null

    /** Whether the node's content is larger than the node, so that a finger can move it. */
    val canScroll: Boolean get() = type == SCROLL && scrollMax > 0.0

    /** True if the content moves sideways, false if it moves up and down. */
    val scrollsSideways: Boolean get() = scrollsX
    val scrollOffset: Double get() = scroll
    val scrollRange: Double get() = scrollMax

    companion object {
        const val FRAME = 0
        const val TEXT = 1
        const val SHAPE = 2
        const val PROGRESS = 3
        const val USE = 4
        const val SLOT = 5
        const val PAGE_HOST = 6
        const val ICON = 7
        const val IMAGE = 8
        const val GAUGE = 9
        const val REPEAT = 10
        const val SCROLL = 11
        const val INPUT = 12

        internal val TYPE_NAMES = arrayOf(
            "frame", "text", "shape", "progress", "use", "slot", "pageHost", "icon", "image", "gauge", "repeat", "scroll", "input",
        )

        internal val NO_CHILDREN = arrayOf<SceneNode>()
        internal val NO_STOPS = IntArray(0)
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

        internal val LAYOUT_NAMES = arrayOf("free", "row", "column", "grid")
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
        internal const val SHAPE_ARC = 3
        internal const val SHAPE_PATH = 4

        internal const val FIT_COVER = 0
        internal const val FIT_CONTAIN = 1
        internal const val FIT_FILL = 2

        internal const val TO_RIGHT = 0
        internal const val TO_LEFT = 1
        internal const val UP = 2
        internal const val DOWN = 3
    }
}
