package org.opendashboard.spike.engine

// The miniature's document model. Everything here is filled once when a theme is loaded.

internal const val LEN_NONE = 0
internal const val LEN_UNITS = 1
internal const val LEN_PERCENT = 2
internal const val LEN_HUG = 3

/** One length from the theme: design units, a percentage of the parent, "hug", or not given. */
internal class Len(val kind: Int, val value: Double) {
    companion object {
        val NONE = Len(LEN_NONE, 0.0)
        val HUG = Len(LEN_HUG, 0.0)
    }
}

internal const val KIND_BOX = 0
internal const val KIND_TEXT = 1
internal const val KIND_LINE = 2

internal const val ARRANGE_FREE = 0
internal const val ARRANGE_ROW = 1
internal const val ARRANGE_COLUMN = 2

internal const val ALIGN_START = 0
internal const val ALIGN_CENTER = 1
internal const val ALIGN_END = 2
internal const val ALIGN_STRETCH = 3

/**
 * A text template: literals[0] + value(keys[0]) + literals[1] + ... + literals[keys.size].
 * decimals[i] is the argument of the one formatting function, `fixed`, or -1 for none.
 */
internal class Template(val literals: Array<String>, val keys: Array<String>, val decimals: IntArray)

internal class Node(val id: String) {
    var kind = KIND_BOX
    var arrange = ARRANGE_FREE

    // Box: two of three per axis.
    var left = Len.NONE
    var right = Len.NONE
    var width = Len.NONE
    var top = Len.NONE
    var bottom = Len.NONE
    var height = Len.NONE

    // Inside a row or column.
    var grow = 0.0

    // As a container.
    var gap = 0.0
    var padding = 0.0
    var align = ALIGN_START

    // Paint. Colours are ARGB, 0 means none.
    var fill = 0
    var radius = 0.0
    var strokeColor = 0
    var strokeWidth = 0.0

    // Text.
    var template: Template? = null
    var fontIndex = 0
    var fontSize = 0.0
    var lineHeight = 0.0 // factor of the font size, 0 = the font's own
    var tracking = 0.0 // in em
    var tabular = false
    var textAlign = ALIGN_START
    var color = 0

    var layerName: String? = null
    var children: Array<Node> = NO_NODES

    // Resolved from data.
    var text = ""
    var textWidth = 0.0

    // Layout result, in design units, relative to the parent.
    var x = 0.0
    var y = 0.0
    var w = 0.0
    var h = 0.0

    /** Index of the layer this node is drawn in. */
    var layer = 0

    /** True if this text node's own width follows its content, so a new value can move its neighbours. */
    val hugsWidth: Boolean
        get() = width.kind == LEN_HUG || (width.kind == LEN_NONE && (left.kind == LEN_NONE || right.kind == LEN_NONE))

    companion object {
        val NO_NODES = arrayOf<Node>()
    }
}

internal const val STATUS_OK = 0
internal const val STATUS_UNAVAILABLE = 1

internal class DataValue {
    var status = STATUS_UNAVAILABLE
    var isText = false
    var number = 0.0
    var text = ""
}

internal class ThemeError(message: String) : Exception(message)
