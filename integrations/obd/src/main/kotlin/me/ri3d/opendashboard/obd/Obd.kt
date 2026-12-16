package me.ri3d.opendashboard.obd

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import me.ri3d.opendashboard.provider.Reason
import me.ri3d.opendashboard.provider.State
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The connection to the adapter, for the whole app: an adapter accepts only one. It exists while somebody wants
 * values or looks at the settings, and a minute longer.
 *
 * A car that does not answer is asked again more and more rarely: questions can keep its computers awake, and they
 * live on the battery.
 */
class Obd private constructor(private val context: Context) {
    interface Watcher {
        /** One of [State] and what it means in words, on the main thread. */
        fun onState(state: Int, text: String)
    }

    /** Where its words come from: whoever uses it knows the user's language. */
    @Volatile
    var resources: Resources = context.resources

    /** The service, while it runs. */
    @Volatile
    var sink: Sink? = null

    private val main = Handler(Looper.getMainLooper())
    private val lock = Object()
    private val watchers = CopyOnWriteArraySet<Watcher>()

    @Volatile
    private var wanted: Map<String, Int> = emptyMap()

    // All of these are only touched while holding the lock.
    private var changed = true
    private var restart = false
    private var thread: Thread? = null
    private var open: Closeable? = null

    private var state = State.CONNECTING
    private var text = ""

    fun watch(watcher: Watcher) {
        watchers.add(watcher)
        watcher.onState(state, text)
        wake()
    }

    fun leave(watcher: Watcher) {
        watchers.remove(watcher)
        wake()
    }

    fun want(next: Map<String, Int>) {
        synchronized(lock) {
            wanted = next
            changed = true
        }
        wake()
    }

    /** Another adapter was chosen, or a permission given: start from the beginning, now. */
    fun again() {
        val old = synchronized(lock) {
            restart = true
            changed = true
            open.also { open = null }
        }
        // Closing is what ends a connect or a read that hangs.
        Thread({ close(old) }, "close").start()
        wake()
    }

    private fun needed(): Boolean = wanted.isNotEmpty() || watchers.isNotEmpty()

    private fun wake() = synchronized(lock) {
        if (thread == null && needed()) thread = Thread(::run, "obd").apply { start() }
        lock.notifyAll()
    }

    /** Sleeps, but not through a restart. */
    private fun pause(millis: Long) = synchronized(lock) { if (millis > 0 && !restart) lock.wait(millis) }

    private fun run() {
        var failures = 0
        while (true) {
            synchronized(lock) {
                // Many leave the dashboard only for a moment, and connecting takes seconds.
                if (!needed()) {
                    val end = SystemClock.elapsedRealtime() + LINGER
                    while (!needed() && SystemClock.elapsedRealtime() < end) lock.wait(end - SystemClock.elapsedRealtime())
                }
                if (!needed()) {
                    thread = null
                    return
                }
                restart = false
            }
            val answered = try {
                connection()
            } catch (e: IOException) {
                Log.i(TAG, "The connection to the adapter ended: $e")
                tell(State.FAILED, R.string.no_adapter)
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "A permission is missing", e)
                tell(State.NEEDS_SETTINGS, R.string.needs_permission)
                false
            } finally {
                close(synchronized(lock) { open.also { open = null } })
            }
            failures = if (answered) 0 else failures + 1
            val again = synchronized(lock) { restart }
            if (!again && needed()) {
                for (k in synchronized(lock) { wanted.keys.toList() }) sink?.missing(k, Reason.UNAVAILABLE)
                val end = SystemClock.elapsedRealtime() + (WAIT shl minOf(failures, 5)).coerceAtMost(MOST_WAIT)
                while (needed() && !synchronized(lock) { restart } && SystemClock.elapsedRealtime() < end) pause(end - SystemClock.elapsedRealtime())
            }
        }
    }

    /** One connection from beginning to end. Returns whether the car answered; throws if the adapter does not. */
    private fun connection(): Boolean {
        val choice = Choice.load(context)
        if (choice == null) {
            tell(State.NEEDS_SETTINGS, R.string.choose_adapter)
            return false
        }
        if (choice.bluetooth != null) {
            if (!Links.mayUseBluetooth(context)) {
                tell(State.NEEDS_SETTINGS, R.string.needs_permission)
                return false
            }
            if (Links.bluetooth(context)?.isEnabled != true) {
                tell(State.FAILED, R.string.bluetooth_off)
                return false
            }
        }
        tell(State.CONNECTING, R.string.connecting)
        val link = Links.open(context, choice) { c ->
            val late = synchronized(lock) {
                open = c
                restart
            }
            if (late) throw IOException("Not wanted any more")
        }
        Elm(link.input, link.output).use { elm ->
            val adapter = elm.prepare()
            tell(State.CONNECTING, R.string.asking_car, adapter)
            val supported = elm.supported()
            if (supported == null) {
                tell(State.FAILED, R.string.no_car)
                return false
            }
            tell(State.READY, R.string.ready, adapter, Signal.ALL.filter { it.pid in supported }.map { it.key }.distinct().size)
            poll(elm, supported)
        }
        return true
    }

    private fun poll(elm: Elm, supported: Set<Int>) {
        val poller = Poller(elm, supported, object : Sink {
            override fun value(key: String, value: Any) = sink?.value(key, value) ?: Unit
            override fun missing(key: String, reason: Int) = sink?.missing(key, reason) ?: Unit
            override fun faults(codes: List<String>?) = sink?.faults(codes) ?: Unit
        })
        synchronized(lock) { changed = true }
        var idleSince = -1L
        while (true) {
            synchronized(lock) {
                if (restart) return
                if (changed) poller.want(wanted)
                changed = false
            }
            val now = SystemClock.elapsedRealtime()
            if (needed()) idleSince = -1 else if (idleSince < 0) idleSince = now else if (now - idleSince > LINGER) return
            // With the ignition off, the car stops answering while the adapter goes on.
            if (poller.silent >= SILENT) {
                tell(State.FAILED, R.string.no_car)
                return
            }
            val wait = poller.step(now)
            if (wait > 0) pause(minOf(wait, 1_000))
        }
    }

    private fun close(c: Closeable?) {
        try {
            c?.close()
        } catch (_: IOException) {
            // Gone already.
        }
    }

    private fun tell(state: Int, words: Int, vararg values: Any) {
        val text = resources.getString(words, *values)
        main.post {
            this.state = state
            this.text = text
            for (w in watchers) w.onState(state, text)
        }
    }

    companion object {
        private const val TAG = "OpenDashboard"
        private const val LINGER = 60_000L
        private const val WAIT = 2_000L
        private const val MOST_WAIT = 60_000L
        private const val SILENT = 12

        @SuppressLint("StaticFieldLeak") // It is the application's context, which lives as long as the process.
        private var instance: Obd? = null

        /** For the main thread. */
        fun get(context: Context): Obd = instance ?: Obd(context.applicationContext).also { instance = it }
    }
}
