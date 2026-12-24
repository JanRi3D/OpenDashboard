package me.ri3d.dashboard.live

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import me.ri3d.dashboard.keep.Log
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/** The answers of the diagnostic socket, as the norm SAE J1979 lays them down. */
object Obd {
    const val STATE = 0x01
    const val COOLANT = 0x05
    const val RPM = 0x0C
    const val SPEED = 0x0D
    const val AIR = 0x10
    const val FUEL = 0x2F
    const val VOLTAGE = 0x42
    const val OUTSIDE = 0x46
    const val KIND = 0x51
    const val OIL = 0x5C
    const val USE = 0x5E
    const val TOTAL = 0xA6

    /** The bytes that follow "41" and the number of the question; one entry for each control unit that has answered. */
    fun answers(text: String, pid: Int): List<IntArray> {
        val wanted = "41%02X".format(pid)
        return text.split('\r', '\n', '>').mapNotNull { line ->
            val hex = line.filterNot { it.isWhitespace() }.uppercase()
            // Some adapters show the address of the control unit in front, although they were told not to.
            val at = hex.indexOf(wanted)
            if (at < 0) return@mapNotNull null
            val data = hex.substring(at + 4).takeWhile { it in '0'..'9' || it in 'A'..'F' }
            IntArray(data.length / 2) { data.substring(it * 2, it * 2 + 2).toInt(16) }
        }
    }

    /** Which questions the car knows an answer to, out of the 32 after [from]. */
    fun known(text: String, from: Int): Set<Int> = answers(text, from).filter { it.size >= 4 }.flatMap { data ->
        (0 until 32).filter { data[it / 8] shr (7 - it % 8) and 1 == 1 }.map { from + it + 1 }
    }.toSet()

    /** What an answer says about the car. */
    fun read(pid: Int, data: IntArray): Map<Signal, Float> {
        fun long(count: Int) = if (data.size < count) null else data.take(count).fold(0L) { sum, it -> sum shl 8 or it.toLong() }?.toFloat()
        fun one(signal: Signal, value: Float?) = if (value == null) emptyMap() else mapOf(signal to value)
        return when (pid) {
            STATE -> if (data.isEmpty()) emptyMap() else mapOf(Signal.FAULTS to (data[0] and 0x7F).toFloat(), Signal.WARN_ENGINE to (data[0] shr 7).toFloat())
            COOLANT -> one(Signal.COOLANT, long(1)?.minus(40))
            RPM -> long(2)?.div(4)?.let { mapOf(Signal.RPM to it, Signal.RUNNING to if (it > 300) 1f else 0f) }.orEmpty()
            SPEED -> one(Signal.SPEED, long(1))
            FUEL -> one(Signal.FUEL, long(1)?.times(100f / 255))
            VOLTAGE -> one(Signal.VOLTAGE, long(2)?.div(1000))
            OUTSIDE -> one(Signal.OUTSIDE, long(1)?.minus(40))
            OIL -> one(Signal.OIL, long(1)?.minus(40))
            TOTAL -> one(Signal.TOTAL, long(4)?.div(10))
            else -> emptyMap()
        }
    }

    /** Litres an hour: from the injection, or from the air that a petrol engine draws in. */
    fun litres(pid: Int, data: IntArray, petrol: Boolean): Float? {
        if (data.size < 2) return null
        val value = data[0] * 256 + data[1]
        return if (pid == USE) value / 20f else if (pid == AIR && petrol) value / 100f * 3600 / (14.7f * 745) else null
    }
}

/** Speaks with an ELM327, the chip in nearly every adapter. It only asks; nothing in the car is changed or cleared. */
class Elm(private val input: InputStream, private val output: OutputStream) {
    /** Sends a line and waits for the ">" with which the adapter says that it is ready again. */
    fun ask(line: String, patience: Long = 2000): String {
        while (input.available() > 0) input.read()
        output.write("$line\r".toByteArray(Charsets.US_ASCII))
        output.flush()
        val out = StringBuilder()
        val end = System.nanoTime() + patience * 1_000_000
        while (System.nanoTime() < end) {
            if (input.available() == 0) {
                Thread.sleep(4)
                continue
            }
            val sign = input.read()
            if (sign < 0) throw IOException("The adapter has gone")
            if (sign == '>'.code) return out.toString()
            // Cheap adapters send empty bytes in between.
            if (sign != 0) out.append(sign.toChar())
        }
        throw IOException("No answer to $line")
    }

    /** Wakes the adapter and lets it find out what the car speaks. */
    fun begin() {
        try {
            ask("ATZ", 4000)
        } catch (e: IOException) {
            // Some are still busy with their own start; the second time they answer.
            ask("ATZ", 6000)
        }
        // No echo, no line feeds, no spaces, no addresses, and the protocol of its own choice.
        for (line in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) ask(line)
    }

    /** What the car can answer. Empty as long as the ignition is off. */
    fun known(): Set<Int> {
        val known = HashSet<Int>()
        for (from in listOf(0x00, 0x20, 0x40, 0x60, 0x80, 0xA0)) {
            if (from > 0 && from !in known) break
            // The first question makes the adapter look for the protocol, which can take a while.
            known += Obd.known(ask("01%02X".format(from), if (from == 0) 15_000 else 3000), from)
        }
        return known
    }

    fun read(pid: Int): IntArray? = Obd.answers(ask("01%02X".format(pid)), pid).firstOrNull()

    /** The voltage at the socket, which the adapter measures itself: "12.4V". */
    fun volts(): Float? = Regex("(\\d+\\.\\d+)").find(ask("ATRV"))?.value?.toFloatOrNull()
}

/** Keeps the connection to the adapter and tells what it says. */
class Adapter(private val live: Live) {
    private val main = Handler(Looper.getMainLooper())
    private var address = ""
    private var reader: Reader? = null

    @Volatile
    var answers = false
        private set

    fun use(wanted: String) {
        if (wanted == address) return
        address = wanted
        reader?.end()
        reader = null
        answers = false
        live.car.forget(Source.OBD)
        if (wanted.isNotEmpty()) reader = Reader(wanted).apply { start() }
    }

    private inner class Reader(private val place: String) : Thread("adapter") {
        @Volatile
        private var ended = false
        /** Closes what is open. A socket has only been a Closeable since Android 4.4, so this is not one either. */
        private var close: (() -> Unit)? = null
        private var use: Float? = null

        fun end() {
            ended = true
            interrupt()
            hangUp()
        }

        private fun hangUp() = try {
            close?.invoke()
        } catch (e: IOException) {
            Log.write("OBD", "Closing failed", e)
        }

        override fun run() {
            var pause = 3000L
            while (!ended) {
                try {
                    val (input, output) = connect()
                    pause = 3000
                    talk(Elm(input, output))
                } catch (e: InterruptedException) {
                    return
                } catch (e: Exception) {
                    if (!ended) Log.write("OBD", "Not connected", e)
                }
                hangUp()
                if (ended) return
                tell(emptyMap(), Signal.entries.toSet())
                answers = false
                try {
                    sleep(pause)
                } catch (e: InterruptedException) {
                    return
                }
                pause = minOf(pause * 2, 30_000)
            }
        }

        private fun connect(): Pair<InputStream, OutputStream> {
            if (place.startsWith("ip:")) {
                val at = place.removePrefix("ip:")
                val socket = Socket()
                close = { socket.close() }
                socket.connect(InetSocketAddress(at.substringBeforeLast(':'), at.substringAfterLast(':').toInt()), 8000)
                socket.tcpNoDelay = true
                return socket.getInputStream() to socket.getOutputStream()
            }
            val socket = bluetooth(place.removePrefix("bt:"))
            return socket.inputStream to socket.outputStream
        }

        @SuppressLint("MissingPermission")
        private fun bluetooth(address: String): BluetoothSocket {
            @Suppress("DEPRECATION")
            val adapter = BluetoothAdapter.getDefaultAdapter()?.takeIf { it.isEnabled } ?: throw IOException("Bluetooth is off")
            val device = adapter.getRemoteDevice(address)
            // Old and cheap adapters know neither the encryption nor the list of their services.
            val ways = listOf<(BluetoothDevice) -> BluetoothSocket>(
                { it.createInsecureRfcommSocketToServiceRecord(SERIAL) },
                { it.createRfcommSocketToServiceRecord(SERIAL) },
                { it.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(it, 1) as BluetoothSocket },
            )
            var last: Exception? = null
            for (way in ways) try {
                val socket = way(device)
                close = { socket.close() }
                socket.connect()
                return socket
            } catch (e: Exception) {
                last = e
                hangUp()
                if (ended) break
            }
            throw IOException("No connection to $address", last)
        }

        private fun talk(elm: Elm) {
            elm.begin()
            while (!ended) {
                val known = elm.known()
                elm.volts()?.let { if (Obd.VOLTAGE !in known) tell(mapOf(Signal.VOLTAGE to it)) }
                if (known.isEmpty()) {
                    // The ignition is off. What was true before is not any more.
                    tell(emptyMap(), Signal.entries.toSet() - Signal.VOLTAGE)
                    sleep(5000)
                    continue
                }
                drive(elm, known)
            }
        }

        /** Asks for speed and engine all the time, and for one of the others in between. */
        private fun drive(elm: Elm, known: Set<Int>) {
            val petrol = Obd.KIND in known && elm.read(Obd.KIND)?.firstOrNull() == 1
            val often = listOf(Obd.SPEED, Obd.RPM).filter { it in known }
            val air = if (Obd.USE in known) Obd.USE else if (petrol && Obd.AIR in known) Obd.AIR else null
            val others = listOfNotNull(Obd.STATE, Obd.COOLANT, air, Obd.FUEL, Obd.VOLTAGE.takeIf { it in known }, Obd.OUTSIDE, Obd.OIL, air, Obd.TOTAL).filter { it in known }
            var round = 0
            var silent = 0
            while (!ended && silent < 6) {
                val began = System.nanoTime()
                val found = HashMap<Signal, Float>()
                for (pid in often) elm.read(pid)?.let { found += Obd.read(pid, it) }
                if (found.isEmpty()) silent++ else silent = 0
                if (others.isNotEmpty()) {
                    val pid = others[round % others.size]
                    elm.read(pid)?.let { data ->
                        found += Obd.read(pid, data)
                        if (pid == air) consumption(Obd.litres(pid, data, petrol), found[Signal.SPEED])?.let { found[Signal.USE] = it }
                    }
                }
                if (Obd.VOLTAGE !in known && round % 40 == 39) elm.volts()?.let { found[Signal.VOLTAGE] = it }
                round++
                tell(found)
                val rest = 200 - (System.nanoTime() - began) / 1_000_000
                if (rest > 0) sleep(rest)
            }
        }

        /** Litres on 100 km. The value of a moment jumps, so it follows slowly. */
        private fun consumption(litres: Float?, kmh: Float?): Float? {
            if (litres == null || kmh == null || kmh < 5) return use
            val now = (litres / kmh * 100).coerceAtMost(60f)
            use = use?.let { it + (now - it) * 0.12f } ?: now
            return use
        }

        private fun tell(values: Map<Signal, Float>, gone: Set<Signal> = emptySet()) {
            if (values.isNotEmpty()) answers = true
            main.post {
                if (reader !== this) return@post
                var changed = false
                for (signal in gone) if (signal !in values) changed = live.car.set(Source.OBD, signal, null) || changed
                for ((signal, value) in values) changed = live.car.set(Source.OBD, signal, value) || changed
                if (changed) live.changed()
            }
        }
    }

    private companion object {
        /** The serial port over Bluetooth. */
        val SERIAL: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
