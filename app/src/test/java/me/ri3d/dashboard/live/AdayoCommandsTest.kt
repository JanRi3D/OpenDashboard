package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Order
import me.ri3d.dashboard.live.AdayoCar.Table
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdayoCommandsTest {
    private val car = AdayoCar()
    private val queue = AdayoCommands(car)
    private val sent = mutableListOf<Order>()

    init {
        car.speed = 0f
        fun put(table: Table, vararg fields: Pair<Int, Int>) {
            for ((number, value) in fields) car.put(table, number, value.toFloat(), true)
        }
        put(Table.HAS, 0 to 67, 5 to 1, 6 to 1, 9 to 1, 10 to 1, 33 to 1, 64 to 1)
        put(Table.BODY, 1 to 4, 111 to 1)
        put(Table.COMFORT, 60 to 1, 94 to 1, 95 to 1, 98 to 1, 99 to 1)
        put(Table.CLIMATE, 3 to 1, 12 to 0, 20 to 0)
    }

    @Test
    fun `only direct comfort controls may be used on the move and never in the test wizard`() {
        val controls = setOf(
            "climate.left", "climate.right", "climate.fan", "climate.air", "climate.auto", "climate.cool",
            "climate.max", "climate.loop", "climate.front", "climate.rear", "wheel.heat",
            "seat.left.heat", "seat.right.heat", "seat.left.cool", "seat.right.cool",
            "seat.rl.heat", "seat.rr.heat", "seat.rl.cool", "seat.rr.cool",
        )
        val moving = Signal.entries.filter { CarChange(it, 1f).allowed(false) }
        assertEquals(controls, moving.map { it.key }.toSet())
        for (signal in Signal.entries) {
            assertFalse(signal.key, CarChange(signal, 1f, checking = true).allowed(false))
            assertEquals(signal.key, signal.changes, CarChange(signal, 1f).allowed(true))
        }
    }

    @Test
    fun `starting to move discards just the mirror request and keeps the latest seat request`() {
        queue.add(CarChange(Signal.MIRRORS, 1f))
        queue.add(CarChange(Signal.HEAT_LEFT, 1f))
        queue.add(CarChange(Signal.HEAT_LEFT, 3f))
        queue.add(CarChange(Signal.VENT_RIGHT, 2f))
        queue.add(CarChange(Signal.WHEEL, 1f))
        while (queue.next(1000, { car.speed = 75f }, sent::add)) Unit
        assertEquals(listOf(
            Order(false, mapOf(93 to 4, 97 to 1)),
            Order(false, mapOf(94 to 1, 98 to 3)),
            Order(false, mapOf(120 to 2)),
        ), sent)
    }

    @Test
    fun `unknown speed in Drive permits climate but blocks mirrors and automatic test actions`() {
        queue.add(CarChange(Signal.HEAT_LEFT, 1f, checking = true))
        queue.add(CarChange(Signal.MIRRORS, 1f))
        queue.add(CarChange(Signal.FAN, 4f))
        while (queue.next(1000, { car.speed = 460.74f }, sent::add)) Unit
        assertEquals(listOf(Order(true, mapOf(0 to 1)), Order(true, mapOf(12 to 4))), sent)
    }

    @Test
    fun `a parked test rechecks motion before every part of a command`() {
        queue.add(CarChange(Signal.FAN, 3f, checking = true))
        queue.next(1000, { car.speed = if (sent.isEmpty()) 0f else 20f }, sent::add)
        assertEquals(listOf(Order(true, mapOf(0 to 1))), sent)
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
        assertEquals(listOf(Order(true, mapOf(0 to 1))), sent)
    }

    @Test
    fun `the seat heater cannot spill a large request into a neighbouring field`() {
        queue.add(CarChange(Signal.HEAT_LEFT, 200f))
        queue.add(CarChange(Signal.VENT_LEFT, 0f))
        while (queue.next(1000, { car.speed = 35f }, sent::add)) Unit
        assertEquals(listOf(Order(false, mapOf(93 to 4, 97 to 1)), Order(false, mapOf(93 to 4, 97 to 1))), sent)
    }
}
