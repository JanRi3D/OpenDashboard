package me.ri3d.dashboard.look

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

class LooksTest {
    private val zone = TimeZone.getDefault()

    @After
    fun giveBack() = TimeZone.setDefault(zone)

    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    private fun berlin(time: String) = Looks.hour(at(time), 52.52, 13.41)

    @Test
    fun `follows the sun in winter and in summer`() {
        // Sunrise is at 7:16 and sunset at 14:57, both in UTC.
        assertEquals(Hour.NIGHT, berlin("2026-12-24T06:20:00Z"))
        // It is not up yet, but the sky is.
        assertEquals(Hour.DAWN, berlin("2026-12-24T06:48:00Z"))
        assertEquals(Hour.DAWN, berlin("2026-12-24T07:16:00Z"))
        assertEquals(Hour.DAY, berlin("2026-12-24T11:00:00Z"))
        assertEquals(Hour.DUSK, berlin("2026-12-24T14:57:00Z"))
        assertEquals(Hour.DUSK, berlin("2026-12-24T15:25:00Z"))
        assertEquals(Hour.NIGHT, berlin("2026-12-24T17:00:00Z"))
        // Sunrise is at 2:43 and sunset at 19:33.
        assertEquals(Hour.DAWN, berlin("2026-06-21T02:43:00Z"))
        assertEquals(Hour.DAY, berlin("2026-06-21T05:00:00Z"))
        assertEquals(Hour.DUSK, berlin("2026-06-21T19:33:00Z"))
        assertEquals(Hour.NIGHT, berlin("2026-06-21T23:00:00Z"))
    }

    @Test
    fun `knows the other half of the world`() {
        assertEquals(Hour.DAY, Looks.hour(at("2026-12-24T02:00:00Z"), -33.87, 151.21))
        assertEquals(Hour.NIGHT, Looks.hour(at("2026-12-24T14:00:00Z"), -33.87, 151.21))
        assertEquals(Hour.DAY, Looks.hour(at("2026-06-21T21:00:00Z"), 37.77, -122.42))
        // The sun does not rise in Tromsø, nor does it set there.
        assertTrue((0..23).none { Looks.hour(at("2026-12-24T%02d:00:00Z".format(it)), 69.65, 18.96) == Hour.DAY })
        assertTrue((0..23).none { Looks.hour(at("2026-06-21T%02d:00:00Z".format(it)), 69.65, 18.96) == Hour.NIGHT })
    }

    @Test
    fun `goes by the clock where the place is not known`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        val hours = (0..23).map { Looks.hour(at("2026-12-23T23:00:00Z") + it * 3_600_000L) }
        assertEquals(List(6) { Hour.NIGHT } + List(3) { Hour.DAWN } + List(8) { Hour.DAY } + List(4) { Hour.DUSK } + List(3) { Hour.NIGHT }, hours)
    }

    @Test
    fun `mixes colours`() {
        assertEquals(rgb(0x808080), rgb(0x000000).mix(rgb(0xFFFFFF), .5f))
        assertEquals(rgb(0x102030), rgb(0x102030).mix(rgb(0xFFFFFF), 0f))
        assertEquals(0x80102030.toInt(), rgb(0x102030).fade(.5f))
        assertEquals(0x40102030, 0x80102030.toInt().fade(.5f))
    }
}
