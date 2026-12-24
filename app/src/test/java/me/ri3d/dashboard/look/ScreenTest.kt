package me.ri3d.dashboard.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTest {
    @Test
    fun `every radio gets the arrangement that fits`() {
        val wide = listOf(1920 to 720, 1280 to 480, 1280 to 400, 1600 to 600, 2000 to 800)
        val square = listOf(1280 to 720, 1024 to 600, 1280 to 800, 1920 to 1080, 1920 to 1200, 2000 to 1200)
        val compact = listOf(800 to 480, 1024 to 500, 600 to 1024, 720 to 1280, 768 to 1024)
        for ((form, screens) in mapOf(Form.WIDE to wide, Form.SQUARE to square, Form.COMPACT to compact)) for ((w, h) in screens) assertEquals("$w × $h", form, Screen.of(w, h).form)
    }

    @Test
    fun `on the screens of the design a unit is a pixel`() {
        for ((w, h) in listOf(1920 to 720, 1280 to 720, 800 to 480)) Screen.of(w, h).run {
            assertEquals(1f, unit, 0f)
            assertEquals(0f, moreW, 0f)
            assertEquals(0f, moreH, 0f)
        }
    }

    @Test
    fun `nothing of the design is ever cut off`() {
        for (w in 480..2600 step 40) for (h in 320..1600 step 40) Screen.of(w, h).run {
            assertTrue("$w × $h", moreW >= -.01f && moreH >= -.01f)
            assertEquals(w.toFloat(), this.w * unit, .1f)
        }
    }

    @Test
    fun `smaller units leave more room`() {
        val small = Screen.of(800, 480).scaled(.5f)
        assertEquals(.5f, small.unit, 0f)
        assertEquals(1600f, small.w, 0f)
        assertEquals(1600f - Form.SQUARE.w, small.moreW, 0f)
    }
}
