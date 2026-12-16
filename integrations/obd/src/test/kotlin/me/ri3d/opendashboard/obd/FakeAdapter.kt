package me.ri3d.opendashboard.obd

import java.io.PipedInputStream
import java.io.PipedOutputStream

/** An adapter that answers from a list, the way the copies of the chip do: with echo, spaces and empty lines. */
class FakeAdapter(private val answers: Map<String, String>) {
    val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val toAdapter = PipedOutputStream()
    private val fromAdapter = PipedInputStream(8_192)
    val elm: Elm

    init {
        val commands = PipedInputStream(toAdapter, 8_192)
        val out = PipedOutputStream(fromAdapter)
        elm = Elm(fromAdapter, toAdapter)
        Thread({
            val line = StringBuilder()
            var echo = true
            try {
                while (true) {
                    val c = commands.read()
                    if (c < 0) break
                    if (c != 13) {
                        line.append(c.toChar())
                        continue
                    }
                    val command = line.toString()
                    line.setLength(0)
                    asked.add(command)
                    val answer = when {
                        command == "ATZ" -> "\r\r\u0000ELM327 v1.5"
                        command.startsWith("AT") -> "OK"
                        else -> answers[command] ?: "NO DATA"
                    }
                    if (answer == "nothing") continue
                    if (command == "ATE0") echo = false
                    out.write(((if (echo) "$command\r" else "") + answer + "\r\r>").toByteArray())
                    out.flush()
                }
            } catch (_: java.io.IOException) {
                // The test is over.
            }
        }, "fake adapter").apply { isDaemon = true }.start()
    }
}
