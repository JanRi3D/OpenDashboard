package org.opendashboard.spike.headunit

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * The probe's only screen. A menu of numbered tests; each test stores its answer and the
 * report is saved again after each one, so an interrupted session still leaves a usable file.
 */
class ProbeActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private var inMenu = true
    private var status = ""

    /** Re-draws the page that is showing, for pages that display live state. Null while a test is running. */
    private var refresh: (() -> Unit)? = null

    // ---------------------------------------------------------------- life cycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(Collector.PREFS, Context.MODE_PRIVATE)
        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        setContentView(root)
        noteStart(intent, firstInProcess = !processSeen)
        processSeen = true
        try {
            startService(Intent(this, WatchService::class.java))
        } catch (t: Throwable) {
            EventLog.add(this, "could not start watch service", t.toString())
        }
        showMenu()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            prefs.edit().putInt("home.newIntents", prefs.getInt("home.newIntents", 0) + 1).apply()
            EventLog.add(this, "home key reached the probe")
        }
        refresh?.invoke()
    }

    private fun noteStart(intent: Intent?, firstInProcess: Boolean) {
        val asHome = intent?.hasCategory(Intent.CATEGORY_HOME) == true
        val elapsed = SystemClock.elapsedRealtime()
        val e = prefs.edit()
        e.putInt("starts", prefs.getInt("starts", 0) + 1)
        if (asHome) e.putInt("home.starts", prefs.getInt("home.starts", 0) + 1)
        if (firstInProcess) {
            // A smaller time-since-boot than at the previous start means the unit has booted in between.
            val last = prefs.getLong("lastStartElapsed", Long.MAX_VALUE)
            if (elapsed < last && last != Long.MAX_VALUE) {
                e.putString("home.firstStartAfterBoot", (if (asHome) "as home" else "not as home") + ", ${elapsed / 1000}s after boot")
            }
            e.putLong("lastStartElapsed", elapsed)
        }
        e.apply()
        EventLog.add(this, if (firstInProcess) "process and activity start" else "activity start", "asHome=$asHome")
    }

    override fun onResume() {
        super.onResume()
        EventLog.add(this, "resume")
        refresh?.invoke()
    }

    override fun onPause() {
        EventLog.add(this, "pause")
        super.onPause()
    }

    override fun onDestroy() {
        EventLog.add(this, "activity destroyed")
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!inMenu) showMenu()
        // In the menu, Back does nothing: when the probe is the home app there is nowhere to go back to.
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val name = KeyEvent.keyCodeToString(event.keyCode)
            val seen = prefs.getString("keys.seen", "") ?: ""
            if (!seen.split(' ').contains(name)) {
                prefs.edit().putString("keys.seen", (seen + " " + name).trim()).apply()
                EventLog.add(this, "key", name)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------------------------------------------------------------- small UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun label(text: String, size: Float = 16f, color: Int = Color.WHITE) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(dp(8), dp(6), dp(8), dp(6))
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 17f
        isAllCaps = false
        minimumHeight = dp(60)
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (v in views) addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun page(vararg views: View): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            for (v in views) addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return ScrollView(this).apply { addView(column) }
    }

    private fun show(view: View, menu: Boolean = false) {
        inMenu = menu
        refresh = null
        root.removeAllViews()
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun done(key: String) = if (prefs.contains(key)) "  ✓" else ""

    // ---------------------------------------------------------------- menu

    private fun showMenu() {
        setFullscreen(false)
        val asHome = intent?.hasCategory(Intent.CATEGORY_HOME) == true
        val head = label("OpenDashboard head unit probe 0.5-1", 20f)
        val facts = label(
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})  ·  ${Build.MANUFACTURER} ${Build.MODEL}" +
                (if (asHome) "  ·  running as HOME app" else ""),
            14f, 0xFFA0A0A0.toInt(),
        )
        val statusView = label(if (status.isEmpty()) "Work through the numbered tests. Each one saves the report." else status, 14f, 0xFF70B8FF.toInt())
        val canvasProbe = CanvasProbeView(this)
        val content = page(
            head, facts, statusView,
            row(
                button("1  Save device report" + done("storage.lastWrite")) { saveReport("Device report") },
                button("2  Screen test" + done("screen.edgesVisible")) { showScreenTest() },
            ),
            row(
                button("3  Touch test" + done("touch.max")) { showTouchTest() },
                button("4  Home role test" + (if (prefs.getBoolean("home.everEnabled", false)) "  ✓" else "")) { showHomeTest() },
            ),
            row(
                button("5  Media test" + done("media.playpause")) { showMediaTest() },
                button("6  Ignition log") { showIgnition() },
            ),
            row(
                button("Show summary") { showSummary() },
                button("Android settings") { openSettings() },
                button("Uninstall probe") { uninstall() },
            ),
        )
        (((content as ScrollView).getChildAt(0)) as LinearLayout).addView(canvasProbe, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))
        show(content, menu = true)
        refresh = { showMenu() }
    }

    private fun openSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            status = "Could not open Android settings: ${t.javaClass.simpleName}"
            showMenu()
        }
    }

    private fun uninstall() {
        // Switch the home role off first, so Android falls back to the stock launcher cleanly.
        setHomeRole(false)
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (t: Throwable) {
            status = "Could not open the uninstall dialog: ${t.javaClass.simpleName}. Use Android settings, Apps."
            showMenu()
        }
    }

    // ---------------------------------------------------------------- report

    private fun saveReport(what: String, then: (() -> Unit)? = null) {
        status = "$what: saving…"
        if (inMenu) showMenu()
        Thread {
            val summary = try {
                val json = Collector.collect(this)
                val r = Storage.writeAll(this, "headunit-report.json", json.toString(2))
                Storage.writeAll(this, "headunit-events.log", EventLog.read(this))
                val ok = r.filter { it.ok }.map { it.path }
                val text = when {
                    ok.isEmpty() -> "NOT saved anywhere"
                    ok.size == 1 -> "saved only inside the probe (no shared storage or USB stick was writable)"
                    else -> "saved in ${ok.size} places, including " + ok.last().substringBeforeLast('/') + "/"
                }
                prefs.edit().putString("storage.lastWrite", r.joinToString("; ") { (if (it.ok) "ok " else "failed ") + it.path + (it.error?.let { e -> " ($e)" } ?: "") }).apply()
                text
            } catch (t: Throwable) {
                "failed: $t"
            }
            EventLog.add(this, "report", summary)
            runOnUiThread {
                status = "$what: $summary"
                if (then != null) then() else if (inMenu) showMenu()
            }
        }.start()
    }

    private fun showSummary() {
        val out = label("Collecting…", 14f)
        show(page(button("Back to menu") { showMenu() }, out))
        Thread {
            val text = try {
                val j = Collector.collect(this)
                fun sec(name: String, vararg keys: String): String {
                    val o = j.optJSONObject(name) ?: return "$name: missing\n"
                    val sb = StringBuilder(name.uppercase() + "\n")
                    if (o.has("error")) sb.append("  error: ").append(o.optString("error")).append('\n')
                    for (k in keys) sb.append("  ").append(k).append(": ").append(if (o.has(k)) o.get(k).toString() else "—").append('\n')
                    return sb.toString()
                }
                sec("device", "manufacturer", "model", "hardware", "release", "sdk", "abi", "cores", "totalMemMb", "memoryClassMb", "largeMemoryClassMb", "cpuMaxFreqKhz") +
                    sec("graphics", "canvasHardwareAccelerated", "canvasMaxBitmapWidth", "gl") +
                    sec("screen", "appAreaWidth", "appAreaHeight", "realWidth", "realHeight", "densityDpi", "statusBarHeightResource", "visibleFrame", "testNormalSize", "testFullscreenSize", "testAllEdgesVisible") +
                    sec("touch", "featureMultitouchDistinct", "featureMultitouchJazzhand", "testMaxSimultaneousTouches", "keyCodesSeen") +
                    sec("home", "homeApps", "currentDefault", "probeHomeRoleEnabled", "timesStartedAsHome", "timesHomeKeyReachedProbe", "firstStartAfterBootWasAsHome") +
                    sec("storage", "externalStorageDirectory", "externalStorageState", "envSecondaryStorage", "candidateRoots", "lastWriteResults") +
                    sec("media", "musicActive", "musicPlayers", "broadcastActionsSeen", "testPlayPauseReacted", "testNextReacted", "testPreviousReacted") +
                    sec("connectivity", "features", "wifiState", "activeNetwork", "bluetoothAdapter", "bluetoothState", "bluetoothHeadsetProfile") +
                    sec("packages", "systemCount", "userInstalledCount")
            } catch (t: Throwable) {
                "failed: $t"
            }
            runOnUiThread { out.text = text }
        }.start()
    }

    // ---------------------------------------------------------------- 2 screen

    private fun setFullscreen(on: Boolean) {
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            var flags = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (Build.VERSION.SDK_INT >= 19) flags = flags or 0x00001000 // View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            window.decorView.systemUiVisibility = flags
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.decorView.systemUiVisibility = 0
        }
    }

    private fun showScreenTest(fullscreen: Boolean = false) {
        setFullscreen(fullscreen)
        val test = ScreenTestView(this)
        val info = label("", 18f)
        val key = if (fullscreen) "screen.fullscreen" else "screen.normal"
        test.onSize = { w, h ->
            prefs.edit().putString(key, "${w}x$h").apply()
            // Posted, because a text change during the layout pass is not laid out again on old Android.
            info.post {
                info.text = (if (fullscreen) "Step 2 of 2: full screen" else "Step 1 of 2: normal window") + "\nThe app was given $w × $h pixels."
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE0101010.toInt())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(info)
            if (!fullscreen) {
                addView(button("Next: full screen") { showScreenTest(fullscreen = true) })
            } else {
                addView(label("Before you touch anything, look at the panel itself. Is there a white line along all four edges, and a green square in all four corners?", 16f))
                addView(label("On old Android the first touch may only bring the system bars back. If nothing happens, tap again.", 14f, 0xFFA0A0A0.toInt()))
                addView(row(
                    button("Yes, all visible") { answerScreen("yes") },
                    button("No, something is cut off") { answerScreen("no") },
                ))
            }
        }
        if (fullscreen) {
            // Without immersive mode (before Android 4.4) a hidden navigation bar returns at the first touch.
            @Suppress("DEPRECATION")
            window.decorView.setOnSystemUiVisibilityChangeListener { visibility ->
                if (!inMenu && visibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0 && !prefs.contains("screen.barsReturnOnTouch")) {
                    prefs.edit().putString("screen.barsReturnOnTouch", "yes").apply()
                    EventLog.add(this, "system bars returned during the full-screen test")
                }
            }
        }
        val frame = FrameLayout(this)
        frame.addView(test, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(box, FrameLayout.LayoutParams(dp(560), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        show(frame)
    }

    private fun answerScreen(answer: String) {
        prefs.edit().putString("screen.edgesVisible", answer).apply()
        @Suppress("DEPRECATION")
        window.decorView.setOnSystemUiVisibilityChangeListener(null)
        inMenu = true
        setFullscreen(false)
        saveReport("Screen test")
    }

    // ---------------------------------------------------------------- 3 touch

    private fun showTouchTest() {
        val test = TouchTestView(this)
        val info = label("Put as many fingers on the screen as you can, all at once.\nMost seen at the same time: 0", 20f)
        test.onChange = { n -> info.text = "Put as many fingers on the screen as you can, all at once.\nMost seen at the same time: $n" }
        val frame = FrameLayout(this)
        frame.addView(test, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(info, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
        frame.addView(
            button("Done") {
                prefs.edit().putInt("touch.max", test.maxSeen).apply()
                inMenu = true
                saveReport("Touch test (${test.maxSeen} at once)")
            },
            FrameLayout.LayoutParams(dp(200), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.RIGHT),
        )
        show(frame)
    }

    // ---------------------------------------------------------------- 4 home role

    private val homeAlias get() = ComponentName(this, "$packageName.HomeAlias")

    private fun homeRoleEnabled() = packageManager.getComponentEnabledSetting(homeAlias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setHomeRole(on: Boolean) {
        try {
            packageManager.setComponentEnabledSetting(
                homeAlias,
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            if (on) prefs.edit().putBoolean("home.everEnabled", true).apply()
            EventLog.add(this, "home role " + if (on) "enabled" else "disabled")
        } catch (t: Throwable) {
            EventLog.add(this, "could not change home role", t.toString())
        }
    }

    private fun otherHomeApps(): List<Pair<String, ComponentName>> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.queryIntentActivities(intent, 0).mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (ai.packageName == packageName) return@mapNotNull null
            val system = ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
            (ai.packageName + (if (system) " (pre-installed)" else "")) to ComponentName(ai.packageName, ai.name)
        }
    }

    private fun showHomeTest() {
        val others = otherHomeApps()
        val def = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val state = buildString {
            append("Probe offers itself as home app: ").append(if (homeRoleEnabled()) "YES" else "no").append('\n')
            append("Current default home app: ").append(when (def) {
                null -> "none found"
                "android" -> "none set (Android will ask)"
                packageName -> "this probe"
                else -> def
            }).append('\n')
            append("Other home apps: ").append(if (others.isEmpty()) "NONE FOUND" else others.joinToString { it.first }).append('\n')
            append("Started as home app: ").append(prefs.getInt("home.starts", 0)).append(" times.  Home key reached the probe: ")
                .append(prefs.getInt("home.newIntents", 0)).append(" times\n")
            append("First start after the last boot: ").append(prefs.getString("home.firstStartAfterBoot", "not observed yet"))
        }
        val steps = "a) Check that another home app is listed above. If none is, do not enable.\n" +
            "b) Tap Enable, then press the unit's Home key. If Android asks, choose this probe and Always.\n" +
            "c) Press Home a few times from other apps. Come back here: the counters should rise.\n" +
            "d) Restart the unit. Does it start into this probe? Open this page again and read the last line.\n" +
            "e) When finished, tap Disable. The stock launcher takes over again."
        val views = ArrayList<View>()
        views.add(label("4  Home role test", 20f))
        views.add(label(state, 15f, 0xFF70B8FF.toInt()))
        views.add(label(steps, 15f))
        views.add(row(
            button(if (homeRoleEnabled()) "Disable home role" else "Enable home role") {
                if (!homeRoleEnabled() && others.isEmpty()) {
                    status = "Not enabled: no other home app was found to return to."
                    showMenu()
                } else {
                    setHomeRole(!homeRoleEnabled())
                    saveReport("Home role") { showHomeTest() }
                }
            },
            button("Forget my default") {
                @Suppress("DEPRECATION")
                packageManager.clearPackagePreferredActivities(packageName)
                EventLog.add(this, "cleared own default")
                showHomeTest()
            },
            button("Refresh") { showHomeTest() },
        ))
        for ((name, component) in others) {
            views.add(button("Open $name") {
                try {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (t: Throwable) {
                    status = "Could not open $name: ${t.javaClass.simpleName}"
                    showMenu()
                }
            })
        }
        views.add(button("Back to menu") { saveReport("Home role test") { showMenu() } })
        show(page(*views.toTypedArray()))
        refresh = { showHomeTest() }
    }

    // ---------------------------------------------------------------- 5 media

    private fun sendMediaKey(code: Int) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0)
        val up = KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0)
        try {
            if (Build.VERSION.SDK_INT >= 19) {
                val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.dispatchMediaKeyEvent(down)
                audio.dispatchMediaKeyEvent(up)
            } else {
                sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, down), null)
                sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, up), null)
            }
            EventLog.add(this, "sent media key", KeyEvent.keyCodeToString(code))
        } catch (t: Throwable) {
            EventLog.add(this, "could not send media key", t.toString())
        }
    }

    private fun showMediaTest() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val state = "Music playing right now: " + (if (audio.isMusicActive) "yes" else "no") + "\n" +
            "Track announcements seen so far: " + (if (WatchService.mediaActionsSeen.isEmpty()) "none" else WatchService.mediaActionsSeen.joinToString()) + "\n" +
            "Last announcement contained: " + (WatchService.lastMediaExtras ?: "—")
        val steps = "a) Start music in the unit's own player, then come back here.\n" +
            "b) Tap each Send button and watch or listen. Then answer whether the player reacted.\n" +
            "c) Skip a track in the player itself, come back, tap Refresh: was an announcement seen?"
        fun keyRow(title: String, code: Int, key: String) = row(
            button("Send $title") { sendMediaKey(code) },
            button("It reacted" + (if (prefs.getString(key, null) == "yes") "  ✓" else "")) {
                prefs.edit().putString(key, "yes").apply()
                showMediaTest()
            },
            button("Nothing happened" + (if (prefs.getString(key, null) == "no") "  ✓" else "")) {
                prefs.edit().putString(key, "no").apply()
                showMediaTest()
            },
        )
        show(page(
            label("5  Media test", 20f),
            label(state, 15f, 0xFF70B8FF.toInt()),
            label(steps, 15f),
            keyRow("Play/Pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "media.playpause"),
            keyRow("Next", KeyEvent.KEYCODE_MEDIA_NEXT, "media.next"),
            keyRow("Previous", KeyEvent.KEYCODE_MEDIA_PREVIOUS, "media.previous"),
            row(button("Refresh") { showMediaTest() }, button("Back to menu") { saveReport("Media test") { showMenu() } }),
        ))
        refresh = { showMediaTest() }
    }

    // ---------------------------------------------------------------- 6 ignition

    private fun showIgnition() {
        val steps = "a) Tap 'Ignition off now', then switch the ignition off straight away.\n" +
            "b) Wait two minutes with the ignition off.\n" +
            "c) Switch the ignition on. When the unit is up, open this probe and this page again.\n" +
            "d) Tap 'Ignition is back on', then 'Back to menu'. The log is saved with the report."
        val log = label("Newest first:\n" + EventLog.tail(this, 30).reversed().joinToString("\n"), 12f, 0xFFA0A0A0.toInt())
        show(page(
            label("6  Ignition log", 20f),
            label("Watching: " + (if (WatchService.running) "yes" else "NO, the watch service is not running"), 15f, 0xFF70B8FF.toInt()),
            label(steps, 15f),
            row(
                button("Ignition off now") {
                    EventLog.add(this, "MARK ignition going off")
                    showIgnition()
                },
                button("Ignition is back on") {
                    EventLog.add(this, "MARK ignition back on")
                    showIgnition()
                },
                button("Refresh") { showIgnition() },
            ),
            row(
                button("Clear log") {
                    EventLog.clear(this)
                    showIgnition()
                },
                button("Back to menu") { saveReport("Ignition log") { showMenu() } },
            ),
            log,
        ))
        refresh = { showIgnition() }
    }

    companion object {
        private var processSeen = false
    }
}
