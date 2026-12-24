package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Order
import me.ri3d.dashboard.live.AdayoCar.Table
import me.ri3d.dashboard.live.AdayoCar.To
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdayoCommandsTest {
    private val car = AdayoCar()
    private val queue = AdayoCommands(car)
    private val sent = mutableListOf<Order>()

    private fun put(table: Table, vararg fields: Pair<Int, Int>) {
        for ((number, value) in fields) car.put(table, number, value.toFloat(), true)
    }

    init {
        car.speed = 0f
        put(Table.HAS, 0 to 67, 5 to 1, 6 to 1, 9 to 1, 10 to 1, 33 to 1, 64 to 1)
        put(Table.BODY, 1 to 4, 111 to 1)
        put(Table.COMFORT, 60 to 1, 94 to 1, 95 to 1, 98 to 1, 99 to 1)
        put(Table.CLIMATE, 3 to 1, 12 to 0, 20 to 0)
    }

    @Test
    fun `everything but the position of the seat may be asked for on the move, and nothing in the test wizard`() {
        val moving = Signal.entries.filter { CarChange(it, 1f).allowed(false) }
        assertEquals(Signal.entries.filter { it.changes } - Signal.PLACE, moving)
        assertFalse("standing at a light is not Park", CarChange(Signal.PLACE, 1f).allowed(stands = true, parked = false))
        assertFalse(CarChange(Signal.PLACE, 1f, checking = true).allowed(stands = true, parked = false))
        for (signal in Signal.entries) {
            assertFalse(signal.key, CarChange(signal, 1f, checking = true).allowed(false))
            assertEquals(signal.key, signal.changes, CarChange(signal, 1f).allowed(true))
        }
    }

    @Test
    fun `starting to move discards just the position of the seat and keeps the latest seat request`() {
        put(Table.HAS, 45 to 1)
        put(Table.BODY, 1 to 7)
        put(Table.COMFORT, 84 to 90, 85 to 91, 86 to 92, 87 to 93, 88 to 60, 89 to 61, 90 to 62)
        car.places = listOf(listOf(1, 2, 3, 4, 5, 6, 7))
        queue.add(CarChange(Signal.PLACE, 1f))
        queue.add(CarChange(Signal.MIRRORS, 1f))
        queue.add(CarChange(Signal.HEAT_LEFT, 1f))
        queue.add(CarChange(Signal.HEAT_LEFT, 3f))
        queue.add(CarChange(Signal.VENT_RIGHT, 2f))
        queue.add(CarChange(Signal.WHEEL, 1f))
        while (queue.next(1000, { car.speed = 75f }, sent::add)) Unit
        assertEquals(listOf(
            Order(To.REST, mapOf(31 to 2)),
            Order(To.REST, mapOf(93 to 4, 97 to 1)),
            Order(To.REST, mapOf(94 to 1, 98 to 3)),
            Order(To.REST, mapOf(120 to 2)),
        ), sent)
    }

    @Test
    fun `unknown speed in Drive permits everything but automatic test actions`() {
        queue.add(CarChange(Signal.HEAT_LEFT, 1f, checking = true))
        queue.add(CarChange(Signal.MIRRORS, 1f))
        queue.add(CarChange(Signal.FAN, 4f))
        while (queue.next(1000, { car.speed = 460.74f }, sent::add)) Unit
        assertEquals(listOf(Order(To.REST, mapOf(31 to 2)), Order(To.CLIMATE, mapOf(0 to 1)), Order(To.CLIMATE, mapOf(12 to 4))), sent)
    }

    @Test
    fun `a parked test rechecks motion before every part of a command`() {
        queue.add(CarChange(Signal.FAN, 3f, checking = true))
        queue.next(1000, { car.speed = if (sent.isEmpty()) 0f else 20f }, sent::add)
        assertEquals(listOf(Order(To.CLIMATE, mapOf(0 to 1))), sent)
    }

    @Test
    fun `a stale control or a closed connection cannot produce a write`() {
        queue.add(CarChange(Signal.HEAT_LEFT, 2f))
        car.put(Table.HAS, 5, 0f, true)
        queue.next(1000, {}, sent::add)
        queue.add(CarChange(Signal.FAN, 3f))
        queue.clear()
        assertFalse(queue.next(1010, {}, sent::add))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `revoking permission cancels the rest of a climate request`() {
        var permission = true
        val changes = AdayoCommands(car) { permission }
        changes.add(CarChange(Signal.FAN, 4f))
        changes.next(1000, {}) {
            sent.add(it)
            permission = false
        }
        assertEquals(listOf(Order(To.CLIMATE, mapOf(0 to 1))), sent)
    }

    @Test
    fun `the seat heater cannot spill a large request into a neighbouring field`() {
        queue.add(CarChange(Signal.HEAT_LEFT, 200f))
        queue.add(CarChange(Signal.VENT_LEFT, 0f))
        while (queue.next(1000, { car.speed = 35f }, sent::add)) Unit
        assertEquals(listOf(Order(To.REST, mapOf(93 to 4, 97 to 1)), Order(To.REST, mapOf(93 to 4, 97 to 1))), sent)
    }

    @Test
    fun `a saved position is only sent in Park`() {
        put(Table.HAS, 45 to 1)
        put(Table.COMFORT, 84 to 90, 85 to 91, 86 to 92, 87 to 93, 88 to 60, 89 to 61, 90 to 62)
        car.places = listOf(null, listOf(1, 2, 3, 4, 5, 6, 7))
        queue.add(CarChange(Signal.PLACE, 2f))
        queue.next(1000, {}, sent::add)
        assertTrue("the lever is in D", sent.isEmpty())
        put(Table.BODY, 1 to 7)
        queue.add(CarChange(Signal.PLACE, 1f))
        queue.add(CarChange(Signal.PLACE, 2f))
        queue.next(1000, {}, sent::add)
        assertEquals(listOf(Order(To.REST, mapOf(74 to 1, 75 to 2, 76 to 3, 77 to 4, 78 to 5, 79 to 6, 80 to 7))), sent)
    }
}
