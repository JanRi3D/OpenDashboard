package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Evaluator
import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.PathRef
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Scope
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.layout.TextLayouter
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.Colors
import org.opendashboard.engine.theme.ScreenMatch
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.TokenTable

/** Carries out the actions the engine cannot do itself: opening a page or an app, media keys, vehicle commands. */
interface ActionHost {
    fun perform(action: Action)
}

/**
 * One page of a theme, inside the theme's shell, on one screen: the thing that is drawn.
 *
 * The owner writes data into [data], calls [update] once per frame that may have changed, and gives the
 * returned [Frame] to a painter. A scene is built for one page and one screen class; opening another page
 * builds another scene with the same [data] and [state].
 *
 * Not safe for use from several threads at once.
 */
class Scene private constructor(
    val theme: Theme,
    val pageId: String,
    val data: DataStore,
    val state: UiState,
    private val tokens: TokenTable,
    private val formats: Formats,
    match: ScreenMatch,
    val root: SceneNode,
    private val nodes: Array<SceneNode>,
    /** The data keys this scene reads, for providers that should run only while somebody looks. */
    val usedKeys: List<String>,
) {
    var match: ScreenMatch = match
        private set

    val nodeCount: Int get() = nodes.size

    private val evaluator = Evaluator(formats)
    private val layout = BoxLayout(TextLayouter())
    private val emitter = Emitter()
    private val cell = Cell()
    private val frame = Frame(splitIntoLayers(root))
    private val colorByToken = HashMap<String, Int>()
    private val builtForNumbers = tokens.numbersVersion

    private var current: SceneNode = root
    private var layoutNeeded = true
    private var seenData = -1
    private var seenState = -1
    private var seenTokens = -1
    private var dirty = true

    /** The node under the finger. */
    private var pressedNode: SceneNode? = null

    private val scope = object : Scope {
        override fun read(path: PathRef, into: Cell) {
            val slot = path.slot
            when {
                slot >= SceneCompiler.STATE_BASE -> state.read(slot - SceneCompiler.STATE_BASE, into)
                slot >= 0 -> data.read(slot, into)
                slot == SceneCompiler.SLOT_PRESSED -> into.setBoolean(isPressed(current))
                // Nothing can be disabled yet: that needs the capabilities of the data providers.
                slot == SceneCompiler.SLOT_DISABLED -> into.setBoolean(false)
                else -> into.setNone(Status.UNAVAILABLE)
            }
        }

        override fun quantity(path: PathRef): Int {
            val slot = path.slot
            return if (slot >= 0 && slot < SceneCompiler.STATE_BASE) data.quantity(slot) else Quantity.NONE
        }
    }

    init {
        val names = theme.colorTokens
        for (i in names.indices) colorByToken["\$color." + names[i]] = i
    }

    /** A number token changed since the scene was built, so its sizes are out of date: build it again. */
    val needsRebuild: Boolean get() = tokens.numbersVersion != builtForNumbers

    /** The same screen class at another size, for example when a window is resized. */
    fun resize(match: ScreenMatch) {
        if (match.width != this.match.width || match.height != this.match.height) layoutNeeded = true
        this.match = match
        dirty = true
    }

    /** Forces the next [update] to look at everything again, for example after the user changed a unit. */
    fun invalidate() {
        dirty = true
    }

    /** Brings the scene up to date and returns what to draw. The returned object is reused by the next call. */
    fun update(): Frame {
        val layers = frame.layers
        if (!dirty && seenData == data.version && seenState == state.version && seenTokens == tokens.version) {
            for (l in layers) l.changed = false
            return frame
        }
        dirty = false
        seenData = data.version
        seenState = state.version
        seenTokens = tokens.version
        for (n in nodes) evaluate(n)
        if (layoutNeeded) {
            layout.run(root, match.width, match.height, nodes.size)
            layoutNeeded = false
        }
        for (l in layers) emitter.emit(l)
        return frame
    }

    /** Layout gave up refining because the theme nests sizes that depend on each other too deeply. */
    val layoutBudgetUsedUp: Boolean get() = layout.budgetUsedUp

    /** Parents come before their children in [nodes], so a parent's result is ready when a child needs it. */
    private fun evaluate(n: SceneNode) {
        current = n
        val condition = n.visibleWhen
        val visible = condition == null || evaluator.evaluateCondition(condition, scope)
        if (visible != n.visibleSelf) {
            n.visibleSelf = visible
            layoutNeeded = true
        }
        val parent = n.parent
        n.shown = visible && (parent == null || parent.shown)
        // What nobody sees is not computed. It is computed in the same pass that shows it again.
        if (!n.shown) return

        n.curOpacity = unit(number(n, Dyn.OPACITY, 1.0))
        when (n.type) {
            SceneNode.FRAME, SceneNode.SHAPE -> {
                n.curFill = color(n, Dyn.FILL, Colors.TRANSPARENT)
                n.curStroke = color(n, Dyn.STROKE, Colors.TRANSPARENT)
            }

            SceneNode.PROGRESS -> {
                n.curTrack = color(n, Dyn.TRACK, Colors.TRANSPARENT)
                n.curFill = color(n, Dyn.FILL, Colors.TRANSPARENT)
                n.curValue = unit(number(n, Dyn.VALUE, 0.0))
            }

            SceneNode.TEXT -> {
                n.curColor = color(n, Dyn.COLOR, if (tokens.dark) WHITE else BLACK)
                val text = text(n)
                if (text != n.curText) {
                    n.curText = text
                    layoutNeeded = true
                }
            }
        }
    }

    /** The value that applies now: the last rule whose condition holds and that sets [prop], else the node's own. */
    private fun pick(n: SceneNode, prop: Int): Value? {
        val rules = n.rules
        if (rules != null) {
            var i = rules.size - 1
            while (i >= 0) {
                val rule = rules[i--]
                var at = -1
                for (k in rule.props.indices) if (rule.props[k] == prop) at = k
                if (at >= 0 && evaluator.evaluateCondition(rule.condition, scope)) return rule.values[at]
            }
        }
        return n.dyn[prop]
    }

    private fun color(n: SceneNode, prop: Int, absent: Int): Int {
        val v = pick(n, prop) ?: return absent
        return when (v.kind) {
            Value.COLOR -> v.int
            Value.COLOR_TOKEN -> tokens.colors[v.int]
            else -> {
                evaluator.evaluate(v.expr as Expr, scope, cell)
                if (cell.kind != Kind.TEXT) return absent
                val text = cell.text
                val token = colorByToken[text]
                if (token != null) tokens.colors[token] else if (Colors.isValid(text)) Colors.parse(text) else absent
            }
        }
    }

    private fun number(n: SceneNode, prop: Int, absent: Double): Double {
        val v = pick(n, prop) ?: return absent
        if (v.kind == Value.NUMBER) return v.number
        evaluator.evaluate(v.expr as Expr, scope, cell)
        return if (cell.kind == Kind.NUMBER) cell.number else absent
    }

    private fun text(n: SceneNode): String {
        val v = pick(n, Dyn.TEXT) ?: return n.fallback
        evaluator.evaluateText(v.template!!, scope, cell)
        return if (cell.kind == Kind.TEXT) cell.text else n.fallback
    }

    private fun unit(v: Double): Double = if (v < 0.0) 0.0 else if (v > 1.0) 1.0 else v

    // ---------------------------------------------------------------- touch

    /**
     * The node a finger at ([x], [y]) would press: the front-most shown node with an action whose box holds the
     * point. In design units; divide device pixels by [ScreenMatch.scale] first. Call [update] before.
     */
    fun hitTest(x: Double, y: Double): SceneNode? {
        var i = nodes.size - 1
        while (i >= 0) {
            val n = nodes[i--]
            if (n.isInteractive && n.shown && inside(n, x, y) && !clippedAway(n, x, y)) return n
        }
        return null
    }

    private fun inside(n: SceneNode, x: Double, y: Double): Boolean =
        x >= n.absX && y >= n.absY && x < n.absX + n.w && y < n.absY + n.h

    private fun clippedAway(n: SceneNode, x: Double, y: Double): Boolean {
        var p = n.parent
        while (p != null) {
            if (p.clip && !inside(p, x, y)) return true
            p = p.parent
        }
        return false
    }

    /** Marks [node] as pressed, or nothing with null. The next [update] shows it. */
    fun setPressed(node: SceneNode?) {
        if (node === pressedNode) return
        pressedNode = node
        dirty = true
    }

    /** `pressed` holds for the pressed node and for what belongs to it, up to the next node with its own action. */
    private fun isPressed(n: SceneNode): Boolean {
        val target = pressedNode ?: return false
        var p: SceneNode? = n
        while (p != null) {
            if (p.isInteractive) return p === target
            p = p.parent
        }
        return false
    }

    /** Carries out the node's tap actions in their order. Returns false if it has none. */
    fun tap(node: SceneNode, host: ActionHost): Boolean = perform(node.onTap, host)

    fun longPress(node: SceneNode, host: ActionHost): Boolean = perform(node.onLongPress, host)

    private fun perform(actions: Array<Action>?, host: ActionHost): Boolean {
        if (actions == null) return false
        for (a in actions) {
            when (a.name) {
                "state.set" -> {
                    val name = a.text("name") ?: continue
                    when (theme.states.firstOrNull { it.name == name }?.kind) {
                        Kind.TEXT -> a.text("value")?.let { state.setText(name, it) }
                        Kind.BOOL -> state.setBoolean(name, a.boolean("value"))
                        Kind.NUMBER -> state.setNumber(name, a.number("value"))
                    }
                }

                "state.toggle" -> a.text("name")?.let { state.toggle(it, a.text("value")) }
                else -> host.perform(a)
            }
        }
        return true
    }

    /** The node with this id, or null. Nodes inside a component are called `id of the use node/id inside`. */
    fun find(id: String): SceneNode? {
        for (n in nodes) if (n.id == id) return n
        return null
    }

    companion object {
        private const val WHITE = -1
        private const val BLACK = 0xFF shl 24

        /**
         * Builds the scene for [pageId], or returns null if the theme has no such page or no node can be shown.
         *
         * Faults go to [diagnostics] and the nodes they concern are left out. The Studio shows what remains; the
         * launcher must not use a theme with errors, which [ThemeValidator] finds before a theme is accepted.
         */
        fun build(
            theme: Theme,
            pageId: String,
            match: ScreenMatch,
            data: DataStore,
            state: UiState,
            tokens: TokenTable,
            formats: Formats,
            diagnostics: Diagnostics,
        ): Scene? {
            val compiler = SceneCompiler(theme, tokens, match.screen.id, diagnostics, data)
            val root = compiler.compile(pageId) ?: return null
            return Scene(theme, pageId, data, state, tokens, formats, match, root, compiler.nodes.toTypedArray(), compiler.usedKeys.toList())
        }

        /**
         * Cuts the scene into layers: the shell's and the page's own background, and one layer for each node
         * directly inside them. A container that clips its content stays in one piece.
         */
        private fun splitIntoLayers(root: SceneNode): Array<Layer> {
            val out = ArrayList<Layer>()
            split(root, out)
            return out.toTypedArray()
        }

        private fun split(n: SceneNode, out: ArrayList<Layer>) {
            if (n.clip) {
                out.add(Layer(n.id, n, false))
                return
            }
            out.add(Layer(n.id, n, true))
            for (c in n.children) {
                if (holdsPage(c)) split(c, out) else if (n.type == SceneNode.PAGE_HOST) split(c, out) else out.add(Layer(c.id, c, false))
            }
        }

        private fun holdsPage(n: SceneNode): Boolean {
            if (n.type == SceneNode.PAGE_HOST) return true
            for (c in n.children) if (holdsPage(c)) return true
            return false
        }
    }
}
