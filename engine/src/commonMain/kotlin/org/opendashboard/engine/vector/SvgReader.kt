package org.opendashboard.engine.vector

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.SourceFile
import kotlin.math.sqrt

/** One outline of an icon with the way it is painted. The colour comes from the node that shows the icon. */
class IconPart internal constructor(
    /** Index into [org.opendashboard.engine.theme.Theme.paths]. */
    val path: Int,
    val filled: Boolean,
    val evenOdd: Boolean,
    val fillOpacity: Double,
    /** 0 for no line. In units of the icon. */
    val strokeWidth: Double,
    /** 0 butt, 1 round, 2 square. */
    val cap: Int,
    /** 0 miter, 1 round, 2 bevel. */
    val join: Int,
    val strokeOpacity: Double,
)

/** A vector icon from the package. Its coordinates start at 0, 0 and end at [width], [height]. */
class VectorIcon internal constructor(val path: String, val width: Double, val height: Double, val parts: List<IconPart>)

/**
 * Reads the part of SVG that icons need: paths and basic shapes, fills, lines and transforms. Everything else
 * is reported and left out. Scripts, links, style sheets and embedded images have no effect by construction,
 * because nothing here knows them.
 */
internal class SvgReader(private val file: SourceFile, private val d: Diagnostics, private val addPath: (PathData) -> Int) {
    private class Look(
        var fill: Boolean = true,
        var evenOdd: Boolean = false,
        var fillOpacity: Double = 1.0,
        var stroke: Boolean = false,
        var strokeWidth: Double = 1.0,
        var strokeOpacity: Double = 1.0,
        var opacity: Double = 1.0,
        var cap: Int = 0,
        var join: Int = 0,
        var m: DoubleArray = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0),
    ) {
        fun copy() = Look(fill, evenOdd, fillOpacity, stroke, strokeWidth, strokeOpacity, opacity, cap, join, m.copyOf())
    }

    private val s = file.text
    private var i = 0
    private val parts = ArrayList<IconPart>()
    private val names = ArrayList<String>()
    private val looks = ArrayList<Look>()
    private var skipDepth = 0
    private var width = 0.0
    private var height = 0.0
    private var failed = false

    private fun error(message: String, at: Int) {
        d.error("icon.invalid", message, file, at)
        failed = true
    }

    private fun warn(message: String, at: Int) = d.warning("icon.ignored", message, file, at)

    fun read(): VectorIcon? {
        if (s.length > MAX_LENGTH) {
            error("An icon cannot have more than $MAX_LENGTH characters", 0)
            return null
        }
        while (i < s.length && !failed) {
            val open = s.indexOf('<', i)
            if (open < 0) break
            i = open + 1
            when {
                s.startsWith("!--", i) -> jump("-->", open)
                s.startsWith("![CDATA[", i) -> jump("]]>", open)
                s.startsWith("?", i) -> jump("?>", open)
                s.startsWith("!", i) -> jump(">", open)
                s.startsWith("/", i) -> {
                    i++
                    val name = name()
                    val close = s.indexOf('>', i)
                    if (close < 0 || names.isEmpty() || names[names.size - 1] != name) {
                        error("The closing tag '$name' does not fit here", open)
                    } else {
                        i = close + 1
                        leave()
                    }
                }

                else -> element(open)
            }
        }
        if (failed) return null
        if (names.isNotEmpty()) {
            error("The element '${names[names.size - 1]}' is not closed", s.length)
            return null
        }
        if (!(width > 0.0 && height > 0.0)) {
            error("The icon has no size; the 'svg' element needs a 'viewBox', or 'width' and 'height'", 0)
            return null
        }
        if (parts.isEmpty()) d.warning("icon.empty", "The icon contains nothing that can be drawn", file, 0)
        return VectorIcon(file.path, width, height, parts)
    }

    private fun jump(end: String, from: Int) {
        val at = s.indexOf(end, i)
        if (at < 0) error("This part of the file has no end", from) else i = at + end.length
    }

    private fun leave() {
        names.removeAt(names.size - 1)
        looks.removeAt(looks.size - 1)
        if (skipDepth > 0) skipDepth--
    }

    private fun isNameChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == ':' || c == '-' || c == '_' || c == '.'

    private fun name(): String {
        val start = i
        while (i < s.length && isNameChar(s[i])) i++
        return s.substring(start, i)
    }

    private fun space() {
        while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
    }

    private fun element(open: Int) {
        val tag = name()
        if (tag.isEmpty()) return error("A tag has no name", open)
        val attributes = HashMap<String, String>()
        val places = HashMap<String, Int>()
        var closed = false
        while (true) {
            space()
            if (i >= s.length) return error("The tag '$tag' has no end", open)
            if (s[i] == '>') {
                i++
                break
            }
            if (s.startsWith("/>", i)) {
                i += 2
                closed = true
                break
            }
            val key = name()
            space()
            if (key.isEmpty() || i >= s.length || s[i] != '=') return error("The tag '$tag' is damaged", i.coerceAtMost(s.length))
            i++
            space()
            if (i >= s.length || (s[i] != '"' && s[i] != '\'')) return error("The value of '$key' must stand in quotes", i.coerceAtMost(s.length))
            val end = s.indexOf(s[i], i + 1)
            if (end < 0) return error("The value of '$key' has no end", i)
            attributes[key] = s.substring(i + 1, end)
            places[key] = i + 1
            i = end + 1
        }
        if (names.size >= MAX_DEPTH) return error("Elements are nested too deeply", open)
        val look = if (looks.isEmpty()) Look() else looks[looks.size - 1].copy()
        style(look, attributes, places)
        names.add(tag)
        looks.add(look)
        if (skipDepth > 0) {
            skipDepth++
        } else if (names.size == 1) {
            if (tag != "svg") return error("The file is not an SVG drawing", open)
            size(attributes, open)
            // The viewBox may start elsewhere; the icon's own coordinates always start at 0.
        } else {
            draw(tag, attributes, places, look, open)
        }
        if (closed && !failed) leave()
    }

    private fun size(a: Map<String, String>, at: Int) {
        val box = a["viewBox"]?.let { numbers(it) }
        if (box != null) {
            if (box.size != 4 || !(box[2] > 0.0) || !(box[3] > 0.0)) return error("'viewBox' needs four numbers: x, y, width, height", at)
            width = box[2]
            height = box[3]
            looks[0].m = multiply(looks[0].m, doubleArrayOf(1.0, 0.0, 0.0, 1.0, -box[0], -box[1]))
        } else {
            width = length(a["width"])
            height = length(a["height"])
        }
        if (width > 100_000.0 || height > 100_000.0) error("The icon is too large", at)
    }

    /** `24`, `24px`; a percentage has no meaning here. */
    private fun length(v: String?): Double {
        if (v == null) return 0.0
        val t = if (v.endsWith("px")) v.substring(0, v.length - 2) else v
        return t.trim().toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0
    }

    private fun numbers(v: String): List<Double>? {
        val out = ArrayList<Double>()
        for (part in v.split(' ', ',', '\n', '\r', '\t')) {
            if (part.isEmpty()) continue
            val x = part.toDoubleOrNull() ?: return null
            if (x.isNaN() || x.isInfinite()) return null
            out.add(x)
        }
        return out
    }

    private fun style(look: Look, a: Map<String, String>, places: Map<String, Int>) {
        for (key in STYLED) a[key]?.let { property(look, key, it.trim()) }
        val inline = a["style"]
        if (inline != null) {
            for (rule in inline.split(';')) {
                val colon = rule.indexOf(':')
                if (colon > 0) property(look, rule.substring(0, colon).trim(), rule.substring(colon + 1).trim())
            }
        }
        a["opacity"]?.let { look.opacity *= fraction(it) }
        a["transform"]?.let { transform(look, it, places["transform"] ?: 0) }
        if (a.containsKey("class")) warn("Style sheets are not read, so 'class' has no effect", places["class"] ?: 0)
    }

    private fun property(look: Look, key: String, v: String) {
        when (key) {
            "fill" -> if (v != "inherit") look.fill = v != "none" && v != "transparent"
            "stroke" -> if (v != "inherit") look.stroke = v != "none" && v != "transparent"
            "fill-rule" -> look.evenOdd = v == "evenodd"
            "fill-opacity" -> look.fillOpacity = fraction(v)
            "stroke-opacity" -> look.strokeOpacity = fraction(v)
            "stroke-width" -> look.strokeWidth = length(v)
            "stroke-linecap" -> look.cap = if (v == "round") 1 else if (v == "square") 2 else 0
            "stroke-linejoin" -> look.join = if (v == "round") 1 else if (v == "bevel") 2 else 0
        }
    }

    private fun fraction(v: String): Double {
        val x = (if (v.endsWith("%")) v.substring(0, v.length - 1).toDoubleOrNull()?.div(100.0) else v.toDoubleOrNull()) ?: return 1.0
        return if (x.isNaN() || x > 1.0) 1.0 else if (x < 0.0) 0.0 else x
    }

    private fun multiply(p: DoubleArray, q: DoubleArray) = doubleArrayOf(
        p[0] * q[0] + p[2] * q[1], p[1] * q[0] + p[3] * q[1],
        p[0] * q[2] + p[2] * q[3], p[1] * q[2] + p[3] * q[3],
        p[0] * q[4] + p[2] * q[5] + p[4], p[1] * q[4] + p[3] * q[5] + p[5],
    )

    private fun transform(look: Look, text: String, at: Int) {
        var p = 0
        while (p < text.length) {
            val open = text.indexOf('(', p)
            if (open < 0) break
            val close = text.indexOf(')', open)
            val kind = text.substring(p, open).trim(' ', ',', '\n', '\r', '\t')
            val v = if (close < 0) null else numbers(text.substring(open + 1, close))
            if (v == null || v.isEmpty()) return error("The transform cannot be read", at + p)
            val m: DoubleArray? = when (kind) {
                "matrix" -> if (v.size == 6) v.toDoubleArray() else null
                "translate" -> doubleArrayOf(1.0, 0.0, 0.0, 1.0, v[0], if (v.size > 1) v[1] else 0.0)
                "scale" -> doubleArrayOf(v[0], 0.0, 0.0, if (v.size > 1) v[1] else v[0], 0.0, 0.0)
                "rotate" -> {
                    val angle = v[0] * Trig.PI / 180.0
                    val c = Trig.cos(angle)
                    val sn = Trig.sin(angle)
                    val r = doubleArrayOf(c, sn, -sn, c, 0.0, 0.0)
                    if (v.size == 3) {
                        multiply(multiply(doubleArrayOf(1.0, 0.0, 0.0, 1.0, v[1], v[2]), r), doubleArrayOf(1.0, 0.0, 0.0, 1.0, -v[1], -v[2]))
                    } else {
                        r
                    }
                }

                else -> null
            }
            if (m == null) return error("The transform '$kind' is not supported; use translate, scale, rotate or matrix", at + p)
            look.m = multiply(look.m, m)
            p = close + 1
        }
    }

    private fun draw(tag: String, a: Map<String, String>, places: Map<String, Int>, look: Look, at: Int) {
        fun v(name: String): Double = length(a[name])
        val b = PathBuilder()
        val m = look.m
        b.a = m[0]
        b.b = m[1]
        b.c = m[2]
        b.d = m[3]
        b.e = m[4]
        b.f = m[5]
        var closedShape = true
        when (tag) {
            "g" -> return
            "title", "desc", "metadata", "defs" -> {
                skipDepth = 1
                return
            }

            "path" -> {
                val data = a["d"] ?: return
                try {
                    PathParser(data, b).parse()
                } catch (e: PathError) {
                    return error(e.problem, (places["d"] ?: at) + e.offset)
                }
            }

            "rect" -> {
                val w = v("width")
                val h = v("height")
                if (!(w > 0.0 && h > 0.0)) return
                var rx = if (a.containsKey("rx")) v("rx") else v("ry")
                var ry = if (a.containsKey("ry")) v("ry") else rx
                if (rx > w / 2.0) rx = w / 2.0
                if (ry > h / 2.0) ry = h / 2.0
                b.rect(v("x"), v("y"), w, h, rx, ry)
            }

            "circle" -> if (v("r") > 0.0) b.ellipse(v("cx"), v("cy"), v("r"), v("r")) else return
            "ellipse" -> if (v("rx") > 0.0 && v("ry") > 0.0) b.ellipse(v("cx"), v("cy"), v("rx"), v("ry")) else return
            "line" -> {
                b.move(v("x1"), v("y1"))
                b.line(v("x2"), v("y2"))
                closedShape = false
            }

            "polyline", "polygon" -> {
                val p = a["points"]?.let { numbers(it) }
                if (p == null || p.size < 4) return error("'points' needs at least two points", places["points"] ?: at)
                b.move(p[0], p[1])
                for (k in 1 until p.size / 2) b.line(p[2 * k], p[2 * k + 1])
                if (tag == "polygon") b.close()
            }

            else -> {
                warn("The element '$tag' is not supported in icons and is left out", at)
                skipDepth = 1
                return
            }
        }
        if (parts.size >= MAX_PARTS) return error("An icon cannot have more than $MAX_PARTS parts", at)
        val det = m[0] * m[3] - m[1] * m[2]
        val scale = sqrt(if (det < 0.0) -det else det)
        val fill = look.fill && closedShape && look.fillOpacity * look.opacity > 0.0
        val line = if (look.stroke && look.strokeOpacity * look.opacity > 0.0) look.strokeWidth * scale else 0.0
        if (!fill && !(line > 0.0)) return
        parts.add(IconPart(addPath(b.build()), fill, look.evenOdd, look.fillOpacity * look.opacity, line, look.cap, look.join, look.strokeOpacity * look.opacity))
    }

    private companion object {
        const val MAX_LENGTH = 200_000
        const val MAX_DEPTH = 32
        const val MAX_PARTS = 200
        val STYLED = arrayOf(
            "fill", "stroke", "fill-rule", "fill-opacity", "stroke-opacity", "stroke-width", "stroke-linecap", "stroke-linejoin",
        )
    }
}
