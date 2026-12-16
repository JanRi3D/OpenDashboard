package me.ri3d.opendashboard.data

import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.writeSafely
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The profiles on this device: one file for each, and a list that says which one is in use. Two people who share a
 * car, or the same person with and without a trailer, each have their own.
 */
class Profiles(private val folder: File) {
    private val index = File(folder, "index.json")

    /** Id to name, in the order they were made. */
    private val list = LinkedHashMap<String, String>()

    val names: Map<String, String> get() = list

    /** The id of the one in use. */
    var active = FIRST
        private set

    init {
        index.readSafely { JSONObject(String(it, Charsets.UTF_8)) }?.let { o ->
            val entries = o.optJSONArray("profiles") ?: JSONArray()
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val id = e.optString("id")
                if (ID.matches(id)) list[id] = e.optString("name")
            }
            active = o.optString("active")
        }
        if (list.isEmpty()) list[FIRST] = ""
        if (active !in list) active = list.keys.first()
    }

    /** The content of a profile, or a new one if its file is missing or damaged. */
    fun read(id: String): Profile = file(id).readSafely { Profile.parse(String(it, Charsets.UTF_8)) } ?: Profile()

    fun write(id: String, text: String) = file(id).writeSafely(text.toByteArray())

    /** The id for a new profile. Nothing is on disk until [write] and [writeIndex]. */
    fun add(name: String): String {
        val id = generateSequence(1) { it + 1 }.first { it.toString() !in list }.toString()
        list[id] = name
        return id
    }

    fun rename(id: String, name: String) {
        if (id in list) list[id] = name
    }

    fun use(id: String) {
        if (id in list) active = id
    }

    /** The one in use stays. */
    fun remove(id: String): Boolean = id != active && list.remove(id) != null

    /** Replaces all of them, after a backup was read. */
    fun replace(with: Map<String, String>, inUse: String) {
        list.clear()
        list.putAll(with)
        active = inUse
    }

    /** The list as it is to be written; made on the main thread, written with [writeIndex] on another. */
    fun indexText(): String {
        val entries = JSONArray()
        for ((id, name) in list) entries.put(JSONObject().put("id", id).put("name", name))
        return JSONObject().put("active", active).put("profiles", entries).toString(2)
    }

    /** Writes the list and deletes the files of profiles that are no longer in it. */
    fun writeIndex(text: String) {
        index.writeSafely(text.toByteArray())
        val entries = JSONObject(text).getJSONArray("profiles")
        val kept = (0 until entries.length()).mapTo(HashSet()) { file(entries.getJSONObject(it).getString("id")).name }
        for (f in folder.listFiles().orEmpty()) {
            if (f.name.removeSuffix(".old").let { it.endsWith(".json") && it != index.name && it !in kept }) f.delete()
        }
    }

    private fun file(id: String) = File(folder, "$id.json")

    companion object {
        const val FIRST = "1"
        val ID = Regex("[0-9]{1,6}")

        /** Version 0.1.0 up to 15 December 2026 had one profile in a file of its own. */
        fun open(files: File): Profiles {
            val folder = File(files, "profiles")
            val old = File(files, "profile.json")
            if (!folder.isDirectory && old.isFile) {
                folder.mkdirs()
                old.renameTo(File(folder, "$FIRST.json"))
                File("$old.old").delete()
            }
            return Profiles(folder)
        }
    }
}
