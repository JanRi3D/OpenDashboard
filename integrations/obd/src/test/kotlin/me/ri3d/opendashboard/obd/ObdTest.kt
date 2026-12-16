package me.ri3d.opendashboard.obd

import me.ri3d.opendashboard.provider.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ObdTest {
    private val said = ArrayList<String>()
    private val sink = object : Sink {
        override fun value(key: String, value: Any) {
            said.add("$key=$value")
        }

        override fun missing(key: String, reason: Int) {
            said.add("$key?$reason")
        }

        override fun faults(codes: List<String>?) {
            said.add("faults=$codes")
        }
    }

    private fun bytes(m: List<IntArray>) = m.map { it.joinToString(" ") { b -> b.toString(16).padStart(2, '0') } }

    @Test
    fun answersOfAllKinds() {
        assertEquals(listOf("41 0d 32"), bytes(Answers.messages("410D32\r")))
        assertEquals(listOf("41 0d 32"), bytes(Answers.messages("41 0D 32 \r\r")))
        assertEquals(listOf("41 00 be 3e a8 13"), bytes(Answers.messages("SEARCHING...\r41 00 BE 3E A8 13")))
        assertEquals(listOf("41 00 be 3e a8 13"), bytes(Answers.messages("SEARCHING...4100BE3EA813")))
        // Engine and gearbox both answer.
        assertEquals(listOf("41 00 be 3e a8 13", "41 00 80 00 00 01"), bytes(Answers.messages("4100BE3EA813\r410080000001")))
        // Longer than a line: the length, then the parts, filled up with zeros.
        assertEquals(listOf("43 04 01 33 01 34 41 01 c0 02"), bytes(Answers.messages("00A\r0:430401330134\r1:4101C002000000")))
        for (none in listOf("NO DATA", "?", "", "UNABLE TO CONNECT", "BUS INIT: ...ERROR", "CAN ERROR", "STOPPED", "41 0", "00A\r0:4304")) assertEquals(none, emptyList<String>(), bytes(Answers.messages(none)))
    }

    @Test
    fun faultCodes() {
        fun codes(text: String) = Answers.messages(text).flatMap(Answers::codes)
        assertEquals(listOf("P0133", "P0134", "C0101", "U0002"), codes("00A\r0:430401330134\r1:4101C002000000"))
        assertEquals(listOf("P0301", "B1A2F"), codes("4303019A2F0000"))
        assertEquals(emptyList<String>(), codes("4300"))
        assertEquals(emptyList<String>(), codes("43000000000000"))
        assertEquals(emptyList<String>(), codes("NO DATA"))
    }

    @Test
    fun gettingToKnowTheCar() {
        val a = FakeAdapter(mapOf("0100" to "SEARCHING...\r41 00 18 1A 80 01 \r41 00 00 00 00 00", "0120" to "41 20 00 02 00 01", "0140" to "41 40 40 00 00 00"))
        assertEquals("ELM327 v1.5", a.elm.prepare())
        assertEquals(setOf(0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x11, 0x20, 0x2F, 0x40, 0x42), a.elm.supported())
        assertEquals(listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "0100", "0120", "0140"), a.asked.toList())
        assertNull(FakeAdapter(mapOf("0100" to "SEARCHING...\rUNABLE TO CONNECT")).elm.supported())
    }

    @Test
    fun valuesInTheRightUnit() {
        val a = FakeAdapter(
            mapOf(
                "010D" to "41 0D 64", "010C" to "41 0C 1A F8", "0105" to "41 05 7B", "012F" to "41 2F 80", "0142" to "41 42 37 DC", "01A6" to "41 A6 00 0C D9 9A",
                "015E" to "41 5E 00 C8", "0146" to "41 46 1E", "0101" to "41 01 82 07 65 04", "03" to "43 02 03 01 04 20",
            ),
        )
        val p = Poller(a.elm, setOf(0x01, 0x05, 0x0C, 0x0D, 0x2F, 0x42, 0x46, 0x5C, 0x5E, 0xA6), sink)
        p.want(Signal.ALL.associate { it.key to 100 })
        assertTrue("vehicle.battery.level?${Reason.UNSUPPORTED}" in said)
        said.clear()
        while (p.step(1_000) == 0L) Unit
        assertEquals(
            setOf(
                "vehicle.speed=${100 / 3.6}", "vehicle.rpm=1726.0", "vehicle.running=true", "vehicle.temperature.coolant=83.0", "vehicle.temperature.outside=-10.0", "vehicle.fuel.level=${128 / 255.0}",
                "vehicle.battery.voltage=14.3", "vehicle.odometer=8.42138E7", "vehicle.temperature.oil?${Reason.UNAVAILABLE}", "ext.obd.fuelRate=10.0", "faults=[P0301, P0420]",
            ),
            said.filterNot { it.startsWith("vehicle.consumption") }.toSet(),
        )
        said.clear()
        // Now the speed is known: 10 litres an hour at 100 km/h.
        while (p.step(1_600) == 0L) Unit
        assertTrue(said.toString(), "vehicle.consumption=10.0" in said)
    }

    @Test
    fun everythingGetsItsTurn() {
        val a = FakeAdapter(mapOf("010D" to "410D00", "010C" to "410C0000", "0105" to "41057B"))
        val p = Poller(a.elm, setOf(0x05, 0x0C, 0x0D), sink)
        p.want(mapOf("vehicle.speed" to 100, "vehicle.rpm" to 100, "vehicle.temperature.coolant" to 100))
        // A slow adapter: every question takes 80 ms, more than there is time for.
        var now = 0L
        repeat(120) {
            p.step(now)
            now += 80
        }
        val counts = a.asked.groupingBy { it }.eachCount()
        assertTrue(counts.toString(), counts.getValue("010D") in 50..62 && counts.getValue("010C") in 50..62 && counts.getValue("0105") in 3..5)
        // Nobody looks any more.
        p.want(emptyMap())
        val before = a.asked.size
        assertEquals(1_000, p.step(now))
        assertEquals(before, a.asked.size)
    }

    @Test
    fun aCarThatFallsAsleepIsNoticed() {
        val a = FakeAdapter(emptyMap())
        val p = Poller(a.elm, setOf(0x0D), sink)
        p.want(mapOf("vehicle.speed" to 100))
        for (i in 1..4) p.step(i * 100L)
        assertEquals(4, p.silent)
        assertEquals(List(4) { "vehicle.speed?${Reason.UNAVAILABLE}" }, said)
    }

    @Test
    fun anAdapterThatStopsAnsweringIsAnError() {
        val a = FakeAdapter(mapOf("010D" to "nothing"))
        val started = System.nanoTime()
        val failure = try {
            a.elm.ask("010D", 200)
            null
        } catch (e: IOException) {
            e
        }
        assertTrue(failure != null && System.nanoTime() - started < 2_000_000_000)
        a.elm.close()
        assertTrue(try { a.elm.ask("010D"); false } catch (_: IOException) { true })
    }
}
