package org.opendashboard.spike.toolchain

import kotlinx.serialization.Serializable

// A theme-like document, used to give the JSON readers something realistic to chew on.

@Serializable
data class Doc(
    val formatVersion: Int,
    val id: String,
    val tokens: Map<String, String>,
    val pages: List<Page>,
)

@Serializable
data class Page(val id: String, val nodes: List<Node>)

@Serializable
data class Node(
    val id: String,
    val type: String,
    val box: Box,
    val text: String? = null,
    val opacity: Double = 1.0,
    val visibleWhen: String? = null,
    val children: List<Node> = emptyList(),
)

@Serializable
data class Box(
    val left: Double? = null,
    val top: Double? = null,
    val width: String? = null,
    val height: String? = null,
)

/** Builds a deterministic document of roughly the requested number of nodes. */
fun buildSampleDoc(nodeCount: Int): Doc {
    var n = 0
    fun leaf(): Node {
        val k = n++
        return Node(
            id = "node.$k",
            type = if (k % 3 == 0) "text" else "shape",
            box = Box(left = (k % 97) * 4.5, top = (k % 53) * 7.25, width = "${20 + k % 60}%", height = "hug"),
            text = if (k % 3 == 0) "{{ format(vehicle.speed, '0') }} km/h · Außen" else null,
            opacity = 0.5 + (k % 5) / 10.0,
            visibleWhen = if (k % 4 == 0) "available(vehicle.speed) && state.tab == 'home'" else null,
        )
    }
    val pages = ArrayList<Page>()
    var p = 0
    while (n < nodeCount) {
        val groups = ArrayList<Node>()
        repeat(5) {
            val children = ArrayList<Node>()
            repeat(11) { if (n < nodeCount) children.add(leaf()) }
            val g = n++
            groups.add(Node(id = "group.$g", type = "frame", box = Box(left = 0.0, top = 0.0, width = "100%", height = "100%"), children = children))
        }
        pages.add(Page(id = "page.${p++}", nodes = groups))
    }
    val tokens = LinkedHashMap<String, String>()
    for (t in 0 until 40) tokens["color.token$t"] = "#" + (0x101010 + t * 0x030507).toString(16).padStart(6, '0')
    return Doc(formatVersion = 1, id = "org.opendashboard.spike.sample", tokens = tokens, pages = pages)
}

fun countNodes(doc: Doc): Int {
    fun c(n: Node): Int = 1 + n.children.sumOf { c(it) }
    return doc.pages.sumOf { pg -> pg.nodes.sumOf { c(it) } }
}
