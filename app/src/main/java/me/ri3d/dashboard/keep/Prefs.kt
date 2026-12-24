package me.ri3d.dashboard.keep

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** How the home screen is arranged. */
enum class Layout { ALL, LARGE, SCALE, ROUND }

enum class Tint { AMBER, MINT, BLUE }

/** The places of the home screen that can show something else. */
enum class Slot(val key: String) {
    SKY("sky"), GO("go"), UPPER("a"), LEFT("b"), RIGHT("m"), SIDE("e"), BAR_LEFT("c"), BAR_RIGHT("d"),
    APP1("p0"), APP2("p1"), APP3("p2"), APP4("p3"), APP5("p4");

    val isApp get() = ordinal >= APP1.ordinal

    companion object {
        val APPS = listOf(APP1, APP2, APP3, APP4, APP5)
    }
}

/**
 * Everything the user has chosen. Some of it holds for the car, the rest belongs to the profile in use:
 * its keys start with the number of the profile.
 */
class Prefs(context: Context) : SharedPreferences.OnSharedPreferenceChangeListener {
    /** Not "dashboard": version 1 kept its own settings there, and an update leaves them behind. */
    val store: SharedPreferences = context.getSharedPreferences("opendashboard", Context.MODE_PRIVATE)

    /** Hears that something was chosen. */
    var changed: () -> Unit = {}

    /** Goes up with every change. The settings are read dozens of times for every picture, so what was read is kept until then. */
    private var edition = 0

    /**
     * Android only holds on to a listener as long as somebody else does. So it is this object, which the whole app uses:
     * a listener in a field that nobody reads would be thrown out with the field when the app is shrunk.
     */
    init {
        store.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(store: SharedPreferences, key: String?) {
        edition++
        changed()
    }

    // For everyone.
    /** "en", "de", or empty for the language of Android. */
    var language by text("language", "")
    var fullScreen by flag("fullScreen", true)
    var calm by flag("calm", false)
    var startAuto by flag("startAuto", false)
    var resumeMusic by flag("resumeMusic", false)
    var showMusic by flag("showMusic", true)
    var showPhone by flag("showPhone", true)
    var welcomed by flag("welcomed", false)
    /** The app that was started last, for the main button. */
    var lastApp by text("lastApp", "")

    var weatherPlace by text("weather.place", "")
    var weatherLand by text("weather.land", "")
    var weatherLat by text("weather.lat", "")
    var weatherLon by text("weather.lon", "")
    var weatherShown by flag("weather.shown", true)

    /** The car, read through the radio. */
    var radioCar by flag("car.radio", false)
    /** The address of an OBD adapter: "bt:<address>" or "ip:<host>:<port>". */
    var obd by text("car.obd", "")
    var obdName by text("car.obd.name", "")
    var gps by flag("car.gps", false)
    /** Which source may answer first where both know a value. */
    var radioFirst by flag("car.radioFirst", true)
    /** Allows to change something in the car, after the question of the first time. */
    var mayChange by flag("car.mayChange", false)

    var profile by number("profile", 0)
    /** The numbers of all profiles, in their order. */
    var profiles: List<Int>
        get() = store.getString("profiles", "0")!!.split(',').mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(0) }
        set(value) = put("profiles", value.joinToString(","))

    // Of the profile.
    var profileName by text("name", "", own = true)
    /** "dawn", "day", "dusk", "night", or empty to follow the hour. */
    var hour by text("hour", "", own = true)
    private var layoutName by text("layout", "", own = true)
    private var tintName by text("tint", "", own = true)
    /** The file of the theme, or empty for the built-in one. */
    var theme by text("theme", "", own = true)
    var parkedClock by flag("parkedClock", true, own = true)
    var hours24 by flag("hours24", true, own = true)
    var miles by flag("miles", false, own = true)
    var fahrenheit by flag("fahrenheit", false, own = true)

    /** What the theme brings along where the profile has not chosen itself. */
    var fallbackLayout = Layout.ALL
    var fallbackTint = Tint.AMBER
    var fallbackSlots: Map<Slot, String> = emptyMap()

    var layout: Layout
        get() = Layout.entries.find { it.name == layoutName } ?: fallbackLayout
        set(value) {
            layoutName = value.name
        }

    var tint: Tint
        get() = Tint.entries.find { it.name == tintName } ?: fallbackTint
        set(value) {
            tintName = value.name
        }

    fun forgetLook() {
        layoutName = ""
        tintName = ""
    }

    /** What stands in a place, or null as long as nobody has chosen. */
    fun slot(slot: Slot): String? {
        if (slotsOf != edition) {
            for (one in Slot.entries) slots[one.ordinal] = store.getString(own("slot.${one.key}"), null)
            slotsOf = edition
        }
        return slots[slot.ordinal] ?: fallbackSlots[slot]
    }

    private val slots = arrayOfNulls<String>(Slot.entries.size)
    private var slotsOf = -1

    fun slot(slot: Slot, value: String?) = put(own("slot.${slot.key}"), value)

    /** A name or a picture the user gave an app. */
    fun appName(app: String): String? = store.getString(own("app.$app"), null)

    fun appName(app: String, name: String?) = put(own("app.$app"), name)

    /** A switch without a place of its own in this class, such as "may this value come from the adapter". */
    fun on(key: String, default: Boolean): Boolean = store.getBoolean(key, default)

    fun turn(key: String, on: Boolean) = store.edit().putBoolean(key, on).apply()

    fun put(key: String, value: String?) {
        store.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }

    fun own(key: String, profile: Int = this.profile) = "$profile.$key"

    /** All keys and values of a profile, without its number. */
    fun ofProfile(profile: Int): Map<String, Any> = store.all.entries
        .filter { it.key.startsWith("$profile.") && it.value != null }
        .associate { it.key.substringAfter('.') to it.value!! }

    fun removeProfile(profile: Int) {
        val edit = store.edit()
        for (key in store.all.keys) if (key.startsWith("$profile.")) edit.remove(key)
        edit.apply()
        profiles = profiles - profile
        if (this.profile == profile) this.profile = profiles.first()
    }

    fun putAll(values: Map<String, Any>, prefix: String = "") {
        val edit = store.edit()
        for ((key, value) in values) when (value) {
            is Boolean -> edit.putBoolean(prefix + key, value)
            is Number -> edit.putInt(prefix + key, value.toInt())
            is String -> edit.putString(prefix + key, value)
        }
        edit.apply()
    }

    private fun flag(key: String, default: Boolean, own: Boolean = false) = Entry(key, own, { store.getBoolean(it, default) }) { k, v ->
        store.edit().putBoolean(k, v).apply()
    }

    private fun text(key: String, default: String, own: Boolean = false) = Entry(key, own, { store.getString(it, default)!! }) { k, v ->
        store.edit().putString(k, v).apply()
    }

    private fun number(key: String, default: Int) = Entry(key, false, { store.getInt(it, default) }) { k, v ->
        store.edit().putInt(k, v).apply()
    }

    private inner class Entry<T>(
        private val key: String,
        private val ofProfile: Boolean,
        private val read: (String) -> T,
        private val write: (String, T) -> Unit,
    ) : ReadWriteProperty<Prefs, T> {
        private val name get() = if (ofProfile) own(key) else key
        private var value: T? = null
        private var of = -1

        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: Prefs, property: KProperty<*>): T {
            if (of != edition) {
                value = read(name)
                of = edition
            }
            return value as T
        }

        override fun setValue(thisRef: Prefs, property: KProperty<*>, value: T) = write(name, value)
    }
}
