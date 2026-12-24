package me.ri3d.dashboard.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier
import java.util.Locale

class SvgPathTest {
    /** Writes down where the strokes go. */
    private class Notes : SvgPath.Pen {
        val out = ArrayList<String>()
        val points = ArrayList<Pair<Float, Float>>()

        private fun note(sign: String, vararg at: Float) {
            out += sign + at.joinToString(" ") { "%.2f".format(Locale.US, it).trimEnd('0').trimEnd('.') }
            for (i in at.indices step 2) points += at[i] to at[i + 1]
        }

        override fun move(x: Float, y: Float) = note("M", x, y)
        override fun line(x: Float, y: Float) = note("L", x, y)
        override fun curve(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = note("C", x1, y1, x2, y2, x, y)
        override fun close() = note("Z")
    }

    private fun read(d: String) = Notes().also { SvgPath.read(d, it) }

    @Test
    fun `reads lines, far and near`() {
        assertEquals(listOf("M1 2", "L4 6", "L10 6", "L10 0", "L9 1", "Z", "L2 3"), read("M1 2l3 4H10V0l-1 1zl1 1").out)
        // Numbers without anything in between, and without a new letter.
        assertEquals(listOf("M1 1", "L.5 -.5", "L1.5 .25").map { it.replace("-.", "-0.").replace(" .", " 0.").replace("L.", "L0.") }, read("M1 1 .5-.5 1.5.25").out)
        assertEquals(listOf("M10 10", "L11 11", "L13 13"), read("m10 10 1 1 2 2").out)
    }

    @Test
    fun `reads curves and their short forms`() {
        assertEquals(listOf("M0 0", "C1 1 2 1 3 0", "C4 -1 5 -1 6 0"), read("M0 0C1 1 2 1 3 0S5-1 6 0").out)
        assertEquals(listOf("M0 0", "C2 4 4 4 6 0"), read("M0 0Q3 6 6 0").out)
        assertEquals(listOf("M0 0", "C0 0 5 -1 6 0"), read("M0 0S5-1 6 0").out)
    }

    @Test
    fun `reads arcs, also with flags that stick together`() {
        val half = read("M0 0a5 5 0 0 1 10 0")
        assertEquals("C0 -2.76 2.24 -5 5 -5", half.out[1])
        assertEquals(half.out, read("M0 0a5 5 0 0110 0").out)
        // The radius is too small to reach the end, so it grows.
        assertEquals(half.out, read("M0 0a1 1 0 0 1 10 0").out)
        assertEquals("L10 0", read("M0 0a0 5 0 0 1 10 0").out[1])
    }

    @Test
    fun `does not guess`() {
        assertThrows(IllegalArgumentException::class.java) { read("M0 0X5 5") }
        assertTrue(read("").out.isEmpty())
    }

    @Test
    fun `every icon can be read and stays in its field`() {
        val icons = Icon::class.java.declaredFields.filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        assertTrue(icons.size > 60)
        for (icon in icons) {
            icon.isAccessible = true
            val points = read(icon.get(null) as String).points
            assertTrue(icon.name, points.isNotEmpty() && points.all { (x, y) -> x in -1f..25f && y in -1f..25f })
        }
    }
}
