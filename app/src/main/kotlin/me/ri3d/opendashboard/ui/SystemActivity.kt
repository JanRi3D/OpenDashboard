package me.ri3d.opendashboard.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import me.ri3d.opendashboard.Launcher
import me.ri3d.opendashboard.platform.Exchange
import me.ri3d.opendashboard.platform.readUpTo
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.pack.ThemePackage
import org.opendashboard.engine.scene.Action
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.File
import java.io.InputStream

/**
 * The launcher's own pages: menu, themes, appearance, places, apps, diagnostics. Their structure is fixed; they
 * take their colours from the theme in use (ADR 0007).
 */
open class SystemActivity : SceneActivity() {
    private lateinit var screens: SystemScreens
    private var first = "menu"

    /** What is to be written once the user has chosen where. */
    private var pending: ByteArray? = null

    override fun startPage(): String = first

    /** Which page is wanted, and what for. */
    protected open fun request(): Pair<String, String?> = (intent.getStringExtra(PAGE) ?: "menu") to intent.getStringExtra(ARGUMENT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screens = SystemScreens(launcher)
        val (page, argument) = request()
        first = page
        if (first == "picker" || first == "module") screens.target = argument
        if (first == "import") import(argument)
        screens.refresh()
        launcher.loadSystem {
            if (!isFinishing) show(it)
        }
        // Opened by another app while the home screen never ran: the theme is needed for its colours and lists.
        if (launcher.home == null) launcher.loadHome()
    }

    override fun onResume() {
        super.onResume()
        // Something may have been granted or installed meanwhile.
        screens.refresh()
        screens.refreshThemes()
        launcher.media.start()
    }

    override fun onLookChanged(rebuild: Boolean) {
        screens.refresh()
        super.onLookChanged(rebuild)
    }

    override fun onThemeChanged() {
        if (launcher.homeFailure != null) {
            startActivity(Intent(this, RescueActivity::class.java))
            finish()
            return
        }
        screens.refresh()
        screens.refreshThemes()
        view.requestFrame()
    }

    override fun onSceneFailure(error: Throwable) {
        // The launcher's own pages do not work on this device: what is left is the one without the engine.
        startActivity(Intent(this, RescueActivity::class.java))
        finish()
    }

    override fun leave() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun done() {
        if (!back()) leave()
    }

    override fun perform(action: Action) {
        // "Home" in these pages means the way out.
        if (action.name == "nav.home") leave() else super.perform(action)
    }

    override fun command(key: String, value: String?) {
        val v = value ?: ""
        when (key) {
            "launcher.open" -> open(v)
            "launcher.toggle" -> launcher.change {
                when (v) {
                    "clock24" -> clock24 = !clock24
                    "miles" -> miles = !miles
                    "fahrenheit" -> fahrenheit = !fahrenheit
                    "reduceMotion" -> reduceMotion = !reduceMotion
                    "fullscreen" -> fullscreen = !fullscreen
                }
            }

            "launcher.mode" -> launcher.change { mode = v }
            "launcher.language" -> launcher.change { language = v }
            "launcher.demo" -> launcher.change { demo = v.takeIf { it != "off" } }
            "launcher.palette.day" -> forTheme { it.day = v.ifEmpty { null } }
            "launcher.palette.night" -> forTheme { it.night = v.ifEmpty { null } }
            "launcher.option" -> forTheme { it.options[v.substringBefore('/')] = v.substringAfter('/') }
            "launcher.resetTheme" -> launcher.home?.let { h ->
                launcher.change { forget(h.theme.id) }
                notice("Everything is as designed again", "Alles ist wieder wie entworfen")
            }

            "launcher.place.edit" -> {
                screens.target = v
                screens.refresh()
                open("picker")
            }

            "launcher.place.set" -> {
                val place = screens.target ?: return
                launcher.change { places[place] = v }
                done()
            }

            "launcher.place.clear" -> {
                val place = screens.target ?: return
                launcher.apps.emptied(place)
                launcher.change { places.remove(place) }
                done()
            }

            "launcher.slot.edit" -> {
                screens.target = v
                screens.refresh()
                open("module")
            }

            "launcher.slot.set" -> {
                val slot = screens.target ?: return
                forTheme { if (v == "*") it.slots.remove(slot) else it.slots[slot] = v }
                done()
            }

            "launcher.app.open" -> launcher.apps.find(v)?.let {
                if (!launcher.apps.open(it)) notice("This app cannot be opened", "Diese App lässt sich nicht öffnen")
            }

            "launcher.app.menu" -> {
                screens.app = launcher.apps.find(v) ?: return
                screens.refresh()
                open("app")
            }

            "launcher.app.favorite" -> screens.app?.let { a ->
                launcher.change { if (!favorites.remove(a.packageName)) favorites.add(a.packageName) }
            }

            "launcher.app.info" -> screens.app?.let { start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${it.packageName}"))) }
            "launcher.app.uninstall" -> screens.app?.let {
                @Suppress("DEPRECATION")
                start(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:${it.packageName}")))
                done()
            }

            "launcher.theme.use" -> {
                launcher.useTheme(v.ifEmpty { null })
                leave()
            }

            "launcher.theme.menu" -> {
                launcher.store.setText("launcher.chosen", v)
                open("theme")
            }

            "launcher.theme.export" -> export(v.ifEmpty { null })
            "launcher.theme.delete" -> delete(v)
            "launcher.givenUp.seen" -> {
                launcher.guard.seenGivenUp()
                screens.refreshThemes()
            }

            "launcher.import" -> if (Exchange.hasDialog(this)) Exchange.pick(this) else listFiles()
            "launcher.import.file" -> import(v)
            "launcher.import.accept" -> accept()
            "launcher.import.takeApps" -> {
                screens.takeApps = !screens.takeApps
                screens.refresh()
            }

            "launcher.export.snapshot" -> save("device.oddevice", screens.snapshot().toByteArray())
            "launcher.export.report" -> save("opendashboard-report.txt", screens.report().toByteArray())
            "launcher.home.choose" -> SystemTargets.chooseHome(this)
            "launcher.access.media" -> if (!start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))) {
                notice("This device does not offer this setting", "Dieses Gerät bietet diese Einstellung nicht an")
            }

            "launcher.access.bluetooth" -> if (Build.VERSION.SDK_INT >= 31) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 0)
            "launcher.rescue" -> start(Intent(this, RescueActivity::class.java))
            "launcher.close" -> leave()
        }
    }

    private fun forTheme(edit: (me.ri3d.opendashboard.data.Profile.ForTheme) -> Unit) {
        val h = launcher.home ?: return
        launcher.change { edit(forTheme(h.theme.id)) }
    }

    // ---------------------------------------------------------------- themes in and out

    private fun listFiles() {
        launcher.store.setMissing("launcher.files", Status.LOADING)
        open("files")
        launcher.work {
            val found = Exchange.find(this)
            launcher.onMain {
                launcher.store.setList("launcher.files", ItemList(found.map { Item(mapOf("name" to it.name, "folder" to (it.parent ?: ""), "path" to it.path)) }))
                view.requestFrame()
            }
        }
    }

    /** [source] is a path or an address another app handed over. */
    private fun import(source: String?) {
        if (source == null) return
        check {
            if (source.startsWith("content:")) contentResolver.openInputStream(Uri.parse(source)) else File(source.removePrefix("file://")).inputStream()
        }
    }

    /** Looks at a package in the background and then shows what was found. */
    private fun check(open: () -> InputStream?) {
        screens.checked = null
        screens.refresh()
        if (pages.isNotEmpty()) open("import")
        val metrics = resources.displayMetrics
        launcher.work {
            val bytes = try {
                open()?.use { it.readUpTo(ThemePackage.MAX_PACKAGE) ?: ByteArray(0) }
            } catch (_: Exception) {
                null
            }
            val result = launcher.themes.check(bytes ?: ByteArray(0), metrics.widthPixels, metrics.heightPixels)
            launcher.onMain {
                screens.examined(result)
                screens.refresh()
                view.requestFrame()
            }
        }
    }

    private fun accept() {
        val checked = screens.checked ?: return
        if (checked.theme == null) return
        val inUse = launcher.guard.active
        val apps = if (screens.takeApps) screens.appsHere() else emptyList()
        launcher.work {
            val name = try {
                launcher.themes.install(checked, inUse)
            } catch (_: Exception) {
                null
            }
            launcher.onMain {
                if (name == null) {
                    notice("There is not enough room for this theme", "Für dieses Theme ist nicht genug Platz")
                } else {
                    if (apps.isNotEmpty()) launcher.change { for (a in apps) places[a.place] = a.packageName }
                    launcher.useTheme(name)
                    leave()
                }
            }
        }
    }

    private fun export(file: String?) {
        val inUse = launcher.guard.active
        launcher.work {
            val entry = launcher.themes.list(SystemScreens.builtInEntry(launcher), inUse).firstOrNull { it.file == file }
            val bytes = launcher.themes.toPassOn(file)
            // A name a person recognises on a USB stick, without characters some file systems refuse.
            val name = if (entry == null) "theme" else "${entry.name} ${entry.version}".replace(Regex("[^\\p{L}\\p{N}._ -]+"), "-").trim().take(80)
            launcher.onMain { save("$name.odtheme", bytes) }
        }
    }

    private fun delete(file: String) {
        if (file.isEmpty()) return
        // Whoever deletes the theme in use goes back to the one that is always there.
        if (launcher.guard.active == file) launcher.useTheme(null)
        launcher.guard.removed(file)
        val inUse = launcher.guard.active
        launcher.work { launcher.themes.delete(file, inUse) }
        screens.refreshThemes()
        done()
    }

    private fun save(name: String, bytes: ByteArray) {
        if (Exchange.hasDialog(this)) {
            pending = bytes
            Exchange.save(this, name)
            return
        }
        launcher.work {
            val file = try {
                Exchange.saveDirectly(this, name, bytes)
            } catch (_: Exception) {
                null
            }
            launcher.onMain {
                if (file == null) notice("The file could not be written", "Die Datei konnte nicht geschrieben werden") else notice("Saved as ${file.path}", "Gespeichert als ${file.path}")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) return
        when (requestCode) {
            Exchange.PICK -> check { contentResolver.openInputStream(uri) }
            Exchange.SAVE -> {
                val bytes = pending ?: return
                pending = null
                launcher.work {
                    val ok = try {
                        contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                    } catch (_: Exception) {
                        false
                    }
                    launcher.onMain { if (ok) notice("Saved", "Gespeichert") else notice("The file could not be written", "Die Datei konnte nicht geschrieben werden") }
                }
            }
        }
    }

    companion object {
        const val PAGE = "page"
        const val ARGUMENT = "argument"
    }
}

/**
 * Opens a theme file that a file manager or a browser hands over. Other apps can start this activity, so it does
 * nothing but look at the file; using the theme takes the user's decision.
 */
class ImportActivity : SystemActivity() {
    override fun request(): Pair<String, String?> = "import" to intent.dataString
}
