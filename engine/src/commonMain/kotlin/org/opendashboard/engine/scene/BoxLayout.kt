package org.opendashboard.engine.scene

import org.opendashboard.engine.layout.TextLayouter
import org.opendashboard.engine.vector.VectorIcon
import kotlin.math.max

/**
 * Gives every node its box (theme format 6.1 and 6.2).
 *
 * One pass from the root down: a node first learns what its parent offers, sizes its children, and then,
 * if it hugs its content, takes its size from them. Where a child's size depends on a size its parent only
 * knows afterwards (a bar that spans a column whose width comes from a text), that child is sized a second
 * time. Nested like that over many levels, second times would multiply, so a run has a budget: once it is
 * used up, the remaining nodes keep their first size. A sensible theme never comes near it; a hostile one
 * gets a wrong layout instead of a frozen screen.
 *
 * Number rule: 64-bit floating point, and only add, subtract, multiply, divide, minimum and maximum.
 * These are defined exactly, so every runtime computes the same boxes bit for bit.
 */
internal class BoxLayout(private val layouter: TextLayouter) {
    // Results of the measure functions, read by size() right after they return.
    private var outW = 0.0
    private var outH = 0.0
    private var calls = 0
    private var budget = 0

    /** The last run stopped sizing nodes a second time because its budget was used up. */
    val budgetUsedUp: Boolean get() = calls >= budget

    /** [nodeCount] is the number of nodes of the scene; it sets the budget. */
    fun run(root: SceneNode, width: Double, height: Double, nodeCount: Int) {
        calls = 0
        budget = 1000 + nodeCount * 20
        size(root, width, height, width, height, true, true)
        root.x = 0.0
        root.y = 0.0
        position(root, 0.0, 0.0)
    }

    /** Puts the nodes at their places again after something was scrolled. No size changes by that. */
    fun place(root: SceneNode) = position(root, 0.0, 0.0)

    private fun position(n: SceneNode, parentX: Double, parentY: Double) {
        n.absX = parentX + n.x
        n.absY = parentY + n.y
        val x = if (n.scrollsX) n.absX - n.scroll else n.absX
        val y = if (n.scrollsX) n.absY else n.absY - n.scroll
        for (c in n.children) if (c.visibleSelf) position(c, x, y)
    }

    /**
     * Decides the size of [n] and places its children inside it.
     *
     * [pw], [ph]: the inner size of the parent; NaN on an axis where the parent hugs its content.
     * [fw], [fh]: a size the parent imposes (a share of free room, a stretch, a grid cell); NaN if none.
     * [freeX], [freeY]: the node is placed by its own box on that axis, not by a row, column or grid.
     */
    private fun size(n: SceneNode, pw: Double, ph: Double, fw: Double, fh: Double, freeX: Boolean, freeY: Boolean) {
        calls++
        // From here on NaN in w or h means "hug the content".
        var w = if (!fw.isNaN()) fw else own(n, SceneNode.WIDTH, SceneNode.LEFT, SceneNode.RIGHT, pw, freeX)
        var h = if (!fh.isNaN()) fh else own(n, SceneNode.HEIGHT, SceneNode.TOP, SceneNode.BOTTOM, ph, freeY)
        if (n.aspect > 0.0) {
            if (!w.isNaN() && h.isNaN()) h = w / n.aspect else if (w.isNaN() && !h.isNaN()) w = h * n.aspect
        }
        if (!w.isNaN()) w = clamp(w, n.minWidth, n.maxWidth)
        if (!h.isNaN()) h = clamp(h, n.minHeight, n.maxHeight)

        when (n.type) {
            SceneNode.TEXT, SceneNode.INPUT -> {
                val style = n.style
                val block = n.block
                if (style == null || block == null) {
                    if (w.isNaN()) w = 0.0
                    if (h.isNaN()) h = 0.0
                    n.baseline = h
                } else {
                    val limit = if (!w.isNaN()) w else if (n.maxWidth < SceneNode.NO_LIMIT) n.maxWidth else TextLayouter.UNBOUNDED
                    if (n.laidOutLimit != limit || n.laidOutText != n.curText) {
                        layouter.layout(n.curText, style, limit, n.maxLines, n.ellipsis, block)
                        n.laidOutText = n.curText
                        n.laidOutLimit = limit
                    }
                    if (w.isNaN()) w = clamp(block.width, n.minWidth, n.maxWidth)
                    if (h.isNaN()) h = hugHeight(n, w, block.height)
                    n.baseline = block.firstBaseline
                }
            }

            SceneNode.FRAME, SceneNode.REPEAT, SceneNode.SCROLL -> {
                val padX = n.padLeft + n.padRight
                val padY = n.padTop + n.padBottom
                val scrolls = n.type == SceneNode.SCROLL
                // Content that scrolls may be as long as it likes.
                val iw = if (w.isNaN() || (scrolls && n.scrollsX)) Double.NaN else max(0.0, w - padX)
                val ih = if (h.isNaN() || (scrolls && !n.scrollsX)) Double.NaN else max(0.0, h - padY)
                when (n.layout) {
                    SceneNode.LAYOUT_ROW -> measureFlow(n, true, iw, ih)
                    SceneNode.LAYOUT_COLUMN -> measureFlow(n, false, iw, ih)
                    SceneNode.LAYOUT_GRID -> measureGrid(n, iw)
                    else -> measureFree(n, iw, ih)
                }
                if (w.isNaN()) w = clamp(outW + padX, n.minWidth, n.maxWidth)
                if (h.isNaN()) h = hugHeight(n, w, outH + padY)
                var innerW = max(0.0, w - padX)
                var innerH = max(0.0, h - padY)
                if (scrolls) {
                    if (n.scrollsX) {
                        n.scrollMax = max(0.0, outW - innerW)
                        innerW = max(innerW, outW)
                    } else {
                        n.scrollMax = max(0.0, outH - innerH)
                        innerH = max(innerH, outH)
                    }
                    if (n.scroll > n.scrollMax) n.scroll = n.scrollMax
                }
                when (n.layout) {
                    SceneNode.LAYOUT_ROW -> placeFlow(n, true, innerW, innerH)
                    SceneNode.LAYOUT_COLUMN -> placeFlow(n, false, innerW, innerH)
                    SceneNode.LAYOUT_GRID -> placeGrid(n, innerW)
                    else -> placeFree(n, innerW, innerH, iw.isNaN(), ih.isNaN())
                }
                n.baseline = h
                for (c in n.children) {
                    if (c.visibleSelf) {
                        n.baseline = c.y + c.baseline
                        break
                    }
                }
            }

            SceneNode.USE, SceneNode.SLOT, SceneNode.PAGE_HOST -> {
                // A holder has one child, which fills it; a holder without a size takes the child's.
                val c = if (n.children.isNotEmpty() && n.children[0].visibleSelf) n.children[0] else null
                if (c == null) {
                    if (w.isNaN()) w = 0.0
                    if (h.isNaN()) h = 0.0
                    n.baseline = h
                } else {
                    size(c, w, h, w, h, true, true)
                    if (w.isNaN()) w = clamp(c.w, n.minWidth, n.maxWidth)
                    if (h.isNaN()) h = hugHeight(n, w, c.h)
                    c.x = 0.0
                    c.y = 0.0
                    n.baseline = c.baseline
                }
            }

            SceneNode.ICON -> {
                val icon = n.curPicture as? VectorIcon
                val side = n.iconSize
                if (w.isNaN() && h.isNaN()) {
                    w = clamp(if (side > 0.0) side else icon?.width ?: 0.0, n.minWidth, n.maxWidth)
                    h = clamp(if (side > 0.0) side else icon?.height ?: 0.0, n.minHeight, n.maxHeight)
                } else if (w.isNaN()) {
                    w = if (side > 0.0) side else h
                } else if (h.isNaN()) {
                    h = if (side > 0.0) side else w
                }
                n.baseline = h
            }

            else -> {
                if (w.isNaN()) w = 0.0
                if (h.isNaN()) h = 0.0
                n.baseline = h
            }
        }
        n.w = w
        n.h = h
    }

    /** The node's own wish for its size on one axis; NaN for "hug". */
    private fun own(n: SceneNode, size: Int, start: Int, end: Int, parent: Double, free: Boolean): Double {
        when (n.lenKind[size]) {
            SceneNode.LEN_UNITS -> return n.len[size]
            SceneNode.LEN_PERCENT -> return if (parent.isNaN()) 0.0 else parent * n.len[size] / 100.0
            SceneNode.LEN_HUG -> return Double.NaN
        }
        if (free && !parent.isNaN()) {
            if (n.lenKind[start] != SceneNode.LEN_NONE && n.lenKind[end] != SceneNode.LEN_NONE) {
                return max(0.0, parent - offset(n, start, parent) - offset(n, end, parent))
            }
            // A node without content of its own and without a size fills the room it is given.
            if (fills(n, size)) return parent
        }
        return if (fills(n, size)) 0.0 else Double.NaN
    }

    /** Whether [n] has no content to take the size of this axis from, so that it takes the room there is. */
    private fun fills(n: SceneNode, size: Int): Boolean =
        (n.type == SceneNode.SHAPE || n.type == SceneNode.PROGRESS || n.type == SceneNode.PAGE_HOST || n.type == SceneNode.IMAGE ||
            n.type == SceneNode.GAUGE || (n.type == SceneNode.INPUT && size == SceneNode.WIDTH)) && !givenByAspect(n, size)

    /** Whether `aspect` decides this axis: the height, unless only the height is given. */
    private fun givenByAspect(n: SceneNode, size: Int): Boolean {
        if (!(n.aspect > 0.0) || n.lenKind[size] != SceneNode.LEN_NONE) return false
        if (size == SceneNode.HEIGHT) return true
        val height = n.lenKind[SceneNode.HEIGHT]
        return height != SceneNode.LEN_NONE && height != SceneNode.LEN_HUG
    }

    /** The height of a node that hugs in both directions. */
    private fun hugHeight(n: SceneNode, w: Double, content: Double): Double =
        clamp(if (n.aspect > 0.0) w / n.aspect else content, n.minHeight, n.maxHeight)

    private fun offset(n: SceneNode, index: Int, parent: Double): Double = when (n.lenKind[index]) {
        SceneNode.LEN_UNITS -> n.len[index]
        SceneNode.LEN_PERCENT -> if (parent.isNaN()) 0.0 else parent * n.len[index] / 100.0
        else -> 0.0
    }

    private fun clamp(v: Double, low: Double, high: Double): Double = if (v > high) max(low, high) else if (v < low) low else v

    // ---------------------------------------------------------------- free

    private fun measureFree(n: SceneNode, iw: Double, ih: Double) {
        var extentX = 0.0
        var extentY = 0.0
        for (c in n.children) {
            if (!c.visibleSelf) continue
            size(c, iw, ih, Double.NaN, Double.NaN, true, true)
            extentX = max(extentX, extent(c, SceneNode.LEFT, SceneNode.RIGHT, SceneNode.CENTER_X, c.w, iw))
            extentY = max(extentY, extent(c, SceneNode.TOP, SceneNode.BOTTOM, SceneNode.CENTER_Y, c.h, ih))
        }
        outW = extentX
        outH = extentY
    }

    /** The room a child needs in a parent that hugs: its size plus its distances from the edges. */
    private fun extent(c: SceneNode, start: Int, end: Int, centre: Int, size: Double, parent: Double): Double {
        if (c.lenKind[centre] != SceneNode.LEN_NONE) {
            val shift = offset(c, centre, parent)
            return size + 2.0 * (if (shift < 0.0) -shift else shift)
        }
        return offset(c, start, parent) + size + offset(c, end, parent)
    }

    private fun placeFree(n: SceneNode, innerW: Double, innerH: Double, huggedW: Boolean, huggedH: Boolean) {
        for (c in n.children) {
            if (!c.visibleSelf) continue
            // The parent's size was not known when this child was sized, and the child's size depends on it.
            if (calls < budget && (huggedW && dependsOnParent(c, SceneNode.WIDTH, SceneNode.LEFT, SceneNode.RIGHT)) ||
                calls < budget && (huggedH && dependsOnParent(c, SceneNode.HEIGHT, SceneNode.TOP, SceneNode.BOTTOM))
            ) {
                size(c, innerW, innerH, Double.NaN, Double.NaN, true, true)
            }
            val k = c.lenKind
            c.x = n.padLeft + when {
                k[SceneNode.LEFT] != SceneNode.LEN_NONE -> offset(c, SceneNode.LEFT, innerW)
                k[SceneNode.RIGHT] != SceneNode.LEN_NONE -> innerW - offset(c, SceneNode.RIGHT, innerW) - c.w
                k[SceneNode.CENTER_X] != SceneNode.LEN_NONE -> (innerW - c.w) / 2.0 + offset(c, SceneNode.CENTER_X, innerW)
                else -> 0.0
            }
            c.y = n.padTop + when {
                k[SceneNode.TOP] != SceneNode.LEN_NONE -> offset(c, SceneNode.TOP, innerH)
                k[SceneNode.BOTTOM] != SceneNode.LEN_NONE -> innerH - offset(c, SceneNode.BOTTOM, innerH) - c.h
                k[SceneNode.CENTER_Y] != SceneNode.LEN_NONE -> (innerH - c.h) / 2.0 + offset(c, SceneNode.CENTER_Y, innerH)
                else -> 0.0
            }
        }
    }

    private fun dependsOnParent(c: SceneNode, size: Int, start: Int, end: Int): Boolean = when (c.lenKind[size]) {
        SceneNode.LEN_PERCENT -> true
        SceneNode.LEN_NONE -> fills(c, size) || (c.lenKind[start] != SceneNode.LEN_NONE && c.lenKind[end] != SceneNode.LEN_NONE)
        else -> false
    }

    // ---------------------------------------------------------------- row and column

    private fun measureFlow(n: SceneNode, row: Boolean, iw: Double, ih: Double) {
        val mainRoom = if (row) iw else ih
        val crossRoom = if (row) ih else iw
        var used = 0.0
        var cross = 0.0
        var weights = 0.0
        var count = 0
        for (c in n.children) {
            if (!c.visibleSelf) continue
            count++
            if (c.grow > 0.0 && !mainRoom.isNaN()) {
                weights += c.grow
                continue
            }
            sizeInFlow(n, c, row, iw, ih, Double.NaN, crossRoom)
            used += if (row) c.w else c.h
            cross = max(cross, if (row) c.h else c.w)
        }
        val gaps = if (count > 1) n.gap * (count - 1) else 0.0
        if (weights > 0.0) {
            // What is left over is shared out by weight.
            val room = max(0.0, mainRoom - used - gaps)
            for (c in n.children) {
                if (!c.visibleSelf || !(c.grow > 0.0)) continue
                sizeInFlow(n, c, row, iw, ih, room * c.grow / weights, crossRoom)
                used += if (row) c.w else c.h
                cross = max(cross, if (row) c.h else c.w)
            }
        }
        if (row && n.align == SceneNode.ALIGN_BASELINE) {
            var above = 0.0
            var below = 0.0
            for (c in n.children) {
                if (!c.visibleSelf) continue
                above = max(above, c.baseline)
                below = max(below, c.h - c.baseline)
            }
            cross = above + below
        }
        if (row) {
            outW = used + gaps
            outH = cross
        } else {
            outW = cross
            outH = used + gaps
        }
    }

    private fun stretches(n: SceneNode, c: SceneNode, row: Boolean): Boolean {
        val size = if (row) SceneNode.HEIGHT else SceneNode.WIDTH
        return c.lenKind[size] == SceneNode.LEN_NONE && !givenByAspect(c, size) && (n.align == SceneNode.ALIGN_STRETCH || fills(c, size))
    }

    private fun sizeInFlow(n: SceneNode, c: SceneNode, row: Boolean, iw: Double, ih: Double, main: Double, crossRoom: Double) {
        val cross = if (stretches(n, c, row) && !crossRoom.isNaN()) crossRoom else Double.NaN
        if (row) size(c, iw, ih, main, cross, false, false) else size(c, iw, ih, cross, main, false, false)
    }

    private fun placeFlow(n: SceneNode, row: Boolean, innerW: Double, innerH: Double) {
        val innerMain = if (row) innerW else innerH
        val innerCross = if (row) innerH else innerW
        var used = 0.0
        var count = 0
        var above = 0.0
        for (c in n.children) {
            if (!c.visibleSelf) continue
            // A child that spans the cross direction, sized before that size was known.
            if (calls < budget && stretches(n, c, row) && (if (row) c.h else c.w) != innerCross) {
                val main = if (c.grow > 0.0) (if (row) c.w else c.h) else Double.NaN
                sizeInFlow(n, c, row, innerW, innerH, main, innerCross)
            }
            used += if (row) c.w else c.h
            count++
            above = max(above, c.baseline)
        }
        var gap = n.gap
        val gaps = if (count > 1) gap * (count - 1) else 0.0
        var cursor = if (row) n.padLeft else n.padTop
        when (n.justify) {
            SceneNode.ALIGN_CENTER -> cursor += (innerMain - used - gaps) / 2.0
            SceneNode.ALIGN_END -> cursor += innerMain - used - gaps
            SceneNode.JUSTIFY_BETWEEN -> if (count > 1) gap = max(gap, (innerMain - used) / (count - 1))
        }
        val crossStart = if (row) n.padTop else n.padLeft
        for (c in n.children) {
            if (!c.visibleSelf) continue
            val size = if (row) c.h else c.w
            val crossAt = crossStart + when (n.align) {
                SceneNode.ALIGN_CENTER -> (innerCross - size) / 2.0
                SceneNode.ALIGN_END -> innerCross - size
                SceneNode.ALIGN_BASELINE -> above - c.baseline
                else -> 0.0
            }
            if (row) {
                c.x = cursor
                c.y = crossAt
                cursor += c.w + gap
            } else {
                c.y = cursor
                c.x = crossAt
                cursor += c.h + gap
            }
        }
    }

    // ---------------------------------------------------------------- grid

    private fun measureGrid(n: SceneNode, iw: Double) {
        val k = n.columns
        var cell = 0.0
        if (!iw.isNaN()) {
            cell = max(0.0, (iw - n.columnGap * (k - 1)) / k)
        } else if (calls < budget) {
            // A grid that hugs makes every column as wide as its widest child.
            for (c in n.children) {
                if (!c.visibleSelf) continue
                size(c, Double.NaN, Double.NaN, Double.NaN, Double.NaN, false, false)
                cell = max(cell, c.w)
            }
        }
        var i = 0
        var rowHeight = 0.0
        var total = 0.0
        var rows = 0
        for (c in n.children) {
            if (!c.visibleSelf) continue
            val spans = c.lenKind[SceneNode.WIDTH] == SceneNode.LEN_NONE && !givenByAspect(c, SceneNode.WIDTH)
            size(c, cell, Double.NaN, if (spans) cell else Double.NaN, Double.NaN, false, false)
            rowHeight = max(rowHeight, c.h)
            i++
            if (i % k == 0) {
                total += rowHeight
                rows++
                rowHeight = 0.0
            }
        }
        if (i % k != 0) {
            total += rowHeight
            rows++
        }
        outW = cell * k + n.columnGap * (k - 1)
        outH = total + (if (rows > 1) n.rowGap * (rows - 1) else 0.0)
    }

    private fun placeGrid(n: SceneNode, innerW: Double) {
        val k = n.columns
        val cell = max(0.0, (innerW - n.columnGap * (k - 1)) / k)
        var y = n.padTop
        var i = 0
        val kids = n.children
        while (i < kids.size) {
            // One row: up to k visible children.
            var rowHeight = 0.0
            var inRow = 0
            var end = i
            while (end < kids.size && inRow < k) {
                val c = kids[end++]
                if (!c.visibleSelf) continue
                rowHeight = max(rowHeight, c.h)
                inRow++
            }
            var column = 0
            for (j in i until end) {
                val c = kids[j]
                if (!c.visibleSelf) continue
                c.x = n.padLeft + column * (cell + n.columnGap)
                c.y = y
                column++
            }
            if (inRow > 0) y += rowHeight + n.rowGap
            i = end
        }
    }
}
