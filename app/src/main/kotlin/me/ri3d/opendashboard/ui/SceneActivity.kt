package me.ri3d.opendashboard.ui

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import me.ri3d.opendashboard.Launcher
import me.ri3d.opendashboard.render.SceneView
import me.ri3d.opendashboard.theme.LoadedTheme
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.scene.Action
import org.opendashboard.engine.scene.Scene

/** Shows the pages of one theme and carries out what its controls ask for. */
abstract class SceneActivity : Activity(), SceneView.Host, Launcher.Screen {
    protected lateinit var launcher: Launcher
    protected lateinit var view: SceneView

    protected var loaded: LoadedTheme? = null
        private set

    /** The pages gone through; the last one is on screen. */
    protected val pages = ArrayList<String>()

    private val scenes = HashMap<String, Scene>()
    private var width = 0
    private var height = 0

    /** [Launcher.contentVersion] the scenes were built with. */
    private var contentVersion = 0

    /** The user's content for the slots of this theme. */
    protected open fun overlay(): Map<String, String> = emptyMap()

    protected abstract fun startPage(): String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launcher = Launcher.get(this)
        contentVersion = launcher.contentVersion
        view = SceneView(this, this)
        val frame = FrameLayout(this)
        frame.setBackgroundColor(Color.BLACK)
        frame.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        if (Build.VERSION.SDK_INT >= 30) Insets.follow(frame)
        if (Build.VERSION.SDK_INT >= 33) BackGesture.follow(this)
    }

    override fun onStart() {
        super.onStart()
        launcher.attach(this)
        if (loaded != null) onLookChanged(contentVersion != launcher.contentVersion)
    }

    override fun onResume() {
        super.onResume()
        applyFullscreen()
        view.badge = launcher.badge
        launcher.store.setText("nav.page", pages.lastOrNull() ?: "")
        launcher.store.setBoolean("nav.canGoBack", pages.size > 1)
        watchProgress()
        view.requestFrame()
    }

    override fun onPause() {
        super.onPause()
        view.closeInput(null)
    }

    override fun onStop() {
        super.onStop()
        launcher.detach(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen()
    }

    private fun applyFullscreen() {
        val on = launcher.profile.fullscreen
        if (Build.VERSION.SDK_INT >= 30) {
            Insets.fullscreen(this, on)
        } else {
            legacyFullscreen(on)
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyFullscreen(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN) else window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.decorView.systemUiVisibility = if (on && Build.VERSION.SDK_INT >= 19) {
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        } else {
            0
        }
    }

    /** In a class of its own: these types do not exist on older Android. */
    @TargetApi(30)
    private object Insets {
        fun fullscreen(activity: Activity, on: Boolean) {
            val bars = activity.window.insetsController ?: return
            bars.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) bars.hide(WindowInsets.Type.systemBars()) else bars.show(WindowInsets.Type.systemBars())
        }

        /** Keeps the scene clear of bars and cut-outs; new Android lets windows reach below both. */
        fun follow(frame: View) {
            frame.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
    }

    // ---------------------------------------------------------------- scenes

    protected fun show(theme: LoadedTheme) {
        if (loaded !== theme) {
            loaded = theme
            scenes.clear()
            pages.retainAll { theme.theme.page(it) != null }
        }
        if (pages.isEmpty()) pages.add(startPage())
        present(null)
    }

    /** Puts the last page on screen. [backwards] plays the page's entry; null shows it at once. */
    private fun present(backwards: Boolean?) {
        val theme = loaded ?: return
        val page = pages.last()
        launcher.store.setText("nav.page", page)
        launcher.store.setBoolean("nav.canGoBack", pages.size > 1)
        if (width == 0 || height == 0) return
        val scene = try {
            scenes[page] ?: build(theme, page)?.also { scenes[page] = it }
        } catch (e: RuntimeException) {
            onSceneFailure(e)
            return
        }
        if (scene == null) {
            onSceneFailure(IllegalStateException("The page '$page' cannot be shown"))
            return
        }
        scene.reduceMotion = launcher.profile.reduceMotion
        if (backwards != null) scene.enterPage(backwards)
        view.show(scene, theme.painter)
        watchProgress()
    }

    private fun build(theme: LoadedTheme, page: String): Scene? {
        val match = theme.theme.matchScreen(width.toDouble(), height.toDouble()) ?: return null
        val d = Diagnostics(20)
        val scene = Scene.build(theme.theme, page, match, launcher.store, theme.state, theme.tokens, launcher.formats, d, overlay())
        for (item in d.items) Log.w("OpenDashboard", item.toString())
        return scene
    }

    private fun watchProgress() {
        val keys = view.shownScene?.usedKeys ?: return
        launcher.media.showsProgress = keys.any { it == "media.progress" || it == "media.position" }
    }

    protected fun open(page: String) {
        if (loaded?.theme?.page(page) == null || pages.last() == page) return
        view.closeInput(null)
        // Coming back to a page that is already in the history means going back to it.
        val at = pages.indexOf(page)
        if (at >= 0) while (pages.size > at + 1) pages.removeAt(pages.size - 1) else pages.add(page)
        present(at >= 0)
    }

    /** Returns false on the first page. */
    protected fun back(): Boolean {
        if (pages.size <= 1) return false
        view.closeInput(null)
        pages.removeAt(pages.size - 1)
        present(true)
        return true
    }

    protected fun home() {
        if (pages.size <= 1 && pages.lastOrNull() == startPage()) return
        pages.clear()
        pages.add(startPage())
        present(true)
    }

    override fun onSceneOutdated(width: Int, height: Int) {
        this.width = width
        this.height = height
        scenes.clear()
        if (loaded != null) present(null)
    }

    override fun onDataChanged() = view.requestFrame()

    override fun onPicturesArrived() = view.redraw()

    override fun onLookChanged(rebuild: Boolean) {
        view.badge = launcher.badge
        applyFullscreen()
        if (rebuild) {
            contentVersion = launcher.contentVersion
            scenes.clear()
            if (loaded != null) present(null)
        } else {
            for (s in scenes.values) {
                s.reduceMotion = launcher.profile.reduceMotion
                s.invalidate()
            }
            view.requestFrame()
        }
    }

    override fun onReservedGesture() = openSystem("menu")

    private fun goBack() {
        if (!back()) leave()
    }

    /** Up to Android 12; later versions call [BackGesture]. */
    @Deprecated("Deprecated in Java")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = goBack()

    /** In a class of its own: these types do not exist on older Android. */
    @TargetApi(33)
    private object BackGesture {
        fun follow(activity: SceneActivity) {
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { activity.goBack() }
        }
    }

    /** Back on the first page. */
    protected open fun leave() = Unit

    // ---------------------------------------------------------------- actions

    protected fun notice(en: String, de: String) {
        Toast.makeText(this, if (launcher.language == "de") de else en, Toast.LENGTH_SHORT).show()
    }

    protected fun openSystem(page: String, argument: String? = null) {
        startActivity(Intent(this, SystemActivity::class.java).putExtra(SystemActivity.PAGE, page).putExtra(SystemActivity.ARGUMENT, argument))
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    protected fun start(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override fun perform(action: Action) {
        when (action.name) {
            "nav.open" -> action.text("page")?.let { open(it) }
            "nav.back" -> if (!back()) leave()
            "nav.home" -> home()
            "app.launch" -> launch(action)
            "apps.openDrawer" -> openSystem("apps")
            "media.playPause" -> launcher.media.playPause()
            "media.next" -> launcher.media.next()
            "media.previous" -> launcher.media.previous()
            "media.seek" -> launcher.media.seek(action.number("position"), action.number("by"))
            "theme.setOption" -> {
                val option = action.text("option") ?: return
                val choice = action.text("choice") ?: return
                launcher.home?.let { h -> launcher.change { forTheme(h.theme.id).options[option] = choice } }
            }

            "theme.switch" -> switch(action)
            "system.open" -> SystemTargets.open(this, action.text("target") ?: "menu") { openSystem(it) }
            "edit.open" -> if (action.has("app")) openSystem("picker", action.text("app")) else openSystem("module", action.text("slot"))
            "input.edit" -> view.edit(action.text("state") ?: return, action.text("node") ?: "")
            "command" -> command(action.text("key") ?: return, action.text("value"))
        }
    }

    private fun launch(action: Action) {
        val place = action.text("slot")
        if (place != null) {
            val name = launcher.profile.places[place]
            val app = name?.let { launcher.apps.find(it) }
            // An empty place, or one whose app is gone, offers to choose one.
            if (app == null) openSystem("picker", place) else if (!launcher.apps.open(app)) notice("This app cannot be opened", "Diese App lässt sich nicht öffnen")
            return
        }
        val role = action.text("role")
        if (role != null) {
            if (!SystemTargets.role(this, role)) notice("No app for this was found", "Dafür wurde keine App gefunden")
            return
        }
        val app = action.text("package")?.let { launcher.apps.find(it) }
        if (app == null || !launcher.apps.open(app)) notice("This app is not installed", "Diese App ist nicht installiert")
    }

    private fun switch(action: Action) {
        val h = launcher.home ?: return
        action.text("palette")?.let { palette ->
            if (h.theme.palettes.any { it.id == palette }) {
                launcher.change { forTheme(h.theme.id).let { if (launcher.night) it.night = palette else it.day = palette } }
            }
        }
        action.text("mode")?.let { mode ->
            when (mode) {
                "day", "night", "auto" -> launcher.change { this.mode = mode }
                "toggle" -> launcher.change { this.mode = if (launcher.night) "day" else "night" }
            }
        }
        action.text("theme")?.let { wanted ->
            val inUse = launcher.guard.active
            launcher.work {
                val entry = launcher.themes.list(SystemScreens.builtInEntry(launcher), inUse).lastOrNull { it.id == wanted }
                launcher.onMain {
                    if (entry == null) notice("This theme is not installed", "Dieses Theme ist nicht installiert") else launcher.useTheme(entry.file)
                }
            }
        }
    }

    /** A command for the car. There is no provider for one before Phase 6, and pretending would be worse. */
    protected open fun command(key: String, value: String?) = notice("Not available on this device", "Auf diesem Gerät nicht verfügbar")
}
