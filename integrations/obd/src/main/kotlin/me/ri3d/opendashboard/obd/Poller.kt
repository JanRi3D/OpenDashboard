package me.ri3d.opendashboard.obd

import me.ri3d.opendashboard.provider.Reason

/** Who gets what was read. */
interface Sink {
    fun value(key: String, value: Any)
    fun missing(key: String, reason: Int)

    /** The engine's fault light is off (null) or on, with the codes that are known. */
    fun faults(codes: List<String>?)
}

/**
 * Asks the car for one value after the other. An adapter manages some ten questions in a second, so each value has
 * its own pace, and what is most overdue comes first. Not for several threads.
 */
class Poller(private val elm: Elm, private val supported: Set<Int>, private val sink: Sink) {
    private val due = HashMap<Int, Long>()
    private var plan: List<Pair<Signal, Int>> = emptyList()
    private var speed = 0.0
    private var speedAt = Long.MIN_VALUE / 2
    private var codes: List<String> = emptyList()
    private var codesAt = Long.MIN_VALUE / 2

    /** Questions without an answer, one after the other. With the ignition off, a car no longer answers anything. */
    var silent = 0
        private set

    /** [wanted] is a key and the milliseconds between two values. */
    fun want(wanted: Map<String, Int>) {
        for (s in Signal.ALL) if (s.key in wanted && s.pid !in supported) sink.missing(s.key, Reason.UNSUPPORTED)
        plan = Signal.ALL.mapNotNull { s ->
            val asked = wanted[s.key] ?: return@mapNotNull null
            if (s.pid in supported) s to maxOf(asked, s.pace) else null
        }
        // Consumption for a distance needs to know how fast that is.
        if (plan.any { it.first.key == Signal.CONSUMPTION } && plan.none { it.first.key == SPEED.key } && Signal.SPEED_PID in supported) plan = plan + (SPEED to 1_000)
        val pids = plan.map { it.first.pid }.toSet()
        due.keys.retainAll(pids)
        for (p in pids) if (p !in due) due[p] = 0
    }

    /** Asks for what is due at [now]. Returns the milliseconds until there is something to do again. */
    fun step(now: Long): Long {
        val (pid, at) = due.minByOrNull { it.value } ?: return 1_000
        if (at > now) return at - now
        val mine = plan.filter { it.first.pid == pid }
        due[pid] = now + mine.minOf { it.second }
        val bytes = elm.read(pid, mine[0].first.length)
        if (bytes == null) {
            silent++
            for ((s, _) in mine) sink.missing(s.key, Reason.UNAVAILABLE)
            return 0
        }
        silent = 0
        for ((s, _) in mine) tell(s, bytes, now)
        return 0
    }

    private fun tell(s: Signal, bytes: IntArray, now: Long) {
        val v = s.value(bytes)
        when (s.key) {
            Signal.CONSUMPTION -> {
                val kmh = speed * 3.6
                // Standing still, every distance takes for ever.
                if (now - speedAt > 3_000 || kmh < 5.0) sink.missing(s.key, Reason.UNAVAILABLE) else sink.value(s.key, minOf(v as Double / kmh * 100.0, 99.9))
            }

            Signal.WARNINGS -> {
                if (v == true && now - codesAt > 60_000) {
                    codes = elm.codes()
                    codesAt = now
                }
                sink.faults(if (v == true) codes else null)
            }

            else -> {
                if (s === SPEED) {
                    speed = v as Double
                    speedAt = now
                }
                sink.value(s.key, v)
            }
        }
    }

    private companion object {
        val SPEED = Signal.ALL.first { it.key == "vehicle.speed" }
    }
}
