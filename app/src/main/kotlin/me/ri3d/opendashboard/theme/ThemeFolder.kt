package me.ri3d.opendashboard.theme

import me.ri3d.opendashboard.platform.writeSafely
import org.json.JSONObject
import org.opendashboard.engine.pack.Sha256
import java.io.File

/** What the list of themes shows about one of them. */
class ThemeEntry(
    /** Name of its file; null for the theme inside the app. */
    val file: String?,
    val id: String,
    val name: String,
    val version: String,
)

/**
 * The installed packages: each file exactly as it arrived, with a small note beside it.
 *
 * A package with the id of an installed theme takes its place (ADR 0010). Only the one that was in use until then
 * stays on the disk, so that the launcher can go back to it if the new one fails. It is no longer listed.
 */
class ThemeFolder(private val folder: File) {
    fun file(name: String) = File(folder, name)

    fun exists(name: String): Boolean = file(name).isFile

    /** Returns the name of its file. [inUse] is the theme that is on the screen while this happens. */
    fun add(id: String, name: String, version: String, bytes: ByteArray, inUse: String?): String {
        val file = id.filter { it.isLetterOrDigit() || it == '.' || it == '-' }.take(80) + "-" + Sha256.hex(bytes).substring(0, 12) + ENDING
        if (!exists(file)) file(file).writeSafely(bytes)
        note(file, JSONObject().put("id", id).put("name", name).put("version", version))
        for (other in names()) {
            val o = note(other)
            if (other == file || o.optString("id") != id) continue
            if (other == inUse) note(other, o.put(REPLACED, true)) else remove(other)
        }
        return file
    }

    fun list(inUse: String?): List<ThemeEntry> = names().mapNotNull { file ->
        val o = note(file)
        if (o.optBoolean(REPLACED) && file != inUse) return@mapNotNull null
        ThemeEntry(file, o.optString("id", file), o.optString("name", file), o.optString("version"))
    }.sortedWith(compareBy({ it.name.lowercase() }, { it.version }))

    /** Deletes a theme together with what is left of its earlier version. */
    fun delete(file: String, inUse: String?) {
        val id = note(file).optString("id")
        remove(file)
        if (id.isEmpty()) return
        for (other in names()) {
            val o = note(other)
            if (other != inUse && o.optBoolean(REPLACED) && o.optString("id") == id) remove(other)
        }
    }

    private fun names(): List<String> = folder.listFiles().orEmpty().map { it.name }.filter { it.endsWith(ENDING) }.sorted()

    private fun note(file: String): JSONObject = try {
        JSONObject(file("$file.json").readText())
    } catch (_: Exception) {
        JSONObject()
    }

    private fun note(file: String, o: JSONObject) = file("$file.json").writeSafely(o.toString().toByteArray())

    private fun remove(file: String) {
        for (suffix in listOf("", ".json", ".old", ".json.old")) file(file + suffix).delete()
    }

    private companion object {
        const val ENDING = ".odtheme"
        const val REPLACED = "replaced"
    }
}
