package org.opendashboard.spike.engine

/**
 * Generates the large fixtures. Run once; the resulting files are the input on every platform,
 * so all of them read exactly the same bytes.
 *
 * Shape: the root holds [layers] layers. Below them, containers of mixed arrangement down to depth 8.
 * Exactly [texts] leaves are text; four in ten of those show a data value.
 */
internal class FixtureGen(seed: Int, private val total: Int, private val layers: Int, private val texts: Int) {
    private var state = seed
    private var counter = 0

    private class G(val depth: Int) {
        val kids = ArrayList<G>()
        var isText = false
        var index = 0
    }

    private fun next(bound: Int): Int {
        state = state * 1103515245 + 12345
        return ((state ushr 16) and 0x7FFF) % bound
    }

    private fun pick(vararg options: String): String = options[next(options.size)]

    fun generate(): String {
        val root = G(0)
        val budget = total - 1 - layers
        for (i in 0 until layers) {
            val layer = G(1)
            root.kids.add(layer)
            fill(layer, budget / layers + (if (i < budget % layers) 1 else 0))
        }
        val leaves = ArrayList<G>()
        collectLeaves(root, leaves)
        require(leaves.size >= texts) { "only ${leaves.size} leaves for $texts texts" }
        // Spread the text nodes evenly over the leaves.
        for (i in 0 until texts) leaves[(i.toLong() * leaves.size / texts).toInt()].isText = true

        val sb = StringBuilder()
        sb.append("{\n  \"format\": 0,\n  \"fonts\": [\"sans-200\", \"sans-300\", \"sans-400\"],\n  \"tokens\": {\n")
        sb.append("    \"color.bg\": \"#05070A\",\n    \"color.surface\": \"#B314181F\",\n    \"color.raised\": \"#CC1D232D\",\n")
        sb.append("    \"color.line\": \"#2A313C\",\n    \"color.text\": \"#FFFFFF\",\n    \"color.muted\": \"#8A94A6\",\n")
        sb.append("    \"color.accent\": \"#4DA3FF\",\n    \"accent\": \"{color.accent}\",\n")
        sb.append("    \"space.s\": 4,\n    \"space.m\": 8,\n    \"space.l\": 12,\n    \"radius.card\": 10\n  },\n  \"root\": ")
        write(sb, root, null, 0)
        sb.append("\n}\n")
        return sb.toString()
    }

    /** Creates [budget] descendants below [parent]. */
    private fun fill(parent: G, budget: Int) {
        if (budget <= 0) return
        val depth = parent.depth + 1
        if (depth >= 8) {
            repeat(budget) { parent.kids.add(G(depth)) }
            return
        }
        val k = minOf(budget, 2 + next(5))
        val rest = budget - k
        val shares = IntArray(k)
        if (next(4) == 0) {
            // Now and then one child takes most of it, which makes deep branches.
            val big = next(k)
            shares[big] = rest * 3 / 4
            val other = rest - shares[big]
            for (i in 0 until other) shares[next(k)]++
        } else {
            for (i in 0 until rest) shares[next(k)]++
        }
        for (i in 0 until k) {
            val child = G(depth)
            parent.kids.add(child)
            fill(child, shares[i])
        }
    }

    private fun collectLeaves(g: G, out: ArrayList<G>) {
        if (g.kids.isEmpty() && g.depth > 1) out.add(g)
        for (c in g.kids) collectLeaves(c, out)
    }

    private fun write(sb: StringBuilder, g: G, parentArrange: String?, indent: Int) {
        val pad = "  ".repeat(indent + 1)
        val props = ArrayList<String>()
        g.index = counter++
        props.add("\"id\": \"n${g.index}\"")
        var arrange: String? = null
        when {
            g.depth == 0 -> props.add("\"fill\": \"{color.bg}\"")

            g.depth == 1 -> {
                props.add("\"layer\": \"L${g.index}\"")
                props.add("\"left\": 0, \"right\": 0, \"top\": 0, \"bottom\": 0")
                arrange = "free"
            }

            g.kids.isNotEmpty() -> {
                arrange = pick("free", "row", "column", "row", "column")
                box(props, parentArrange, container = true)
                if (arrange != "free") {
                    props.add("\"arrange\": \"$arrange\"")
                    props.add("\"gap\": ${pick("\"{space.s}\"", "\"{space.m}\"", "6", "2.5")}")
                    props.add("\"align\": \"${pick("start", "center", "end", "stretch", "stretch")}\"")
                }
                props.add("\"padding\": ${pick("\"{space.m}\"", "\"{space.l}\"", "6", "0")}")
                if (next(3) != 0) {
                    props.add("\"fill\": \"${pick("{color.surface}", "{color.raised}")}\"")
                    if (next(2) == 0) props.add("\"radius\": ${pick("\"{radius.card}\"", "6", "4.5")}")
                }
            }

            g.isText -> text(props, parentArrange, g.index)

            next(5) == 0 -> {
                props.add("\"type\": \"line\"")
                if (parentArrange == "free") {
                    props.add("\"left\": \"${next(60)}%\", \"top\": \"${next(90)}%\", \"width\": \"${10 + next(30)}%\", \"height\": 0")
                } else if (parentArrange == "row") {
                    props.add("\"width\": 0, \"height\": ${12 + next(30)}")
                } else {
                    props.add("\"height\": 0, \"width\": ${20 + next(80)}")
                }
                props.add("\"stroke\": \"{color.line}\", \"strokeWidth\": ${pick("1", "2", "1.5")}")
            }

            else -> {
                box(props, parentArrange, container = false)
                props.add("\"fill\": \"${pick("{color.raised}", "{accent}", "{color.line}")}\"")
                if (next(2) == 0) props.add("\"radius\": ${pick("3", "6", "\"{radius.card}\"")}")
            }
        }
        sb.append("{ ").append(props.joinToString(", "))
        if (g.kids.isNotEmpty()) {
            sb.append(",\n").append(pad).append("\"children\": [\n")
            for (i in g.kids.indices) {
                sb.append(pad).append("  ")
                write(sb, g.kids[i], arrange ?: "free", indent + 2)
                if (i < g.kids.size - 1) sb.append(',')
                sb.append('\n')
            }
            sb.append(pad).append("]\n").append("  ".repeat(indent)).append('}')
        } else {
            sb.append(" }")
        }
    }

    /** Position and size, in the vocabulary the parent's arrangement allows. */
    private fun box(props: ArrayList<String>, parentArrange: String?, container: Boolean) {
        when (parentArrange) {
            "free" -> {
                when (next(4)) {
                    0 -> props.add("\"left\": \"${next(55)}%\", \"width\": \"${25 + next(20)}%\"")
                    1 -> props.add("\"left\": ${next(40) * 8}, \"right\": ${next(40) * 8}")
                    2 -> props.add("\"right\": \"${next(40)}%\", \"width\": ${if (container) 240 + next(30) * 8 else 24 + next(12) * 8}")
                    else -> props.add("\"left\": \"${next(50)}.5%\", \"width\": ${if (container) "\"hug\"" else "${16 + next(20) * 4}"}")
                }
                when (next(4)) {
                    0 -> props.add("\"top\": \"${next(55)}%\", \"height\": \"${25 + next(20)}%\"")
                    1 -> props.add("\"top\": ${next(20) * 8}, \"bottom\": ${next(20) * 8}")
                    2 -> props.add("\"bottom\": \"${next(40)}%\", \"height\": ${if (container) 120 + next(20) * 8 else 12 + next(8) * 4}")
                    else -> props.add("\"top\": \"${next(50)}.25%\", \"height\": ${if (container) "\"hug\"" else "${8 + next(10) * 4}"}")
                }
            }

            "row" -> {
                when (next(4)) {
                    0 -> props.add("\"grow\": ${1 + next(3)}")
                    1 -> props.add("\"width\": \"${12 + next(20)}%\"")
                    2 -> props.add("\"width\": ${if (container) 120 + next(20) * 8 else 16 + next(12) * 4}")
                    else -> props.add(if (container) "\"width\": \"hug\"" else "\"width\": ${10 + next(30)}.5")
                }
                when (next(3)) {
                    0 -> props.add("\"height\": ${if (container) 80 + next(20) * 8 else 8 + next(10) * 4}")
                    1 -> props.add("\"height\": \"${40 + next(50)}%\"")
                    else -> if (!container) props.add("\"height\": ${6 + next(20)}")
                }
            }

            else -> {
                when (next(4)) {
                    0 -> props.add("\"grow\": ${1 + next(3)}")
                    1 -> props.add("\"height\": \"${12 + next(20)}%\"")
                    2 -> props.add("\"height\": ${if (container) 60 + next(20) * 8 else 8 + next(10) * 4}")
                    else -> props.add(if (container) "\"height\": \"hug\"" else "\"height\": ${6 + next(20)}.5")
                }
                when (next(3)) {
                    0 -> props.add("\"width\": ${if (container) 160 + next(20) * 8 else 16 + next(12) * 4}")
                    1 -> props.add("\"width\": \"${40 + next(50)}%\"")
                    else -> if (!container) props.add("\"width\": ${10 + next(40)}")
                }
            }
        }
    }

    private fun text(props: ArrayList<String>, parentArrange: String?, index: Int) {
        props.add("\"type\": \"text\"")
        val bound = index % 5 < 2
        val tabular = bound && index % 2 == 0
        val content = when {
            tabular -> "{k${next(10)}|fixed:${next(2)}}"
            bound -> "${pick("Range", "Trip", "Avg", "Out")} {k${10 + next(10)}|fixed:1} ${pick("km", "kWh", "min")}"
            else -> pick("RANGE", "FUEL", "Inside", "Night Drive", "Navigation", "12 min to destination", "Tyre pressure", "km/h", "Auto", "Recirculation")
        }
        props.add("\"text\": \"$content\"")
        props.add("\"font\": \"${pick("sans-200", "sans-300", "sans-400")}\"")
        props.add("\"size\": ${pick("18", "20", "24", "24", "44", "88")}")
        if (tabular) {
            props.add("\"digits\": \"tabular\", \"tracking\": -0.02")
        } else if (next(4) == 0) {
            props.add("\"tracking\": 0.12")
        }
        props.add("\"color\": \"${pick("{color.text}", "{color.muted}", "{accent}")}\"")
        if (parentArrange == "free") {
            props.add("\"left\": \"${next(70)}%\", \"top\": \"${next(80)}%\"")
        }
        // Tabular values keep their width; the others hug, except some with a fixed width and alignment.
        if (!tabular && next(4) == 0) {
            props.add("\"width\": ${120 + next(20) * 8}, \"textAlign\": \"${pick("center", "end")}\"")
        }
    }
}
