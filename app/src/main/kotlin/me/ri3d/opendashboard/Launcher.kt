package me.ri3d.opendashboard

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import me.ri3d.opendashboard.data.AppCatalog
import me.ri3d.opendashboard.data.HostPictures
import me.ri3d.opendashboard.data.MediaData
import me.ri3d.opendashboard.data.Profile
import me.ri3d.opendashboard.data.SystemData
import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.writeSafely
import me.ri3d.opendashboard.theme.Contrast
import me.ri3d.opendashboard.theme.LoadedTheme
import me.ri3d.opendashboard.theme.StartGuard
import me.ri3d.opendashboard.theme.ThemeStore
import org.opendashboard.engine.data.DemoData
import org.opendashboard.engine.expr.FormatSettings
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.scene.DataStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

class OpenDashboardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Nothing else may happen here: the rescue screen has to come up even if everything below fails.
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                Launcher.recordCrash(this, error)
            } catch (_: Throwable) {
            }
            before?.uncaughtException(thread, error)
        }
    }
}

/**
 * Everything that lives as long as the process: the data, the user's profile, the loaded themes. The activities
 * come and go above it.
 *
 * For the main thread. Loading themes and writing files happen on one background thread, in order.
 */
class Launcher private constructor(val context: Context) {
    /** Whoever shows a scene and wants to know that something may look different now. */
    interface Screen {
        fun onDataChanged()

        fun onPicturesArrived()

        /** Palette, options or units changed. With [rebuild] the content did too, and scenes have to be built again. */
        fun onLookChanged(rebuild: Boolean)

        /** Another theme is in use, or could not be loaded. */
        fun onThemeChanged()
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "launcher-work") }
    private val screens = ArrayList<Screen>()

    val store = DataStore()
    val formats = Formats()
    var profile = Profile()
        private set
    private val profileFile = File(context.filesDir, "profile.json")
    private val guardFile = File(context.filesDir, "start.json")

    val guard = StartGuard(
        read = { guardFile.readSafely { String(it, Charsets.UTF_8).takeIf { t -> t.trimEnd().endsWith("}") } } },
        write = { guardFile.writeSafely(it.toByteArray()) },
    )

    private val screenSide: Int = context.resources.displayMetrics.let { max(it.widthPixels, it.heightPixels) }
    val pictures = HostPictures(context, Executors.newSingleThreadExecutor { Thread(it, "icons").apply { priority = Thread.MIN_PRIORITY } }, iconSize()) {
        for (s in screens.toList()) s.onPicturesArrived()
    }
    val apps = AppCatalog(context, store, { profile }, pictures, worker) { changed() }
    val media = MediaData(context, store, pictures) { changed() }
    private val system = SystemData(context, store) { changed() }
    val themes = ThemeStore(context, pictures::find, screenSide)

    /** The theme in use, or null until it is loaded. */
    var home: LoadedTheme? = null
        private set
    var systemTheme: LoadedTheme? = null
        private set
    var homeFailure: String? = null
        private set
    var loadMillis = 0L
        private set

    init {
        profileFile.readSafely { Profile.parse(String(it, Charsets.UTF_8)) }?.let { profile = it }
        applyFormats()
    }

    /** About a tenth of the screen's height, which is what themes use for icons, and never a blurry one. */
    private fun iconSize(): Int = (context.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) } / 7).coerceIn(72, 192)

    // ---------------------------------------------------------------- screens

    /** A screen became visible. The first one starts the data sources. */
    fun attach(screen: Screen) {
        if (screens.isEmpty()) {
            system.start()
            apps.start()
            media.start()
            restartDemo()
            updateNight()
        }
        if (screen !in screens) screens.add(screen)
    }

    fun detach(screen: Screen) {
        screens.remove(screen)
        if (screens.isEmpty()) {
            system.stop()
            apps.stop()
            media.stop()
            main.removeCallbacks(demoTick)
            // Whoever left the launcher got through its start.
            main.removeCallbacks(stable)
            guard.stable()
        }
    }

    private fun changed() {
        for (i in screens.indices) screens[i].onDataChanged()
    }

    /** Goes up when scenes have to be built again, for screens that were not there to be told. */
    var contentVersion = 0
        private set

    private fun lookChanged(rebuild: Boolean) {
        if (rebuild) contentVersion++
        for (s in screens.toList()) s.onLookChanged(rebuild)
    }

    private val stable = Runnable { guard.stable() }

    /** The scene came up; if nothing happens for a while, the theme counts as good. */
    fun started() {
        main.removeCallbacks(stable)
        main.postDelayed(stable, STABLE_MILLIS)
    }

    // ---------------------------------------------------------------- themes

    private var loading = false

    /** Loads the theme in use. Falls back until one works; [Screen.onThemeChanged] tells the result. */
    fun loadHome() {
        if (loading) return
        if (!guard.starting()) {
            homeFailure = "rescue"
            for (s in screens.toList()) s.onThemeChanged()
            return
        }
        loading = true
        val file = guard.active
        val begin = SystemClock.elapsedRealtime()
        worker.execute {
            var failure: Throwable? = null
            val loaded = try {
                themes.load(file)
            } catch (e: Throwable) {
                Log.e(TAG, "The theme ${file ?: "in the app"} cannot be loaded", e)
                failure = e
                null
            }
            main.post {
                loading = false
                if (loaded == null) {
                    recordProblem(failure!!)
                    if (guard.failed()) loadHome() else {
                        homeFailure = "rescue"
                        for (s in screens.toList()) s.onThemeChanged()
                    }
                } else {
                    loadMillis = SystemClock.elapsedRealtime() - begin
                    home = loaded
                    homeFailure = null
                    applyLook()
                    for (s in screens.toList()) s.onThemeChanged()
                }
            }
        }
    }

    /** The theme in use failed while it was running. */
    fun homeFailed(error: Throwable) {
        recordProblem(error)
        home = null
        if (guard.failed()) loadHome() else {
            homeFailure = "rescue"
            for (s in screens.toList()) s.onThemeChanged()
        }
    }

    fun loadSystem(then: (LoadedTheme) -> Unit) {
        systemTheme?.let {
            then(it)
            return
        }
        worker.execute {
            val loaded = themes.system()
            main.post {
                val first = systemTheme ?: loaded.also { systemTheme = it }
                applyLook()
                then(first)
            }
        }
    }

    /** Puts a theme into use. Null is the one inside the app. */
    fun useTheme(file: String?) {
        // Installing a new version may have deleted the one that would have been next.
        guard.lastGood?.let { if (!themes.exists(it)) guard.removed(it) }
        guard.activate(file)
        loadHome()
    }

    fun work(job: () -> Unit) = worker.execute(job)

    fun onMain(job: () -> Unit) {
        main.post(job)
    }

    // ---------------------------------------------------------------- the user's choices

    val language: String
        get() = if (profile.language != "auto") profile.language else if (Locale.getDefault().language == "de") "de" else "en"

    /** Whether the night look applies now. */
    var night = true
        private set

    private fun isNight(): Boolean = when (profile.mode) {
        "day" -> false
        "night" -> true
        else -> {
            // Android 10 made the dark setting something people use; before, the clock is the better guess.
            if (Build.VERSION.SDK_INT >= 29) {
                context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            } else {
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it < 7 || it >= 19 }
            }
        }
    }

    private val nightCheck = object : Runnable {
        override fun run() = updateNight()
    }

    fun updateNight() {
        main.removeCallbacks(nightCheck)
        main.postDelayed(nightCheck, 10 * 60_000L)
        if (isNight() != night) {
            night = !night
            applyLook()
            lookChanged(false)
        }
    }

    /** Refills the colour tables from the profile. */
    private fun applyLook() {
        night = isNight()
        val h = home ?: return
        val mine = profile.forTheme(h.theme.id)
        h.tokens.select(if (night) mine.night else mine.day, night, mine.options)
        systemTheme?.let {
            it.tokens.select(null, h.tokens.dark, emptyMap())
            if (Contrast.allows { h.tokens.color(it) }) it.tokens.borrow(h.theme, h.tokens)
        }
    }

    private fun applyFormats() {
        val p = profile
        formats.settings = FormatSettings(
            p.clock24, if (p.miles) FormatSettings.MPH else FormatSettings.KMH, if (p.miles) FormatSettings.MILES else FormatSettings.KM,
            if (p.fahrenheit) FormatSettings.FAHRENHEIT else FormatSettings.CELSIUS, language,
        )
    }

    /** Changes the profile, keeps it on disk and shows the result. */
    fun change(edit: Profile.() -> Unit) {
        val before = content()
        profile.edit()
        val text = profile.toJson()
        worker.execute { profileFile.writeSafely(text.toByteArray()) }
        applyFormats()
        applyLook()
        apps.publish()
        restartDemo()
        lookChanged(content() != before)
    }

    /** What is built into a scene and cannot be exchanged while it runs. */
    private fun content(): String = language + (home?.let { profile.forTheme(it.theme.id).slots.toString() } ?: "")

    // ---------------------------------------------------------------- invented data

    private var demoStart = 0L
    private var demoRuns: String? = null

    private val demoTick = object : Runnable {
        override fun run() {
            val scenario = demoRuns ?: return
            DemoData.write(store, scenario, (SystemClock.elapsedRealtime() - demoStart) / 1000.0)
            changed()
            main.postDelayed(this, 200)
        }
    }

    private fun restartDemo() {
        main.removeCallbacks(demoTick)
        val wanted = profile.demo
        if (wanted != null) {
            if (demoRuns != wanted) demoStart = SystemClock.elapsedRealtime()
            if (demoRuns == null) media.stop()
            demoRuns = wanted
            demoTick.run()
        } else if (demoRuns != null) {
            demoRuns = null
            // Nothing invented may stay behind.
            DemoData.write(store, null, 0.0)
            media.start()
            changed()
        }
    }

    /** What has to be written on the screen while invented data is shown. */
    val badge: String? get() = if (profile.demo != null) "DEMO" else null

    // ---------------------------------------------------------------- problems

    private fun recordProblem(e: Throwable) = writeReport(context, "problem.txt", e)

    companion object {
        private const val TAG = "OpenDashboard"
        private const val STABLE_MILLIS = 10_000L

        @SuppressLint("StaticFieldLeak") // It is the application's context, which lives as long as the process.
        private var instance: Launcher? = null

        fun get(context: Context): Launcher = instance ?: Launcher(context.applicationContext).also { instance = it }

        fun recordCrash(context: Context, e: Throwable) {
            instance?.guard?.crashing()
            writeReport(context, "crash.txt", e)
        }

        private fun writeReport(context: Context, name: String, e: Throwable) {
            val text = StringWriter()
            e.printStackTrace(PrintWriter(text))
            File(context.filesDir, name).writeText("${System.currentTimeMillis()}\n${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}\n$text")
        }
    }
}
