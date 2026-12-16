package org.opendashboard.engine.theme

import org.opendashboard.engine.expr.ExprChecker
import org.opendashboard.engine.expr.ExprParser
import org.opendashboard.engine.expr.ExprSyntaxError
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.layout.FontError
import org.opendashboard.engine.layout.FontFile
import org.opendashboard.engine.layout.TextStyle
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.JsonArray
import org.opendashboard.engine.model.JsonNumber
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonReader
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.pack.ImageInfo
import org.opendashboard.engine.vector.SvgReader
import kotlin.math.floor

/**
 * Reads `manifest.json`, `theme.json` and the documents they name into a [Theme].
 *
 * Reading does not stop at the first fault. Each one is reported with its file, line and column, and the
 * reader goes on with what it can still understand, so that one run lists everything an author has to fix.
 * The theme may be used only if no error was reported.
 */
class ThemeReader private constructor(private val files: ThemeFiles, private val d: Diagnostics) {
    companion object {
        /** The format version this engine reads. */
        const val FORMAT = 1

        /** Returns null only when `theme.json` itself is missing or is not JSON. */
        fun read(files: ThemeFiles, diagnostics: Diagnostics): Theme? = ThemeReader(files, diagnostics).read()

        private val MANIFEST_KEYS = setOf(
            "format", "kind", "id", "name", "description", "authors", "license", "homepage", "version",
            "engine", "requires", "uses", "screens", "previews", "files",
        )
        private val THEME_KEYS = setOf(
            "tokens", "palettes", "modes", "options", "fonts", "screens", "state", "shell", "pages", "start", "pager",
        )
        private val STYLE_KEYS = setOf("font", "weight", "size", "lineHeight", "tracking", "digits", "case")
        private val NUMBER_GROUPS = setOf("size", "space", "radius", "stroke")
        private val SCHEMES = arrayOf("dark", "light")
        private val DIGITS = arrayOf("proportional", "tabular")
        private val CASES = arrayOf("none", "upper", "lower")
        private val STATE_TYPES = arrayOf("choice", "boolean", "number", "text")
        private val PARAM_TYPES = arrayOf("text", "number", "color", "expression", "condition", "icon", "choice", "action")
        private val PARAM_KEYS = setOf(
            "type", "label", "default", "optional", "bindable", "translatable", "result", "description", "values",
        )
        private val COMPONENT_KEYS = setOf(
            "format", "kind", "id", "name", "version", "category", "description", "preview", "size", "params", "root",
        )

        /** A path inside the package: relative, forward slashes, nothing that leads out of it. */
        internal fun isSafePath(path: String): Boolean {
            if (path.isEmpty() || path.length > 240 || path[0] == '/' || path.contains('\\') || path.contains(':')) return false
            for (part in path.split('/')) if (part.isEmpty() || part == "." || part == "..") return false
            return true
        }

        /** A motion: `{ "duration": 200, "easing": "ease" }`. */
        internal fun readMotion(src: Src, v: JsonValue?, what: String): Motion? {
            val o = src.obj(v, what) ?: return null
            src.unknown(o, setOf("duration", "easing"), what)
            val duration = src.number(src.need(o, "duration", what), "'duration'")
            if (duration.isNaN()) return null
            if (!(duration >= 0.0 && duration <= Motion.MAX_DURATION)) {
                src.error("value.range", "'duration' is in milliseconds, from 0 to ${Motion.MAX_DURATION.toInt()}", o["duration"])
                return null
            }
            var p = Motion.EASINGS["ease"]!!
            when (val e = o["easing"]) {
                null -> {}
                is JsonString -> {
                    val named = Motion.EASINGS[e.value]
                    if (named == null) {
                        src.error("value.choice", "'easing' must be one of ${Motion.EASINGS.keys.joinToString(", ")} or four numbers, but is '${e.value}'", e)
                        return null
                    }
                    p = named
                }

                is JsonArray -> {
                    val numbers = e.items.mapNotNull { (it as? JsonNumber)?.value }
                    if (e.size != 4 || numbers.size != 4 || numbers[0] < 0.0 || numbers[0] > 1.0 || numbers[2] < 0.0 || numbers[2] > 1.0 ||
                        numbers[1] < -5.0 || numbers[1] > 5.0 || numbers[3] < -5.0 || numbers[3] > 5.0
                    ) {
                        src.error("value.type", "'easing' takes four numbers x1, y1, x2, y2, with x1 and x2 from 0 to 1", e)
                        return null
                    }
                    p = numbers.toDoubleArray()
                }

                else -> {
                    src.wrongKind(e, "'easing'", "a name or four numbers")
                    return null
                }
            }
            return Motion(duration, p[0], p[1], p[2], p[3])
        }

        /** A shadow: `{ "x": 0, "y": 8, "blur": 24, "color": "#00000080" }`. */
        internal fun readShadow(src: Src, v: JsonValue?, what: String): ShadowDef? {
            val o = src.obj(v, what) ?: return null
            src.unknown(o, setOf("x", "y", "blur", "color"), what)
            val x = if (o.has("x")) src.number(o["x"], "'x'") else 0.0
            val y = if (o.has("y")) src.number(o["y"], "'y'") else 0.0
            val blur = if (o.has("blur")) src.number(o["blur"], "'blur'") else 0.0
            val color = src.need(o, "color", what) ?: return null
            if (x.isNaN() || y.isNaN() || blur.isNaN()) return null
            if (blur < 0.0 || blur > 200.0 || x < -1000.0 || x > 1000.0 || y < -1000.0 || y > 1000.0) {
                src.error("value.range", "A shadow's 'blur' is from 0 to 200, its 'x' and 'y' from -1000 to 1000", o)
                return null
            }
            return ShadowDef(x, y, blur, color)
        }

        /** Reads a text style, as a `type` token or written directly on a text node. */
        internal fun readStyle(src: Src, v: JsonValue?, what: String): StyleDef? {
            val o = src.obj(v, what) ?: return null
            src.unknown(o, STYLE_KEYS, what)
            val family = src.text(src.need(o, "font", what), "'font'")
            val size = src.number(src.need(o, "size", what), "'size'")
            val weight = if (o.has("weight")) src.number(o["weight"], "'weight'") else 400.0
            val lineHeight = if (o.has("lineHeight")) src.number(o["lineHeight"], "'lineHeight'") else 0.0
            val tracking = if (o.has("tracking")) src.number(o["tracking"], "'tracking'") else 0.0
            val digits = src.choice(o["digits"], "'digits'", DIGITS, 0)
            val case = src.choice(o["case"], "'case'", CASES, 0)
            var ok = family != null && !size.isNaN() && !weight.isNaN() && !lineHeight.isNaN() && !tracking.isNaN() && digits >= 0 && case >= 0
            if (!size.isNaN() && !(size > 0.0 && size <= 2000.0)) {
                src.error("value.range", "'size' must be larger than 0 and at most 2000", o["size"])
                ok = false
            }
            if (!weight.isNaN() && !(weight >= 1.0 && weight <= 1000.0 && weight == floor(weight))) {
                src.error("value.range", "'weight' must be a whole number from 1 to 1000", o["weight"])
                ok = false
            }
            if (!lineHeight.isNaN() && !(lineHeight >= 0.0 && lineHeight <= 10.0)) {
                src.error("value.range", "'lineHeight' is a multiple of the font size, from 0 to 10", o["lineHeight"])
                ok = false
            }
            if (!tracking.isNaN() && !(tracking >= -1.0 && tracking <= 2.0)) {
                src.error("value.range", "'tracking' is a fraction of the font size, from -1 to 2", o["tracking"])
                ok = false
            }
            if (!ok) return null
            val caseId = when (case) {
                1 -> TextStyle.CASE_UPPER
                2 -> TextStyle.CASE_LOWER
                else -> TextStyle.CASE_NONE
            }
            return StyleDef(family!!, weight.toInt(), size, lineHeight, tracking, digits == 1, caseId)
        }
    }

    private fun read(): Theme? {
        val manifest = document("manifest.json", null, null)
        val themeDoc = document("theme.json", null, null) ?: return null
        val theme = Theme(themeDoc.file)
        if (manifest != null) readManifest(Src(manifest.file, d), manifest.root, theme)
        val src = Src(themeDoc.file, d)
        val root = themeDoc.root
        src.unknown(root, THEME_KEYS, "theme.json")
        readTokens(src, root["tokens"], theme)
        readPalettes(src, root, theme)
        readOptions(src, root["options"], theme)
        readFonts(src, root["fonts"], theme)
        readAssets(theme)
        readStrings(theme)
        readScreens(src, root, theme)
        readState(src, root["state"], theme)
        readComponents(theme)
        readPages(src, root, theme)
        return theme
    }

    /** Reads and parses one JSON file. A missing file is reported at [at], the value that names it. */
    private fun document(path: String, from: Src?, at: JsonValue?): Document? {
        val text = files.text(path)
        if (text == null) {
            if (from != null) {
                from.error("file.missing", "The package has no file '$path'", at)
            } else {
                d.error("file.missing", "The package has no file '$path'", null)
            }
            return null
        }
        val file = SourceFile(path, text)
        val json = JsonReader.parse(file, d) ?: return null
        if (json !is JsonObject) {
            d.error("value.type", "The file must contain an object, but contains ${json.kindName}", file, json.offset)
            return null
        }
        return Document(file, json)
    }

    private fun readManifest(src: Src, m: JsonObject, theme: Theme) {
        src.unknown(m, MANIFEST_KEYS, "The manifest")
        val format = src.number(src.need(m, "format", "The manifest"), "'format'")
        if (!format.isNaN()) {
            if (format != floor(format) || format < 1.0) {
                src.error("manifest.format", "'format' must be a whole number, 1 or more", m["format"])
            } else if (format > FORMAT) {
                src.error(
                    "manifest.format",
                    "This theme is written in format ${format.toInt()}. This version of OpenDashboard reads format $FORMAT; update OpenDashboard to use the theme",
                    m["format"],
                )
            }
        }
        val kind = src.text(src.need(m, "kind", "The manifest"), "'kind'")
        if (kind != null && kind != "theme") {
            src.error(
                "manifest.kind",
                if (kind == "module") "This file holds modules, not a whole theme. Open a theme in OpenDashboard Studio and add them there"
                else "'kind' must be 'theme' for a theme package, but is '$kind'",
                m["kind"],
            )
        }
        val id = src.text(src.need(m, "id", "The manifest"), "'id'")
        if (id != null) {
            if (isPackageId(id)) theme.id = id else src.error("manifest.id", "'id' must look like 'org.example.theme.name': small letters, digits and hyphens in parts joined by dots", m["id"])
        }
        theme.name = src.text(src.need(m, "name", "The manifest"), "'name'") ?: ""
        val version = src.text(src.need(m, "version", "The manifest"), "'version'")
        if (version != null) {
            if (isVersion(version)) theme.version = version else src.error("manifest.version", "'version' must have three numbers, as in '1.0.0'", m["version"])
        }
        theme.description = src.text(m["description"], "'description'") ?: ""
        theme.license = src.text(m["license"], "'license'") ?: ""
        src.list(m["authors"], "'authors'")?.let { list ->
            for (item in list.items) {
                val name = if (item is JsonString) item.value else src.text(src.obj(item, "An author")?.get("name"), "'name'")
                if (name != null) theme.authorList.add(name)
            }
        }
        val uses = src.obj(m["uses"], "'uses'")
        if (uses != null) {
            src.unknown(uses, setOf("data", "actions"), "'uses'")
            src.list(uses["actions"], "'actions'")?.let { list -> theme.declaredActions = list.items.mapNotNull { src.text(it, "An action class") } }
        }
        val requires = src.list(m["requires"], "'requires'")
        if (requires != null) {
            for (item in requires.items) {
                val capability = src.text(item, "A required capability") ?: continue
                // No optional capability exists yet, so a theme that cannot work without one cannot work here.
                src.error("manifest.requires", "The theme needs '$capability', which this version of OpenDashboard does not offer", item)
            }
        }
    }

    private fun isPackageId(id: String): Boolean {
        if (id.length > 128) return false
        val parts = id.split('.')
        if (parts.size < 2) return false
        for (p in parts) {
            if (p.isEmpty() || p[0] !in 'a'..'z') return false
            for (c in p) if (c !in 'a'..'z' && c !in '0'..'9' && c != '-') return false
        }
        return true
    }

    private fun isVersion(v: String): Boolean {
        val parts = v.split('.')
        if (parts.size != 3) return false
        for (p in parts) {
            if (p.isEmpty() || p.length > 9) return false
            for (c in p) if (c !in '0'..'9') return false
        }
        return true
    }

    private fun readTokens(src: Src, v: JsonValue?, theme: Theme) {
        val tokens = src.obj(v, "'tokens'") ?: return
        val colors = ArrayList<Int>()
        for (i in 0 until tokens.size) {
            val group = tokens.nameAt(i)
            val what = "The token group '$group'"
            when (group) {
                "color" -> {
                    val members = src.obj(tokens.valueAt(i), what) ?: continue
                    for (k in 0 until members.size) {
                        val name = members.nameAt(k)
                        if (!tokenName(src, name, members.keyOffsetAt(k))) continue
                        val text = src.text(members.valueAt(k), "The colour '$name'")
                        val valid = text != null && Colors.isValid(text)
                        if (text != null && !valid) {
                            src.error("color.invalid", "'$text' is not a colour; write '#RRGGBB' or '#RRGGBBAA'", members.valueAt(k))
                        }
                        // A faulty colour still gets its place, so that its uses are not reported as well.
                        theme.colorIndexByName[name] = colors.size
                        theme.colorNames.add(name)
                        colors.add(if (valid) Colors.parse(text!!) else Colors.TRANSPARENT)
                    }
                }

                "type" -> {
                    val members = src.obj(tokens.valueAt(i), what) ?: continue
                    for (k in 0 until members.size) {
                        val name = members.nameAt(k)
                        if (!tokenName(src, name, members.keyOffsetAt(k))) continue
                        val style = readStyle(src, members.valueAt(k), "The text style '$name'")
                        if (style != null) theme.styles[name] = style else theme.faultyTokens.add("type.$name")
                    }
                }

                in NUMBER_GROUPS -> {
                    val members = src.obj(tokens.valueAt(i), what) ?: continue
                    for (k in 0 until members.size) {
                        val name = members.nameAt(k)
                        if (!tokenName(src, name, members.keyOffsetAt(k))) continue
                        val value = src.number(members.valueAt(k), "The token '$group.$name'")
                        if (!value.isNaN()) theme.numbers["$group.$name"] = value else theme.faultyTokens.add("$group.$name")
                    }
                }

                "shadow", "motion" -> {
                    val members = src.obj(tokens.valueAt(i), what) ?: continue
                    for (k in 0 until members.size) {
                        val name = members.nameAt(k)
                        if (!tokenName(src, name, members.keyOffsetAt(k))) continue
                        val ok = if (group == "motion") {
                            readMotion(src, members.valueAt(k), "The motion '$name'")?.also { theme.motions[name] = it } != null
                        } else {
                            readShadow(src, members.valueAt(k), "The shadow '$name'")?.also { theme.shadows[name] = it } != null
                        }
                        if (!ok) theme.faultyTokens.add("$group.$name")
                    }
                }
                else -> src.warningAt("property.unknown", "There is no token group '$group'; it is ignored", tokens.keyOffsetAt(i))
            }
        }
        theme.baseColors = colors.toIntArray()
    }

    private fun tokenName(src: Src, name: String, offset: Int): Boolean {
        if (Src.isName(name)) return true
        src.errorAt("name.invalid", "'$name' is not a valid name: use letters, digits, '_' and '-', starting with a letter", offset)
        return false
    }

    private class PatchBuilder {
        val colorIndex = ArrayList<Int>()
        val colorValue = ArrayList<Int>()
        val numberNames = ArrayList<String>()
        val numberValues = ArrayList<Double>()

        fun build() = TokenPatch(colorIndex.toIntArray(), colorValue.toIntArray(), numberNames.toTypedArray(), numberValues.toDoubleArray())
    }

    private fun addColor(src: Src, theme: Theme, into: PatchBuilder, name: String, value: JsonValue, keyOffset: Int) {
        val index = theme.colorIndexByName[name]
        if (index == null) {
            src.errorAt("token.unknown", "The theme has no colour token '$name', so it cannot be replaced here", keyOffset)
            return
        }
        val text = src.text(value, "The colour '$name'") ?: return
        if (!Colors.isValid(text)) {
            src.error("color.invalid", "'$text' is not a colour; write '#RRGGBB' or '#RRGGBBAA'", value)
            return
        }
        into.colorIndex.add(index)
        into.colorValue.add(Colors.parse(text))
    }

    private fun readPalettes(src: Src, root: JsonObject, theme: Theme) {
        val palettes = src.obj(root["palettes"], "'palettes'")
        if (palettes != null) {
            for (i in 0 until palettes.size) {
                val id = palettes.nameAt(i)
                if (!tokenName(src, id, palettes.keyOffsetAt(i))) continue
                val what = "The palette '$id'"
                val o = src.obj(palettes.valueAt(i), what) ?: continue
                src.unknown(o, setOf("scheme", "color", "label"), what)
                val scheme = src.choice(src.need(o, "scheme", what), "'scheme'", SCHEMES, -1)
                val patch = PatchBuilder()
                val colors = src.obj(o["color"], "'color'")
                if (colors != null) {
                    for (k in 0 until colors.size) addColor(src, theme, patch, colors.nameAt(k), colors.valueAt(k), colors.keyOffsetAt(k))
                }
                theme.paletteList.add(Palette(id, src.text(o["label"], "'label'") ?: id, scheme <= 0, patch.build()))
            }
        }
        val modes = src.obj(root["modes"], "'modes'") ?: return
        src.unknown(modes, setOf("day", "night"), "'modes'")
        theme.dayPalette = paletteIndex(src, theme, modes["day"], "'day'")
        theme.nightPalette = paletteIndex(src, theme, modes["night"], "'night'")
    }

    private fun paletteIndex(src: Src, theme: Theme, v: JsonValue?, what: String): Int {
        val id = src.text(v, what) ?: return 0
        val index = theme.paletteList.indexOfFirst { it.id == id }
        if (index < 0) {
            src.error("palette.unknown", "The theme has no palette '$id'", v)
            return 0
        }
        return index
    }

    private fun readOptions(src: Src, v: JsonValue?, theme: Theme) {
        val options = src.list(v, "'options'") ?: return
        for (item in options.items) {
            val o = src.obj(item, "An option") ?: continue
            src.unknown(o, setOf("id", "label", "default", "choices"), "An option")
            val id = src.text(src.need(o, "id", "An option"), "'id'") ?: continue
            if (!Src.isName(id)) {
                src.error("name.invalid", "'$id' is not a valid name: use letters, digits, '_' and '-', starting with a letter", o["id"])
                continue
            }
            if (theme.optionList.any { it.id == id }) {
                src.error("id.duplicate", "There are two options called '$id'", o["id"])
                continue
            }
            val what = "The option '$id'"
            val choices = ArrayList<Choice>()
            val list = src.list(src.need(o, "choices", what), "'choices'")
            if (list != null) {
                for (c in list.items) {
                    val co = src.obj(c, "A choice of $what") ?: continue
                    src.unknown(co, setOf("id", "label", "set"), "A choice")
                    val choiceId = src.text(src.need(co, "id", "A choice of $what"), "'id'") ?: continue
                    if (choices.any { it.id == choiceId }) {
                        src.error("id.duplicate", "$what has two choices called '$choiceId'", co["id"])
                        continue
                    }
                    var dark: TokenPatch? = null
                    var light: TokenPatch? = null
                    val set = src.obj(co["set"], "'set'")
                    if (set != null) {
                        if (set.has("dark") || set.has("light")) {
                            src.unknown(set, setOf("dark", "light"), "'set'")
                            dark = src.obj(set["dark"], "'dark'")?.let { readSet(src, theme, it) }
                            light = src.obj(set["light"], "'light'")?.let { readSet(src, theme, it) }
                        } else {
                            dark = readSet(src, theme, set)
                            light = dark
                        }
                    }
                    choices.add(Choice(choiceId, src.text(co["label"], "'label'") ?: choiceId, dark, light))
                }
            }
            val default = src.text(src.need(o, "default", what), "'default'")
            if (default != null && choices.none { it.id == default }) {
                src.error("option.default", "$what has no choice '$default' to start with", o["default"])
                continue
            }
            if (default == null || choices.isEmpty()) continue
            theme.optionList.add(OptionDef(id, src.text(o["label"], "'label'") ?: id, default, choices))
        }
    }

    /** The token replacements of a choice: `"color.accent": "#46D9A0"`, `"size.control": 96`. */
    private fun readSet(src: Src, theme: Theme, set: JsonObject): TokenPatch {
        val patch = PatchBuilder()
        for (i in 0 until set.size) {
            val key = set.nameAt(i)
            val dot = key.indexOf('.')
            val group = if (dot > 0) key.substring(0, dot) else ""
            val name = key.substring(dot + 1)
            when {
                group == "color" -> addColor(src, theme, patch, name, set.valueAt(i), set.keyOffsetAt(i))
                group in NUMBER_GROUPS -> {
                    if (key in theme.faultyTokens) {
                        continue
                    } else if (!theme.numbers.containsKey(key)) {
                        src.errorAt("token.unknown", "The theme has no token '$key', so it cannot be replaced here", set.keyOffsetAt(i))
                    } else {
                        val value = src.number(set.valueAt(i), "The token '$key'")
                        if (!value.isNaN()) {
                            patch.numberNames.add(key)
                            patch.numberValues.add(value)
                        }
                    }
                }

                else -> src.errorAt(
                    "token.unknown",
                    "'$key' cannot be replaced by a choice; write a colour as 'color.name' or a number token as 'size.name', 'space.name', 'radius.name' or 'stroke.name'",
                    set.keyOffsetAt(i),
                )
            }
        }
        return patch.build()
    }

    private fun readFonts(src: Src, v: JsonValue?, theme: Theme) {
        val fonts = src.list(v, "'fonts'") ?: return
        for (item in fonts.items) {
            val o = src.obj(item, "A font") ?: continue
            src.unknown(o, setOf("family", "weight", "src"), "A font")
            val family = src.text(src.need(o, "family", "A font"), "'family'")
            val weight = if (o.has("weight")) src.number(o["weight"], "'weight'") else 400.0
            val path = src.text(src.need(o, "src", "A font"), "'src'")
            if (family == null || path == null || weight.isNaN()) continue
            if (!(weight >= 1.0 && weight <= 1000.0 && weight == floor(weight))) {
                src.error("value.range", "'weight' must be a whole number from 1 to 1000", o["weight"])
                continue
            }
            if (theme.fontIndex(family, weight.toInt()) >= 0) {
                src.error("font.duplicate", "The font '$family' with weight ${weight.toInt()} is listed twice", item)
                continue
            }
            val faulty = "font.$family.${weight.toInt()}"
            if (!isSafePath(path)) {
                src.error("file.path", "'$path' is not a path inside the package", o["src"])
                theme.faultyTokens.add(faulty)
                continue
            }
            val bytes = files.bytes(path)
            if (bytes == null) {
                src.error("file.missing", "The package has no file '$path'", o["src"])
                theme.faultyTokens.add(faulty)
                continue
            }
            try {
                theme.fontList.add(FontEntry(family, weight.toInt(), path, FontFile(bytes)))
            } catch (e: FontError) {
                src.error("font.invalid", "'$path' cannot be used as a font: ${e.problem}", o["src"])
                theme.faultyTokens.add(faulty)
            }
        }
    }

    private fun readAssets(theme: Theme) {
        for (path in files.textPaths("assets/")) {
            if (!path.endsWith(".svg")) continue
            SvgReader(SourceFile(path, files.text(path)!!), d) { theme.addPath(it) }.read()?.let { theme.iconMap[path] = it }
                ?: theme.faultyTokens.add("file.$path")
        }
        for (path in files.binaryPaths("assets/")) {
            if (!(path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg"))) continue
            val info = ImageInfo.read(files.bytes(path)!!)
            if (info == null) {
                d.error("image.invalid", "'$path' is not a PNG or JPEG image", null)
                theme.faultyTokens.add("file.$path")
                continue
            }
            theme.imageIndex[path] = theme.imageList.size
            theme.imageList.add(ImageEntry(path, info))
        }
    }

    /** `strings/de.json` holds the German text for each text of the theme: `{ "Outside": "Außen" }`. */
    private fun readStrings(theme: Theme) {
        for (path in files.textPaths("strings/")) {
            if (!path.endsWith(".json")) continue
            val language = path.substring("strings/".length, path.length - ".json".length)
            val doc = document(path, null, null) ?: continue
            val src = Src(doc.file, d)
            val table = HashMap<String, String>()
            for (i in 0 until doc.root.size) src.text(doc.root.valueAt(i), "A translation")?.let { table[doc.root.nameAt(i)] = it }
            theme.stringTables[language] = table
        }
    }

    private fun readScreens(src: Src, root: JsonObject, theme: Theme) {
        val screens = src.list(src.need(root, "screens", "theme.json"), "'screens'") ?: return
        for (item in screens.items) {
            val o = src.obj(item, "A screen class") ?: continue
            src.unknown(o, setOf("id", "when", "reference", "label"), "A screen class")
            val id = src.text(src.need(o, "id", "A screen class"), "'id'") ?: continue
            if (!Src.isName(id)) {
                src.error("name.invalid", "'$id' is not a valid name: use letters, digits, '_' and '-', starting with a letter", o["id"])
                continue
            }
            if (theme.screenList.any { it.id == id }) {
                src.error("id.duplicate", "There are two screen classes called '$id'", o["id"])
                continue
            }
            val what = "The screen class '$id'"
            val whenValue = src.need(o, "when", what)
            val condition = src.text(whenValue, "'when'")
            val reference = src.list(src.need(o, "reference", what), "'reference'")
            var width = Double.NaN
            var height = Double.NaN
            if (reference != null) {
                if (reference.size == 2) {
                    width = src.number(reference[0], "The reference width")
                    height = src.number(reference[1], "The reference height")
                    if (!(width >= 16.0 && width <= 16384.0 && height >= 16.0 && height <= 16384.0)) {
                        if (!width.isNaN() && !height.isNaN()) src.error("value.range", "A reference size must be between 16 and 16384 in each direction", reference)
                        width = Double.NaN
                    }
                } else {
                    src.error("value.type", "'reference' must be a list of two numbers: width and height", reference)
                }
            }
            if (condition == null || whenValue == null || width.isNaN() || height.isNaN()) continue
            try {
                val expr = ExprParser.parse(condition)
                var ok = true
                val checker = ExprChecker(
                    { path ->
                        if (path.text != "aspect" && path.text != "width" && path.text != "height") {
                            src.errorAt("expr.name", "A screen class can only ask about 'aspect', 'width' and 'height', not '${path.text}'", whenValue.offset + 1 + path.offset)
                            ok = false
                        }
                        Kind.NUMBER
                    },
                    { code, problem, offset ->
                        src.errorAt(code, problem, whenValue.offset + 1 + offset)
                        ok = false
                    },
                )
                checker.require(expr, Kind.BOOL, "The condition of a screen class")
                if (ok) theme.screenList.add(ScreenClass(id, expr, width, height))
            } catch (e: ExprSyntaxError) {
                src.errorAt(e.code, e.problem, whenValue.offset + 1 + e.offset)
            }
        }
        if (theme.screenList.isEmpty() && !d.hasErrors) {
            src.error("theme.noScreens", "The theme lists no screen class, so it cannot be shown on any screen", screens)
        }
    }

    private fun readState(src: Src, v: JsonValue?, theme: Theme) {
        val state = src.obj(v, "'state'") ?: return
        for (i in 0 until state.size) {
            val name = state.nameAt(i)
            if (!tokenName(src, name, state.keyOffsetAt(i))) continue
            val what = "The state '$name'"
            val o = src.obj(state.valueAt(i), what) ?: continue
            src.unknown(o, setOf("type", "values", "default", "persist"), what)
            when (src.choice(src.need(o, "type", what), "'type'", STATE_TYPES, -1)) {
                0 -> {
                    val values = ArrayList<String>()
                    val list = src.list(src.need(o, "values", what), "'values'")
                    if (list != null) for (item in list.items) src.text(item, "A value of $what")?.let { values.add(it) }
                    val default = src.text(src.need(o, "default", what), "'default'")
                    if (list == null || default == null) continue
                    if (default !in values) {
                        src.error("state.default", "$what starts with '$default', which is not one of its values", o["default"])
                        continue
                    }
                    theme.stateList.add(StateDef(name, Kind.TEXT, values, default, 0.0))
                }

                1 -> theme.stateList.add(StateDef(name, Kind.BOOL, emptyList(), "", if (src.bool(o["default"], "'default'", false)) 1.0 else 0.0))
                3 -> theme.stateList.add(StateDef(name, Kind.TEXT, emptyList(), src.text(o["default"], "'default'") ?: "", 0.0, free = true))
                2 -> {
                    val default = if (o.has("default")) src.number(o["default"], "'default'") else 0.0
                    if (!default.isNaN()) theme.stateList.add(StateDef(name, Kind.NUMBER, emptyList(), "", default))
                }
            }
        }
    }

    private fun readComponents(theme: Theme) {
        for (path in files.textPaths("components/")) {
            if (!path.endsWith(".json")) continue
            val name = path.substring("components/".length, path.length - ".json".length)
            if (!Src.isName(name)) {
                d.error("name.invalid", "A component file must be named with letters, digits, '_' and '-', starting with a letter", SourceFile(path, ""), -1)
                continue
            }
            val doc = document(path, null, null) ?: continue
            val src = Src(doc.file, d)
            val what = "The component '$name'"
            src.unknown(doc.root, COMPONENT_KEYS, what)
            val params = LinkedHashMap<String, ParamDef>()
            val declared = src.obj(doc.root["params"], "'params'")
            if (declared != null) {
                for (i in 0 until declared.size) {
                    val param = declared.nameAt(i)
                    if (!tokenName(src, param, declared.keyOffsetAt(i))) continue
                    val pw = "The parameter '$param'"
                    val o = src.obj(declared.valueAt(i), pw) ?: continue
                    src.unknown(o, PARAM_KEYS, pw)
                    val typeValue = src.need(o, "type", pw)
                    val typeName = src.text(typeValue, "'type'") ?: continue
                    val type = PARAM_TYPES.indexOf(typeName)
                    if (type < 0) {
                        src.error("param.type", "$pw has the type '$typeName'. This version knows ${PARAM_TYPES.joinToString(", ")}", typeValue)
                        continue
                    }
                    val values = ArrayList<String>()
                    if (type == ParamDef.CHOICE) {
                        src.list(src.need(o, "values", pw), "'values'")?.let { list -> for (item in list.items) src.text(item, "A value of $pw")?.let { values.add(it) } }
                    }
                    val label = src.text(o["label"], "'label'") ?: param
                    params[param] = ParamDef(param, type, o["default"], src.bool(o["optional"], "'optional'", false), label, values)
                }
            }
            val root = src.need(doc.root, "root", what)
            val label = src.text(doc.root["name"], "'name'") ?: name
            val kind = src.text(doc.root["kind"], "'kind'")
            if (kind != null && kind != "module" && kind != "component") {
                src.error("value.choice", "'kind' must be 'module' or 'component', but is '$kind'", doc.root["kind"])
            }
            theme.componentMap[name] = ComponentDef(
                name, doc, params, root, label,
                src.text(doc.root["category"], "'category'") ?: "", src.text(doc.root["description"], "'description'") ?: "", kind == "module",
            )
        }
    }

    private fun readPages(src: Src, root: JsonObject, theme: Theme) {
        val shellValue = root["shell"]
        val shellPath = src.text(shellValue, "'shell'")
        if (shellPath != null) {
            if (isSafePath(shellPath)) theme.shell = document(shellPath, src, shellValue) else src.error("file.path", "'$shellPath' is not a path inside the package", shellValue)
        }
        val pages = src.list(src.need(root, "pages", "theme.json"), "'pages'")
        if (pages != null) {
            for (item in pages.items) {
                val o = src.obj(item, "A page") ?: continue
                src.unknown(o, setOf("id", "src", "variants", "name"), "A page")
                val id = src.text(src.need(o, "id", "A page"), "'id'") ?: continue
                if (!Src.isName(id)) {
                    src.error("name.invalid", "'$id' is not a valid name: use letters, digits, '_' and '-', starting with a letter", o["id"])
                    continue
                }
                if (theme.pageList.any { it.id == id }) {
                    src.error("id.duplicate", "There are two pages called '$id'", o["id"])
                    continue
                }
                val perScreen = HashMap<String, Document>()
                val variants = src.obj(o["variants"], "'variants'")
                if (variants != null) {
                    for (k in 0 until variants.size) {
                        val screen = variants.nameAt(k)
                        if (theme.screenList.none { it.id == screen }) {
                            src.errorAt("screen.unknown", "The theme has no screen class '$screen'", variants.keyOffsetAt(k))
                            continue
                        }
                        pageDocument(src, variants.valueAt(k))?.let { perScreen[screen] = it }
                    }
                }
                val document = pageDocument(src, src.need(o, "src", "The page '$id'"))
                val name = src.text(o["name"], "'name'") ?: (document?.root?.get("name") as? JsonString)?.value ?: id
                theme.pageList.add(PageRef(id, document, perScreen, name))
            }
            if (theme.pageList.isEmpty() && pages.size == 0) src.error("theme.noPages", "The theme lists no page", pages)
        }
        val startValue = root["start"]
        val start = src.text(startValue, "'start'")
        if (start == null) {
            if (theme.pageList.isNotEmpty()) theme.startPage = theme.pageList[0].id
        } else if (theme.page(start) == null) {
            if (pages != null) src.error("page.unknown", "The theme has no page '$start' to start with", startValue)
        } else {
            theme.startPage = start
        }
        readPager(src, root["pager"], theme)
    }

    /** `["home", { "page": "vehicle", "when": "available(vehicle.speed)" }]`; the condition is read with the shell. */
    private fun readPager(src: Src, v: JsonValue?, theme: Theme) {
        val list = src.list(v, "'pager'") ?: return
        for (item in list.items) {
            var name: JsonValue = item
            var condition: JsonValue? = null
            if (item is JsonObject) {
                src.unknown(item, setOf("page", "when"), "A page of the pager")
                name = src.need(item, "page", "A page of the pager") ?: continue
                condition = item["when"]
            }
            val page = src.text(name, "A page of the pager") ?: continue
            if (theme.page(page) == null) {
                src.error("page.unknown", "The theme has no page '$page' to swipe to", name)
            } else if (theme.pagerStops.any { it.page == page }) {
                src.error("pager.duplicate", "The page '$page' is in the pager twice", name)
            } else {
                theme.pagerStops.add(PagerStop(page, condition))
            }
        }
        if (list.size == 1) src.warning("pager.single", "A pager with one page leads nowhere", v)
    }

    private fun pageDocument(src: Src, v: JsonValue?): Document? {
        val path = src.text(v, "The file of a page") ?: return null
        if (!isSafePath(path)) {
            src.error("file.path", "'$path' is not a path inside the package", v)
            return null
        }
        return document(path, src, v)
    }
}
