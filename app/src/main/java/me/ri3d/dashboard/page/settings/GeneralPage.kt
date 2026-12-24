package me.ri3d.dashboard.page.settings

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Music
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.page.RescuePage
import me.ri3d.dashboard.page.go
import me.ri3d.dashboard.page.live

class GeneralPage(home: HomeActivity) : SettingsPage(home, Section.GENERAL) {
    override fun Box.content() = columns(
        Column(1f) {
            head(s(R.string.home_screen))
            switch(s(R.string.use_as_home_screen), s(R.string.appears_at_every_start), 110, { home.isHome() }) { chooseHome(home) }
            more(s(R.string.main_button), " ", 110) { home.open(PlacesPage(home, Slot.GO)) }.live { sub.text = go().let { if (it.auto) s(R.string.starts_android_auto) else it.name } }
            switch(s(R.string.start_auto_by_itself), s(R.string.as_soon_as_switched_on), 110, { prefs.startAuto }) { prefs.startAuto = it }
            switch(s(R.string.continue_the_music), s(R.string.from_where_it_stopped), 110, { prefs.resumeMusic }) { prefs.resumeMusic = it }
            switch(s(R.string.show_what_is_playing), if (Build.VERSION.SDK_INT >= 19) s(R.string.android_asks_for_notifications) else s(R.string.in_the_middle_and_the_bar), 110, { prefs.showMusic && Music.allowed(home) }) { on ->
                prefs.showMusic = on
                if (on && !Music.allowed(home)) Music.ask(home)
                home.app.sources.look()
            }
        },
        Column(1f) {
            head(s(R.string.units_and_language))
            val languages = listOf("", "en", "de")
            choice(s(R.string.language), listOf("Android", "English", "Deutsch"), at = { languages.indexOf(prefs.language) }) {
                if (prefs.language == languages[it]) return@choice
                prefs.language = languages[it]
                home.app.next = ::GeneralPage
                home.recreate()
            }
            switch(s(R.string.clock_24), on = { prefs.hours24 }) { prefs.hours24 = it }
            choice(s(R.string.distance), listOf(s(R.string.km), s(R.string.miles)), at = { if (prefs.miles) 1 else 0 }) { prefs.miles = it == 1 }
            choice(s(R.string.temperature), listOf("°C", "°F"), at = { if (prefs.fahrenheit) 1 else 0 }) { prefs.fahrenheit = it == 1 }
        },
        Column(1f) {
            head(s(R.string.screen))
            switch(s(R.string.full_screen), s(R.string.hides_the_bars), 110, { prefs.fullScreen }) {
                prefs.fullScreen = it
                home.bars()
            }
            switch(s(R.string.less_movement), s(R.string.changes_at_once), 110, { prefs.calm }) { prefs.calm = it }
            more(s(R.string.android_settings), s(R.string.wifi_bluetooth_sound), 110) { home.start(Intent(Settings.ACTION_SETTINGS)) }
            switch(s(R.string.show_bluetooth), s(R.string.name_of_the_phone), 110, { prefs.showPhone }) {
                prefs.showPhone = it
                home.app.sources.look()
                if (it && Build.VERSION.SDK_INT >= 31) home.permit(android.Manifest.permission.BLUETOOTH_CONNECT) { home.app.sources.look() }
            }
            more(s(R.string.rescue_screen), s(R.string.when_nothing_else_works), 110) { home.open(RescuePage(home)) }
        },
    )
}

/** Whether the button "Home" leads here. */
fun HomeActivity.isHome(): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
}

/** Lets Android ask which home screen to use. */
@Suppress("DEPRECATION")
fun chooseHome(home: HomeActivity) {
    if (Build.VERSION.SDK_INT >= 29) {
        val roles = home.getSystemService(android.app.role.RoleManager::class.java)
        if (roles != null && !home.isHome() && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) &&
            home.ask(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME)) { home.live.changed() }
        ) return
    }
    if (Build.VERSION.SDK_INT >= 21 && home.ask(Intent(Settings.ACTION_HOME_SETTINGS)) { home.live.changed() }) return
    // Older versions ask by themselves with the next press of "Home", as soon as the old answer is forgotten. It is
    // forgotten when another home screen appears or goes.
    if (home.isHome()) {
        home.packageManager.clearPackagePreferredActivities(home.packageName)
    } else {
        val other = ComponentName(home, "me.ri3d.dashboard.OtherHome")
        home.packageManager.setComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        home.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        home.packageManager.setComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        return
    }
    home.start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private val HomeActivity.live get() = app.live
