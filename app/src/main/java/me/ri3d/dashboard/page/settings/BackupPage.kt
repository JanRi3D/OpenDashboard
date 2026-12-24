package me.ri3d.dashboard.page.settings

import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Backup
import me.ri3d.dashboard.keep.Files
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Form
import me.ri3d.dashboard.look.Grid
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.at
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.icon
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.RestorePage
import me.ri3d.dashboard.page.part
import me.ri3d.dashboard.page.standing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything in one file, out and in again. */
class BackupPage(home: HomeActivity) : SettingsPage(home, Section.BACKUP) {
    private class Found(val file: Files.Found, val backup: Backup)

    private var found: List<Found> = emptyList()

    override fun opened() {
        if (!Files.mayRead(home)) return
        Files.find(home, listOf("odbackup")) { files ->
            found = files.take(6).mapNotNull { file ->
                try {
                    Found(file, Backup.read(file.text()))
                } catch (e: Exception) {
                    Log.write("Backup", "Left ${file.name} out", e)
                    null
                }
            }
            live.changed()
        }
    }

    override fun Box.content() = columns(
        Column(928f) {
            head(s(R.string.everything_in_one_file))
            grid(if (home.form == Form.SQUARE) 1 else 2, 16, 16) {
                card(Icon.DOWNLOAD, R.string.save_a_backup, R.string.on_this_device_or_usb, true) {
                    val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(live.clock()))
                    Files.save(home, "OpenDashboard-$day${Backup.END}", "application/octet-stream", ::opened) { Backup.write(home.app) }
                }
                card(Icon.UPLOAD, R.string.restore_a_backup, R.string.shows_what_is_in_it, false, ::choose)
            }
            note(s(R.string.about_backups), 23, 32, 24, kit.colors.text)
        },
        Column(560f) {
            head(s(R.string.found_here))
            part(size(w = FILL), { found }) {
                column(size(w = FILL)) {
                    for (one in found) more(
                        "${words.day(one.backup.at)}, ${words.time(one.backup.at)}",
                        listOf(
                            s(if (one.file.usb) R.string.usb_stick else R.string.this_device),
                            words.count(R.plurals.profiles, one.backup.profiles.size), if (one.backup.themes.isEmpty()) "" else words.count(R.plurals.themes, one.backup.themes.size),
                        ).filter { it.isNotEmpty() }.joinToString(", "),
                    ) { home.standing { home.open(RestorePage(home, one.backup, one.file.usb)) } }
                }
            }
            more(s(R.string.look_in_another_folder), s(R.string.a_file_that_ends_in)) { choose() }
        },
    )

    private fun choose() = home.standing { open(home) }

    private fun Grid.card(icon: String, title: Int, sub: Int, main: Boolean, tap: () -> Unit) = box(size(h = if (home.form == Form.SQUARE) 176 else 270)) {
        val ink = if (main) kit.colors.ground else kit.colors.text
        plate(kit, if (main) kit.colors.text else kit.colors.ground, 22, if (main) kit.colors.text else kit.colors.edge)
        icon(icon, 48, 1.6, ink, at(34, if (home.form == Form.SQUARE) 20 else 30))
        column(Place(left = 34, right = 24, bottom = if (home.form == Form.SQUARE) 18 else 30)) {
            text(s(title), 32, Weight.SEMI, ink, 40, size(w = FILL)).shrinks()
            text(s(sub), 23, Weight.MEDIUM, ink, 30, size(w = FILL)).shrinks()
        }
        tap("${s(title)}, ${s(sub)}", tap)
    }

    companion object {
        /** Lets the user choose a backup and shows what is in it. */
        fun open(home: HomeActivity) = Files.open(home, listOf("*/*"), listOf("odbackup")) { file ->
            try {
                home.open(RestorePage(home, Backup.read(file.text()), file.usb))
            } catch (e: Exception) {
                Log.write("Backup", "Cannot use ${file.name}", e)
                home.hint(R.string.not_a_backup)
            }
        }
    }
}
