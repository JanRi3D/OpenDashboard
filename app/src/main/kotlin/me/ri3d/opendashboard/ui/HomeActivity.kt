package me.ri3d.opendashboard.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject

/** The home screen: the theme in use, and nothing of the launcher's own. */
class HomeActivity : SceneActivity() {
    override fun startPage(): String = loaded!!.theme.startPage

    /** Modules the user put into slots, as the nodes the engine shows there instead of the theme's content. */
    override fun overlay(): Map<String, String> {
        val theme = loaded?.theme ?: return emptyMap()
        val out = HashMap<String, String>()
        for ((slot, module) in launcher.profile.forTheme(theme.id).slots) {
            if (module.isEmpty()) {
                out[slot] = ""
            } else if (theme.component(module) != null) {
                out[slot] = JSONObject().put("type", "use").put("id", "$slot.user").put("component", module).toString()
            }
        }
        return out
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ready = launcher.home
        if (ready != null) show(ready) else launcher.loadHome()
    }

    override fun onStart() {
        super.onStart()
        // The theme may have changed while this screen was not there to be told.
        val now = launcher.home
        if (launcher.homeFailure != null || now != null && now !== loaded) onThemeChanged()
        launcher.updateNight()
    }

    override fun onStop() {
        super.onStop()
        SystemScreens.longestUpdate = view.longestUpdateMillis
    }

    /** The home button, pressed while the launcher is already in front or behind. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (loaded != null) home()
    }

    override fun onThemeChanged() {
        if (launcher.homeFailure != null) {
            startActivity(Intent(this, RescueActivity::class.java))
            return
        }
        val theme = launcher.home ?: return
        pages.clear()
        show(theme)
        launcher.started()
        if (launcher.guard.givenUp != null) {
            val text = if (launcher.language == "de") "Das Theme hat nicht funktioniert. Das vorige ist wieder da." else "The theme did not work. The one before it is back."
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        }
    }

    override fun onSceneFailure(error: Throwable) = launcher.homeFailed(error)
}
