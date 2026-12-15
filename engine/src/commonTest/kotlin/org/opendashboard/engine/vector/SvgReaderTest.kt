package org.opendashboard.engine.vector

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.SourceFile
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SvgReaderTest {
    private val paths = ArrayList<PathData>()
    private val d = Diagnostics()

    private fun read(svg: String): VectorIcon? = SvgReader(SourceFile("i.svg", svg), d) {
        paths.add(it)
        paths.size - 1
    }.read()

    private fun words(p: PathData): String {
        val sb = StringBuilder()
        var i = 0
        while (i < p.steps.size) {
            val step = p.steps[i++]
            sb.append("MLQCZ"[step])
            for (k in 0 until PathData.stepLength(step)) {
                val v = floor(p.steps[i++] / 1024.0 * 100 + 0.5) / 100
                sb.append(if (k == 0) "" else " ").append(if (v == floor(v)) v.toInt().toString() else v.toString())
            }
        }
        return sb.toString()
    }

    private fun path(data: String): String {
        val icon = assertNotNull(read("""<svg viewBox="0 0 24 24"><path d="$data"/></svg>"""), d.items.toString())
        return words(paths[icon.parts[0].path])
    }

    @Test
    fun readsEveryCommand() {
        assertEquals("M1 2L4 6L4 0L0 0Z", path("M1 2l3 4V0H0z"))
        assertEquals("M0 0L1 1L3 3", path("m0,0 1,1 2,2"))
        assertEquals("M0 0C1 2 3 4 5 6C7 8 9 9 10 10", path("M0 0C1 2 3 4 5 6S9 9 10 10"))
        assertEquals("M0 0Q1 2 3 4Q5 6 7 8", path("M0 0Q1 2 3 4T7 8"))
        // Numbers may stick together, and an arc's flags need no space.
        assertEquals("M0.5 0.25L-1 -2", path("M.5.25L-1-2"))
        assertEquals("M2 0C2 1.1 1.1 2 0 2", path("M2 0A2 2 0 010 2"))
    }

    @Test
    fun arcsEndWhereTheyShould() {
        val text = path("M12 2a10 10 0 1 0 10 10")
        assertTrue(text.endsWith("22 12"), text)
        // Three quarters of a turn are three curves.
        assertEquals(3, text.count { it == 'C' })
    }

    @Test
    fun shapesTransformsAndStyles() {
        val icon = read(
            """<?xml version="1.0"?><!-- c --><svg xmlns="http://www.w3.org/2000/svg" viewBox="10 10 20 20" fill="none" stroke="currentColor" stroke-width="2">
            <g transform="translate(1 2) scale(2)"><rect x="5" y="5" width="4" height="4"/></g>
            <circle cx="20" cy="20" r="5" style="fill:#000;stroke:none;fill-opacity:.5"/><line x1="10" y1="10" x2="30" y2="30"/></svg>""",
        )!!
        assertEquals(3, icon.parts.size)
        assertEquals("M1 2L9 2L9 10L1 10Z", words(paths[icon.parts[0].path]))
        assertEquals(4.0, icon.parts[0].strokeWidth)
        assertEquals(listOf(false, true, false), icon.parts.map { it.filled })
        assertEquals(0.5, icon.parts[1].fillOpacity)
        assertEquals(0.0, icon.parts[1].strokeWidth)
        assertEquals("M0 0L20 20", words(paths[icon.parts[2].path]))
    }

    @Test
    fun leavesOutWhatItDoesNotKnow() {
        val icon = read("""<svg viewBox="0 0 10 10"><script>alert(1)</script><defs><path d="M0 0"/></defs><text x="1">hi</text><path d="M0 0h1"/></svg>""")!!
        assertEquals(1, icon.parts.size)
        assertEquals(listOf("icon.ignored", "icon.ignored"), d.items.map { it.code })
    }

    @Test
    fun pointsAtFaults() {
        assertNull(read("""<svg viewBox="0 0 24 24"><path d="M0 0 X"/></svg>"""))
        assertEquals("i.svg:1:40", d.items[0].let { "${it.file}:${it.line}:${it.column}" })
        for (bad in listOf("", "<svg", "<svg viewBox='0 0 1 1'>", "<html/>", "<svg/>", "<svg viewBox='0 0 1 1'></g>", "<svg viewBox='0 0 1 1'><path d='1 2'/></svg>")) {
            assertNull(read(bad), bad)
        }
    }

    @Test
    fun anglesAreExactEnough() {
        for (i in -400..400) {
            val x = i / 37.0
            assertTrue(abs(Trig.sin(x) - kotlin.math.sin(x)) < 1e-12, "sin $x")
            assertTrue(abs(Trig.cos(x) - kotlin.math.cos(x)) < 1e-12, "cos $x")
            assertTrue(abs(Trig.atan2(x, 2.5) - kotlin.math.atan2(x, 2.5)) < 1e-9, "atan $x")
            assertTrue(abs(Trig.atan2(x, -0.3) - kotlin.math.atan2(x, -0.3)) < 1e-9, "atan $x")
        }
    }
}
