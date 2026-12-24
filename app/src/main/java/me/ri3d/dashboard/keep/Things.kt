package me.ri3d.dashboard.keep

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import me.ri3d.dashboard.live.Glyph
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * What can stand in a place for apps, besides a single app: folders, and links to something inside an app.
 * A place holds a short text: "app:<component>", "folder:<number>" or "link:<number>".
 */
class Things(private val context: Context, private val prefs: Prefs) {
    class Folder(val id: Int, val name: String, val apps: List<String>)
    class Link(val id: Int, val name: String, val intent: Intent, val packageName: String)

    fun folders(): List<Folder> = read("folders") {
        Folder(it.getInt("id"), it.getString("name"), it.getJSONArray("apps").strings())
    }

    fun folder(id: Int): Folder? = folders().find { it.id == id }

    /** Writes a folder; one without a number gets the next free one. */
    fun keep(folder: Folder): Folder {
        val others = folders().filter { it.id != folder.id }
        val kept = if (folder.id > 0) folder else Folder((others.maxOfOrNull { it.id } ?: 0) + 1, folder.name, folder.apps)
        write("folders", (others + kept).sortedBy { it.id }) {
            JSONObject().put("id", it.id).put("name", it.name).put("apps", JSONArray(it.apps))
        }
        return kept
    }

    fun removeFolder(id: Int) {
        write("folders", folders().filter { it.id != id }) {
            JSONObject().put("id", it.id).put("name", it.name).put("apps", JSONArray(it.apps))
        }
        emptySlots("folder:$id")
    }

    fun links(): List<Link> = read("links") {
        Link(it.getInt("id"), it.getString("name"), Intent.parseUri(it.getString("intent"), 0), it.optString("package"))
    }

    fun link(id: Int): Link? = links().find { it.id == id }

    fun keepLink(name: String, intent: Intent, packageName: String, picture: Bitmap?): Int {
        val links = links()
        val id = (links.maxOfOrNull { it.id } ?: 0) + 1
        write("links", links + Link(id, name, intent, packageName)) {
            JSONObject().put("id", it.id).put("name", it.name).put("package", it.packageName)
                .put("intent", it.intent.toUri(Intent.URI_INTENT_SCHEME))
        }
        if (picture != null) keepPicture("link:$id", picture)
        return id
    }

    /** Leaves every place empty that holds [thing]. */
    fun emptySlots(thing: String) {
        for (slot in Slot.APPS) if (prefs.slot(slot) == thing) prefs.slot(slot, "")
    }

    // ---- Pictures the user has chosen

    private val pictures = HashMap<String, Bitmap?>()

    fun folderOfProfile(profile: Int = prefs.profile) = File(context.filesDir, "profile$profile")

    private fun file(thing: String) = File(folderOfProfile(), thing.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".png")

    fun picture(thing: String): Bitmap? = pictures.getOrPut("${prefs.profile}/$thing") {
        file(thing).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    }

    fun keepPicture(thing: String, picture: Bitmap?) {
        val file = file(thing)
        if (picture == null) file.delete() else {
            file.parentFile?.mkdirs()
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        pictures.clear()
    }

    fun forgetPictures() = pictures.clear()

    // ---- JSON

    /** What was read last, with its text. The bar asks at every picture. */
    private val known = HashMap<String, Pair<String, List<Any>>>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> read(key: String, item: (JSONObject) -> T): List<T> {
        val text = prefs.store.getString(prefs.own(key), null) ?: return emptyList()
        known[key]?.let { if (it.first == text) return it.second as List<T> }
        return parsed(key, text, item).also { known[key] = text to it }
    }

    private fun <T : Any> parsed(key: String, text: String, item: (JSONObject) -> T): List<T> {
        return try {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { i ->
                try {
                    item(array.getJSONObject(i))
                } catch (e: Exception) {
                    Log.write("Things", "Skipped one of $key", e)
                    null
                }
            }
        } catch (e: JSONException) {
            Log.write("Things", "Could not read $key", e)
            emptyList()
        }
    }

    private fun <T> write(key: String, items: List<T>, item: (T) -> JSONObject) =
        prefs.put(prefs.own(key), JSONArray(items.map(item)).toString())

    companion object {
        fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

        /** The glyphs that stand for apps in a folder that has just been made for the tools of a radio. */
        val TOOLS = listOf(Glyph.EQUALISER, Glyph.BUTTONS, Glyph.FILES, Glyph.BLUETOOTH, Glyph.SETTINGS)
    }
}
