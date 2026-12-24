package me.ri3d.dashboard

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.SparseArray
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.look.Fonts
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Kit
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Look
import me.ri3d.dashboard.look.Screen
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.page.Bar
import me.ri3d.dashboard.page.HomePage
import me.ri3d.dashboard.page.Page
import me.ri3d.dashboard.page.Part
import me.ri3d.dashboard.page.RescuePage
import me.ri3d.dashboard.page.ReversePage
import me.ri3d.dashboard.page.WelcomePage
import me.ri3d.dashboard.page.Words
import me.ri3d.dashboard.page.settings.GeneralPage
import java.util.Locale

/** The one screen of the app: a pile of pages, with the bar between the page and what lies over it. */
class HomeActivity : Activity() {
    lateinit var app: App
        private set
    lateinit var words: Words
        private set
    private lateinit var fonts: Fonts
    private lateinit var root: Root
    private var screen: Screen? = null
    private val pile = ArrayList<Page>()
    private val views = HashMap<Page, Part>()
    private val bar by lazy { Bar(this) }
    private val answers = SparseArray<(Intent?) -> Unit>()
    private val permits = SparseArray<(Boolean) -> Unit>()
    private var asked = 1
    private val refresh = {
        rear()
        refresh()
    }

    val form: Form get() = screen?.form ?: Form.WIDE

    /** The page that lies on top. */
    val top: Page get() = pile.last()

    /** The page the bar stands under. */
    val base: Page get() = pile.last { it.layer == Page.Layer.PAGE }

    /** Whether a page of this kind is open, on top or below. */
    fun holds(kind: Class<out Page>) = pile.any { kind.isInstance(it) }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(inLanguage(base, (base.applicationContext as App).prefs.language))

    override fun onCreate(state: Bundle?) {
        // Nothing of an earlier life is restored: a launcher begins at home.
        super.onCreate(null)
        app = application as App
        words = Words(this, app.prefs)
        fonts = Fonts(this)
        root = Root(this)
        setContentView(root)
        bars()
        if (Build.VERSION.SDK_INT >= 33) NewBack.listen(this)
        pile += if (app.rescue) RescuePage(this) else HomePage(this)
        if (!app.rescue && !app.prefs.welcomed) pile += WelcomePage(this)
        app.next?.let { pile += it(this) }
        app.next = null
    }

    override fun onStart() {
        super.onStart()
        app.live.listen(refresh)
        app.begin(this)
        refresh()
    }

    override fun onStop() {
        app.live.forget(refresh)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        bars()
        app.resumed(this)
        refresh()
    }

    override fun onDestroy() {
        for (page in pile) page.closed()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.hasCategory(Intent.CATEGORY_LAUNCHER)) goHome()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) bars()
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        // The headlights switch Android's dark mode on many radios, and a change of the system's language ends here too.
        if (words.locale.language != getString(R.string.language_code)) recreate() else refresh()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) views.keys.retainAll(shown().toSet())
    }

    /** Up to Android 12; see [NewBack] for the later ones. */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = back()

    // ---- The pile of pages

    fun open(page: Page) {
        // The same page twice in a row is a second tap on the same button.
        if (top.javaClass == page.javaClass && top.shape() == page.shape()) return
        pile += page
        page.opened()
        arrange(page)
    }

    /** Puts [page] in the place of the one on top. */
    fun swap(page: Page) {
        remove(pile.size - 1)
        pile += page
        page.opened()
        arrange(null)
    }

    /** Goes one page back. Home is where it ends. */
    fun back() {
        if (top.back()) return
        if (pile.size > 1) {
            remove(pile.size - 1)
            arrange(null)
        }
    }

    fun close(page: Page) {
        val at = pile.indexOf(page)
        if (at <= 0) return
        while (pile.size > at) remove(pile.size - 1)
        arrange(null)
    }

    fun goHome() {
        if (pile.size == 1) return
        while (pile.size > 1) remove(pile.size - 1)
        arrange(null)
    }

    /** Starts again from [page] alone. */
    fun begin(page: Page) {
        while (pile.isNotEmpty()) remove(pile.size - 1)
        pile += page
        page.opened()
        arrange(null)
    }

    private fun remove(at: Int) {
        val page = pile.removeAt(at)
        views.remove(page)
        page.closed()
    }

    /** From the lowest page that can be seen to the top. */
    private fun shown(): List<Page> = pile.subList(pile.indexOf(base), pile.size).toList()

    private fun arrange(opening: Page?) {
        val screen = screen ?: return
        root.removeAllViews()
        val pages = shown()
        val barHeight = if (base.bar) (Bar.height(screen) * screen.unit).toInt() else 0
        for (page in pages) {
            val view = view(page, screen)
            (view.parent as ViewGroup?)?.removeView(view)
            root.addView(view, FrameLayout.LayoutParams(MATCH, MATCH).apply {
                if (page.layer != Page.Layer.DIALOG) bottomMargin = barHeight
            })
            if (page === base && base.bar) {
                val view = view(bar, screen)
                (view.parent as ViewGroup?)?.removeView(view)
                root.addView(view, FrameLayout.LayoutParams(MATCH, barHeight, Gravity.BOTTOM))
            }
        }
        if (opening != null && !app.prefs.calm && !app.still) appear(views[opening] ?: return, opening)
    }

    private fun view(page: Page, screen: Screen): Part {
        val look = page.look()
        val old = views[page]
        val part = if (old != null && old.kit.look sameAs look) old else {
            page.view(Kit(this, fonts, page.screen(screen), look)).also { views[page] = it }
        }
        part.refresh()
        return part
    }

    private infix fun Look.sameAs(other: Look) = palette === other.palette && accent === other.accent

    /** Brings everything that can be seen up to date. */
    fun refresh() {
        val screen = screen ?: return
        val pages = shown()
        val stale = (pages + bar).any { page -> views[page]?.let { !(it.kit.look sameAs page.look()) } ?: (page !== bar || base.bar) }
        if (stale) arrange(null) else {
            for (page in pages) view(page, screen)
            if (base.bar) view(bar, screen)
        }
    }

    /** The sensors that are looked at, or null. */
    private var looks: List<Signal>? = null

    /**
     * Shows what is behind the car as long as it goes backwards, and what is in front of it when the car asks for that.
     * Whoever hides it is not shown it again before the next time.
     */
    private fun rear() {
        val car = app.live.car
        val now = if (car.reverses) Signal.SENSORS else if (car.on(Signal.PARKING)) Signal.AHEAD else null
        val wanted = now?.takeIf { car.knowsAny(it) }
        if (wanted == looks || app.rescue) return
        looks = wanted
        pile.find { it is ReversePage }?.let { close(it) }
        if (wanted != null) open(ReversePage(this, wanted === Signal.AHEAD))
    }

    /** Draws everything anew, for a change that reaches into every page: another theme, other units. */
    fun redraw() {
        views.clear()
        arrange(null)
    }

    private fun appear(view: View, page: Page) {
        view.alpha = 0f
        if (page.layer == Page.Layer.SHEET) view.translationY = root.height * 0.12f
        view.animate().alpha(1f).translationY(0f).setDuration(if (page.layer == Page.Layer.PAGE) 130 else 170)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    // ---- Short messages

    private var hint: View? = null
    private val hide = Runnable {
        hint?.let { root.removeView(it) }
        hint = null
    }

    /** Says something for three seconds, above the bar. */
    fun hint(text: String) {
        val screen = screen ?: return
        val look = top.look()
        val kit = Kit(this, fonts, screen, look)
        hide.run()
        root.removeCallbacks(hide)
        val size = if (screen.form == Form.COMPACT) 18 else 25
        val label = Label(kit).apply {
            type(size, Weight.SEMI, size * 1.3f)
            lines(2)
            color = look.palette.ground
            side = Label.Side.CENTER
            this.text = text
        }
        val frame = FrameLayout(this).apply {
            plate(kit, look.palette.text, size)
            pad(kit, size * 1.2f, size * 0.7f)
            addView(label)
            if (Build.VERSION.SDK_INT >= 19) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(frame, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = ((Bar.height(screen) + 20) * screen.unit).toInt()
            leftMargin = kit.px(56)
            rightMargin = kit.px(56)
        })
        hint = frame
        root.postDelayed(hide, 3000)
    }

    fun hint(text: Int, vararg values: Any) = hint(words.get(text, *values))

    // ---- Other apps and Android

    /** Starts something outside. Says so when nothing on this device can do it. */
    fun start(intent: Intent, options: Bundle? = null): Boolean = try {
        startActivity(intent, options)
        true
    } catch (e: ActivityNotFoundException) {
        Log.write("Start", "Nothing opens $intent", e)
        hint(R.string.nothing_opens_this)
        false
    } catch (e: SecurityException) {
        Log.write("Start", "Not allowed: $intent", e)
        hint(R.string.nothing_opens_this)
        false
    }

    /** Starts something that comes back with an answer; null when it was cancelled. */
    fun ask(intent: Intent, answer: (Intent?) -> Unit): Boolean {
        val code = asked++
        answers.put(code, answer)
        return try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, code)
            true
        } catch (e: ActivityNotFoundException) {
            answers.remove(code)
            Log.write("Start", "Nothing answers $intent", e)
            false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val answer = answers[code] ?: return
        answers.remove(code)
        answer(if (result == RESULT_OK) data ?: Intent() else null)
    }

    /** Asks Android for a permission, if it does not have it yet. */
    fun permit(vararg names: String, then: (Boolean) -> Unit) {
        val missing = if (Build.VERSION.SDK_INT < 23) emptyList() else names.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty() || Build.VERSION.SDK_INT < 23) return then(true)
        val code = asked++
        permits.put(code, then)
        requestPermissions(missing.toTypedArray(), code)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        val then = permits[code] ?: return
        permits.remove(code)
        then(results.isNotEmpty() && results.any { it == PackageManager.PERMISSION_GRANTED })
    }

    // ---- The window

    /** Hides the bars of Android, or leaves them, as chosen in the settings. */
    @Suppress("DEPRECATION")
    fun bars() {
        val full = app.prefs.fullScreen
        if (full) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        if (Build.VERSION.SDK_INT >= 21) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.run {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (full) hide(WindowInsets.Type.systemBars()) else show(WindowInsets.Type.systemBars())
            }
        } else {
            var flags = 0
            if (full) {
                flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_FULLSCREEN
                // Before 4.4 a hidden navigation bar comes back with every touch and swallows it.
                if (Build.VERSION.SDK_INT >= 19) flags = flags or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
            window.decorView.systemUiVisibility = flags
        }
    }

    private inner class Root(context: Context) : FrameLayout(context) {
        private val settings = Runnable { if (this@HomeActivity.top !is GeneralPage && !app.rescue) open(GeneralPage(this@HomeActivity)) }

        private var room = 0 to 0

        override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
            super.onSizeChanged(w, h, oldW, oldH)
            fit()
        }

        /** Android calls this often, for the keyboard too. The pages may only be built anew when their room has changed. */
        @Suppress("DEPRECATION")
        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            if (Build.VERSION.SDK_INT < 20) return insets
            if (!app.prefs.fullScreen) setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            else if (Build.VERSION.SDK_INT < 28) setPadding(0, 0, 0, 0)
            // A camera in the screen of a phone or tablet.
            else insets.displayCutout.let { setPadding(it?.safeInsetLeft ?: 0, it?.safeInsetTop ?: 0, it?.safeInsetRight ?: 0, it?.safeInsetBottom ?: 0) }
            fit()
            return insets
        }

        private fun fit() {
            val now = width - paddingLeft - paddingRight to height - paddingTop - paddingBottom
            if (now == room || now.first <= 0 || now.second <= 0) return
            room = now
            screen = Screen.of(now.first, now.second)
            views.clear()
            // Views cannot be changed while they are being laid out.
            post { arrange(null) }
        }

        /** Three fingers held for a second open the settings, whatever a theme has done to the home screen. */
        @SuppressLint("ClickableViewAccessibility")
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 3) postDelayed(settings, 1000)
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(settings)
            }
            return super.dispatchTouchEvent(event)
        }
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

        /** The texts in the language chosen in the settings, whatever Android speaks. */
        @Suppress("DEPRECATION")
        fun inLanguage(base: Context, language: String): Context {
            val config = Configuration(base.resources.configuration)
            val android = Resources.getSystem().configuration
            val locale = if (language.isEmpty()) (if (Build.VERSION.SDK_INT >= 24) android.locales[0] else android.locale) else Locale(language)
            if (Build.VERSION.SDK_INT >= 17) {
                if (language.isEmpty()) return base
                config.setLocale(locale)
                return base.createConfigurationContext(config)
            }
            config.locale = locale
            base.resources.updateConfiguration(config, base.resources.displayMetrics)
            return base
        }
    }
}

/** "Back" as Android gives it from version 13 on. The older ones do not know these types, so they stay in here. */
@TargetApi(33)
private object NewBack {
    fun listen(home: HomeActivity) = home.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { home.back() }
}
