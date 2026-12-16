package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Evaluator
import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.PathRef
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Scope
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.expr.Template
import org.opendashboard.engine.layout.TextLayouter
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.Colors
import org.opendashboard.engine.theme.Motion
import org.opendashboard.engine.theme.ScreenMatch
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.TokenTable
import kotlin.math.floor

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
    private val compiler: SceneCompiler,
) {
    var match: ScreenMatch = match
        private set

    /** The data keys this scene reads, for providers that should run only while somebody looks. */
    val usedKeys: List<String> = compiler.usedKeys.toList()

    val nodeCount: Int get() = compiler.nodeCount

    private val evaluator = Evaluator(formats)
    private val layout = BoxLayout(TextLayouter())
    private val emitter = Emitter(theme.images)
    private val cell = Cell()
    private val frame = Frame(splitIntoLayers(root))
    private val colorByToken = HashMap<String, Int>()
    private val builtForNumbers = tokens.numbersVersion
    private val pageRoot: SceneNode? = findPageRoot(root)

    /** What a swipe moves: the page inside the shell, or everything if there is no shell. */
    private val swiped: SceneNode = pageRoot ?: root
    private var drag = 0.0

    private var current: SceneNode = root
    private var layoutNeeded = true
    private var placeNeeded = false
    private var seenData = -1
    private var seenState = -1
    private var seenTokens = -1
    private var dirty = true

    /** The time of the update that is running; NaN when the host gives none and nothing moves gradually. */
    private var now = Double.NaN
    private var moving = false

    /** The node under the finger. */
    private var pressedNode: SceneNode? = null

    /**
     * Movement and scaling are left out; colours, levels and opacity still change gradually. For people who do
     * not want things to move, and for weak devices.
     */
    var reduceMotion: Boolean = false

    private val scope = object : Scope {
        override fun read(path: PathRef, into: Cell) {
            val slot = path.slot
            when {
                slot >= SceneCompiler.ITEM_BASE -> readItem(compiler.items[slot - SceneCompiler.ITEM_BASE], path, into)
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

    private fun readItem(item: ItemSource, path: PathRef, into: Cell) {
        val r = item.owner.repeat!!
        val list = r.list
        val index = if (item.index < 0) item.probe else if (item.index < r.count) r.shown[item.index] else -1
        if (list == null || index < 0 || index >= list.size) {
            into.setNone(Status.UNAVAILABLE)
            return
        }
        list.read(index, into)
        for (i in 1 until path.segments.size) {
            if (!into.isPresent) return
            if (into.kind != Kind.RECORD) {
                into.setNone(Status.ERROR)
                return
            }
            (into.ref as org.opendashboard.engine.expr.RecordValue).read(path.segments[i], into)
        }
    }

    /** A number token changed since the scene was built, so its sizes are out of date: build it again. */
    val needsRebuild: Boolean get() = tokens.numbersVersion != builtForNumbers

    /** Something is on its way to a new look: call [update] again for the next frame. */
    val isMoving: Boolean get() = moving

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

    /**
     * Brings the scene up to date and returns what to draw. The returned object is reused by the next call.
     *
     * [time] is in milliseconds from any starting point and only grows. Without it everything takes its final
     * look at once.
     */
    fun update(time: Double = Double.NaN): Frame {
        val layers = frame.layers
        if (!dirty && !moving && seenData == data.version && seenState == state.version && seenTokens == tokens.version) {
            for (l in layers) l.changed = false
            return frame
        }
        dirty = false
        moving = false
        now = time
        seenData = data.version
        seenState = state.version
        seenTokens = tokens.version
        evaluate(root)
        if (layoutNeeded) {
            layout.run(root, match.width, match.height, nodeCount)
            layoutNeeded = false
            placeNeeded = false
        } else if (placeNeeded) {
            layout.place(root)
            placeNeeded = false
        }
        for (l in layers) emitter.emit(l)
        return frame
    }

    /** Layout gave up refining because the theme nests sizes that depend on each other too deeply. */
    val layoutBudgetUsedUp: Boolean get() = layout.budgetUsedUp

    // ---------------------------------------------------------------- evaluation

    private fun evaluate(n: SceneNode) {
        current = n
        val condition = n.visibleWhen
        val visible = condition == null || evaluator.evaluateCondition(condition, scope)
        show(n, visible)
        if (!n.shown) {
            // What nobody sees is not computed. It is computed in the same pass that shows it again.
            hide(n)
            return
        }
        if (n.since.isNaN()) n.since = if (now.isNaN()) 0.0 else now
        own(n)
        val r = n.repeat
        if (r != null) {
            repeat(n, r)
            for (i in n.children.indices) {
                if (i < r.count) {
                    evaluate(n.children[i])
                } else {
                    show(n.children[i], false)
                    hide(n.children[i])
                }
            }
        } else {
            for (c in n.children) evaluate(c)
        }
    }

    private fun show(n: SceneNode, visible: Boolean) {
        if (visible != n.visibleSelf) {
            n.visibleSelf = visible
            layoutNeeded = true
        }
        val parent = n.parent
        n.shown = visible && (parent == null || parent.shown)
    }

    private fun hide(n: SceneNode) {
        n.shown = false
        if (n.since.isNaN()) return
        n.since = Double.NaN
        n.anims?.let { for (a in it) a?.known = false }
        for (c in n.children) hide(c)
    }

    private fun own(n: SceneNode) {
        n.curOpacity = unit(number(n, Dyn.OPACITY, 1.0))
        // Most nodes have none of these. An entry adds to them, so with one they are set anew every time.
        val any = n.rules != null || n.enter != null || n === swiped
        if (any || n.dyn[Dyn.ROTATE] != null) n.curRotate = number(n, Dyn.ROTATE, 0.0)
        if (any || n.dyn[Dyn.SCALE] != null) n.curScale = number(n, Dyn.SCALE, 1.0)
        if (any || n.dyn[Dyn.MOVE_X] != null) n.curMoveX = number(n, Dyn.MOVE_X, 0.0)
        if (any || n.dyn[Dyn.MOVE_Y] != null) n.curMoveY = number(n, Dyn.MOVE_Y, 0.0)
        // A page host's entry belongs to the page it opens; see enterPage.
        if (n.type != SceneNode.PAGE_HOST) n.enter?.let { enter(n, it) }
        if (n === swiped && !reduceMotion) n.curMoveX += drag
        when (n.type) {
            SceneNode.FRAME, SceneNode.SHAPE, SceneNode.REPEAT, SceneNode.SCROLL -> {
                n.curFill = color(n, Dyn.FILL, Colors.TRANSPARENT)
                n.curStroke = color(n, Dyn.STROKE, Colors.TRANSPARENT)
                n.shadowColor?.let { n.curShadow = colorOf(it, Colors.TRANSPARENT) }
            }

            SceneNode.PROGRESS, SceneNode.GAUGE -> {
                n.curTrack = color(n, Dyn.TRACK, Colors.TRANSPARENT)
                n.curFill = color(n, Dyn.FILL, Colors.TRANSPARENT)
                n.curValue = unit(number(n, Dyn.VALUE, 0.0))
            }

            SceneNode.TEXT -> {
                n.curColor = color(n, Dyn.COLOR, textColor())
                setText(n, text(n))
            }

            SceneNode.ICON, SceneNode.IMAGE -> {
                n.curColor = color(n, Dyn.COLOR, textColor())
                val picture = picture(n)
                if (picture != n.curPicture) {
                    n.curPicture = picture
                    // Without a size of its own an icon is as large as it was drawn.
                    if (n.type == SceneNode.ICON && n.iconSize == 0.0) layoutNeeded = true
                }
            }

            SceneNode.INPUT -> {
                state.read(n.stateIndex, cell)
                val typed = if (cell.kind == Kind.TEXT) cell.text else ""
                val ink = color(n, Dyn.COLOR, textColor())
                n.curColor = if (typed.isEmpty()) color(n, Dyn.TRACK, Colors.withOpacity(ink, 0.6)) else ink
                setText(n, typed.ifEmpty { n.fallback })
            }
        }
    }

    private fun textColor(): Int = if (tokens.dark) WHITE else BLACK

    private fun setText(n: SceneNode, text: String) {
        if (text == n.curText) return
        n.curText = text
        layoutNeeded = true
    }

    /** Looks at the list again and makes sure there is a copy of the template for each item. */
    private fun repeat(n: SceneNode, r: Repeat) {
        evaluator.evaluate(r.source, scope, cell)
        val list = if (cell.kind == Kind.LIST) cell.ref as ListValue else null
        r.list = list
        var count = 0
        if (list != null) {
            val filter = r.filter
            val probe = compiler.probes[n]
            for (i in 0 until list.size) {
                if (count == r.limit) break
                if (filter != null && probe != null) {
                    probe.probe = i
                    if (!evaluator.evaluateCondition(filter, scope)) continue
                }
                if (count == r.shown.size) r.shown = r.shown.copyOf(count * 2)
                r.shown[count++] = i
            }
        }
        while (n.children.size < count && !r.stuck) {
            if (!compiler.grow(n)) r.stuck = true else layoutNeeded = true
        }
        r.count = if (count > n.children.size) n.children.size else count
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
        val v = pick(n, prop)
        if (prop == Dyn.FILL) {
            n.curGradient = null
            if (v != null && v.kind == Value.GRADIENT) {
                val g = v.ref as Gradient
                if (n.curStops.size != g.colors.size) n.curStops = IntArray(g.colors.size)
                for (i in g.colors.indices) n.curStops[i] = colorOf(g.colors[i], Colors.TRANSPARENT)
                n.curGradient = g
                return WHITE
            }
        }
        val target = if (v == null) absent else colorOf(v, absent)
        val motion = n.motions?.get(prop) ?: return target
        val a = anim(n, prop)
        if (!a.known || now.isNaN()) {
            a.known = true
            a.fromColor = target
            a.toColor = target
            a.start = NEVER
            return target
        }
        if (a.toColor != target) {
            a.fromColor = mix(a.fromColor, a.toColor, progress(a, motion))
            a.toColor = target
            a.start = now
        }
        val p = progress(a, motion)
        if (p < 1.0) moving = true
        return mix(a.fromColor, a.toColor, p)
    }

    private fun colorOf(v: Value, absent: Int): Int = when (v.kind) {
        Value.COLOR -> v.int
        Value.COLOR_TOKEN -> tokens.colors[v.int]
        Value.EXPR -> {
            evaluator.evaluate(v.expr as Expr, scope, cell)
            if (cell.kind != Kind.TEXT) {
                absent
            } else {
                val text = cell.text
                val token = colorByToken[text]
                if (token != null) tokens.colors[token] else if (Colors.isValid(text)) Colors.parse(text) else absent
            }
        }

        else -> absent
    }

    private fun number(n: SceneNode, prop: Int, absent: Double): Double {
        val v = pick(n, prop)
        val target = when {
            v == null -> absent
            v.kind == Value.NUMBER -> v.number
            else -> {
                evaluator.evaluate(v.expr as Expr, scope, cell)
                if (cell.kind == Kind.NUMBER) cell.number else absent
            }
        }
        val motion = n.motions?.get(prop) ?: return target
        val a = anim(n, prop)
        if (!a.known || now.isNaN() || (reduceMotion && prop >= Dyn.ROTATE)) {
            a.known = true
            a.from = target
            a.to = target
            a.start = NEVER
            return target
        }
        if (a.to != target) {
            a.from += (a.to - a.from) * progress(a, motion)
            a.to = target
            a.start = now
        }
        val p = progress(a, motion)
        if (p < 1.0) moving = true else return a.to
        return a.from + (a.to - a.from) * p
    }

    private fun anim(n: SceneNode, prop: Int): Anim {
        val all = n.anims ?: arrayOfNulls<Anim>(Dyn.COUNT).also { n.anims = it }
        return all[prop] ?: Anim().also { all[prop] = it }
    }

    private fun progress(a: Anim, motion: Motion): Double =
        if (motion.duration <= 0.0) 1.0 else motion.ease((now - a.start) / motion.duration)

    private fun mix(from: Int, to: Int, p: Double): Int {
        if (p >= 1.0 || from == to) return to
        var out = 0
        for (shift in 24 downTo 0 step 8) {
            val a = (from ushr shift) and 255
            val b = (to ushr shift) and 255
            val v = floor(a + (b - a) * p + 0.5).toInt()
            out = out or ((if (v < 0) 0 else if (v > 255) 255 else v) shl shift)
        }
        return out
    }

    private fun enter(n: SceneNode, e: Enter) {
        if (now.isNaN()) return
        val t = now - n.since - e.delay
        if (t >= e.motion.duration) return
        moving = true
        val p = if (e.motion.duration <= 0.0) 1.0 else e.motion.ease(t / e.motion.duration)
        n.curOpacity *= unit(e.opacity + (1.0 - e.opacity) * p)
        if (reduceMotion) return
        n.curScale *= e.scale + (1.0 - e.scale) * p
        n.curMoveX += e.moveX * (1.0 - p)
        n.curMoveY += e.moveY * (1.0 - p)
    }

    private fun text(n: SceneNode): String {
        val v = pick(n, Dyn.TEXT) ?: return n.fallback
        evaluator.evaluateText(v.template!!, scope, cell)
        if (cell.kind != Kind.TEXT) return n.fallback
        // In every theme, what is no longer sure looks like it.
        if (cell.status == Status.STALE) n.curOpacity *= STALE_OPACITY
        return cell.text
    }

    private fun picture(n: SceneNode): Any? {
        val v = pick(n, Dyn.PICTURE) ?: return null
        if (v.kind == Value.PICTURE) return v.ref
        evaluator.evaluate(v.expr as Expr, scope, cell)
        return when (cell.kind) {
            Kind.TEXT -> theme.iconMap[cell.text] ?: theme.imageIndex[cell.text]
            Kind.OPAQUE -> cell.ref as? ImageValue
            else -> null
        }
    }

    private fun unit(v: Double): Double = if (v < 0.0) 0.0 else if (v > 1.0) 1.0 else v

    // ---------------------------------------------------------------- touch

    /**
     * The node a finger at ([x], [y]) would press: the front-most shown node with an action whose box holds the
     * point. In design units; divide device pixels by [ScreenMatch.scale] first. Call [update] before.
     *
     * With [reach], a node smaller than that in one direction also answers to a finger beside it, if no other
     * node is there: small targets are hard to hit in a moving car. Transforms are not considered.
     */
    fun hitTest(x: Double, y: Double, reach: Double = 0.0): SceneNode? {
        val exact = hit(root, x, y)
        if (exact != null || !(reach > 0.0)) return exact
        nearest = null
        nearestDistance = Double.MAX_VALUE
        near(root, x, y, reach)
        return nearest.also { nearest = null }
    }

    private var nearest: SceneNode? = null
    private var nearestDistance = 0.0

    private fun hit(n: SceneNode, x: Double, y: Double): SceneNode? {
        if (!n.shown) return null
        val within = inside(n, x, y)
        if (within || !n.clip) {
            var i = n.children.size - 1
            while (i >= 0) hit(n.children[i--], x, y)?.let { return it }
        }
        return if (within && n.isInteractive) n else null
    }

    private fun near(n: SceneNode, x: Double, y: Double, reach: Double) {
        if (!n.shown || (n.clip && !inside(n, x, y))) return
        if (n.isInteractive && (n.w < reach || n.h < reach)) {
            val dx = gap(x, n.absX, n.w, reach)
            val dy = gap(y, n.absY, n.h, reach)
            if (dx >= 0.0 && dy >= 0.0 && dx * dx + dy * dy <= nearestDistance) {
                nearest = n
                nearestDistance = dx * dx + dy * dy
            }
        }
        for (c in n.children) near(c, x, y, reach)
    }

    /** Distance of [v] from the stretch that starts at [from]; -1 if it is outside the stretch enlarged to [reach]. */
    private fun gap(v: Double, from: Double, size: Double, reach: Double): Double {
        val extra = if (size < reach) (reach - size) / 2.0 else 0.0
        if (v < from - extra || v >= from + size + extra) return -1.0
        return if (v < from) from - v else if (v > from + size) v - from - size else 0.0
    }

    private fun inside(n: SceneNode, x: Double, y: Double): Boolean =
        x >= n.absX && y >= n.absY && x < n.absX + n.w && y < n.absY + n.h

    /** The node an editor selects at this point: the front-most shown node of any kind. */
    fun nodeAt(x: Double, y: Double): SceneNode? = any(root, x, y)

    private fun any(n: SceneNode, x: Double, y: Double): SceneNode? {
        if (!n.shown) return null
        val within = inside(n, x, y)
        if (within || !n.clip) {
            var i = n.children.size - 1
            while (i >= 0) any(n.children[i--], x, y)?.let { return it }
        }
        return if (within) n else null
    }

    /** The innermost node at this point whose content can be moved in the given direction, or null. */
    fun scrollTarget(x: Double, y: Double, sideways: Boolean): SceneNode? = scroller(root, x, y, sideways)

    private fun scroller(n: SceneNode, x: Double, y: Double, sideways: Boolean): SceneNode? {
        if (!n.shown || (n.clip && !inside(n, x, y))) return null
        var i = n.children.size - 1
        while (i >= 0) scroller(n.children[i--], x, y, sideways)?.let { return it }
        return if (n.canScroll && n.scrollsX == sideways) n else null
    }

    /** Moves the content of a scroll node. Returns false if it was already at that place or cannot go there. */
    fun scrollTo(node: SceneNode, offset: Double): Boolean {
        if (node.type != SceneNode.SCROLL || offset.isNaN()) return false
        val to = if (offset < 0.0) 0.0 else if (offset > node.scrollMax) node.scrollMax else offset
        if (to == node.scroll) return false
        node.scroll = to
        placeNeeded = true
        dirty = true
        return true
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
    fun tap(node: SceneNode, host: ActionHost): Boolean {
        if (node.type == SceneNode.INPUT && node.onTap == null) {
            host.perform(Action("input.edit", mapOf("state" to theme.states[node.stateIndex].name, "node" to node.id)))
            return true
        }
        return perform(node, node.onTap, host)
    }

    fun longPress(node: SceneNode, host: ActionHost): Boolean = perform(node, node.onLongPress, host)

    /** Enter was pressed while writing into the input [node]. */
    fun submit(node: SceneNode, host: ActionHost): Boolean = perform(node, node.onSubmit, host)

    private fun perform(node: SceneNode, actions: Array<ActionDef>?, host: ActionHost): Boolean {
        if (actions == null) return false
        // All arguments are read before the first action changes anything.
        val ready = actions.map { resolve(node, it) }
        for (a in ready) {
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

    private fun resolve(node: SceneNode, def: ActionDef): Action {
        if (def.args.values.none { it is Template }) return Action(def.name, def.args)
        current = node
        val out = HashMap<String, Any>()
        for ((key, value) in def.args) {
            if (value !is Template) {
                out[key] = value
                continue
            }
            val single = value.single
            if (single != null) evaluator.evaluate(single, scope, cell) else evaluator.evaluateText(value, scope, cell)
            when (cell.kind) {
                Kind.TEXT -> out[key] = cell.text
                Kind.NUMBER -> out[key] = cell.number
                Kind.BOOL -> out[key] = cell.boolean
            }
        }
        return Action(def.name, out)
    }

    /** The node with this id, or null. Nodes inside a component are called `id of the use node/id inside`. */
    fun find(id: String): SceneNode? = find(root, id)

    private fun find(n: SceneNode, id: String): SceneNode? {
        if (n.id == id) return n
        for (c in n.children) find(c, id)?.let { return it }
        return null
    }

    /** Every node, a node before its children. */
    fun forEachNode(visit: (SceneNode) -> Unit) = walk(root, visit)

    private fun walk(n: SceneNode, visit: (SceneNode) -> Unit) {
        visit(n)
        for (c in n.children) walk(c, visit)
    }

    /**
     * Plays the page's entry as the shell's `pageHost` describes it. Called by the host when it opens this page
     * from another one; [backwards] when it goes back.
     */
    fun enterPage(backwards: Boolean) {
        val page = pageRoot ?: return
        val host = page.parent ?: return
        val e = host.enter ?: return
        page.enter = if (backwards) Enter(e.opacity, e.scale, -e.moveX, -e.moveY, e.motion, 0.0) else Enter(e.opacity, e.scale, e.moveX, e.moveY, e.motion, 0.0)
        page.since = Double.NaN
        dirty = true
    }

    /**
     * The page a swipe leads to: the next one in the theme's pager with [step] 1, the one before with -1, leaving
     * out those whose condition does not hold. Null at the end, and on a page that is not in the pager.
     */
    fun neighbour(step: Int): String? {
        val stops = compiler.pager
        val at = stops.indexOfFirst { it.first == pageId }
        if (at < 0) return null
        current = root
        var i = at + step
        while (i >= 0 && i < stops.size) {
            val condition = stops[i].second
            if (condition == null || evaluator.evaluateCondition(condition, scope)) return stops[i].first
            i += step
        }
        return null
    }

    /** This page can be swiped away in one direction at least. */
    val canSwipe: Boolean get() = neighbour(1) != null || neighbour(-1) != null

    /** The page follows a finger that has moved sideways by [by], and only a little where there is nothing to go to. */
    fun dragPage(by: Double) {
        val to = if (by != 0.0 && neighbour(if (by < 0.0) 1 else -1) == null) by * 0.2 else by
        if (to == drag) return
        drag = to
        dirty = true
    }

    /**
     * The finger has left the screen after moving by [by], at [speed] units a second. Returns the page to open,
     * which its scene then shows with [enterFromSide], or null if this page stays and goes back to its place.
     */
    fun endSwipe(by: Double, speed: Double): String? {
        val step = if (by < 0.0) 1 else -1
        val along = if (by < 0.0) -speed else speed
        val far = (if (by < 0.0) -by else by) >= match.width * SWIPE_SHARE
        // Moving back again at the end takes the swipe back, however far it went.
        val target = if (along > -SWIPE_SPEED && (far || along >= SWIPE_SPEED)) neighbour(step) else null
        if (target == null && drag != 0.0) {
            swiped.enter = Enter(1.0, 1.0, drag, 0.0, SWIPE_MOTION, 0.0)
            swiped.since = Double.NaN
        }
        drag = 0.0
        dirty = true
        return target
    }

    /** This page was reached by a swipe: it comes in from the right with [step] 1, from the left with -1. */
    fun enterFromSide(step: Int) {
        drag = 0.0
        swiped.enter = Enter(0.0, 1.0, step * match.width * SWIPE_SHARE, 0.0, SWIPE_MOTION, 0.0)
        swiped.since = Double.NaN
        dirty = true
    }

    companion object {
        /** The share of the width a page has to be moved by to change it. */
        private const val SWIPE_SHARE = 0.15

        /** A quick swipe changes the page however short it is. In units a second. */
        private const val SWIPE_SPEED = 600.0
        private val SWIPE_MOTION = Motion(220.0, 0.2, 0.0, 0.0, 1.0)

        private const val STALE_OPACITY = 0.5

        private const val WHITE = -1
        private const val BLACK = 0xFF shl 24
        private const val NEVER = -1.0e15

        /**
         * Builds the scene for [pageId], or returns null if the theme has no such page or no node can be shown.
         *
         * [overlay] holds the user's own content for slots: slot id to a node as JSON text (blueprint 9.3).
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
            overlay: Map<String, String> = emptyMap(),
        ): Scene? {
            val strings = theme.stringTables[formats.settings.language]
            val compiler = SceneCompiler(theme, tokens, match.screen.id, diagnostics, data, strings, overlay)
            val root = compiler.compile(pageId) ?: return null
            return Scene(theme, pageId, data, state, tokens, formats, match, root, compiler)
        }

        private fun findPageRoot(n: SceneNode): SceneNode? {
            if (n.type == SceneNode.PAGE_HOST) return n.children.firstOrNull()
            for (c in n.children) findPageRoot(c)?.let { return it }
            return null
        }

        /**
         * Cuts the scene into layers: the shell's and the page's own background, and one layer for each node
         * directly inside them. A container that clips its content or repeats a template stays in one piece.
         */
        private fun splitIntoLayers(root: SceneNode): Array<Layer> {
            val out = ArrayList<Layer>()
            split(root, out)
            return out.toTypedArray()
        }

        private fun split(n: SceneNode, out: ArrayList<Layer>) {
            if (n.clip || n.repeat != null) {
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
