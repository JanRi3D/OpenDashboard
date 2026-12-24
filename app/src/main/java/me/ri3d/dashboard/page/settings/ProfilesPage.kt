package me.ri3d.dashboard.page.settings

import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.keep.Tint
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.LAST
import me.ri3d.dashboard.page.NamePage
import me.ri3d.dashboard.page.SurePage
import me.ri3d.dashboard.page.profileName
import me.ri3d.dashboard.page.standing

/** Several people, or several ways to use the car: each with a home screen of its own. */
class ProfilesPage(home: HomeActivity) : SettingsPage(home, Section.PROFILES) {
    override fun shape() = listOf(prefs.profile, prefs.profiles.map { name(it) to about(it) })

    override fun Stack.actions() {
        if (prefs.profiles.size < 8) action(s(R.string.new_profile), Icon.PLUS, true) {
            home.standing {
                home.open(NamePage(home, s(R.string.new_profile), "") { name ->
                    val number = (prefs.profiles.maxOrNull() ?: 0) + 1
                    prefs.profiles += number
                    // It begins as the design did, but keeps the units.
                    val old = prefs.ofProfile(prefs.profile)
                    prefs.putAll(old.filterKeys { it in UNITS }, "$number.")
                    prefs.put("$number.name", name.ifEmpty { s(R.string.profile_n, prefs.profiles.size) })
                    use(number)
                })
            }
        }
    }

    override fun Box.content() = columns(
        Column(744f) {
            head(s(R.string.tap_one_to_use))
            column(Place(top = 12, w = FILL), 12) {
                for (profile in prefs.profiles) row(size(w = FILL, h = 108), 24) {
                    val on = profile == prefs.profile
                    val ink = if (on) kit.colors.ground else kit.colors.text
                    plate(kit, if (on) kit.colors.text else kit.colors.ground, 22, if (on) kit.colors.text else kit.colors.edge)
                    pad(kit, 28, 0)
                    icon(Icon.PERSON, 38, 1.6, ink)
                    column(size(grow = 1)) {
                        text(name(profile), 28, Weight.SEMI, ink, 34, size(w = FILL)).shrinks()
                        text(about(profile), 21, Weight.MEDIUM, ink.fade(0.86f), 27, size(w = FILL)).shrinks()
                    }
                    isSelected = on
                    tap("${name(profile)}, ${about(profile)}") { if (!on) home.standing { use(profile) } }
                }
            }
            note(s(R.string.about_profiles), top = 22)
        },
        Column(744f) {
            head(home.profileName())
            more(s(R.string.another_name)) {
                home.open(NamePage(home, s(R.string.another_name), home.profileName()) { name -> if (name.isNotEmpty()) prefs.profileName = name })
            }
            more(s(R.string.its_apps_and_places)) { home.open(PlacesPage(home)) }
            more(s(R.string.its_look)) { home.open(LookPage(home)) }
            // The first one stays, so that there is always one.
            if (prefs.profile != prefs.profiles.first()) danger(s(R.string.remove_this_profile)) {
                val profile = prefs.profile
                home.open(SurePage(home, s(R.string.remove_this_profile_question), s(R.string.its_apps_are_deleted)) {
                    home.app.things.folderOfProfile(profile).deleteRecursively()
                    prefs.removeProfile(profile)
                    use(prefs.profile)
                })
            }
        },
    )

    private fun use(profile: Int) {
        prefs.profile = profile
        home.app.things.forgetPictures()
        home.app.themes.use()
        home.redraw()
        live.changed()
    }

    private fun name(profile: Int) = (prefs.ofProfile(profile)["name"] as String?).orEmpty().ifEmpty { s(R.string.everyday) }

    /** "All in one, amber, Android Auto" */
    private fun about(profile: Int): String {
        val values = prefs.ofProfile(profile)
        val layout = Layout.entries.find { it.name == values["layout"] } ?: Layout.ALL
        val tint = Tint.entries.find { it.name == values["tint"] } ?: Tint.AMBER
        val go = when (values["slot.go"]) {
            Glyph.MAPS.name -> R.string.maps
            Glyph.RADIO.name -> R.string.radio
            Glyph.MUSIC.name -> R.string.music
            LAST -> R.string.app_used_last
            else -> R.string.android_auto
        }
        return listOfNotNull(s(nameOf(layout)).takeIf { wide }, s(nameOf(tint)).lowercase(words.locale), s(go)).joinToString(", ").replaceFirstChar { it.uppercase(words.locale) }
    }

    private companion object {
        val UNITS = setOf("hours24", "miles", "fahrenheit")
    }
}
