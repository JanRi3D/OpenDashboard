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
        store.setList("apps.all", ItemList(apps.map { item(it, p) }))
        store.setList("apps.favorites", ItemList(p.favorites.mapNotNull { find(it) }.map { item(it, p) }))
        for ((place, name) in p.places) {
            val app = find(name)
            if (app == null) store.setMissing("slot.$place", Status.UNAVAILABLE) else store.setRecord("slot.$place", item(app, p))
        }
        changed()
    }

    /** A place was emptied. */
    fun emptied(place: String) = store.setMissing("slot.$place", Status.UNAVAILABLE)

    private fun item(a: App, p: Profile) = Item(
        mapOf(
            "assigned" to true, "label" to a.label, "package" to a.packageName, "icon" to pictures.icon(a.component),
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
