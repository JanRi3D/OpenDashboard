package me.ri3d.opendashboard.ui

import android.annotation.TargetApi
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** What `system.open` and the roles of `app.launch` mean on Android. */
object SystemTargets {
    private val PAGES = setOf("menu", "settings", "themes", "appearance", "apps", "places", "units", "profiles", "weather", "car", "backup", "demo", "diagnostics")

    private val ANDROID = mapOf(
        "android" to Settings.ACTION_SETTINGS,
        "wifi" to Settings.ACTION_WIFI_SETTINGS,
        "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
        "sound" to Settings.ACTION_SOUND_SETTINGS,
        "display" to Settings.ACTION_DISPLAY_SETTINGS,
        "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
        "date" to Settings.ACTION_DATE_SETTINGS,
        "language" to Settings.ACTION_LOCALE_SETTINGS,
        "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
        "manageApps" to Settings.ACTION_APPLICATION_SETTINGS,
    )

    /** An unknown target opens the menu: whoever pressed something should get somewhere. */
    fun open(activity: Activity, target: String, page: (String) -> Unit) {
        val screen = ANDROID[target]
        if (screen == null) {
            page(if (target == "settings" || target !in PAGES) "menu" else target)
        } else if (!start(activity, Intent(screen))) {
            // Some head units ship without the single pages.
            if (!start(activity, Intent(Settings.ACTION_SETTINGS))) page("menu")
        }
    }

    /** Opens whatever app the device has for a purpose. */
    fun role(activity: Activity, role: String): Boolean {
        val intent = when (role) {
            "navigation" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)
            "music" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
            "browser" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
            "messages" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
            "calendar" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
            "phone" -> Intent(Intent.ACTION_DIAL)
            "camera" -> Intent("android.media.action.STILL_IMAGE_CAMERA")
            else -> return false
        }
        if (start(activity, intent)) return true
        // Many map apps do not announce the category but do answer to a place.
        return role == "navigation" && start(activity, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
    }

    /** Lets the user choose the home app, in whatever way this version of Android wants it. */
    fun chooseHome(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 29 && Roles.ask(activity)) return
        if (Build.VERSION.SDK_INT >= 21 && start(activity, Intent(Settings.ACTION_HOME_SETTINGS))) return
        start(activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @TargetApi(29)
    private object Roles {
        fun ask(activity: Activity): Boolean {
            val roles = activity.getSystemService(RoleManager::class.java) ?: return false
            if (!roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) return false
            @Suppress("DEPRECATION")
            activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 0)
            return true
        }
    }

    private fun start(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
}
