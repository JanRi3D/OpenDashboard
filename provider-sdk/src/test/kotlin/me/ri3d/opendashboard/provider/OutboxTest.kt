package me.ri3d.opendashboard.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutboxTest {
    private val box = Outbox()
    private val reader = Outbox.Reader()

    private fun set(key: String, number: Double, at: Long) = box.set(key, Outbox.Value(Kinds.NUMBER, number, null, at))

    private fun take(at: Long): String? = box.take(reader, at)?.let { b -> b.keys.indices.joinToString { "${b.keys[it]}=${b.values[it].number.toInt()}@${b.values[it].measured}" } }

    private fun want(vararg keys: String) = box.want(reader, arrayOf(*keys), IntArray(keys.size) { 100 }, IntArray(keys.size) { 2_000 })

    @Test
    fun onlyWhatIsWantedIsSent() {
        set("a", 1.0, 0)
        set("b", 2.0, 0)
        assertNull(take(0))
        want("b")
        assertEquals("b=2@0", take(10))
        assertNull(take(500))
    }

    @Test
    fun valuesKeepToThePaceAndTheLastOneIsNotForgotten() {
        want("a")
        set("a", 1.0, 0)
        assertEquals("a=1@0", take(0))
        set("a", 2.0, 20)
        set("a", 3.0, 40)
        assertNull(take(40))
        assertEquals(60, reader.due)
        assertEquals("a=3@40", take(100))
        assertEquals(-1, reader.due)
    }

    /** Otherwise the launcher could not tell a car that stands still from an adapter that was pulled out. */
    @Test
    fun anUnchangedValueIsSaidAgainBeforeItCountsAsOld() {
        want("a")
        set("a", 1.0, 0)
        take(0)
        set("a", 1.0, 300)
        assertNull(take(300))
        set("a", 1.0, 700)
        assertEquals("a=1@700", take(700))
        // Nobody measured again: silence is the truth.
        assertNull(take(5_000))
        box.confirm(5_100)
        assertEquals("a=1@5100", take(5_100))
    }

    /** Android refuses messages while another app fills the launcher's inbox. */
    @Test
    fun whatDidNotArriveIsSaidAgainAtTheSamePace() {
        want("a", "b")
        set("a", 1.0, 0)
        set("b", 2.0, 0)
        take(0)
        box.lost(reader, "a")
        box.lost(reader, "unknown")
        assertNull(take(50))
        assertEquals(50, reader.due)
        assertEquals("a=1@0", take(100))
        assertNull(take(200))
    }

    @Test
    fun wantingMoreDoesNotRepeatWhatIsKnown() {
        want("a")
        set("a", 1.0, 0)
        set("b", 2.0, 0)
        take(0)
        want("a", "b")
        assertEquals("b=2@0", take(200))
        want()
        set("a", 5.0, 300)
        assertNull(take(400))
    }
}
