package me.ri3d.opendashboard.obd

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Talks to an adapter with an ELM327 or one of its many copies: a command and a carriage return go out, text comes
 * back and ends with a `>`. The copies differ in the details, so nothing is expected of the text between.
 *
 * Only sends what asks: settings of the adapter (`AT…`) and the services 01 and 03, which read. Nothing here can
 * change anything in a car.
 */
class Elm(private val input: InputStream, private val output: OutputStream) : Closeable {
    private val lock = Object()
    private val received = StringBuilder()
    private var ended = false

    init {
        // A Bluetooth stream cannot be read with a time limit, so somebody else waits at it.
        Thread({
            val buffer = ByteArray(512)
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    synchronized(lock) {
                        // Copies of the chip send zeros now and then.
                        for (i in 0 until n) if (buffer[i] > 0) received.append(buffer[i].toInt().toChar())
                        if (received.length > MOST) ended = true
                        lock.notifyAll()
                    }
                }
            } catch (_: IOException) {
                // Closed, from here or from there.
            }
            synchronized(lock) {
                ended = true
                lock.notifyAll()
            }
        }, "adapter").apply { isDaemon = true }.start()
    }

    /** The answer to [command] without the prompt. Throws if there is none within [wait] milliseconds. */
    fun ask(command: String, wait: Long = 3_000): String {
        synchronized(lock) { received.setLength(0) }
        output.write((command + "\r").toByteArray(Charsets.ISO_8859_1))
        output.flush()
        val end = System.nanoTime() / 1_000_000 + wait
        synchronized(lock) {
            while (true) {
                val at = received.indexOf(">")
                if (at >= 0) return received.substring(0, at)
                if (ended) throw IOException("The adapter is gone")
                val left = end - System.nanoTime() / 1_000_000
                if (left <= 0) throw IOException("No answer to $command")
                lock.wait(left)
            }
        }
    }

    /** Puts the adapter into a known state. Returns what it calls itself. */
    fun prepare(): String {
        val name = ask("ATZ", 6_000).split('\r', '\n').map { it.trim() }.lastOrNull { it.isNotEmpty() && !it.startsWith("ATZ") } ?: ""
        // No echo, no line feeds, no spaces, no addresses, and finding the car's protocol by itself.
        for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) ask(c)
        return name.take(40)
    }

    /** What the car can tell with service 01, or null if it does not answer. The first question can take long. */
    fun supported(): Set<Int>? {
        val all = HashSet<Int>()
        var block = 0
        while (block <= 0xC0) {
            var any = false
            for (m in Answers.messages(ask("01" + hex(block), if (block == 0) 25_000 else 5_000))) {
                if (m.size < 6 || m[0] != 0x41 || m[1] != block) continue
                any = true
                for (i in 0 until 32) if (m[2 + i / 8] shr (7 - i % 8) and 1 == 1) all.add(block + 1 + i)
            }
            if (!any) return if (block == 0) null else all
            // The last bit of each block says whether the next one exists.
            block += 0x20
            if (block !in all) break
        }
        return all
    }

    /** The bytes of one value, or null if the car gives none now. */
    fun read(pid: Int, length: Int): IntArray? =
        Answers.messages(ask("01" + hex(pid))).firstOrNull { it.size >= 2 + length && it[0] == 0x41 && it[1] == pid }?.let { it.copyOfRange(2, 2 + length) }

    /** Stored fault codes such as P0301. */
    fun codes(): List<String> = Answers.messages(ask("03", 5_000)).flatMapTo(LinkedHashSet(), Answers::codes).toList()

    override fun close() {
        synchronized(lock) { ended = true }
        for (c in listOf(output, input)) try {
            c.close()
        } catch (_: IOException) {
            // Gone already.
        }
    }

    private companion object {
        const val MOST = 16 * 1024

        fun hex(v: Int): String = v.toString(16).uppercase().padStart(2, '0')
    }
}

/** Makes bytes of what an adapter writes. */
object Answers {
    private val BYTES = Regex("([0-9A-F]{2})+")
    private val LENGTH = Regex("[0-9A-F]{3}")
    private val PART = Regex("[0-9A-F]:([0-9A-F]{2})*")
    private val SEARCHING = Regex("^SEARCHING\\.*")

    /**
     * The messages in an answer. Several parts of the car may answer, one line each. What is longer than a line comes
     * as its length, then numbered parts. Everything that is not a message, such as NO DATA, is passed over.
     */
    fun messages(text: String): List<IntArray> {
        val out = ArrayList<IntArray>()
        var length = -1
        val long = StringBuilder()
        fun finish() {
            if (length > 0 && long.length >= length * 2) out.add(bytes(long.substring(0, length * 2)))
            length = -1
            long.setLength(0)
        }
        for (raw in text.uppercase().split('\r', '\n')) {
            val line = raw.filterNot { it.isWhitespace() }.replace(SEARCHING, "")
            when {
                LENGTH.matches(line) -> {
                    finish()
                    length = line.toInt(16)
                }

                length > 0 && PART.matches(line) -> long.append(line, 2, line.length)
                BYTES.matches(line) -> {
                    finish()
                    out.add(bytes(line))
                }
            }
        }
        finish()
        return out
    }

    private fun bytes(hex: String) = IntArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16) }

    /** The fault codes in an answer to service 03. Two bytes are one code; newer cars put their number first. */
    fun codes(message: IntArray): List<String> {
        if (message.isEmpty() || message[0] != 0x43) return emptyList()
        val start = if (message.size % 2 == 0) 2 else 1
        val out = ArrayList<String>()
        for (i in start until message.size - 1 step 2) {
            val (a, b) = message[i] to message[i + 1]
            // Nothing but zeros fills up the message.
            if (a == 0 && b == 0) continue
            out.add("PCBU"[a shr 6].toString() + (a shr 4 and 3) + (a and 15).toString(16).uppercase() + b.toString(16).uppercase().padStart(2, '0'))
        }
        return out
    }
}
