package me.ri3d.dashboard.page

import android.view.Gravity
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.look.Art
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.fade
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.shown
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.solid
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text

/** What is playing, large, and the way to everything else that can play. */
class MusicPage(home: HomeActivity) : Page(home) {
    override val bar = true

    private class Way(val name: String, val open: () -> Unit, val show: (Sign) -> Unit)

    override fun shape() = listOf(live.song == null, live.song?.radio, live.song?.length == 0, ways().map { it.name })

    /** At most five players that are on this radio, then the way to all apps. */
    private fun ways(): List<Way> {
        val apps = home.app.apps
        val kinds = listOf(Glyph.RADIO, Glyph.BLUETOOTH, Glyph.MUSIC, Glyph.PODCASTS, Glyph.AUDIOBOOKS, Glyph.EQUALISER).mapNotNull { apps.of(it) }
        // The player whose song is showing needs no second way to itself.
        val others = home.app.sources.music.players.mapNotNull { apps.ofPackage(it) }
        return (kinds.filter { it.packageName != live.song?.app } + others).distinctBy { it.id }.take(5).map { app -> Way(home.nameOf(app), { home.launch(app) }) { it.show(app) } }
    }

    override fun Box.build() {
        setBackgroundColor(kit.colors.ground)
        val wide = kit.screen.form == Form.WIDE
        val edge = if (wide) 56 else 48
        head(this, s(R.string.music), at(edge, 24, h = 72))
        val down = kit.screen.moreH
        val art = if (wide) 404 + down else 250f
        val top = if (wide) 128 else 108
        put(Art(kit, 20, if (live.song?.radio == true) Icon.RADIO else Icon.NOTE), at(edge, top, art, art)).live { picture = live.song?.art }

        val right = if (wide) 600 else edge
        val left = edge + art + if (wide) 60 else 40
        column(Place(left = left, right = right, top = top)) {
            val album = text("", 27, Weight.REGULAR, kit.colors.muted, 36, size(w = FILL))
            val title = text("", if (wide) 92 else 60, Weight.SEMI, line = if (wide) 98 else 66, spacing = -.01, lines = if (wide) 2 else 1, place = Place(left = -4, top = if (wide) 10 else 4, w = FILL)).shrinks()
            val artist = text("", if (wide) 34 else 28, Weight.REGULAR, line = if (wide) 44 else 36, lines = 2, place = Place(top = if (wide) 10 else 4, w = FILL))
            live {
                val song = live.song
                album.text = song?.album.orEmpty()
                album.shown = album.text.isNotEmpty()
                title.text = song?.title ?: s(R.string.nothing_is_playing)
                artist.text = if (song == null) s(R.string.choose_a_source) else song.artist
                artist.shown = artist.text.isNotEmpty()
            }
        }
        val song = live.song
        if (song != null && song.length > 0) {
            val line = if (wide) 454 + down else top + art - 74
            val seek = put(Seek(kit) { part, done -> if (done) live.song?.let { home.app.sources.music.seek((part * it.length).toInt()) } }, Place(left = left, right = right, top = line, h = 48))
            seek.contentDescription = s(R.string.place_in_the_song)
            seek.says = { part -> words.length(((live.song?.length ?: 0) * part).toInt()) }
            seek.live {
                live.song?.let { part = it.now.toFloat() / maxOf(1, it.length) }
                knob = live.song?.seeks == true
            }
            text("", 24, Weight.REGULAR, line = 30, place = at(left, line + 48, 200)).even().live { text = live.song?.let { words.length(it.now) }.orEmpty() }
            text("", 24, Weight.REGULAR, line = 30, place = Place(right = right, top = line + 48, w = 200), side = Label.Side.END).even()
                .live { text = live.song?.let { words.length(it.length) }.orEmpty() }
        } else if (song?.radio == true && song.list.size > 1) {
            text("", 24, Weight.REGULAR, kit.colors.muted, 30, at(left, if (wide) 502 + down else top + art - 30)).live {
                text = live.song?.let { s(R.string.station_of, it.index + 1, it.list.size) }.orEmpty()
            }
        }

        val all = Way(s(R.string.all_apps), { home.open(AppsPage(home)) }) {}
        val ways = ways() + all
        if (wide) column(Place(right = 56, top = 124 + down / 2, w = 416)) {
            for ((i, way) in ways.withIndex()) box(size(w = FILL, h = 68)) {
                if (i > 0) area(kit.colors.text.fade(.14f), Place(left = 0, right = 0, top = 0, h = 1))
                row(Place(left = 0, right = 0, top = 0, bottom = 0), 20) {
                    sign(way, way === all, 48, 26)
                    text(way.name, 26, Weight.MEDIUM, place = size(grow = 1)).shrinks()
                }
                tap(way.name, way.open)
            }
        } else row(Place(left = edge, right = edge, bottom = 28, h = 112), 12) {
            for (way in ways) column(size(h = FILL, grow = 1), 6) {
                gravity = Gravity.CENTER
                sign(way, way === all, 72, 38)
                text(way.name, 21, Weight.MEDIUM, line = 27, place = size(w = FILL), side = Label.Side.CENTER).shrinks()
                tap(way.name, way.open)
            }
        }
    }

    private fun Stack.sign(way: Way, all: Boolean, tile: Int, sign: Int) = box(size(tile, tile, align = Gravity.CENTER)) {
        plate(kit, kit.colors.tile, tile / 4)
        val center = Place(align = Gravity.CENTER)
        if (all) solid(Icon.GRID, sign - 2, place = center) else put(Sign(this@MusicPage, kit, sign), center).live { way.show(this) }
    }
}
