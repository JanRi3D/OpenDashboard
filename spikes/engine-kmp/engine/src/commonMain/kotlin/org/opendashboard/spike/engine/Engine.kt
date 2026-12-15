@file:OptIn(ExperimentalJsExport::class)

package org.opendashboard.spike.engine

import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.math.floor

// Display list operations. Every argument is a 32-bit integer.
// Geometry is in sixty-fourths of a design unit; colours are ARGB.

/** RECT x y w h colour */
const val OP_RECT = 1

/** RRECT x y w h radius colour */
const val OP_RRECT = 2

/** LINE x1 y1 x2 y2 width colour */
const val OP_LINE = 3

/** GLYPHS font size colour baseline count, then count pairs of (glyph, x) */
const val OP_GLYPHS = 4

/** First integer of [Frame.flat]. */
const val FRAME_MAGIC = 0x4F444C31

/** Design units to the integer grid of the display list. */
internal fun q(v: Double): Int = floor(v * 64.0 + 0.5).toInt()

internal class OpBuffer {
    private var data = IntArray(1024)
    var size = 0

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    fun toArray(): IntArray = data.copyOf(size)
}

/**
 * One produced frame: a display list per layer, and which layers differ from the frame before.
 * A painter redraws only the layers that changed.
 */
@JsExport
class Frame internal constructor(
    private val names: Array<String>,
    private val ops: Array<IntArray>,
    private val changed: BooleanArray,
    private val fontNames: Array<String>,
) {
    val layerCount: Int get() = ops.size

    fun layerName(index: Int): String = names[index]

    fun layerChanged(index: Int): Boolean = changed[index]

    fun layerOps(index: Int): IntArray = ops[index]

    fun fontName(index: Int): String = fontNames[index]

    /** The whole frame as one array: magic, layer count, then per layer its length and operations. */
    fun flat(): IntArray {
        var n = 2
        for (o in ops) n += 1 + o.size
        val out = IntArray(n)
        out[0] = FRAME_MAGIC
        out[1] = ops.size
        var p = 2
        for (o in ops) {
            out[p++] = o.size
            o.copyInto(out, p)
            p += o.size
        }
        return out
    }

    /** Layer names and font names, one per line. Hashed together with [flat]. */
    fun strings(): String = names.joinToString("\n") + "\n" + fontNames.joinToString("\n")

    /** A quick 32-bit fingerprint (FNV-1a). The harnesses compare SHA-256 as well. */
    fun fingerprint(): Int {
        var h = -2128831035
        for (v in flat()) h = (h xor v) * 16777619
        for (c in strings()) h = (h xor c.code) * 16777619
        return h
    }

    /** The same content as JSON text, for the boundary experiment only. */
    fun toJson(): String {
        val sb = StringBuilder()
        sb.append("{\"layers\":[")
        for (i in ops.indices) {
            if (i > 0) sb.append(',')
            sb.append("{\"name\":\"").append(names[i]).append("\",\"ops\":[")
            val o = ops[i]
            for (k in o.indices) {
                if (k > 0) sb.append(',')
                sb.append(o[k])
            }
            sb.append("]}")
        }
        sb.append("]}")
        return sb.toString()
    }
}

/**
 * The miniature engine. Four calls matter: [loadTheme], [setViewport], the data setters, [frame].
 * Single-threaded by design.
 */
@JsExport
class Engine {
    private var root: Node? = null
    private var fonts: Array<FontMetrics> = arrayOf()
    private var fontNames: Array<String> = arrayOf()
    private var layout: Layout? = null
    private val data = HashMap<String, DataValue>()
    private val bindings = HashMap<String, ArrayList<Node>>()
    private var layerNames: Array<String> = arrayOf()
    private var layerOps: Array<IntArray> = arrayOf()
    private var layerDirty = BooleanArray(0)
    private var layoutDirty = true
    private var viewW = 0.0
    private var viewH = 0.0
    private val buf = OpBuffer()
    private val sb = StringBuilder()
    private val fmt = FixedFormatter()

    var nodeCount = 0
        private set

    /** How often a full layout ran, and how many layers were emitted. The harnesses check these. */
    var layoutRuns = 0
        private set
    var layerEmits = 0
        private set

    /** Returns an empty string, or the reason the theme was refused. */
    fun loadTheme(json: String): String {
        try {
            val doc = MiniJson.parse(json) as? Map<*, *> ?: throw ThemeError("the document must be an object")
            @Suppress("UNCHECKED_CAST")
            val tokens = doc["tokens"] as? Map<String, Any?> ?: emptyMap()
            val names = (doc["fonts"] as? List<*>)?.map { it as? String ?: throw ThemeError("font names must be strings") }
                ?: listOf("sans-400")
            val loader = Loader(tokens, names)
            val r = loader.node(doc["root"] ?: throw ThemeError("the document has no root"))

            val newFonts = Array<FontMetrics>(names.size) { SyntheticFont(names[it].substringAfterLast('-').toIntOrNull() ?: 400) }
            bindings.clear()
            assign(r, 0)
            for (i in r.children.indices) assign(r.children[i], i + 1)
            r.layer = 0

            root = r
            fonts = newFonts
            fontNames = names.toTypedArray()
            layout = Layout(newFonts)
            nodeCount = loader.nodeCount
            layerNames = Array(r.children.size + 1) { if (it == 0) "background" else r.children[it - 1].layerName ?: r.children[it - 1].id }
            layerOps = Array(layerNames.size) { IntArray(0) }
            layerDirty = BooleanArray(layerNames.size)
            layoutDirty = true
            refreshAll(r)
            return ""
        } catch (e: ThemeError) {
            return e.message ?: "invalid theme"
        } catch (e: MiniJson.ParseError) {
            return e.message ?: "invalid JSON"
        }
    }

    /** The size of the drawing area in design units. */
    fun setViewport(width: Double, height: Double) {
        if (width == viewW && height == viewH) return
        viewW = width
        viewH = height
        layoutDirty = true
    }

    fun setNumber(key: String, value: Double) {
        val v = data.getOrPut(key) { DataValue() }
        if (v.status == STATUS_OK && !v.isText && v.number == value) return
        v.status = STATUS_OK
        v.isText = false
        v.number = value
        valueChanged(key)
    }

    fun setText(key: String, value: String) {
        val v = data.getOrPut(key) { DataValue() }
        if (v.status == STATUS_OK && v.isText && v.text == value) return
        v.status = STATUS_OK
        v.isText = true
        v.text = value
        valueChanged(key)
    }

    fun setUnavailable(key: String) {
        val v = data.getOrPut(key) { DataValue() }
        if (v.status == STATUS_UNAVAILABLE) return
        v.status = STATUS_UNAVAILABLE
        valueChanged(key)
    }

    /** Lays out if needed, re-emits the layers whose content may have changed, and returns the frame. */
    fun frame(): Frame {
        val r = root ?: return Frame(arrayOf(), arrayOf(), BooleanArray(0), arrayOf())
        if (layoutDirty) {
            layout!!.run(r, viewW, viewH)
            layoutRuns++
            layerDirty.fill(true)
            layoutDirty = false
        }
        val changed = BooleanArray(layerOps.size)
        for (i in layerOps.indices) {
            if (!layerDirty[i]) continue
            buf.size = 0
            if (i == 0) emitOwn(r, 0.0, 0.0) else emitTree(r.children[i - 1], 0.0, 0.0)
            val next = buf.toArray()
            changed[i] = !next.contentEquals(layerOps[i])
            layerOps[i] = next
            layerDirty[i] = false
            layerEmits++
        }
        return Frame(layerNames, layerOps.copyOf(), changed, fontNames)
    }

    // ---- internals ----

    private fun assign(n: Node, layer: Int) {
        n.layer = layer
        val t = n.template
        if (t != null) {
            for (key in t.keys) bindings.getOrPut(key) { ArrayList() }.add(n)
        }
        for (c in n.children) assign(c, layer)
    }

    private fun refreshAll(n: Node) {
        if (n.kind == KIND_TEXT) {
            n.text = resolveText(n)
            n.textWidth = measureText(n, fonts[n.fontIndex])
        }
        for (c in n.children) refreshAll(c)
    }

    private fun valueChanged(key: String) {
        val nodes = bindings[key] ?: return
        for (n in nodes) {
            val text = resolveText(n)
            if (text == n.text) continue
            n.text = text
            val width = measureText(n, fonts[n.fontIndex])
            if (width != n.textWidth) {
                n.textWidth = width
                // A text that sizes itself can move its neighbours: lay out again.
                if (n.hugsWidth) layoutDirty = true
            }
            layerDirty[n.layer] = true
        }
    }

    private fun resolveText(n: Node): String {
        val t = n.template ?: return ""
        if (t.keys.isEmpty()) return t.literals[0]
        sb.clear()
        for (i in t.keys.indices) {
            sb.append(t.literals[i])
            val v = data[t.keys[i]]
            when {
                v == null || v.status != STATUS_OK -> sb.append('—')
                v.isText -> sb.append(v.text)
                else -> fmt.append(sb, v.number, if (t.decimals[i] < 0) 0 else t.decimals[i])
            }
        }
        sb.append(t.literals[t.keys.size])
        return sb.toString()
    }

    private fun emitTree(n: Node, parentX: Double, parentY: Double) {
        emitOwn(n, parentX, parentY)
        val x = parentX + n.x
        val y = parentY + n.y
        for (c in n.children) emitTree(c, x, y)
    }

    private fun emitOwn(n: Node, parentX: Double, parentY: Double) {
        val x = parentX + n.x
        val y = parentY + n.y
        val b = buf
        when (n.kind) {
            KIND_BOX -> if (n.fill != 0) {
                if (n.radius > 0.0) {
                    b.add(OP_RRECT)
                    b.add(q(x))
                    b.add(q(y))
                    b.add(q(n.w))
                    b.add(q(n.h))
                    b.add(q(n.radius))
                    b.add(n.fill)
                } else {
                    b.add(OP_RECT)
                    b.add(q(x))
                    b.add(q(y))
                    b.add(q(n.w))
                    b.add(q(n.h))
                    b.add(n.fill)
                }
            }

            KIND_LINE -> if (n.strokeColor != 0) {
                b.add(OP_LINE)
                b.add(q(x))
                b.add(q(y))
                b.add(q(x + n.w))
                b.add(q(y + n.h))
                b.add(q(n.strokeWidth))
                b.add(n.strokeColor)
            }

            else -> {
                val font = fonts[n.fontIndex]
                val s = n.text
                val size = n.fontSize
                val upm = font.unitsPerEm
                val natural = (font.ascent + font.descent) * size / upm
                val baseline = y + (n.h - natural) / 2.0 + font.ascent * size / upm
                val originX = x + when (n.textAlign) {
                    ALIGN_CENTER -> (n.w - n.textWidth) / 2.0
                    ALIGN_END -> n.w - n.textWidth
                    else -> 0.0
                }
                val track = n.tracking * size
                b.add(OP_GLYPHS)
                b.add(n.fontIndex)
                b.add(q(size))
                b.add(n.color)
                b.add(q(baseline))
                b.add(s.length)
                // The pen moves in whole font units, which is exact; each position is converted on its own.
                var pen = 0
                for (i in s.indices) {
                    val c = s[i].code
                    val advance = font.advance(c)
                    var cell = advance
                    var inset = 0.0
                    if (n.tabular && c in 48..57) {
                        // Fixed-width digits: every digit gets the same cell and sits in its middle.
                        cell = font.digitAdvance
                        inset = (cell - advance) * size / (2.0 * upm)
                    }
                    b.add(font.glyph(c))
                    b.add(q(originX + pen * size / upm + i * track + inset))
                    pen += cell
                }
            }
        }
    }
}

// ---- shared by every harness, so that all platforms do exactly the same ----

/** How many steps the conformance run has. */
@JsExport
fun conformanceSteps(): Int = 9

/**
 * Step [step] of the conformance run: one of three viewports and one of three sets of values.
 * Two viewports are deliberately not whole numbers.
 */
@JsExport
fun conformanceApply(engine: Engine, step: Int) {
    when (step / 3) {
        0 -> engine.setViewport(1920.0, 720.0)
        1 -> engine.setViewport(1280.0 / 0.75, 480.0 / 0.75)
        else -> engine.setViewport(1024.0 / 0.6, 600.0 / 0.6)
    }
    applySampleData(engine, step % 3)
}

@JsExport
fun applySampleData(engine: Engine, step: Int) {
    for (i in 0 until 20) {
        engine.setNumber("k$i", ((i * 37 + step * 113) % 200) + i / 8.0 + step * 0.37)
    }
    engine.setText("time.hhmm", when (step % 3) { 0 -> "12:47" 1 -> "09:11" else -> "23:59" })
    engine.setNumber("vehicle.speed", 88.0 + step * 16.4)
    engine.setNumber("vehicle.range", 412.0 - step * 3.0)
    engine.setNumber("climate.temp", 21.5 + step * 0.5)
    engine.setText("media.title", if (step % 2 == 0) "Night Drive" else "Blue in Green")
    if (step % 3 == 2) engine.setUnavailable("k19")
}

/** A display list of [ops] rectangles, for the boundary experiment. */
@JsExport
fun syntheticFrame(ops: Int): Frame {
    val list = IntArray(ops * 6)
    for (i in 0 until ops) {
        val p = i * 6
        list[p] = OP_RECT
        list[p + 1] = (i % 120) * 1024
        list[p + 2] = (i / 120) * 1024
        list[p + 3] = 960
        list[p + 4] = 960
        list[p + 5] = -16777216 or (i * 2654435)
    }
    return Frame(arrayOf("synthetic"), arrayOf(list), booleanArrayOf(true), arrayOf())
}

/** Parses with the hand-written reader and counts the values. For timing the reader alone. */
@JsExport
fun jsonValueCount(json: String): Int = countJsonValues(MiniJson.parse(json))

/** The same arithmetic with 64-bit integers and with 64-bit floating point, to compare their cost in JavaScript. */
@JsExport
fun workWithLong(n: Int): Int {
    var acc = 0L
    for (i in 0 until n) acc = (acc * 31L + i) % 1000000007L
    return acc.toInt()
}

@JsExport
fun workWithDouble(n: Int): Int {
    var acc = 0.0
    for (i in 0 until n) {
        val t = acc * 31.0 + i
        acc = t - floor(t / 1000000007.0) * 1000000007.0
    }
    return acc.toInt()
}
