package me.ri3d.dashboard.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import me.ri3d.dashboard.App
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.page.AllowPage

/** Everything that knows something: starts it, stops it as chosen in the settings, and looks after it every second. */
class Sources(private val app: App, private val prefs: Prefs, private val live: Live, private val apps: Apps) {
    val music = Music(app, prefs, live, apps)
    val forecast = Forecast(app, prefs, live)
    private val radio = Radio(app, prefs, live)
    private val adapter = Adapter(live)
    private val position = Position(app, live)
    private val around = Around(app, prefs, live, apps)
    private val drive = Drive(prefs.store)
    private val main = Handler(Looper.getMainLooper())
    private var runs = false

    /** Something on this radio tells about the car. */
    val radioFound get() = radio.found
    val radioAnswers get() = prefs.radioCar && radio.found
    val adapterAnswers get() = adapter.answers
    /** The radio's own window for the climate, if it has one that can be switched off. */
    val climateWindow get() = radio.window
    val canReader get() = radio.reader

    /** Whether a value comes from a source as long as the user has not said so: each from the first that knows it. */
    fun wanted(source: Source, signal: Signal): Boolean = when (source) {
        Source.RADIO -> prefs.radioFirst || live.car.said(Source.OBD)[signal] == null
        Source.OBD -> !prefs.radioFirst || live.car.said(Source.RADIO)[signal] == null
        Source.POSITION -> true
    }

    fun start() {
        if (runs) return
        runs = true
        radio.start()
        music.start()
        around.start()
        drive.begin(live.clock())
        @Suppress("DEPRECATION")
        val filter = IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> dark = SystemClock.elapsedRealtime()
                // Many radios only sleep when the ignition is off, and tell nobody when they wake up.
                Intent.ACTION_SCREEN_ON -> if (dark > 0 && SystemClock.elapsedRealtime() - dark > 60_000) switchedOn() else Unit
                else -> forecast.connected()
            }
        }, filter)
        look()
        before = SystemClock.elapsedRealtime()
        main.postDelayed(tick, 1000)
    }

    private var dark = 0L

    /** Follows the settings. */
    fun look() {
        if (!runs) return
        radio.use(prefs.radioCar)
        adapter.use(prefs.obd)
        position.use(prefs.gps)
        live.car.hasSource = prefs.radioCar || prefs.obd.isNotEmpty() || prefs.gps
        music.look()
        forecast.look()
        around.phone()
        around.look()
        live.changed()
    }

    private var before = 0L
    private var count = 0
    private var minute = 0L

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val clock = live.clock()
            radio.look()
            position.look()
            drive.tick((now - before) / 1000.0, live.car.speed, clock)
            before = now
            val trip = drive.trip
            val old = live.trip
            live.trip = trip
            var changed = trip?.runs != old?.runs || trip != null && old != null && (trip.seconds / 60 != old.seconds / 60 || (trip.km * 10).toInt() != (old.km * 10).toInt())
            if (count++ % 5 == 0) around.look()
            if (count % 30 == 0) forecast.look()
            if (clock / 60_000 != minute) {
                minute = clock / 60_000
                changed = true
            }
            // The place in the song moves on by itself.
            if (live.song?.let { it.playing && it.length > 0 } == true) changed = true
            if (changed) live.changed()
            main.postDelayed(this, 1000)
        }
    }

    /** The packages with a lasting notification. */
    fun busy(packages: Set<String>) {
        around.busy = packages
        if (runs) around.look()
    }

    private var switched = 0L

    /** The radio has started, or woken up. Several messages about it can come at once. */
    fun switchedOn() {
        val now = SystemClock.elapsedRealtime()
        if (switched > 0 && now - switched < 60_000) return
        switched = now
        if (prefs.resumeMusic) main.postDelayed(music::resume, 5000)
        if (prefs.startAuto) main.postDelayed({
            val auto = apps.of(Glyph.AUTO)
            if (auto != null && !live.autoRuns) try {
                app.startActivity(apps.intent(auto.id))
            } catch (e: RuntimeException) {
                Log.write("Start", "Android Auto could not be started", e)
            }
        }, 3000)
    }

    /** Changes something in the car, if the user allows it. The first time, a page asks. */
    fun change(home: HomeActivity, signal: Signal, value: Float, checking: Boolean = false, then: () -> Unit = {}) {
        if (!signal.changes || !value.isFinite() || !prefs.radioCar || signal !in live.car.said(Source.RADIO)) return live.changed()
        val request = CarChange(signal, value, checking)
        val refused = when {
            !prefs.on("may.${signal.kind}", true) -> R.string.switched_off_in_settings
            !radio.listens(request) -> if (signal == Signal.PLACE) R.string.only_in_park else R.string.only_while_standing
            else -> 0
        }
        if (refused != 0) {
            home.hint(refused)
            // What the finger has moved already goes back.
            return live.changed()
        }
        if (!prefs.mayChange) return home.open(AllowPage(home, signal, value) { change(home, signal, value, checking, then) })
        if (!radio.change(request)) {
            home.hint(R.string.no_answer_yet)
            return live.changed()
        }
        then()
    }

    /** Saves where the driver's seat and the mirrors stand. False if the car does not say. */
    fun keepPlace(place: Int) = radio.keep(place)
    fun placeKept(place: Int) = radio.kept(place)

    /** For a report: what the car says before anything is made of it. */
    fun carAsText() = radio.asText()
}
