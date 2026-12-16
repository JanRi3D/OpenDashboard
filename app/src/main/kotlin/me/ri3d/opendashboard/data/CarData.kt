package me.ri3d.opendashboard.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.readUpTo
import me.ri3d.opendashboard.platform.writeSafely
import me.ri3d.opendashboard.provider.Contract
import me.ri3d.opendashboard.provider.Language
import me.ri3d.opendashboard.provider.Result
import me.ri3d.opendashboard.provider.Signer
import me.ri3d.opendashboard.provider.State
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import java.io.File
import java.util.concurrent.Executor

/**
 * Car data from sources outside the launcher's core (ADR 0025, 0027). The launcher knows nothing about any car: it
 * finds what offers data, in this app or in others, connects the sources the user chose, and checks what they say.
 * Without any of them everything else works.
 *
 * For the main thread.
 */
class CarData(private val context: Context, private val store: DataStore, private val worker: Executor, val text: CarText, private val changed: () -> Unit) {
    /** One source of car data. An app can have several. */
    class Found(
        val component: ComponentName,
        val label: String,
        val about: String,
        val signer: String,
        /** Null if it cannot be used; then [fault] says why. */
        val offers: ProviderDescription?,
        val fault: String?,
        /** Its own settings page. */
        val settings: String?,
        /** It came with the launcher, and needs nobody's permission but the user's. */
        val builtIn: Boolean,
        /** The language the launcher spoke when it was found, and speaks with it. */
        val language: String,
    ) {
        val id: String get() = component.flattenToShortString()
    }

    /** A source the user connected, while the launcher runs. */
    inner class Connected internal constructor(val found: Found) : ProviderLink.Host {
        internal val source = CarSources.Source(found.id, found.offers!!)
        internal val link = ProviderLink(context, found.component, found.language, found.offers!!.keys.keys, main, this)

        /** One of [State], or [REFUSED], [FLOODED], [LOST]. */
        var state = State.CONNECTING
            private set
        var words = ""
            private set

        fun statusOf(key: String): Int = source.statusOf(key, SystemClock.elapsedRealtime())

        fun reading(key: String): Reading? = source.reading(key)

        private fun now(state: Int, words: String = "") {
            this.state = state
            this.words = words
            told()
        }

        override fun onLinked() {
            sources.linked(source, SystemClock.elapsedRealtime())
            now(State.CONNECTING)
        }

        override fun onValues(values: Map<String, RawValue>) {
            sources.receive(source, values, SystemClock.elapsedRealtime())
            told()
        }

        override fun onLost() {
            sources.lost(source)
            now(LOST)
        }

        override fun onRefused() {
            sources.refused(source, SystemClock.elapsedRealtime())
            now(REFUSED)
        }

        override fun onFlood() {
            sources.lost(source)
            now(FLOODED)
        }

        override fun onState(state: Int, text: String) = now(if (state in State.READY..State.FAILED) state else State.FAILED, text)

        override fun onResult(call: Int, result: Int, text: String) {
            calls.remove(call)?.invoke(result, text)
        }
    }

    /** A command on its way to a source. */
    class Command(val source: Connected, val offer: OfferedCommand, val number: Double, val text: String?)

    private val main = Handler(Looper.getMainLooper())
    private val file = File(context.filesDir, "car.json")
    private val settings = file.readSafely { CarSettings.parse(String(it, Charsets.UTF_8)) } ?: CarSettings()
    private val sources = CarSources(store)

    /** Everything on this device that offers car data; null until it has been looked for. */
    var found: List<Found>? = null
        private set

    /** The sources in use, in the user's order. */
    var connected: List<Connected> = emptyList()
        private set

    /** Told about news of any kind, for the launcher's own pages. */
    var watcher: (() -> Unit)? = null

    private var running = false
    private var visible: Set<String> = emptySet()
    private var others: Set<String> = emptySet()

    /** The source whose values are being looked at one by one, by its id. */
    private var examined: String? = null

    /** The source's own page with its settings. */
    fun settings(found: Found): Intent? = found.settings?.let { Intent().setClassName(found.component.packageName, it).putExtra(Contract.EXTRA_LANGUAGE, found.language) }

    // ---------------------------------------------------------------- coming and going

    private val rest = Runnable { for (c in connected) c.link.close() }

    fun start() {
        if (running) return
        running = true
        main.removeCallbacks(rest)
        publishPicked()
        want()
        for (c in connected) c.link.open()
        write()
        refresh()
    }

    /** Nobody looks. The sources rest at once and are let go a little later: many leave the launcher only for a moment. */
    fun stop() {
        running = false
        main.removeCallbacks(aging)
        want()
        main.postDelayed(rest, REST_MILLIS)
    }

    /** Looks for sources. Also needed after an app was installed, updated or removed, and in another language. */
    fun refresh() {
        val language = text.language()
        worker.execute {
            val now = look(language)
            main.post {
                found = now
                connect()
                watcher?.invoke()
            }
        }
    }

    /** The user may have chosen another language. */
    fun speak() {
        if (found.orEmpty().any { it.language != text.language() }) refresh()
    }

    private fun look(language: String): List<Found> {
        val manager = context.packageManager
        // What is built in speaks the launcher's language; other apps speak Android's.
        val own = Language.resources(context, language) ?: context.resources
        return manager.queryIntentServices(Intent(Contract.ACTION_PROVIDE), PackageManager.GET_META_DATA).mapNotNull { r ->
            val s: ServiceInfo = r.serviceInfo ?: return@mapNotNull null
            val builtIn = s.packageName == context.packageName
            val signer = if (builtIn) "" else Signer.of(context, s.packageName) ?: return@mapNotNull null
            var fault: String? = null
            val offers = try {
                val bytes = manager.getResourcesForApplication(s.packageName).openRawResource(s.metaData.getInt(Contract.META_DESCRIPTION)).use { it.readUpTo(ProviderDescription.MAX_SIZE) }
                ProviderDescription.parse(String(bytes!!, Charsets.UTF_8))
            } catch (e: Exception) {
                // Whatever another app has put there, it must not end the launcher.
                fault = e.message ?: e.toString()
                Log.w(TAG, "${s.packageName} offers car data but does not describe it properly", e)
                null
            }
            val label = if (builtIn) own.getString(s.labelRes) else r.loadLabel(manager).toString()
            val about = if (s.descriptionRes == 0) "" else if (builtIn) own.getString(s.descriptionRes) else manager.getText(s.packageName, s.descriptionRes, s.applicationInfo)?.toString().orEmpty()
            Found(
                ComponentName(s.packageName, s.name), CarSources.plain(label, 80), CarSources.plain(about, 200), signer, offers, fault,
                s.metaData?.getString(Contract.META_SETTINGS), builtIn, language,
            )
        }.sortedWith(compareBy({ !it.builtIn }, { it.label.lowercase() }))
    }

    /** Makes [connected] what the user chose, as far as it is on this device and still the same app. */
    private fun connect() {
        val here = found ?: return
        val next = settings.sources.mapNotNull { chosen ->
            val f = here.firstOrNull { it.id == chosen.id }
            // Signed by somebody else it is another app, whatever its name.
            if (f?.offers == null || f.signer != chosen.signer) return@mapNotNull null
            connected.firstOrNull { it.found.id == f.id && it.found.language == f.language && it.source.offers.keys.keys == f.offers.keys.keys && it.source.offers.commands.keys == f.offers.commands.keys } ?: Connected(f)
        }
        for (c in connected) if (c !in next) c.link.close()
        connected = next
        sources.use(connected.map { it.source }, SystemClock.elapsedRealtime())
        want()
        if (running) for (c in connected) c.link.open()
        told()
    }

    private fun keep() {
        val bytes = settings.toJson().toByteArray()
        worker.execute { file.writeSafely(bytes) }
    }

    /** The user said yes, here and, if it is another app, there. */
    fun connect(found: Found) {
        settings.connect(found.id, found.signer)
        keep()
        // It may have been refused before; then it gets a new start.
        connected.firstOrNull { it.found.id == found.id }?.let { c ->
            c.link.close()
            connected = connected - c
        }
        connect()
    }

    fun disconnect(id: String) {
        settings.disconnect(id)
        keep()
        connect()
    }

    fun prefer(id: String) {
        settings.prefer(id)
        keep()
        connect()
    }

    // ---------------------------------------------------------------- what is wanted

    /** [visible] is on the screen, [others] on other pages of the theme: those are there when their page opens. */
    fun show(visible: Collection<String>, others: Collection<String>) {
        this.visible = visible.toSet()
        this.others = others.toSet()
        want()
    }

    /** Asks one source for everything it has, to look at it. */
    fun examine(id: String?) {
        if (examined == id) return
        examined = id
        want()
    }

    fun isPicked(key: String): Boolean = key in settings.picked

    /** Puts a value on the dashboard, wherever the theme shows such values, or takes it away. */
    fun pick(key: String) {
        if (!settings.picked.remove(key)) settings.picked.add(key)
        keep()
        want()
        told()
    }

    private fun want() {
        val visible = if (PICKED in visible) visible + settings.picked else visible
        val others = if (PICKED in others) others + settings.picked else others
        for (c in connected) {
            val offers = c.source.offers.keys
            if (!running) {
                c.link.want(emptyMap(), emptySet())
                continue
            }
            val quick = if (c.found.id == examined) offers.keys else visible
            val keys = offers.filterKeys { it in quick || it in others || it in ALWAYS }
            c.link.want(keys, keys.keys.filterTo(HashSet()) { it !in quick })
        }
    }

    // ---------------------------------------------------------------- values

    private val aging = Runnable { told() }

    private fun told() {
        write()
        if (running && !pickedSoon) {
            pickedSoon = true
            main.postDelayed(publish, PICKED_MILLIS)
        }
        changed()
        watcher?.invoke()
    }

    private var pickedSoon = false
    private var pickedTexts: List<Pair<String, String>> = emptyList()

    /** Nobody reads faster than that, and every time it is a new list. */
    private val publish = Runnable {
        pickedSoon = false
        if (publishPicked()) changed()
    }

    private fun publishPicked(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val next = settings.picked.mapNotNull { key ->
            val source = sources.best(key, now) ?: return@mapNotNull null
            val offer = source.offers.keys.getValue(key)
            text.label(offer.label) to text.value(source.statusOf(key, now), offer, source.reading(key))
        }
        if (next == pickedTexts && store.statusOf(PICKED) == Status.OK) return false
        pickedTexts = next
        store.setList(PICKED, ItemList(next.map { Item(mapOf("label" to it.first, "value" to it.second)) }))
        return true
    }

    private fun write() {
        main.removeCallbacks(aging)
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        val next = sources.write(now)
        if (next != Long.MAX_VALUE) main.postDelayed(aging, (next - now).coerceIn(50L, 60_000L))
    }

    /** True if the car is known to be moving. Not knowing is not the same as standing still. */
    val moving: Boolean
        get() = connected.any { c ->
            SPEED in c.source.offers.keys && c.statusOf(SPEED) == Status.OK && (c.reading(SPEED)?.number ?: 0.0) > WALKING
        }

    // ---------------------------------------------------------------- commands

    private val calls = HashMap<Int, (Int, String) -> Unit>()
    private var call = 0

    /** The command that waits for the user's permission. */
    var asking: Command? = null

    /** Null if no source offers it. Throws an [IllegalArgumentException] if [value] does not fit. */
    fun command(key: String, value: Any?): Command? {
        for (c in connected) {
            val offer = c.source.offers.commands[key] ?: continue
            return when (offer.kind) {
                Kind.NONE -> Command(c, offer, 0.0, null)
                Kind.TEXT -> Command(c, offer, 0.0, CarSources.plain(value?.toString() ?: throw IllegalArgumentException("A text is needed"), 200))
                Kind.BOOL -> Command(c, offer, if (truth(value)) 1.0 else 0.0, null)
                else -> {
                    val number = value as? Double ?: (value as? String)?.replace(',', '.')?.toDoubleOrNull()
                    require(number != null && number >= offer.min && number <= offer.max) { "$value is not between ${offer.min} and ${offer.max}" }
                    Command(c, offer, number, null)
                }
            }
        }
        return null
    }

    private fun truth(value: Any?): Boolean = when (value) {
        true, "true" -> true
        false, "false" -> false
        else -> throw IllegalArgumentException("true or false is needed")
    }

    /** [theme] is the theme's file, or empty for the one inside the app. */
    fun approves(theme: String, command: Command): Boolean = settings.approves(theme, command.source.found.id)

    fun approve(theme: String, command: Command) {
        settings.approve(theme, command.source.found.id)
        keep()
    }

    /** [answer] gets one of [Result] and a sentence, once. */
    fun send(command: Command, answer: (Int, String) -> Unit) {
        val id = ++call
        calls[id] = answer
        if (!command.source.link.invoke(id, command.offer, command.number, command.text)) {
            calls.remove(id)
            answer(Result.FAILED, "")
            return
        }
        main.postDelayed({ calls.remove(id)?.invoke(Result.FAILED, "") }, ANSWER_MILLIS)
    }

    companion object {
        private const val TAG = "OpenDashboard"
        private const val REST_MILLIS = 90_000L
        private const val ANSWER_MILLIS = 8_000L
        private const val PICKED_MILLIS = 400L
        private const val SPEED = "vehicle.speed"
        private const val PICKED = "signals.picked"

        /** Metres per second, about 5 km/h. Below it a position sensor invents movement. */
        private const val WALKING = 1.5

        /** Wanted whatever the theme shows: the launcher itself looks at these. */
        private val ALWAYS = setOf(SPEED, "vehicle.warnings")

        const val REFUSED = 10
        const val FLOODED = 11
        const val LOST = 12
    }
}
