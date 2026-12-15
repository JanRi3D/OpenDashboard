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

    private companion object {
        const val EXPECTED_SIZE = 111348
        const val EXPECTED_PRINT = -1299139393
    }
}
