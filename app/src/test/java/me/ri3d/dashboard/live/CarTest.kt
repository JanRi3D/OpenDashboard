package me.ri3d.dashboard.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarTest {
    private val forbidden = HashSet<Pair<Source, Signal>>()
    private var first = Source.RADIO
    private val car = Car({ source, signal -> source to signal !in forbidden }) { first }

    @Test
    fun `the first source that knows a value counts`() {
        assertNull(car[Signal.SPEED])
        car.set(Source.POSITION, Signal.SPEED, 70f)
        assertEquals(Source.POSITION, car.from(Signal.SPEED))
        car.set(Source.OBD, Signal.SPEED, 71f)
        assertEquals(71f, car.speed, 0f)
        car.set(Source.RADIO, Signal.SPEED, 72f)
        assertEquals(72f, car.speed, 0f)
        first = Source.OBD
        car.sort()
        assertEquals(71f, car.speed, 0f)
    }

    @Test
    fun `a speed that no car reaches is none`() {
        car.set(Source.OBD, Signal.SPEED, 50f)
        for (speed in listOf(460.74f, 301f, -1f)) {
            car.set(Source.RADIO, Signal.SPEED, 30f)
            car.set(Source.RADIO, Signal.SPEED, speed)
            assertEquals(50f, car.speed, 0f)
        }
        car.set(Source.OBD, Signal.SPEED, 1000f)
        assertFalse(car.knows(Signal.SPEED))
        assertFalse(car.moves)
    }

    @Test
    fun `another source steps in when one falls silent`() {
        car.set(Source.RADIO, Signal.FUEL, 60f)
        car.set(Source.OBD, Signal.FUEL, 58f)
        assertEquals(60f, car[Signal.FUEL])
        car.set(Source.RADIO, Signal.FUEL, null)
        assertEquals(58f, car[Signal.FUEL])
        car.forget(Source.OBD)
        assertNull(car[Signal.FUEL])
        assertFalse(car.knows(Signal.FUEL))
    }

    @Test
    fun `a source that may not say something is not asked`() {
        car.set(Source.RADIO, Signal.FUEL, 60f)
        car.set(Source.OBD, Signal.FUEL, 58f)
        forbidden += Source.RADIO to Signal.FUEL
        car.sort()
        assertEquals(58f, car[Signal.FUEL])
        assertEquals(60f, car.said(Source.RADIO)[Signal.FUEL])
        forbidden += Source.OBD to Signal.FUEL
        car.sort()
        assertNull(car[Signal.FUEL])
    }

    @Test
    fun `only what can be seen counts as a change`() {
        assertTrue(car.set(Source.RADIO, Signal.SPEED, 50f))
        assertFalse(car.set(Source.RADIO, Signal.SPEED, 50.1f))
        assertTrue(car.set(Source.RADIO, Signal.SPEED, 51f))
        // Slowly is not never: the value itself is always kept.
        var changes = 0
        for (i in 1..100) if (car.set(Source.RADIO, Signal.SPEED, 51f + i * .1f)) changes++
        assertEquals(20, changes)
        assertEquals(61f, car.speed, .001f)
        assertTrue(car.set(Source.RADIO, Signal.INSIDE, 21f))
        assertTrue(car.set(Source.RADIO, Signal.INSIDE, 21.1f))
        assertFalse(car.set(Source.RADIO, Signal.INSIDE, 21.1f))
        assertTrue(car.set(Source.RADIO, Signal.INSIDE, null))
        assertFalse(car.set(Source.RADIO, Signal.INSIDE, null))
    }

    @Test
    fun `knows when it moves, reverses and warns`() {
        assertFalse(car.moves)
        car.set(Source.RADIO, Signal.SPEED, 2.5f)
        assertFalse(car.moves)
        car.set(Source.RADIO, Signal.SPEED, 8f)
        assertTrue(car.moves)
        car.set(Source.RADIO, Signal.GEAR, 1f)
        assertTrue(car.reverses)
        assertNull(car.warning)
        for (signal in Signal.MINOR) car.set(Source.RADIO, signal, 1f)
        assertNull("washer fluid does not take over the home screen", car.warning)
        for (signal in (Signal.WARNINGS - Signal.MINOR).reversed()) {
            car.set(Source.RADIO, signal, 1f)
            // The most serious one is always the one that is shown.
            assertEquals(signal, car.warning)
        }
        assertEquals(Signal.WARN_OIL, car.warning)
    }

    @Test
    fun `every name of the interface stands for one signal`() {
        assertEquals(Signal.entries.size, Signal.entries.map { it.key }.toSet().size)
        for (signal in Signal.entries) assertEquals(signal, Signal[signal.key])
        assertNull(Signal["brakes.release"])
    }

    @Test
    fun `what is only read cannot be changed`() {
        val changes = Signal.entries.filter { it.changes }.map { it.kind }.toSet()
        assertEquals(setOf(Signal.Kind.CLIMATE, Signal.Kind.SEATS, Signal.Kind.WINDOWS, Signal.Kind.MIRRORS, Signal.Kind.LIGHT, Signal.Kind.LOCKS, Signal.Kind.CAMERAS), changes)
        assertFalse(Signal.SPEED.changes || Signal.GEAR.changes || Signal.WARN_BRAKES.changes || Signal.DOOR_FL.changes)
    }
}
