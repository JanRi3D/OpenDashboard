package org.opendashboard.spike.engine

import kotlin.math.max

/**
 * Layout for free, row and column containers.
 *
 * Number rule under test: every value is a 64-bit floating-point number and only add, subtract,
 * multiply, divide, minimum and maximum are used. These are defined exactly by IEEE 754, so the
 * JVM, Android's runtime and JavaScript must agree bit for bit.
 */
internal class Layout(private val fonts: Array<FontMetrics>) {

    fun run(root: Node, width: Double, height: Double) {
        size(root, width, height, width, height)
        root.x = 0.0
        root.y = 0.0
    }

    /**
     * Decides the size of [n] and places its children inside it.
     *
     * [pw], [ph]: the parent's inner size; NaN on an axis where the parent hugs its content.
     * [fw], [fh]: a size the parent imposes (a share of free space, or stretch); NaN if none.
     */
    private fun size(n: Node, pw: Double, ph: Double, fw: Double, fh: Double) {
        // From here on, NaN in w or h means "hug the content".
        var w = if (!fw.isNaN()) fw else ownSize(n.width, n.left, n.right, pw)
        var h = if (!fh.isNaN()) fh else ownSize(n.height, n.top, n.bottom, ph)
        if (n.kind == KIND_TEXT) {
            if (w.isNaN()) w = n.textWidth
            if (h.isNaN()) h = lineHeightOf(n, fonts[n.fontIndex])
        } else if (n.kind == KIND_LINE) {
            if (w.isNaN()) w = 0.0
            if (h.isNaN()) h = 0.0
        }
        val kids = n.children
        if (kids.isEmpty()) {
            n.w = if (w.isNaN()) 0.0 else w
            n.h = if (h.isNaN()) 0.0 else h
            return
        }
        val pad = n.padding
        val pad2 = pad * 2.0
        val iw = if (w.isNaN()) Double.NaN else max(0.0, w - pad2)
        val ih = if (h.isNaN()) Double.NaN else max(0.0, h - pad2)
        val gaps = n.gap * (kids.size - 1)

        when (n.arrange) {
            ARRANGE_FREE -> {
                var extentX = 0.0
                var extentY = 0.0
                for (c in kids) {
                    size(c, iw, ih, Double.NaN, Double.NaN)
                    extentX = max(extentX, offset(c.left, iw) + c.w + offset(c.right, iw))
                    extentY = max(extentY, offset(c.top, ih) + c.h + offset(c.bottom, ih))
                }
                if (w.isNaN()) w = extentX + pad2
                if (h.isNaN()) h = extentY + pad2
                val innerW = w - pad2
                val innerH = h - pad2
                for (c in kids) {
                    c.x = pad + when {
                        c.left.kind != LEN_NONE -> offset(c.left, innerW)
                        c.right.kind != LEN_NONE -> innerW - offset(c.right, innerW) - c.w
                        else -> 0.0
                    }
                    c.y = pad + when {
                        c.top.kind != LEN_NONE -> offset(c.top, innerH)
                        c.bottom.kind != LEN_NONE -> innerH - offset(c.bottom, innerH) - c.h
                        else -> 0.0
                    }
                }
            }

            ARRANGE_ROW -> {
                val canGrow = !iw.isNaN()
                val canStretch = n.align == ALIGN_STRETCH && !ih.isNaN()
                var used = 0.0
                var weights = 0.0
                var cross = 0.0
                for (c in kids) {
                    if (canGrow && c.grow > 0.0) {
                        weights += c.grow
                        continue
                    }
                    size(c, iw, ih, Double.NaN, if (canStretch && c.height.kind == LEN_NONE) ih else Double.NaN)
                    used += c.w
                    cross = max(cross, c.h)
                }
                if (weights > 0.0) {
                    val free = max(0.0, iw - used - gaps)
                    for (c in kids) {
                        if (c.grow > 0.0) {
                            size(c, iw, ih, free * c.grow / weights, if (canStretch && c.height.kind == LEN_NONE) ih else Double.NaN)
                            used += c.w
                            cross = max(cross, c.h)
                        }
                    }
                }
                if (w.isNaN()) w = used + gaps + pad2
                if (h.isNaN()) h = cross + pad2
                val innerH = h - pad2
                var cursor = pad
                for (c in kids) {
                    c.x = cursor
                    cursor += c.w + n.gap
                    c.y = pad + when (n.align) {
                        ALIGN_CENTER -> (innerH - c.h) / 2.0
                        ALIGN_END -> innerH - c.h
                        else -> 0.0
                    }
                }
            }

            else -> {
                val canGrow = !ih.isNaN()
                val canStretch = n.align == ALIGN_STRETCH && !iw.isNaN()
                var used = 0.0
                var weights = 0.0
                var cross = 0.0
                for (c in kids) {
                    if (canGrow && c.grow > 0.0) {
                        weights += c.grow
                        continue
                    }
                    size(c, iw, ih, if (canStretch && c.width.kind == LEN_NONE) iw else Double.NaN, Double.NaN)
                    used += c.h
                    cross = max(cross, c.w)
                }
                if (weights > 0.0) {
                    val free = max(0.0, ih - used - gaps)
                    for (c in kids) {
                        if (c.grow > 0.0) {
                            size(c, iw, ih, if (canStretch && c.width.kind == LEN_NONE) iw else Double.NaN, free * c.grow / weights)
                            used += c.h
                            cross = max(cross, c.w)
                        }
                    }
                }
                if (h.isNaN()) h = used + gaps + pad2
                if (w.isNaN()) w = cross + pad2
                val innerW = w - pad2
                var cursor = pad
                for (c in kids) {
                    c.y = cursor
                    cursor += c.h + n.gap
                    c.x = pad + when (n.align) {
                        ALIGN_CENTER -> (innerW - c.w) / 2.0
                        ALIGN_END -> innerW - c.w
                        else -> 0.0
                    }
                }
            }
        }
        n.w = w
        n.h = h
    }

    /** The node's own size on one axis, or NaN for "hug". */
    private fun ownSize(size: Len, start: Len, end: Len, parent: Double): Double = when (size.kind) {
        LEN_UNITS -> size.value
        LEN_PERCENT -> if (parent.isNaN()) 0.0 else parent * size.value / 100.0
        LEN_HUG -> Double.NaN
        else ->
            if (start.kind != LEN_NONE && end.kind != LEN_NONE && !parent.isNaN()) {
                max(0.0, parent - offset(start, parent) - offset(end, parent))
            } else {
                Double.NaN
            }
    }

    private fun offset(len: Len, parent: Double): Double = when (len.kind) {
        LEN_UNITS -> len.value
        LEN_PERCENT -> if (parent.isNaN()) 0.0 else parent * len.value / 100.0
        else -> 0.0
    }
}
