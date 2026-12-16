package me.ri3d.opendashboard.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import me.ri3d.opendashboard.provider.Contract
import me.ri3d.opendashboard.provider.IProvider
import me.ri3d.opendashboard.provider.IProviderCallback

/**
 * The connection to one car data app. It survives whatever the app does: not starting, crashing, hanging, or
 * talking without end. For the main thread; what the app says arrives on other threads and is gathered first.
 */
class ProviderLink(
    private val context: Context,
    private val component: ComponentName,
    /** In which the app is to say what its state is. */
    private val language: String,
    /** Only these keys are listened to. */
    private val offered: Set<String>,
    private val main: Handler,
    private val host: Host,
) : ServiceConnection {
    interface Host {
        fun onLinked()

        fun onValues(values: Map<String, RawValue>)

        /** Nobody is there at the moment. The link goes on trying. */
        fun onLost()

        /** The user has not allowed the launcher to use the app, or the app has forgotten it. */
        fun onRefused()

        fun onState(state: Int, text: String)

        fun onResult(call: Int, result: Int, text: String)

        /** The app sends so much that it was cut off for a while. */
        fun onFlood()
    }

    private var bound = false
    private var provider: IProvider? = null
    private var ready = false
    private var wanted: Map<String, OfferedKey> = emptyMap()
    private var slow: Set<String> = emptySet()
    private var wait = FIRST_WAIT
    private var readySince = 0L

    /** Set while the link is closed, so that what is still on its way is not listened to. */
    @Volatile
    private var listening: Listener? = null

    private val again = Runnable {
        unbind()
        bind()
    }

    fun open() {
        if (!bound) bind()
    }

    fun close() {
        main.removeCallbacks(again)
        unbind()
        wait = FIRST_WAIT
    }

    private fun bind() {
        // With the flag, the app may do what the launcher may do while it is on screen; without it Android 11 and
        // later keep the position from an app nobody sees, even if the user allowed it.
        val flags = Context.BIND_AUTO_CREATE or if (Build.VERSION.SDK_INT >= 29) Context.BIND_INCLUDE_CAPABILITIES else 0
        bound = true
        val found = try {
            context.bindService(Intent(Contract.ACTION_PROVIDE).setComponent(component).putExtra(Contract.EXTRA_LANGUAGE, language), this, flags)
        } catch (e: SecurityException) {
            Log.w(TAG, "$component cannot be reached", e)
            false
        }
        if (!found) host.onLost()
        // Whoever answers takes this back. Android starts an app that crashed again by itself, but not always.
        retry()
    }

    private fun retry() {
        main.removeCallbacks(again)
        main.postDelayed(again, wait)
        wait = minOf(wait * 2, LONGEST_WAIT)
    }

    private fun unbind() {
        ready = false
        listening = null
        provider?.let { tell { it.disconnect() } }
        provider = null
        if (bound) {
            bound = false
            // Android wants this even for a connection that never came about.
            try {
                context.unbindService(this)
            } catch (_: IllegalArgumentException) {
                // It was gone already.
            }
        }
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (!bound) return
        val p = IProvider.Stub.asInterface(service)
        provider = p
        val l = Listener()
        listening = l
        tell { p.connect(Contract.VERSION, l) }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        provider = null
        ready = false
        listening = null
        host.onLost()
        // Whoever held out for a while gets another chance soon; whoever falls over at every start does not.
        if (readySince != 0L && SystemClock.elapsedRealtime() - readySince > HELD_OUT) wait = FIRST_WAIT
        readySince = 0L
        if (bound) retry()
    }

    /** What is to be delivered from now on; [slow] ones only often enough to stay true. */
    fun want(keys: Map<String, OfferedKey>, slow: Set<String>) {
        if (keys.keys == wanted.keys && slow == this.slow) return
        wanted = keys
        this.slow = slow
        if (ready) subscribe()
    }

    private fun subscribe() {
        val p = provider ?: return
        val keys = wanted.values.toList()
        tell {
            p.subscribe(
                Array(keys.size) { keys[it].key },
                IntArray(keys.size) { i -> keys[i].let { if (it.key in slow) maxOf(it.interval, it.lifetime / 2) else it.interval } },
                IntArray(keys.size) { keys[it].lifetime },
            )
        }
    }

    /** Returns false if nobody is there. The answer comes to [Host.onResult]. */
    fun invoke(call: Int, command: OfferedCommand, number: Double, text: String?): Boolean {
        val p = provider
        if (p == null || !ready) return false
        return tell { p.invoke(call, command.key, CarSources.kindOnTheWay(command.kind), number, text) }
    }

    private fun tell(what: () -> Unit): Boolean = try {
        what()
        true
    } catch (_: RemoteException) {
        // onServiceDisconnected follows.
        false
    }

    private inner class Listener : IProviderCallback.Stub() {
        /** Something unpacked wrongly must not end the launcher, not even an array that claims to fill all memory. */
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean = try {
            super.onTransact(code, data, reply, flags)
        } catch (e: Exception) {
            nonsense(e)
        } catch (e: OutOfMemoryError) {
            nonsense(e)
        }

        private fun nonsense(e: Throwable): Boolean {
            // Counted like everything else, so that this cannot be used to fill the log either.
            if (bearable()) Log.w(TAG, "$component sent something that cannot be read: $e")
            return true
        }

        private val waiting = HashMap<String, RawValue>()
        private var delivered = 0L
        private var second = 0L
        private var calls = 0

        private fun onMain(what: () -> Unit) {
            main.post { if (listening === this) what() }
        }

        /** False if it was too much. Counted here, where it costs the launcher nothing yet. */
        private fun bearable(): Boolean {
            if (listening !== this) return false
            synchronized(waiting) {
                val now = SystemClock.elapsedRealtime() / 1000
                if (now != second) {
                    second = now
                    calls = 0
                }
                calls++
                if (calls == MOST_CALLS) onMain {
                    Log.w(TAG, "$component talks too much")
                    unbind()
                    host.onFlood()
                    wait = LONGEST_WAIT
                    retry()
                }
                return calls < MOST_CALLS
            }
        }

        override fun onConnected(version: Int) {
            if (bearable()) onMain {
                main.removeCallbacks(again)
                readySince = SystemClock.elapsedRealtime()
                ready = true
                host.onLinked()
                subscribe()
            }
        }

        override fun onRefused() {
            if (bearable()) onMain {
                main.removeCallbacks(again)
                unbind()
                host.onRefused()
            }
        }

        private val deliver = Runnable {
            val values = synchronized(waiting) {
                delivered = SystemClock.uptimeMillis()
                HashMap(waiting).also { waiting.clear() }
            }
            if (listening === this && ready && values.isNotEmpty()) host.onValues(values)
        }

        override fun onValues(keys: Array<String?>?, kinds: IntArray?, numbers: DoubleArray?, texts: Array<String?>?, measured: LongArray?) {
            if (!bearable() || keys == null || kinds == null || numbers == null || texts == null || measured == null) return
            val n = keys.size
            if (kinds.size != n || numbers.size != n || texts.size != n || measured.size != n) return
            synchronized(waiting) {
                val before = waiting.size
                // Only the latest of each key counts, however many there were.
                for (i in 0 until n) keys[i]?.let { if (it in offered) waiting[it] = RawValue(kinds[i], numbers[i], texts[i], measured[i]) }
                if (before == 0 && waiting.isNotEmpty()) main.postAtTime(deliver, maxOf(SystemClock.uptimeMillis(), delivered + GATHER_MILLIS))
            }
        }

        override fun onState(state: Int, text: String?) {
            if (bearable()) onMain { host.onState(state, CarSources.plain(text ?: "", 160)) }
        }

        override fun onResult(call: Int, result: Int, text: String?) {
            if (bearable()) onMain { host.onResult(call, result, CarSources.plain(text ?: "", 160)) }
        }
    }

    private companion object {
        const val TAG = "OpenDashboard"
        const val FIRST_WAIT = 4_000L
        const val LONGEST_WAIT = 60_000L
        const val HELD_OUT = 30_000L

        /** A value on the screen changes ten times a second at most. */
        const val GATHER_MILLIS = 60L

        /** In one second. An app that keeps to the library needs about fifty. */
        const val MOST_CALLS = 400
    }
}
