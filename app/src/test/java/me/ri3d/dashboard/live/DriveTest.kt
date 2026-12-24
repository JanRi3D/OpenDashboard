package me.ri3d.dashboard.live

import me.ri3d.dashboard.memory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveTest {
    private var now = 1_798_000_000_000L

    private fun Drive.go(kmh: Float, seconds: Int) = repeat(seconds) {
        now += 1000
        tick(1.0, kmh, now)
    }

    @Test
    fun `counts the way and the time`() {
        val drive = Drive(null)
        assertNull(drive.trip)
        drive.go(60f, 1800)
        val trip = drive.trip!!
        assertEquals(30f, trip.km, .01f)
        assertEquals(1800, trip.seconds)
        assertEquals(60f, trip.average, .1f)
        assertTrue(trip.runs)
    }

    @Test
    fun `a stop belongs to the trip`() {
        val drive = Drive(null)
        drive.go(60f, 600)
        drive.go(0f, 300)
        assertFalse(drive.trip!!.runs)
        drive.go(60f, 600)
        assertEquals(1500, drive.trip!!.seconds)
        assertEquals(20f, drive.trip!!.km, .01f)
    }

    @Test
    fun `half an hour of rest ends it`() {
        val drive = Drive(null)
        drive.go(60f, 600)
        drive.go(0f, 1801)
        // It is shown as the last trip until the next one begins.
        assertEquals(10f, drive.trip!!.km, .01f)
        drive.go(60f, 60)
        assertEquals(1f, drive.trip!!.km, .01f)
        assertEquals(60, drive.trip!!.seconds)
    }

    @Test
    fun `a speed that is only noise moves nothing`() {
        val drive = Drive(null)
        drive.go(2.4f, 3600)
        assertNull(drive.trip)
    }

    @Test
    fun `a radio that was asleep adds no way`() {
        val drive = Drive(null)
        drive.go(60f, 600)
        drive.tick(500.0, 60f, now)
        drive.go(60f, 1)
        assertEquals(10.02f, drive.trip!!.km, .01f)
    }

    @Test
    fun `goes on after the app has started again`() {
        val store = memory()
        Drive(store).run {
            begin(now)
            go(60f, 600)
            go(0f, 60)
        }
        now += 600_000
        val again = Drive(store).apply { begin(now) }
        assertEquals(10f, again.trip!!.km, .01f)
        assertFalse(again.trip!!.runs)
        again.go(60f, 60)
        assertEquals(11f, again.trip!!.km, .01f)

        val later = Drive(store).apply { begin(now + 3 * 3600_000) }
        later.go(60f, 60)
        assertEquals(1f, later.trip!!.km, .01f)
    }

    @Test
    fun `a trip that was too fast to be true is forgotten`() {
        val store = memory()
        Drive(store).run {
            begin(now)
            go(461f, 420)
        }
        val again = Drive(store).apply { begin(now) }
        assertNull(again.trip)
        // The time it stands before it leaves does not belong to the new one.
        again.go(0f, 600)
        again.go(60f, 60)
        assertEquals(60, again.trip!!.seconds)
        assertEquals(60f, again.trip!!.average, .1f)
    }

    @Test
    fun `a clock in the past begins a new trip`() {
        val store = memory()
        Drive(store).run {
            begin(now)
            go(60f, 600)
            go(0f, 60)
        }
        now = 1_262_304_000_000
        val again = Drive(store).apply { begin(now) }
        again.go(60f, 60)
        assertEquals(1f, again.trip!!.km, .01f)
    }
}
