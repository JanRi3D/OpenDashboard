package me.ri3d.opendashboard.provider

import android.app.Service
import android.content.Intent
import android.content.res.Resources
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/**
 * A source of car data. Extend it, describe what it offers in a file (spec/format/providers.md) and name both in
 * the manifest. Nothing of it runs before the user has connected it in the launcher.
 *
 * [onWanted] and [onCommand] are called on the main thread. [set], [missing], [confirm] and [state] can be called
 * from any thread and as often as there is news; the library sends what the launcher asked for and no more.
 */
abstract class Provider : Service() {
    /**
     * What somebody looks at now: key to the milliseconds between two values at most. Read the rest less often or not
     * at all. Empty means that nobody looks: let go of the car, the adapter and the battery.
     */
    protected abstract fun onWanted(wanted: Map<String, Int>)

    /**
     * Carry out a command the description offers. The launcher has checked the argument against the description and
     * asked the user once. Whether it is safe now is for this app to decide. Call [answer] exactly once, from any
     * thread, with one of [Result] and, if it did not work, a short sentence for the user.
     */
    protected open fun onCommand(command: String, argument: Argument, answer: (result: Int, text: String?) -> Unit) = answer(Result.UNKNOWN_COMMAND, null)

    /** What a command is given. Only the part that the description announces has a meaning. */
    class Argument(val number: Double, val text: String?) {
        val boolean: Boolean get() = number != 0.0
    }

    class Warning(val text: String, val critical: Boolean)

    /** [value] is true now, in the unit of the specification. */
    protected fun set(key: String, value: Double) {
        if (value.isNaN() || value.isInfinite()) missing(key, Reason.ERROR) else put(key, Kinds.NUMBER, value, null)
    }

    protected fun set(key: String, value: Boolean) = put(key, Kinds.BOOLEAN, if (value) 1.0 else 0.0, null)

    protected fun set(key: String, value: String) = put(key, Kinds.TEXT, 0.0, value)

    /** `vehicle.warnings`. No warnings is an empty list, and different from not knowing. */
    protected fun setWarnings(warnings: List<Warning>) {
        val list = JSONArray()
        for (w in warnings) list.put(JSONObject().put("text", w.text).put("severity", if (w.critical) "crit" else "warn"))
        put("vehicle.warnings", Kinds.LIST, 0.0, list.toString())
    }

    /** There is no value, for one of the reasons in [Reason]. Never write a zero for "unknown". */
    protected fun missing(key: String, reason: Int = Reason.UNAVAILABLE) = put(key, Kinds.NONE, reason.toDouble(), null)

    /**
     * Everything said last is still true. For cars that only tell about changes: call it every second as long as the
     * connection is proven to be there, or the launcher takes the values for old.
     */
    protected fun confirm() {
        synchronized(outbox) { outbox.confirm(SystemClock.elapsedRealtime()) }
        schedule()
    }

    /** How the connection to the car is, one of [State], with a short sentence in the user's language if it is not ready. */
    protected fun state(state: Int, text: String? = null) {
        val told = synchronized(outbox) {
            if (lastState == state && lastText == text) return
            lastState = state
            lastText = text
            sessions.values.toList()
        }
        for (s in told) tellState(s)
    }

    // ---------------------------------------------------------------- nothing below concerns an app

    private val main = Handler(Looper.getMainLooper())
    private val outbox = Outbox()
    private var lastState = State.CONNECTING
    private var lastText: String? = null

    /** By uid. Like everything else that several threads use, only touched while holding [outbox]. */
    private val sessions = HashMap<Int, Session>()
    private var scheduled = false
    private var scheduledFor = 0L
    private val callers by lazy { Callers(this) }

    private inner class Session(val uid: Int, val callback: IProviderCallback) : IBinder.DeathRecipient {
        val reader = Outbox.Reader()
        var wanted: Map<String, Int> = emptyMap()

        /** False while the launcher has not heard [lastState]. */
        @Volatile
        var stateTold = false

        override fun binderDied() = end(this)

        /**
         * False if it did not arrive. That need not mean that the launcher is gone, even if Android's error says so:
         * another app that talks without end can fill the space where its messages wait. Then it is worth trying again.
         */
        fun tell(what: IProviderCallback.() -> Unit): Boolean = try {
            callback.what()
            true
        } catch (_: RemoteException) {
            if (!callback.asBinder().isBinderAlive) end(this)
            false
        }
    }

    private fun tellState(session: Session) {
        val (state, text) = synchronized(outbox) { lastState to lastText }
        session.stateTold = session.tell { onState(state, text) }
        if (!session.stateTold) schedule(AGAIN_MILLIS)
    }

    private fun end(session: Session) {
        synchronized(outbox) { if (sessions[session.uid] === session) sessions.remove(session.uid) }
        try {
            session.callback.asBinder().unlinkToDeath(session, 0)
        } catch (_: NoSuchElementException) {
            // It was never linked, or is dead already.
        }
        main.post(::wantedChanged)
    }

    private val binder = object : IProvider.Stub() {
        /** The session of the caller, if the user allowed it. Asked at every call: this binder is the same for all. */
        private fun session(): Session? = synchronized(outbox) { sessions[Binder.getCallingUid()] }

        override fun connect(version: Int, callback: IProviderCallback?) {
            if (callback == null) return
            val uid = Binder.getCallingUid()
            if (!callers.allows(this@Provider.javaClass.name, uid)) {
                try {
                    callback.onRefused()
                } catch (_: RemoteException) {
                    // Then nobody is there to be told.
                }
                return
            }
            session()?.let(::end)
            val session = Session(uid, callback)
            try {
                callback.asBinder().linkToDeath(session, 0)
            } catch (_: RemoteException) {
                return
            }
            synchronized(outbox) { sessions[uid] = session }
            // If this does not arrive, the launcher connects again by itself.
            if (session.tell { onConnected(Contract.VERSION) }) tellState(session)
        }

        override fun subscribe(keys: Array<String>?, intervals: IntArray?, lifetimes: IntArray?) {
            val s = session() ?: return
            val k = keys ?: emptyArray()
            synchronized(outbox) {
                outbox.want(s.reader, k, intervals ?: IntArray(0), lifetimes ?: IntArray(0))
                s.wanted = k.indices.associate { k[it] to (intervals?.getOrNull(it) ?: 1_000) }
            }
            main.post(::wantedChanged)
            schedule()
        }

        override fun invoke(call: Int, command: String?, kind: Int, number: Double, text: String?) {
            val s = session() ?: return
            if (command == null) return
            main.post {
                onCommand(command, Argument(number, text)) { result, words ->
                    if (!s.tell { onResult(call, result, words) }) main.postDelayed({ s.tell { onResult(call, result, words) } }, AGAIN_MILLIS)
                }
            }
        }

        override fun disconnect() {
            session()?.let(::end)
        }
    }

    private var before: Map<String, Int> = emptyMap()

    private fun wantedChanged() {
        val all = HashMap<String, Int>()
        synchronized(outbox) { for (s in sessions.values) for ((k, i) in s.wanted) all[k] = minOf(i, all[k] ?: i) }
        if (all == before) return
        before = all
        onWanted(all)
    }

    private fun put(key: String, kind: Int, number: Double, text: String?) {
        synchronized(outbox) { outbox.set(key, Outbox.Value(kind, number, text, SystemClock.elapsedRealtime())) }
        schedule()
    }

    private val flush = Runnable {
        val now = SystemClock.elapsedRealtime()
        var due = -1L
        val untold = ArrayList<Session>()
        val out = synchronized(outbox) {
            scheduled = false
            sessions.values.filterTo(untold) { !it.stateTold }
            sessions.values.mapNotNull { s ->
                val batch = outbox.take(s.reader, now)
                if (s.reader.due >= 0) due = if (due < 0) s.reader.due else minOf(due, s.reader.due)
                batch?.let { s to it }
            }
        }
        // What came too soon after the value before it must not be forgotten if nothing follows.
        if (due >= 0) schedule(due)
        untold.forEach(::tellState)
        for ((session, batch) in out) {
            // In portions: what one call can carry is limited, and shared by all calls on their way.
            for (from in 0 until batch.keys.size step PORTION) {
                val part = from until minOf(from + PORTION, batch.keys.size)
                val v = batch.values
                val arrived = session.tell {
                    onValues(
                        Array(part.count()) { batch.keys[from + it] }, IntArray(part.count()) { v[from + it].kind }, DoubleArray(part.count()) { v[from + it].number },
                        Array(part.count()) { v[from + it].text }, LongArray(part.count()) { v[from + it].measured },
                    )
                }
                if (!arrived) {
                    synchronized(outbox) { for (i in part) outbox.lost(session.reader, batch.keys[i]) }
                    schedule(AGAIN_MILLIS)
                }
            }
        }
    }

    /** What is said within a few milliseconds leaves together. */
    private fun schedule(wait: Long = 0) {
        val at = SystemClock.uptimeMillis() + maxOf(wait, GATHER_MILLIS)
        synchronized(outbox) {
            if (scheduled && scheduledFor <= at) return
            scheduled = true
            scheduledFor = at
        }
        main.removeCallbacks(flush)
        main.postAtTime(flush, at)
    }

    private var words: Resources? = null

    /** `getString` answers in the language the launcher speaks. */
    override fun getResources(): Resources = words ?: super.getResources()

    final override fun onBind(intent: Intent): IBinder {
        words = Language.resources(this, intent.getStringExtra(Contract.EXTRA_LANGUAGE))
        return binder
    }

    override fun onDestroy() {
        synchronized(outbox) { sessions.clear() }
        main.removeCallbacks(flush)
        wantedChanged()
        super.onDestroy()
    }

    private companion object {
        const val PORTION = 100
        const val GATHER_MILLIS = 20L

        /** When something is tried again that did not arrive. */
        const val AGAIN_MILLIS = 300L
    }
}
