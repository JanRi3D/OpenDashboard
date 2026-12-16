package me.ri3d.opendashboard.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import me.ri3d.opendashboard.BuildConfig
import me.ri3d.opendashboard.Launcher
import me.ri3d.opendashboard.data.App
import me.ri3d.opendashboard.data.Backup
import me.ri3d.opendashboard.data.CarData
import me.ri3d.opendashboard.data.OfferedKey
import me.ri3d.opendashboard.data.Profile
import me.ri3d.opendashboard.data.WeatherData
import me.ri3d.opendashboard.provider.State
import me.ri3d.opendashboard.theme.Checked
import org.json.JSONArray
import org.json.JSONObject
import org.opendashboard.engine.data.DataCatalog
import org.opendashboard.engine.data.DemoData
import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.pack.PersonalApp
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import org.opendashboard.engine.scene.Scene
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * What the launcher's own pages show, as data under `launcher.`. How they look is written in the documents under
 * `src/main/system`, which are a theme like any other.
 */
class SystemScreens(private val launcher: Launcher) {
    private val store: DataStore get() = launcher.store
    private val context get() = launcher.context

    /** The place or slot of the theme that is being filled. */
    var target: String? = null

    /** The app whose page is open. */
    var app: App? = null

    /** The folder that is open, or being filled. */
    var folder: String? = null

    /** The source of car data whose page is open. */
    var source: String? = null

    /** The profile whose page is open. */
    var profile: String? = null

    /** What a file is being chosen for: a `theme`, a `backup` or a `picture`. */
    var purpose = "theme"

    /** The backup that was chosen. */
    var backup: Backup? = null

    /** The screens of other apps that make shortcuts, once they have been looked for. */
    var makers: List<Shortcuts.Maker>? = null

    /** The result of the last search for a place: null before one, empty if there was none. */
    var spots: List<Profile.Spot>? = null

    /** `searching`, `failed`, or empty. */
    var search = ""

    /** The package somebody wants to import. */
    var checked: Checked? = null

    /** Whether the apps that come with that package are to be taken over. */
    var takeApps = false

    /** The apps that come with the package and are installed here. */
    fun appsHere(): List<PersonalApp> = checked?.apps.orEmpty().filter { launcher.apps.find(it.packageName) != null }

    /** Takes over the result of looking at a package. Its apps are only proposed where nothing would be replaced. */
    fun examined(result: Checked) {
        checked = result
        takeApps = result.apps.all { a -> launcher.profile.places[a.place].let { it == null || it == a.packageName } }
    }

    private fun t(en: String, de: String) = if (launcher.language == "de") de else en

    private fun list(key: String, items: List<Map<String, Any>>) = store.setList("launcher.$key", ItemList(items.map { Item(it) }))

    /** Writes everything the pages read, apart from the list of themes, which is on disk. */
    fun refresh() {
        val p = launcher.profile
        for ((key, value) in listOf(
            "clock24" to p.clock24, "miles" to p.miles, "fahrenheit" to p.fahrenheit, "reduceMotion" to p.reduceMotion, "fullscreen" to p.fullscreen,
            "isHome" to isHome(), "mediaAccess" to !launcher.media.needsAccess(), "bluetoothAccess" to hasBluetooth(),
        )) store.setBoolean("launcher.$key", value)
        store.setText("launcher.mode", p.mode)
        store.setText("launcher.language", p.language)
        store.setText("launcher.demo", p.demo ?: "off")
        store.setText("launcher.version", BuildConfig.VERSION_NAME)
        list("scenarios", listOf(mapOf("id" to "off", "label" to t("Off", "Aus"))) + DemoData.scenarios.map { mapOf("id" to it.id, "label" to it.label) })
        theme()
        content()
        folder()
        app()
        profiles()
        backup()
        weather()
        refreshCar()
        imported()
        info()
    }

    /** The themes on this device. Reads files; [then] runs on the main thread. */
    fun refreshThemes() {
        val builtIn = launcher.builtIn
        val active = launcher.guard.active
        launcher.work {
            val entries = launcher.themes.list(builtIn, active)
            launcher.onMain {
                list("themes", entries.map {
                    mapOf("file" to (it.file ?: ""), "name" to it.name, "version" to it.version, "active" to (it.file == active), "builtIn" to (it.file == null))
                })
                val failed = launcher.guard.givenUp
                if (failed == null) {
                    store.setMissing("launcher.givenUp", Status.UNAVAILABLE)
                } else {
                    store.setText("launcher.givenUp", entries.firstOrNull { it.file == failed }?.name ?: failed)
                }
            }
        }
    }

    private fun theme() {
        val h = launcher.home ?: return
        val mine = launcher.profile.forTheme(h.theme.id)
        store.setText("launcher.theme.name", h.theme.name)
        fun palettes(chosen: String?): List<Map<String, Any>> =
            listOf(mapOf<String, Any>("id" to "", "label" to t("As designed", "Wie entworfen"), "active" to (chosen == null))) +
                h.theme.palettes.map { mapOf("id" to it.id, "label" to h.theme.name(it.label, launcher.language), "active" to (it.id == chosen)) }
        list("palettes.day", palettes(mine.day))
        list("palettes.night", palettes(mine.night))
        list("options", h.theme.options.map { o ->
            val now = mine.options[o.id] ?: o.default
            mapOf("label" to h.theme.name(o.label, launcher.language), "choices" to ItemList(o.choices.map { Item(mapOf("id" to "${o.id}/${it.id}", "label" to h.theme.name(it.label, launcher.language), "active" to (it.id == now))) }))
        })
    }

    /** Places for apps and slots for modules. */
    private fun content() {
        val h = launcher.home ?: return
        list("places", h.use.appSlots.sorted().map { place ->
            val found = launcher.apps.at(place)
            val out = HashMap<String, Any>()
            out["id"] = place
            out["label"] = readable(place)
            out["app"] = found?.label ?: t("Empty", "Leer")
            out["filled"] = found != null
            if (found != null) out["icon"] = launcher.pictures.icon(found.icon)
            out
        })
        val mine = launcher.profile.forTheme(h.theme.id).slots
        list("slots", slots().map { (id, name) ->
            val module = mine[id]
            mapOf(
                "id" to id, "label" to name,
                "content" to if (module == null) t("As designed", "Wie entworfen") else if (module.isEmpty()) t("Empty", "Leer") else h.theme.component(module)?.let { h.theme.name(it.label, launcher.language) } ?: module,
            )
        })
        val now = target
        store.setText("launcher.target", if (now == null) "" else slots().firstOrNull { it.first == now }?.second ?: readable(now))
        store.setBoolean("launcher.targetFilled", now != null && launcher.profile.places.containsKey(now))
        store.setBoolean("launcher.targetFolder", now != null && launcher.profile.places[now].orEmpty().startsWith(Profile.FOLDER))
        val found = makers
        if (found == null) {
            store.setMissing("launcher.makers", Status.LOADING)
        } else {
            list("makers", found.map { mapOf("id" to it.component, "label" to it.label, "app" to if (it.app == it.label) "" else it.app) })
        }
        val chosen = if (now == null) null else mine[now]
        list(
            "modules",
            listOf(
                mapOf("name" to "*", "label" to t("As designed", "Wie entworfen"), "about" to t("What the theme puts here", "Was das Theme hier vorsieht"), "active" to (chosen == null)),
                mapOf("name" to "", "label" to t("Empty", "Leer"), "about" to t("Nothing", "Nichts"), "active" to (chosen == "")),
            ) + h.theme.components.filter { it.isModule && it.standsAlone }.sortedBy { h.theme.name(it.label, launcher.language).lowercase() }.map {
                mapOf("name" to it.name, "label" to h.theme.name(it.label, launcher.language), "about" to h.theme.name(it.description, launcher.language), "active" to (chosen == it.name))
            },
        )
    }

    private var slotsOf: Any? = null
    private var slotList: List<Pair<String, String>> = emptyList()

    /** The slots of every page of the theme in use, with their names. */
    private fun slots(): List<Pair<String, String>> {
        val h = launcher.home ?: return emptyList()
        if (slotsOf === h) return slotList
        val metrics = context.resources.displayMetrics
        val match = h.theme.matchScreen(metrics.widthPixels.toDouble(), metrics.heightPixels.toDouble()) ?: return emptyList()
        val found = LinkedHashMap<String, String>()
        for (page in h.theme.pages) {
            val scene = Scene.build(h.theme, page.id, match, DataStore(), h.state, h.tokens, launcher.formats, Diagnostics()) ?: continue
            scene.forEachNode { if (it.typeName == "slot") found[it.id] = if (it.name.isEmpty()) readable(it.id) else h.theme.name(it.name, launcher.language) }
        }
        slotsOf = h
        slotList = found.toList()
        return slotList
    }

    private fun folder() {
        val f = folder?.let { launcher.profile.folders[it] } ?: return
        store.setText("launcher.folder.label", f.label)
        list("folder.apps", f.apps.mapNotNull { launcher.apps.find(it) }.map { mapOf("label" to launcher.apps.label(it), "package" to it.packageName, "icon" to launcher.pictures.icon(launcher.apps.icon(it))) })
        list("folder.choices", launcher.apps.sorted().map {
            mapOf("label" to launcher.apps.label(it), "package" to it.packageName, "icon" to launcher.pictures.icon(launcher.apps.icon(it)), "inside" to (it.packageName in f.apps))
        })
    }

    private fun app() {
        val a = app ?: return
        store.setText("launcher.app.label", launcher.apps.label(a))
        store.setText("launcher.app.package", a.packageName)
        store.setImage("launcher.app.icon", launcher.pictures.icon(launcher.apps.icon(a)))
        store.setBoolean("launcher.app.favorite", a.packageName in launcher.profile.favorites)
        store.setBoolean("launcher.app.changed", a.packageName in launcher.profile.looks)
    }

    /** The first profile has no name until somebody gives it one. */
    fun profileName(id: String): String = launcher.profiles.names[id].orEmpty().ifEmpty { t("Profile", "Profil") + " " + id }

    private fun profiles() {
        val p = launcher.profiles
        list("profiles", p.names.keys.map { mapOf("id" to it, "name" to profileName(it), "active" to (it == p.active)) })
        store.setText("launcher.profile.current", profileName(p.active))
        val open = profile?.takeIf { it in p.names } ?: return
        store.setText("launcher.profile.name", profileName(open))
        store.setText("launcher.profile.id", open)
        store.setBoolean("launcher.profile.active", open == p.active)
    }

    private fun backup() {
        val b = backup
        if (b == null) {
            for (k in listOf("made", "version", "profiles", "themes")) store.setMissing("launcher.backup.$k", Status.UNAVAILABLE)
            return
        }
        val locale = if (launcher.language == "de") Locale.GERMAN else Locale.ENGLISH
        store.setText("launcher.backup.made", DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, locale).format(Date(b.made)))
        store.setText("launcher.backup.version", "OpenDashboard " + b.version)
        store.setText("launcher.backup.profiles", b.profiles.entries.joinToString { (id, p) -> p.first.ifEmpty { t("Profile", "Profil") + " " + id } })
        store.setText("launcher.backup.themes", if (b.themes.isEmpty()) t("None", "Keine") else b.themes.size.toString())
    }

    private fun weather() {
        val spot = launcher.profile.weather
        if (spot == null) store.setMissing("launcher.weather.place", Status.UNAVAILABLE) else store.setText("launcher.weather.place", spot.name)
        store.setBoolean("launcher.weather.private", WeatherData.isPrivate)
        store.setText("launcher.weather.search", search)
        val found = spots
        if (found == null) {
            store.setMissing("launcher.weather.found", Status.UNAVAILABLE)
        } else {
            list("weather.found", found.mapIndexed { i, s ->
                mapOf("id" to i.toString(), "name" to s.name.substringBefore(", "), "region" to s.name.substringAfter(", ", ""), "active" to (s.latitude == spot?.latitude && s.longitude == spot.longitude))
            })
        }
    }

    /** The source whose page is open, as it was found on this device. */
    fun found(): CarData.Found? = launcher.car.found?.firstOrNull { it.id == source }

    /** The pages about car data. */
    fun refreshCar() {
        val car = launcher.car
        val text = car.text
        val here = car.found
        val order = car.connected
        if (here == null) {
            store.setMissing("launcher.sources", Status.LOADING)
            store.setMissing("launcher.sources.more", Status.LOADING)
        } else {
            list("sources", order.map { mapOf("id" to it.found.id, "name" to it.found.label, "state" to stateOf(it)) })
            list("sources.more", here.filter { f -> order.none { it.found.id == f.id } }.map {
                mapOf("id" to it.id, "name" to it.label, "about" to (if (it.offers == null) t("This app cannot be used", "Diese App lässt sich nicht verwenden") else it.about))
            })
        }
        store.setText("launcher.sources.names", order.joinToString { it.found.label })
        val asked = car.asking
        if (asked != null) {
            store.setText("launcher.command.theme", launcher.home?.theme?.name ?: "")
            store.setText("launcher.command.source", asked.source.found.label)
            store.setText("launcher.command.what", text.label(asked.offer.label) + if (asked.offer.kind == Kind.NONE) "" else ": " + text.value(asked.offer.kind, asked.offer.quantity, asked.number, asked.text ?: "", null))
            store.setText("launcher.command.all", asked.source.found.offers!!.commands.values.joinToString(" · ") { text.label(it.label) })
        }
        val f = found() ?: return
        val c = order.firstOrNull { it.found.id == f.id }
        store.setText("launcher.source.name", f.label)
        store.setText("launcher.source.about", f.about)
        store.setBoolean("launcher.source.usable", f.offers != null)
        store.setText("launcher.source.fault", f.fault ?: "")
        store.setBoolean("launcher.source.connected", c != null)
        store.setBoolean("launcher.source.refused", c?.source?.refuses ?: false)
        store.setBoolean("launcher.source.first", c != null && order.first() === c)
        store.setBoolean("launcher.source.settings", f.settings != null)
        store.setBoolean("launcher.source.simulated", f.offers?.simulated ?: false)
        store.setText("launcher.source.state", if (c == null) t("Not connected", "Nicht verbunden") else stateOf(c))
        list("source.keys", f.offers?.keys?.values.orEmpty().map {
            mapOf("key" to it.key, "name" to text.label(it.label), "value" to if (c == null) "" else text.value(c.statusOf(it.key), it, c.reading(it.key)), "picked" to car.isPicked(it.key))
        })
        store.setText("launcher.source.commands", f.offers?.commands?.values.orEmpty().joinToString(" · ") { text.label(it.label) })
    }

    private fun stateOf(c: CarData.Connected): String = c.words.ifEmpty {
        when (c.state) {
            State.READY -> t("Connected", "Verbunden")
            State.CONNECTING -> t("Connecting …", "Verbindet …")
            State.NEEDS_SETTINGS -> t("Needs something from you in its settings", "Braucht etwas von dir in den eigenen Einstellungen")
            CarData.REFUSED -> t("The app no longer allows this. Connect it again.", "Die App erlaubt das nicht mehr. Verbinde sie neu.")
            CarData.FLOODED -> t("The app sends too much and was paused", "Die App sendet zu viel und wurde angehalten")
            CarData.LOST -> t("The app does not answer", "Die App antwortet nicht")
            else -> t("No connection to the car", "Keine Verbindung zum Auto")
        }
    }

    /** What the page with the list of files says. */
    fun filesTexts() {
        store.setText("launcher.files.title", when (purpose) {
            "backup" -> t("Backups", "Sicherungen")
            "picture" -> t("Pictures", "Bilder")
            else -> t("Theme files", "Theme-Dateien")
        })
        store.setText("launcher.files.none", when (purpose) {
            "backup" -> t("No backups were found. Put one on a USB stick or into the folder Download.", "Keine Sicherungen gefunden. Lege eine auf einen USB-Stick oder in den Ordner Download.")
            "picture" -> t("No pictures were found. Put one on a USB stick or into the folder Download.", "Keine Bilder gefunden. Lege eines auf einen USB-Stick oder in den Ordner Download.")
            else -> t("No theme files were found. Put one on a USB stick or into the folder Download.", "Keine Theme-Dateien gefunden. Lege eine auf einen USB-Stick oder in den Ordner Download.")
        })
    }

    val endings: List<String> get() = when (purpose) {
        "backup" -> listOf(".odbackup")
        "picture" -> listOf(".png", ".jpg", ".jpeg", ".webp")
        else -> listOf(".odtheme")
    }

    private fun imported() {
        val c = checked
        if (c == null) {
            for (k in listOf("ok", "name", "version", "by", "about", "can", "preview", "findings", "hasApps", "takeApps", "apps")) store.setMissing("launcher.import.$k", Status.LOADING)
            return
        }
        val loaded = c.theme
        store.setBoolean("launcher.import.ok", loaded != null)
        if (loaded != null) {
            store.setText("launcher.import.name", loaded.theme.name)
            store.setText("launcher.import.version", loaded.theme.version)
            store.setText("launcher.import.by", loaded.theme.authors.joinToString())
            store.setText("launcher.import.about", loaded.theme.description)
            store.setText("launcher.import.can", loaded.use.actionClasses.joinToString { actionClass(it) })
        }
        val apps = if (loaded == null) emptyList() else appsHere()
        store.setBoolean("launcher.import.hasApps", apps.isNotEmpty())
        store.setBoolean("launcher.import.takeApps", takeApps)
        store.setText("launcher.import.apps", apps.joinToString { launcher.apps.find(it.packageName)?.label ?: it.label })
        c.preview?.let { store.setImage("launcher.import.preview", launcher.pictures.preview(it)) }
        list("import.findings", (c.errors + c.warnings).take(30).map { mapOf("text" to it) })
    }

    private fun actionClass(name: String): String = when (name) {
        "navigation" -> t("move between its pages", "zwischen seinen Seiten wechseln")
        "launch" -> t("open apps", "Apps öffnen")
        "media" -> t("control music", "Musik steuern")
        "appearance" -> t("change its look", "sein Aussehen ändern")
        "system" -> t("open settings", "Einstellungen öffnen")
        "control" -> t("send commands to the car", "Befehle an das Auto senden")
        else -> name
    }

    private fun info() {
        val m = context.resources.displayMetrics
        val match = launcher.home?.theme?.matchScreen(m.widthPixels.toDouble(), m.heightPixels.toDouble())
        list(
            "info",
            listOf(
                t("Version", "Version") to BuildConfig.VERSION_NAME,
                t("Device", "Gerät") to "${Build.MANUFACTURER} ${Build.MODEL}",
                "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                t("Screen", "Bildschirm") to "${m.widthPixels} × ${m.heightPixels}, ${m.densityDpi} dpi",
                t("Layout", "Layout") to if (match == null) "–" else "${match.screen.id} × ${(match.scale * 100).toInt() / 100.0}",
                t("Theme loaded in", "Theme geladen in") to "${launcher.loadMillis} ms",
                t("Longest update", "Längste Aktualisierung") to "${(longestUpdate * 10).toInt() / 10.0} ms",
                t("Memory", "Speicher") to "${Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } / 1024 / 1024} / ${Runtime.getRuntime().maxMemory() / 1024 / 1024} MB",
                t("Last crash", "Letzter Absturz") to (File(context.filesDir, "crash.txt").takeIf { it.isFile }?.readLines()?.getOrNull(2)?.take(90) ?: t("none", "keiner")),
                t("Last theme problem", "Letztes Theme-Problem") to (File(context.filesDir, "problem.txt").takeIf { it.isFile }?.readLines()?.getOrNull(2)?.take(90) ?: t("none", "keines")),
            ).map { mapOf("label" to it.first, "value" to it.second) },
        )
    }

    fun hasBluetooth(): Boolean =
        Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun isHome(): Boolean = Launcher.isHome(context)

    /**
     * What the Studio needs to know about this device to design for it: its screen, its apps and which data it has.
     * No serial numbers, no accounts, no places.
     */
    fun snapshot(): String {
        val m = context.resources.displayMetrics
        val o = JSONObject()
        o.put("format", 1).put("kind", "device")
        o.put("name", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        o.put("android", Build.VERSION.SDK_INT)
        o.put("launcher", BuildConfig.VERSION_NAME)
        o.put("screen", JSONObject().put("width", m.widthPixels).put("height", m.heightPixels).put("dpi", m.densityDpi))
        val apps = JSONArray()
        for (a in launcher.apps.apps) apps.put(JSONObject().put("label", a.label).put("package", a.packageName))
        o.put("apps", apps)
        val data = JSONObject()
        if (launcher.profile.demo == null) {
            for (k in DataCatalog.keys) if (store.kindOf(k.key) != Kind.NONE || store.statusOf(k.key) != Status.UNSUPPORTED) data.put(k.key, Status.name(store.statusOf(k.key)))
        }
        o.put("data", data)
        return o.toString(2)
    }

    fun report(): String {
        val out = StringBuilder()
        out.append("OpenDashboard ${BuildConfig.VERSION_NAME}\n\n").append(snapshot()).append("\n\nStart: ").append(File(context.filesDir, "start.json").takeIf { it.isFile }?.readText())
        out.append("\nTheme loaded in ${launcher.loadMillis} ms, longest update $longestUpdate ms\n")
        for (name in listOf("crash.txt", "problem.txt")) File(context.filesDir, name).takeIf { it.isFile }?.let { out.append("\n--- $name\n").append(it.readText()) }
        return out.toString()
    }

    companion object {

        /** Measured by the home screen, shown on the diagnostics page. */
        var longestUpdate = 0.0

        /** `dock.1` becomes "Dock 1". */
        fun readable(id: String): String = id.split('.', '-', '_').joinToString(" ").replaceFirstChar { it.uppercaseChar() }
    }
}
