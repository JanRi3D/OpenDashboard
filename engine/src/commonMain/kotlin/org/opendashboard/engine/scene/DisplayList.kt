package org.opendashboard.engine.scene

import org.opendashboard.engine.theme.Colors
import org.opendashboard.engine.theme.ImageEntry
import org.opendashboard.engine.vector.VectorIcon
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The drawing operations a painter has to know. A display list is a row of 32-bit integers: an operation's
 * number followed by its arguments.
 *
 * Lengths are in sixty-fourths of a design unit; the painter multiplies them by the scene's scale. Angles are in
 * sixty-fourths of a degree, 0 at the top and clockwise. Factors are in 1/65536. Colours are alpha, red, green,
 * blue in one integer, with the opacity of the node and of everything around it already applied. All arithmetic
 * is done before this point, so equal input gives equal integers on every platform, which is what the
 * conformance tests compare.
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

    /**
     * moveX moveY factor angle pivotX pivotY. Until the matching [POP] everything is moved, and scaled and turned
     * about the pivot: first scaled, then turned, then moved.
     */
    const val PUSH = 10
    const val POP = 11

    /** x y w h start sweep width cap colour. The box is that of the line's middle. Caps: 0 butt, 1 round, 2 square. */
    const val ARC = 12

    /** path x y factorX factorY evenOdd colour. The path is an index into the theme's paths. */
    const val PATH = 13

    /** path x y factorX factorY width cap join colour. Joins: 0 miter, 1 round, 2 bevel. The width is not scaled. */
    const val STROKE_PATH = 14

    /**
     * source number x y w h, then the visible part: x y w h topLeft topRight bottomRight bottomLeft, then alpha
     * (0 to 255). Source 0 is a picture of the theme, 1 a picture of the host with the number the host gave it.
     */
    const val IMAGE = 15

    /** x y w h topLeft topRight bottomRight bottomLeft blur colour. The box is already moved by the shadow's offset. */
    const val SHADOW = 16

    /**
     * radial x1 y1 x2 y2 count, then for each stop: place (1/65536) and colour. Replaces the colour of the next
     * operation. A radial one has its middle at 1 and reaches x2 in the horizontal, y2 in the vertical direction.
     */
    const val GRADIENT = 17

    /** Number of arguments of [op], or -1 for [GLYPHS] and [GRADIENT], whose length depends on a count. */
    fun argumentCount(op: Int): Int = when (op) {
        RECT, ELLIPSE -> 5
        ROUND_RECT -> 9
        STROKE_RECT, SHADOW -> 10
        STROKE_ELLIPSE, LINE, PUSH -> 6
        CLIP -> 8
        CLIP_END, POP -> 0
        ARC, STROKE_PATH -> 9
        PATH -> 7
        IMAGE -> 15
        else -> -1
    }

    /** Number of arguments of the operation that starts at [at] in [ops]. */
    fun argumentCount(ops: IntArray, at: Int): Int = when (ops[at]) {
        GLYPHS -> 5 + 3 * ops[at + 5]
        GRADIENT -> 6 + 2 * ops[at + 6]
        else -> argumentCount(ops[at])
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
internal class Emitter(private val images: List<ImageEntry>) {
    private lateinit var out: Layer

    // The visible part of the scroll region being written; what lies far outside it is left out.
    private var cull = false
    private var cullLeft = 0.0
    private var cullTop = 0.0
    private var cullRight = 0.0
    private var cullBottom = 0.0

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
            if (alpha > 0.0) {
                val pushed = pushAround(n.parent)
                if (layer.ownOnly) {
                    if (n.transformed) push(n)
                    own(n, alpha * n.curOpacity)
                    if (n.transformed) out.add(Ops.POP)
                } else {
                    tree(n, alpha)
                }
                for (i in 0 until pushed) out.add(Ops.POP)
            }
        }
        layer.end()
    }

    /** The transforms of the nodes around a layer, from the outermost inwards. */
    private fun pushAround(n: SceneNode?): Int {
        if (n == null) return 0
        val count = pushAround(n.parent)
        if (!n.transformed) return count
        push(n)
        return count + 1
    }

    private fun push(n: SceneNode) {
        out.add(Ops.PUSH)
        out.add(q(n.curMoveX))
        out.add(q(n.curMoveY))
        out.add(factor(n.curScale))
        out.add(q(n.curRotate))
        out.add(q(n.absX + n.w * n.pivotX))
        out.add(q(n.absY + n.h * n.pivotY))
    }

    private fun tree(n: SceneNode, parentAlpha: Double) {
        if (!n.visibleSelf) return
        val alpha = parentAlpha * n.curOpacity
        if (!(alpha > 0.0)) return
        if (cull && (n.absX > cullRight || n.absY > cullBottom || n.absX + n.w < cullLeft || n.absY + n.h < cullTop)) return
        val moved = n.transformed
        if (moved) push(n)
        own(n, alpha)
        if (n.children.isNotEmpty()) {
            if (n.clip) {
                out.add(Ops.CLIP)
                box(n.absX, n.absY, n.w, n.h)
                radii(n, n.w, n.h, 0.0)
            }
            if (n.type == SceneNode.SCROLL && !cull) {
                cull = true
                cullLeft = n.absX - MARGIN
                cullTop = n.absY - MARGIN
                cullRight = n.absX + n.w + MARGIN
                cullBottom = n.absY + n.h + MARGIN
                for (c in n.children) tree(c, alpha)
                cull = false
            } else {
                for (c in n.children) tree(c, alpha)
            }
            if (n.clip) out.add(Ops.CLIP_END)
        }
        if (moved) out.add(Ops.POP)
    }

    private fun own(n: SceneNode, alpha: Double) {
        when (n.type) {
            SceneNode.FRAME, SceneNode.REPEAT, SceneNode.SCROLL -> {
                shadow(n, alpha)
                rect(n, alpha)
            }

            SceneNode.SHAPE -> shape(n, alpha)
            SceneNode.PROGRESS -> progress(n, alpha)
            SceneNode.TEXT -> text(n, n.curColor, alpha)
            SceneNode.INPUT -> text(n, n.curColor, alpha)
            SceneNode.ICON, SceneNode.IMAGE -> picture(n, alpha)
            SceneNode.GAUGE -> {
                val sweep = n.endAngle - n.startAngle
                arc(n, n.startAngle, sweep, n.thickness, fade(n.curTrack, alpha))
                if (n.curValue > 0.0) arc(n, n.startAngle, sweep * n.curValue, n.thickness, fade(n.curFill, alpha))
            }
        }
    }

    private fun shape(n: SceneNode, alpha: Double) {
        when (n.shape) {
            SceneNode.SHAPE_ELLIPSE -> {
                shadow(n, alpha)
                ellipse(n, alpha)
            }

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

            SceneNode.SHAPE_ARC -> arc(n, n.startAngle, n.endAngle - n.startAngle, n.strokeWidth, fade(n.curStroke, alpha))
            SceneNode.SHAPE_PATH -> {
                if (n.path < 0) return
                val sx = if (n.pathWidth > 0.0) n.w / n.pathWidth else 1.0
                val sy = if (n.pathHeight > 0.0) n.h / n.pathHeight else 1.0
                val fill = fade(n.curFill, alpha)
                if (visible(fill)) {
                    gradient(n, n.absX, n.absY, n.w, n.h, alpha)
                    path(n.path, n.absX, n.absY, sx, sy, false, fill)
                }
                val line = fade(n.curStroke, alpha)
                if (visible(line) && n.strokeWidth > 0.0) linePath(n.path, n.absX, n.absY, sx, sy, n.strokeWidth, n.strokeCap, n.strokeJoin, line)
            }

            else -> {
                shadow(n, alpha)
                rect(n, alpha)
            }
        }
    }

    private fun path(index: Int, x: Double, y: Double, sx: Double, sy: Double, evenOdd: Boolean, color: Int) {
        out.add(Ops.PATH)
        out.add(index)
        out.add(q(x))
        out.add(q(y))
        out.add(factor(sx))
        out.add(factor(sy))
        out.add(if (evenOdd) 1 else 0)
        out.add(color)
    }

    private fun linePath(index: Int, x: Double, y: Double, sx: Double, sy: Double, width: Double, cap: Int, join: Int, color: Int) {
        out.add(Ops.STROKE_PATH)
        out.add(index)
        out.add(q(x))
        out.add(q(y))
        out.add(factor(sx))
        out.add(factor(sy))
        out.add(q(width))
        out.add(cap)
        out.add(join)
        out.add(color)
    }

    private fun arc(n: SceneNode, start: Double, sweep: Double, width: Double, color: Int) {
        if (!visible(color) || !(width > 0.0) || sweep == 0.0) return
        out.add(Ops.ARC)
        // The line lies inside the box.
        box(n.absX + width / 2.0, n.absY + width / 2.0, max(0.0, n.w - width), max(0.0, n.h - width))
        out.add(q(start))
        out.add(q(sweep))
        out.add(q(width))
        out.add(n.strokeCap)
        out.add(color)
    }

    private fun progress(n: SceneNode, alpha: Double) {
        filled(n, n.absX, n.absY, n.w, n.h, fade(n.curTrack, alpha))
        val fill = fade(n.curFill, alpha)
        val w = n.w * n.curValue
        val h = n.h * n.curValue
        when (n.direction) {
            SceneNode.TO_LEFT -> filled(n, n.absX + n.w - w, n.absY, w, n.h, fill)
            SceneNode.UP -> filled(n, n.absX, n.absY + n.h - h, n.w, h, fill)
            SceneNode.DOWN -> filled(n, n.absX, n.absY, n.w, h, fill)
            else -> filled(n, n.absX, n.absY, w, n.h, fill)
        }
    }

    private fun picture(n: SceneNode, alpha: Double) {
        when (val p = n.curPicture ?: n.placeholder ?: return) {
            is VectorIcon -> {
                val color = fade(n.curColor, alpha)
                if (!visible(color) || !(n.w > 0.0) || !(n.h > 0.0)) return
                val s = min(n.w / p.width, n.h / p.height)
                val x = n.absX + (n.w - p.width * s) / 2.0
                val y = n.absY + (n.h - p.height * s) / 2.0
                for (part in p.parts) {
                    if (part.filled) path(part.path, x, y, s, s, part.evenOdd, fade(color, part.fillOpacity))
                    if (part.strokeWidth > 0.0) linePath(part.path, x, y, s, s, part.strokeWidth * s, part.cap, part.join, fade(color, part.strokeOpacity))
                }
            }

            is Int -> bitmap(n, 0, p, images[p].info.width.toDouble(), images[p].info.height.toDouble(), alpha)
            is ImageValue -> bitmap(n, 1, p.id, p.width.toDouble(), p.height.toDouble(), alpha)
        }
    }

    private fun bitmap(n: SceneNode, source: Int, number: Int, pw: Double, ph: Double, alpha: Double) {
        if (!(pw > 0.0) || !(ph > 0.0) || !(n.w > 0.0) || !(n.h > 0.0)) return
        var w = n.w
        var h = n.h
        if (n.fit != SceneNode.FIT_FILL) {
            val s = if (n.fit == SceneNode.FIT_CONTAIN) min(n.w / pw, n.h / ph) else max(n.w / pw, n.h / ph)
            w = pw * s
            h = ph * s
        }
        val x = n.absX + (n.w - w) / 2.0
        val y = n.absY + (n.h - h) / 2.0
        out.add(Ops.IMAGE)
        out.add(source)
        out.add(number)
        box(x, y, w, h)
        val vw = min(w, n.w)
        val vh = min(h, n.h)
        box(max(x, n.absX), max(y, n.absY), vw, vh)
        radii(n, vw, vh, 0.0)
        out.add(floor(255.0 * (if (alpha > 1.0) 1.0 else alpha) + 0.5).toInt())
    }

    private fun shadow(n: SceneNode, alpha: Double) {
        val c = fade(n.curShadow, alpha)
        if (!visible(c) || !(n.w > 0.0) || !(n.h > 0.0)) return
        out.add(Ops.SHADOW)
        box(n.absX + n.shadowX, n.absY + n.shadowY, n.w, n.h)
        if (n.type == SceneNode.SHAPE && n.shape == SceneNode.SHAPE_ELLIPSE) {
            for (i in 0 until 4) out.add(q(min(n.w, n.h) / 2.0))
        } else {
            radii(n, n.w, n.h, 0.0)
        }
        out.add(q(n.shadowBlur))
        out.add(c)
    }

    private fun gradient(n: SceneNode, x: Double, y: Double, w: Double, h: Double, alpha: Double) {
        val g = n.curGradient ?: return
        out.add(Ops.GRADIENT)
        out.add(if (g.radial) 1 else 0)
        out.add(q(x + w * g.x1))
        out.add(q(y + h * g.y1))
        out.add(q(if (g.radial) w * g.x2 else x + w * g.x2))
        out.add(q(if (g.radial) h * g.y2 else y + h * g.y2))
        out.add(g.at.size)
        for (i in g.at.indices) {
            out.add(factor(g.at[i]))
            out.add(fade(n.curStops[i], alpha))
        }
    }

    private fun rect(n: SceneNode, alpha: Double) {
        val fill = fade(n.curFill, alpha)
        if (visible(fill) && n.w > 0.0 && n.h > 0.0) {
            gradient(n, n.absX, n.absY, n.w, n.h, alpha)
            filled(n, n.absX, n.absY, n.w, n.h, fill)
        }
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

    private fun filled(n: SceneNode, x: Double, y: Double, w: Double, h: Double, color: Int) {
        if (!visible(color) || !(w > 0.0) || !(h > 0.0)) return
        if (n.radiusTL > 0.0 || n.radiusTR > 0.0 || n.radiusBR > 0.0 || n.radiusBL > 0.0) {
            out.add(Ops.ROUND_RECT)
            box(x, y, w, h)
            radii(n, w, h, 0.0)
        } else {
            out.add(Ops.RECT)
            box(x, y, w, h)
        }
        out.add(color)
    }

    private fun ellipse(n: SceneNode, alpha: Double) {
        val fill = fade(n.curFill, alpha)
        if (visible(fill)) {
            gradient(n, n.absX, n.absY, n.w, n.h, alpha)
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

    private fun text(n: SceneNode, color: Int, alpha: Double) {
        val block = n.block ?: return
        val style = n.style ?: return
        val c = fade(color, alpha)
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

    private fun fade(color: Int, alpha: Double): Int = Colors.withOpacity(color, alpha)

    companion object {
        /** Content may reach a little beyond its own box; this much of it is still drawn. */
        private const val MARGIN = 64.0

        /** Design units to the whole numbers of the display list. */
        fun q(v: Double): Int = floor(v * 64.0 + 0.5).toInt()

        fun factor(v: Double): Int = floor(v * 65536.0 + 0.5).toInt()
    }
}
