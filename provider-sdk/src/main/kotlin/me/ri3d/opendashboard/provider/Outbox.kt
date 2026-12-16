package me.ri3d.opendashboard.provider

/**
 * The latest value of every key, and what of it one launcher has still to be told. Sources call [set] as often as
 * they like; what is sent keeps to the pace the launcher asked for. No Android in here, and no threads: whoever
 * uses it holds one lock.
 */
internal class Outbox {
    class Value(val kind: Int, val number: Double, val text: String?, var measured: Long) {
        fun same(o: Value): Boolean = kind == o.kind && number.compareTo(o.number) == 0 && text == o.text
    }

    /** What a launcher wants of one key, and what it got last. */
    internal class Line(val interval: Int, val lifetime: Int) {
        var sent: Value? = null
        var sentMeasured = 0L
        var at = Long.MIN_VALUE / 2
    }

    class Batch(val keys: ArrayList<String> = ArrayList(), val values: ArrayList<Value> = ArrayList())

    /** One launcher. */
    class Reader {
        internal val lines = LinkedHashMap<String, Line>()

        /** Milliseconds until something new may be sent that was held back last time, or -1. */
        var due = -1L
            internal set
    }

    private val values = HashMap<String, Value>()

    fun set(key: String, value: Value) {
        val before = values[key]
        if (before != null && before.same(value)) before.measured = value.measured else values[key] = value
    }

    /** Everything said last is still true at [now]. */
    fun confirm(now: Long) {
        for (v in values.values) v.measured = now
    }

    fun want(reader: Reader, keys: Array<String>, intervals: IntArray, lifetimes: IntArray) {
        val before = HashMap(reader.lines)
        reader.lines.clear()
        for (i in keys.indices) {
            val line = Line(intervals.getOrElse(i) { 1_000 }.coerceAtLeast(50), lifetimes.getOrElse(i) { 10_000 }.coerceAtLeast(500))
            before[keys[i]]?.let {
                line.sent = it.sent
                line.sentMeasured = it.sentMeasured
                line.at = it.at
            }
            reader.lines[keys[i]] = line
        }
    }

    /** What [reader] was told last of [key] did not arrive. Its pace stays the same. */
    fun lost(reader: Reader, key: String) {
        reader.lines[key]?.sent = null
    }

    /** What [reader] should be told at [now]; null if nothing. */
    fun take(reader: Reader, now: Long): Batch? {
        var out: Batch? = null
        reader.due = -1L
        for ((key, line) in reader.lines) {
            val value = values[key] ?: continue
            val last = line.sent
            // The same again is only worth saying before the launcher starts to doubt it.
            if (last != null && last.same(value) && (value.measured <= line.sentMeasured || now - line.at < line.lifetime / 3)) continue
            val wait = line.interval - (now - line.at)
            if (wait > 0) {
                reader.due = if (reader.due < 0) wait else minOf(reader.due, wait)
                continue
            }
            line.sent = value
            line.sentMeasured = value.measured
            line.at = now
            out = (out ?: Batch()).also {
                it.keys.add(key)
                it.values.add(Value(value.kind, value.number, value.text, value.measured))
            }
        }
        return out
    }
}
