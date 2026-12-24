package me.ri3d.dashboard.page.settings

import android.os.Build
import android.view.View
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Forecast
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.page.Facts
import me.ri3d.dashboard.page.Show
import me.ri3d.dashboard.page.live
import me.ri3d.dashboard.page.part
import me.ri3d.dashboard.page.search
import me.ri3d.dashboard.page.showIn

/** Which place the weather is shown for, and what is sent for it. */
class WeatherPage(home: HomeActivity) : SettingsPage(home, Section.WEATHER) {
    private var find = ""
    private var found: List<Forecast.Spot>? = null
    private var failed = false
    private val facts = Facts(this)

    override fun shape() = prefs.weatherLat.isEmpty()

    override fun Box.content() = columns(
        Column(1f) {
            val chosen = prefs.weatherLat.isNotEmpty()
            head(s(R.string.place))
            entry(prefs.weatherPlace.ifEmpty { s(R.string.no_place_yet) }, " ") {
                if (chosen) icon(Icon.CHECK, 34, 2.6).live { shown = live.weather != null }
            }.live {
                (findViewWithTag<View>("title") as Label).text = prefs.weatherPlace.ifEmpty { s(R.string.no_place_yet) }
                val weather = live.weather
                sub.text = if (!chosen) s(R.string.choose_one_beside) else if (!prefs.weatherShown) s(R.string.off) else if (weather == null) s(R.string.asking) else "${words.degrees(weather.degrees)}, ${s(facts.name(weather)).lowercase(words.locale)}"
            }
            more(s(R.string.where_it_shows), " ") { home.open(PlacesPage(home, Slot.UPPER)) }.live {
                sub.text = s(if (showIn(Slot.UPPER) == Show.WEATHER) R.string.in_the_middle else R.string.not_on_the_home_screen)
            }
            switch(s(R.string.show_it_on_the_home_screen), s(R.string.temperature_and_sky), on = { prefs.weatherShown }) {
                prefs.weatherShown = it
                home.app.sources.look()
            }
            if (chosen) danger(s(R.string.no_weather)) {
                choose(null)
            }
        },
        Column(1f) {
            head(s(R.string.another_place))
            search(size(w = FILL, h = 72), s(R.string.town_or_postal_code), find, fill = kit.colors.ground, icon = 30, stroke = 2.1) { ask(it) }
            box(size(h = 12))
            part(size(w = FILL), { listOf(find.trim().length < 2, found, failed) }) {
                val spots = found
                column(size(w = FILL)) {
                    when {
                        find.trim().length < 2 -> Unit
                        failed -> note(s(R.string.no_connection), 24, 32, 10, kit.colors.text)
                        spots == null -> note(s(R.string.looking), 24, 32, 10)
                        spots.isEmpty() -> note(s(R.string.no_place_with_this_name), 24, 32, 10, kit.colors.text)
                        else -> for (spot in spots) option(spot.name, spot.land, { prefs.weatherLat == spot.lat && prefs.weatherLon == spot.lon }) { choose(spot) }
                    }
                }
            }
        },
        Column(1f, true) {
            head(s(R.string.what_is_sent))
            note(s(R.string.about_weather), 23, 32, 6, kit.colors.text)
            if (Build.VERSION.SDK_INT < 21) note(s(R.string.about_no_encryption), 23, 32, 18, kit.colors.text)
            box(size(grow = 1))
            note(s(R.string.weather_credits), 20, 27, 24)
        },
    )

    private fun ask(text: String) {
        find = text
        found = null
        failed = false
        home.app.sources.forecast.find(text, words.locale.language) { asked, spots ->
            // An answer to what was typed before is no longer of use.
            if (asked != find) return@find
            found = spots
            failed = spots == null
            live.changed()
        }
        live.changed()
    }

    private fun choose(spot: Forecast.Spot?) {
        prefs.weatherPlace = spot?.name.orEmpty()
        prefs.weatherLand = spot?.land.orEmpty()
        prefs.weatherLat = spot?.lat.orEmpty()
        prefs.weatherLon = spot?.lon.orEmpty()
        live.weather = null
        if (spot != null) prefs.weatherShown = true
        home.app.sources.look()
        live.changed()
    }
}
