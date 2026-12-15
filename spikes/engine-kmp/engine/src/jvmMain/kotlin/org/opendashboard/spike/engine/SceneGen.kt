package org.opendashboard.spike.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Spike 0.4: writes the scene the rendering test app draws. Everything is laid out here, in advance,
 * so that the app measures drawing and nothing else.
 *
 * 200 nodes at the density of a dashboard home page: 60 texts, 100 rectangles and lines, 40 icons.
 * Lengths are in sixty-fourths of a design unit; the page is 1920 x 720 units.
 *
 * Operations (arrays of integers):
 *   [1, x, y, w, h, colour]                       rectangle
 *   [2, x, y, w, h, radius, colour]               rounded rectangle
 *   [3, x1, y1, x2, y2, width, colour]            line
 *   [4, font, size, colour, baseline, count, (character, glyph, x) ...]   text, every glyph placed
 *   [5, icon, x, y, size, colour]                 icon, drawn from its outline
 */
internal class SceneGen(extraLight: ByteArray, regular: ByteArray, medium: ByteArray) {
    private val names = arrayOf("Outfit-ExtraLight", "Outfit-Regular", "Outfit-Medium")
    private val fonts = arrayOf(Sfnt(extraLight), Sfnt(regular), Sfnt(medium))
    private val used = Array(fonts.size) { LinkedHashSet<Int>() }
    private var state = 4
    var texts = 0
    var shapes = 0
    var icons = 0

    private fun next(bound: Int): Int {
        state = state * 1103515245 + 12345
        return ((state ushr 16) and 0x7FFF) % bound
    }

    private class Ops {
        val sb = StringBuilder()
        var first = true
        fun op(vararg v: Int) {
            if (!first) sb.append(',')
            first = false
            sb.append('[')
            for (i in v.indices) {
                if (i > 0) sb.append(',')
                sb.append(v[i])
            }
            sb.append(']')
        }
    }

    private fun rect(o: Ops, x: Double, y: Double, w: Double, h: Double, colour: Long) {
        o.op(1, q(x), q(y), q(w), q(h), colour.toInt())
        shapes++
    }

    private fun rrect(o: Ops, x: Double, y: Double, w: Double, h: Double, r: Double, colour: Long) {
        o.op(2, q(x), q(y), q(w), q(h), q(r), colour.toInt())
        shapes++
    }

    private fun line(o: Ops, x1: Double, y1: Double, x2: Double, y2: Double, width: Double, colour: Long) {
        o.op(3, q(x1), q(y1), q(x2), q(y2), q(width), colour.toInt())
        shapes++
    }

    private fun icon(o: Ops, which: Int, x: Double, y: Double, size: Double, colour: Long) {
        o.op(5, which, q(x), q(y), q(size), colour.toInt())
        icons++
    }

    /** Digits get a cell as wide as the widest digit and are centred in it; no kerning. */
    private fun text(o: Ops, font: Int, size: Double, tracking: Double, x: Double, baseline: Double, colour: Long, s: String, count: Boolean = true) {
        val f = fonts[font]
        val v = ArrayList<Int>()
        v.add(4); v.add(font); v.add(q(size)); v.add(colour.toInt()); v.add(q(baseline)); v.add(s.length)
        var pen = 0
        for (i in s.indices) {
            val c = s[i].code
            val glyph = f.glyph(c)
            var cell = f.advanceOfGlyph(glyph)
            var inset = 0.0
            if (c in 48..57) {
                inset = (f.digitAdvance - cell) * size / (2.0 * f.unitsPerEm)
                cell = f.digitAdvance
            }
            used[font].add(glyph)
            v.add(c); v.add(glyph); v.add(q(x + pen * size / f.unitsPerEm + i * tracking * size + inset))
            pen += cell
        }
        o.op(*v.toIntArray())
        if (count) texts++
    }

    private fun layer(sb: StringBuilder, name: String, x: Int, y: Int, w: Int, h: Int, frames: List<Ops>, last: Boolean = false) {
        sb.append("\"").append(name).append("\":{\"box\":[").append(q(x.toDouble())).append(',').append(q(y.toDouble())).append(',')
            .append(q(w.toDouble())).append(',').append(q(h.toDouble())).append("],\"frames\":[")
        for ((i, f) in frames.withIndex()) {
            if (i > 0) sb.append(',')
            sb.append("\n[").append(f.sb).append(']')
        }
        sb.append("]}").append(if (last) "\n" else ",\n")
    }

    private fun cards(o: Ops, seed: Int) {
        state = seed
        val captions = arrayOf("RANGE", "FUEL", "TRIP", "MEDIA", "PHONE", "CLIMATE", "TYRES", "ROUTE", "POWER", "OIL", "AUX", "LIGHTS")
        val units = arrayOf("km", "l", "min", "%", "°C", "bar", "kW", "V")
        val subs = arrayOf("Since start", "Average", "Front left", "Next turn", "Zone 2", "Today", "Remaining", "Station 3")
        for (row in 0 until 4) {
            for (col in 0 until 3) {
                val x = 520.0 + col * 460
                val y = 72.0 + row * 160
                val n = row * 3 + col
                rrect(o, x, y, 440.0, 148.0, 16.0, 0xFF161A20)
                line(o, x + 20, y + 46, x + 420, y + 46, 1.0, 0xFF2A313B)
                for (b in 0 until 5) rect(o, x + 300 + b * 22, y + 128 - (20.0 + next(50)), 14.0, 20.0 + next(50), if (b == 4) 0xFF5AC8FA else 0xFF39424E)
                text(o, 2, 20.0, 0.12, x + 56, y + 34, 0xFF9AA4B2, captions[n])
                text(o, 0, 40.0, -0.02, x + 20, y + 104, 0xFFFFFFFF, (100 + next(900)).toString())
                text(o, 1, 20.0, 0.0, x + 110, y + 104, 0xFF9AA4B2, units[next(units.size)])
                text(o, 1, 18.0, 0.0, x + 20, y + 132, 0xFF6C7683, subs[next(subs.size)])
                icon(o, n % 4, x + 20, y + 14, 24.0, 0xFF9AA4B2)
                icon(o, (n + 1) % 4, x + 392, y + 14, 24.0, 0xFF5AC8FA)
                icon(o, (n + 2) % 4, x + 250, y + 84, 32.0, 0xFF6C7683)
            }
        }
        val status = arrayOf("FM 101.3", "BT", "21 °C", "N 52°", "LTE", "12 km", "P", "ECO")
        for (i in status.indices) text(o, 2, 20.0, 0.04, 520.0 + i * 170, 44.0, 0xFFC9D1DB, status[i])
        for (i in 0 until 4) icon(o, i, 480.0 + i * 340, 24.0, 24.0, 0xFFC9D1DB)
        for (i in 0 until 6) line(o, 500.0 + i * 280, 16.0, 500.0 + i * 280, 52.0, 1.0, 0xFF2A313B)
        text(o, 2, 20.0, 0.12, 60.0, 290.0, 0xFF9AA4B2, "SPEED")
    }

    /** Four icon outlines in a 24-unit box, as path commands in sixty-fourths of a unit, y down. */
    private fun iconPaths(): List<IntArray> {
        fun circle(out: ArrayList<Int>, cx: Double, cy: Double, r: Double, clockwise: Boolean) {
            val n = 8
            val dir = if (clockwise) 1 else -1
            out.add(PATH_MOVE); out.add(q(cx + r)); out.add(q(cy))
            for (i in 1..n) {
                val a0 = dir * 2 * PI * (i - 0.5) / n
                val a1 = dir * 2 * PI * i / n
                val rc = r / cos(PI / n)
                out.add(PATH_QUAD); out.add(q(cx + rc * cos(a0))); out.add(q(cy + rc * sin(a0))); out.add(q(cx + r * cos(a1))); out.add(q(cy + r * sin(a1)))
            }
            out.add(PATH_CLOSE)
        }

        fun polygon(out: ArrayList<Int>, vararg p: Double) {
            out.add(PATH_MOVE); out.add(q(p[0])); out.add(q(p[1]))
            var i = 2
            while (i < p.size) {
                out.add(PATH_LINE); out.add(q(p[i])); out.add(q(p[i + 1]))
                i += 2
            }
            out.add(PATH_CLOSE)
        }
        val ring = ArrayList<Int>().also { circle(it, 12.0, 12.0, 10.0, true); circle(it, 12.0, 12.0, 8.0, false); circle(it, 12.0, 12.0, 3.0, true) }
        val gear = ArrayList<Int>().also {
            val pts = ArrayList<Double>()
            for (i in 0 until 32) {
                val r = if ((i / 2) % 2 == 0) 11.0 else 8.5
                val a = 2 * PI * i / 32
                pts.add(12 + r * cos(a)); pts.add(12 + r * sin(a))
            }
            polygon(it, *pts.toDoubleArray())
            circle(it, 12.0, 12.0, 4.0, false)
        }
        val arrow = ArrayList<Int>().also { polygon(it, 12.0, 2.0, 21.0, 12.0, 15.5, 12.0, 15.5, 22.0, 8.5, 22.0, 8.5, 12.0, 3.0, 12.0) }
        val bars = ArrayList<Int>().also {
            for (i in 0 until 4) polygon(it, 3.0 + i * 5, 21.0, 3.0 + i * 5, 16.0 - i * 4, 6.5 + i * 5, 16.0 - i * 4, 6.5 + i * 5, 21.0)
        }
        return listOf(ring.toIntArray(), gear.toIntArray(), arrow.toIntArray(), bars.toIntArray())
    }

    fun generate(): String {
        val background = Ops()
        rect(background, 0.0, 0.0, 1920.0, 720.0, 0xFF0B0D10)
        for (i in 0 until 6) rect(background, 0.0, 60.0 + i * 110, 1920.0, 108.0, if (i % 2 == 0) 0xFF0D1014 else 0xFF0F1318)
        for (i in 0 until 3) line(background, 0.0, 58.0 + i * 330, 1920.0, 58.0 + i * 330, 1.0, 0xFF1C2129)

        val page1 = Ops()
        cards(page1, 4)
        // The tile that is pressed in the animation test.
        val tile = Ops()
        rrect(tile, 40.0, 412.0, 440.0, 288.0, 20.0, 0xFF1B2330)
        icon(tile, 0, 220.0, 480.0, 80.0, 0xFF5AC8FA)
        text(tile, 2, 24.0, 0.12, 200.0, 640.0, 0xFFFFFFFF, "MEDIA")
        // Counted up to here: the 200 nodes of the page. The clock and the value follow; a second page is extra.
        val clockFrames = ArrayList<Ops>()
        for (minute in 0 until 60) {
            val o = Ops()
            text(o, 0, 128.0, -0.02, 60.0, 200.0, 0xFFFFFFFF, "12:" + (minute / 10) + (minute % 10), count = minute == 0)
            clockFrames.add(o)
        }
        val valueFrames = ArrayList<Ops>()
        for (i in 0 until 50) {
            val o = Ops()
            text(o, 0, 88.0, -0.02, 60.0, 380.0, 0xFFFFFFFF, (60 + (i * 37) % 97).toString(), count = i == 0)
            valueFrames.add(o)
        }
        val countedTexts = texts
        val countedShapes = shapes
        val countedIcons = icons
        val page2 = Ops()
        cards(page2, 9)

        val sb = StringBuilder()
        sb.append("{\"width\":1920,\"height\":720,\"nodes\":{\"texts\":").append(countedTexts).append(",\"shapes\":").append(countedShapes)
            .append(",\"icons\":").append(countedIcons).append("},\n\"fonts\":[")
        for (f in fonts.indices) {
            if (f > 0) sb.append(',')
            sb.append("\n{\"name\":\"").append(names[f]).append("\",\"unitsPerEm\":").append(fonts[f].unitsPerEm).append(",\"glyphs\":{")
            var first = true
            for (g in used[f]) {
                if (!first) sb.append(',')
                first = false
                sb.append("\n\"").append(g).append("\":[").append(fonts[f].outline(g).joinToString(",")).append(']')
            }
            sb.append("}}")
        }
        sb.append("],\n\"icons\":[")
        for ((i, p) in iconPaths().withIndex()) {
            if (i > 0) sb.append(',')
            sb.append("\n[").append(p.joinToString(",")).append(']')
        }
        sb.append("],\n\"layers\":{\n")
        layer(sb, "background", 0, 0, 1920, 720, listOf(background))
        layer(sb, "page1", 0, 0, 1920, 720, listOf(page1))
        layer(sb, "page2", 0, 0, 1920, 720, listOf(page2))
        layer(sb, "tile", 40, 412, 440, 288, listOf(tile))
        layer(sb, "clock", 40, 72, 440, 170, clockFrames)
        layer(sb, "value", 40, 300, 440, 100, valueFrames, last = true)
        sb.append("}}\n")
        texts = countedTexts
        shapes = countedShapes
        icons = countedIcons
        return sb.toString()
    }
}
