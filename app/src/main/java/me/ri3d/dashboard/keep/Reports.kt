package me.ri3d.dashboard.keep

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import me.ri3d.dashboard.App
import me.ri3d.dashboard.BuildConfig
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Notices when the app stops, and writes down what somebody needs to know to help. Nothing leaves the device by itself. */
class Reports(private val app: App) {
    private val file = File(app.filesDir, "stopped.txt")
    private val main = Handler(Looper.getMainLooper())
    private val began = System.currentTimeMillis()

    /** When the app stopped for the last time, and why. */
    val last: Pair<Long, String>? get() = if (file.exists()) file.lastModified() to file.readText() else null

    /** The number of stops is written at once: nothing runs any more after this. */
    @SuppressLint("ApplySharedPref")
    fun watch() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                file.writeText("${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${thread.name}\n${error.stackTraceToString()}\n${Log.asText()}")
                // Only what happens soon after the start keeps the user from doing something about it.
                val soon = System.currentTimeMillis() - began < SOON
                app.prefs.store.edit().putInt(STOPS, if (soon) app.prefs.store.getInt(STOPS, 0) + 1 else 1).commit()
            } catch (ignored: Throwable) {
                // There is nothing left to do but to let Android handle it.
            }
            before?.uncaughtException(thread, error)
        }
    }

    /** Twice in a row, each time soon after the start. */
    fun oftenStopped(): Boolean = app.prefs.store.getInt(STOPS, 0) >= 2

    /** The home screen is there. If it stays, everything is fine again. */
    fun fine() {
        main.removeCallbacks(calm)
        main.postDelayed(calm, SOON)
    }

    private val calm = Runnable { forget() }

    fun forget() = app.prefs.store.edit().putInt(STOPS, 0).apply()

    /** For a question to the project: the device, the apps, what happened. */
    fun report(): String = buildString {
        appendLine("OpenDashboard ${BuildConfig.VERSION_NAME}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
        appendLine(screen())
        appendLine("Theme: ${app.themes.name}")
        appendLine("Car: radio ${app.prefs.radioCar}, adapter ${app.prefs.obd.isNotEmpty()}, position ${app.prefs.gps}")
        appendLine()
        appendLine("Known values")
        for (source in Source.entries) for ((signal, value) in app.live.car.said(source)) appendLine("  $source ${signal.key} = $value")
        appendLine()
        app.sources.carAsText()?.let {
            appendLine("The numbers behind them")
            appendLine(it)
        }
        appendLine("Apps")
        for (one in app.apps.all) appendLine("  ${one.label} = ${one.id}")
        appendLine()
        appendLine("What happened")
        appendLine(Log.asText())
        last?.let {
            appendLine()
            appendLine("The last stop")
            appendLine(it.second)
        }
    }

    fun screen(): String = app.resources.displayMetrics.run { "$widthPixels × $heightPixels, $densityDpi dpi" }

    /** For the Studio: what a theme has to fit to. */
    fun device(): String = JSONObject().apply {
        put("oddevice", 1)
        put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
        put("android", Build.VERSION.SDK_INT)
        put("app", BuildConfig.VERSION_NAME)
        val screen = app.resources.displayMetrics
        put("screen", JSONObject().put("width", screen.widthPixels).put("height", screen.heightPixels).put("dpi", screen.densityDpi))
        put("apps", JSONArray(app.apps.all.map { JSONObject().put("name", it.label).put("id", it.id).put("kind", it.glyph?.name ?: "") }))
        put("data", JSONArray(Signal.entries.filter { app.live.car.knows(it) }.map { it.key }))
    }.toString(2)

    /** Free and whole memory in MB. */
    fun memory(): Pair<Long, Long> {
        val info = ActivityManager.MemoryInfo()
        (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return info.availMem / MB to info.totalMem / MB
    }

    private companion object {
        const val STOPS = "stops"
        const val SOON = 25_000L
        const val MB = 1024L * 1024L
    }
}
