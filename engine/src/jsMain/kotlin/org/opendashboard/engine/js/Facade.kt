@file:OptIn(ExperimentalJsExport::class)

package org.opendashboard.engine.js

import org.opendashboard.engine.data.DataCatalog
import org.opendashboard.engine.data.SampleData
import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Evaluator
import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.ExprChecker
import org.opendashboard.engine.expr.ExprParser
import org.opendashboard.engine.expr.ExprSyntaxError
import org.opendashboard.engine.expr.Fn
import org.opendashboard.engine.expr.FormatSettings
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.PathRef
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Scope
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.expr.Template
import org.opendashboard.engine.layout.FontError
import org.opendashboard.engine.layout.FontFile
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.pack.ThemePackage
import org.opendashboard.engine.scene.Action
import org.opendashboard.engine.scene.ActionHost
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Frame
import org.opendashboard.engine.scene.ImageValue
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import org.opendashboard.engine.scene.Ops
import org.opendashboard.engine.scene.Scene
import org.opendashboard.engine.scene.SceneNode
import org.opendashboard.engine.scene.ThemeUse
import org.opendashboard.engine.scene.ThemeValidator
import org.opendashboard.engine.scene.UiState
import org.opendashboard.engine.theme.ParamDef
import org.opendashboard.engine.theme.ScreenMatch
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable
import org.opendashboard.engine.vector.SvgReader

// What the Studio sees of the engine. Only simple types cross this border; everything behind it is the same code
// that runs in the launcher.

@JsExport
class Finding internal constructor(
    /** `error`, `warning` or `degradation`. */
    val severity: String,
    val code: String,
    val message: String,
    val file: String,
    val line: Int,
    val column: Int,
    val offset: Int,
)

private fun findings(d: Diagnostics): Array<Finding> =
    d.items.map { Finding(it.severity.name.lowercase(), it.code, it.message, it.file, it.line, it.column, it.offset) }.toTypedArray()

/** The files of a theme, by their path in the package. */
@JsExport
class PackageFiles {
    internal var files = ThemeFiles()

    /** Adds a file after looking at what it really is. Returns the reason if it does not belong in a theme, else null. */
    fun add(path: String, bytes: ByteArray): String? =
        if (!ThemeReader.isSafePath(path)) "'$path' is not a valid path inside a package" else ThemePackage.add(files, path, bytes)

    fun putText(path: String, text: String) = files.putText(path, text)

    fun text(path: String): String? = files.text(path)

    /** The content of a file of any kind. */
    fun bytes(path: String): ByteArray? = files.raw(path)

    fun remove(path: String) = files.remove(path)

    fun paths(): Array<String> = files.paths().toTypedArray()

    /** The bytes of an `.odtheme` file with these files. */
    fun pack(): ByteArray = ThemePackage.write(files)
}

@JsExport
class OpenResult internal constructor(val files: PackageFiles?, val findings: Array<Finding>)

@JsExport
fun openPackage(bytes: ByteArray): OpenResult {
    val d = Diagnostics()
    val files = ThemePackage.open(bytes, d)
    return OpenResult(files?.let { f -> PackageFiles().also { it.files = f } }, findings(d))
}

@JsExport
class NamedItem internal constructor(val id: String, val label: String, val detail: String)

@JsExport
class ScreenInfo internal constructor(val id: String, val width: Double, val height: Double)

@JsExport
class FontInfo internal constructor(val family: String, val weight: Int, val src: String)

@JsExport
class OptionInfo internal constructor(val id: String, val label: String, val default: String, val choices: Array<NamedItem>)

@JsExport
class StateInfo internal constructor(val name: String, val type: String, val values: Array<String>, val default: String)

@JsExport
class ParamInfo internal constructor(val name: String, val type: String, val label: String, val optional: Boolean, val hasDefault: Boolean, val values: Array<String>)

@JsExport
class ComponentInfo internal constructor(
    val name: String,
    val label: String,
    val category: String,
    val description: String,
    val isModule: Boolean,
    val standsAlone: Boolean,
    val params: Array<ParamInfo>,
)

/** What the whole theme uses, found by building all of it. */
@JsExport
class UseInfo internal constructor(
    val keys: Array<String>,
    val actionClasses: Array<String>,
    val appSlots: Array<String>,
    val reachesApps: Boolean,
    val reachesSettings: Boolean,
)

@JsExport
class LoadResult internal constructor(
    /** The theme, also if it has faults: then the parts that work are shown. Null if it cannot be read at all. */
    val theme: EngineTheme?,
    val findings: Array<Finding>,
    val errorCount: Int,
    val use: UseInfo?,
)

/** Reads and checks a theme. [check] false leaves out building every page, for a quick look while typing. */
@JsExport
fun loadTheme(files: PackageFiles, check: Boolean): LoadResult {
    val d = Diagnostics(500)
    val theme = ThemeReader.read(files.files, d)
    val use: ThemeUse? = if (theme != null && check) ThemeValidator.validate(theme, d) else null
    return LoadResult(
        theme?.let { EngineTheme(it) }, findings(d), d.errorCount,
        use?.let { UseInfo(it.keys.toTypedArray(), it.actionClasses.toTypedArray(), it.appSlots.toTypedArray(), it.reachesApps, it.reachesSettings) },
    )
}

@JsExport
class EngineTheme internal constructor(internal val theme: Theme) {
    val id: String get() = theme.id
    val name: String get() = theme.name
    val version: String get() = theme.version
    val start: String get() = theme.startPage
    val pages: Array<NamedItem> = theme.pages.map { NamedItem(it.id, it.name, "") }.toTypedArray()
    val screens: Array<ScreenInfo> = theme.screens.map { ScreenInfo(it.id, it.referenceWidth, it.referenceHeight) }.toTypedArray()
    val palettes: Array<NamedItem> = theme.palettes.map { NamedItem(it.id, it.label, if (it.dark) "dark" else "light") }.toTypedArray()
    val options: Array<OptionInfo> =
        theme.options.map { o -> OptionInfo(o.id, o.label, o.default, o.choices.map { NamedItem(it.id, it.label, "") }.toTypedArray()) }.toTypedArray()
    val fonts: Array<FontInfo> = theme.fonts.map { FontInfo(it.family, it.weight, it.src) }.toTypedArray()

    /**
     * Says how wide the browser draws characters that the theme's fonts lack: the number of the font and the character
     * go in, a share of the font size comes out.
     */
    fun measureForeign(width: (Int, Int) -> Double) {
        theme.fonts.forEachIndexed { i, font -> font.file.foreignWidth = { width(i, it) } }
    }

    /** Paths of the pictures, in the order a display list numbers them. */
    val images: Array<String> = theme.images.map { it.path }.toTypedArray()
    val icons: Array<String> = theme.icons.map { it.path }.toTypedArray()
    val colorTokens: Array<String> = theme.colorTokens.toTypedArray()
    val styleNames: Array<String> = theme.styleNames.toTypedArray()
    val languages: Array<String> = theme.languages.toTypedArray()
    val states: Array<StateInfo> = theme.states.map {
        val type = if (it.kind == Kind.BOOL) "boolean" else if (it.kind == Kind.NUMBER) "number" else if (it.free) "text" else "choice"
        StateInfo(it.name, type, it.values.toTypedArray(), it.defaultText)
    }.toTypedArray()
    val components: Array<ComponentInfo> = theme.components.map { c ->
        val params = c.params.values.map { ParamInfo(it.name, PARAM_TYPES[it.type], it.label, it.optional, it.default != null, it.values.toTypedArray()) }
        ComponentInfo(c.name, c.label, c.category, c.description, c.isModule, c.standsAlone, params.toTypedArray())
    }.toTypedArray()

    /** Number of outlines; it can grow while scenes are built. */
    val pathCount: Int get() = theme.paths.size

    /** An outline as steps and points in 1/1024 of a unit; see the display list's specification. */
    fun path(index: Int): IntArray = theme.paths[index].steps

    /** The screen class this screen would get, and whether it fits only with bars around it. */
    fun screenFor(widthPx: Double, heightPx: Double): String = theme.matchScreen(widthPx, heightPx)?.screen?.id ?: ""

    /**
     * What is wrong with a formula while it is being written, or null. [wanted] is the kind of result its place
     * needs: `text` for a text with bindings, `boolean` for a condition, `number`, or empty for any. A text in
     * braces is read as one binding wherever something else than a text is wanted.
     */
    fun checkFormula(text: String, wanted: String): Finding? {
        var found: Finding? = null
        val report = { code: String, problem: String, offset: Int ->
            if (found == null) found = Finding("error", code, problem, "", 1, offset + 1, offset)
        }
        val checker = ExprChecker({ path -> kindOf(path) }, report)
        val needed = kind(wanted)
        val check = { e: Expr, what: String -> if (needed == ExprChecker.ANY) checker.check(e) else checker.require(e, needed, what) }
        try {
            val t = text.trim()
            if (wanted == "text" || t.startsWith("{{")) {
                val parsed = Template.parse(text)
                if (wanted == "text") {
                    parsed.forEachExpr { checker.check(it) }
                    return found
                }
                val single = parsed.single
                if (single == null) report("expr.syntax", "Here the whole value has to be one binding", 0) else check(single, "This value")
            } else {
                check(ExprParser.parse(text, 0), if (wanted == "boolean") "A condition" else "This value")
            }
        } catch (e: ExprSyntaxError) {
            report(e.code, e.problem, e.offset)
        }
        return found
    }

    private fun kind(name: String): Int = when (name) {
        "number" -> Kind.NUMBER
        "boolean" -> Kind.BOOL
        "text" -> Kind.TEXT
        else -> ExprChecker.ANY
    }

    private fun kindOf(path: PathRef): Int {
        val name = path.segments.joinToString(".")
        DataCatalog.find(name)?.let { return it.kind }
        return when (path.segments[0]) {
            "pressed", "disabled" -> Kind.BOOL
            "state" -> theme.states.firstOrNull { it.name == path.segments.getOrNull(1) }?.kind ?: ExprChecker.ANY
            else -> ExprChecker.ANY
        }
    }

    private companion object {
        val PARAM_TYPES = arrayOf("text", "number", "color", "expression", "condition", "icon", "choice", "action")
    }
}

/** What an action asks for, as it would reach the launcher. */
@JsExport
class ActionInfo internal constructor(val name: String, internal val action: Action) {
    fun text(arg: String): String? = action.text(arg)

    fun number(arg: String): Double = action.number(arg)
}

@JsExport
class NodeInfo internal constructor(
    val id: String,
    val type: String,
    val name: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    /** Whether it can be seen: the node and everything around it is shown. */
    val shown: Boolean,
    val parent: String,
    val interactive: Boolean,
    /** How it arranges its children: free, row, column or grid. */
    val layout: String,
    /** The area inside the padding, which the children's boxes refer to. */
    val innerX: Double,
    val innerY: Double,
    val innerWidth: Double,
    val innerHeight: Double,
    /** The words a text shows, and the size of its letters; empty and 0 for everything else. */
    val text: String,
    val textSize: Double,
    /** A text that did not fit and was cut. */
    val isCut: Boolean,
    /** The colour of a text or icon, as ARGB. */
    val color: Int,
    /** What the node's box is filled with, as ARGB. 0 if it is not filled. */
    val fill: Int,
    /** The box is filled with a gradient or a picture: what lies behind something on it is not one colour. */
    val isMixed: Boolean,
    /** How visible it is with everything around it, 0 to 1. */
    val opacity: Double,
)

/** The data, the interface state and the choices a theme runs with. Scenes of several pages can share one. */
@JsExport
class EngineSession(private val engineTheme: EngineTheme) {
    internal val data = DataStore()
    private val theme = engineTheme.theme
    internal val state = UiState(theme)
    internal val tokens = TokenTable(theme)
    internal val formats = Formats()

    fun setNumber(key: String, value: Double, quantity: Int) = data.setNumber(key, value, quantity)

    fun setText(key: String, value: String) = data.setText(key, value)

    fun setBoolean(key: String, value: Boolean) = data.setBoolean(key, value)

    /** Local wall-clock time in milliseconds since 1970. */
    fun setTime(localMillis: Double) = data.setInstant("system.time", localMillis)

    fun setImage(key: String, id: Int, width: Int, height: Int) = data.setImage(key, ImageValue(id, width, height))

    fun setMissing(key: String) = data.setMissing(key, Status.UNSUPPORTED)

    /** Writes a key of the catalogue, with the unit the catalogue gives it. */
    fun setValue(key: String, value: Double) = data.setNumber(key, value, DataCatalog.find(key)?.quantity ?: Quantity.NONE)

    /** The value is there, but nobody has confirmed it for a while. */
    fun setOld(key: String) {
        val c = Cell()
        data.read(key, c)
        when (c.kind) {
            Kind.NUMBER -> data.setNumber(key, c.number, data.quantity(data.slotOf(key)), Status.STALE)
            Kind.TEXT -> data.setText(key, c.text.toString(), Status.STALE)
            Kind.BOOL -> data.setBoolean(key, c.boolean, Status.STALE)
        }
    }

    /** Apps for lists such as `apps.all`; icon [i] of the host has the number `firstIcon + i`. */
    fun setApps(key: String, labels: Array<String>, packages: Array<String>, firstIcon: Int, iconSize: Int) =
        data.setList(key, ItemList(labels.indices.map { app(labels[it], packages[it], firstIcon + it, iconSize) }))

    /** Puts an app into a place of the theme, as in `app('home.1')`. */
    fun setPlace(name: String, label: String, packageName: String, icon: Int, iconSize: Int) = data.setRecord("slot.$name", app(label, packageName, icon, iconSize))

    private fun app(label: String, packageName: String, icon: Int, iconSize: Int) =
        Item(mapOf("assigned" to true, "label" to label, "package" to packageName, "icon" to ImageValue(icon, iconSize, iconSize)))

    /** Writes the invented values of a scenario, or none with an empty name. */
    fun sample(scenario: String, seconds: Double) = SampleData.write(data, scenario, seconds)

    /** [choices] holds option id and choice id in turn. */
    fun select(palette: String?, night: Boolean, choices: Array<String>) {
        val map = HashMap<String, String>()
        for (i in 0 until choices.size / 2) map[choices[2 * i]] = choices[2 * i + 1]
        tokens.select(palette, night, map)
    }

    fun setFormats(clock24: Boolean, miles: Boolean, fahrenheit: Boolean, language: String) {
        formats.settings = FormatSettings(
            clock24, if (miles) FormatSettings.MPH else FormatSettings.KMH, if (miles) FormatSettings.MILES else FormatSettings.KM,
            if (fahrenheit) FormatSettings.FAHRENHEIT else FormatSettings.CELSIUS, language,
        )
    }

    fun color(token: String): Int = tokens.color(token) ?: 0

    fun stateText(name: String): String? = state.text(name)

    private val evaluator = Evaluator(formats)
    private val present = object : Scope {
        override fun read(path: PathRef, into: Cell) = data.read(path.segments.joinToString("."), into)

        override fun quantity(path: PathRef): Int = data.quantity(data.slotOf(path.segments.joinToString(".")))
    }

    /** What a text with bindings to data reads at the moment, or null if it has no value or is not valid. For editors. */
    fun read(text: String): String? = try {
        val cell = Cell()
        evaluator.evaluateText(Template.parse(text), present, cell)
        if (cell.kind == Kind.TEXT) cell.text.toString() else null
    } catch (_: ExprSyntaxError) {
        null
    }

    fun setStateText(name: String, value: String) = state.setText(name, value)

    fun setStateBoolean(name: String, value: Boolean) = state.setBoolean(name, value)

    fun resetState() = state.reset()

    /**
     * Builds one page for one screen. [screen] names the screen class; empty takes the one that matches.
     * [overlay] holds slot id and content in turn. Null if the page cannot be shown at all.
     */
    fun scene(page: String, screen: String, widthPx: Double, heightPx: Double, overlay: Array<String>): EngineScene? {
        val match: ScreenMatch = (if (screen.isEmpty()) theme.matchScreen(widthPx, heightPx) else theme.screenMatch(screen, widthPx, heightPx)) ?: return null
        val map = HashMap<String, String>()
        for (i in 0 until overlay.size / 2) map[overlay[2 * i]] = overlay[2 * i + 1]
        data.setText("nav.page", page)
        val scene = Scene.build(theme, page, match, data, state, tokens, formats, Diagnostics(), map) ?: return null
        return EngineScene(scene, theme)
    }
}

@JsExport
class EngineScene internal constructor(private val scene: Scene, private val theme: Theme) {
    private var frame: Frame? = null

    val scale: Double get() = scene.match.scale

    /** The layout area in design units. */
    val width: Double get() = scene.match.width
    val height: Double get() = scene.match.height
    val screen: String get() = scene.match.screen.id
    val letterboxed: Boolean get() = scene.match.letterboxed
    val isMoving: Boolean get() = scene.isMoving
    val needsRebuild: Boolean get() = scene.needsRebuild
    val usedKeys: Array<String> get() = scene.usedKeys.toTypedArray()

    /** Brings everything up to date. [time] in milliseconds lets changes happen gradually; NaN makes them immediate. */
    fun update(time: Double) {
        frame = scene.update(time)
    }

    fun invalidate() = scene.invalidate()

    fun setReduceMotion(value: Boolean) {
        scene.reduceMotion = value
    }

    fun enterPage(backwards: Boolean) = scene.enterPage(backwards)

    val canSwipe: Boolean get() = scene.canSwipe

    /** Whether something under this point scrolls in that direction, which then comes before a swipe. */
    fun scrolls(x: Double, y: Double, sideways: Boolean): Boolean = scene.scrollTarget(x, y, sideways) != null

    fun dragPage(by: Double) = scene.dragPage(by)

    /** The page to open after a swipe, or null if this one stays. */
    fun endSwipe(by: Double, speed: Double): String? = scene.endSwipe(by, speed)

    fun enterFromSide(step: Int) = scene.enterFromSide(step)

    val layerCount: Int get() = frame?.layers?.size ?: 0

    fun layerId(index: Int): String = frame!!.layers[index].id

    /** The layer's operations; only the first [layerSize] numbers count. Valid until the next update. */
    fun layerOps(index: Int): IntArray = frame!!.layers[index].ops

    fun layerSize(index: Int): Int = frame!!.layers[index].size

    fun layerChanged(index: Int): Boolean = frame!!.layers[index].changed

    private fun info(n: SceneNode): NodeInfo =
        NodeInfo(
            n.id, n.typeName, n.name, n.left, n.top, n.width, n.height, n.isVisible, n.parentId, n.isInteractive, n.layoutName,
            n.left + n.paddingLeft, n.top + n.paddingTop, n.width - n.paddingLeft - n.paddingRight, n.height - n.paddingTop - n.paddingBottom,
            if (n.type == SceneNode.TEXT) n.curText else "", if (n.type == SceneNode.TEXT) n.style?.size ?: 0.0 else 0.0, n.block?.truncated ?: false, n.curColor,
            // A ring or a line does not lie behind what is inside its box.
            if (n.type == SceneNode.PROGRESS || n.type == SceneNode.GAUGE || n.curGradient != null || n.shape > SceneNode.SHAPE_ELLIPSE) 0 else n.curFill,
            (n.curGradient != null && n.shape <= SceneNode.SHAPE_ELLIPSE) || (n.type == SceneNode.IMAGE && n.curPicture != null), opacity(n),
        )

    private fun opacity(n: SceneNode): Double {
        var o = 1.0
        var at: SceneNode? = n
        while (at != null) {
            o *= at.curOpacity
            at = at.parent
        }
        return o
    }

    /** Every node with its box, a node before its children. */
    fun nodes(): Array<NodeInfo> {
        val out = ArrayList<NodeInfo>()
        scene.forEachNode { out.add(info(it)) }
        return out.toTypedArray()
    }

    fun nodeAt(x: Double, y: Double): String? = scene.nodeAt(x, y)?.id

    /** The id of the node a finger would press, or null. */
    fun press(x: Double, y: Double, reach: Double): String? {
        val n = scene.hitTest(x, y, reach)
        scene.setPressed(n)
        return n?.id
    }

    fun release() = scene.setPressed(null)

    /** Carries out the node's tap (or long press) and returns what would reach the launcher. */
    fun tap(id: String, long: Boolean): Array<ActionInfo> {
        val out = ArrayList<ActionInfo>()
        val node = scene.find(id) ?: return out.toTypedArray()
        val host = object : ActionHost {
            override fun perform(action: Action) {
                out.add(ActionInfo(action.name, action))
            }
        }
        if (long) scene.longPress(node, host) else scene.tap(node, host)
        return out.toTypedArray()
    }

    fun scrollBy(x: Double, y: Double, dx: Double, dy: Double): Boolean {
        val sideways = (if (dx < 0) -dx else dx) > (if (dy < 0) -dy else dy)
        val n = scene.scrollTarget(x, y, sideways) ?: return false
        return scene.scrollTo(n, n.scrollOffset + if (sideways) dx else dy)
    }
}

@JsExport
class KeyInfo internal constructor(
    val key: String,
    val kind: String,
    val group: String,
    val label: String,
    val example: String,
    /** What a number measures: speed, distance, temperature, share, rotation, duration, pressure, or empty. */
    val quantity: String,
)

/** The data keys themes can rely on. */
@JsExport
fun dataCatalog(): Array<KeyInfo> {
    val kinds = arrayOf("none", "number", "boolean", "text", "time", "list", "item", "picture")
    val quantities = arrayOf("", "speed", "distance", "temperature", "share", "rotation", "duration", "pressure")
    return DataCatalog.keys.map { KeyInfo(it.key, kinds[it.kind], it.group, it.label, it.example, quantities[it.quantity]) }.toTypedArray()
}

/** The functions an expression can use. */
@JsExport
fun functionNames(): Array<String> = Fn.allNames.toTypedArray()

/** What an icon's file holds that the engine cannot draw, or why it cannot be used at all. */
@JsExport
fun inspectIcon(text: String): Array<Finding> {
    val d = Diagnostics()
    SvgReader(SourceFile("icon.svg", text), d) { 0 }.read()
    return findings(d)
}

@JsExport
class FontReport internal constructor(
    /** Why the file cannot be used, or null. */
    val error: String?,
    val isVariable: Boolean,
    val glyphs: Int,
)

@JsExport
fun inspectFont(bytes: ByteArray): FontReport = try {
    val f = FontFile(bytes)
    FontReport(null, f.isVariable, f.glyphCount)
} catch (e: FontError) {
    FontReport(e.problem, false, 0)
}

@JsExport
fun sampleScenarios(): Array<NamedItem> = SampleData.scenarios.map { NamedItem(it.id, it.label, "") }.toTypedArray()

/** App names and package names in turn, for previews without a device. */
@JsExport
fun sampleApps(): Array<String> = SampleData.apps.flatMap { listOf(it.first, it.second) }.toTypedArray()

/** Number of arguments of the operation that starts at [at] in [ops]. */
@JsExport
fun operationLength(ops: IntArray, at: Int): Int = Ops.argumentCount(ops, at)

@JsExport
fun formatStyles(): Array<String> = Formats.styleNames.toTypedArray()
