package me.ri3d.dashboard.keep

import android.util.Base64
import me.ri3d.dashboard.App
import me.ri3d.dashboard.keep.Things.Companion.strings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What is in a backup, before it is used. */
class Backup(val at: Long, val profiles: List<JSONObject>, val themes: List<String>, val weather: JSONObject) {
    /** The names of the profiles; one without a name is the first, "Everyday". */
    val names: List<String> get() = profiles.map { it.getJSONObject("values").optString("name") }

    fun themeNames(): List<String> = themes.mapNotNull {
        try {
            Theme.read(it, "").name
        } catch (e: Theme.Unfit) {
            null
        }
    }

    companion object {
        const val END = ".odbackup"
        private const val MARK = "odbackup"

        /** Puts profiles, pictures, themes and the place of the weather into one text. */
        fun write(app: App): String {
            val prefs = app.prefs
            val profiles = JSONArray()
            for (profile in prefs.profiles) {
                val pictures = JSONObject()
                for (file in app.things.folderOfProfile(profile).listFiles().orEmpty()) {
                    pictures.put(file.name, Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
                }
                profiles.put(JSONObject().put("values", JSONObject(prefs.ofProfile(profile))).put("pictures", pictures))
            }
            val weather = prefs.store.all.filterKeys { it.startsWith("weather.") }
            return JSONObject().put(MARK, 1).put("at", app.live.clock()).put("profiles", profiles)
                .put("themes", JSONArray(app.themes.texts())).put("weather", JSONObject(weather)).toString()
        }

        /** Throws when the text is something else. */
        fun read(text: String): Backup {
            val json = JSONObject(text)
            require(json.optInt(MARK) == 1) { "Not a backup for this version" }
            val list = json.getJSONArray("profiles")
            val profiles = (0 until list.length()).map { list.getJSONObject(it) }
            require(profiles.isNotEmpty()) { "No profile in it" }
            for (profile in profiles) profile.getJSONObject("values")
            return Backup(json.getLong("at"), profiles, json.getJSONArray("themes").strings(), json.optJSONObject("weather") ?: JSONObject())
        }

        /** Replaces the profiles by those of the backup. Themes are added, none is removed. */
        fun restore(app: App, backup: Backup) {
            val prefs = app.prefs
            val old = prefs.profiles
            val first = (old.maxOrNull() ?: 0) + 1
            // The new ones are complete before the old ones go, so that nothing is lost halfway.
            val fresh = backup.profiles.mapIndexed { i, profile ->
                val number = first + i
                prefs.putAll(profile.getJSONObject("values").asMap(), "$number.")
                val pictures = profile.optJSONObject("pictures") ?: JSONObject()
                val folder = app.things.folderOfProfile(number)
                for (name in pictures.keys()) {
                    // A name with a way in it could write somewhere else.
                    if (File(name).name != name) continue
                    folder.mkdirs()
                    File(folder, name).writeBytes(Base64.decode(pictures.getString(name), Base64.DEFAULT))
                }
                number
            }
            for (theme in backup.themes) try {
                app.themes.keep(theme)
            } catch (e: Theme.Unfit) {
                Log.write("Backup", "Left a theme out", e)
            }
            prefs.putAll(backup.weather.asMap().filterKeys { it.startsWith("weather.") })
            prefs.profiles = old + fresh
            prefs.profile = fresh.first()
            for (profile in old) {
                app.things.folderOfProfile(profile).deleteRecursively()
                prefs.removeProfile(profile)
            }
            app.things.forgetPictures()
            app.themes.use()
        }

        private fun JSONObject.asMap(): Map<String, Any> = keys().asSequence().associateWith { get(it) }
    }
}
