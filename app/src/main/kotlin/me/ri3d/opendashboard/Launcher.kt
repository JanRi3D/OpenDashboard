package me.ri3d.opendashboard

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import me.ri3d.opendashboard.data.AppCatalog
import me.ri3d.opendashboard.data.Backup
import me.ri3d.opendashboard.data.CarData
import me.ri3d.opendashboard.data.CarText
import me.ri3d.opendashboard.data.HostPictures
import me.ri3d.opendashboard.data.MediaData
import me.ri3d.opendashboard.data.PictureStore
import me.ri3d.opendashboard.data.Profile
import me.ri3d.opendashboard.data.Profiles
import me.ri3d.opendashboard.data.SystemData
import me.ri3d.opendashboard.data.WeatherData
import me.ri3d.opendashboard.platform.PictureDecoder
import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.writeSafely
import me.ri3d.opendashboard.theme.Contrast
import me.ri3d.opendashboard.theme.LoadedTheme
import me.ri3d.opendashboard.theme.StartGuard
import me.ri3d.opendashboard.theme.ThemeEntry
import me.ri3d.opendashboard.theme.ThemeStore
import me.ri3d.opendashboard.ui.Shortcuts
import org.opendashboard.engine.data.DemoData
import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.FormatSettings
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.system.exitProcess

class OpenDashboardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Nothing else may happen here: the rescue screen has to come up even if everything below fails.
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val restarts = try {
                Launcher.recordCrash(this, error)
            } catch (_: Throwable) {
                false
            }
            if (restarts) {
                Log.e("OpenDashboard", "The theme ended the launcher, which starts again", error)
                Process.killProcess(Process.myPid())
                exitProcess(10)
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
    val profiles = Profiles.open(context.filesDir)
    var profile = profiles.read(profiles.active)
        private set
    private val guardFile = File(context.filesDir, "start.json")

    val guard = StartGuard(
        read = { guardFile.readSafely { String(it, Charsets.UTF_8).takeIf { t -> t.trimEnd().endsWith("}") } } },
        write = { guardFile.writeSafely(it.toByteArray()) },
        installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime,
    )

    private val screenSide: Int = context.resources.displayMetrics.let { max(it.widthPixels, it.heightPixels) }
    val pictureStore = PictureStore(File(context.filesDir, "pictures"), PictureDecoder(context, File(context.cacheDir, "pictures")), iconSize())
    val pictures = HostPictures(context, pictureStore, Executors.newSingleThreadExecutor { Thread(it, "icons").apply { priority = Thread.MIN_PRIORITY } }, iconSize()) {
        for (s in screens.toList()) s.onPicturesArrived()
    }
    val apps = AppCatalog(context, store, { profile }, pictures, worker, { car.refresh() }) { changed() }
    val media = MediaData(context, store, pictures) { changed() }
    val weather = WeatherData(context, store, { language }) { changed() }
    val car: CarData = CarData(context, store, worker, CarText(formats) { language }) { changed() }
    private val system = SystemData(context, store) { changed() }
    val themes = ThemeStore(context, pictures::find, screenSide)

    /** How the theme inside the app appears in lists. */
    val builtIn = ThemeEntry(null, BuildConfig.DEFAULT_THEME, "Minimal Black", BuildConfig.VERSION_NAME)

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
            weather.use(profile.weather)
            weather.start()
            restartDemo()
            car.start()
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
            weather.stop()
            car.stop()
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
                    if (profile.theme != loaded.theme.id) {
                        profile.theme = loaded.theme.id
                        keepProfile()
                    }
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
        keepProfile()
        profileChanged(content() != before)
    }

    private fun keepProfile() {
        val id = profiles.active
        val text = profile.toJson()
        worker.execute { profiles.write(id, text) }
    }

    private fun keepProfiles() {
        val text = profiles.indexText()
        worker.execute { profiles.writeIndex(text) }
    }

    private fun profileChanged(rebuild: Boolean) {
        applyFormats()
        applyLook()
        apps.publish()
        weather.use(profile.weather)
        restartDemo()
        lookChanged(rebuild)
    }

    // ---------------------------------------------------------------- profiles

    /** Goes over to another profile, with the theme it was last used with. */
    fun useProfile(id: String) {
        if (id == profiles.active || id !in profiles.names) return
        profiles.use(id)
        keepProfiles()
        takeProfile(profiles.read(id))
    }

    private fun takeProfile(next: Profile) {
        profile = next
        profileChanged(true)
        val wanted = next.theme
        if (wanted == null || wanted == home?.theme?.id) return
        val inUse = guard.active
        worker.execute {
            val entry = themes.list(builtIn, inUse).firstOrNull { it.id == wanted }
            // Its theme may have been deleted meanwhile; then everything stays as it is.
            main.post { if (entry != null && profile === next) useTheme(entry.file) }
        }
    }

    /** A new profile starts as a copy of the one in use, so nobody has to begin with nothing. */
    fun addProfile(name: String): String {
        val id = profiles.add(name)
        val text = profile.toJson()
        worker.execute { profiles.write(id, text) }
        keepProfiles()
        return id
    }

    fun renameProfile(id: String, name: String) {
        profiles.rename(id, name)
        keepProfiles()
    }

    fun removeProfile(id: String) {
        if (!profiles.remove(id)) return
        keepProfiles()
        tidy()
    }

    /** Lets go of pictures and shortcuts that no profile uses any more. */
    fun tidy() {
        val ids = profiles.names.keys.toList()
        worker.execute {
            val all = ids.map { profiles.read(it) }
            pictureStore.keep(all.flatMapTo(HashSet()) { it.pictures })
            Shortcuts.keep(context, all.flatMap { it.shortcuts.values })
        }
    }

    /** Everything the user set up. Call it on the worker, with [names] and [active] read on the main thread. */
    fun backup(names: Map<String, String>, active: String): Backup {
        val contents = names.mapValues { (id, name) -> name to profiles.read(id) }
        val wanted = contents.values.flatMapTo(LinkedHashSet()) { it.second.pictures }
        val pictures = LinkedHashMap<String, ByteArray>()
        for (name in wanted) pictureStore.bytes(name)?.let { pictures[name] = it }
        return Backup(System.currentTimeMillis(), BuildConfig.VERSION_NAME, contents, active, pictures, themes.installed())
    }

    /**
     * Puts a backup in the place of all profiles. Its themes are added to those on this device, after the same check
     * as any other; the number of refused ones goes to [then].
     */
    fun restore(backup: Backup, then: (Int) -> Unit) {
        val inUse = guard.active
        val metrics = context.resources.displayMetrics
        worker.execute {
            var refused = 0
            for (bytes in backup.themes) {
                val checked = themes.check(bytes, metrics.widthPixels, metrics.heightPixels)
                if (checked.theme == null) refused++ else themes.install(checked, inUse)
            }
            // Pictures are made anew, as if the user had just chosen them, and may get other names.
            val names = HashMap<String, String>()
            for ((name, bytes) in backup.pictures) pictureStore.add(bytes)?.let { names[name] = it }
            for ((_, p) in backup.profiles) {
                val profile = p.second
                for ((app, look) in profile.looks.toList()) profile.looks[app] = Profile.Look(look.label, look.icon?.let { names[it] })
                for ((id, s) in profile.shortcuts.toList()) profile.shortcuts[id] = Profile.Shortcut(s.label, s.intent, s.icon?.let { names[it] })
            }
            for ((id, p) in backup.profiles) profiles.write(id, p.second.toJson())
            main.post {
                profiles.replace(backup.profiles.mapValues { it.value.first }, backup.active)
                keepProfiles()
                tidy()
                pictures.forgetIcons()
                takeProfile(backup.profiles.getValue(backup.active).second)
                then(refused)
            }
        }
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
            if (demoRuns == null) {
                media.stop()
                weather.silent = true
                car.silent = true
            }
            demoRuns = wanted
            demoTick.run()
        } else if (demoRuns != null) {
            demoRuns = null
            // Nothing invented may stay behind.
            DemoData.write(store, null, 0.0)
            media.start()
            weather.silent = false
            weather.publish()
            car.silent = false
            changed()
        }
    }

    /** What has to be written on the screen while invented data is shown. */
    val badge: String? get() = if (profile.demo != null || car.simulated) "DEMO" else null

    /**
     * The first warning that means "stop now", for screens that do not show the car's warnings themselves. One the
     * user has put away comes back only after it was gone.
     */
    val alarm: String?
        get() {
            store.read("vehicle.warnings", cell)
            val list = if (cell.kind == Kind.LIST) cell.ref as? ItemList else null
            val now = List(list?.size ?: 0) {
                list!!.read(it, cell)
                cell.ref as? Item
            }.mapNotNull { if (it?.get("severity") == "crit") it["text"] as? String else null }
            seenAlarms.retainAll(now)
            return now.firstOrNull { it !in seenAlarms }
        }

    private val seenAlarms = HashSet<String>()

    fun hideAlarm() {
        alarm?.let { seenAlarms.add(it) }
        changed()
    }

    private val cell = Cell()

    // ---------------------------------------------------------------- problems

    private fun recordProblem(e: Throwable) = writeReport(context, "problem.txt", e)

    companion object {
        private const val TAG = "OpenDashboard"
        private const val STABLE_MILLIS = 10_000L
        private const val QUIET_MILLIS = 60_000L
        private const val CRASH = "crash.txt"

        @SuppressLint("StaticFieldLeak") // It is the application's context, which lives as long as the process.
        private var instance: Launcher? = null

        fun get(context: Context): Launcher = instance ?: Launcher(context.applicationContext).also { instance = it }

        /**
         * Returns whether to end the process without Android's message. That message waits for a tap, and until then
         * the way back to a theme that works is blocked; Android 4 also takes the home button away from an app that
         * crashed. Without the message Android starts its home app again at once.
         *
         * It must not go on for ever, or the user could not choose another home app. During a start the guard counts.
         * At any other time, a second crash within a minute is left to Android.
         */
        fun recordCrash(context: Context, e: Throwable): Boolean {
            val guard = instance?.guard
            val sinceLast = System.currentTimeMillis() - File(context.filesDir, CRASH).lastModified()
            val restarts = guard != null && (guard.underWay || sinceLast !in 0..QUIET_MILLIS) && isHome(context)
            guard?.crashing()
            writeReport(context, CRASH, e)
            return restarts
        }

        /** Whether the home button leads here. */
        fun isHome(context: Context): Boolean {
            val home = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            return home?.activityInfo?.packageName == context.packageName
        }

        private fun writeReport(context: Context, name: String, e: Throwable) {
            val text = StringWriter()
            e.printStackTrace(PrintWriter(text))
            File(context.filesDir, name).writeText("${System.currentTimeMillis()}\n${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}\n$text")
        }
    }
}
