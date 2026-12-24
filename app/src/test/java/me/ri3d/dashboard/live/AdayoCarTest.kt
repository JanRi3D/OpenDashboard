package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Order
import me.ri3d.dashboard.live.AdayoCar.Table
import me.ri3d.dashboard.live.AdayoCar.To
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
    private fun air(number: Int, value: Int) = Order(To.CLIMATE, mapOf(number to value))
    private fun rest(vararg settings: Pair<Int, Int>) = Order(To.REST, mapOf(*settings))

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
        // Every car has locks, and the maker asks for no equipment there.
        assertEquals(setOf(Signal.LOCK_AGAIN, Signal.LOCK_DRIVING, Signal.LOCK_SOUND), car.tells(now).keys)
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
        assertEquals("nothing is saved there", emptyList<Order>(), orders(Signal.PLACE, 1))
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

    private fun camera(number: Int, value: Int) = Order(To.CAMERAS, mapOf(number to value))

    @Test
    fun `moves the windows, the roof and the shade as the maker's voice control does`() {
        say(Table.COMFORT, 60 to 1)
        assertNull(tells(Signal.WINDOW_FL))
        has(23 to 1, 18 to 1)
        assertEquals("nobody knows yet how it says where they stand", List(6) { -1f }, (Signal.WINDOWS + Signal.ROOF + Signal.SHADE).map { tells(it) })
        for ((i, window) in Signal.WINDOWS.withIndex()) {
            assertEquals("close", listOf(rest(44 + i to 1)), orders(window, 0))
            assertEquals("a little", listOf(rest(48 + i to 1)), orders(window, 1))
            assertEquals("open", listOf(rest(44 + i to 2)), orders(window, 2))
        }
        assertEquals(listOf(listOf(rest(10 to 2)), listOf(rest(10 to 1)), listOf(rest(10 to 1))), (0..2).map { orders(Signal.ROOF, it) })
        assertEquals(listOf(listOf(rest(11 to 2)), listOf(rest(11 to 1))), (0..1).map { orders(Signal.SHADE, it) })
    }

    @Test
    fun `knows the habits of the car`() {
        val switches = listOf(
            // The signal, its equipment, where it says so, the numbers for on and off there, and the same for the order.
            listOf(Signal.MIRRORS_FOLD, 3, 121, 1, 2, 7, 2, 1),
            listOf(Signal.MIRRORS_TILT, 23, 113, 2, 1, 112, 2, 1),
            listOf(Signal.RAIN, 38, 70, 2, 1, 63, 2, 1),
            listOf(Signal.LIGHT_MUSIC, 42, 75, 2, 1, 69, 2, 1),
            listOf(Signal.LIGHT_WELCOME, 2, 2, 1, 0, 2, 1, 0),
            listOf(Signal.LOCK_AGAIN, null, 0, 1, 0, 0, 1, 0),
            listOf(Signal.LOCK_DRIVING, null, 1, 1, 0, 1, 1, 0),
            listOf(Signal.LOCK_SOUND, null, 5, 1, 0, 5, 1, 0),
        )
        for (row in switches) {
            val signal = row[0] as Signal
            val (says, on, off, number) = row.subList(2, 6).map { it as Int }
            say(Table.COMFORT, says to on)
            (row[1] as Int?)?.let {
                assertNull("${signal.key} without the equipment", tells(signal))
                has(it to 1)
            }
            assertEquals(signal.key, 1f, tells(signal))
            say(Table.COMFORT, says to off)
            assertEquals(signal.key, 0f, tells(signal))
            assertEquals(signal.key, listOf(rest(number to row[6] as Int)), orders(signal, 1))
            assertEquals(signal.key, listOf(rest(number to row[7] as Int)), orders(signal, 0))
        }
    }

    @Test
    fun `remembers which parts of the cabin are lit, because the car does not say`() {
        say(Table.COMFORT, 72 to 40)
        has(31 to 1)
        assertEquals(1f, tells(Signal.LIGHT_DASH))
        assertNull(tells(Signal.LIGHT_DOORS))
        has(40 to 1)
        assertEquals(listOf(rest(72 to 0)), orders(Signal.LIGHT_DOORS, 0))
        assertEquals(listOf(1f, 0f, 1f), listOf(Signal.LIGHT_DASH, Signal.LIGHT_DOORS, Signal.LIGHT_ROOF).map { tells(it) })
        assertEquals(listOf(rest(71 to 0)), orders(Signal.LIGHT_DASH, 0))
        assertEquals(listOf(rest(73 to 1)), orders(Signal.LIGHT_ROOF, 1))
        car.forget()
        has(31 to 1, 40 to 1)
        say(Table.COMFORT, 72 to 40)
        assertEquals("a new service lights them all", 1f, tells(Signal.LIGHT_DOORS))
    }

    @Test
    fun `offers what else the climate can do`() {
        say(Table.CLIMATE, 3 to 0, 1 to 1, 24 to 3, 25 to 0, 28 to 1, 15 to 1, 35 to 0, 34 to 0)
        assertNull(tells(Signal.AQS))
        assertNull(tells(Signal.IONS))
        assertNull(tells(Signal.REAR_CLIMATE))
        assertNull("this car does not say", tells(Signal.DEFOG))
        has(27 to 1, 4 to 1)
        say(Table.CLIMATE, 34 to 1)
        assertEquals(listOf(1f, 1f, 1f, 1f, 0f, 1f), Signal.EXTRAS.map { tells(it) }.let { (rear, air, ions, eco, heat, defog) -> listOf(rear, air, ions, eco, heat, defog) })
        say(Table.CLIMATE, 25 to 1, 34 to 2)
        assertEquals("1 is off for the ioniser", 0f, tells(Signal.IONS))
        assertEquals(0f, tells(Signal.DEFOG))
        assertEquals(listOf(9, null, 17, 15, 23, 22).map { it?.let { n -> listOf(air(n, 2)) } ?: listOf(air(16, 2)) }, Signal.EXTRAS.map { orders(it, 1) })
        assertEquals(listOf(9, null, 17, 15, 23, 22).map { it?.let { n -> listOf(air(n, 1)) } ?: listOf(air(3, 0)) }, Signal.EXTRAS.map { orders(it, 0) })
    }

    private operator fun <T> List<T>.component6() = this[5]

    @Test
    fun `finds the seat and the mirrors again`() {
        has(45 to 1)
        say(Table.COMFORT, 86 to 100, 87 to 101, 84 to 102, 85 to 103, 88 to 50, 89 to 51)
        assertNull("the backrest is missing", car.place())
        assertNull(tells(Signal.PLACE))
        say(Table.COMFORT, 90 to 127)
        assertNull("that is no position", car.place())
        say(Table.COMFORT, 90 to 52)
        val now = listOf(100, 101, 102, 103, 50, 51, 52)
        assertEquals(now, car.place())
        assertEquals("nothing is saved", 0f, tells(Signal.PLACE))
        car.places = listOf(null, now)
        assertEquals(2f, tells(Signal.PLACE))
        say(Table.COMFORT, 88 to 52)
        assertEquals("nearly there", 2f, tells(Signal.PLACE))
        say(Table.COMFORT, 88 to 70)
        assertEquals(0f, tells(Signal.PLACE))
        assertEquals(listOf(rest(74 to 100, 75 to 101, 76 to 102, 77 to 103, 78 to 50, 79 to 51, 80 to 52)), orders(Signal.PLACE, 2))
        assertTrue(orders(Signal.PLACE, 1).isEmpty())
        assertTrue(orders(Signal.PLACE, 3).isEmpty())
    }

    @Test
    fun `opens the cameras the car has`() {
        say(Table.AVM, 0 to 0)
        assertNull(tells(Signal.CAMERA_AROUND))
        assertNull(tells(Signal.DASHCAM_PHOTO))
        has(46 to 1, 25 to 1)
        assertEquals(0f, tells(Signal.CAMERA_AROUND))
        assertEquals(0f, tells(Signal.DASHCAM_CLIP))
        assertEquals(listOf(camera(3, 1)), orders(Signal.CAMERA_AROUND, 1))
        assertEquals(listOf(camera(13, 6)), orders(Signal.DASHCAM_PHOTO, 1))
        assertEquals(listOf(camera(13, 3)), orders(Signal.DASHCAM_CLIP, 1))
        assertTrue(orders(Signal.CAMERA_AROUND, 0).isEmpty())
        car.forget(Table.AVM)
        assertNull("the service for the cameras is gone", tells(Signal.CAMERA_AROUND))
    }

    @Test
    fun `reads the sensors in front only while they are switched on`() {
        say(Table.PARKING, 11 to 0, 9 to 1, 8 to 1, 12 to 1, 14 to 1, 15 to 5, 13 to 0)
        assertEquals(listOf(0f, 0f, 2f, 3f), Signal.AHEAD.map { tells(it) })
        assertEquals(1f, tells(Signal.PARKING))
        say(Table.PARKING, 2 to 1, 15 to 6)
        assertEquals("one is broken, one says something unknown", listOf(0f, null, null, 3f), Signal.AHEAD.map { tells(it) })
        say(Table.PARKING, 9 to 0)
        assertTrue((Signal.AHEAD + Signal.PARKING).none { it in car.tells(now) })
        say(Table.PARKING, 9 to 1, 11 to 1)
        assertTrue("only sensors behind", Signal.AHEAD.none { it in car.tells(now) })
    }

    @Test
    fun `names the tyre only if the car tells them apart`() {
        fun low() = Signal.TYRES.map { tells(it) }
        say(Table.TYRES, 7 to 1, 8 to 1, 9 to 1, 2 to 1)
        assertEquals("no lamp, no worry", listOf(0f, 0f, 0f, 0f), low())
        say(Table.TYRES, 8 to 2)
        assertEquals("the third one it counts is at the back on the right", listOf(0f, 0f, 0f, 1f), low())
        assertEquals(1f, tells(Signal.WARN_TYRE))
        say(Table.TYRES, 2 to 0)
        assertEquals("the lamp alone does not say which", listOf(null, null, null, null), low())
        say(Table.TYRES, 0 to 255, 1 to 255, 2 to 255, 3 to 255)
        assertEquals("the same for all is no answer", listOf(null, null, null, null), low())
    }

    @Test
    fun `reads the other lamps, the revs and the distance`() {
        say(Table.BODY, 11 to 800, 10 to 48210, 65 to 2, 61 to 2, 62 to 1, 67 to 2, 63 to 1, 32 to 2, 76 to 0)
        tells(Signal.RPM)
        now += 5000
        assertEquals(800f, tells(Signal.RPM))
        assertEquals(48210f, tells(Signal.TOTAL))
        assertEquals(
            listOf(1f, 1f, 0f, 1f, 0f, 1f, null),
            listOf(Signal.WARN_AIRBAG, Signal.WARN_ABS, Signal.WARN_STABILITY, Signal.WARN_GEARBOX, Signal.WARN_PARKING_BRAKE, Signal.WARN_WASHER, Signal.WARN_KEY).map { tells(it) },
        )
        say(Table.BODY, 11 to 0xFFFF, 10 to 0xFFFFFF)
        assertNull(tells(Signal.RPM))
        assertNull(tells(Signal.TOTAL))
    }
}
