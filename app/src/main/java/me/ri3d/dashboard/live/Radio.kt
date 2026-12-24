package me.ri3d.dashboard.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs

/**
 * The car, as the radio knows it. Every maker keeps its own secrets, so the app speaks an open language: another app
 * translates what this radio says into broadcasts, and back. See docs/car-interface.md. The radios of ADAYO need no such
 * app, [AdayoLink] knows how to talk to them.
 */
class Radio(private val context: Context, private val prefs: Prefs, private val live: Live) {
    private val main = Handler(Looper.getMainLooper())
    private val adayo = AdayoLink(context, prefs, ::hear)

    /** What was heard, whether it is used or not. */
    private val heard = HashMap<Signal, Float>()
    private var fresh = 0L

    /** Something on this radio speaks the language. */
    val found get() = heard.isNotEmpty()

    /** Check the speed on screen as well, in case it comes from another source. */
    internal fun listens(request: CarChange): Boolean {
        val still = !live.car.moves
        // A translator may know the gear as well.
        return request.allowed(still && adayo.stands, still && adayo.parked && live.car.int(Signal.GEAR) == 0)
    }

    /** Saves where the driver's seat and the mirrors stand. False if the car does not say. */
    fun keep(place: Int) = adayo.keep(place)
    fun kept(place: Int) = adayo.kept(place)

    /** The radio's own window for the climate, if it has one that can be switched off. */
    val window get() = adayo.window.takeIf { it.state != null }
    val reader get() = adayo.reader

    /** What was changed a moment ago, and has not been confirmed. */
    private class Wish(val value: Float, val at: Long)

    private val wishes = HashMap<Signal, Wish>()

    fun start() {
        listen(context, IntentFilter(SAID)) { intent -> intent.extras?.let { hear(read(it)) } }
        context.sendBroadcast(Intent(ASK))
        adayo.start()
    }

    /** Uses the car or leaves it, as chosen. */
    fun use(wanted: Boolean) {
        if (!wanted) {
            wishes.clear()
            return live.car.forget(Source.RADIO)
        }
        if (live.car.said(Source.RADIO).isEmpty()) {
            for ((signal, value) in heard) live.car.set(Source.RADIO, signal, value)
            context.sendBroadcast(Intent(ASK))
        }
    }

    @Suppress("DEPRECATION")
    private fun read(said: Bundle): Map<Signal, Float?> = try {
        said.keySet().mapNotNull { key -> Signal[key]?.let { it to number(said[key]) } }.toMap()
    } catch (e: RuntimeException) {
        // Something in it that only the other app can read.
        Log.write("Radio", "Cannot read what was said", e)
        emptyMap()
    }

    private fun hear(said: Map<Signal, Float?>) {
        var changed = heard.isEmpty()
        val now = SystemClock.elapsedRealtime()
        for ((signal, value) in said) {
            if (signal == Signal.SPEED || signal == Signal.RPM) fresh = now
            if (value == null) heard.remove(signal) else heard[signal] = value
            val wish = wishes[signal]
            if (wish != null) {
                // While several taps are on their way, the answers to the first ones would make the value jump.
                if (value != null && value != wish.value && now - wish.at < PATIENCE) continue
                wishes.remove(signal)
            }
            if (prefs.radioCar) changed = live.car.set(Source.RADIO, signal, value) || changed
        }
        if (changed) live.changed()
    }

    private fun number(value: Any?): Float? = when (value) {
        is Number -> value.toFloat()
        is Boolean -> if (value) 1f else 0f
        is String -> value.trim().replace(',', '.').toFloatOrNull()
        else -> null
    }?.takeIf { !it.isNaN() && !it.isInfinite() }

    /** Asks the car to change something. The page shows it at once, and takes it back if the car does not follow. */
    internal fun change(request: CarChange): Boolean {
        val signal = request.signal
        val value = request.value
        // A temporary disconnect must not turn a private service call into a broadcast.
        if (adayo.present) {
            if (!adayo.change(request)) return false
            // The service sets both levels in one message, including from the bottom bar.
            if (value > 0) AdayoCar.otherSeatMode(signal)?.let { other ->
                if (live.car.on(other)) expect(other, 0f)
            }
        } else context.sendBroadcast(Intent(CHANGE).putExtra(signal.key, value))
        expect(signal, value)
        live.changed()
        return true
    }

    private fun expect(signal: Signal, value: Float) {
        val car = live.car
        val wish = Wish(value, SystemClock.elapsedRealtime())
        wishes[signal] = wish
        car.set(Source.RADIO, signal, value)
        main.postDelayed({
            if (wishes[signal] !== wish) return@postDelayed
            wishes.remove(signal)
            val real = heard[signal]
            // A window may not say where it stands, a camera only does something for a moment, and a seat takes its time.
            if (real != value && real != -1f && signal.kind != Signal.Kind.CAMERAS && signal != Signal.PLACE) Log.write("Radio", "The car did not follow: ${signal.key} = $value")
            if (car.set(Source.RADIO, signal, real)) live.changed()
        }, PATIENCE)
    }

    /** For a report: what the car says before anything is made of it. Null if this app does not know the radio. */
    fun asText() = adayo.asText()

    /** A speed that nobody repeats is no speed. */
    fun look() {
        if (fresh == 0L || SystemClock.elapsedRealtime() - fresh < STALE) return
        fresh = 0
        heard.remove(Signal.SPEED)
        heard.remove(Signal.RPM)
        val speed = live.car.set(Source.RADIO, Signal.SPEED, null)
        if (live.car.set(Source.RADIO, Signal.RPM, null) || speed) live.changed()
    }

    companion object {
        const val SAID = "me.ri3d.dashboard.CAR"
        const val CHANGE = "me.ri3d.dashboard.CAR_CHANGE"
        const val ASK = "me.ri3d.dashboard.CAR_ASK"
        private const val PATIENCE = 2500L
        private const val STALE = 10_000L

        /** Hears broadcasts of other apps. Since Android 13 this has to be said. */
        fun listen(context: Context, filter: IntentFilter, hear: (Intent) -> Unit) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = try {
                    hear(intent)
                } catch (e: RuntimeException) {
                    Log.write("Radio", "Cannot use ${intent.action}", e)
                }
            }
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") context.registerReceiver(receiver, filter)
        }
    }
}
