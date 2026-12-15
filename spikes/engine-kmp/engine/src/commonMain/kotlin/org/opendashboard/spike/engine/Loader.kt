package org.opendashboard.spike.engine

/**
 * Turns a parsed theme document into the node tree, resolving token references on the way.
 * No validation messages and no migration: the spike leaves both out.
 */
internal class Loader(private val tokens: Map<String, Any?>, private val fontNames: List<String>) {
    var nodeCount = 0
        private set

    fun node(raw: Any?): Node {
        val m = raw as? Map<*, *> ?: throw ThemeError("a node must be an object")
        nodeCount++
        val n = Node(m["id"] as? String ?: "n$nodeCount")
        n.kind = when (val t = m["type"]) {
            null, "box" -> KIND_BOX
            "text" -> KIND_TEXT
            "line" -> KIND_LINE
            else -> throw ThemeError("${n.id}: unknown type '$t'")
        }
        n.arrange = when (val a = m["arrange"]) {
            null, "free" -> ARRANGE_FREE
            "row" -> ARRANGE_ROW
            "column" -> ARRANGE_COLUMN
            else -> throw ThemeError("${n.id}: unknown arrangement '$a'")
        }
        n.left = len(m["left"], n)
        n.right = len(m["right"], n)
        n.width = len(m["width"], n)
        n.top = len(m["top"], n)
        n.bottom = len(m["bottom"], n)
        n.height = len(m["height"], n)
        if (n.left.kind != LEN_NONE && n.right.kind != LEN_NONE && n.width.kind != LEN_NONE) {
            throw ThemeError("${n.id}: left, right and width are all given; two of three are allowed")
        }
        if (n.top.kind != LEN_NONE && n.bottom.kind != LEN_NONE && n.height.kind != LEN_NONE) {
            throw ThemeError("${n.id}: top, bottom and height are all given; two of three are allowed")
        }
        n.grow = number(m["grow"], 0.0, n)
        n.gap = number(m["gap"], 0.0, n)
        n.padding = number(m["padding"], 0.0, n)
        n.align = align(m["align"], n)
        n.fill = color(m["fill"], n)
        n.radius = number(m["radius"], 0.0, n)
        n.strokeColor = color(m["stroke"], n)
        n.strokeWidth = number(m["strokeWidth"], 0.0, n)
        n.layerName = m["layer"] as? String
        if (n.kind == KIND_TEXT) {
            n.template = template(m["text"] as? String ?: "")
            val font = resolve(m["font"]) as? String ?: throw ThemeError("${n.id}: text needs a font")
            n.fontIndex = fontNames.indexOf(font)
            if (n.fontIndex < 0) throw ThemeError("${n.id}: unknown font '$font'")
            n.fontSize = number(m["size"], 16.0, n)
            n.lineHeight = number(m["lineHeight"], 0.0, n)
            n.tracking = number(m["tracking"], 0.0, n)
            n.tabular = resolve(m["digits"]) == "tabular"
            n.textAlign = align(m["textAlign"], n)
            n.color = color(m["color"] ?: "#FFFFFF", n)
        }
        val kids = m["children"] as? List<*>
        if (kids != null && kids.isNotEmpty()) {
            n.children = Array(kids.size) { node(kids[it]) }
        }
        return n
    }

    /** Follows "{token.name}" references, at most eight deep. */
    private fun resolve(v: Any?): Any? {
        var cur = v
        var depth = 0
        while (cur is String && cur.length > 2 && cur[0] == '{' && cur[cur.length - 1] == '}') {
            val name = cur.substring(1, cur.length - 1)
            if (!tokens.containsKey(name)) throw ThemeError("unknown token '$name'")
            if (++depth > 8) throw ThemeError("token '$name' refers to itself")
            cur = tokens[name]
        }
        return cur
    }

    private fun number(raw: Any?, default: Double, n: Node): Double = when (val v = resolve(raw)) {
        null -> default
        is Double -> v
        else -> throw ThemeError("${n.id}: expected a number, found '$v'")
    }

    private fun len(raw: Any?, n: Node): Len = when (val v = resolve(raw)) {
        null -> Len.NONE
        is Double -> Len(LEN_UNITS, v)
        "hug" -> Len.HUG
        is String ->
            if (v.endsWith("%")) {
                Len(LEN_PERCENT, v.substring(0, v.length - 1).toDoubleOrNull() ?: throw ThemeError("${n.id}: bad percentage '$v'"))
            } else {
                throw ThemeError("${n.id}: bad length '$v'")
            }
        else -> throw ThemeError("${n.id}: bad length '$v'")
    }

    private fun align(raw: Any?, n: Node): Int = when (val v = resolve(raw)) {
        null, "start" -> ALIGN_START
        "center" -> ALIGN_CENTER
        "end" -> ALIGN_END
        "stretch" -> ALIGN_STRETCH
        else -> throw ThemeError("${n.id}: unknown alignment '$v'")
    }

    /** "#RRGGBB" or "#AARRGGBB". */
    private fun color(raw: Any?, n: Node): Int {
        val v = resolve(raw) ?: return 0
        if (v !is String || v.isEmpty() || v[0] != '#' || (v.length != 7 && v.length != 9)) {
            throw ThemeError("${n.id}: bad colour '$v'")
        }
        var c = 0
        for (i in 1 until v.length) {
            val ch = v[i]
            val d = when (ch) {
                in '0'..'9' -> ch - '0'
                in 'a'..'f' -> ch - 'a' + 10
                in 'A'..'F' -> ch - 'A' + 10
                else -> throw ThemeError("${n.id}: bad colour '$v'")
            }
            c = (c shl 4) or d
        }
        return if (v.length == 7) c or (0xFF shl 24) else c
    }

    /** "Speed {vehicle.speed|fixed:0} km/h": text with data keys in braces. */
    private fun template(s: String): Template {
        val literals = ArrayList<String>()
        val keys = ArrayList<String>()
        val decimals = ArrayList<Int>()
        var from = 0
        while (true) {
            val open = s.indexOf('{', from)
            val close = if (open < 0) -1 else s.indexOf('}', open)
            if (open < 0 || close < 0) break
            literals.add(s.substring(from, open))
            val inner = s.substring(open + 1, close)
            val bar = inner.indexOf('|')
            if (bar < 0) {
                keys.add(inner)
                decimals.add(-1)
            } else {
                keys.add(inner.substring(0, bar))
                val fn = inner.substring(bar + 1)
                if (!fn.startsWith("fixed:")) throw ThemeError("unknown formatting function '$fn'")
                decimals.add(fn.substring(6).toIntOrNull() ?: throw ThemeError("bad argument in '$fn'"))
            }
            from = close + 1
        }
        literals.add(s.substring(from))
        return Template(literals.toTypedArray(), keys.toTypedArray(), decimals.toIntArray())
    }
}
