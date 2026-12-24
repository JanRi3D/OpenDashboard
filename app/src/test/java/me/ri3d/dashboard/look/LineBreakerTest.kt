package me.ri3d.dashboard.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineBreakerTest {
    /** Every letter is one wide. */
    private fun lines(text: String, room: Int, most: Int, running: Boolean = false) = LineBreaker(most, running) { it.length.toFloat() }.lines(text, room.toFloat())

    @Test
    fun `breaks between words`() {
        assertEquals(listOf("Start Android", "Auto"), lines("Start Android Auto", 13, 2))
        assertEquals(listOf("Settings"), lines("Settings", 8, 1))
        assertEquals(emptyList<String>(), lines("", 8, 3))
        assertEquals(listOf("one", "two"), lines("one\ntwo", 20, 3))
    }

    @Test
    fun `cuts what does not fit`() {
        assertEquals(listOf("Setti…"), lines("Settings", 6, 1))
        assertEquals(listOf("A second", "song wit…"), lines("A second song with a rather long name", 9, 2))
        // A single word that is wider than its room.
        assertEquals(listOf("Donau…"), lines("Donaudampfschifffahrt", 6, 1))
        assertEquals(listOf("The", "Donau…"), lines("The Donaudampfschifffahrt", 6, 2))
    }

    @Test
    fun `leaves no short word alone on the last line`() {
        val text = "The profiles on this device are replaced now"
        assertEquals(listOf("The profiles on this device are replaced", "now"), lines(text, 41, 3))
        assertEquals(listOf("The profiles on this device are", "replaced now"), lines(text, 41, 3, running = true))
    }

    @Test
    fun `no line is ever wider than its room`() {
        val text = "OpenDashboard asks Open-Meteo.com about twice an hour. The service learns the place you choose, to about a kilometre, and the address of your connection."
        for (room in 4..160) for (most in 1..9) for (running in listOf(false, true)) {
            val lines = lines(text, room, most, running)
            assertTrue("$room $most", lines.size <= most && lines.all { it.length <= room })
            // Nothing gets lost as long as there are enough lines, however they are broken.
            if (lines(text, room, most).none { it.endsWith("…") }) assertEquals("$room $most", text, lines.joinToString(" "))
        }
    }
}
