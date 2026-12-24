package me.ri3d.dashboard

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.keep.Reports
import me.ri3d.dashboard.keep.Themes
import me.ri3d.dashboard.keep.Things
import me.ri3d.dashboard.live.Apps
import me.ri3d.dashboard.live.Car
import me.ri3d.dashboard.live.Live
import me.ri3d.dashboard.live.Source
import me.ri3d.dashboard.live.Sources
import me.ri3d.dashboard.look.Hour
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.page.Page
import me.ri3d.dashboard.page.settings.checked

/** Holds what outlives a page: the settings, what is known at the moment, and the sources it comes from. */
open class App : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var live: Live
        private set
    lateinit var apps: Apps
        private set
    lateinit var themes: Themes
        private set
    lateinit var things: Things
        private set
    lateinit var sources: Sources
        private set
    lateinit var reports: Reports
        private set

    /** Something stopped the app twice in a row. It then begins with a page that needs next to nothing. */
    var rescue = false

    /** The page to begin with when the screen starts anew for another language. */
    var next: ((HomeActivity) -> Page)? = null

    /** The tests bring their own values; nothing is started, nothing moves. */
    var still = false
    private var began = false

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        reports = Reports(this).apply { watch() }
        rescue = reports.oftenStopped()
        val car = Car(
            allowed = { source, signal ->
                // What the user has seen fail is not offered any more.
                prefs.on("from.$source.${signal.key}", sources.wanted(source, signal)) && (source != Source.RADIO || prefs.checked(signal) != false)
            },
            first = { if (prefs.radioFirst) Source.RADIO else Source.OBD },
        )
        live = Live(car)
        apps = Apps(this, live)
        themes = Themes(this, prefs)
        things = Things(this, prefs)
        sources = Sources(this, prefs, live, apps)
        prefs.changed = {
            car.sort()
            minute = -1
        }
        if (!rescue) themes.use()
    }

    /** Starts the sources when the home screen appears for the first time. */
    fun begin(home: HomeActivity) {
        if (began || still) return
        began = true
        Log.write("App", "Started, version ${BuildConfig.VERSION_NAME}")
        apps.start()
        if (!rescue) sources.start()
    }

    fun resumed(home: HomeActivity) {
        if (still || rescue) return
        reports.fine()
        sources.look()
    }

    private var look: Look? = null
    private var minute = -1L
    private var hour = Hour.NIGHT

    /** The colours of this moment. */
    fun look(): Look {
        val old = look
        val palette = themes.palette(hour())
        val accent = themes.accent(prefs.tint)
        if (old != null && old.palette === palette && old.accent === accent) return old
        return Look(palette, accent).also { look = it }
    }

    fun hour(): Hour {
        Hour.entries.find { it.name.equals(prefs.hour, ignoreCase = true) }?.let { return it }
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        if (dark) return Hour.NIGHT
        // The sun does not hurry, and every page asks.
        val clock = live.clock()
        if (clock / 60_000 != minute) {
            minute = clock / 60_000
            hour = Looks.hour(clock, prefs.weatherLat.toDoubleOrNull(), prefs.weatherLon.toDoubleOrNull())
        }
        return hour
    }

    companion object {
        /** When the radio was switched on, as far as this app knows. */
        val since = SystemClock.elapsedRealtime()
    }
}

/** The radio has started or woken up. The system shows the home screen by itself; this starts Android Auto. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        Log.write("Start", "Woken by ${intent.action}")
        if (!app.rescue && app.prefs.welcomed) app.sources.switchedOn()
    }
}
