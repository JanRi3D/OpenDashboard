package me.ri3d.dashboard.live

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.rgb
import java.text.Collator
import java.util.concurrent.Executors

/**
 * The kinds of apps that every radio has. The first app of a kind gets the sign of the design instead of its own
 * picture. A second one keeps its picture, so that the two can be told apart.
 */
enum class Glyph(val icon: String, val light: Int, val dark: Int, private val words: List<String>, private vararg val packages: String) {
    AUTO(Icon.WHEEL, rgb(0x2B63BE), rgb(0x9CC3FF), listOf("openauto", "android auto"), "me.ri3d.openauto"),
    SETTINGS(Icon.GEAR, rgb(0x56636F), rgb(0xBCC8D3), listOf("settings", "einstellungen", "setup"), "com.android.settings"),
    MAPS(
        Icon.MAPS, rgb(0x1E8A57), rgb(0x7AD6A1), listOf("maps", "karten", "navigation", "navi", "gps"),
        "com.google.android.apps.maps",
    ),
    RADIO(Icon.RADIO_APP, rgb(0xB5661A), rgb(0xF5B26B), listOf("radio", "fm radio", "fm-radio", "dab", "dab+", "tuner")),
    PHONE(
        Icon.PHONE, rgb(0x2A8A3D), rgb(0x86DB93), listOf("phone", "telefon", "bt phone", "dialer", "bluetooth phone"),
        "com.android.dialer", "com.google.android.dialer",
    ),
    DASHCAM(Icon.DASHCAM, rgb(0xC2483B), rgb(0xF59A8F), listOf("dashcam", "dvr", "car dvr", "recorder", "usb camera", "kamera", "camera")),
    MUSIC(Icon.MUSIC, rgb(0xBD3F72), rgb(0xF29DBD), listOf("music", "musik", "music player", "audio"), "com.android.music"),
    PODCASTS(Icon.PODCASTS, rgb(0x7A52BF), rgb(0xC2AAF5), listOf("podcasts", "podcast")),
    AUDIOBOOKS(Icon.AUDIOBOOKS, rgb(0x94642A), rgb(0xE5BD8C), listOf("audiobooks", "hörbücher", "audiobook")),
    BLUETOOTH(Icon.BLUETOOTH_APP, rgb(0x2C68C6), rgb(0x8FBCFF), listOf("bluetooth", "bt", "bt music", "bluetooth music")),
    BROWSER(Icon.BROWSER, rgb(0x1F7D9C), rgb(0x82CFE8), listOf("browser", "internet", "web"), "com.android.browser"),
    EQUALISER(Icon.EQUALISER, rgb(0x1D8275), rgb(0x79D3C6), listOf("equaliser", "equalizer", "eq", "klang", "sound effects", "dsp")),
    FILES(
        Icon.FILES, rgb(0x8A6D12), rgb(0xE5CC75), listOf("files", "dateien", "file manager", "dateimanager", "explorer", "my files"),
        "com.android.documentsui", "com.google.android.documentsui",
    ),
    BUTTONS(Icon.BUTTONS, rgb(0x5560B0), rgb(0xB3BEF0), listOf("steering buttons", "steering", "lenkradtasten", "swc", "steering wheel", "key study")),
    VIDEO(Icon.VIDEO, rgb(0xBC4053), rgb(0xF0939F), listOf("video", "videos", "video player", "movies"));

    fun fits(packageName: String, label: String) = packageName in packages || label.trim().lowercase() in words

    companion object {
        fun of(packageName: String, label: String): Glyph? = entries.find { packageName in it.packages } ?: entries.find { it.fits(packageName, label) }
    }
}

/** The apps on this device. */
class Apps(private val context: Context, private val live: Live) {
    /** [id] is the component, written short: "com.android.music/.MusicActivity". */
    class App(val id: String, val label: String, val packageName: String, val glyph: Glyph?, val system: Boolean)

    /** In the order of the alphabet. Empty until they are read for the first time. */
    var all: List<App> = emptyList()
        private set
    private var byId: Map<String, App> = emptyMap()
    private val pictures = LruCache<String, Drawable>(160)
    private val asked = HashSet<String>()
    private val worker = Executors.newSingleThreadExecutor()

    operator fun get(id: String): App? = byId[id]

    fun ofPackage(name: String): App? = all.find { it.packageName == name }

    fun of(glyph: Glyph): App? = all.find { it.glyph == glyph }

    /** For the tests, which bring their own list. */
    fun show(apps: List<App>) {
        all = apps
        byId = apps.associateBy { it.id }
        live.changed()
    }

    fun start() {
        read()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = read()
        }, filter)
    }

    fun read() {
        worker.execute {
            try {
                val packages = context.packageManager
                val order = Collator.getInstance()
                val taken = HashSet<Glyph>()
                val found = packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    .map { Triple(it.activityInfo, it.loadLabel(packages).toString().trim(), it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0) }
                    .sortedWith(compareBy({ !it.third }, { it.second.length }))
                    .map { (activity, label, system) ->
                        val glyph = Glyph.of(activity.packageName, label)?.takeIf { taken.add(it) }
                        App(ComponentName(activity.packageName, activity.name).flattenToShortString(), label, activity.packageName, glyph, system)
                    }
                    .distinctBy { it.id }
                    .sortedWith { a, b -> order.compare(a.label, b.label) }
                live.post {
                    all = found
                    byId = found.associateBy { it.id }
                }
            } catch (e: RuntimeException) {
                // With very many apps the answer of Android can be too large. The next change of an app asks again.
                Log.write("Apps", "Reading the list failed", e)
            }
        }
    }

    /** The picture of an app, or null while it is being read. */
    fun picture(id: String): Drawable? {
        pictures[id]?.let { return it }
        if (asked.add(id)) worker.execute {
            val picture = try {
                context.packageManager.getActivityIcon(ComponentName.unflattenFromString(id)!!)
            } catch (e: Exception) {
                Log.write("Apps", "No picture for $id", e)
                context.packageManager.defaultActivityIcon
            }
            live.post { pictures.put(id, picture) }
        }
        return null
    }

    fun intent(id: String): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName.unflattenFromString(id))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    companion object {
        fun packageUri(name: String): Uri = Uri.fromParts("package", name, null)
    }
}
