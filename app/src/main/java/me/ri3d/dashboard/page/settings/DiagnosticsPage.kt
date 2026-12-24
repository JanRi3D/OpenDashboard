package me.ri3d.dashboard.page.settings

import android.os.Build
import me.ri3d.dashboard.BuildConfig
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Files
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Shop
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.RescuePage
import me.ri3d.dashboard.page.live
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What somebody needs to know to help. */
class DiagnosticsPage(home: HomeActivity) : SettingsPage(home, Section.DIAGNOSTICS) {
    override fun Box.content() = columns(
        Column(744f) {
            head(s(R.string.this_device_title))
            val app = home.app
            line(R.string.device) { "${Build.MODEL}, Android ${Build.VERSION.RELEASE}" }
            line(R.string.screen) { app.reports.screen() }
            line(R.string.app_name) { BuildConfig.VERSION_NAME }
            line(R.string.theme) { s(if (app.themes.failed) R.string.theme_failed else R.string.theme_works, app.themes.name) }
            line(R.string.last_crash) { app.reports.last?.let { "${words.day(it.first)}, ${words.time(it.first)}" } ?: s(R.string.none) }
            line(R.string.free_memory) { app.reports.memory().let { (free, all) -> s(R.string.free_of, free.toInt(), if (all < 1000) "$all MB" else "${words.short(all / 1024f)} GB") } }
            line(R.string.car_data) {
                listOfNotNull(
                    s(R.string.through_the_radio_short).takeIf { prefs.radioCar }, s(R.string.obd_adapter).takeIf { prefs.obd.isNotEmpty() }, s(R.string.position).takeIf { prefs.gps },
                ).joinToString(", ").ifEmpty { s(R.string.not_connected) }
            }
            line(R.string.weather) {
                val weather = live.weather
                if (prefs.weatherLat.isEmpty()) s(R.string.off) else if (weather == null) s(R.string.no_answer_yet)
                else ((live.clock() - weather.at) / 60_000).toInt().let { if (it < 2) s(R.string.updated_just_now) else s(R.string.updated_minutes_ago, it) }
            }
        },
        Column(744f) {
            head(s(R.string.files))
            save(s(R.string.save_a_description), s(R.string.for_the_studio), "device", ".json") { home.app.reports.device() }
            save(s(R.string.save_a_report), s(R.string.contains_names), "report", ".txt") { home.app.reports.report() }
            head(s(R.string.if_something_is_wrong))
            more(s(R.string.rescue_screen), s(R.string.works_without_a_theme)) { home.open(RescuePage(home)) }
            note(s(R.string.three_fingers))
        },
    )

    private fun Stack.save(title: String, sub: String, name: String, end: String, content: () -> String) = entry(title, sub, tap = { saveReport(home, name, end, content) }) {
        icon(Icon.DOWNLOAD, 30, 2.2, kit.colors.muted)
    }

    private fun Stack.line(name: Int, value: () -> String) = box(size(w = FILL, h = 62)) {
        area(Shop.DIVIDER, Place(left = 0, right = 0, top = 0, h = 1))
        row(Place(left = 0, right = 0, top = 1, bottom = 0)) {
            text(s(name), 24, Weight.MEDIUM, kit.colors.muted, place = size(grow = 0.4f)).shrinks()
            text("", 25, Weight.SEMI, line = 28, place = size(grow = 0.6f), lines = 2).shrinks().live { text = value() }
        }
    }
}

fun saveReport(home: HomeActivity, name: String, end: String, content: () -> String) {
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(home.app.live.clock()))
    Files.save(home, "OpenDashboard-$name-$day$end", if (end == ".json") "application/json" else "text/plain", content = content)
}
