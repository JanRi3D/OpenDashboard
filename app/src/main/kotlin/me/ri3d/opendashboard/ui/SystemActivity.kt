package me.ri3d.opendashboard.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import me.ri3d.opendashboard.Launcher
import me.ri3d.opendashboard.data.CarData
import me.ri3d.opendashboard.data.Backup
import me.ri3d.opendashboard.data.Profile
import me.ri3d.opendashboard.platform.Exchange
import me.ri3d.opendashboard.platform.readUpTo
import me.ri3d.opendashboard.theme.Checked
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.pack.ThemePackage
import org.opendashboard.engine.scene.Action
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The launcher's own pages: menu, themes, appearance, places, apps, diagnostics. Their structure is fixed; they
 * take their colours from the theme in use (ADR 0007).
 */
open class SystemActivity : SceneActivity() {
    private lateinit var screens: SystemScreens
    private var first = "menu"

    /** The app a picture is being chosen for. */
    private var changing: String? = null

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
        if (first == "folder") screens.folder = argument
        // Another app may be in front for long enough that Android ends this one meanwhile.
        savedInstanceState?.let { s ->
            screens.target = s.getString("target")
            screens.folder = s.getString("folder")
            screens.purpose = s.getString("purpose") ?: "theme"
            screens.source = s.getString("source")
            changing = s.getString("changing")
        }
        if (first == "import") import(argument)
        screens.refresh()
        launcher.loadSystem {
            if (!isFinishing) show(it)
        }
        // Opened by another app while the home screen never ran: the theme is needed for its colours and lists.
        if (launcher.home == null) launcher.loadHome()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("target", screens.target)
        out.putString("folder", screens.folder)
        out.putString("purpose", screens.purpose)
        out.putString("source", screens.source)
        out.putString("changing", changing)
    }

    override fun onResume() {
        super.onResume()
        // Something may have been granted or installed meanwhile.
        screens.refresh()
        screens.refreshThemes()
        launcher.media.start()
        launcher.car.watcher = { if (!carWaits) watchCar() }
    }

    override fun onPause() {
        super.onPause()
        launcher.car.watcher = null
        launcher.car.examine(null)
    }

    private var carWaits = false

    /** The pages about car data follow what happens, but nobody reads faster than this. */
    private fun watchCar() {
        val page = pages.lastOrNull()
        launcher.car.examine(if (page == "source") screens.source else null)
        if (page != "car" && page != "source") return
        carWaits = true
        view.postDelayed({
            carWaits = false
            screens.refreshCar()
            view.requestFrame()
        }, 250)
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

    /** Away from [page] and from everything that was opened there. */
    private fun close(page: String) {
        val at = pages.indexOf(page)
        if (at <= 0) leave() else open(pages[at - 1])
    }

    /** Fills a text field before its page opens. */
    private fun type(state: String, text: String) {
        launcher.systemTheme?.state?.setText(state, text)
    }

    override fun perform(action: Action) {
        // "Home" in these pages means the way out.
        if (action.name == "nav.home") leave() else super.perform(action)
    }

    override fun command(key: String, value: Any?) {
        val v = value as? String ?: ""
        // "Really remove?" counts only for what is on screen when it is asked.
        launcher.systemTheme?.state?.setBoolean("sure", false)
        when (key) {
            "launcher.open" -> if (v !in ARRANGING || standing()) open(v)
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
                launcher.change { put(place, v) }
                launcher.tidy()
                close("picker")
            }

            "launcher.place.clear" -> {
                val place = screens.target ?: return
                launcher.change { put(place, null) }
                launcher.tidy()
                close("picker")
            }

            "launcher.folder.new" -> {
                val place = screens.target ?: return
                val label = if (launcher.language == "de") "Ordner" else "Folder"
                val id = launcher.profile.free(launcher.profile.folders)
                // What was there before is the first thing in it.
                val before = launcher.apps.at(place)?.app
                screens.folder = id
                launcher.change {
                    folders[id] = Profile.Folder(label, ArrayList(listOfNotNull(before?.packageName)))
                    put(place, Profile.FOLDER + id)
                }
                launcher.tidy()
                type("name", label)
                type("search", "")
                open("contents")
            }

            "launcher.folder.edit" -> {
                screens.target?.let { launcher.apps.at(it)?.folder }?.let { screens.folder = it }
                val folder = launcher.profile.folders[screens.folder] ?: return
                screens.refresh()
                type("name", folder.label)
                type("search", "")
                open("contents")
            }

            "launcher.folder.toggle" -> launcher.change { folders[screens.folder]?.apps?.let { if (!it.remove(v)) it.add(v) } }
            "launcher.folder.rename" -> if (v.isNotBlank()) {
                view.closeInput(null)
                launcher.change { folders[screens.folder]?.label = v.trim().take(60) }
            }

            "launcher.folder.open" -> launcher.apps.find(v)?.let {
                if (launcher.apps.open(it)) leave() else notice("This app cannot be opened", "Diese App lässt sich nicht öffnen")
            }

            "launcher.folder.done" -> if ("picker" in pages) close("picker") else done()
            "launcher.shortcuts" -> {
                open("shortcuts")
                if (screens.makers == null) launcher.work {
                    val found = Shortcuts.makers(this)
                    launcher.onMain {
                        screens.makers = found
                        screens.refresh()
                        view.requestFrame()
                    }
                }
            }

            "launcher.shortcut.make" -> if (!Shortcuts.ask(this, v)) notice("This app cannot be opened", "Diese App lässt sich nicht öffnen")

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
                val app = launcher.apps.find(v) ?: return
                screens.app = app
                screens.refresh()
                type("name", launcher.apps.label(app))
                open("app")
            }

            "launcher.app.favorite" -> screens.app?.let { a ->
                launcher.change { if (!favorites.remove(a.packageName)) favorites.add(a.packageName) }
            }

            "launcher.app.rename" -> screens.app?.let { a ->
                view.closeInput(null)
                val name = v.trim().take(60).takeIf { it.isNotEmpty() && it != a.label }
                look(a.packageName) { Profile.Look(name, it?.icon) }
                type("name", launcher.apps.label(a))
            }

            "launcher.app.picture" -> {
                changing = screens.app?.packageName ?: return
                choose("picture")
            }

            "launcher.app.reset" -> screens.app?.let { a ->
                look(a.packageName) { null }
                type("name", a.label)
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

            "launcher.profiles" -> {
                type("newName", "")
                open("profiles")
            }

            "launcher.profile.menu" -> {
                screens.profile = v
                screens.refresh()
                type("name", screens.profileName(v))
                open("profile")
            }

            "launcher.profile.use" -> {
                launcher.useProfile(v)
                screens.refresh()
                leave()
            }

            "launcher.profile.new" -> if (v.isNotBlank()) {
                view.closeInput(null)
                launcher.addProfile(v.trim().take(60))
                type("newName", "")
                screens.refresh()
                view.requestFrame()
            }

            "launcher.profile.rename" -> screens.profile?.let { id ->
                view.closeInput(null)
                if (v.isNotBlank()) launcher.renameProfile(id, v.trim().take(60))
                screens.refresh()
                view.requestFrame()
            }

            "launcher.profile.remove" -> screens.profile?.let { id ->
                launcher.removeProfile(id)
                screens.refresh()
                done()
            }

            "launcher.backup.save" -> saveBackup()
            "launcher.backup.choose" -> choose("backup")
            "launcher.backup.restore" -> restore()
            "launcher.weather" -> {
                type("town", "")
                screens.spots = null
                screens.search = ""
                screens.refresh()
                open("weather")
            }

            "launcher.weather.search" -> findSpots(v.trim())
            "launcher.weather.choose" -> screens.spots?.getOrNull(v.toIntOrNull() ?: -1)?.let {
                screens.spots = null
                type("town", "")
                launcher.change { weather = it }
            }

            "launcher.weather.off" -> launcher.change { weather = null }
            "launcher.car" -> {
                launcher.car.refresh()
                open("car")
            }

            "launcher.source" -> {
                screens.source = v
                screens.refreshCar()
                open("source")
            }

            "launcher.source.connect" -> screens.found()?.let { if (it.builtIn) connect(it) else if (!CarLinks.ask(this, it)) notice("This app cannot be connected", "Diese App lässt sich nicht verbinden") }
            "launcher.source.disconnect" -> screens.found()?.let { launcher.car.disconnect(it.id) }
            "launcher.source.prefer" -> screens.found()?.let { launcher.car.prefer(it.id) }
            "launcher.source.settings" -> screens.found()?.let { f ->
                if (launcher.car.settings(f)?.let(::start) != true) notice("There are no settings", "Es gibt keine Einstellungen")
            }

            "launcher.source.pick" -> launcher.car.pick(v)

            "launcher.command.allow" -> {
                val asked = launcher.car.asking
                launcher.car.asking = null
                if (asked != null) {
                    launcher.car.approve(launcher.home?.file ?: "", asked)
                    send(asked)
                }
                leave()
            }

            "launcher.import" -> choose("theme")
            "launcher.file" -> chosen(v)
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

    private fun forTheme(edit: (Profile.ForTheme) -> Unit) {
        val h = launcher.home ?: return
        launcher.change { edit(forTheme(h.theme.id)) }
    }

    private fun look(app: String, edit: (Profile.Look?) -> Profile.Look?) {
        launcher.change {
            val next = edit(looks[app])
            if (next == null || next.label == null && next.icon == null) looks.remove(app) else looks[app] = next
        }
        launcher.tidy()
    }

    // ---------------------------------------------------------------- weather

    private fun findSpots(name: String) {
        view.closeInput(null)
        if (name.length < 2) return
        screens.search = "searching"
        screens.refresh()
        view.requestFrame()
        launcher.weather.search(name) {
            screens.spots = it ?: screens.spots
            screens.search = if (it == null) "failed" else ""
            screens.refresh()
            view.requestFrame()
        }
    }

    // ---------------------------------------------------------------- files in and out

    /** Lets the user choose a file, in whatever way this device has. */
    private fun choose(purpose: String) {
        screens.purpose = purpose
        if (Exchange.hasDialog(this)) Exchange.pick(this, if (purpose == "picture") "image/*" else "*/*") else listFiles()
    }

    /** [source] is the path or address of what was chosen. */
    private fun chosen(source: String) {
        when (screens.purpose) {
            "picture" -> {
                if ("files" in pages) close("files")
                takePicture { read(source) }
            }

            "backup" -> examineBackup { read(source) }
            else -> import(source)
        }
    }

    private fun read(source: String): InputStream? =
        if (source.startsWith("content:")) contentResolver.openInputStream(Uri.parse(source)) else File(source.removePrefix("file://")).inputStream()

    private fun takePicture(open: () -> InputStream?) {
        val app = changing ?: return
        changing = null
        launcher.work {
            val name = try {
                open()?.use { it.readUpTo(LARGEST_PICTURE) }?.let { launcher.pictureStore.add(it) }
            } catch (_: Exception) {
                null
            }
            launcher.onMain {
                if (name == null) notice("This file is not a picture that can be used", "Diese Datei ist kein Bild, das sich verwenden lässt") else look(app) { Profile.Look(it?.label, name) }
            }
        }
    }

    private fun saveBackup() {
        val names = launcher.profiles.names.toMap()
        val active = launcher.profiles.active
        launcher.work {
            val bytes = ByteArrayOutputStream()
            launcher.backup(names, active).write(bytes)
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
            launcher.onMain { save("OpenDashboard $day.odbackup", bytes.toByteArray()) }
        }
    }

    private fun examineBackup(open: () -> InputStream?) {
        launcher.work {
            val found = try {
                open()?.use { Backup.read(it) }
            } catch (_: Exception) {
                null
            }
            launcher.onMain {
                if (found == null) {
                    notice("This file is not a backup", "Diese Datei ist keine Sicherung")
                } else {
                    screens.backup = found
                    screens.refresh()
                    open("restore")
                }
            }
        }
    }

    private fun restore() {
        val backup = screens.backup ?: return
        screens.backup = null
        launcher.restore(backup) { refused ->
            if (refused == 0) {
                notice("Everything from the backup is back", "Alles aus der Sicherung ist wieder da")
            } else {
                notice("The settings are back. Themes that cannot be used here: $refused", "Die Einstellungen sind wieder da. Hier nicht verwendbare Themes: $refused")
            }
            leave()
        }
    }

    private fun listFiles() {
        val endings = screens.endings
        screens.filesTexts()
        launcher.store.setMissing("launcher.files", Status.LOADING)
        open("files")
        launcher.work {
            val found = Exchange.find(this, endings)
            launcher.onMain {
                launcher.store.setList("launcher.files", ItemList(found.map { Item(mapOf("name" to it.name, "folder" to (it.parent ?: ""), "path" to it.path)) }))
                view.requestFrame()
            }
        }
    }

    /** [source] is a path or an address another app handed over. */
    private fun import(source: String?) {
        if (source == null) return
        check { read(source) }
    }

    /** Looks at a package in the background and then shows what was found. */
    private fun check(open: () -> InputStream?) {
        screens.checked = null
        screens.refresh()
        if (pages.isNotEmpty()) open("import")
        val metrics = resources.displayMetrics
        val data = launcher.store.copy()
        launcher.work {
            val result = try {
                val file = open() ?: throw IOException("It is not there")
                val bytes = file.use { it.readUpTo(ThemePackage.MAX_PACKAGE) }
                if (bytes != null) launcher.themes.check(bytes, metrics.widthPixels, metrics.heightPixels, data, launcher.pictures::peek)
                else Checked.refused("package.size", "The file is larger than ${ThemePackage.MAX_PACKAGE / 1024 / 1024} MB")
            } catch (e: Exception) {
                // Since Android 4.4 a file manager has to share a file; its path alone does not let anybody read it.
                Log.w("OpenDashboard", "A theme file cannot be read: $e")
                Checked.refused("file.unreadable", "This file cannot be read. Choose it here instead: Themes, “Open a theme file”")
            }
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
                    if (apps.isNotEmpty()) launcher.change { for (a in apps) put(a.place, a.packageName) }
                    launcher.useTheme(name)
                    leave()
                }
            }
        }
    }

    private fun export(file: String?) {
        val inUse = launcher.guard.active
        launcher.work {
            val entry = launcher.themes.list(launcher.builtIn, inUse).firstOrNull { it.file == file }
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

    private fun connect(source: CarData.Found) {
        launcher.car.connect(source)
        // Most of them need something from the user first, for example which adapter to use.
        launcher.car.settings(source)?.let(::start)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return
        if (requestCode == CarLinks.CONNECT) {
            screens.found()?.let(::connect)
            return
        }
        if (data == null) return
        if (requestCode == Shortcuts.CREATE) {
            takeShortcut(data)
            return
        }
        val uri = data.data ?: return
        when (requestCode) {
            Exchange.PICK -> chosen(uri.toString())
            Exchange.SAVE -> {
                val bytes = pending
                if (bytes == null) {
                    notice("The file could not be written. Try once more.", "Die Datei konnte nicht geschrieben werden. Versuche es noch einmal.")
                    return
                }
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

    private fun takeShortcut(data: Intent) {
        val place = screens.target ?: return
        launcher.work {
            val answer = Shortcuts.read(this, data)
            val icon = answer?.icon?.let { launcher.pictureStore.add(it) }
            launcher.onMain {
                if (answer == null) {
                    notice("This shortcut cannot be used here", "Diese Verknüpfung lässt sich hier nicht verwenden")
                } else {
                    launcher.change {
                        val id = free(shortcuts)
                        shortcuts[id] = Profile.Shortcut(answer.label, answer.intent, icon)
                        put(place, Profile.SHORTCUT + id)
                    }
                    launcher.tidy()
                    close("picker")
                }
            }
        }
    }

    companion object {
        /** Pages that are not for the road. */
        private val ARRANGING = setOf("places", "picker", "module", "contents", "shortcuts")

        private const val LARGEST_PICTURE = 24 * 1024 * 1024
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
