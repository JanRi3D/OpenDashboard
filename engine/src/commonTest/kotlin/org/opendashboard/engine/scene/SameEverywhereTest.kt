package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.readFixture
import org.opendashboard.engine.theme.TokenTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Equal input gives equal drawing operations: on every target, and however the scene got to its state. */
class SameEverywhereTest {
    @Test
    fun matchesTheReferenceFrames() {
        for (case in ReferenceFrames.cases) {
            val expected = readFixture("themes/minimal-black/expected/${case.name}.txt").decodeToString().replace("\r\n", "\n")
            assertEquals(expected, ReferenceFrames.render(case), case.name)
        }
    }

    /** Random numbers that are the same on every target. */
    private class Dice(private var state: Int) {
        fun next(below: Int): Int {
            state = state * 1103515245 + 12345
            return (state ushr 16) % below
        }

        fun chance(percent: Int) = next(100) < percent

        fun <T> pick(vararg items: T): T = items[next(items.size)]
    }

    /** Writes a random but valid node tree. */
    private class Generator(private val dice: Dice) {
        private var count = 0

        private fun size() = dice.pick("${dice.next(300)}", "${dice.next(300)}.${dice.next(1000)}", "\"${dice.next(100)}%\"")

        private fun box(inFlow: Boolean, root: Boolean): String {
            if (root) return "{}"
            val p = ArrayList<String>()
            if (!inFlow) {
                when (dice.next(4)) {
                    0 -> p.add("\"left\":${size()}")
                    1 -> p.add("\"right\":${size()}")
                    2 -> p.add("\"centerX\":${size()}")
                }
                when (dice.next(4)) {
                    0 -> p.add("\"top\":${size()}")
                    1 -> p.add("\"bottom\":${size()}")
                    2 -> p.add("\"centerY\":${size()}")
                }
            } else if (dice.chance(25)) {
                p.add("\"grow\":${1 + dice.next(3)}")
            }
            if (dice.chance(40)) p.add("\"width\":${size()}")
            if (dice.chance(40)) p.add("\"height\":${size()}")
            if (dice.chance(10)) p.add("\"aspect\":${1 + dice.next(3)}.${dice.next(10)}")
            if (dice.chance(10)) p.add("\"maxWidth\":${50 + dice.next(300)}")
            if (dice.chance(10)) p.add("\"minHeight\":${dice.next(100)}")
            return p.joinToString(",", "{", "}")
        }

        private fun color() = dice.pick("\"#12345680\"", "\"\$color.ink\"", "\"\$color.warn\"", "\"{{ b.${dice.next(3)}x ? '#00FF00' : '\$color.ink' }}\"").replace("b.0x", "b.x0").replace("b.1x", "b.x1").replace("b.2x", "b.x2")

        fun node(depth: Int, inFlow: Boolean, root: Boolean = false): String {
            val id = "n${count++}"
            val common = StringBuilder("\"id\":\"$id\",\"box\":${box(inFlow, root)}")
            if (!root && dice.chance(25)) common.append(",\"visibleWhen\":\"b.x${dice.next(3)}\"")
            if (dice.chance(15)) common.append(",\"opacity\":0.${1 + dice.next(9)}")
            val type = if (root) 0 else if (depth >= 5) 1 + dice.next(3) else dice.next(5) % 4
            when (type) {
                0 -> {
                    val layout = dice.pick("free", "row", "column", "grid")
                    val align = dice.pick("start", "center", "end", "stretch", if (layout == "row") "baseline" else "start")
                    val columns = if (layout == "grid") ",\"columns\":${1 + dice.next(3)}" else ""
                    val justify = dice.pick("start", "center", "end", "between")
                    val children = (0 until 1 + dice.next(4)).joinToString(",") { node(depth + 1, layout != "free") }
                    if (dice.chance(50)) common.append(",\"fill\":${color()}")
                    if (dice.chance(30)) common.append(",\"stroke\":{\"color\":${color()},\"width\":${1 + dice.next(4)}}")
                    if (dice.chance(30)) common.append(",\"radius\":${dice.next(40)}")
                    if (dice.chance(30)) common.append(",\"padding\":[${dice.next(20)},${dice.next(20)},${dice.next(20)},${dice.next(20)}]")
                    if (dice.chance(15)) common.append(",\"clip\":true")
                    return """{"type":"frame",$common,"layout":{"type":"$layout","gap":${dice.next(20)},"align":"$align","justify":"$justify"$columns},"children":[$children]}"""
                }

                1 -> {
                    val text = dice.pick("Range 420 km", "AVATAR", "{{ t.x }}", "{{ round(n.x * 7) }} km/h", "{{ missing.key }}")
                    val style = """{"font":"Outfit","size":${8 + dice.next(60)}.${dice.next(100)},"tracking":${dice.pick("0", "-0.02", "0.05")},"digits":"${dice.pick("tabular", "proportional")}"}"""
                    return """{"type":"text",$common,"text":"$text","style":$style,"color":${color()},"maxLines":${dice.next(3)},"align":"${dice.pick("start", "center", "end")}"}"""
                }

                2 -> return """{"type":"shape",$common,"shape":"${dice.pick("rect", "ellipse")}","fill":${color()}}"""
                else -> return """{"type":"progress",$common,"track":${color()},"fill":${color()},"radius":${dice.next(9)},"value":"{{ n.x }}"}"""
            }
        }
    }

    private fun roll(dice: Dice, data: DataStore) {
        for (i in 0 until 3) if (dice.chance(50)) data.setBoolean("b.x$i", dice.chance(50))
        if (dice.chance(50)) data.setNumber("n.x", dice.next(1000) / 999.0)
        if (dice.chance(50)) data.setText("t.x", dice.pick("short", "a text that is a good deal longer", "", "12:47"))
    }

    @Test
    fun randomThemes() {
        var print = 17
        var operations = 0
        for (seed in 1..300) {
            val dice = Dice(seed * 7919)
            val page = Generator(dice).node(0, inFlow = false, root = true)
            val t = TestTheme(page)
            roll(dice, t.data)
            val s = t.scene()
            var frame = s.update()
            for (step in 0 until 4) {
                roll(dice, t.data)
                frame = s.update()
                // A scene that followed the changes shows the same as one that is built new from the same data.
                val fresh = Scene.build(t.theme, "main", s.match, t.data, t.state, TokenTable(t.theme), Formats(), t.diagnostics)!!
                assertEquals(ReferenceFrames.text(fresh.update()), ReferenceFrames.text(frame), "seed $seed step $step: $page")
                print = print * 31 + frame.fingerprint()
                operations += frame.flat().size
            }
            assertFalse(s.layoutBudgetUsedUp, "seed $seed")
            assertEquals(emptyList(), t.diagnostics.items.filter { it.code != "box.ignored" }.map { it.toString() }, "seed $seed")
        }
        // One number for 1,200 frames. Every target has to arrive at the same one.
        assertEquals("$EXPECTED_SIZE $EXPECTED_PRINT", "$operations $print")
    }

    /** One page with everything a painter has to know, in motion. The random themes know rectangles, texts and levels only. */
    private val everything = """{"type":"frame","id":"root","fill":{"gradient":"linear","from":[0.1,0],"to":[0.7,1.1],"stops":[{"color":"#102030"},{"at":0.35,"color":"#40506080"},{"color":"#000000"}]},"children":[
        {"type":"shape","id":"ball","shape":"ellipse","box":{"left":20,"top":20,"width":"17.3%","height":91.7},"shadow":{"x":3,"y":7.7,"blur":13,"color":"#00000099"},
         "fill":{"gradient":"radial","center":[0.3,0.4],"radius":[0.7,0.6],"stops":[{"color":"#FFEEDD"},{"color":"{{ n.x > 0.5 ? '#AA3311' : '${'$'}color.warn' }}"}]},
         "stroke":{"color":"#FFFFFF66","width":3.3},"rotate":"{{ n.x * 123.4 }}","scale":"{{ 0.6 + n.x }}","translate":["{{ n.x * 77.7 }}","{{ 0 - n.x }}"],"pivot":[0.25,0.8],
         "transitions":{"rotate":{"duration":333,"easing":"ease-in-out"},"scale":{"duration":410,"easing":[0.3,1.4,0.6,1]},"translate":{"duration":280},"fill":{"duration":300}}},
        {"type":"gauge","id":"gauge","value":"{{ n.x }}","track":"#333333","fill":"#33CC99","thickness":11.1,"cap":"round","box":{"left":240,"top":10,"width":130,"height":130},"transitions":{"value":{"duration":700,"easing":"ease-out"}}},
        {"type":"shape","id":"arc","shape":"arc","start":-33.3,"end":211.1,"stroke":{"color":"#FFFFFF","width":2.5,"cap":"square"},"box":{"left":400,"top":10,"width":90,"height":60}},
        {"type":"shape","id":"line","shape":"line","stroke":{"color":"#FFFFFF","width":1.5},"box":{"left":400,"top":90,"width":90,"height":31}},
        {"type":"shape","id":"wave","shape":"path","path":"M0 5c3-9 7 9 10 0s3.3-4 5-1.7A4 3 25 0 1 19 9t-3 2q-5 4-9 1L1 11z","pathSize":[20,14],"fill":"#8899AA","stroke":{"color":"#FFFFFF","width":1.2,"join":"round"},"box":{"left":520,"top":12,"width":133,"height":77}},
        {"type":"progress","id":"up","value":"{{ n.x }}","track":"#222222","fill":"#DDDDDD","direction":"up","radius":5,"box":{"left":680,"top":10,"width":12,"height":120}},
        {"type":"image","id":"art","src":"{{ media.albumArt }}","fit":"cover","radius":[4,8,12,16],"opacity":"{{ 1 - n.x / 3 }}","box":{"left":720,"top":10,"width":120,"height":97.3}},
        {"type":"image","id":"round","src":"assets/tick.svg","color":"${'$'}color.warn","box":{"left":860,"top":10,"width":66.6,"height":50}},
        {"type":"shape","id":"ring","shape":"ellipse","stroke":{"color":"#FFFFFF","width":4},"box":{"left":860,"top":80,"width":60,"height":60}},
        {"type":"scroll","id":"list","direction":"horizontal","layout":{"type":"row","gap":7.5},"radius":14,"stroke":{"color":"#FFFFFF","width":1},"box":{"left":20,"bottom":12,"width":700,"height":240},"children":[
         {"type":"repeat","id":"apps","source":"apps.all","as":"app","where":"!contains(app.label, 'x')","layout":{"type":"row","gap":12,"align":"center"},
          "enter":{"from":{"opacity":0,"scale":0.8,"translate":[0,40]},"motion":{"duration":450,"easing":"ease-out"},"stagger":70},
          "template":{"type":"frame","id":"tile","layout":{"type":"column","gap":6,"align":"center"},"padding":[10,14],"fill":"#FFFFFF1A","radius":9,"children":[
           {"type":"icon","id":"icon","icon":"{{ app.icon }}","size":64,"radius":12},{"type":"icon","id":"mark","icon":"assets/tick.svg","size":22.2,"color":"{{ app.on ? '#44FF88' : '#777777' }}"},
           {"type":"text","id":"label","text":"{{ upper(app.label) }}","style":{"font":"Outfit","size":23.5,"tracking":0.03}}]}}]},
        {"type":"text","id":"sum","text":"{{ format(n.x, '0.00') }} of {{ count(apps.all) }}","style":"${'$'}type.body","color":"#FFFFFFCC","box":{"right":10,"bottom":5},"visibleWhen":"n.x > 0.2"}
    ]}"""

    @Test
    fun everyOperationInMotion() {
        val t = TestTheme(everything)
        t.files.putText(
            "assets/tick.svg",
            """<svg viewBox="0 0 24 20"><g transform="rotate(7 12 10) scale(.95)"><path d="M4 12l6 6L20 6" fill="none" stroke="#000" stroke-width="2"/><circle cx="18" cy="4" r="2.5"/></g></svg>""",
        )
        val names = listOf("Maps", "Music", "Fax", "Phone", "Radio")
        t.data.setImage("media.albumArt", ImageValue(7, 400, 301))
        t.data.setList("apps.all", ItemList(names.mapIndexed { i, n -> Item(mapOf("label" to n, "icon" to ImageValue(i + 10, 96, 96), "on" to (i % 2 == 0))) }))
        t.data.setNumber("n.x", 0.1)
        val s = t.scene()
        val dice = Dice(4711)
        val seen = HashSet<Int>()
        var print = 17
        var operations = 0
        for (step in 0 until 400) {
            if (step % 40 == 0) t.data.setNumber("n.x", dice.next(1000) / 999.0)
            if (step % 90 == 30) s.scrollTo(s.find("list")!!, dice.next(400) * 0.77)
            val frame = s.update(1000.0 + step * 16.7)
            for (layer in frame.layers) {
                var p = 0
                while (p < layer.size) {
                    seen.add(layer.ops[p])
                    p += 1 + Ops.argumentCount(layer.ops, p)
                }
            }
            print = print * 31 + frame.fingerprint()
            operations += frame.flat().size
        }
        assertEquals((1..17).toList(), seen.sorted())
        assertEquals("$MOTION_SIZE $MOTION_PRINT", "$operations $print")
    }

    private companion object {
        // 400 frames of a page in motion.
        const val MOTION_SIZE = 197320
        const val MOTION_PRINT = -987101191
        const val EXPECTED_SIZE = 111348
        const val EXPECTED_PRINT = -1299139393
    }
}
