package org.opendashboard.engine.scene

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The drawing operations a painter has to know. A display list is a row of 32-bit integers: an operation's
 * number followed by its arguments.
 *
 * Lengths are in sixty-fourths of a design unit; the painter multiplies them by the scene's scale. Colours are
 * alpha, red, green, blue in one integer, with the opacity of the node and of everything around it already
 * applied. All arithmetic is done before this point, so equal input gives equal integers on every platform,
 * which is what the conformance tests compare.
 */
object Ops {
    /** x y w h colour */
    const val RECT = 1

    /** x y w h topLeft topRight bottomRight bottomLeft colour */
    const val ROUND_RECT = 2

    /** x y w h colour */
    const val ELLIPSE = 3

    /** x y w h topLeft topRight bottomRight bottomLeft width colour. The outline is the middle of the line. */
    const val STROKE_RECT = 4

    /** x y w h width colour. The outline is the middle of the line. */
    const val STROKE_ELLIPSE = 5

    /** x1 y1 x2 y2 width colour */
    const val LINE = 6

    /**
     * font size colour baseline count, then for each glyph: glyph number, character, x.
     * Glyph numbers are for painters that draw outlines, characters for painters that draw characters.
     */
    const val GLYPHS = 7

    /** x y w h topLeft topRight bottomRight bottomLeft. Everything until the matching [CLIP_END] stays inside. */
    const val CLIP = 8
    const val CLIP_END = 9

    /** Number of arguments of [op], or -1 for [GLYPHS], whose length is 5 + 3 × its count. */
    fun argumentCount(op: Int): Int = when (op) {
        RECT, ELLIPSE -> 5
        ROUND_RECT -> 9
        STROKE_RECT -> 10
        STROKE_ELLIPSE, LINE -> 6
        CLIP -> 8
        CLIP_END -> 0
        else -> -1
    }
}

/**
 * The display list of one layer. A layer is a part of the scene that a painter can keep and redraw on its own:
 * the shell's background, each part of the shell, the page's background, each part of the page.
 *
 * The arrays are kept from frame to frame, so a running clock creates no objects.
 */
class Layer internal constructor(
    /** The id of the node the layer shows. */
    val id: String,
    internal val node: SceneNode,
    /** Only the node's own drawing; its children have layers of their own. */
    internal val ownOnly: Boolean,
) {
    /** The operations; only the first [size] entries count. */
    var ops: IntArray = IntArray(64)
        private set
    var size: Int = 0
        private set

    /** Whether the layer differs from the frame before. */
    var changed: Boolean = true
        internal set

    private var previous = IntArray(64)
    private var previousSize = 0

    internal fun begin() {
        val keep = previous
        previous = ops
        previousSize = size
        ops = keep
        size = 0
    }

    internal fun add(v: Int) {
        if (size == ops.size) ops = ops.copyOf(size * 2)
        ops[size++] = v
    }

    internal fun end() {
        var same = size == previousSize
        var i = 0
        while (same && i < size) {
            if (ops[i] != previous[i]) same = false
            i++
        }
        changed = !same
    }

    internal fun copyOps(): IntArray = ops.copyOf(size)
}

/** What [Scene.update] produced: the layers from back to front. The scene reuses this object. */
class Frame internal constructor(val layers: Array<Layer>) {
    /** All layers as one array: the number of layers, then each layer's length and operations. */
    fun flat(): IntArray {
        var n = 1
        for (l in layers) n += 1 + l.size
        val out = IntArray(n)
        out[0] = layers.size
        var p = 1
        for (l in layers) {
            out[p++] = l.size
            l.copyOps().copyInto(out, p)
            p += l.size
        }
        return out
    }

    /** A quick 32-bit fingerprint (FNV-1a) of [flat] and the layers' ids. */
    fun fingerprint(): Int {
        var h = -2128831035
        for (v in flat()) h = (h xor v) * 16777619
        for (l in layers) for (c in l.id) h = (h xor c.code) * 16777619
        return h
    }
}

/** Writes nodes as drawing operations. */
internal class Emitter {
    private lateinit var out: Layer

    fun emit(layer: Layer) {
        out = layer
        layer.begin()
        val n = layer.node
        if (n.shown) {
            var alpha = 1.0
            var p = n.parent
            while (p != null) {
                alpha *= p.curOpacity
                p = p.parent
            }
            if (layer.ownOnly) own(n, alpha * n.curOpacity) else tree(n, alpha)
        }
        layer.end()
    }

    private fun tree(n: SceneNode, parentAlpha: Double) {
        if (!n.visibleSelf) return
        val alpha = parentAlpha * n.curOpacity
        if (!(alpha > 0.0)) return
        own(n, alpha)
        if (n.children.isEmpty()) return
        if (n.clip) {
            out.add(Ops.CLIP)
            box(n.absX, n.absY, n.w, n.h)
            radii(n, n.w, n.h, 0.0)
        }
        for (c in n.children) tree(c, alpha)
        if (n.clip) out.add(Ops.CLIP_END)
    }

    private fun own(n: SceneNode, alpha: Double) {
        when (n.type) {
            SceneNode.FRAME -> rect(n, alpha)
            SceneNode.SHAPE -> when (n.shape) {
                SceneNode.SHAPE_ELLIPSE -> ellipse(n, alpha)
                SceneNode.SHAPE_LINE -> {
                    val c = fade(n.curStroke, alpha)
                    if (visible(c) && n.strokeWidth > 0.0) {
                        out.add(Ops.LINE)
                        out.add(q(n.absX))
                        out.add(q(n.absY))
                        out.add(q(n.absX + n.w))
                        out.add(q(n.absY + n.h))
                        out.add(q(n.strokeWidth))
                        out.add(c)
                    }
                }

                else -> rect(n, alpha)
            }

            SceneNode.PROGRESS -> {
                filled(n, n.w, fade(n.curTrack, alpha))
                val w = n.w * n.curValue
                if (w > 0.0) filled(n, w, fade(n.curFill, alpha))
            }

            SceneNode.TEXT -> text(n, alpha)
        }
    }

    private fun rect(n: SceneNode, alpha: Double) {
        filled(n, n.w, fade(n.curFill, alpha))
        val c = fade(n.curStroke, alpha)
        val sw = n.strokeWidth
        if (!visible(c) || !(sw > 0.0)) return
        // The line lies inside the box, so a border never makes a node larger.
        out.add(Ops.STROKE_RECT)
        box(n.absX + sw / 2.0, n.absY + sw / 2.0, max(0.0, n.w - sw), max(0.0, n.h - sw))
        radii(n, n.w, n.h, sw / 2.0)
        out.add(q(sw))
        out.add(c)
    }

    private fun filled(n: SceneNode, w: Double, color: Int) {
        if (!visible(color) || !(w > 0.0) || !(n.h > 0.0)) return
        if (n.radiusTL > 0.0 || n.radiusTR > 0.0 || n.radiusBR > 0.0 || n.radiusBL > 0.0) {
            out.add(Ops.ROUND_RECT)
            box(n.absX, n.absY, w, n.h)
            radii(n, w, n.h, 0.0)
        } else {
            out.add(Ops.RECT)
            box(n.absX, n.absY, w, n.h)
        }
        out.add(color)
    }

    private fun ellipse(n: SceneNode, alpha: Double) {
        val fill = fade(n.curFill, alpha)
        if (visible(fill)) {
            out.add(Ops.ELLIPSE)
            box(n.absX, n.absY, n.w, n.h)
            out.add(fill)
        }
        val c = fade(n.curStroke, alpha)
        val sw = n.strokeWidth
        if (visible(c) && sw > 0.0) {
            out.add(Ops.STROKE_ELLIPSE)
            box(n.absX + sw / 2.0, n.absY + sw / 2.0, max(0.0, n.w - sw), max(0.0, n.h - sw))
            out.add(q(sw))
            out.add(c)
        }
    }

    private fun text(n: SceneNode, alpha: Double) {
        val block = n.block ?: return
        val style = n.style ?: return
        val c = fade(n.curColor, alpha)
        if (!visible(c)) return
        for (line in 0 until block.lineCount) {
            val first = block.lineStart[line]
            val end = block.lineStart[line + 1]
            var count = 0
            for (i in first until end) if (block.codePoints[i] != 0x20) count++
            if (count == 0) continue
            val room = n.w - block.lineWidth[line]
            val originX = n.absX + when (n.textAlign) {
                SceneNode.ALIGN_CENTER -> room / 2.0
                SceneNode.ALIGN_END -> room
                else -> 0.0
            }
            out.add(Ops.GLYPHS)
            out.add(n.fontIndex)
            out.add(q(style.size))
            out.add(c)
            out.add(q(n.absY + block.firstBaseline + line * block.lineHeight))
            out.add(count)
            for (i in first until end) {
                // A space draws nothing.
                if (block.codePoints[i] == 0x20) continue
                out.add(block.glyphs[i])
                out.add(block.codePoints[i])
                out.add(q(originX + block.x[i]))
            }
        }
    }

    private fun box(x: Double, y: Double, w: Double, h: Double) {
        out.add(q(x))
        out.add(q(y))
        out.add(q(w))
        out.add(q(h))
    }

    /** The corners, never larger than half the box, and reduced by [inset] for a line inside the edge. */
    private fun radii(n: SceneNode, w: Double, h: Double, inset: Double) {
        val most = min(w, h) / 2.0
        out.add(q(max(0.0, min(n.radiusTL, most) - inset)))
        out.add(q(max(0.0, min(n.radiusTR, most) - inset)))
        out.add(q(max(0.0, min(n.radiusBR, most) - inset)))
        out.add(q(max(0.0, min(n.radiusBL, most) - inset)))
    }

    private fun visible(color: Int): Boolean = (color ushr 24) != 0

    private fun fade(color: Int, alpha: Double): Int = org.opendashboard.engine.theme.Colors.withOpacity(color, alpha)

    companion object {
        /** Design units to the whole numbers of the display list. */
        fun q(v: Double): Int = floor(v * 64.0 + 0.5).toInt()
    }
}
