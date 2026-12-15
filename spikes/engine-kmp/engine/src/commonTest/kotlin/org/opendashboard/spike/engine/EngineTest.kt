package org.opendashboard.spike.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Runs on the JVM and in Node.js. The expected numbers are written out by hand, so both must reach them. */
class EngineTest {
    private fun fixed(value: Double, decimals: Int): String {
        val sb = StringBuilder()
        FixedFormatter().append(sb, value, decimals)
        return sb.toString()
    }

    @Test
    fun fixedFormatting() {
        assertEquals("88", fixed(88.0, 0))
        assertEquals("89", fixed(88.5, 0))
        assertEquals("7.5", fixed(7.5, 1))
        assertEquals("0.0", fixed(0.04, 1))
        assertEquals("0.1", fixed(0.05, 1))
        assertEquals("-12.38", fixed(-12.375, 2))
        assertEquals("0", fixed(-0.2, 0))
        assertEquals("1000000", fixed(999999.5, 0))
        assertEquals("—", fixed(Double.NaN, 1))
        assertEquals("—", fixed(1e300, 2))
    }

    private fun engine(root: String, width: Double = 1000.0, height: Double = 500.0): Engine {
        val e = Engine()
        val error = e.loadTheme("""{"fonts":["sans-400"],"tokens":{"gap":10,"fg":"#112233","alias":"{fg}"},"root":$root}""")
        assertEquals("", error)
        e.setViewport(width, height)
        return e
    }

    /** The operations of one layer as a readable list. */
    private fun ops(e: Engine, layer: Int): List<Int> = e.frame().layerOps(layer).toList()

    @Test
    fun twoOfThreePerAxis() {
        val e = engine(
            """{"children":[{"id":"L","left":0,"right":0,"top":0,"bottom":0,"children":[
              {"left":100,"width":200,"top":50,"height":40,"fill":"{alias}"},
              {"right":100,"width":200,"bottom":50,"height":40,"fill":"#80112233"},
              {"left":"10%","right":"25%","top":"50%","bottom":10,"fill":"{fg}","radius":8}
            ]}]}""",
        )
        val c = 0xFF112233.toInt()
        assertEquals(
            listOf(
                OP_RECT, 100 * 64, 50 * 64, 200 * 64, 40 * 64, c,
                OP_RECT, 700 * 64, 410 * 64, 200 * 64, 40 * 64, 0x80112233.toInt(),
                OP_RRECT, 100 * 64, 250 * 64, 650 * 64, 240 * 64, 8 * 64, c,
            ),
            ops(e, 1),
        )
    }

    @Test
    fun rowSharesFreeSpaceAndColumnHugs() {
        val e = engine(
            """{"children":[{"id":"L","left":0,"top":0,"width":"hug","height":"hug","arrange":"column","gap":"{gap}","padding":5,"children":[
              {"width":310,"height":50,"arrange":"row","gap":"{gap}","align":"stretch","children":[
                {"width":100,"fill":"{fg}"},{"grow":1,"fill":"{fg}"},{"grow":2,"height":20,"fill":"{fg}"}
              ]},
              {"width":40,"height":30,"fill":"{fg}"}
            ]}]}""",
        )
        val c = 0xFF112233.toInt()
        // Row: 310 - 100 - 2 gaps of 10 = 190 free, shared 1:2. A third of 190 is not a whole number of sixty-fourths.
        val w1 = q(190.0 * 1.0 / 3.0)
        val w2 = q(190.0 * 2.0 / 3.0)
        val x2 = q(5.0 + 100.0 + 10.0 + 190.0 * 1.0 / 3.0 + 10.0)
        assertEquals(
            listOf(
                OP_RECT, 5 * 64, 5 * 64, 100 * 64, 50 * 64, c,
                OP_RECT, 115 * 64, 5 * 64, w1, 50 * 64, c,
                OP_RECT, x2, 5 * 64, w2, 20 * 64, c,
                OP_RECT, 5 * 64, 65 * 64, 40 * 64, 30 * 64, c,
            ),
            ops(e, 1),
        )
        assertEquals(4053, w1)
        assertEquals(8107, w2)
    }

    @Test
    fun fixedWidthDigitsKeepTheirCells() {
        val e = engine(
            """{"children":[{"id":"L","left":0,"top":0,"width":"hug","height":"hug","arrange":"row","children":[
              {"type":"text","text":"{v|fixed:0}","font":"sans-400","size":64,"digits":"tabular"},
              {"width":10,"height":10,"fill":"{fg}"}
            ]}]}""",
        )
        e.setNumber("v", 111.0)
        val narrow = ops(e, 1)
        e.setNumber("v", 888.0)
        val frame = e.frame()
        val wide = frame.layerOps(1).toList()
        // Same count, and the box after the text has not moved: the digit one takes as much room as the eight.
        assertEquals(narrow.size, wide.size)
        assertEquals(narrow.subList(narrow.size - 6, narrow.size), wide.subList(wide.size - 6, wide.size))
        assertTrue(frame.layerChanged(1))
        assertFalse(frame.layerChanged(0))
        // The synthetic font: digits 1140 units wide, the one 840, 2048 units per em, size 64.
        // Glyph x positions of "888": 0, 1140, 2280 units; of "111": inset by half the difference.
        assertEquals(listOf(0, q(1140 * 64.0 / 2048), q(2280 * 64.0 / 2048)), listOf(wide[7], wide[9], wide[11]))
        assertEquals(q(150 * 64.0 / 2048), narrow[7])
    }

    @Test
    fun onlyTheAffectedLayerIsEmittedAgain() {
        val e = engine(
            """{"children":[
              {"id":"A","left":0,"top":0,"width":300,"height":100,"children":[{"type":"text","text":"{a|fixed:0}","font":"sans-400","size":20,"width":200}]},
              {"id":"B","left":0,"top":100,"width":300,"height":100,"children":[{"type":"text","text":"{b|fixed:0}","font":"sans-400","size":20}]}
            ]}""",
        )
        e.setNumber("a", 1.0)
        e.setNumber("b", 1.0)
        e.frame()
        val layouts = e.layoutRuns
        val emits = e.layerEmits
        e.setNumber("a", 2.0)
        var f = e.frame()
        assertEquals(layouts, e.layoutRuns, "a text with a fixed width must not cause a layout")
        assertEquals(emits + 1, e.layerEmits)
        assertTrue(f.layerChanged(1))
        assertFalse(f.layerChanged(2))
        e.setNumber("b", 28.0)
        f = e.frame()
        assertEquals(layouts + 1, e.layoutRuns, "a text that hugs its content does")
        assertFalse(f.layerChanged(1))
        assertTrue(f.layerChanged(2))
        e.setUnavailable("b")
        assertEquals(0x2014, e.frame().layerOps(2)[6])
    }

    @Test
    fun brokenThemesAreRefusedWithAReason() {
        val e = Engine()
        assertTrue(e.loadTheme("{").contains("offset"))
        assertTrue(e.loadTheme("""{"root":{"fill":"{nope}"}}""").contains("unknown token"))
        assertTrue(e.loadTheme("""{"root":{"left":1,"right":1,"width":1}}""").contains("two of three"))
        assertEquals(0, e.frame().layerCount)
    }

    @Test
    fun longAndDoubleArithmeticAgree() {
        assertEquals(workWithLong(100_000), workWithDouble(100_000))
    }

    @Test
    fun fingerprintIsStable() {
        val e = engine("""{"fill":"{fg}","children":[{"id":"L","left":0,"right":0,"top":0,"bottom":0,"children":[
            {"type":"text","text":"Trip {k3|fixed:1} km","font":"sans-400","size":24,"left":"33.3%","top":"12.5%","tracking":0.12}]}]}""")
        var combined = 0
        for (step in 0 until conformanceSteps()) {
            conformanceApply(e, step)
            combined = combined * 31 + e.frame().fingerprint()
        }
        // Written down from the first run on the JVM. Node.js must reach the same number.
        assertEquals(EXPECTED_FINGERPRINT, combined)
    }

    companion object {
        const val EXPECTED_FINGERPRINT = 1522586838
    }
}
