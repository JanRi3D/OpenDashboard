package me.ri3d.opendashboard.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything the user chose. Themes are never changed; what belongs to one theme is kept under that theme's id,
 * so it is still there when the user comes back to it.
 */
class Profile {
    /** What the user changed about one theme. */
    class ForTheme {
        /** Palette ids; null leaves the choice to the theme. */
        var day: String? = null
        var night: String? = null

        /** Option id to choice id. */
        val options = LinkedHashMap<String, String>()

        /** Slot id to its content: the name of a module, or nothing for an empty slot. */
        val slots = LinkedHashMap<String, String>()
    }

    /** Several apps behind one place. */
    class Folder(var label: String, val apps: ArrayList<String> = ArrayList())

    /** Something inside an app that the app offered as a shortcut. [icon] is a picture of the [PictureStore]. */
    class Shortcut(val label: String, val intent: String, val icon: String?)

    /** A name and a picture the user gave an app. Null leaves it as the app brings it. */
    class Look(val label: String?, val icon: String?)

    /** Where the weather is wanted for. */
    class Spot(val name: String, val latitude: Double, val longitude: Double)

    /** The id of the theme this profile was last used with; null for one that never was in use. */
    var theme: String? = null

    /** `auto`, `day` or `night`. */
    var mode = "auto"
    var clock24 = true
    var miles = false
    var fahrenheit = false

    /** `auto` follows the system; otherwise `en` or `de`. */
    var language = "auto"
    var reduceMotion = false
    var fullscreen = true

    /** The scenario of invented data, or null. */
    var demo: String? = null

    /** Null as long as the user has not asked for weather. */
    var weather: Spot? = null

    /**
     * Place of a theme, as in `app('home.1')`, to what is in it: a package name, or [FOLDER] or [SHORTCUT] with a
     * number. Shared by all themes that use the same names.
     */
    val places = LinkedHashMap<String, String>()

    /** Package names. */
    val favorites = ArrayList<String>()

    /** Number to folder and shortcut. */
    val folders = LinkedHashMap<String, Folder>()
    val shortcuts = LinkedHashMap<String, Shortcut>()

    /** Package name to what the user changed about it. */
    val looks = LinkedHashMap<String, Look>()

    private val themes = LinkedHashMap<String, ForTheme>()

    /** A number no folder or shortcut has. */
    fun free(taken: Map<String, *>): String = generateSequence(1) { it + 1 }.first { it.toString() !in taken }.toString()

    /** Puts something into a place, or nothing, and drops a folder or shortcut that is then nowhere. */
    fun put(place: String, content: String?) {
        if (content == null) places.remove(place) else places[place] = content
        folders.keys.retainAll { FOLDER + it in places.values }
        shortcuts.keys.retainAll { SHORTCUT + it in places.values }
    }

    /** The pictures this profile needs. */
    val pictures: Set<String> get() = (looks.values.mapNotNull { it.icon } + shortcuts.values.mapNotNull { it.icon }).toSet()

    fun forTheme(id: String): ForTheme = themes.getOrPut(id) { ForTheme() }

    fun forget(themeId: String) {
        themes.remove(themeId)
    }

    fun toJson(): String {
        val o = JSONObject()
        o.put("version", 1)
        theme?.let { o.put("theme", it) }
        o.put("mode", mode)
        o.put("clock24", clock24)
        o.put("miles", miles)
        o.put("fahrenheit", fahrenheit)
        o.put("language", language)
        o.put("reduceMotion", reduceMotion)
        o.put("fullscreen", fullscreen)
        demo?.let { o.put("demo", it) }
        o.put("places", map(places))
        o.put("favorites", JSONArray(favorites))
        weather?.let { o.put("weather", JSONObject().put("name", it.name).put("latitude", it.latitude).put("longitude", it.longitude)) }
        if (folders.isNotEmpty()) o.put("folders", each(folders) { JSONObject().put("label", it.label).put("apps", JSONArray(it.apps)) })
        if (shortcuts.isNotEmpty()) o.put("shortcuts", each(shortcuts) { JSONObject().put("label", it.label).put("intent", it.intent).putOpt("icon", it.icon) })
        if (looks.isNotEmpty()) o.put("looks", each(looks) { JSONObject().putOpt("label", it.label).putOpt("icon", it.icon) })
        val t = JSONObject()
        for ((id, p) in themes) {
            val e = JSONObject()
            p.day?.let { e.put("day", it) }
            p.night?.let { e.put("night", it) }
            e.put("options", map(p.options))
            e.put("slots", map(p.slots))
            t.put(id, e)
        }
        o.put("themes", t)
        return o.toString(2)
    }

    private fun map(m: Map<String, String>): JSONObject {
        val o = JSONObject()
        for ((k, v) in m) o.put(k, v)
        return o
    }

    private fun <T> each(m: Map<String, T>, write: (T) -> JSONObject): JSONObject {
        val o = JSONObject()
        for ((k, v) in m) o.put(k, write(v))
        return o
    }

    companion object {
        /** What the content of a place starts with if it is not an app. Package names have no colon. */
        const val FOLDER = "folder:"
        const val SHORTCUT = "shortcut:"

        /** Throws if [text] is not a profile. What is missing or unknown keeps its default. */
        fun parse(text: String): Profile = outsideJson { read(JSONObject(text)) }

        private fun read(o: JSONObject): Profile {
            val p = Profile()
            p.mode = o.optString("mode", p.mode).takeIf { it == "day" || it == "night" } ?: "auto"
            p.clock24 = o.optBoolean("clock24", p.clock24)
            p.miles = o.optBoolean("miles", p.miles)
            p.fahrenheit = o.optBoolean("fahrenheit", p.fahrenheit)
            p.language = o.optString("language", p.language).takeIf { it == "en" || it == "de" } ?: "auto"
            p.reduceMotion = o.optBoolean("reduceMotion", p.reduceMotion)
            p.fullscreen = o.optBoolean("fullscreen", p.fullscreen)
            p.demo = text(o, "demo")
            read(o.optJSONObject("places"), p.places)
            o.optJSONArray("favorites")?.let { for (i in 0 until it.length()) p.favorites.add(it.optString(i)) }
            p.theme = text(o, "theme")
            o.optJSONObject("weather")?.let {
                val spot = Spot(it.optString("name"), it.optDouble("latitude"), it.optDouble("longitude"))
                if (spot.latitude in -90.0..90.0 && spot.longitude in -180.0..180.0) p.weather = spot
            }
            each(o.optJSONObject("folders")) { id, e ->
                val apps = e.optJSONArray("apps")
                p.folders[id] = Folder(e.optString("label"), List(apps?.length() ?: 0) { apps!!.optString(it) }.filterTo(ArrayList()) { it.isNotEmpty() })
            }
            each(o.optJSONObject("shortcuts")) { id, e -> p.shortcuts[id] = Shortcut(e.optString("label"), e.optString("intent"), picture(e)) }
            each(o.optJSONObject("looks")) { id, e -> p.looks[id] = Look(text(e, "label"), picture(e)) }
            val t = o.optJSONObject("themes")
            if (t != null) {
                for (id in t.keys()) {
                    val e = t.optJSONObject(id) ?: continue
                    val f = p.forTheme(id)
                    f.day = text(e, "day")
                    f.night = text(e, "night")
                    read(e.optJSONObject("options"), f.options)
                    read(e.optJSONObject("slots"), f.slots)
                }
            }
            return p
        }

        private fun text(o: JSONObject, key: String): String? = if (o.has(key)) o.optString(key).ifEmpty { null } else null

        /** A name of a picture, and nothing that leads elsewhere. */
        private fun picture(o: JSONObject): String? = text(o, "icon")?.takeIf { PictureStore.isName(it) }

        private inline fun each(o: JSONObject?, take: (String, JSONObject) -> Unit) {
            if (o != null) for (k in o.keys()) o.optJSONObject(k)?.let { take(k, it) }
        }

        private fun read(o: JSONObject?, into: MutableMap<String, String>) {
            if (o != null) for (k in o.keys()) into[k] = o.optString(k)
        }
    }
}
