package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Order
import me.ri3d.dashboard.live.AdayoCar.Table
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The numbers in here are made up after the maker's own apps. Only the speed that is none was seen in a car. */
class AdayoCarTest {
    private val car = AdayoCar()
    private var now = 1000L

    init {
        // The nonzero defaults from the HM4Q02D service, before the first packet.
        val initial = Table.entries.associateWith { FloatArray(it.size) }
        fun defaults(table: Table, value: Int, vararg fields: Int) {
            for (field in fields) initial.getValue(table)[field] = value.toFloat()
        }
        defaults(Table.CLIMATE, 1, 3, 25)
        defaults(Table.CLIMATE, 15, 8)
        defaults(Table.CLIMATE, 18, 17, 18, 19)
        defaults(Table.BODY, 3, 79)
        defaults(Table.COMFORT, 1, 2, 7, 30, 48, 54, 55, 63, 65, 66, 69, 70)
        defaults(Table.COMFORT, 2, 6, 24, 25, 26, 27, 28, 29, 47, 67, 71)
        defaults(Table.COMFORT, 4, 46)
        defaults(Table.PARKING, 4, 11)
        for ((table, row) in initial) for ((field, value) in row.withIndex()) {
            if (table.isRead(field)) car.put(table, field, value, false)
        }
    }

    private fun say(table: Table, vararg numbers: Pair<Int, Int>) {
        for ((number, value) in numbers) car.put(table, number, value.toFloat(), true)
    }

    private fun has(vararg numbers: Pair<Int, Int>) = say(Table.HAS, *numbers)
    private fun tells(signal: Signal) = car.tells(now)[signal]
    private fun orders(signal: Signal, value: Int, now: Long = 0) = car.orders(signal, value.toFloat(), now)
    private fun air(number: Int, value: Int) = Order(true, mapOf(number to value))
    private fun rest(vararg settings: Pair<Int, Int>) = Order(false, mapOf(*settings))

    @Test
    fun `says nothing before the car does`() {
        has(0 to 67, 3 to 1, 5 to 1, 31 to 1, 64 to 1)
        assertEquals(emptyMap<Signal, Float>(), car.tells(now))
        car.speed = 0f
        assertEquals(mapOf(Signal.SPEED to 0f), car.tells(now))
    }

    @Test
    fun `forgets everything when the service is gone`() {
        car.speed = 50f
        car.volts = 14.1f
        say(Table.BODY, 1 to 4)
        assertEquals(3f, tells(Signal.GEAR))
        assertEquals(14.1f, tells(Signal.VOLTAGE))
        car.forget()
        assertEquals(emptyMap<Signal, Float>(), car.tells(now))
    }

    @Test
    fun `a value unlike its factory default proves the first report even if it is zero`() {
        car.put(Table.CLIMATE, 3, 0f, false)
        assertEquals(0f, tells(Signal.FAN))
        has(0 to 1, 5 to 1)
        car.put(Table.COMFORT, 6, 1f, false)
        assertEquals(0f, tells(Signal.HEAT_LEFT))
    }

    @Test
    fun `a new connection cannot reuse the previous Park reading or seat levels`() {
        has(0 to 67, 5 to 1)
        say(Table.BODY, 1 to 7)
        say(Table.COMFORT, 94 to 4)
        car.forget()
        assertFalse(car.stands)
        say(Table.BODY, 7 to 1)
        say(Table.COMFORT, 60 to 1)
        assertNull(tells(Signal.GEAR))
        assertNull(tells(Signal.HEAT_LEFT))
    }

    @Test
    fun `the full reader covers every indexed field except the four key bytes`() {
        val fields = Table.entries.sumOf { t -> (0 until t.size).count(t::isRead) }
        assertEquals(400, fields)
        assertTrue(Table.BODY.isRead(94))
        assertTrue(Table.COMFORT.isRead(91))
        assertFalse(Table.COMFORT.isRead(-1))
        assertFalse(Table.BODY.isRead(115))
        assertTrue((80..83).none { Table.COMFORT.isRead(it) })
    }

    @Test
    fun `missing seat feedback is not the highest setting`() {
        has(0 to 67, 5 to 1, 9 to 1, 64 to 1)
        say(Table.COMFORT, 94 to 7, 98 to 5)
        say(Table.BODY, 111 to 7)
        assertNull(tells(Signal.HEAT_LEFT))
        assertNull(tells(Signal.VENT_LEFT))
        assertNull(tells(Signal.WHEEL))
        say(Table.COMFORT, 94 to 1, 98 to 4)
        say(Table.BODY, 111 to 2)
        assertEquals(0f, tells(Signal.HEAT_LEFT))
        assertEquals(3f, tells(Signal.VENT_LEFT))
        assertEquals(1f, tells(Signal.WHEEL))
    }

    @Test
    fun `unknown speed never rounds down a fractional gear to Park`() {
        car.put(Table.BODY, 1, 7.5f, true)
        assertFalse(car.stands)
        assertNull(tells(Signal.GEAR))
    }

    @Test
    fun `a failed read does not become an active climate or a zero gear`() {
        car.put(Table.BODY, 1, Float.NaN, false)
        car.put(Table.CLIMATE, 3, Float.NaN, false)
        assertTrue(car.tells(now).isEmpty())
    }

    @Test
    fun `climate loss and sentinel levels do not advertise false values`() {
        say(Table.CLIMATE, 3 to 0, 27 to 1, 17 to 23, 12 to 15, 8 to 15)
        assertNull(tells(Signal.FAN))
        assertEquals(-1f, tells(Signal.AIR))
        say(Table.CLIMATE, 20 to 1, 31 to 1, 38 to 24)
        assertNull(tells(Signal.MAX))
        assertEquals(24f, tells(Signal.INSIDE))
    }

    @Test
    fun `windscreen only is a fifth outlet independent of defrost`() {
        say(Table.CLIMATE, 3 to 0, 8 to 4, 0 to 0)
        assertEquals(4f, tells(Signal.AIR))
        assertEquals(0f, tells(Signal.FRONT))
        assertEquals(listOf(air(13, 4)), orders(Signal.AIR, 4))
    }

    @Test
    fun `the rear row has independent paired heating and ventilation on equipped ICE15 cars`() {
        has(0 to 67, 53 to 1, 54 to 1)
        say(Table.COMFORT, 96 to 3, 97 to 1, 100 to 1, 101 to 4)
        val levels = car.tells(now).mapKeys { it.key.key }
        assertEquals(2f, levels["seat.rl.heat"])
        assertEquals(0f, levels["seat.rl.cool"])
        assertEquals(0f, levels["seat.rr.heat"])
        assertEquals(3f, levels["seat.rr.cool"])
        assertEquals(listOf(rest(95 to 4, 99 to 1)), orders(Signal["seat.rl.heat"]!!, 3))
        assertEquals(listOf(rest(96 to 1, 100 to 2)), orders(Signal["seat.rr.cool"]!!, 1))
        has(54 to 0)
        assertNull(tells(Signal["seat.rr.cool"]!!))
        has(0 to 1)
        assertNull(tells(Signal["seat.rl.heat"]!!))
        assertTrue(orders(Signal["seat.rl.heat"]!!, 2).isEmpty())
    }

    @Test
    fun `a charge reading prefers the cluster and falls back to tenths of a percent`() {
        fun charge() = car.tells(now).entries.find { it.key.key == "charge" }?.value
        say(Table.BODY, 104 to 72, 108 to 705)
        assertEquals(72f, charge())
        say(Table.BODY, 104 to 127)
        assertEquals(70.5f, charge())
        say(Table.BODY, 108 to 1023)
        assertNull(charge())
    }

    @Test
    fun `the climate has independent air quality and rear readings`() {
        has(4 to 1, 27 to 1, 21 to 1, 22 to 1)
        say(Table.CLIMATE, 3 to 0, 17 to 23, 18 to 21, 19 to 20, 1 to 1, 24 to 6, 28 to 1)
        fun data() = car.tells(now).mapKeys { it.key.key }
        val before = data()
        assertEquals(1f, before["climate.power"])
        assertEquals(1f, before["climate.aqs"])
        assertEquals(6f, before["pm25"])
        assertEquals(20f, before["climate.rear.temp"])
        assertEquals(1f, before["climate.rear.active"])
        assertEquals(23f, tells(Signal.TEMP_LEFT))
        assertEquals(21f, tells(Signal.TEMP_RIGHT))
        say(Table.CLIMATE, 26 to 1, 33 to 1, 3 to 1)
        val after = data()
        assertEquals(0f, after["climate.power"])
        assertNull(after["pm25"])
        assertNull(after["climate.rear.active"])
        assertNull(after["climate.rear.temp"])
        say(Table.CLIMATE, 26 to 0, 24 to 15, 20 to 1)
        assertNull(data()["pm25"])
        assertNull(data()["climate.aqs"])
        assertNull(data()["climate.power"])
    }

    @Test
    fun `unavailable obstacle distances are never reported as clear`() {
        say(Table.PARKING, 16 to 15, 18 to 8, 19 to 7, 17 to 4)
        assertEquals(listOf(null, null, 3f, null), Signal.SENSORS.map { tells(it) })
    }

    @Test
    fun `a diagnostic report names fields and never stores skipped key identifiers`() {
        say(Table.COMFORT, 80 to 237, 94 to 3, 91 to 71)
        say(Table.BODY, 94 to 10)
        val text = car.asText()
        assertFalse("COMFORT 80 =" in text)
        assertFalse("= 237" in text)
        assertTrue("Front left seat heating level" in text)
        assertTrue("Steering angle" in text)
        assertTrue("Instrument cluster display speed" in text)
    }

    @Test
    fun `every visible ordinal has a label and skipped fields cannot appear in the reader`() {
        for (table in Table.entries) for (number in 0 until table.size) {
            assertEquals("$table $number", table.isRead(number), table.fieldName(number).isNotBlank())
            assertEquals("$table $number DE", table.isRead(number), table.fieldName(number, german = true).isNotBlank())
        }
        assertEquals("Steering wheel heating level", Table.BODY.fieldName(111))
        assertEquals("Heizstufe vorne links", Table.COMFORT.fieldName(94, german = true))
        assertEquals("Second row right seat ventilation level", Table.COMFORT.fieldName(101))
        assertEquals("DVR command result", Table.AVM.fieldName(9))
        assertEquals("–", car.snapshot(Table.COMFORT).text(80))
    }

    @Test
    fun `the camera reader distinguishes defaults from a missing service without losing the car`() {
        say(Table.BODY, 1 to 7)
        val original = car.snapshot(Table.AVM)
        assertTrue(original.available)
        assertFalse(original.received)
        say(Table.AVM, 8 to 2)
        assertEquals("0", original.text(8))
        assertEquals("2", car.snapshot(Table.AVM).text(8))
        assertTrue(car.snapshot(Table.AVM).received)
        car.forget(Table.AVM)
        assertFalse(car.snapshot(Table.AVM).available)
        assertEquals("–", car.snapshot(Table.AVM).text(8))
        assertEquals(0f, tells(Signal.GEAR))
    }

    @Test
    fun `the reader keeps short changes even if the value returns before the next refresh`() {
        val before = car.snapshot(Table.BODY)
        say(Table.BODY, 7 to 1, 7 to 0, 6 to 0)
        val after = car.snapshot(Table.BODY)
        assertEquals(before.text(7), after.text(7))
        assertTrue(after.changedSince(before, 7))
        assertFalse(after.changedSince(before, 6))
        assertFalse(after.changedSince(after, 7))
        car.forget()
        say(Table.BODY, 7 to 1)
        assertFalse(car.snapshot(Table.BODY).changedSince(after, 7))
    }

    @Test
    fun `a car that does not know its speed is not fast`() {
        // Parked, on 24 December 2026: 461 km/h. That is 13 bits, all of them set, in steps of 0.05625.
        car.speed = 0x1FFF * .05625f
        assertNull(tells(Signal.SPEED))
        assertNull(car.snapshot(Table.BODY).speed)
        for ((lever, stands) in listOf(7 to true, 6 to false, 4 to false, 0 to false)) {
            say(Table.BODY, 1 to lever)
            assertEquals("lever $lever", stands, car.stands)
        }
        assertTrue("460.7" in car.asText())
        car.speed = 0x320 * .05625f
        assertEquals(45f, tells(Signal.SPEED))
        assertEquals(45f, car.snapshot(Table.BODY).speed)
        assertFalse(car.stands)
    }

    @Test
    fun `reads the lever`() {
        for ((lever, gear) in listOf(7 to 0f, 6 to 1f, 5 to 2f, 4 to 3f, 0 to null, 3 to null, 15 to null)) {
            say(Table.BODY, 1 to lever)
            assertEquals("lever $lever", gear, tells(Signal.GEAR))
        }
    }

    @Test
    fun `reads doors, tank and range`() {
        say(Table.BODY, 7 to 1, 3 to 1, 13 to 64, 12 to 410)
        val open = car.tells(now).filter { it.key in Signal.DOORS && it.value == 1f }.keys
        assertEquals(setOf(Signal.DOOR_FL, Signal.BOOT), open)
        assertEquals(64f, tells(Signal.FUEL))
        assertEquals(410f, tells(Signal.RANGE))
        say(Table.BODY, 13 to 255, 12 to 1023)
        assertNull(tells(Signal.FUEL))
        assertNull(tells(Signal.RANGE))
    }

    @Test
    fun `worries about nothing until the engine has run for a moment`() {
        val lamps = listOf(Signal.WARN_OIL, Signal.WARN_BATTERY, Signal.WARN_COOLANT, Signal.WARN_BRAKES, Signal.WARN_STEERING)
        fun lit() = lamps.filter { tells(it) == 1f }
        say(Table.BODY, 27 to 2, 28 to 2, 29 to 2, 31 to 2, 33 to 0, 60 to 2)
        assertEquals(emptyList<Signal>(), lit())
        assertEquals(0f, tells(Signal.WARN_OIL))
        assertNull("a lamp that this car does not have", tells(Signal.WARN_ENGINE))
        say(Table.BODY, 11 to 800)
        assertEquals(1f, tells(Signal.RUNNING))
        now += 4999
        assertEquals(emptyList<Signal>(), lit())
        now += 1
        assertEquals(lamps, lit())
        say(Table.BODY, 28 to 1, 29 to 1, 30 to 1, 31 to 1, 64 to 2, 60 to 1)
        assertEquals("one lamp of the two for the brakes is enough", listOf(Signal.WARN_OIL, Signal.WARN_BRAKES), lit())
        say(Table.BODY, 11 to 0)
        assertEquals("the engine is off", emptyList<Signal>(), lit())
        car.speed = 30f
        assertEquals("a hybrid that drives without it", listOf(Signal.WARN_BRAKES), lit())
        has(37 to 1)
        assertNull("an electric car has no engine that could run", tells(Signal.RUNNING))
    }

    @Test
    fun `reads the climate`() {
        say(Table.CLIMATE, 27 to 1, 7 to 1, 3 to 0, 17 to 22, 18 to 87, 12 to 3, 8 to 1, 2 to 1, 21 to 1, 16 to -4)
        assertEquals(22f, tells(Signal.TEMP_LEFT))
        assertEquals("HI", 33f, tells(Signal.TEMP_RIGHT))
        assertEquals(3f, tells(Signal.FAN))
        assertEquals(1f, tells(Signal.AIR))
        assertEquals(1f, tells(Signal.COOL))
        assertEquals(1f, tells(Signal.REAR))
        assertEquals(-4f, tells(Signal.OUTSIDE))
        say(Table.CLIMATE, 3 to 1, 17 to -40, 8 to 4, 7 to 0)
        assertEquals("LO", 17f, tells(Signal.TEMP_LEFT))
        assertNull(tells(Signal.TEMP_RIGHT))
        assertEquals("off", 0f, tells(Signal.FAN))
        assertEquals(0f, tells(Signal.COOL))
        assertEquals("no active outlet while off", -1f, tells(Signal.AIR))
    }

    @Test
    fun `leaves out what a climate without automatic does not know, and what has fallen silent`() {
        say(Table.CLIMATE, 27 to 0, 3 to 0, 17 to 5, 12 to 2)
        assertNull(tells(Signal.TEMP_LEFT))
        assertNull(tells(Signal.AUTO))
        assertEquals(2f, tells(Signal.FAN))
        say(Table.CLIMATE, 20 to 1)
        assertNull(tells(Signal.FAN))
        assertEquals(0f, tells(Signal.REAR))
        say(Table.CLIMATE, 22 to 1)
        assertNull(tells(Signal.REAR))
    }

    @Test
    fun `reads the parking sensors from left to right`() {
        say(Table.PARKING, 16 to 1, 18 to 1, 19 to 4, 17 to 3)
        assertEquals(listOf(0f, 0f, 2f, 2f), Signal.SENSORS.map { tells(it) })
        say(Table.PARKING, 16 to 0, 18 to 3, 19 to 7, 17 to 2)
        assertEquals(listOf(3f, 1f, 3f, 1f), Signal.SENSORS.map { tells(it) })
        say(Table.PARKING, 5 to 1)
        assertEquals("one is broken", listOf(3f, null, 3f, 1f), Signal.SENSORS.map { tells(it) })
        say(Table.PARKING, 25 to 1)
        assertTrue(Signal.SENSORS.none { it in car.tells(now) })
    }

    @Test
    fun `finds the seats of old and new cars`() {
        has(0 to 1, 5 to 1, 9 to 1)
        say(Table.COMFORT, 49 to 3, 50 to 0, 94 to 1)
        assertEquals(3f, tells(Signal.HEAT_LEFT))
        assertEquals(0f, tells(Signal.VENT_LEFT))
        assertNull("the passenger's seat has none", tells(Signal.HEAT_RIGHT))
        has(0 to 67)
        say(Table.COMFORT, 94 to 3, 98 to 1)
        assertEquals(2f, tells(Signal.HEAT_LEFT))
        assertEquals(0f, tells(Signal.VENT_LEFT))
    }

    @Test
    fun `only offers what the car was built with`() {
        say(Table.COMFORT, 60 to 1, 72 to 40, 63 to 2, 110 to 2, 102 to 2, 103 to 1)
        assertEquals(emptyMap<Signal, Float>(), car.tells(now))
        has(3 to 1, 31 to 1, 43 to 1, 45 to 1, 5 to 1, 6 to 1, 56 to 1, 58 to 1)
        assertEquals("folded", 0f, tells(Signal.MIRRORS))
        has(3 to 0)
        assertNull(tells(Signal.MIRRORS))
        has(33 to 1)
        assertEquals("they only fold on command", 0f, tells(Signal.MIRRORS))
        assertEquals(40f, tells(Signal.LIGHT_LEVEL))
        assertEquals(1f, tells(Signal.LIGHT_OUTSIDE))
        assertEquals(1f, tells(Signal.ENTRY))
        assertEquals("only one of the two seats", 0f, tells(Signal.WARM_ITSELF))
        assertNull(tells(Signal.COOL_ITSELF))
    }

    @Test
    fun `wakes the climate before it asks for something`() {
        say(Table.CLIMATE, 3 to 1)
        assertEquals(listOf(air(0, 1), air(12, 3)), orders(Signal.FAN, 3))
        assertEquals(listOf(air(0, 1), air(10, 4)), orders(Signal.TEMP_LEFT, 22))
        assertEquals("the heating of a window needs no climate", listOf(air(6, 1)), orders(Signal.REAR, 1))
        say(Table.CLIMATE, 3 to 0)
        assertEquals(listOf(air(12, 8)), orders(Signal.FAN, 8))
        assertEquals("off", listOf(air(0, 0)), orders(Signal.FAN, 0))
        assertEquals(listOf(air(19, 1)), orders(Signal.MAX, 0))
    }

    @Test
    fun `asks for temperatures`() {
        say(Table.CLIMATE, 3 to 0, 5 to 0)
        assertEquals(listOf(air(10, 0)), orders(Signal.TEMP_LEFT, 18))
        assertEquals(listOf(air(10, 14)), orders(Signal.TEMP_LEFT, 32))
        assertEquals("LO", listOf(air(7, 1)), orders(Signal.TEMP_LEFT, 17))
        assertEquals("HI", listOf(air(7, 2)), orders(Signal.TEMP_LEFT, 33))
        assertEquals("the two sides part first", listOf(air(4, 1), air(18, 2)), orders(Signal.TEMP_RIGHT, 20))
        say(Table.CLIMATE, 5 to 1)
        assertEquals(listOf(air(20, 2)), orders(Signal.TEMP_RIGHT, 33))
    }

    @Test
    fun `warms or cools a seat, but not both`() {
        has(0 to 1)
        say(Table.COMFORT, 49 to 3)
        assertEquals("the wind goes off, the warmth stays", listOf(rest(14 to 4, 15 to 1)), orders(Signal.VENT_LEFT, 0))
        // As the page does it: the new one on, then the old one off.
        assertEquals(listOf(rest(14 to 1, 15 to 3)), orders(Signal.VENT_LEFT, 2, 10_000))
        assertEquals(listOf(rest(14 to 1, 15 to 3)), orders(Signal.HEAT_LEFT, 0, 10_001))
        assertEquals("nobody asked for the warmth again", listOf(rest(14 to 1, 15 to 1)), orders(Signal.VENT_LEFT, 0, 10_002))
        has(0 to 67)
        assertEquals(listOf(rest(94 to 2, 98 to 1)), orders(Signal.HEAT_RIGHT, 1, 20_000))
    }

    @Test
    fun `starts a massage with its programme`() {
        say(Table.COMFORT, 51 to 0, 54 to 3)
        assertEquals(listOf(rest(12 to 3), rest(13 to 3)), orders(Signal.RUB_LEFT, 2))
        assertEquals(listOf(rest(12 to 1)), orders(Signal.RUB_LEFT, 0))
        assertEquals(listOf(rest(54 to 4)), orders(Signal.PROGRAMME_RIGHT, 3))
    }

    @Test
    fun `sends nothing that nobody understands`() {
        has(0 to 67)
        for (signal in Signal.entries.filter { !it.changes }) assertEquals(signal.key, emptyList<Order>(), orders(signal, 1))
        assertEquals(emptyList<Order>(), orders(Signal.WINDOW_FL, 2))
        assertEquals("no seat can do it", emptyList<Order>(), orders(Signal.WARM_ITSELF, 1))
        has(5 to 1, 6 to 1, 56 to 1, 58 to 1)
        assertEquals(listOf(rest(101 to 2, 102 to 2)), orders(Signal.WARM_ITSELF, 1))
    }

    @Test
    fun `standstill needs a low speed or Park if the speed is unknown`() {
        assertFalse("nobody knows", car.stands)
        say(Table.BODY, 1 to 4)
        assertFalse(car.stands)
        say(Table.BODY, 1 to 7)
        assertTrue(car.stands)
        car.speed = 0.5f
        assertTrue(car.stands)
        car.speed = 1f
        assertFalse(car.stands)
    }

    @Test
    fun `finds the colours of the light again`() {
        has(0 to 67, 8 to 0, 31 to 1)
        say(Table.COMFORT, 72 to 60)
        val blue = 0x5B9DFF
        val told = orders(Signal.LIGHT_COLOR, blue).single().settings
        assertEquals(mapOf(92 to 0x0319FF, 40 to 1, 68 to 60), told)
        say(Table.COMFORT, 40 to told.getValue(92))
        assertEquals("as it was asked for", blue.toFloat(), tells(Signal.LIGHT_COLOR))
        say(Table.COMFORT, 40 to 0xFF0000)
        assertEquals("chosen in the maker's own settings", 0xFF2E03.toFloat(), tells(Signal.LIGHT_COLOR))
        // The brightness of a moment ago counts, the car needs a while to say so itself.
        orders(Signal.LIGHT_LEVEL, 90)
        assertEquals(90, orders(Signal.LIGHT_COLOR, 0xFFFFFF, 100).single().settings[68])
        has(0 to 1)
        assertEquals(blue, orders(Signal.LIGHT_COLOR, blue).single().settings[92])
    }

    @Test
    fun `never asks for the key of the car, and remembers what has changed`() {
        assertTrue((80..83).none { Table.COMFORT.isRead(it) })
        say(Table.BODY, 7 to 1, 7 to 0)
        for (step in 0..20) say(Table.BODY, 11 to 800 + step)
        car.sent(air(12, 3))
        val text = car.asText()
        assertEquals(2, Regex("BODY 7 = ").findAll(text).count())
        assertEquals("the latest ten", 10, Regex("BODY 11 = ").findAll(text).count())
        assertTrue(text.contains("sent climate 12 = 3"))
    }
}
