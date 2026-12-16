package me.ri3d.opendashboard.data

import me.ri3d.opendashboard.provider.Kinds
import org.json.JSONArray
import org.json.JSONException
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList

/** A value as it came from another app, unchecked. */
class RawValue(val kind: Int, val number: Double, val text: String?, val measured: Long)

/** A checked value. [status] is [Status.OK] if there is one, otherwise the reason why not. */
class Reading(val status: Int, val kind: Int, val number: Double, val text: String, val list: ListValue?, val at: Long)

/**
 * What all connected sources say, and which of it counts. A value is checked against what its key means; it becomes
 * old when nobody confirms it; and where several sources know the same, the first one in the user's order that has a
 * good value wins.
 *
 * Time is SystemClock.elapsedRealtime(), which goes on while a head unit sleeps: after waking up, everything from
 * before is old by itself.
 */
class CarSources(private val store: DataStore) {
    class Source(val id: String, val offers: ProviderDescription) {
        internal val readings = HashMap<String, Reading>()

        /** Nobody is there who could say anything. What was said last is old from this moment on. */
        var gone = false
            internal set

        /** It does not let the launcher use it. */
        var refuses = false
            internal set

        fun reading(key: String): Reading? = readings[key]

        fun statusOf(key: String, now: Long): Int {
            val r = readings[key] ?: return if (gone) Status.UNAVAILABLE else Status.LOADING
            if (r.status != Status.OK) return if (gone) Status.UNAVAILABLE else r.status
            val offer = offers.keys.getValue(key)
            val age = now - r.at
            return if (age > offer.timeout) Status.UNAVAILABLE else if (gone || age > offer.lifetime) Status.STALE else Status.OK
        }
    }

    /** In the user's order. */
    var sources: List<Source> = emptyList()
        private set

    private var written: Set<String> = emptySet()
    private var settable: Set<String> = emptySet()

    /** While invented data is shown, nothing real may mix with it. */
    var silent = false

    /** Takes over the sources that are in use now, and lets go of what only others offered. */
    fun use(next: List<Source>, now: Long) {
        sources = next
        val keys = next.flatMapTo(LinkedHashSet()) { it.offers.keys.keys }
        val commands = next.filter { !it.refuses }.flatMapTo(LinkedHashSet()) { it.offers.commands.keys }
        if (!silent) {
            for (k in written - keys) store.setMissing(k, Status.UNSUPPORTED)
            // A theme shows the buttons for what can be done, and only for that.
            for (k in settable - commands) store.setMissing(k, Status.UNSUPPORTED)
            for (k in commands) store.setBoolean(k, true)
        }
        written = keys
        settable = commands
        write(now)
    }

    /** The source that counts for [key] at [now], or null if none offers it. */
    fun best(key: String, now: Long): Source? = sources.filter { key in it.offers.keys }.minByOrNull { it.statusOf(key, now) }

    fun receive(source: Source, values: Map<String, RawValue>, now: Long) {
        source.gone = false
        for ((key, raw) in values) source.offers.keys[key]?.let { source.readings[key] = check(it, raw, now) }
    }

    fun linked(source: Source, now: Long) {
        source.gone = false
        if (source.refuses) {
            source.refuses = false
            use(sources, now)
        }
    }

    /** Nothing more can be had from it, and nothing be asked of it, until the user connects it again. */
    fun refused(source: Source, now: Long) {
        source.gone = true
        source.refuses = true
        source.readings.clear()
        use(sources, now)
    }

    fun lost(source: Source) {
        source.gone = true
    }

    /** Writes what counts at [now]. Returns the time at which something becomes old, or [Long.MAX_VALUE]. */
    fun write(now: Long): Long {
        var next = Long.MAX_VALUE
        for (key in written) {
            var best: Source? = null
            var bestStatus = Int.MAX_VALUE
            for (s in sources) {
                val offer = s.offers.keys[key] ?: continue
                val status = s.statusOf(key, now)
                if (status <= Status.STALE) {
                    val at = s.readings.getValue(key).at
                    next = minOf(next, at + (if (status == Status.OK) offer.lifetime else offer.timeout) + 1)
                }
                // The numbers of the statuses are ordered: a good value before an old one, and "not yet" before "never".
                if (status < bestStatus) {
                    best = s
                    bestStatus = status
                }
            }
            if (best != null && !silent) write(best.offers.keys.getValue(key), best.readings[key], bestStatus)
        }
        return next
    }

    private fun write(offer: OfferedKey, reading: Reading?, status: Int) {
        if (reading == null || status > Status.STALE) {
            store.setMissing(offer.key, status)
            return
        }
        when (offer.kind) {
            Kind.NUMBER -> store.setNumber(offer.key, reading.number, offer.quantity, status)
            Kind.BOOL -> store.setBoolean(offer.key, reading.number != 0.0, status)
            Kind.TEXT -> store.setText(offer.key, reading.text, status)
            Kind.LIST -> reading.list?.let { if (shownList !== it || store.statusOf(offer.key) != status) store.setList(offer.key, it, status).also { _ -> shownList = it } }
        }
    }

    private var shownList: ListValue? = null

    companion object {
        /** One of the engine's [Kind]s as the interface to other apps counts them. */
        fun kindOnTheWay(kind: Int): Int = when (kind) {
            Kind.NUMBER -> Kinds.NUMBER
            Kind.BOOL -> Kinds.BOOLEAN
            Kind.TEXT -> Kinds.TEXT
            else -> Kinds.NONE
        }

        private const val MAX_TEXT = 200
        private const val MAX_WARNINGS = 20

        /** A source is never trusted. What does not fit the key's meaning becomes an error, not a wrong number on the screen. */
        fun check(offer: OfferedKey, raw: RawValue, now: Long): Reading {
            // Nobody has measured the future.
            val at = minOf(raw.measured, now)
            fun missing(status: Int) = Reading(status, Kind.NONE, 0.0, "", null, at)
            if (raw.kind == Kinds.NONE) return missing(raw.number.toInt().takeIf { it in Status.LOADING..Status.ERROR } ?: Status.ERROR)
            return when (offer.kind) {
                Kind.NUMBER -> if (raw.kind == Kinds.NUMBER && raw.number >= offer.min && raw.number <= offer.max) Reading(Status.OK, Kind.NUMBER, raw.number, "", null, at) else missing(Status.ERROR)
                Kind.BOOL -> if (raw.kind == Kinds.BOOLEAN) Reading(Status.OK, Kind.BOOL, raw.number, "", null, at) else missing(Status.ERROR)
                Kind.TEXT -> if (raw.kind == Kinds.TEXT && raw.text != null) Reading(Status.OK, Kind.TEXT, 0.0, plain(raw.text, MAX_TEXT), null, at) else missing(Status.ERROR)
                Kind.LIST -> {
                    val list = if (raw.kind == Kinds.LIST && raw.text != null) warnings(raw.text) else null
                    if (list == null) missing(Status.ERROR) else Reading(Status.OK, Kind.LIST, 0.0, raw.text!!, list, at)
                }

                else -> missing(Status.ERROR)
            }
        }

        private fun warnings(text: String): ListValue? = try {
            outsideJson {
                val a = JSONArray(text)
                ItemList(List(minOf(a.length(), MAX_WARNINGS)) {
                    val o = a.getJSONObject(it)
                    Item(mapOf("text" to plain(o.getString("text"), MAX_TEXT), "severity" to if (o.optString("severity") == "crit") "crit" else "warn"))
                    // Many themes have room for one.
                }.sortedBy { it["severity"] != "crit" })
            }
        } catch (_: JSONException) {
            null
        }

        /** Text from another app: one line, not endless, and nothing that rearranges what stands around it. */
        fun plain(text: String, most: Int): String = text.filterNot { it.isISOControl() || it in '\u200E'..'\u200F' || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }.trim().take(most)
    }
}
