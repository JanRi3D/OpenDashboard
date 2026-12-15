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

    /** Place of a theme to package name, as in `app('home.1')`. Shared by all themes that use the same names. */
    val places = LinkedHashMap<String, String>()

    /** Package names. */
    val favorites = ArrayList<String>()

    private val themes = LinkedHashMap<String, ForTheme>()

    fun forTheme(id: String): ForTheme = themes.getOrPut(id) { ForTheme() }

    fun forget(themeId: String) {
        themes.remove(themeId)
    }

    fun toJson(): String {
        val o = JSONObject()
        o.put("version", 1)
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

    companion object {
        /** Throws if [text] is not a profile. What is missing or unknown keeps its default. */
        fun parse(text: String): Profile {
            val o = JSONObject(text)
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

        private fun read(o: JSONObject?, into: MutableMap<String, String>) {
            if (o != null) for (k in o.keys()) into[k] = o.optString(k)
        }
    }
}
