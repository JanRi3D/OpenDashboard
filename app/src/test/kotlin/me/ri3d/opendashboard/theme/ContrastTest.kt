package me.ri3d.opendashboard.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    private val good = mapOf(
        "ground" to 0xFF000000.toInt(), "ink" to 0xFFFFFFFF.toInt(), "dim" to 0xFFA0A0A0.toInt(), "surface" to 0xFF0F0F0F.toInt(),
        "accent" to 0xFFFFFFFF.toInt(), "onAccent" to 0xFF000000.toInt(),
    )

    @Test
    fun ratios() {
        assertEquals(21.0, Contrast.ratio(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.001)
        assertEquals(1.0, Contrast.ratio(0xFF123456.toInt(), 0xFF123456.toInt()), 0.001)
        assertEquals(4.54, Contrast.ratio(0xFF767676.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }

    @Test
    fun onlyReadableColoursAreTakenOver() {
        assertTrue(Contrast.allows { good[it] })
        assertFalse("black on black", Contrast.allows { (good + ("ink" to 0xFF000000.toInt()))[it] })
        assertFalse("invisible ink", Contrast.allows { (good + ("ink" to 0x00FFFFFF))[it] })
        assertFalse("white cards", Contrast.allows { (good + ("surface" to 0xFFFFFFFF.toInt()))[it] })
        for (name in good.keys) assertFalse(name, Contrast.allows { (good - name)[it] })
    }
}
