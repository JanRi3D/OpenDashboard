package org.opendashboard.engine.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The layout rules one by one. All expected boxes were worked out by hand. */
class BoxLayoutTest {
    private fun scene(root: String) = TestTheme(root).scene()

    /** [box] is written short: `left:10 width:100`. */
    private fun boxJson(box: String): String =
        if (box.isEmpty()) "{}" else box.split(' ').joinToString(",", "{", "}") { "\"" + it.substringBefore(':') + "\":" + it.substringAfter(':') }

    private fun rect(id: String, box: String, more: String = "") =
        """{"type":"shape","id":"$id","fill":"#FFFFFF","box":${boxJson(box)}$more}"""

    private fun frame(id: String, box: String, layout: String, vararg children: String, more: String = "") =
        """{"type":"frame","id":"$id","box":${boxJson(box)},"layout":$layout$more,"children":[${children.joinToString(",")}]}"""

    private val free = "\"free\""

    @Test
    fun freePlacesByEdgesCentresAndPercentages() {
        val s = scene(
            frame(
                "root", "", free,
                rect("a", "left:10 top:20 width:100 height:50"),
                rect("b", "right:10 bottom:20 width:100 height:50"),
                rect("c", "left:10 right:30 top:5 bottom:5"),
                rect("d", "centerX:0 centerY:-10 width:100 height:50"),
                rect("e", "left:\"25%\" width:\"50%\" top:\"10%\" height:\"20%\""),
                rect("f", ""),
                rect("g", "width:\"\$size.s\" height:\"\$space.m\""),
                rect("h", "left:-20 top:0 width:40 height:40"),
            ),
        )
        assertEquals("0 0 1000 500", s.boxOf("root"))
        assertEquals("10 20 100 50", s.boxOf("a"))
        assertEquals("890 430 100 50", s.boxOf("b"))
        assertEquals("10 5 960 490", s.boxOf("c"))
        assertEquals("450 215 100 50", s.boxOf("d"))
        assertEquals("250 50 500 100", s.boxOf("e"))
        assertEquals("0 0 1000 500", s.boxOf("f"))
        assertEquals("0 0 40 10", s.boxOf("g"))
        assertEquals("-20 0 40 40", s.boxOf("h"))
    }

    @Test
    fun paddingMovesAndHuggingEncloses() {
        val s = scene(
            frame(
                "root", "", free,
                frame(
                    "hug", "left:100 top:100", free,
                    rect("a", "left:10 top:20 width:100 height:50"),
                    rect("b", "right:5 bottom:5 width:30 height:30"),
                    rect("c", ""),
                    more = ",\"padding\":[1,2,3,4]",
                ),
                frame("two", "left:0 top:0", free, rect("t", "width:10 height:10"), more = ",\"padding\":[5,7]"),
            ),
        )
        // Widest child: 10 + 100. Highest: 20 + 50. Plus the padding.
        assertEquals("100 100 116 74", s.boxOf("hug"))
        assertEquals("114 121 100 50", s.boxOf("a"))
        assertEquals("179 136 30 30", s.boxOf("b"))
        // A shape without a size fills the hugging parent once that is known.
        assertEquals("104 101 110 70", s.boxOf("c"))
        assertEquals("0 0 24 20", s.boxOf("two"))
        assertEquals("7 5 10 10", s.boxOf("t"))
    }

    @Test
    fun limitsAndAspect() {
        val s = scene(
            frame(
                "root", "", free,
                rect("a", "width:\"50%\" maxWidth:200 height:10 minHeight:30"),
                frame("d", "minWidth:80 minHeight:60 left:0 top:0", free, rect("x", "width:10 height:10")),
            ),
        )
        assertEquals("0 0 200 30", s.boxOf("a"))
        assertEquals("0 0 80 60", s.boxOf("d"))
        val t = scene(
            frame(
                "root", "", "\"row\"",
                frame("b", "width:160 aspect:1.6", free),
                frame("c", "height:50 aspect:2", free),
                rect("shape", "width:160 aspect:1.6"),
            ),
        )
        assertEquals("0 0 160 100", t.boxOf("b"))
        assertEquals("160 0 100 50", t.boxOf("c"))
        assertEquals("260 0 160 100", t.boxOf("shape"))
        // 'aspect' decides before "fill the room" does.
        val f = scene(
            frame(
                "root", "", free,
                rect("a", "width:160 aspect:1.6"), rect("b", "aspect:4"), rect("c", "height:50 aspect:2"),
                frame("d", "left:0 top:0 aspect:2", free, rect("x", "width:10 height:40")),
                frame("column", "right:0 top:0 width:300 height:200", "\"column\"", rect("e", "aspect:3")),
                frame("grid", "right:0 bottom:0 width:200", "{\"type\":\"grid\",\"columns\":2}", rect("g", "aspect:2"), rect("h", "height:30 aspect:2")),
            ),
        )
        assertEquals("0 0 160 100", f.boxOf("a"))
        assertEquals("0 0 1000 250", f.boxOf("b"))
        assertEquals("0 0 100 50", f.boxOf("c"))
        assertEquals("0 0 10 5", f.boxOf("d")) // the content's width decides, the content runs over
        assertEquals("700 0 300 100", f.boxOf("e"))
        assertEquals("800 450 100 50", f.boxOf("g"))
        assertEquals("900 450 60 30", f.boxOf("h"))
    }

    @Test
    fun rowSharesWhatIsLeft() {
        val s = scene(
            frame(
                "root", "", "{\"type\":\"row\",\"gap\":10,\"align\":\"center\"}",
                rect("a", "width:100 height:40"),
                rect("b", "grow:1 height:20"),
                rect("c", "grow:3 height:20"),
                rect("d", "width:70"),
                more = ",\"padding\":50",
            ),
        )
        // 900 inside; 900 - 100 - 70 - 30 = 700 to share.
        assertEquals("50 230 100 40", s.boxOf("a"))
        assertEquals("160 240 175 20", s.boxOf("b"))
        assertEquals("345 240 525 20", s.boxOf("c"))
        assertEquals("880 50 70 400", s.boxOf("d"))
    }

    @Test
    fun justifyAndAlign() {
        fun row(justify: String, align: String) = scene(
            frame(
                "root", "", "{\"type\":\"row\",\"gap\":10,\"justify\":\"$justify\",\"align\":\"$align\"}",
                frame("a", "width:100 height:40", free),
                frame("b", "width:100", free),
            ),
        )
        assertEquals("0 0 100 40", row("start", "start").boxOf("a"))
        assertEquals("395 230 100 40", row("center", "center").boxOf("a"))
        assertEquals("790 460 100 40", row("end", "end").boxOf("a"))
        assertEquals("900 0 100 500", row("between", "stretch").boxOf("b"))
        val c = scene(
            frame(
                "root", "", "{\"type\":\"column\",\"justify\":\"between\",\"align\":\"end\"}",
                rect("a", "width:10 height:100"), rect("b", "width:20 height:100"), rect("c", "width:30 height:100"),
            ),
        )
        assertEquals("990 0 10 100", c.boxOf("a"))
        assertEquals("980 200 20 100", c.boxOf("b"))
        assertEquals("970 400 30 100", c.boxOf("c"))
    }

    @Test
    fun aRowThatIsTooNarrowRunsOver() {
        val s = scene(
            frame(
                "root", "", "{\"type\":\"row\",\"justify\":\"between\",\"gap\":10}",
                rect("a", "width:800 height:10"), rect("b", "width:800 height:10"), rect("c", "grow:1 height:10"),
            ),
        )
        assertEquals("0 0 800 10", s.boxOf("a"))
        assertEquals("810 0 800 10", s.boxOf("b"))
        assertEquals("1620 0 0 10", s.boxOf("c"))
    }

    @Test
    fun aBarIsAsWideAsTheTextAboveIt() {
        val s = scene(
            frame(
                "root", "", free,
                frame(
                    "col", "left:0 top:0", "{\"type\":\"column\",\"gap\":4}",
                    """{"type":"text","id":"t","style":"${'$'}type.body","text":"12:47"}""",
                    """{"type":"progress","id":"bar","box":{"height":2},"value":0.5}""",
                ),
            ),
        )
        assertEquals("0 0 223.3 126", s.boxOf("t")) // the width fontTools gives for this text
        assertEquals("0 130 223.3 2", s.boxOf("bar"))
        assertEquals("0 0 223.3 132", s.boxOf("col"))
    }

    @Test
    fun gridFillsRowByRowAndSkipsHiddenNodes() {
        fun grid(box: String) = frame(
            "g", box, "{\"type\":\"grid\",\"columns\":2,\"columnGap\":20,\"rowGap\":5}",
            rect("a", "height:10"), rect("hidden", "height:999", ",\"visibleWhen\":\"state.open\""),
            rect("b", "height:30"), rect("c", "width:50 height:10"),
        )
        val s = scene(frame("root", "", free, grid("left:0 top:0 width:220")))
        assertEquals("0 0 220 45", s.boxOf("g"))
        assertEquals("0 0 100 10", s.boxOf("a"))
        assertEquals("120 0 100 30", s.boxOf("b"))
        assertEquals("0 35 50 10", s.boxOf("c"))
        assertFalse(s.find("hidden")!!.isShown)
        // Without a width every column is as wide as the widest child.
        val h = scene(frame("root", "", free, grid("left:0 top:0")))
        assertEquals("0 0 120 45", h.boxOf("g"))
        assertEquals("70 0 50 30", h.boxOf("b"))
    }

    @Test
    fun hiddenNodesLeaveNoGap() {
        val t = TestTheme(
            frame(
                "root", "", "{\"type\":\"row\",\"gap\":10}",
                rect("a", "width:100 height:10"),
                rect("b", "width:100 height:10", ",\"visibleWhen\":\"state.open\""),
                rect("c", "width:100 height:10"),
            ),
        )
        val s = t.scene()
        assertEquals("110 0 100 10", s.boxOf("c"))
        t.state.setBoolean("open", true)
        s.update()
        assertEquals("220 0 100 10", s.boxOf("c"))
        t.state.setBoolean("open", false)
        s.update()
        assertEquals("110 0 100 10", s.boxOf("c"))
    }

    @Test
    fun textIsCutWhereTheRoomEnds() {
        val s = scene(
            frame(
                "root", "", "\"column\"",
                """{"type":"text","id":"cut","style":"${'$'}type.body","text":"Range 420 km","box":{"width":300}}""",
                """{"type":"text","id":"wrap","style":"${'$'}type.body","text":"Range 420 km","maxLines":0,"box":{"maxWidth":500}}""",
            ),
        )
        assertTrue(s.find("cut")!!.block!!.truncated)
        assertEquals(1, s.find("cut")!!.block!!.lineCount)
        assertEquals(2, s.find("wrap")!!.block!!.lineCount)
        assertEquals(252.0, s.find("wrap")!!.height)
    }

    @Test
    fun nestedSizesThatDependOnEachOtherCannotFreezeTheScreen() {
        // Each level has its child sized twice. Without a budget that would be about 2^29 times at the bottom.
        var node = """{"type":"text","id":"t","style":"${'$'}type.body","text":"x"}"""
        for (i in 29 downTo 1) {
            val layout = if (i % 2 == 0) "column" else "row"
            // The sibling is the wider one of a column and the higher one of a row, on every level.
            val large = 100 + (30 - i) * 5
            val sibling = """{"type":"shape","id":"s$i","fill":"#FFFFFF","box":{"width":${if (i % 2 == 0) large else 1},"height":${if (i % 2 == 0) 1 else large}}}"""
            node = """{"type":"frame","id":"f$i","layout":{"type":"$layout","align":"stretch"},"children":[$node,$sibling]}"""
        }
        val s = TestTheme("""{"type":"frame","id":"root","children":[$node]}""").scene()
        assertTrue(s.find("t")!!.width > 0.0)
        assertTrue(s.layoutBudgetUsedUp)
        assertFalse(scene(frame("root", "", free)).layoutBudgetUsedUp)
    }
}
