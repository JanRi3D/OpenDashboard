package me.ri3d.dashboard.keep

import android.content.Context
import me.ri3d.dashboard.look.Accent
import me.ri3d.dashboard.look.Hour
import me.ri3d.dashboard.look.Looks
import me.ri3d.dashboard.look.Palette
import me.ri3d.dashboard.look.fade
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.pow

/**
 * A look that can be passed on as a file: the colours of the four times of day, the arrangement of the home screen and
 * what stands where. A theme is only data, so it can start nothing by itself. See docs/theme-format.md.
 */
class Theme(
    /** The name of its file, or empty for the built-in one. */
    val id: String,
    val name: String,
    val version: Int = 1,
    val palettes: Map<Hour, Palette> = emptyMap(),
    val accents: Map<Tint, Accent> = emptyMap(),
    val layout: Layout = Layout.ALL,
    val tint: Tint = Tint.AMBER,
    /** What stands in the places; those for apps hold the name of a kind of app, such as "MAPS". */
    val slots: Map<Slot, String> = emptyMap(),
    /** Made in the Studio, the page for making themes. */
    val studio: Boolean = false,
) {
    fun palette(hour: Hour): Palette = palettes[hour] ?: Looks.palette(hour)

    fun accent(tint: Tint): Accent = accents[tint] ?: when (tint) {
        Tint.AMBER -> Looks.AMBER
        Tint.MINT -> Looks.MINT
        Tint.BLUE -> Looks.BLUE
    }

    fun asText(): String = JSONObject().apply {
        put(MARK, 1)
        put("name", name)
        put("version", version)
        if (studio) put("made", STUDIO)
        put("layout", low(layout))
        put("accent", low(tint))
        put("skies", JSONObject().apply {
            for (hour in Hour.entries) put(low(hour), palette(hour).run {
                JSONObject().put("sky", hex(sky)).put("ground", hex(ground)).put("text", hex(text)).put("muted", hex(muted))
                    .put("tile", hex(tile)).put("edge", hex(edge)).put("line", hex(line)).put("tick", hex(tick)).put("light", light)
            })
        })
        put("accents", JSONObject().apply {
            for (tint in Tint.entries) put(low(tint), accent(tint).run { JSONObject().put("top", hex(top)).put("low", hex(low)).put("ink", hex(ink)) })
        })
        put("places", JSONObject().apply { for ((slot, value) in slots) put(slot.key, value) })
    }.toString(2)

    /** A theme that cannot be used, with the reason. */
    class Unfit(message: String) : Exception(message)

    companion object {
        const val BUILT_IN = "Horizon"
        private const val MARK = "odtheme"
        private const val STUDIO = "studio"
        private const val MOST = 512 * 1024

        /** Reads a theme. What is missing in it comes from the built-in one. */
        fun read(text: String, id: String): Theme {
            if (text.length > MOST) throw Unfit("larger than ${MOST / 1024} KB")
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                throw Unfit("not a theme")
            }
            if (json.optInt(MARK) != 1) throw Unfit("not a theme for this version")
            val name = json.optString("name").trim().take(40).ifEmpty { throw Unfit("no name") }
            val skies = json.optJSONObject("skies")
            val accents = json.optJSONObject("accents")
            val places = json.optJSONObject("places")
            return Theme(
                id, name, json.optInt("version", 1).coerceAtLeast(1),
                Hour.entries.mapNotNull { hour -> skies?.optJSONObject(low(hour))?.let { hour to palette(it, Looks.palette(hour), low(hour)) } }.toMap(),
                Tint.entries.mapNotNull { tint -> accents?.optJSONObject(low(tint))?.let { tint to accent(it, low(tint)) } }.toMap(),
                Layout.entries.find { low(it) == json.optString("layout") } ?: Layout.ALL,
                Tint.entries.find { low(it) == json.optString("accent") } ?: Tint.AMBER,
                Slot.entries.mapNotNull { slot -> places?.optString(slot.key)?.takeIf { it.isNotEmpty() && it.length <= 40 }?.let { slot to it } }.toMap(),
                json.optString("made") == STUDIO,
            )
        }

        private fun palette(json: JSONObject, other: Palette, where: String): Palette {
            fun color(key: String, otherwise: Int) = if (json.has(key)) color(json.getString(key)) else otherwise
            val sky = color("sky", other.sky)
            val ground = color("ground", other.ground)
            val text = color("text", other.text)
            // Nobody should have to guess at the speed.
            for (behind in listOf(sky, ground)) if (contrast(text, behind) < 4.5) throw Unfit("the text cannot be read ($where)")
            return Palette(
                sky, ground, text, color("muted", other.muted), color("tile", other.tile), color("edge", other.edge), color("line", other.line),
                color("tick", text.fade(0.44f)), if (json.has("light")) json.getBoolean("light") else bright(ground) > 0.4,
            )
        }

        private fun accent(json: JSONObject, where: String): Accent {
            val top = color(json.getString("top"))
            val low = if (json.has("low")) color(json.getString("low")) else top
            val ink = color(json.getString("ink"))
            if (minOf(contrast(ink, top), contrast(ink, low)) < 4.5) throw Unfit("the main button cannot be read ($where)")
            return Accent(top, low, ink)
        }

        /** "#RRGGBB" or "#AARRGGBB" */
        fun color(text: String): Int {
            val digits = text.removePrefix("#")
            val value = digits.toLongOrNull(16)
            if (!text.startsWith("#") || value == null || digits.length != 6 && digits.length != 8) throw Unfit("$text is not a colour")
            return if (digits.length == 6) (value or 0xFF000000).toInt() else value.toInt()
        }

        private fun hex(color: Int) = if (color ushr 24 == 0xFF) "#%06X".format(Locale.US, color and 0xFFFFFF) else "#%08X".format(Locale.US, color)

        private fun low(value: Enum<*>) = value.name.lowercase(Locale.US)

        /** How bright a colour is for the eye, from 0 to 1. */
        fun bright(color: Int): Double {
            fun part(shift: Int): Double {
                val value = (color ushr shift and 0xFF) / 255.0
                return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
        }

        /** From 1, the same, to 21, black on white. */
        fun contrast(a: Int, b: Int): Double {
            val one = bright(a)
            val other = bright(b)
            return (maxOf(one, other) + 0.05) / (minOf(one, other) + 0.05)
        }
    }
}

/** The themes on this device, and the one that the profile uses. */
class Themes(context: Context, private val prefs: Prefs) {
    private val folder = File(context.filesDir, "themes")
    private val builtIn = Theme("", Theme.BUILT_IN)
    private var used: Theme = builtIn

    /** Whether the theme that was chosen could not be read. */
    var failed = false
        private set

    val current: Theme get() = used
    val name: String get() = used.name

    val all: List<Theme>
        get() = listOf(builtIn) + folder.listFiles().orEmpty().filter { it.name.endsWith(END) }.sortedBy { it.name }.mapNotNull { file ->
            try {
                Theme.read(file.readText(), file.name.removeSuffix(END))
            } catch (e: Exception) {
                Log.write("Themes", "Skipped ${file.name}", e)
                null
            }
        }

    fun palette(hour: Hour): Palette = used.palette(hour)

    fun accent(tint: Tint): Accent = used.accent(tint)

    /** Uses what the profile has chosen. */
    fun use() {
        failed = false
        used = if (prefs.theme.isEmpty()) builtIn else try {
            Theme.read(File(folder, prefs.theme + END).readText(), prefs.theme)
        } catch (e: Exception) {
            Log.write("Themes", "${prefs.theme} cannot be used, ${Theme.BUILT_IN} takes its place", e)
            failed = true
            builtIn
        }
        prefs.fallbackLayout = used.layout
        prefs.fallbackTint = used.tint
        prefs.fallbackSlots = used.slots.filterKeys { !it.isApp }
    }

    /** Chooses a theme for the profile. Its own arrangement and colour come with it. */
    fun choose(theme: Theme) {
        prefs.theme = theme.id
        prefs.forgetLook()
        use()
    }

    /** Keeps the file of a theme. One with the same name is replaced. */
    fun keep(text: String): Theme {
        val theme = Theme.read(text, "")
        val id = theme.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "theme-${theme.name.hashCode().toUInt()}" }
        folder.mkdirs()
        File(folder, id + END).writeText(text)
        return Theme.read(text, id)
    }

    fun remove(theme: Theme) {
        if (theme.id.isEmpty()) return
        File(folder, theme.id + END).delete()
        for (profile in prefs.profiles) if (prefs.store.getString(prefs.own("theme", profile), "") == theme.id) prefs.put(prefs.own("theme", profile), "")
        use()
    }

    /** The files as they are, for a backup. */
    fun texts(): List<String> = folder.listFiles().orEmpty().filter { it.name.endsWith(END) }.sortedBy { it.name }.map { it.readText() }

    companion object {
        const val END = ".odtheme"
    }
}
