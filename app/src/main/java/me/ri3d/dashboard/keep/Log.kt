package me.ri3d.dashboard.keep

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last things that happened, for the page "Diagnostics" and for reports. It stays on the device. */
object Log {
    class Line(val at: Long, val part: String, val text: String)

    private const val MOST = 200
    private val lines = ArrayDeque<Line>()

    @Synchronized
    fun write(part: String, text: String, error: Throwable? = null) {
        val what = if (error == null) text else "$text: ${error.javaClass.simpleName} ${error.message.orEmpty()}".trim()
        if (lines.lastOrNull()?.let { it.part == part && it.text == what } == true) lines.removeLast()
        lines.addLast(Line(System.currentTimeMillis(), part, what))
        while (lines.size > MOST) lines.removeFirst()
        android.util.Log.i("OpenDashboard", "$part: $what", error)
    }

    @Synchronized
    fun last(count: Int): List<Line> = lines.toList().takeLast(count)

    fun asText(): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return last(MOST).joinToString("\n") { "${time.format(Date(it.at))}  ${it.part}: ${it.text}" }
    }
}
