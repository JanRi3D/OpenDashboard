package me.ri3d.opendashboard.data

import me.ri3d.opendashboard.platform.readUpTo
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Everything the user set up, in one file: all profiles, the pictures they use, and the themes. A ZIP file that ends
 * in `.odbackup`. Reading one checks everything again, because the file may come from anywhere.
 */
class Backup(
    /** When it was made, in milliseconds. */
    val made: Long,
    val version: String,
    /** Id to name and content. */
    val profiles: Map<String, Pair<String, Profile>>,
    val active: String,
    /** The names pictures had on the device that made this, with their bytes. */
    val pictures: Map<String, ByteArray>,
    /** Theme packages, not yet looked at. */
    val themes: List<ByteArray>,
) {
    fun write(to: OutputStream) {
        ZipOutputStream(to).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            val list = JSONArray()
            for ((id, p) in profiles) list.put(JSONObject().put("id", id).put("name", p.first))
            entry(HEAD, JSONObject().put("format", 1).put("kind", "backup").put("made", made).put("version", version).put("active", active).put("profiles", list).toString(2).toByteArray())
            for ((id, p) in profiles) entry("profiles/$id.json", p.second.toJson().toByteArray())
            for ((name, bytes) in pictures) entry("pictures/$name", bytes)
            themes.forEachIndexed { i, bytes -> entry("themes/${i + 1}.odtheme", bytes) }
        }
    }

    companion object {
        private const val HEAD = "backup.json"
        private const val LARGEST_ENTRY = 64 * 1024 * 1024
        private const val LARGEST = 256L * 1024 * 1024
        private const val MOST_PROFILES = 50
        private const val MOST_PICTURES = 1000
        private const val MOST_THEMES = 100
        private val PROFILE = Regex("profiles/([0-9]{1,6})\\.json")
        private val PICTURE = Regex("pictures/([0-9a-f]{32}\\.png)")
        private val THEME = Regex("themes/[0-9]{1,4}\\.odtheme")

        /** Returns null if this is not a backup. Files of other names in it are ignored. */
        fun read(from: InputStream): Backup? {
            var head: JSONObject? = null
            val contents = HashMap<String, Profile>()
            val pictures = LinkedHashMap<String, ByteArray>()
            val themes = ArrayList<ByteArray>()
            var left = LARGEST
            try {
                ZipInputStream(from).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val name = entry.name
                        val profile = PROFILE.matchEntire(name)?.groupValues?.get(1)
                        val picture = PICTURE.matchEntire(name)?.groupValues?.get(1)
                        val wanted = name == HEAD || profile != null || picture != null || THEME.matches(name)
                        // The head comes first, so that any other ZIP file is recognised at once.
                        if (head == null && name != HEAD) return null
                        if (!wanted) continue
                        val bytes = zip.readUpTo(minOf(LARGEST_ENTRY.toLong(), left).toInt()) ?: return null
                        left -= bytes.size
                        when {
                            name == HEAD -> head = outsideJson { JSONObject(String(bytes, Charsets.UTF_8)) }.takeIf { it.optString("kind") == "backup" && it.optInt("format") == 1 } ?: return null
                            profile != null -> if (contents.size < MOST_PROFILES) contents[profile] = Profile.parse(String(bytes, Charsets.UTF_8))
                            picture != null -> if (pictures.size < MOST_PICTURES) pictures[picture] = bytes
                            else -> if (themes.size < MOST_THEMES) themes.add(bytes)
                        }
                    }
                }
                val h = head ?: return null
                val profiles = LinkedHashMap<String, Pair<String, Profile>>()
                val list = h.optJSONArray("profiles") ?: return null
                for (i in 0 until list.length()) {
                    val e = list.optJSONObject(i) ?: continue
                    contents[e.optString("id")]?.let { profiles[e.optString("id")] = e.optString("name").take(60) to it }
                }
                if (profiles.isEmpty()) return null
                return Backup(h.optLong("made"), h.optString("version").take(20), profiles, h.optString("active").takeIf { it in profiles } ?: profiles.keys.first(), pictures, themes)
            } catch (_: Exception) {
                return null
            }
        }
    }
}
