package org.opendashboard.engine.scene

import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals

/** The drawing operations, written out. Lengths below are in design units; the list holds 64 times as much. */
class DisplayListTest {
    /** Reads one layer's operations back into words. */
    private class Reader(private val layer: Layer) {
        private var p = 0

        private fun int(): Int = layer.ops[p++]

        private fun len(): String {
            val v = int() / 64.0
            return if (v == floor(v)) v.toInt().toString() else v.toString()
        }

        private fun lens(n: Int) = (0 until n).joinToString(" ") { len() }

        private fun color() = "#" + (int().toLong() and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')

        private fun glyphs(): String {
            val sb = StringBuilder("glyphs f${int()} size ${len()} ${color()} y ${len()}")
            val n = int()
            repeat(n) {
                int()
                sb.append(' ').append(int().toChar()).append('@').append(len())
            }
            return sb.toString()
        }

        fun all(): List<String> {
            val out = ArrayList<String>()
            while (p < layer.size) {
                out.add(
                    when (val op = int()) {
                        Ops.RECT -> "rect ${lens(4)} ${color()}"
                        Ops.ROUND_RECT -> "round ${lens(4)} r ${lens(4)} ${color()}"
                        Ops.ELLIPSE -> "ellipse ${lens(4)} ${color()}"
                        Ops.STROKE_RECT -> "outline ${lens(4)} r ${lens(4)} w ${len()} ${color()}"
                        Ops.STROKE_ELLIPSE -> "ring ${lens(4)} w ${len()} ${color()}"
                        Ops.LINE -> "line ${lens(4)} w ${len()} ${color()}"
                        Ops.CLIP -> "clip ${lens(4)} r ${lens(4)}"
                        Ops.CLIP_END -> "end"
                        Ops.GLYPHS -> glyphs()
                        else -> error("unknown operation $op at ${p - 1}")
                    },
                )
            }
            assertEquals(layer.size, p)
            return out
        }
    }

    private fun ops(s: Scene, layer: String): List<String> = Reader(s.update().layers.first { it.id == layer }).all()

    private fun page(child: String) = TestTheme("""{"type":"frame","id":"root","children":[$child]}""")

    private fun draw(child: String) = ops(page(child).scene(), "a")

    private val ink = "\"${'$'}color.ink\""
    private val warn = "\"${'$'}color.warn\""

    @Test
    fun shapes() {
        val at = """"box":{"left":10,"top":20,"width":100,"height":50}"""
        assertEquals(listOf("rect 10 20 100 50 #FF112233"), draw("""{"type":"shape","id":"a",$at,"fill":$ink}"""))
        assertEquals(listOf("round 10 20 100 50 r 8 8 8 8 #FF112233"), draw("""{"type":"shape","id":"a",$at,"fill":$ink,"radius":8}"""))
        assertEquals(
            listOf("round 10 20 100 50 r 25 0 4 25 #FF112233"),
            draw("""{"type":"shape","id":"a",$at,"fill":$ink,"radius":[999,0,4,30]}"""),
        )
        // A border lies inside the box: its middle is half its width in from the edge.
        assertEquals(
            listOf("round 10 20 100 50 r 8 8 8 8 #FF112233", "outline 11 21 98 48 r 7 7 7 7 w 2 #80FFFFFF"),
            draw("""{"type":"frame","id":"a",$at,"fill":$ink,"radius":8,"stroke":{"color":"#FFFFFF80","width":2}}"""),
        )
        assertEquals(
            listOf("ellipse 10 20 100 50 #FF112233", "ring 12 22 96 46 w 4 #FFFF0000"),
            draw("""{"type":"shape","id":"a","shape":"ellipse",$at,"fill":$ink,"stroke":{"color":$warn,"width":4}}"""),
        )
        assertEquals(
            listOf("line 10 20 110 70 w 3 #FFFF0000"),
            draw("""{"type":"shape","id":"a","shape":"line",$at,"stroke":{"color":$warn,"width":3}}"""),
        )
        assertEquals(emptyList(), draw("""{"type":"shape","id":"a",$at}"""))
    }

    @Test
    fun progress() {
        fun bar(value: String) = draw(
            """{"type":"progress","id":"a","box":{"left":0,"top":0,"width":200,"height":10},"track":"#000000","fill":"#FFFFFF","radius":5,"value":$value}""",
        )
        assertEquals(listOf("round 0 0 200 10 r 5 5 5 5 #FF000000", "round 0 0 50 10 r 5 5 5 5 #FFFFFFFF"), bar("0.25"))
        assertEquals(listOf("round 0 0 200 10 r 5 5 5 5 #FF000000"), bar("0"))
        // A bar narrower than its height keeps corners that fit.
        assertEquals("round 0 0 4 10 r 2 2 2 2 #FFFFFFFF", bar("0.02")[1])
        // Values out of range stay inside the track; an unknown value shows none.
        assertEquals("round 0 0 200 10 r 5 5 5 5 #FFFFFFFF", bar("\"{{ state.n }}\"")[1])
        assertEquals(1, bar("\"{{ nobody.knows }}\"").size)
    }

    @Test
    fun opacityReachesEverythingInside() {
        val s = page(
            """{"type":"frame","id":"a","opacity":0.5,"fill":"#FFFFFF","box":{"width":10,"height":10},"children":[
            {"type":"shape","id":"b","opacity":0.5,"fill":"#000000"},{"type":"shape","id":"c","opacity":0,"fill":"#000000"}]}""",
        ).scene()
        assertEquals(listOf("rect 0 0 10 10 #80FFFFFF", "rect 0 0 10 10 #40000000"), ops(s, "a"))
    }

    @Test
    fun clipEnclosesChildren() {
        assertEquals(
            listOf("clip 0 0 100 100 r 20 20 20 20", "rect -50 0 100 100 #FF000000", "end"),
            draw(
                """{"type":"frame","id":"a","clip":true,"radius":20,"box":{"width":100,"height":100},"children":[
                {"type":"shape","id":"b","fill":"#000000","box":{"left":-50,"top":0,"width":100,"height":100}}]}""",
            ),
        )
    }

    @Test
    fun textIsDrawnGlyphByGlyph() {
        // With Outfit at size 100, "AV" without kerning would put the V at 67.5; the pair moves it closer.
        val av = draw("""{"type":"text","id":"a","style":"${'$'}type.body","color":$ink,"text":"AV"}""").single()
        assertEquals("glyphs f0 size 100 #FF112233 y 100 A@0 V@", av.substringBeforeLast('@') + "@")
        // Spaces take room but draw nothing; the text ends at the right edge.
        val right = draw("""{"type":"text","id":"a","style":"${'$'}type.body","align":"end","text":"a b","box":{"left":0,"right":0}}""").single()
        assertEquals(2, right.count { it == '@' })
        assertEquals(true, right.substringAfterLast('@').toDouble() > 900.0)
    }

    @Test
    fun hiddenNodesDrawNothing() {
        assertEquals(emptyList(), draw("""{"type":"shape","id":"a","fill":"#000000","visibleWhen":"state.open"}"""))
    }

    @Test
    fun laterRulesWin() {
        val t = page(
            """{"type":"shape","id":"a","fill":"#000001","box":{"width":1,"height":1},
            "rules":[{"if":"state.n > 1","set":{"fill":"#000002"}},{"if":"state.n > 5","set":{"fill":"#000003"}}]}""",
        )
        val s = t.scene()
        assertEquals("rect 0 0 1 1 #FF000002", ops(s, "a").single())
        t.state.setNumber("n", 9.0)
        assertEquals("rect 0 0 1 1 #FF000003", ops(s, "a").single())
        t.state.setNumber("n", 0.0)
        assertEquals("rect 0 0 1 1 #FF000001", ops(s, "a").single())
    }

    @Test
    fun colourExpressionsAcceptTokens() {
        val t = page("""{"type":"shape","id":"a","box":{"width":1,"height":1},"fill":"{{ state.open ? '${'$'}color.warn' : '#00FF00' }}"}""")
        val s = t.scene()
        assertEquals("rect 0 0 1 1 #FF00FF00", ops(s, "a").single())
        t.state.setBoolean("open", true)
        assertEquals("rect 0 0 1 1 #FFFF0000", ops(s, "a").single())
    }
}
