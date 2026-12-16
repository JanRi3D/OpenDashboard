package org.opendashboard.engine.theme

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Evaluator
import org.opendashboard.engine.expr.Expr
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.PathRef
import org.opendashboard.engine.expr.Scope
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.layout.FontFile
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.pack.ImageInfo
import org.opendashboard.engine.vector.PathData
import org.opendashboard.engine.vector.VectorIcon

/** A text style token (`$type.display`) or a style written directly on a text node. */
class StyleDef(
    val family: String,
    val weight: Int,
    val size: Double,
    /** Multiple of [size]; 0 takes the height the font states. */
    val lineHeight: Double,
    /** Fraction of [size]. */
    val tracking: Double,
    val tabularDigits: Boolean,
    /** One of the `CASE_` values of [org.opendashboard.engine.layout.TextStyle]. */
    val case: Int,
)

/** Token values that replace the theme's own: the content of a palette or of an option's choice. */
class TokenPatch internal constructor(
    internal val colorIndex: IntArray,
    internal val colorValue: IntArray,
    internal val numberNames: Array<String>,
    internal val numberValues: DoubleArray,
)

class Palette internal constructor(val id: String, val label: String, val dark: Boolean, internal val patch: TokenPatch)

class Choice internal constructor(
    val id: String,
    val label: String,
    internal val whenDark: TokenPatch?,
    internal val whenLight: TokenPatch?,
)

/** A choice the theme offers its user, for example the accent colour. */
class OptionDef internal constructor(val id: String, val label: String, val default: String, val choices: List<Choice>)

class FontEntry internal constructor(val family: String, val weight: Int, val src: String, val file: FontFile)

/** A kind of screen the theme was designed for, with the size it was drawn at. */
class ScreenClass internal constructor(
    val id: String,
    internal val condition: Expr,
    val referenceWidth: Double,
    val referenceHeight: Double,
)

/** A state variable of the theme's interface: which tab is selected, whether a panel is open. */
class StateDef internal constructor(
    val name: String,
    /** [Kind.TEXT] for a choice, [Kind.BOOL] or [Kind.NUMBER]. */
    val kind: Int,
    /** The allowed values of a choice; empty otherwise. */
    val values: List<String>,
    val defaultText: String,
    /** The default of a number; 1 or 0 for a boolean. */
    val defaultNumber: Double,
    /** A text anybody may type, for an input field. [values] is empty then. */
    val free: Boolean = false,
)

/** A picture of the package. Painters decode it; the engine only knows its size. */
class ImageEntry internal constructor(val path: String, val info: ImageInfo)

/** One parsed JSON file of the package. */
class Document internal constructor(val file: SourceFile, val root: JsonObject)

class PageRef internal constructor(
    val id: String,
    internal val document: Document?,
    /** Other source files for single screen classes, where the arrangement differs completely. */
    internal val perScreen: Map<String, Document>,
    val name: String,
)

/** One of the pages a swipe goes through; with a [condition] only while that holds. */
internal class PagerStop(val page: String, val condition: JsonValue?)

class ParamDef internal constructor(
    val name: String,
    val type: Int,
    internal val default: JsonValue?,
    val optional: Boolean,
    val label: String,
    /** The values a choice allows. */
    val values: List<String>,
) {
    companion object {
        const val TEXT = 0
        const val NUMBER = 1
        const val COLOR = 2
        const val EXPRESSION = 3
        const val CONDITION = 4

        /** A path to an icon or image of the package, or a binding that gives one. */
        const val ICON = 5
        const val CHOICE = 6

        /** One action or a list of them. */
        const val ACTION = 7
    }
}

/** A reusable component or module: a node tree with parameters. */
class ComponentDef internal constructor(
    val name: String,
    internal val document: Document,
    val params: Map<String, ParamDef>,
    internal val root: JsonValue?,
    /** What the component is called in lists for people. */
    val label: String,
    val category: String,
    val description: String,
    /** Offered in the module library and in the head unit's slot editor. */
    val isModule: Boolean,
) {
    /** Every parameter has a value without anybody filling it in, so the module can go into a slot as it is. */
    val standsAlone: Boolean get() = params.values.all { it.optional || it.default != null }
}

/** How a real screen is served by one of the theme's screen classes (theme format 6.3). */
class ScreenMatch internal constructor(
    val screen: ScreenClass,
    /** Device pixels per design unit, the same in both directions. */
    val scale: Double,
    /** The size of the layout area in design units. */
    val width: Double,
    val height: Double,
    /** No class matched: the theme's first class is shown at its reference size with bars around it. */
    val letterboxed: Boolean,
)

/**
 * A theme as read from its package: everything `theme.json` defines, and the parsed documents of the shell,
 * the pages and the components. Reading reports every fault with its place; see [ThemeReader].
 *
 * A theme object is not yet something to draw. A [org.opendashboard.engine.scene.Scene] is built from it
 * for one screen and one page.
 */
class Theme internal constructor(val source: SourceFile) {
    var id: String = ""
        internal set
    var name: String = ""
        internal set
    var version: String = ""
        internal set
    var description: String = ""
        internal set
    var license: String = ""
        internal set
    internal val authorList = ArrayList<String>()

    /** The action classes the manifest says the theme uses; null if it does not say. */
    var declaredActions: List<String>? = null
        internal set

    internal val colorNames = ArrayList<String>()
    internal val colorIndexByName = HashMap<String, Int>()
    internal var baseColors = IntArray(0)

    /** Number tokens by their full name: `size.control`, `space.m`, `radius.card`, `stroke.hair`. */
    internal val numbers = HashMap<String, Double>()
    internal val styles = HashMap<String, StyleDef>()
    internal val motions = HashMap<String, Motion>()
    internal val shadows = HashMap<String, ShadowDef>()

    internal val iconMap = LinkedHashMap<String, VectorIcon>()
    internal val imageList = ArrayList<ImageEntry>()
    internal val imageIndex = HashMap<String, Int>()
    private val pathList = ArrayList<PathData>()
    internal val pathByText = HashMap<String, Int>()

    /** Translations by language, from the theme's own texts to the texts shown instead. */
    internal val stringTables = HashMap<String, Map<String, String>>()

    /**
     * Tokens whose own definition is faulty, by full name, and fonts that could not be read, as
     * `font.family.weight`. Using one is not reported as a second fault.
     */
    internal val faultyTokens = HashSet<String>()

    internal val paletteList = ArrayList<Palette>()
    internal var dayPalette = 0
    internal var nightPalette = 0
    internal val optionList = ArrayList<OptionDef>()
    internal val fontList = ArrayList<FontEntry>()
    internal val screenList = ArrayList<ScreenClass>()
    internal val stateList = ArrayList<StateDef>()
    internal val pageList = ArrayList<PageRef>()

    /** The pages a sideways swipe goes through, from left to right. */
    internal val pagerStops = ArrayList<PagerStop>()
    internal val componentMap = HashMap<String, ComponentDef>()
    internal var shell: Document? = null

    var startPage: String = ""
        internal set

    val palettes: List<Palette> get() = paletteList
    val options: List<OptionDef> get() = optionList
    val fonts: List<FontEntry> get() = fontList
    val screens: List<ScreenClass> get() = screenList
    val states: List<StateDef> get() = stateList
    val pages: List<PageRef> get() = pageList
    val colorTokens: List<String> get() = colorNames
    val authors: List<String> get() = authorList
    val icons: Collection<VectorIcon> get() = iconMap.values

    /** The pictures of the package. A display list names them by their position here. */
    val images: List<ImageEntry> get() = imageList

    /** All outlines of the theme. A display list names them by their position here; new ones are only added at the end. */
    val paths: List<PathData> get() = pathList
    val components: Collection<ComponentDef> get() = componentMap.values
    val languages: Set<String> get() = stringTables.keys
    val styleNames: Set<String> get() = styles.keys

    internal fun addPath(path: PathData): Int {
        pathList.add(path)
        return pathList.size - 1
    }

    fun page(id: String): PageRef? = pageList.firstOrNull { it.id == id }

    fun component(name: String): ComponentDef? = componentMap[name]

    /** A name the theme gives something, such as a palette or a module, in this language if the theme knows it. */
    fun name(text: String, language: String): String = stringTables[language]?.get(text) ?: text

    internal fun fontIndex(family: String, weight: Int): Int {
        for (i in fontList.indices) if (fontList[i].weight == weight && fontList[i].family == family) return i
        return -1
    }

    internal fun stateIndex(name: String): Int {
        for (i in stateList.indices) if (stateList[i].name == name) return i
        return -1
    }

    /**
     * Chooses the screen class for a screen of [widthPx] by [heightPx] device pixels: the first class whose
     * condition holds. The scale is uniform, so that the class's reference size fits entirely; the layout
     * area gets the screen's own proportions.
     */
    fun matchScreen(widthPx: Double, heightPx: Double): ScreenMatch? {
        if (screenList.isEmpty() || !(widthPx > 0.0) || !(heightPx > 0.0)) return null
        val scope = ScreenScope(widthPx, heightPx)
        val evaluator = Evaluator()
        for (screen in screenList) {
            if (evaluator.evaluateCondition(screen.condition, scope)) return fit(screen, widthPx, heightPx, false)
        }
        return fit(screenList[0], widthPx, heightPx, true)
    }

    /** The match for a class chosen by name, as the Studio does when it previews one class. */
    fun screenMatch(screenId: String, widthPx: Double, heightPx: Double): ScreenMatch? {
        val screen = screenList.firstOrNull { it.id == screenId } ?: return null
        return fit(screen, widthPx, heightPx, false)
    }

    private fun fit(screen: ScreenClass, widthPx: Double, heightPx: Double, letterboxed: Boolean): ScreenMatch {
        val scaleX = widthPx / screen.referenceWidth
        val scaleY = heightPx / screen.referenceHeight
        val scale = if (scaleX < scaleY) scaleX else scaleY
        return if (letterboxed) {
            ScreenMatch(screen, scale, screen.referenceWidth, screen.referenceHeight, true)
        } else {
            ScreenMatch(screen, scale, widthPx / scale, heightPx / scale, false)
        }
    }

    /** The names a screen class condition may use. */
    internal class ScreenScope(private val width: Double, private val height: Double) : Scope {
        override fun read(path: PathRef, into: Cell) {
            when (path.text) {
                "aspect" -> into.setNumber(width / height)
                "width" -> into.setNumber(width)
                "height" -> into.setNumber(height)
                else -> into.setNone(Status.UNSUPPORTED)
            }
        }
    }
}

/**
 * The current values of a theme's tokens: the theme's own, then the active palette, then the user's
 * choices for the theme's options.
 *
 * Colours are looked up by index while drawing, so switching palette or accent only refills this table.
 */
class TokenTable(private val theme: Theme) {
    val colors = IntArray(theme.baseColors.size)
    private val numbers = HashMap<String, Double>()
    private var borrowed: Map<String, Int> = emptyMap()

    /** Whether the active palette is a dark one. */
    var dark: Boolean = true
        private set

    var paletteId: String = ""
        private set

    /** Goes up when colours may have changed. A scene picks that up at its next update. */
    var version: Int = 0
        private set

    /** Goes up when a number token changed. Sizes are fixed when a scene is built, so it has to be built again. */
    var numbersVersion: Int = 0
        private set

    init {
        select(null, false, emptyMap())
    }

    /**
     * @param palette a palette by id, or null for the one the theme names for day or night.
     * @param choices option id to choice id; options not named take their default.
     */
    fun select(palette: String?, night: Boolean, choices: Map<String, String>) {
        theme.baseColors.copyInto(colors)
        val before = HashMap(numbers)
        numbers.clear()
        numbers.putAll(theme.numbers)
        val active = theme.paletteList.firstOrNull { it.id == palette }
            ?: theme.paletteList.getOrNull(if (night) theme.nightPalette else theme.dayPalette)
        dark = active?.dark ?: true
        paletteId = active?.id ?: ""
        if (active != null) apply(active.patch)
        for (option in theme.optionList) {
            val wanted = choices[option.id] ?: option.default
            val choice = option.choices.firstOrNull { it.id == wanted } ?: option.choices.firstOrNull { it.id == option.default }
            val patch = if (dark) choice?.whenDark else choice?.whenLight
            if (patch != null) apply(patch)
        }
        for ((name, color) in borrowed) theme.colorIndexByName[name]?.let { colors[it] = color }
        version++
        if (numbers != before) numbersVersion++
    }

    /** The colour of the token [name], or null if there is none. */
    fun color(name: String): Int? = theme.colorIndexByName[name]?.let { colors[it] }

    /**
     * Takes over the colours of another theme wherever both name a token alike. This is how the launcher's own
     * screens follow the active theme.
     */
    fun borrow(from: Theme, table: TokenTable) {
        val map = HashMap<String, Int>()
        for (name in theme.colorNames) if (from.colorIndexByName.containsKey(name)) map[name] = table.color(name)!!
        borrowed = map
        for ((name, color) in map) colors[theme.colorIndexByName[name]!!] = color
        dark = table.dark
        version++
    }

    /** The value of a number token such as `size.control`, or NaN if there is none. */
    fun number(name: String): Double = numbers[name] ?: Double.NaN

    private fun apply(patch: TokenPatch) {
        for (i in patch.colorIndex.indices) colors[patch.colorIndex[i]] = patch.colorValue[i]
        for (i in patch.numberNames.indices) numbers[patch.numberNames[i]] = patch.numberValues[i]
    }
}
