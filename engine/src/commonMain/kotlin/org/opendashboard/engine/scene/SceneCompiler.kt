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
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.theme.Colors
import org.opendashboard.engine.theme.ComponentDef
import org.opendashboard.engine.theme.Document
import org.opendashboard.engine.theme.ParamDef
import org.opendashboard.engine.theme.Src
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable
import kotlin.math.floor

/** Where a node is being read: its file, the component it belongs to, and that component's parameters. */
internal class Ctx(
    val src: Src,
    /** Put in front of every id, so that the nodes of two instances of a component stay apart. */
    val prefix: String,
    val component: ComponentDef?,
    val args: Map<String, Arg>,
    val inShell: Boolean,
)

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
) {
    /** Every node in the order it is painted: a node before its children, children in their written order. */
    val nodes = ArrayList<SceneNode>()

    /** Ids of the nodes written directly in the page's own file, with their place, for the check across pages. */
    val pageIds = HashMap<String, Int>()
    var pageSrc: Src? = null
        private set

    /** Every data key the compiled nodes read, in the order they were met. */
    val usedKeys = LinkedHashSet<String>()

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
            if (typeName in LATER_TYPES) {
                src.error("node.notImplemented", "The node type '$typeName' is not implemented in this version yet", typeValue)
            } else {
                src.error("node.type", "There is no node type '$typeName'", typeValue)
            }
            return null
        }
        val idValue = src.need(o, "id", "A $typeName node")
        val rawId = src.text(idValue, "'id'") ?: return null
        if (!Src.isId(rawId)) {
            src.error("id.invalid", "'$rawId' is not a valid id: use letters, digits, '.', '_' and '-', starting with a letter", idValue)
            return null
        }
        val id = ctx.prefix + rawId
        if (!ids.add(id)) {
            src.error("id.duplicate", "The id '$rawId' is used by more than one node", idValue)
            return null
        }
        if (ctx.component == null && !ctx.inShell && idValue != null) pageIds[rawId] = idValue.offset
        if (nodes.size >= MAX_NODES) {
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
        nodes.add(n)
        common(n, p, ctx, what)
        when (type) {
            SceneNode.FRAME -> frame(n, p, ctx, depth, what)
            SceneNode.TEXT -> text(n, p, ctx, what)
            SceneNode.SHAPE -> shape(n, p, ctx, what)
            SceneNode.PROGRESS -> progress(n, p, ctx, what)
            SceneNode.USE -> use(n, p, ctx, depth, what)
            SceneNode.SLOT -> {
                src.list(p["accepts"], "'accepts'")
                val content = p["default"]
                if (content != null) adopt(n, node(content, ctx, depth + 1))
            }

            SceneNode.PAGE_HOST -> pageHost(n, ctx, depth, o)
        }
        rules(n, p["rules"], ctx)
        return n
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
        src.text(p["name"], "'name'")
        src.text(p["label"], "'label'")
        src.bool(p["locked"], "'locked'", false)
        box(n, src.obj(p["box"], "'box'"), ctx)
        n.dyn[Dyn.OPACITY] = numberValue(p["opacity"], "'opacity'", ctx, 0.0, 1.0, "from 0 to 1")
        val condition = p["visibleWhen"]
        if (condition != null) n.visibleWhen = condition(condition, "'visibleWhen'", ctx)
        val on = src.obj(p["on"], "'on'")
        if (on != null) {
            src.unknown(on, ON_KEYS, "'on'")
            n.onTap = actions(on["tap"], ctx)
            n.onLongPress = actions(on["longPress"], ctx)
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

    private fun frame(n: SceneNode, p: Props, ctx: Ctx, depth: Int, what: String) {
        val src = ctx.src
        layout(n, p["layout"], ctx)
        padding(n, p["padding"], ctx)
        n.dyn[Dyn.FILL] = colorValue(p["fill"], "'fill'", ctx)
        stroke(n, p["stroke"], ctx)
        radius(n, p["radius"], ctx)
        n.clip = src.bool(p["clip"], "'clip'", false)
        val list = src.list(p["children"], "'children'") ?: return
        val children = ArrayList<SceneNode>()
        for (item in list.items) {
            val child = node(item, ctx, depth + 1) ?: continue
            child.parent = n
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
            } else if (key != "color" && key != "width") {
                ctx.src.warningAt("property.unknown", "'stroke' has no property '$key'; it is ignored", o.keyOffsetAt(i))
            }
        }
        n.dyn[Dyn.STROKE] = colorValue(ctx.src.need(o, "color", "'stroke'"), "The stroke's 'color'", ctx)
        n.strokeWidth = number(o["width"], "The stroke's 'width'", ctx, 1.0, 0.0, "0 or more")
    }

    private fun text(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val src = ctx.src
        val textValue = src.need(p.base, "text", what)
        if (textValue != null) {
            val template = template(p["text"] ?: textValue, "'text'", ctx)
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
        src.text(p["fallback"], "'fallback'")?.let { n.fallback = it }

        val styleValue = p["style"] ?: src.need(p.base, "style", what) ?: return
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
            } else if (name in LATER_SHAPES) {
                src.error("node.notImplemented", "The shape '$name' is not implemented in this version yet", shapeValue)
            } else {
                src.error("value.choice", "'shape' must be one of ${SHAPES.joinToString(", ")}, but is '$name'", shapeValue)
            }
        }
        n.dyn[Dyn.FILL] = colorValue(p["fill"], "'fill'", ctx)
        stroke(n, p["stroke"], ctx)
        radius(n, p["radius"], ctx)
        if (n.shape == SceneNode.SHAPE_LINE && n.dyn[Dyn.STROKE] == null && p["stroke"] == null) {
            src.error("property.missing", "$what is a line and needs a 'stroke'", p.base)
        }
    }

    private fun progress(n: SceneNode, p: Props, ctx: Ctx, what: String) {
        val valueValue = ctx.src.need(p.base, "value", what)
        if (valueValue != null) n.dyn[Dyn.VALUE] = numberValue(p["value"], "'value'", ctx, 0.0, 1.0, "from 0 to 1")
        n.dyn[Dyn.TRACK] = colorValue(p["track"], "'track'", ctx)
        n.dyn[Dyn.FILL] = colorValue(p["fill"], "'fill'", ctx)
        radius(n, p["radius"], ctx)
    }

    private fun pageHost(n: SceneNode, ctx: Ctx, depth: Int, o: JsonObject) {
        if (!ctx.inShell || ctx.component != null) {
            ctx.src.error("pageHost.place", "A 'pageHost' belongs in the shell, not in a page or a component", o)
            return
        }
        if (pageHostSeen) {
            ctx.src.error("pageHost.place", "The shell has more than one 'pageHost'", o)
            return
        }
        pageHostSeen = true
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
            else -> argExpr(arg)
        }
    }

    /** The text of a text parameter, with the parameters of the place it was written in already filled in. */
    private fun argTemplate(arg: Arg): Template? {
        if (arg.templateDone) return arg.template
        arg.templateDone = true
        arg.template = template(arg.json, "The parameter '${arg.param.name}'", arg.ctx)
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
            ParamDef.TEXT -> {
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
            val component = ctx.component
            if (single is PathRef && single.segments.size == 2 && single.segments[0] == "props" && component != null) {
                val param = component.params[single.segments[1]]
                if (param != null && param.type == ParamDef.COLOR) {
                    val arg = ctx.args[param.name] ?: return null
                    return colorValue(arg.json, what, arg.ctx)
                }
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

    /** A text with bindings, with the parameters of the surrounding component filled in. */
    private fun template(v: JsonValue, what: String, ctx: Ctx): Template? {
        if (v !is JsonString) {
            ctx.src.wrongKind(v, what, "a text")
            return null
        }
        val parsed = parseTemplate(v, ctx) ?: return null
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
            if (done == null) ok = false else b.expr(done)
        }
        if (!ok) return null
        val done = b.build()
        if (done.partCount > MAX_TEXT_PARTS) {
            ctx.src.error("limit.text", "$what has more than $MAX_TEXT_PARTS parts once its parameters are filled in", v)
            return null
        }
        return done
    }

    /** Fills in parameters, checks the kinds and connects every name to where its value will come from. */
    private fun finish(parsed: Expr, at: JsonValue, ctx: Ctx, wanted: Int, what: String): Expr? {
        if (totalReported) return null
        var ok = true
        val expr = fill(parsed, ctx, at) { ok = false }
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

    private fun kindOf(path: PathRef): Int = when (path.segments[0]) {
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
        val first = path.segments[0]
        val offset = at.offset + 1 + path.offset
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
                if (path.slot < 0) path.slot = data.slotOf(path.text)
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
                    val prop = RULE_PROPS.indexOf(key)
                    if (prop < 0 || !applies(prop, n.type)) {
                        ctx.src.errorAt(
                            "rule.property",
                            "A rule cannot set '$key' on a ${SceneNode.TYPE_NAMES[n.type]} node. Rules change colours, opacity, a text and a level, never a box",
                            set.keyOffsetAt(i),
                        )
                        continue
                    }
                    val parsed = when (prop) {
                        Dyn.OPACITY -> numberValue(value, "'opacity'", ctx, 0.0, 1.0, "from 0 to 1")
                        Dyn.VALUE -> numberValue(value, "'value'", ctx, 0.0, 1.0, "from 0 to 1")
                        Dyn.TEXT -> template(value, "'text'", ctx)?.let { Value.template(it) }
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
        Dyn.OPACITY -> true
        Dyn.FILL -> type == SceneNode.FRAME || type == SceneNode.SHAPE || type == SceneNode.PROGRESS
        Dyn.STROKE -> type == SceneNode.FRAME || type == SceneNode.SHAPE
        Dyn.COLOR, Dyn.TEXT -> type == SceneNode.TEXT
        else -> type == SceneNode.PROGRESS
    }

    private fun actions(v: JsonValue?, ctx: Ctx): Array<Action>? {
        val list = ctx.src.list(v, "The actions") ?: return null
        val result = ArrayList<Action>()
        for (item in list.items) {
            val o = ctx.src.obj(item, "An action") ?: continue
            val doValue = ctx.src.need(o, "do", "An action")
            val name = ctx.src.text(doValue, "'do'") ?: continue
            if (name !in ACTIONS) {
                ctx.src.error("action.unknown", "There is no action '$name'", doValue)
                continue
            }
            var ok = true
            when (name) {
                "nav.open" -> {
                    val page = ctx.src.text(ctx.src.need(o, "page", "The action 'nav.open'"), "'page'")
                    if (page == null) {
                        ok = false
                    } else if (theme.page(page) == null) {
                        ctx.src.error("page.unknown", "The theme has no page '$page'", o["page"])
                        ok = false
                    }
                }

                "state.set", "state.toggle" -> ok = stateAction(name, o, ctx)
            }
            if (ok) result.add(Action(name, o))
        }
        return if (result.isEmpty()) null else result.toTypedArray()
    }

    private fun stateAction(name: String, o: JsonObject, ctx: Ctx): Boolean {
        val src = ctx.src
        val what = "The action '$name'"
        val stateName = src.text(src.need(o, "name", what), "'name'") ?: return false
        val state = theme.states.firstOrNull { it.name == stateName }
        if (state == null) {
            src.error("state.unknown", "The theme has no state '$stateName'", o["name"])
            return false
        }
        val value = o["value"]
        if (name == "state.toggle" && state.kind == Kind.BOOL) return true
        if (name == "state.toggle" && state.kind == Kind.NUMBER) {
            src.error("action.arguments", "A number cannot be toggled; use 'state.set'", o["name"])
            return false
        }
        if (value == null) {
            src.error("property.missing", "$what has no 'value'", o)
            return false
        }
        return when (state.kind) {
            Kind.TEXT -> {
                val text = src.text(value, "'value'") ?: return false
                if (text !in state.values) {
                    src.error("value.choice", "'$text' is not one of the values of the state '$stateName': ${state.values.joinToString(", ")}", value)
                    false
                } else {
                    true
                }
            }

            Kind.BOOL -> if (value is JsonBoolean) true else {
                src.wrongKind(value, "'value'", "true or false")
                false
            }

            else -> !src.number(value, "'value'").isNaN()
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

        private val NO_ARGS = HashMap<String, Arg>()

        private val PAGE_KEYS = setOf("id", "name", "root")
        private val COMMON = setOf("id", "name", "type", "box", "opacity", "visibleWhen", "rules", "on", "variants", "locked", "label")
        private val NOT_IN_VARIANT = setOf("id", "type", "variants", "children", "default", "component", "rules", "on")

        /** Part of the format, not built yet. Accepted with a warning, so that a theme written for later still loads. */
        private val LATER = setOf("rotate", "scale", "translate", "pivot", "transitions", "enter", "exit")
        private val BY_TYPE = arrayOf(
            setOf("layout", "padding", "fill", "stroke", "radius", "clip", "children"),
            setOf("text", "style", "color", "align", "maxLines", "overflow", "fallback"),
            setOf("shape", "fill", "stroke", "radius"),
            setOf("value", "track", "fill", "radius"),
            setOf("component", "props"),
            setOf("default", "accepts"),
            setOf(),
        )
        private val LATER_BY_TYPE = arrayOf(
            setOf("shadow"),
            setOf(),
            setOf("path", "start", "end"),
            setOf("direction"),
            setOf(),
            setOf(),
            setOf("transition"),
        )
        private val LATER_TYPES = setOf("icon", "image", "gauge", "repeat", "scroll", "input")
        private val SHAPES = arrayOf("rect", "ellipse", "line")
        private val LATER_SHAPES = setOf("arc", "path")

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
        private val RULE_KEYS = setOf("if", "set")

        /** Indexed like [Dyn]. */
        private val RULE_PROPS = arrayOf("fill", "stroke", "color", "track", "opacity", "value", "text")

        /** The action catalogue (architecture 5.5). */
        private val ACTIONS = setOf(
            "nav.open", "nav.back", "nav.home", "state.set", "state.toggle", "app.launch", "apps.openDrawer",
            "media.playPause", "media.next", "media.previous", "media.seek", "theme.setOption", "theme.switch",
            "system.open", "edit.open", "command",
        )
    }
}
