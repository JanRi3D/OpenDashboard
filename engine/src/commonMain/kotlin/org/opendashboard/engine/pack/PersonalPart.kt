package org.opendashboard.engine.pack

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonReader
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.SourceFile
import org.opendashboard.engine.theme.ThemeFiles

/** An app somebody chose for one of the theme's places, as in `app('home.1')`. */
class PersonalApp(val place: String, val packageName: String, val label: String)

/**
 * What in a package belongs to one person and not to the theme: the files under `local/`. So far these are the
 * apps its author chose in the Studio for their own car. It never decides anything by itself: the launcher asks
 * before it takes it over, and leaves it out when it passes a theme on.
 */
object PersonalPart {
    const val FOLDER = "local/"
    const val APPS = "local/apps.json"
    private const val MAX_APPS = 200

    /** The chosen apps. What cannot be used is reported as a warning and left out: it never makes a theme unusable. */
    fun apps(files: ThemeFiles, diagnostics: Diagnostics): List<PersonalApp> {
        val text = files.text(APPS) ?: return emptyList()
        fun warn(message: String) = diagnostics.warning("personal.invalid", message, null)
        val root = JsonReader.parse(SourceFile(APPS, text), Diagnostics()) as? JsonObject
        val places = root?.get("places") as? JsonObject
        if (places == null) {
            warn("'$APPS' holds no choice of apps that can be read")
            return emptyList()
        }
        val out = ArrayList<PersonalApp>()
        for (i in 0 until places.size) {
            val place = places.nameAt(i)
            val app = places.valueAt(i) as? JsonObject
            val name = (app?.get("package") as? JsonString)?.value
            if (!isPlace(place) || name == null || !isPackage(name)) {
                warn("'$APPS' names no app for the place '${place.take(60)}'")
                continue
            }
            if (out.size == MAX_APPS) {
                warn("'$APPS' names more than $MAX_APPS places")
                break
            }
            out.add(PersonalApp(place, name, (app["label"] as? JsonString)?.value?.take(100) ?: name))
        }
        return out
    }

    /** The package as it can be given to others. [bytes] itself if it holds nothing personal. */
    fun without(bytes: ByteArray): ByteArray {
        val files = ThemePackage.open(bytes, Diagnostics()) ?: return bytes
        val own = files.paths().filter { it.startsWith(FOLDER) }
        if (own.isEmpty()) return bytes
        for (path in own) files.remove(path)
        return ThemePackage.write(files)
    }

    private fun isPlace(s: String) = s.length in 1..100 && s[0].isLatin() && s.all { it.isLatin() || it.isNumber() || it == '.' || it == '_' || it == '-' }

    private fun isPackage(s: String) = s.length in 1..255 && s.split('.').all { p -> p.isNotEmpty() && p[0].isLatin() && p.all { it.isLatin() || it.isNumber() || it == '_' } }

    private fun Char.isLatin() = this in 'a'..'z' || this in 'A'..'Z'

    private fun Char.isNumber() = this in '0'..'9'
}
