package me.ri3d.opendashboard.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.writeSafely
import org.json.JSONArray
import org.json.JSONObject
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.File
import java.text.Collator
import java.util.concurrent.Executor

class App(val label: String, val packageName: String, val component: String)

/** What a place holds, ready to be shown and opened. One of the three is there. */
class Content(val label: String, /** A key for [HostPictures.icon]. */ val icon: String, val app: App? = null, val folder: String? = null, val shortcut: Profile.Shortcut? = null)

/**
 * The apps that can be opened. The list of the last start is shown at once and then compared with the device,
 * because broadcasts about installed apps get lost while a head unit sleeps.
 */
class AppCatalog(
    private val context: Context,
    private val store: DataStore,
    private val profile: () -> Profile,
    private val pictures: HostPictures,
    private val worker: Executor,
    /** An app was installed, updated or removed. */
    private val installed: () -> Unit,
    private val changed: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val cache = File(context.filesDir, "apps.json")
    private var watching = false
    private var known = false

    var apps: List<App> = emptyList()
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            pictures.forgetIcons()
            refresh()
            installed()
        }
    }

    fun start() {
        if (!watching) {
            watching = true
            val filter = IntentFilter()
            for (a in listOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_CHANGED, Intent.ACTION_PACKAGE_REPLACED)) filter.addAction(a)
            filter.addDataScheme("package")
            context.registerReceiver(receiver, filter)
        }
        if (!known) {
            store.setMissing("apps.all", Status.LOADING)
            cache.readSafely { parse(String(it, Charsets.UTF_8)) }?.let { take(it) }
        }
        refresh()
    }

    fun stop() {
        if (watching) context.unregisterReceiver(receiver)
        watching = false
    }

    private fun refresh() {
        worker.execute {
            val found = scan()
            main.post {
                val same = known && found.size == apps.size && found.indices.all { found[it].component == apps[it].component && found[it].label == apps[it].label }
                if (!same) {
                    take(found)
                    worker.execute { cache.writeSafely(write(found).toByteArray()) }
                }
            }
        }
    }

    private fun scan(): List<App> {
        val packages = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val order = Collator.getInstance()
        return packages.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val a = it.activityInfo
                App(it.loadLabel(packages).toString().trim().ifEmpty { a.packageName }, a.packageName, ComponentName(a.packageName, a.name).flattenToString())
            }
            .sortedWith { a, b -> order.compare(a.label, b.label) }
    }

    private fun take(list: List<App>) {
        apps = list
        known = true
        publish()
    }

    /** Writes the lists and places after the apps or the user's choices changed. */
    fun publish() {
        val p = profile()
        store.setList("apps.all", ItemList(sorted().map { item(it, p) }))
        store.setList("apps.favorites", ItemList(p.favorites.mapNotNull { find(it) }.map { item(it, p) }))
        for (place in filled + p.places.keys) {
            val c = at(place)
            if (c == null) {
                store.setMissing("slot.$place", Status.UNAVAILABLE)
            } else {
                store.setRecord("slot.$place", c.app?.let { item(it, p) } ?: Item(mapOf("assigned" to true, "label" to c.label, "package" to "", "icon" to pictures.icon(c.icon), "favorite" to false)))
            }
        }
        filled = p.places.keys.toSet()
        changed()
    }

    /** The places written last, which have to be emptied when they are no longer in the profile. */
    private var filled = emptySet<String>()

    /** All apps by the names they are shown with. */
    fun sorted(): List<App> {
        if (profile().looks.values.none { it.label != null }) return apps
        val order = Collator.getInstance()
        return apps.sortedWith { a, b -> order.compare(label(a), label(b)) }
    }

    /** What is in a place; null if it is empty or its app is gone. */
    fun at(place: String): Content? = profile().places[place]?.let { content(it) }

    private fun content(value: String): Content? {
        val p = profile()
        if (value.startsWith(Profile.FOLDER)) {
            val id = value.substring(Profile.FOLDER.length)
            val f = p.folders[id] ?: return null
            return Content(f.label, HostPictures.folder(f.apps.mapNotNull { find(it) }.map { icon(it) }), folder = id)
        }
        if (value.startsWith(Profile.SHORTCUT)) {
            val s = p.shortcuts[value.substring(Profile.SHORTCUT.length)] ?: return null
            return Content(s.label, s.icon?.let { HostPictures.picture(it) } ?: "", shortcut = s)
        }
        return find(value)?.let { Content(label(it), icon(it), app = it) }
    }

    /** The name the user gave it, or its own. */
    fun label(a: App): String = profile().looks[a.packageName]?.label ?: a.label

    fun icon(a: App): String = profile().looks[a.packageName]?.icon?.let { HostPictures.picture(it) } ?: a.component

    private fun item(a: App, p: Profile) = Item(
        mapOf(
            "assigned" to true, "label" to label(a), "package" to a.packageName, "icon" to pictures.icon(icon(a)),
            "favorite" to (a.packageName in p.favorites),
        ),
    )

    fun find(packageName: String): App? = apps.firstOrNull { it.packageName == packageName }

    /** Returns false if the app is gone or refuses. */
    fun open(app: App): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName.unflattenFromString(app.component))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
        )
        true
    } catch (_: Exception) {
        false
    }

    private fun write(list: List<App>): String {
        val out = JSONArray()
        for (a in list) out.put(JSONObject().put("label", a.label).put("package", a.packageName).put("component", a.component))
        return out.toString()
    }

    private fun parse(text: String): List<App> {
        val a = JSONArray(text)
        return List(a.length()) { a.getJSONObject(it).let { o -> App(o.getString("label"), o.getString("package"), o.getString("component")) } }
    }
}
