package me.ri3d.dashboard.live

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class ObdTest {
    private fun bytes(vararg values: Int) = values

    @Test
    fun `finds the answer in what an adapter sends`() {
        assertArrayEquals(bytes(0x48), Obd.answers("410D48\r\r", Obd.SPEED).single())
        assertArrayEquals(bytes(0x48), Obd.answers("SEARCHING...\r\n41 0d 48 \r\n", Obd.SPEED).single())
        // With the address of the control unit in front, although it was told to leave it out.
        assertArrayEquals(bytes(0x48), Obd.answers("7E8 03 41 0D 48\r", Obd.SPEED).single())
    }

    @Test
    fun `keeps the answers of several control units apart`() {
        assertEquals(listOf(0x48, 0x49), Obd.answers("410D48\r410D49\r", Obd.SPEED).map { it[0] })
    }

    @Test
    fun `leaves everything out that is no answer`() {
        for (text in listOf("", "NO DATA", "?", "UNABLE TO CONNECT", "BUS INIT: ...ERROR", "410C0C80", "41")) assertTrue(text, Obd.answers(text, Obd.SPEED).isEmpty())
    }

    @Test
    fun `reads which questions the car knows`() {
        val known = Obd.known("4100BE3EB813\r", 0)
        assertEquals(setOf(1, 3, 4, 5, 6, 7, 11, 12, 13, 14, 15, 17, 19, 20, 21, 28, 31, 32), known)
        // Two control units know different things.
        assertEquals(setOf(0x21, 0x40), Obd.known("412080000000\r412000000001\r", 0x20))
    }

    @Test
    fun `turns answers into values`() {
        assertEquals(mapOf(Signal.SPEED to 72f), Obd.read(Obd.SPEED, bytes(72)))
        assertEquals(mapOf(Signal.RPM to 800f, Signal.RUNNING to 1f), Obd.read(Obd.RPM, bytes(0x0C, 0x80)))
        assertEquals(mapOf(Signal.RPM to 0f, Signal.RUNNING to 0f), Obd.read(Obd.RPM, bytes(0, 0)))
        assertEquals(mapOf(Signal.COOLANT to 83f), Obd.read(Obd.COOLANT, bytes(123)))
        assertEquals(mapOf(Signal.OUTSIDE to -12f), Obd.read(Obd.OUTSIDE, bytes(28)))
        assertEquals(mapOf(Signal.FUEL to 100f), Obd.read(Obd.FUEL, bytes(255)))
        assertEquals(mapOf(Signal.VOLTAGE to 14.2f), Obd.read(Obd.VOLTAGE, bytes(0x37, 0x78)))
        assertEquals(48210.5f, Obd.read(Obd.TOTAL, bytes(0x00, 0x07, 0x5B, 0x39)).getValue(Signal.TOTAL), .1f)
        assertEquals(mapOf(Signal.FAULTS to 3f, Signal.WARN_ENGINE to 1f), Obd.read(Obd.STATE, bytes(0x83, 7, 0xE5, 0)))
    }

    @Test
    fun `an answer that is cut off says nothing`() {
        for (pid in listOf(Obd.STATE, Obd.COOLANT, Obd.RPM, Obd.SPEED, Obd.FUEL, Obd.VOLTAGE, Obd.OUTSIDE, Obd.OIL, Obd.TOTAL)) assertTrue(Obd.read(pid, bytes()).isEmpty())
        assertTrue(Obd.read(Obd.RPM, bytes(0x0C)).isEmpty())
        assertNull(Obd.litres(Obd.USE, bytes(1), true))
    }

    @Test
    fun `works out what the engine uses`() {
        assertEquals(5f, Obd.litres(Obd.USE, bytes(0, 100), false)!!, .001f)
        // 10 grams of air in a second.
        assertEquals(3.29f, Obd.litres(Obd.AIR, bytes(0x03, 0xE8), true)!!, .01f)
        // A Diesel always draws in more air than it needs.
        assertNull(Obd.litres(Obd.AIR, bytes(0x03, 0xE8), false))
    }

    /** An adapter that knows some answers and stays silent otherwise. */
    private class Fake(val answers: Map<String, String>) {
        val asked = ArrayList<String>()
        private val waiting = ArrayDeque<Int>()
        private val line = StringBuilder()

        val input = object : InputStream() {
            override fun available() = waiting.size
            override fun read() = waiting.removeFirst()
        }
        val output = object : OutputStream() {
            override fun write(b: Int) {
                if (b != '\r'.code) return line.append(b.toChar()).let {}
                asked += line.toString()
                answers[line.toString()]?.let { waiting += "$it\r\r>".map { sign -> sign.code } }
                line.clear()
            }
        }
        val elm = Elm(input, output)
    }

    @Test
    fun `greets the adapter and learns what the car knows`() {
        val fake = Fake(
            listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0").associateWith { "OK" } +
                mapOf("0100" to "SEARCHING...\r4100BE3EB813", "0120" to "412000020001", "0140" to "414040000000", "010D" to "410D48", "ATRV" to "12.4V"),
        )
        fake.elm.begin()
        val known = fake.elm.known()
        assertTrue(known.containsAll(setOf(Obd.SPEED, Obd.RPM, Obd.FUEL, Obd.VOLTAGE)))
        // The car knows nothing from 0x60 on, so nobody asks for it.
        assertEquals(listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "0100", "0120", "0140"), fake.asked)
        assertEquals(72, fake.elm.read(Obd.SPEED)!!.single())
        assertEquals(12.4f, fake.elm.volts()!!, 0f)
    }

    @Test
    fun `without ignition the car knows nothing`() {
        assertTrue(Fake(mapOf("0100" to "UNABLE TO CONNECT")).elm.known().isEmpty())
    }

    @Test
    fun `empty bytes in between do not matter`() {
        assertEquals(72, Fake(mapOf("010D" to "41\u00000D\u000048")).elm.read(Obd.SPEED)!!.single())
    }

    @Test
    fun `gives up when nobody answers`() {
        assertThrows(IOException::class.java) { Fake(emptyMap()).elm.ask("010D", 60) }
    }

    @Test
    fun `never asks for more than an answer`() {
        // Mode 04 clears the faults, 2E and 2F write. None of them may ever leave this app.
        val fake = Fake(mapOf("0100" to "4100BE3EB813", "0120" to "412000020000", "ATRV" to "12.4V") + (0..0xFF).associate { "01%02X".format(it) to "NO DATA" })
        fake.elm.known()
        fake.elm.volts()
        for (pid in 0..0xFF) fake.elm.read(pid)
        assertTrue(fake.asked.all { it.startsWith("01") || it == "ATRV" })
    }
}
