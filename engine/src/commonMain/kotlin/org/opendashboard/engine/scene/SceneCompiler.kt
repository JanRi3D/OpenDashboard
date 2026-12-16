package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Binary
import org.opendashboard.engine.expr.BoolLit
import org.opendashboard.engine.expr.Call
import org.opendashboard.engine.expr.Conditional
import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.ExprChecker
import org.opendashboard.engine.expr.ExprParser
import org.opendashboard.engine.expr.ExprSyntaxError
import org.opendashboard.engine.expr.Field
import org.opendashboard.engine.expr.Fn
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.NumberLit
import org.opendashboard.engine.expr.Op
import org.opendashboard.engine.expr.PathRef
import org.opendashboard.engine.expr.Template
import org.opendashboard.engine.expr.TextLit
import org.opendashboard.engine.expr.Unary
import org.opendashboard.engine.layout.TextBlock
import org.opendashboard.engine.layout.TextStyle
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.JsonArray
import org.opendashboard.engine.model.JsonBoolean
import org.opendashboard.engine.model.JsonNumber
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonReader
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.theme.Colors
import org.opendashboard.engine.theme.ComponentDef
import org.opendashboard.engine.theme.Document
import org.opendashboard.engine.theme.Motion
import org.opendashboard.engine.theme.ParamDef
import org.opendashboard.engine.theme.Src
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable
import org.opendashboard.engine.vector.PathBuilder
import org.opendashboard.engine.vector.PathError
import org.opendashboard.engine.vector.PathParser
import kotlin.math.floor

/** Where a node is being read: its file, the component it belongs to, and that component's parameters. */
internal class Ctx(
    val src: Src,
    /** Put in front of every id, so that the nodes of two instances of a component stay apart. */
    val prefix: String,
    val component: ComponentDef?,
    val args: Map<String, Arg>,
    val inShell: Boolean,
    /** Names that stand for an item of a list here, with their index in the compiler's table of items. */
    val items: Map<String, Int> = emptyMap(),
    /** The user's own content for a slot, not the theme's. */
    val foreign: Boolean = false,
) {
    fun forItem(prefix: String, name: String, item: Int) = Ctx(src, prefix, component, args, inShell, items + (name to item), foreign)
}

/** Where a name such as `item` gets its value: the [index]th shown item of a list, or any one of them while filtering. */
internal class ItemSource(val owner: SceneNode, val index: Int) {
    var probe = -1
}

/** A parameter value as the user of a component wrote it, with the place it was written in. */
internal class Arg(val json: JsonValue, val ctx: Ctx, val param: ParamDef) {
    var exprDone = false
    var expr: Expr? = null
    var templateDone = false
    var template: Template? = null
}

/** A node's properties for the active screen class: the variant's value where it has one, else the node's own. */
internal class Props(val base: JsonObject, val over: JsonObject?) {
    operator fun get(name: String): JsonValue? = over?.get(name) ?: base[name]
}

/**
 * Turns the documents of a theme into the nodes of one scene: the shell with one page inside it, for one
 * screen class.
 *
 * Compiling is also how a theme is checked. Every fault is reported with its place and compiling goes on,
 * so one run lists everything. What is compiled is exactly what is checked; there is no second reading of
 * the format that could disagree with the first.
 *
 * Components are expanded here: each `use` becomes the component's nodes, with the parameters filled in.
 * `props.x` therefore does not exist when the theme runs.
 */
internal class SceneCompiler(
    private val theme: Theme,
    private val tokens: TokenTable,
    private val screenId: String,
    private val d: Diagnostics,
    private val data: DataStore,
    private val strings: Map<String, String>? = null,
    private val overlay: Map<String, String> = emptyMap(),
) {
    var nodeCount = 0
        private set

    val items = ArrayList<ItemSource>()

    /** For each list with a filter, the item the filter looks at. */
    val probes = HashMap<SceneNode, ItemSource>()

    /** Every action the compiled nodes can trigger. */
    val usedActions = ArrayList<ActionDef>()

    /** The places for apps the compiled nodes show, by name. */
    val appSlots = LinkedHashSet<String>()

    /** Ids of the nodes written directly in the page's own file, with their place, for the check across pages. */
    val pageIds = HashMap<String, Int>()
    var pageSrc: Src? = null
        private set

    /** Every data key the compiled nodes read, in the order they were met. */
    val usedKeys = LinkedHashSet<String>()

    /** The pages a swipe goes through, each with its condition. */
    val pager = ArrayList<Pair<String, Expr?>>()

    private val ids = HashSet<String>()
    private val expanding = ArrayList<String>()
    private var pageDoc: Document? = null
    private var pageHostSeen = false
    private var limitReported = false
    private var expressionTotal = 0.0
    private var totalReported = false

    fun compile(pageId: String): SceneNode? {
        val page = theme.page(pageId) ?: return null
        val doc = page.perScreen[screenId] ?: page.document ?: return null
        pageDoc = doc
        val pagerCtx = Ctx(Src(theme.source, d), "", null, NO_ARGS, true)
        for (stop in theme.pagerStops) {
            pager.add(Pair(stop.page, stop.condition?.let { condition(it, "'when'", pagerCtx) }))
        }
        val shell = theme.shell ?: return pageRoot(doc, 0)
        val ctx = Ctx(Src(shell.file, d), "", null, NO_ARGS, true)
        val root = node(shell.root, ctx, 0)
        if (root != null && !pageHostSeen) {
            ctx.src.error("shell.noPageHost", "The shell has no 'pageHost' node, so no page can ever be shown", shell.root)
        }
        return root
    }

    /**
     * Reads a component on its own, with no parameter filled in. This is how components that no page uses yet
     * are checked: they can still be put into a slot later.
     */
    fun compileAlone(component: ComponentDef): SceneNode? {
        val root = component.root ?: return null
        expanding.add(component.name)
        return node(root, Ctx(Src(component.document.file, d), "", component, NO_ARGS, false), 0)
    }

    private fun pageRoot(doc: Document, depth: Int): SceneNode? {
        val src = Src(doc.file, d)
        pageSrc = src
        src.unknown(doc.root, PAGE_KEYS, "A page")
        val root = src.need(doc.root, "root", "A page") ?: return null
        return node(root, Ctx(src, "", null, NO_ARGS, false), depth)
    }

    // ---------------------------------------------------------------- nodes

    private fun node(v: JsonValue, ctx: Ctx, depth: Int): SceneNode? {
        val src = ctx.src
        val o = src.obj(v, "A node") ?: return null
        if (depth > MAX_DEPTH) {
            src.error("limit.depth", "Nodes are nested more than $MAX_DEPTH levels deep", o)
            return null
        }
        val typeValue = src.need(o, "type", "A node")
        val typeName = src.text(typeValue, "'type'") ?: return null
        val type = SceneNode.TYPE_NAMES.indexOf(typeName)
        if (type < 0) {
            src.error("node.type", "There is no node type '$typeName'", typeValue)
            return null
        }
        val idValue = src.need(o, "id", "A $typeName node")
        val rawId = src.text(idValue, "'id'") ?: return null
        if (!Src.isId(rawId)) {
            src.error("id.invalid", "'$rawId' is not a valid id: use letters, digits, '.', '_' and '-', starting with a letter", idValue)
            return null
        }
        val id = ctx.prefix + rawId
        val offset = idValue?.offset ?: -1
        val written = ctx.component == null && !ctx.inShell && !ctx.foreign
        if (!ids.add(id) || (written && (pageIds[rawId] ?: offset) != offset)) {
            src.error("id.duplicate", "The id '$rawId' is used by more than one node", idValue)
            return null
        }
        if (written) pageIds[rawId] = offset
        if (nodeCount >= MAX_NODES) {
            if (!limitReported) src.error("limit.nodes", "The page has more than $MAX_NODES nodes once its components are filled in", o)
            limitReported = true
            return null
        }
        val what = "The node '$rawId'"
        checkKeys(o, type, src, what, false)

        var over: JsonObject? = null
        val variants = src.obj(o["variants"], "'variants'")
        if (variants != null) {
            for (i in 0 until variants.size) {
                val screen = variants.nameAt(i)
                if (theme.screens.none { it.id == screen }) {
                    src.errorAt("screen.unknown", "The theme has no screen class '$screen'", variants.keyOffsetAt(i))
                    continue
                }
                val vo = src.obj(variants.valueAt(i), "The variant for '$screen'") ?: continue
                checkKeys(vo, type, src, "The variant for '$screen'", true)
                if (screen == screenId) over = vo
            }
        }
        val p = Props(o, over)
        val n = SceneNode(type, id)
        nodeCount++
        common(n, p, ctx, what)
        when (type) {
            SceneNode.FRAME -> frame(n, p, ctx, depth, what)
            SceneNode.TEXT -> text(n, p, ctx, what)
            SceneNode.SHAPE -> shape(n, p, ctx, what)
            SceneNode.PROGRESS -> progress(n, p, ctx, what)
            SceneNode.USE -> use(n, p, ctx, depth, what)
            SceneNode.SLOT -> slot(n, p, ctx, depth)
            SceneNode.PAGE_HOST -> pageHost(n, p, ctx, depth, o)
            SceneNode.ICON -> icon(n, p, ctx, what)
            SceneNode.IMAGE -> image(n, p, ctx, what)
            SceneNode.GAUGE -> gauge(n, p, ctx, what)
            SceneNode.REPEAT -> repeat(n, p, ctx, depth, what)
            SceneNode.SCROLL -> scroll(n, p, ctx, depth, what)
            SceneNode.INPUT -> input(n, p, ctx, what)
        }
        rules(n, p["rules"], ctx)
        transitions(n, p["transitions"], ctx)
        return n
    }

    private fun slot(n: SceneNode, p: Props, ctx: Ctx, depth: Int) {
        ctx.src.list(p["accepts"], "'accepts'")
        val own = overlay[n.id]
        if (own != null) {
            if (own.isEmpty()) return
            // What the user put here is checked on its own. If it does not work any more, the theme's content returns.
            val faults = Diagnostics()
            val file = SourceFile("profile/" + n.id, own)
            val content = JsonReader.parse(file, faults)
            val before = nodeCount
            val child = if (content == null) null else node(content, Ctx(Src(file, faults), n.id + "/", null, NO_ARGS, ctx.inShell, ctx.items, true), depth + 1)
            if (child != null && !faults.hasErrors) {
                adopt(n, child)
                return
            }
            nodeCount = before
            for (fault in faults.items) d.warning("overlay.invalid", "The content chosen for '${n.id}' cannot be shown: ${fault.message}", ctx.src.file, -1)
        }
        val content = p["default"]
        if (content != null) adopt(n, node(content, ctx, depth + 1))
    }

    private fun adopt(parent: SceneNode, child: SceneNode?) {
        if (child == null) return
        child.parent = parent
        parent.children = arrayOf(child)
    }

    private fun checkKeys(o: JsonObject, type: Int, src: Src, what: String, variant: Boolean) {
        for (i in 0 until o.size) {
            val key = o.nameAt(i)
            if (variant && key in NOT_IN_VARIANT) {
                src.errorAt("variant.property", "A variant cannot change '$key'", o.keyOffsetAt(i))
            } else if (key in COMMON || key in BY_TYPE[type]) {
                continue
            } else if (key in LATER || key in LATER_BY_TYPE[type]) {
                src.warningAt("property.notImplemented", "'$key' is not implemented in this version yet and is ignored", o.keyOffsetAt(i))
            } else {
                src.warningAt("property.unknown", "$what has no property '$key'; it is ignored", o.keyOffsetAt(i))
            }
        }
    }

    private fun common(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        src.text(p["name"], "'name'")?.let { n.name = it }
        src.text(p["label"], "'label'")
        src.bool(p["locked"], "'locked'", false)
        box(n, src.obj(p["box"], "'box'"), ctx)
        n.dyn[Dyn.OPACITY] = numberValue(p["opacity"], "'opacity'", ctx, 0.0, 1.0, "from 0 to 1")
        n.dyn[Dyn.ROTATE] = numberValue(p["rotate"], "'rotate'", ctx, -LIMIT, LIMIT, "an angle in degrees")
        n.dyn[Dyn.SCALE] = numberValue(p["scale"], "'scale'", ctx, 0.0, 100.0, "from 0 to 100")
        translate(p["translate"], ctx) { x, y ->
            n.dyn[Dyn.MOVE_X] = x
            n.dyn[Dyn.MOVE_Y] = y
        }
        pair(p["pivot"], "'pivot'", ctx, -10.0, "a share of the box") { x, y ->
            n.pivotX = x
            n.pivotY = y
        }
        enter(n, p["enter"], ctx)
        val condition = p["visibleWhen"]
        if (condition != null) n.visibleWhen = condition(condition, "'visibleWhen'", ctx)
        val on = src.obj(p["on"], "'on'")
        if (on != null) {
            src.unknown(on, if (n.type == SceneNode.INPUT) INPUT_ON_KEYS else ON_KEYS, "'on'")
            n.onTap = actions(on["tap"], ctx)
            n.onLongPress = actions(on["longPress"], ctx)
            if (n.type == SceneNode.INPUT) n.onSubmit = actions(on["submit"], ctx)
        }
    }

    private fun box(n: SceneNode, box: JsonObject?, ctx: Ctx) {
        if (box == null) return
        val src = ctx.src
        src.unknown(box, BOX_KEYS, "'box'")
        length(n, SceneNode.LEFT, box["left"], "'left'", ctx, false)
        length(n, SceneNode.RIGHT, box["right"], "'right'", ctx, false)
        length(n, SceneNode.TOP, box["top"], "'top'", ctx, false)
        length(n, SceneNode.BOTTOM, box["bottom"], "'bottom'", ctx, false)
        length(n, SceneNode.CENTER_X, box["centerX"], "'centerX'", ctx, false)
        length(n, SceneNode.CENTER_Y, box["centerY"], "'centerY'", ctx, false)
        length(n, SceneNode.WIDTH, box["width"], "'width'", ctx, true)
        length(n, SceneNode.HEIGHT, box["height"], "'height'", ctx, true)
        n.minWidth = number(box["minWidth"], "'minWidth'", ctx, 0.0, 0.0, "0 or more")
        n.maxWidth = number(box["maxWidth"], "'maxWidth'", ctx, SceneNode.NO_LIMIT, 0.0, "0 or more")
        n.minHeight = number(box["minHeight"], "'minHeight'", ctx, 0.0, 0.0, "0 or more")
        n.maxHeight = number(box["maxHeight"], "'maxHeight'", ctx, SceneNode.NO_LIMIT, 0.0, "0 or more")
        n.grow = number(box["grow"], "'grow'", ctx, 0.0, 0.0, "0 or more")
        val aspect = number(box["aspect"], "'aspect'", ctx, 0.0, 0.0, "larger than 0")
        if (box.has("aspect") && aspect == 0.0) {
            src.error("value.range", "'aspect' is width divided by height and must be larger than 0", box["aspect"])
        } else {
            n.aspect = aspect
        }
        conflict(n, src, box, SceneNode.LEFT, SceneNode.RIGHT, SceneNode.CENTER_X, SceneNode.WIDTH, "left", "right", "centerX", "width")
        conflict(n, src, box, SceneNode.TOP, SceneNode.BOTTOM, SceneNode.CENTER_Y, SceneNode.HEIGHT, "top", "bottom", "centerY", "height")
    }

    /** On each axis at most two of start, end and size may be given; a centre excludes start and end. */
    private fun conflict(n: SceneNode, src: Src, box: JsonObject, start: Int, end: Int, centre: Int, size: Int, sn: String, en: String, cn: String, zn: String) {
        val k = n.lenKind
        if (k[centre] != SceneNode.LEN_NONE && (k[start] != SceneNode.LEN_NONE || k[end] != SceneNode.LEN_NONE)) {
            src.error("box.conflict", "'$cn' cannot be combined with '$sn' or '$en'", box[cn])
            k[centre] = SceneNode.LEN_NONE
        } else if (k[start] != SceneNode.LEN_NONE && k[end] != SceneNode.LEN_NONE && k[size] != SceneNode.LEN_NONE) {
            src.error("box.conflict", "'$sn', '$en' and '$zn' are given together; two of them already fix the box", box[zn])
            k[size] = SceneNode.LEN_NONE
        }
    }

    private fun length(n: SceneNode, index: Int, v: JsonValue?, what: String, ctx: Ctx, size: Boolean) {
        if (v == null) return
        val src = ctx.src
        when (v) {
            is JsonNumber -> setLength(n, index, SceneNode.LEN_UNITS, v.value, size, src, v, what)
            is JsonString -> {
                val s = v.value
                when {
                    s == "hug" && size -> n.lenKind[index] = SceneNode.LEN_HUG
                    s.endsWith("%") -> {
                        val percent = simpleNumber(s.substring(0, s.length - 1))
                        if (percent.isNaN()) {
                            src.error("value.type", "$what: '$s' is not a percentage; write for example '50%'", v)
                        } else {
                            setLength(n, index, SceneNode.LEN_PERCENT, percent, size, src, v, what)
                        }
                    }

                    s.startsWith("$") -> {
                        val value = tokenNumber(v, ctx)
                        if (!value.isNaN()) setLength(n, index, SceneNode.LEN_UNITS, value, size, src, v, what)
                    }

                    s.contains("{{") -> {
                        val value = fixedNumber(v, what, ctx)
                        if (!value.isNaN()) setLength(n, index, SceneNode.LEN_UNITS, value, size, src, v, what)
                    }

                    else -> src.error(
                        "value.type",
                        if (size) "$what must be a number, a percentage such as '50%' or 'hug', but is '$s'" else "$what must be a number or a percentage such as '50%', but is '$s'",
                        v,
                    )
                }
            }

            else -> src.wrongKind(v, what, "a number")
        }
    }

    private fun setLength(n: SceneNode, index: Int, kind: Int, value: Double, size: Boolean, src: Src, v: JsonValue, what: String) {
        if (size && value < 0.0) {
            src.error("value.range", "$what cannot be negative", v)
            return
        }
        if (value < -LIMIT || value > LIMIT) {
            src.error("value.range", "$what is out of range", v)
            return
        }
        n.lenKind[index] = kind
        n.len[index] = value
    }

    /** What frames, lists and scroll regions have in common: how the children stand and how the box looks. */
    private fun container(n: SceneNode, p: Props, ctx: Ctx) {
        layout(n, p["layout"], ctx)
        padding(n, p["padding"], ctx)
        n.dyn[Dyn.FILL] = fillValue(p["fill"], ctx)
        stroke(n, p["stroke"], ctx)
        radius(n, p["radius"], ctx)
        shadow(n, p["shadow"], ctx)
        n.clip = ctx.src.bool(p["clip"], "'clip'", false)
    }

    private fun scroll(n: SceneNode, p: Props, ctx: Ctx, depth: Int, what: String) {
        n.scrollsX = ctx.src.choice(p["direction"], "'direction'", SCROLL_DIRECTIONS, 0) == 1
        frame(n, p, ctx, depth, what)
        n.clip = true
    }

    private fun repeat(n: SceneNode, p: Props, ctx: Ctx, depth: Int, what: String) {
        val src = ctx.src
        container(n, p, ctx)
        val sourceValue = src.need(p.base, "source", what)
        val template = src.need(p.base, "template", what)
        val name = src.text(p["as"], "'as'") ?: "item"
        if (!Src.isName(name) || name in RESERVED_NAMES) {
            src.error("repeat.name", "'$name' cannot be used as the name of an item", p["as"])
            return
        }
        val limit = number(p["limit"], "'limit'", ctx, 500.0, 1.0, "a whole number from 1 to 1000")
        if (limit > 1000.0 || limit != floor(limit)) src.error("value.range", "'limit' must be a whole number from 1 to 1000", p["limit"])
        val source = if (sourceValue == null) null else bare(p["source"] ?: sourceValue, "'source'", ctx, Kind.LIST)
        var filter: Expr? = null
        val where = p["where"]
        if (where != null) {
            val probe = ItemSource(n, -1)
            items.add(probe)
            probes[n] = probe
            filter = condition(where, "'where'", ctx.forItem(ctx.prefix, name, items.size - 1))
        }
        if (source == null || template == null) return
        n.repeat = Repeat(source, filter, if (limit > 1000.0) 1000 else limit.toInt(), template, ctx, depth, name)
        // The first copy is made at once, so that the template is checked even while the list is empty.
        grow(n)
    }

    /** Adds one more copy of a list's template. Returns false if that is not possible. */
    fun grow(n: SceneNode): Boolean {
        val r = n.repeat ?: return false
        val index = n.children.size
        items.add(ItemSource(n, index))
        val child = node(r.template, r.ctx.forItem(n.id + "/" + index + "/", r.name, items.size - 1), r.depth + 1) ?: return false
        child.parent = n
        n.children = n.children + child
        stagger(n, child, index)
        return true
    }

    private fun frame(n: SceneNode, p: Props, ctx: Ctx, depth: Int, what: String) {
        val src = ctx.src
        container(n, p, ctx)
        val list = src.list(p["children"], "'children'") ?: return
        val children = ArrayList<SceneNode>()
        for (item in list.items) {
            val child = node(item, ctx, depth + 1) ?: continue
            child.parent = n
            stagger(n, child, children.size)
            children.add(child)
        }
        n.children = children.toTypedArray()
        if (n.layout != SceneNode.LAYOUT_FREE) {
            for (i in 0 until list.size) {
                val box = ((list[i] as? JsonObject)?.get("box") as? JsonObject) ?: continue
                for (key in POSITION_KEYS) {
                    if (box.has(key)) {
                        src.warningAt("box.ignored", "'$key' has no effect here: $what places its children itself", box.keyOffset(key))
                    }
                }
            }
        }
    }

    private fun layout(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        if (v == null) return
        val src = ctx.src
        if (v is JsonString) {
            val type = src.choice(v, "'layout'", LAYOUTS, 0)
            if (type >= 0) n.layout = type
            return
        }
        val o = src.obj(v, "'layout'") ?: return
        src.unknown(o, LAYOUT_KEYS, "'layout'")
        val type = src.choice(src.need(o, "type", "'layout'"), "'type'", LAYOUTS, 0)
        if (type >= 0) n.layout = type
        n.gap = number(o["gap"], "'gap'", ctx, 0.0, 0.0, "0 or more")
        val align = src.choice(o["align"], "'align'", ALIGNS, 0)
        if (align >= 0) n.align = align
        val justify = src.choice(o["justify"], "'justify'", JUSTIFIES, 0)
        if (justify >= 0) n.justify = justify
        val columns = number(o["columns"], "'columns'", ctx, 1.0, 1.0, "a whole number from 1 to 64")
        if (columns > 64.0 || columns != floor(columns)) {
            src.error("value.range", "'columns' must be a whole number from 1 to 64", o["columns"])
        } else {
            n.columns = columns.toInt()
        }
        n.columnGap = number(o["columnGap"], "'columnGap'", ctx, n.gap, 0.0, "0 or more")
        n.rowGap = number(o["rowGap"], "'rowGap'", ctx, n.gap, 0.0, "0 or more")
        if (n.layout == SceneNode.LAYOUT_GRID && !o.has("columns")) {
            src.error("property.missing", "A grid needs 'columns'", o)
        }
        if (n.align == SceneNode.ALIGN_BASELINE && n.layout != SceneNode.LAYOUT_ROW) {
            src.error("value.choice", "'baseline' aligns the texts of a row; it has no meaning in this layout", o["align"])
            n.align = SceneNode.ALIGN_START
        }
    }

    /** One number for all sides, two for vertical and horizontal, or four: top, right, bottom, left. */
    private fun padding(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        if (v == null) return
        if (v is JsonArray) {
            if (v.size != 2 && v.size != 4) {
                ctx.src.error("value.type", "'padding' takes one number, two (vertical, horizontal) or four (top, right, bottom, left)", v)
                return
            }
            n.padTop = number(v[0], "'padding'", ctx, 0.0, 0.0, "0 or more")
            n.padRight = number(v[1], "'padding'", ctx, 0.0, 0.0, "0 or more")
            n.padBottom = if (v.size == 4) number(v[2], "'padding'", ctx, 0.0, 0.0, "0 or more") else n.padTop
            n.padLeft = if (v.size == 4) number(v[3], "'padding'", ctx, 0.0, 0.0, "0 or more") else n.padRight
        } else {
            val all = number(v, "'padding'", ctx, 0.0, 0.0, "0 or more")
            n.padTop = all
            n.padRight = all
            n.padBottom = all
            n.padLeft = all
        }
    }

    /** One number for all corners, or four: top left, top right, bottom right, bottom left. */
    private fun radius(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        if (v == null) return
        if (v is JsonArray) {
            if (v.size != 4) {
                ctx.src.error("value.type", "'radius' takes one number or four (top left, top right, bottom right, bottom left)", v)
                return
            }
            n.radiusTL = number(v[0], "'radius'", ctx, 0.0, 0.0, "0 or more")
            n.radiusTR = number(v[1], "'radius'", ctx, 0.0, 0.0, "0 or more")
            n.radiusBR = number(v[2], "'radius'", ctx, 0.0, 0.0, "0 or more")
            n.radiusBL = number(v[3], "'radius'", ctx, 0.0, 0.0, "0 or more")
        } else {
            val all = number(v, "'radius'", ctx, 0.0, 0.0, "0 or more")
            n.radiusTL = all
            n.radiusTR = all
            n.radiusBR = all
            n.radiusBL = all
        }
    }

    private fun stroke(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val o = ctx.src.obj(v, "'stroke'") ?: return
        for (i in 0 until o.size) {
            val key = o.nameAt(i)
            if (key == "dash") {
                ctx.src.warningAt("property.notImplemented", "'dash' is not implemented in this version yet and is ignored", o.keyOffsetAt(i))
            } else if (key != "color" && key != "width" && key != "cap" && key != "join") {
                ctx.src.warningAt("property.unknown", "'stroke' has no property '$key'; it is ignored", o.keyOffsetAt(i))
            }
        }
        n.dyn[Dyn.STROKE] = colorValue(ctx.src.need(o, "color", "'stroke'"), "The stroke's 'color'", ctx)
        n.strokeWidth = number(o["width"], "The stroke's 'width'", ctx, 1.0, 0.0, "0 or more")
        cap(n, o["cap"], ctx)
        val join = ctx.src.choice(o["join"], "'join'", JOINS, 0)
        if (join >= 0) n.strokeJoin = join
    }

    private fun cap(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val cap = ctx.src.choice(v, "'cap'", CAPS, 0)
        if (cap >= 0) n.strokeCap = cap
    }

    /** A colour, or a colour that runs from one place of the box to another. */
    private fun fillValue(v: JsonValue?, ctx: Ctx): Value? {
        if (v !is JsonObject) return colorValue(v, "'fill'", ctx)
        val src = ctx.src
        src.unknown(v, GRADIENT_KEYS, "'fill'")
        val kind = src.choice(src.need(v, "gradient", "A 'fill' that is an object"), "'gradient'", GRADIENTS, 0)
        if (kind < 0) return null
        val radial = kind == 1
        var x1 = if (radial) 0.5 else 0.0
        var y1 = if (radial) 0.5 else 0.0
        var x2 = if (radial) 0.5 else 0.0
        var y2 = if (radial) 0.5 else 1.0
        pair(v[if (radial) "center" else "from"], if (radial) "'center'" else "'from'", ctx, -10.0, "a share of the box") { x, y ->
            x1 = x
            y1 = y
        }
        pair(v[if (radial) "radius" else "to"], if (radial) "'radius'" else "'to'", ctx, -10.0, "a share of the box") { x, y ->
            x2 = x
            y2 = y
        }
        if (radial && !(x2 > 0.0 && y2 > 0.0)) {
            src.error("value.range", "The 'radius' of a gradient must be larger than 0", v["radius"])
            return null
        }
        val stops = src.list(src.need(v, "stops", "A gradient"), "'stops'") ?: return null
        if (stops.size < 2 || stops.size > 8) {
            src.error("value.type", "A gradient needs 2 to 8 stops", stops)
            return null
        }
        val at = DoubleArray(stops.size)
        val colors = ArrayList<Value>()
        for (i in 0 until stops.size) {
            val o = src.obj(stops[i], "A stop") ?: return null
            src.unknown(o, STOP_KEYS, "A stop")
            at[i] = number(o["at"], "'at'", ctx, i.toDouble() / (stops.size - 1), 0.0, "from 0 to 1")
            if (at[i] > 1.0 || (i > 0 && at[i] < at[i - 1])) {
                src.error("value.range", "The stops' 'at' must go from 0 to 1 in rising order", o["at"] ?: o)
                return null
            }
            colors.add(colorValue(src.need(o, "color", "A stop"), "A stop's 'color'", ctx) ?: return null)
        }
        return Value.gradient(Gradient(radial, x1, y1, x2, y2, at, colors.toTypedArray()))
    }

    private fun shadow(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        if (v == null) return
        var from = ctx
        val def = (if (v is JsonString) {
            val name = tokenName(v, "shadow", ctx) ?: return
            val found = theme.shadows[name]
            if (found == null && "shadow.$name" !in theme.faultyTokens) ctx.src.error("token.unknown", "The theme has no shadow '${v.value}'", v)
            from = Ctx(Src(theme.source, d), "", null, NO_ARGS, false)
            found
        } else {
            ThemeReader.readShadow(ctx.src, v, "'shadow'")
        }) ?: return
        n.shadowX = def.x
        n.shadowY = def.y
        n.shadowBlur = def.blur
        n.shadowColor = colorValue(def.color, "The shadow's 'color'", from)
    }

    // ---------------------------------------------------------------- transforms and motion

    /** Two fixed numbers `[x, y]`. */
    private inline fun pair(v: JsonValue?, what: String, ctx: Ctx, min: Double, range: String, done: (Double, Double) -> Unit) {
        if (v == null) return
        if (v !is JsonArray || v.size != 2) {
            ctx.src.error("value.type", "$what takes two numbers: horizontal and vertical", v)
            return
        }
        done(number(v[0], what, ctx, 0.0, min, range), number(v[1], what, ctx, 0.0, min, range))
    }

    private inline fun translate(v: JsonValue?, ctx: Ctx, done: (Value?, Value?) -> Unit) {
        if (v == null) return
        if (v !is JsonArray || v.size != 2) {
            ctx.src.error("value.type", "'translate' takes two numbers: horizontal and vertical", v)
            return
        }
        done(numberValue(v[0], "'translate'", ctx, -LIMIT, LIMIT, "a distance"), numberValue(v[1], "'translate'", ctx, -LIMIT, LIMIT, "a distance"))
    }

    /** A motion token or a motion written out. */
    private fun motion(v: JsonValue?, what: String, ctx: Ctx): Motion? {
        if (v is JsonString) {
            val name = tokenName(v, "motion", ctx) ?: return null
            val found = theme.motions[name]
            if (found == null && "motion.$name" !in theme.faultyTokens) ctx.src.error("token.unknown", "The theme has no motion '${v.value}'", v)
            return found
        }
        return ThemeReader.readMotion(ctx.src, v, what)
    }

    private fun transitions(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val o = ctx.src.obj(v, "'transitions'") ?: return
        val motions = arrayOfNulls<Motion>(Dyn.COUNT)
        for (i in 0 until o.size) {
            val key = o.nameAt(i)
            val prop = RULE_PROPS.indexOf(key)
            if (prop < 0 || prop == Dyn.TEXT || prop == Dyn.PICTURE || !applies(prop, n.type)) {
                ctx.src.errorAt(
                    "transition.property",
                    "'$key' of a ${SceneNode.TYPE_NAMES[n.type]} node cannot change gradually. Colours, opacity, levels, rotation, scale and translation can",
                    o.keyOffsetAt(i),
                )
                continue
            }
            val motion = motion(o.valueAt(i), "The transition of '$key'", ctx) ?: continue
            motions[prop] = motion
            if (prop == Dyn.MOVE_X) motions[Dyn.MOVE_Y] = motion
        }
        n.motions = motions
    }

    private fun enter(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val src = ctx.src
        val o = src.obj(v, "'enter'") ?: return
        src.unknown(o, ENTER_KEYS, "'enter'")
        var opacity = 1.0
        var scale = 1.0
        var x = 0.0
        var y = 0.0
        val from = src.obj(src.need(o, "from", "'enter'"), "'from'")
        if (from != null) {
            src.unknown(from, FROM_KEYS, "'from'")
            opacity = number(from["opacity"], "'opacity'", ctx, 1.0, 0.0, "from 0 to 1")
            if (opacity > 1.0) src.error("value.range", "'opacity' must be from 0 to 1", from["opacity"])
            scale = number(from["scale"], "'scale'", ctx, 1.0, 0.0, "0 or more")
            pair(from["translate"], "'translate'", ctx, -LIMIT, "a distance") { a, b ->
                x = a
                y = b
            }
        }
        val motion = motion(src.need(o, "motion", "'enter'"), "'motion'", ctx) ?: return
        val delay = number(o["delay"], "'delay'", ctx, 0.0, 0.0, "a time in milliseconds, 0 or more")
        val enter = Enter(opacity, scale, x, y, motion, if (delay > Motion.MAX_DURATION) Motion.MAX_DURATION else delay)
        if (o.has("stagger")) {
            // The children appear one after the other, not the container as a whole.
            n.stagger = number(o["stagger"], "'stagger'", ctx, 0.0, 0.0, "a time in milliseconds, 0 or more")
            n.enterEach = enter
            if (!isContainer(n.type)) src.error("enter.stagger", "Only a node with several children can have 'stagger'", o["stagger"])
        } else {
            n.enter = enter
        }
    }

    private fun stagger(n: SceneNode, child: SceneNode, index: Int) {
        val e = n.enterEach ?: return
        if (child.enter != null) return
        child.enter = Enter(e.opacity, e.scale, e.moveX, e.moveY, e.motion, e.delay + n.stagger * (if (index > MAX_STAGGER) MAX_STAGGER else index))
    }

    // ---------------------------------------------------------------- pictures

    private fun icon(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val v = ctx.src.need(p.base, "icon", what)
        if (v != null) n.dyn[Dyn.PICTURE] = pictureValue(p["icon"] ?: v, "'icon'", ctx)
        n.dyn[Dyn.COLOR] = colorValue(p["color"], "'color'", ctx)
        n.iconSize = number(p["size"], "'size'", ctx, 0.0, 0.0, "0 or more")
        n.fit = SceneNode.FIT_CONTAIN
        radius(n, p["radius"], ctx)
        placeholder(n, p["placeholder"], ctx)
    }

    private fun image(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val v = ctx.src.need(p.base, "src", what)
        if (v != null) n.dyn[Dyn.PICTURE] = pictureValue(p["src"] ?: v, "'src'", ctx)
        n.dyn[Dyn.COLOR] = colorValue(p["color"], "'color'", ctx)
        val fit = ctx.src.choice(p["fit"], "'fit'", FITS, 0)
        if (fit >= 0) n.fit = fit
        radius(n, p["radius"], ctx)
        placeholder(n, p["placeholder"], ctx)
    }

    private fun placeholder(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val value = pictureValue(v, "'placeholder'", ctx) ?: return
        if (value.kind == Value.PICTURE) n.placeholder = value.ref else ctx.src.error("value.fixed", "'placeholder' must be a file of the theme", v)
    }

    /** The path of an icon or image of the package, or one binding that gives a path or a picture. */
    private fun pictureValue(v: JsonValue?, what: String, ctx: Ctx): Value? {
        if (v == null) return null
        val src = ctx.src
        if (v !is JsonString) {
            src.wrongKind(v, what, "the path of a picture")
            return null
        }
        if (!v.value.contains("{{")) return asset(v.value, src, v.offset)
        val template = parseTemplate(v, ctx) ?: return null
        val single = template.single
        if (single == null) {
            src.error("value.type", "$what must be one path or exactly one binding", v)
            return null
        }
        val param = handed(single, ctx, ParamDef.ICON)
        if (param != null) {
            val arg = ctx.args[param.name] ?: return null
            return pictureValue(arg.json, what, arg.ctx)
        }
        val expr = finish(single, v, ctx, ExprChecker.ANY, what) ?: return null
        if (expr is TextLit) return asset(expr.value, src, v.offset)
        return if (pictureTexts(expr, v, src)) Value.expr(expr) else null
    }

    private fun asset(path: String, src: Src, offset: Int): Value? {
        theme.iconMap[path]?.let { return Value.picture(it) }
        theme.imageIndex[path]?.let { return Value.picture(it) }
        if ("file.$path" !in theme.faultyTokens) src.errorAt("asset.unknown", "The theme has no picture '$path'", offset)
        return null
    }

    private fun pictureTexts(e: Expr, at: JsonValue, src: Src): Boolean = when (e) {
        is TextLit -> asset(e.value, src, at.offset + 1 + e.offset) != null
        is Conditional -> pictureTexts(e.then, at, src) and pictureTexts(e.otherwise, at, src)
        is Binary -> if (e.op == Op.COALESCE) pictureTexts(e.left, at, src) and pictureTexts(e.right, at, src) else true
        else -> true
    }

    /** The parameter that a value hands through as it is, as in `"{{ props.colour }}"`, if it is one of [type]. */
    private fun handed(single: Expr?, ctx: Ctx, type: Int): ParamDef? {
        val component = ctx.component ?: return null
        if (single !is PathRef || single.segments.size != 2 || single.segments[0] != "props") return null
        return component.params[single.segments[1]]?.takeIf { it.type == type }
    }

    private fun gauge(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val v = ctx.src.need(p.base, "value", what)
        if (v != null) n.dyn[Dyn.VALUE] = numberValue(p["value"], "'value'", ctx, 0.0, 1.0, "from 0 to 1")
        n.dyn[Dyn.TRACK] = colorValue(p["track"], "'track'", ctx)
        n.dyn[Dyn.FILL] = colorValue(p["fill"], "'fill'", ctx)
        n.thickness = number(p["thickness"], "'thickness'", ctx, 8.0, 0.0, "0 or more")
        cap(n, p["cap"], ctx)
        angles(n, p, ctx, "startAngle", "endAngle", -135.0, 135.0)
    }

    private fun angles(n: SceneNode, p: Props, ctx: Ctx, start: String, end: String, defaultStart: Double, defaultEnd: Double) {
        n.startAngle = number(p[start], "'$start'", ctx, defaultStart, -720.0, "an angle in degrees, from -720 to 720")
        n.endAngle = number(p[end], "'$end'", ctx, defaultEnd, -720.0, "an angle in degrees, from -720 to 720")
        val sweep = n.endAngle - n.startAngle
        if (!(sweep > 0.0) || sweep > 360.0) {
            ctx.src.error("value.range", "'$end' must be larger than '$start', by at most 360 degrees", p[end] ?: p[start] ?: p.base)
            n.endAngle = n.startAngle + 360.0
        }
    }

    // ---------------------------------------------------------------- text

    private fun text(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        val textValue = src.need(p.base, "text", what)
        if (textValue != null) {
            val template = template(p["text"] ?: textValue, "'text'", ctx, true)
            if (template != null) n.dyn[Dyn.TEXT] = Value.template(template)
        }
        n.dyn[Dyn.COLOR] = colorValue(p["color"], "'color'", ctx)
        val align = src.choice(p["align"], "'align'", TEXT_ALIGNS, 0)
        if (align >= 0) n.textAlign = align
        val maxLines = number(p["maxLines"], "'maxLines'", ctx, 1.0, 0.0, "a whole number, 0 for no limit")
        if (maxLines > 1000.0 || maxLines != floor(maxLines)) {
            src.error("value.range", "'maxLines' must be a whole number from 0 to 1000; 0 means no limit", p["maxLines"])
        } else {
            n.maxLines = maxLines.toInt()
        }
        val overflow = src.choice(p["overflow"], "'overflow'", OVERFLOWS, 0)
        if (overflow >= 0) n.ellipsis = overflow == 0
        src.text(p["fallback"], "'fallback'")?.let { n.fallback = strings?.get(it) ?: it }
        style(n, p, ctx, what)
    }

    /** A place to type into. What is typed goes into a state variable; the platform brings the keyboard. */
    private fun input(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        val v = src.need(p.base, "value", what)
        val name = src.text(p["value"] ?: v, "'value'")
        if (name != null) {
            val index = if (name.startsWith("state.")) theme.stateIndex(name.substring(6)) else -1
            if (index < 0 || !theme.states[index].free) {
                src.error("input.state", "'value' must name a state variable of the type 'text', as in 'state.search', but is '$name'", p["value"])
            } else {
                n.stateIndex = index
            }
        }
        n.fallback = src.text(p["placeholder"], "'placeholder'")?.let { strings?.get(it) ?: it } ?: ""
        n.dyn[Dyn.COLOR] = colorValue(p["color"], "'color'", ctx)
        n.dyn[Dyn.TRACK] = colorValue(p["placeholderColor"], "'placeholderColor'", ctx)
        val align = src.choice(p["align"], "'align'", TEXT_ALIGNS, 0)
        if (align >= 0) n.textAlign = align
        style(n, p, ctx, what)
    }

    private fun style(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        var styleValue = p["style"] ?: src.need(p.base, "style", what) ?: return
        if (styleValue is JsonString && styleValue.value.contains("{{")) {
            // The name of a style may come from a parameter, but not from data: it decides sizes.
            val t = template(styleValue, "'style'", ctx, false) ?: return
            val fixed = t.constant
            if (fixed == null) {
                val single = t.single
                if (single == null || !isMissing(single)) src.error("value.fixed", "'style' must be fixed; it can use a parameter but no data", styleValue)
                return
            }
            styleValue = JsonString(styleValue.offset, fixed)
        }
        val def = (if (styleValue is JsonString) {
            val name = tokenName(styleValue, "type", ctx) ?: return
            val found = theme.styles[name]
            if (found == null && "type.$name" !in theme.faultyTokens) {
                src.error("token.unknown", "The theme has no text style '\$type.$name'", styleValue)
            }
            found
        } else {
            ThemeReader.readStyle(src, styleValue, "'style'")
        }) ?: return
        val font = theme.fontIndex(def.family, def.weight)
        if (font < 0) {
            if ("font.${def.family}.${def.weight}" !in theme.faultyTokens) {
                src.error("style.noFont", "The theme lists no font '${def.family}' with the weight ${def.weight}", styleValue)
            }
            return
        }
        n.fontIndex = font
        n.style = TextStyle(theme.fonts[font].file, def.size, def.lineHeight, def.tracking, def.tabularDigits, def.case)
        n.block = TextBlock()
    }

    private fun shape(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        val shapeValue = p["shape"]
        val name = src.text(shapeValue, "'shape'")
        if (name != null) {
            val shape = SHAPES.indexOf(name)
            if (shape >= 0) {
                n.shape = shape
            } else {
                src.error("value.choice", "'shape' must be one of ${SHAPES.joinToString(", ")}, but is '$name'", shapeValue)
            }
        }
        n.dyn[Dyn.FILL] = fillValue(p["fill"], ctx)
        stroke(n, p["stroke"], ctx)
        radius(n, p["radius"], ctx)
        shadow(n, p["shadow"], ctx)
        if ((n.shape == SceneNode.SHAPE_LINE || n.shape == SceneNode.SHAPE_ARC) && p["stroke"] == null) {
            src.error("property.missing", "$what is drawn as a line and needs a 'stroke'", p.base)
        }
        if (n.shape == SceneNode.SHAPE_ARC) angles(n, p, ctx, "start", "end", 0.0, 360.0)
        if (n.shape == SceneNode.SHAPE_PATH) path(n, p, ctx, what)
    }

    private fun path(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        val v = p["path"] ?: src.need(p.base, "path", what) ?: return
        val text = src.text(v, "'path'") ?: return
        pair(p["pathSize"], "'pathSize'", ctx, 0.0, "larger than 0") { w, h ->
            n.pathWidth = w
            n.pathHeight = h
        }
        val known = theme.pathByText[text]
        if (known != null) {
            n.path = known
            return
        }
        val b = PathBuilder()
        try {
            PathParser(text, b).parse()
        } catch (e: PathError) {
            src.errorAt("path.invalid", e.problem, v.offset + 1 + e.offset)
            return
        }
        n.path = theme.addPath(b.build())
        theme.pathByText[text] = n.path
    }

    private fun progress(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val valueValue = ctx.src.need(p.base, "value", what)
        if (valueValue != null) n.dyn[Dyn.VALUE] = numberValue(p["value"], "'value'", ctx, 0.0, 1.0, "from 0 to 1")
        n.dyn[Dyn.TRACK] = colorValue(p["track"], "'track'", ctx)
        n.dyn[Dyn.FILL] = colorValue(p["fill"], "'fill'", ctx)
        radius(n, p["radius"], ctx)
        val direction = ctx.src.choice(p["direction"], "'direction'", DIRECTIONS, 0)
        if (direction >= 0) n.direction = direction
    }

    /** How one page follows another: `{ "kind": "slide", "motion": "$motion.enter" }`. */
    private fun pageTransition(v: JsonValue?, ctx: Ctx): Enter? {
        val src = ctx.src
        val o = src.obj(v, "'transition'") ?: return null
        src.unknown(o, TRANSITION_KEYS, "'transition'")
        val kind = src.choice(src.need(o, "kind", "'transition'"), "'kind'", PAGE_TRANSITIONS, 0)
        if (kind <= 0) return null
        val motion = motion(src.need(o, "motion", "'transition'"), "'motion'", ctx) ?: return null
        val distance = number(o["distance"], "'distance'", ctx, if (kind == 2) 80.0 else 24.0, 0.0, "0 or more")
        return Enter(0.0, 1.0, if (kind == 2) distance else 0.0, if (kind == 3) distance else 0.0, motion, 0.0)
    }

    private fun pageHost(n: SceneNode, p: Props, ctx: Ctx, depth: Int, o: JsonObject) {
        if (!ctx.inShell || ctx.component != null) {
            ctx.src.error("pageHost.place", "A 'pageHost' belongs in the shell, not in a page or a component", o)
            return
        }
        if (pageHostSeen) {
            ctx.src.error("pageHost.place", "The shell has more than one 'pageHost'", o)
            return
        }
        pageHostSeen = true
        n.enter = pageTransition(p["transition"], ctx)
        val doc = pageDoc ?: return
        adopt(n, pageRoot(doc, depth + 1))
    }

    // ---------------------------------------------------------------- components

    private fun use(n: SceneNode, p: Props, ctx: Ctx, depth: Int, what: String) {
        val src = ctx.src
        val nameValue = src.need(p.base, "component", what)
        val name = src.text(p["component"] ?: nameValue, "'component'") ?: return
        val component = theme.component(name)
        if (component == null) {
            src.error("use.unknownComponent", "The theme has no component '$name' (a file 'components/$name.json')", p["component"])
            return
        }
        if (name in expanding) {
            src.error("use.cycle", "The component '$name' contains itself", p["component"])
            return
        }
        val args = HashMap<String, Arg>()
        val given = src.obj(p["props"], "'props'")
        if (given != null) {
            for (i in 0 until given.size) {
                val key = given.nameAt(i)
                val param = component.params[key]
                if (param == null) {
                    src.warningAt("use.unknownProp", "The component '$name' has no parameter '$key'; it is ignored", given.keyOffsetAt(i))
                    continue
                }
                val arg = Arg(given.valueAt(i), ctx, param)
                args[key] = arg
                checkArg(arg)
            }
        }
        var complete = true
        for (param in component.params.values) {
            if (args.containsKey(param.name)) continue
            val default = param.default
            if (default != null) {
                // A default is written in the component's own file and cannot use parameters itself.
                val arg = Arg(default, Ctx(Src(component.document.file, d), "", null, NO_ARGS, false), param)
                args[param.name] = arg
                checkArg(arg)
            } else if (!param.optional) {
                src.error("use.missingProp", "The component '$name' needs the parameter '${param.name}'", p["props"] ?: p.base)
                complete = false
            }
        }
        val root = component.root
        if (!complete || root == null) return
        expanding.add(name)
        adopt(n, node(root, Ctx(Src(component.document.file, d), n.id + "/", component, args, false), depth + 1))
        expanding.removeAt(expanding.size - 1)
    }

    /** Reads a parameter value once at the place it is written, so that a fault in it is reported even if unused. */
    private fun checkArg(arg: Arg) {
        when (arg.param.type) {
            ParamDef.TEXT -> argTemplate(arg)
            ParamDef.COLOR -> colorValue(arg.json, "The parameter '${arg.param.name}'", arg.ctx)
            ParamDef.ICON -> pictureValue(arg.json, "The parameter '${arg.param.name}'", arg.ctx)
            ParamDef.ACTION -> actions(arg.json, arg.ctx)
            ParamDef.CHOICE -> {
                val chosen = argTemplate(arg)?.constant
                if (chosen != null && chosen !in arg.param.values) {
                    arg.ctx.src.error("value.choice", "The parameter '${arg.param.name}' must be one of ${arg.param.values.joinToString(", ")}, but is '$chosen'", arg.json)
                }
            }

            else -> argExpr(arg)
        }
    }

    /** The text of a text parameter, with the parameters of the place it was written in already filled in. */
    private fun argTemplate(arg: Arg): Template? {
        if (arg.templateDone) return arg.template
        arg.templateDone = true
        arg.template = template(arg.json, "The parameter '${arg.param.name}'", arg.ctx, arg.param.type == ParamDef.TEXT)
        return arg.template
    }

    /** A parameter as an expression, for the places where `props.x` stands inside a larger expression. */
    private fun argExpr(arg: Arg): Expr? {
        if (arg.exprDone) return arg.expr
        arg.exprDone = true
        val src = arg.ctx.src
        val json = arg.json
        val what = "The parameter '${arg.param.name}'"
        arg.expr = when (arg.param.type) {
            ParamDef.TEXT, ParamDef.CHOICE, ParamDef.ICON -> {
                val t = argTemplate(arg)
                when {
                    t == null -> null
                    t.constant != null -> TextLit(0, t.constant)
                    t.single != null -> t.single
                    else -> null
                }
            }

            ParamDef.NUMBER -> when {
                json is JsonNumber -> NumberLit(0, json.value)
                json is JsonString && json.value.startsWith("$") -> tokenNumber(json, arg.ctx).let { if (it.isNaN()) null else NumberLit(0, it) }
                json is JsonString -> binding(json, what, arg.ctx, Kind.NUMBER)
                else -> {
                    src.wrongKind(json, what, "a number")
                    null
                }
            }

            ParamDef.EXPRESSION -> bare(json, what, arg.ctx, ExprChecker.ANY)
            ParamDef.CONDITION -> if (json is JsonBoolean) BoolLit(0, json.value) else bare(json, what, arg.ctx, Kind.BOOL)
            else -> null
        }
        return arg.expr
    }

    // ---------------------------------------------------------------- values

    /** A number that is fixed when the theme is loaded: written out, or a number token. */
    private fun number(v: JsonValue?, what: String, ctx: Ctx, default: Double, min: Double, range: String): Double {
        if (v == null) return default
        val x = when (v) {
            is JsonNumber -> v.value
            is JsonString -> if (v.value.startsWith("$")) {
                tokenNumber(v, ctx)
            } else if (v.value.contains("{{")) {
                fixedNumber(v, what, ctx)
            } else {
                ctx.src.wrongKind(v, what, "a number")
                Double.NaN
            }

            else -> {
                ctx.src.wrongKind(v, what, "a number")
                Double.NaN
            }
        }
        if (x.isNaN()) return default
        if (x < min || x > LIMIT) {
            ctx.src.error("value.range", "$what must be $range", v)
            return default
        }
        return x
    }

    /**
     * A binding in a place that has to be fixed when the scene is built: it may use parameters, but no data.
     * NaN after reporting, or if the parameter was left out.
     */
    private fun fixedNumber(v: JsonString, what: String, ctx: Ctx): Double {
        val e = binding(v, what, ctx, Kind.NUMBER) ?: return Double.NaN
        if (isMissing(e)) return Double.NaN
        val value = constantOf(e)
        if (value.isNaN()) ctx.src.error("value.fixed", "$what must be fixed; it can use a parameter but no data", v)
        return value
    }

    private fun isMissing(e: Expr): Boolean = when (e) {
        is PathRef -> e.slot == SLOT_MISSING
        is Unary -> isMissing(e.operand)
        is Binary -> isMissing(e.left) || isMissing(e.right)
        else -> false
    }

    private fun constantOf(e: Expr): Double = when (e) {
        is NumberLit -> e.value
        is Unary -> if (e.op == Op.NEGATE) -constantOf(e.operand) else Double.NaN
        is Binary -> {
            val a = constantOf(e.left)
            val b = constantOf(e.right)
            when (e.op) {
                Op.ADD -> a + b
                Op.SUBTRACT -> a - b
                Op.MULTIPLY -> a * b
                Op.DIVIDE -> if (b == 0.0) Double.NaN else a / b
                else -> Double.NaN
            }
        }

        else -> Double.NaN
    }

    /** The name in `$group.name`, after checking that it is a token of [group]. */
    private fun tokenName(v: JsonString, group: String, ctx: Ctx): String? {
        val s = v.value
        val dot = s.indexOf('.')
        if (!s.startsWith("$") || dot < 2 || dot == s.length - 1 || s.indexOf('.', dot + 1) >= 0) {
            ctx.src.error("token.syntax", "'$s' is not a token; a token is written '\$group.name'", v)
            return null
        }
        val actual = s.substring(1, dot)
        if (actual != group) {
            ctx.src.error("token.kind", "'$s' is a '$actual' token, but a '$group' token is needed here", v)
            return null
        }
        return s.substring(dot + 1)
    }

    private fun tokenNumber(v: JsonString, ctx: Ctx): Double {
        val s = v.value
        val dot = s.indexOf('.')
        if (dot < 2 || dot == s.length - 1 || s.indexOf('.', dot + 1) >= 0) {
            ctx.src.error("token.syntax", "'$s' is not a token; a token is written '\$group.name'", v)
            return Double.NaN
        }
        val group = s.substring(1, dot)
        if (group != "size" && group != "space" && group != "radius" && group != "stroke") {
            ctx.src.error("token.kind", "'$s' is not a number; number tokens are in the groups size, space, radius and stroke", v)
            return Double.NaN
        }
        val value = tokens.number(s.substring(1))
        if (value.isNaN() && s.substring(1) !in theme.faultyTokens) ctx.src.error("token.unknown", "The theme has no token '$s'", v)
        return value
    }

    /** A colour: `#RRGGBB`, a colour token, or one binding. */
    private fun colorValue(v: JsonValue?, what: String, ctx: Ctx): Value? {
        if (v == null) return null
        val src = ctx.src
        if (v !is JsonString) {
            src.wrongKind(v, what, "a colour")
            return null
        }
        val s = v.value
        if (s.startsWith("#")) {
            if (Colors.isValid(s)) return Value.color(Colors.parse(s))
            src.error("color.invalid", "'$s' is not a colour; write '#RRGGBB' or '#RRGGBBAA'", v)
            return null
        }
        if (s.startsWith("$")) {
            val name = tokenName(v, "color", ctx) ?: return null
            val index = theme.colorTokens.indexOf(name)
            if (index >= 0) return Value.token(index)
            src.error("token.unknown", "The theme has no colour '$s'", v)
            return null
        }
        if (s.contains("{{")) {
            val t = parseTemplate(v, ctx) ?: return null
            val single = t.single
            if (single == null) {
                src.error("value.type", "$what must be one colour or exactly one binding", v)
                return null
            }
            // "{{ props.colour }}" hands the caller's colour through as it is, token or not.
            val param = handed(single, ctx, ParamDef.COLOR)
            if (param != null) {
                val arg = ctx.args[param.name] ?: return null
                return colorValue(arg.json, what, arg.ctx)
            }
            val expr = finish(single, v, ctx, Kind.TEXT, what) ?: return null
            return if (colorTexts(expr, v, src)) Value.expr(expr) else null
        }
        src.error("color.invalid", "'$s' is not a colour; write '#RRGGBB', a token such as '\$color.ink', or a binding", v)
        return null
    }

    /** Checks the texts a colour expression can result in, such as both answers of `pressed ? '#FFFFFF' : '$color.ink'`. */
    private fun colorTexts(e: Expr, at: JsonValue, src: Src): Boolean = when (e) {
        is TextLit -> {
            val ok = if (e.value.startsWith("\$color.")) theme.colorIndexByName.containsKey(e.value.substring(7)) else Colors.isValid(e.value)
            if (!ok) src.errorAt("color.invalid", "'${e.value}' is neither a colour nor a colour token of this theme", at.offset + 1 + e.offset)
            ok
        }

        is Conditional -> colorTexts(e.then, at, src) and colorTexts(e.otherwise, at, src)
        is Binary -> if (e.op == Op.COALESCE) colorTexts(e.left, at, src) and colorTexts(e.right, at, src) else true
        else -> true
    }

    /** A number that may follow data: written out, a number token, or one binding. */
    private fun numberValue(v: JsonValue?, what: String, ctx: Ctx, min: Double, max: Double, range: String): Value? {
        if (v == null) return null
        val src = ctx.src
        if (v is JsonString && v.value.contains("{{")) {
            val expr = binding(v, what, ctx, Kind.NUMBER) ?: return null
            return Value.expr(expr)
        }
        val x = when (v) {
            is JsonNumber -> v.value
            is JsonString -> if (v.value.startsWith("$")) tokenNumber(v, ctx) else {
                src.wrongKind(v, what, "a number")
                Double.NaN
            }

            else -> {
                src.wrongKind(v, what, "a number")
                Double.NaN
            }
        }
        if (x.isNaN()) return null
        if (x < min || x > max) {
            src.error("value.range", "$what must be $range", v)
            return null
        }
        return Value.number(x)
    }

    /** A text that is exactly one `{{ binding }}`, as an expression. */
    private fun binding(v: JsonString, what: String, ctx: Ctx, wanted: Int): Expr? {
        val t = parseTemplate(v, ctx) ?: return null
        val single = t.single
        if (single == null) {
            ctx.src.error("value.type", "$what must be a value or exactly one binding", v)
            return null
        }
        return finish(single, v, ctx, wanted, what)
    }

    /** An expression written without braces: a condition, or an expression parameter. */
    private fun bare(v: JsonValue, what: String, ctx: Ctx, wanted: Int): Expr? {
        val s = ctx.src.text(v, what) ?: return null
        if (s.length > MAX_TEXT) {
            ctx.src.error("limit.text", "$what has more than $MAX_TEXT characters", v)
            return null
        }
        return try {
            finish(ExprParser.parse(s), v, ctx, wanted, what)
        } catch (e: ExprSyntaxError) {
            ctx.src.errorAt(e.code, e.problem, v.offset + 1 + e.offset)
            null
        }
    }

    private fun condition(v: JsonValue, what: String, ctx: Ctx): Expr? = bare(v, what, ctx, Kind.BOOL)

    private fun parseTemplate(v: JsonString, ctx: Ctx): Template? {
        if (v.value.length > MAX_TEXT) {
            ctx.src.error("limit.text", "A text cannot have more than $MAX_TEXT characters", v)
            return null
        }
        return try {
            Template.parse(v.value)
        } catch (e: ExprSyntaxError) {
            ctx.src.errorAt(e.code, e.problem, v.offset + 1 + e.offset)
            null
        }
    }

    /**
     * A text with bindings, with the parameters of the surrounding component filled in. If it is shown to people
     * ([onScreen]), the translation for the launcher's language takes its place.
     */
    private fun template(v: JsonValue, what: String, ctx: Ctx, onScreen: Boolean): Template? {
        if (v !is JsonString) {
            ctx.src.wrongKind(v, what, "a text")
            return null
        }
        val parsed = (if (onScreen) translated(v.value) else null) ?: parseTemplate(v, ctx) ?: return null
        if (!parsed.hasBindings) return parsed
        val b = Template.Builder()
        var ok = true
        for (k in 0 until parsed.partCount) {
            val e = parsed.exprAt(k)
            if (e == null) {
                b.literal(parsed.literalAt(k))
                continue
            }
            val component = ctx.component
            if (e is PathRef && e.segments.size == 2 && e.segments[0] == "props" && component != null) {
                val param = component.params[e.segments[1]]
                val arg = ctx.args[e.segments[1]]
                if (param != null && param.type == ParamDef.TEXT && arg != null) {
                    // A text given to a text: its pieces are put in place, bindings and all.
                    val inner = argTemplate(arg)
                    if (inner != null) {
                        b.append(inner)
                        continue
                    }
                }
            }
            val done = finish(e, v, ctx, ExprChecker.ANY, what)
            if (done == null) {
                ok = false
            } else if (done is TextLit) {
                b.literal((if (onScreen) strings?.get(done.value) else null) ?: done.value)
            } else {
                b.expr(if (onScreen && strings != null) translateResults(done) else done)
            }
        }
        if (!ok) return null
        val done = b.build()
        if (done.partCount > MAX_TEXT_PARTS) {
            ctx.src.error("limit.text", "$what has more than $MAX_TEXT_PARTS parts once its parameters are filled in", v)
            return null
        }
        return done
    }

    private fun translated(text: String): Template? {
        val other = strings?.get(text) ?: return null
        return try {
            Template.parse(other)
        } catch (_: ExprSyntaxError) {
            d.warning("string.invalid", "The translation of '$text' cannot be read: $other", null)
            null
        }
    }

    /** Translates the texts an expression can result in, but not those it only compares with. */
    private fun translateResults(e: Expr): Expr = when (e) {
        is TextLit -> strings?.get(e.value)?.let { TextLit(e.offset, it) } ?: e
        is Conditional -> Conditional(e.offset, e.condition, translateResults(e.then), translateResults(e.otherwise))
        is Binary -> if (e.op == Op.COALESCE) Binary(e.offset, e.op, translateResults(e.left), translateResults(e.right)) else e
        else -> e
    }

    /** Fills in parameters, checks the kinds and connects every name to where its value will come from. */
    private fun finish(parsed: Expr, at: JsonValue, ctx: Ctx, wanted: Int, what: String): Expr? {
        if (totalReported) return null
        var ok = true
        val expr = places(fill(parsed, ctx, at) { ok = false })
        val src = ctx.src
        // Looked at before anything walks through the expression: parameters filled into parameters multiply.
        expressionTotal += expr.treeSize.toDouble()
        if (expressionTotal > MAX_EXPRESSION_TOTAL) {
            src.error("limit.expression", "The expressions of this page are too large altogether", at)
            totalReported = true
            return null
        }
        if (expr.treeSize > MAX_EXPRESSION) {
            src.error("limit.expression", "$what is too large once its parameters are filled in", at)
            return null
        }
        val base = at.offset + 1
        val checker = ExprChecker(
            { path -> kindOf(path) },
            { code, problem, offset ->
                src.errorAt(code, problem, base + offset)
                ok = false
            },
        )
        if (wanted == ExprChecker.ANY) checker.check(expr) else checker.require(expr, wanted, what)
        if (!connect(expr, ctx, at)) ok = false
        return if (ok) expr else null
    }

    /** Turns `app('home.shortcut.1')` into the data key the launcher writes the assigned app to. */
    private fun places(e: Expr): Expr = when (e) {
        is Unary -> Unary(e.offset, e.op, places(e.operand))
        is Binary -> Binary(e.offset, e.op, places(e.left), places(e.right))
        is Conditional -> Conditional(e.offset, places(e.condition), places(e.then), places(e.otherwise))
        is Field -> Field(e.offset, places(e.target), e.name)
        is Call -> {
            val arg = e.args.firstOrNull()
            when {
                e.function != Fn.APP -> Call(e.offset, e.function, e.args.map { places(it) }, e.formatStyle)
                arg is TextLit && arg.value.isNotEmpty() -> {
                    appSlots.add(arg.value)
                    PathRef(e.offset, listOf("slot", arg.value))
                }
                // A parameter nobody filled in: there is no place and so no app.
                arg is PathRef && arg.segments[0] == "props" -> arg
                else -> e
            }
        }

        else -> e
    }

    private fun kindOf(path: PathRef): Int = if (path.slot >= ITEM_BASE) ExprChecker.ANY else when (path.segments[0]) {
        "pressed", "disabled" -> if (path.segments.size == 1) Kind.BOOL else ExprChecker.ANY
        "state" -> if (path.segments.size == 2) theme.states.firstOrNull { it.name == path.segments[1] }?.kind ?: ExprChecker.ANY else ExprChecker.ANY
        else -> ExprChecker.ANY
    }

    /** Replaces every `props.x` by what the user of the component wrote for x. */
    private fun fill(e: Expr, ctx: Ctx, at: JsonValue, failed: () -> Unit): Expr {
        if (ctx.component == null) return e
        return when (e) {
            is PathRef -> if (e.segments[0] == "props") prop(e, ctx, at, failed) else e
            is Unary -> Unary(e.offset, e.op, fill(e.operand, ctx, at, failed))
            is Binary -> Binary(e.offset, e.op, fill(e.left, ctx, at, failed), fill(e.right, ctx, at, failed))
            is Conditional -> Conditional(e.offset, fill(e.condition, ctx, at, failed), fill(e.then, ctx, at, failed), fill(e.otherwise, ctx, at, failed))
            is Call -> Call(e.offset, e.function, e.args.map { fill(it, ctx, at, failed) }, e.formatStyle)
            is Field -> Field(e.offset, fill(e.target, ctx, at, failed), e.name)
            else -> e
        }
    }

    private fun prop(path: PathRef, ctx: Ctx, at: JsonValue, failed: () -> Unit): Expr {
        val component = ctx.component!!
        val base = at.offset + 1
        if (path.segments.size < 2) {
            ctx.src.errorAt("expr.props", "Write 'props.' followed by the name of a parameter", base + path.offset)
            failed()
            return path
        }
        val name = path.segments[1]
        val param = component.params[name]
        if (param == null) {
            ctx.src.errorAt("expr.props", "The component '${component.name}' has no parameter '$name'", base + path.offset)
            failed()
            return path
        }
        // A parameter nobody filled in stays as it is and has no value when the theme runs.
        val arg = ctx.args[name] ?: return path
        if (param.type == ParamDef.COLOR) {
            ctx.src.errorAt("expr.props", "'$name' is a colour and cannot be used inside an expression; write \"{{ props.$name }}\" as the whole value of a colour", base + path.offset)
            failed()
            return path
        }
        var e: Expr = argExpr(arg) ?: run {
            if (param.type == ParamDef.TEXT && arg.template != null) {
                ctx.src.errorAt("expr.props", "'$name' is a text with several parts here and cannot be used inside an expression", base + path.offset)
            }
            failed()
            return path
        }
        // A fault found in the filled-in expression is reported where the parameter is used.
        e = moved(e, path.offset)
        for (i in 2 until path.segments.size) e = Field(path.offset, e, path.segments[i])
        return e
    }

    /** A copy of [e] whose parts all say they stand at [offset]. */
    private fun moved(e: Expr, offset: Int): Expr = when (e) {
        is NumberLit -> NumberLit(offset, e.value)
        is TextLit -> TextLit(offset, e.value)
        is BoolLit -> BoolLit(offset, e.value)
        is PathRef -> PathRef(offset, e.segments).also { it.slot = e.slot }
        is Unary -> Unary(offset, e.op, moved(e.operand, offset))
        is Binary -> Binary(offset, e.op, moved(e.left, offset), moved(e.right, offset))
        is Conditional -> Conditional(offset, moved(e.condition, offset), moved(e.then, offset), moved(e.otherwise, offset))
        is Call -> Call(offset, e.function, e.args.map { moved(it, offset) }, e.formatStyle)
        is Field -> Field(offset, moved(e.target, offset), e.name)
    }

    /** Gives every name its source: a data key, a state variable or an interaction flag. */
    private fun connect(e: Expr, ctx: Ctx, at: JsonValue): Boolean = when (e) {
        is PathRef -> connectPath(e, ctx, at)
        is Unary -> connect(e.operand, ctx, at)
        is Binary -> connect(e.left, ctx, at) and connect(e.right, ctx, at)
        is Conditional -> connect(e.condition, ctx, at) and connect(e.then, ctx, at) and connect(e.otherwise, ctx, at)
        is Call -> {
            var ok = true
            for (arg in e.args) if (!connect(arg, ctx, at)) ok = false
            ok
        }

        is Field -> connect(e.target, ctx, at)
        else -> true
    }

    private fun connectPath(path: PathRef, ctx: Ctx, at: JsonValue): Boolean {
        // Handed in through a parameter and connected where it was written.
        if (path.slot != -1) return true
        val first = path.segments[0]
        val offset = at.offset + 1 + path.offset
        val item = ctx.items[first]
        if (item != null) {
            path.slot = ITEM_BASE + item
            return true
        }
        when {
            first == "props" -> {
                if (ctx.component == null) {
                    ctx.src.errorAt("expr.props", "'props' exists only inside a component", offset)
                    return false
                }
                path.slot = SLOT_MISSING
            }

            first == "pressed" && path.segments.size == 1 -> path.slot = SLOT_PRESSED
            first == "disabled" && path.segments.size == 1 -> path.slot = SLOT_DISABLED
            first == "state" -> {
                val index = if (path.segments.size == 2) theme.stateIndex(path.segments[1]) else -1
                if (index < 0) {
                    ctx.src.errorAt("state.unknown", "The theme has no state '${path.text}'", offset)
                    return false
                }
                path.slot = STATE_BASE + index
            }

            // Any other name is a data key. Whether a provider offers it is known only on the device.
            else -> {
                path.slot = data.slotOf(path.text)
                usedKeys.add(path.text)
            }
        }
        return true
    }

    // ---------------------------------------------------------------- rules and actions

    private fun rules(n: SceneNode, v: JsonValue?, ctx: Ctx) {
        val list = ctx.src.list(v, "'rules'") ?: return
        val result = ArrayList<Rule>()
        for (item in list.items) {
            val o = ctx.src.obj(item, "A rule") ?: continue
            ctx.src.unknown(o, RULE_KEYS, "A rule")
            val ifValue = ctx.src.need(o, "if", "A rule")
            val condition = if (ifValue != null) condition(ifValue, "The 'if' of a rule", ctx) else null
            val set = ctx.src.obj(ctx.src.need(o, "set", "A rule"), "'set'")
            val props = ArrayList<Int>()
            val values = ArrayList<Value>()
            if (set != null) {
                for (i in 0 until set.size) {
                    val key = set.nameAt(i)
                    val value = set.valueAt(i)
                    val prop = if (n.type != SceneNode.IMAGE) RULE_PROPS.indexOf(key) else if (key == "src") Dyn.PICTURE else if (key == "icon") -1 else RULE_PROPS.indexOf(key)
                    if (prop < 0 || !applies(prop, n.type)) {
                        ctx.src.errorAt(
                            "rule.property",
                            "A rule cannot set '$key' on a ${SceneNode.TYPE_NAMES[n.type]} node. Rules change colours, opacity, transforms, a text, a picture and a level, never a box",
                            set.keyOffsetAt(i),
                        )
                        continue
                    }
                    if (prop == Dyn.MOVE_X) {
                        translate(value, ctx) { x, y ->
                            if (x != null && y != null) {
                                props.add(Dyn.MOVE_X)
                                values.add(x)
                                props.add(Dyn.MOVE_Y)
                                values.add(y)
                            }
                        }
                        continue
                    }
                    val parsed = when (prop) {
                        Dyn.ROTATE -> numberValue(value, "'rotate'", ctx, -LIMIT, LIMIT, "an angle in degrees")
                        Dyn.SCALE -> numberValue(value, "'scale'", ctx, 0.0, 100.0, "from 0 to 100")
                        Dyn.PICTURE -> pictureValue(value, "'$key'", ctx)
                        Dyn.FILL -> if (n.type == SceneNode.PROGRESS || n.type == SceneNode.GAUGE) colorValue(value, "'fill'", ctx) else fillValue(value, ctx)
                        Dyn.OPACITY -> numberValue(value, "'opacity'", ctx, 0.0, 1.0, "from 0 to 1")
                        Dyn.VALUE -> numberValue(value, "'value'", ctx, 0.0, 1.0, "from 0 to 1")
                        Dyn.TEXT -> template(value, "'text'", ctx, true)?.let { Value.template(it) }
                        Dyn.STROKE -> {
                            val so = ctx.src.obj(value, "'stroke'")
                            if (so == null) null else colorValue(ctx.src.need(so, "color", "'stroke'"), "The stroke's 'color'", ctx)
                        }

                        else -> colorValue(value, "'$key'", ctx)
                    }
                    if (parsed != null) {
                        props.add(prop)
                        values.add(parsed)
                    }
                }
            }
            if (condition != null && props.isNotEmpty()) result.add(Rule(condition, props.toIntArray(), values.toTypedArray()))
        }
        if (result.isNotEmpty()) n.rules = result.toTypedArray()
    }

    private fun applies(prop: Int, type: Int): Boolean = when (prop) {
        Dyn.OPACITY, Dyn.ROTATE, Dyn.SCALE, Dyn.MOVE_X, Dyn.MOVE_Y -> true
        Dyn.FILL -> type == SceneNode.SHAPE || type == SceneNode.PROGRESS || type == SceneNode.GAUGE || isContainer(type)
        Dyn.STROKE -> type == SceneNode.SHAPE || isContainer(type)
        Dyn.COLOR -> type == SceneNode.TEXT || type == SceneNode.ICON || type == SceneNode.IMAGE || type == SceneNode.INPUT
        Dyn.TEXT -> type == SceneNode.TEXT
        Dyn.PICTURE -> type == SceneNode.ICON || type == SceneNode.IMAGE
        else -> type == SceneNode.PROGRESS || type == SceneNode.GAUGE
    }

    private fun isContainer(type: Int): Boolean = type == SceneNode.FRAME || type == SceneNode.REPEAT || type == SceneNode.SCROLL

    /** One action, a list of them, or a parameter that holds either. */
    private fun actions(v: JsonValue?, ctx: Ctx): Array<ActionDef>? {
        if (v == null) return null
        val result = ArrayList<ActionDef>()
        actions(v, ctx, result)
        return if (result.isEmpty()) null else result.toTypedArray()
    }

    private fun actions(v: JsonValue, ctx: Ctx, out: ArrayList<ActionDef>) {
        when (v) {
            is JsonArray -> for (item in v.items) actions(item, ctx, out)
            is JsonObject -> action(v, ctx)?.let {
                out.add(it)
                usedActions.add(it)
            }

            is JsonString -> {
                val template = parseTemplate(v, ctx) ?: return
                val param = handed(template.single, ctx, ParamDef.ACTION)
                if (param == null) {
                    ctx.src.error("action.arguments", "An action is an object with 'do', or a parameter of the type 'action'", v)
                } else {
                    ctx.args[param.name]?.let { actions(it.json, it.ctx, out) }
                }
            }

            else -> ctx.src.wrongKind(v, "An action", "an object")
        }
    }

    private fun action(o: JsonObject, ctx: Ctx): ActionDef? {
        val src = ctx.src
        val doValue = src.need(o, "do", "An action")
        val name = src.text(doValue, "'do'") ?: return null
        val known = ACTIONS[name]
        if (known == null) {
            src.error("action.unknown", "There is no action '$name'", doValue)
            return null
        }
        val what = "The action '$name'"
        val args = HashMap<String, Any>()
        for (i in 0 until o.size) {
            val key = o.nameAt(i)
            if (key == "do") continue
            if (key !in known) {
                src.warningAt("property.unknown", "$what has no property '$key'; it is ignored", o.keyOffsetAt(i))
                continue
            }
            args[key] = argument(o.valueAt(i), "'$key'", ctx) ?: return null
        }
        val ok = when (name) {
            "nav.open" -> {
                val page = args["page"]
                named(o, args, "page", what, ctx) &&
                    (page !is String || theme.page(page) != null || fault(src, "page.unknown", "The theme has no page '$page'", o["page"]))
            }

            "state.set", "state.toggle" -> stateAction(name, o, args, ctx)
            "app.launch" -> args.size == 1 || fault(src, "action.arguments", "$what needs exactly one of 'slot', 'role' and 'package'", o)
            "media.seek" -> args.size == 1 || fault(src, "action.arguments", "$what needs either 'position' or 'by'", o)
            "theme.setOption" -> named(o, args, "option", what, ctx) && named(o, args, "choice", what, ctx) && optionAction(o, args, ctx)
            "theme.switch" -> args.size == 1 || fault(src, "action.arguments", "$what needs exactly one of 'theme', 'palette' and 'mode'", o)
            "command" -> named(o, args, "key", what, ctx)
            else -> true
        }
        return if (ok) ActionDef(name, args) else null
    }

    /** A parameter of an action: a fixed value, or a text with bindings that are read when the action happens. */
    private fun argument(v: JsonValue, what: String, ctx: Ctx): Any? = when (v) {
        is JsonNumber -> v.value
        is JsonBoolean -> v.value
        is JsonString -> template(v, what, ctx, false)?.let { it.constant ?: it }
        else -> {
            ctx.src.wrongKind(v, what, "a text, a number, true or false")
            null
        }
    }

    private fun fault(src: Src, code: String, message: String, at: JsonValue?): Boolean {
        src.error(code, message, at)
        return false
    }

    private fun named(o: JsonObject, args: Map<String, Any>, key: String, what: String, ctx: Ctx): Boolean {
        if (ctx.src.need(o, key, what) == null) return false
        val v = args[key]
        return v is String || v is Template || fault(ctx.src, "value.type", "'$key' must be a text", o[key])
    }

    private fun optionAction(o: JsonObject, args: Map<String, Any>, ctx: Ctx): Boolean {
        val id = args["option"] as? String ?: return true
        val option = theme.options.firstOrNull { it.id == id } ?: return fault(ctx.src, "option.unknown", "The theme has no option '$id'", o["option"])
        val choice = args["choice"] as? String ?: return true
        return option.choices.any { it.id == choice } || fault(ctx.src, "option.unknown", "The option '$id' has no choice '$choice'", o["choice"])
    }

    private fun stateAction(name: String, o: JsonObject, args: Map<String, Any>, ctx: Ctx): Boolean {
        val src = ctx.src
        val what = "The action '$name'"
        if (src.need(o, "name", what) == null) return false
        val stateName = args["name"] as? String ?: return fault(src, "value.fixed", "'name' must be the name of a state variable", o["name"])
        val state = theme.states.firstOrNull { it.name == stateName } ?: return fault(src, "state.unknown", "The theme has no state '$stateName'", o["name"])
        if (name == "state.toggle") {
            if (state.kind == Kind.BOOL) return true
            if (state.kind == Kind.NUMBER) return fault(src, "action.arguments", "A number cannot be toggled; use 'state.set'", o["name"])
            if (state.free) return fault(src, "action.arguments", "A text cannot be toggled; use 'state.set'", o["name"])
        }
        val value = args["value"] ?: return fault(src, "property.missing", "$what has no 'value'", o)
        // Whether a value that comes from data fits is seen when the action happens.
        if (value is Template) return true
        return when (state.kind) {
            Kind.TEXT -> when {
                value !is String -> fault(src, "value.type", "'value' must be a text", o["value"])
                state.free || value in state.values -> true
                else -> fault(src, "value.choice", "'$value' is not one of the values of the state '$stateName': ${state.values.joinToString(", ")}", o["value"])
            }

            Kind.BOOL -> value is Boolean || fault(src, "value.type", "'value' must be true or false", o["value"])
            else -> value is Double || fault(src, "value.type", "'value' must be a number", o["value"])
        }
    }

    /** Digits with an optional fraction and sign. NaN for anything else. Exact up to 15 digits. */
    private fun simpleNumber(s: String): Double {
        var i = 0
        var negative = false
        if (s.startsWith("-")) {
            negative = true
            i = 1
        }
        var mantissa = 0.0
        var divisor = 1.0
        var digits = 0
        var seenDot = false
        if (i == s.length) return Double.NaN
        while (i < s.length) {
            val c = s[i++]
            if (c == '.' && !seenDot && i < s.length && digits > 0) {
                seenDot = true
            } else if (c in '0'..'9') {
                mantissa = mantissa * 10.0 + (c - '0')
                if (seenDot) divisor *= 10.0
                if (++digits > 15) return Double.NaN
            } else {
                return Double.NaN
            }
        }
        val value = mantissa / divisor
        return if (negative) -value else value
    }

    companion object {
        const val MAX_NODES = 2000
        const val MAX_DEPTH = 32
        const val LIMIT = 1.0e6

        // Far above what a real theme needs. They bound the work a hostile one can cause.
        const val MAX_TEXT = 8192
        const val MAX_TEXT_PARTS = 256
        const val MAX_EXPRESSION = 1000
        const val MAX_EXPRESSION_TOTAL = 200_000.0

        const val SLOT_MISSING = -2
        const val SLOT_PRESSED = -3
        const val SLOT_DISABLED = -4
        const val STATE_BASE = 1 shl 24
        const val ITEM_BASE = 1 shl 25

        private val NO_ARGS = HashMap<String, Arg>()

        private val PAGE_KEYS = setOf("id", "name", "root")
        private val COMMON = setOf(
            "id", "name", "type", "box", "opacity", "visibleWhen", "rules", "on", "variants", "locked", "label",
            "rotate", "scale", "translate", "pivot", "transitions", "enter",
        )
        private val NOT_IN_VARIANT = setOf("id", "type", "variants", "children", "default", "component", "rules", "on")

        /** Part of the format, not built yet. Accepted with a warning, so that a theme written for later still loads. */
        private val LATER = setOf("exit")
        private val CONTAINER = setOf("layout", "padding", "fill", "stroke", "radius", "shadow", "clip")

        /** Indexed like [SceneNode.TYPE_NAMES]. */
        private val BY_TYPE = arrayOf(
            CONTAINER + "children",
            setOf("text", "style", "color", "align", "maxLines", "overflow", "fallback"),
            setOf("shape", "fill", "stroke", "radius", "shadow", "path", "pathSize", "start", "end"),
            setOf("value", "track", "fill", "radius", "direction"),
            setOf("component", "props"),
            setOf("default", "accepts"),
            setOf("transition"),
            setOf("icon", "color", "size", "radius", "placeholder"),
            setOf("src", "color", "fit", "radius", "placeholder"),
            setOf("value", "track", "fill", "startAngle", "endAngle", "thickness", "cap"),
            CONTAINER + setOf("source", "as", "where", "limit", "template"),
            CONTAINER + setOf("children", "direction"),
            setOf("value", "placeholder", "placeholderColor", "style", "color", "align"),
        )
        private val LATER_BY_TYPE = Array(SceneNode.TYPE_NAMES.size) { if (it == SceneNode.SCROLL) setOf("snap") else emptySet() }
        private val SHAPES = arrayOf("rect", "ellipse", "line", "arc", "path")

        private val BOX_KEYS = setOf(
            "left", "right", "top", "bottom", "centerX", "centerY", "width", "height",
            "minWidth", "maxWidth", "minHeight", "maxHeight", "aspect", "grow",
        )
        private val POSITION_KEYS = arrayOf("left", "right", "top", "bottom", "centerX", "centerY")
        private val LAYOUT_KEYS = setOf("type", "gap", "align", "justify", "columns", "columnGap", "rowGap")
        private val LAYOUTS = arrayOf("free", "row", "column", "grid")
        private val ALIGNS = arrayOf("start", "center", "end", "stretch", "baseline")
        private val JUSTIFIES = arrayOf("start", "center", "end", "between")
        private val TEXT_ALIGNS = arrayOf("start", "center", "end")
        private val OVERFLOWS = arrayOf("ellipsis", "clip")
        private val ON_KEYS = setOf("tap", "longPress")
        private val INPUT_ON_KEYS = ON_KEYS + "submit"
        private val RULE_KEYS = setOf("if", "set")

        private val SCROLL_DIRECTIONS = arrayOf("vertical", "horizontal")
        private val DIRECTIONS = arrayOf("right", "left", "up", "down")
        private val CAPS = arrayOf("butt", "round", "square")
        private val JOINS = arrayOf("miter", "round", "bevel")
        private val FITS = arrayOf("cover", "contain", "fill")
        private val GRADIENTS = arrayOf("linear", "radial")
        private val GRADIENT_KEYS = setOf("gradient", "from", "to", "center", "radius", "stops")
        private val STOP_KEYS = setOf("at", "color")
        private val ENTER_KEYS = setOf("from", "motion", "delay", "stagger")
        private val FROM_KEYS = setOf("opacity", "scale", "translate")
        private val TRANSITION_KEYS = setOf("kind", "motion", "distance")
        private val PAGE_TRANSITIONS = arrayOf("none", "fade", "slide", "rise")
        private const val MAX_STAGGER = 20

        /** Names that already mean something in an expression. */
        private val RESERVED_NAMES = setOf("state", "props", "pressed", "disabled", "true", "false", "slot")

        /** Indexed like [Dyn]. "translate" stands for both of its parts. */
        private val RULE_PROPS = arrayOf("fill", "stroke", "color", "track", "opacity", "value", "text", "rotate", "scale", "translate", "", "icon")

        /** The action catalogue (architecture 5.5) with the parameters each action knows. */
        private val ACTIONS: Map<String, Set<String>> = mapOf(
            "nav.open" to setOf("page"),
            "nav.back" to emptySet(),
            "nav.home" to emptySet(),
            "state.set" to setOf("name", "value"),
            "state.toggle" to setOf("name", "value"),
            "app.launch" to setOf("slot", "role", "package"),
            "apps.openDrawer" to emptySet(),
            "media.playPause" to emptySet(),
            "media.next" to emptySet(),
            "media.previous" to emptySet(),
            "media.seek" to setOf("position", "by"),
            "theme.setOption" to setOf("option", "choice"),
            "theme.switch" to setOf("theme", "palette", "mode"),
            "system.open" to setOf("target"),
            "edit.open" to setOf("slot", "app"),
            "command" to setOf("key", "value"),
        )
    }
}
