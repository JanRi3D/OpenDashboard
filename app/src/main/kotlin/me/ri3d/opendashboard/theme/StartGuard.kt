package me.ri3d.opendashboard.theme

import org.json.JSONObject

/**
 * Finds out that the launcher does not survive its own start, and decides what to try next (architecture 3.4).
 *
 * A home app that crashes is started again at once, so a theme that crashes it would lock the user out. Before a
 * theme is loaded the guard notes that a start is under way; after some quiet seconds the note is removed.
 */
class StartGuard(
    private val read: () -> String?,
    private val write: (String) -> Unit,
    /** When this launcher was installed. An update ends a start that is under way, and may have mended what failed. */
    private val installed: Long = 0,
) {
    /** The theme file in use, the one that worked before it; null is the theme the launcher brings along. */
    var active: String? = null
        private set
    var lastGood: String? = null
        private set

    /** The theme that was given up, for a message to the user. */
    var givenUp: String? = null
        private set

    private var unfinished = 0
    private var crashed = false

    /** A start has begun and the quiet seconds after it are not over. */
    val underWay: Boolean get() = unfinished > 0

    init {
        read()?.let {
            val o = JSONObject(it)
            active = o.optString("active").ifEmpty { null }
            lastGood = o.optString("lastGood").ifEmpty { null }
            givenUp = o.optString("givenUp").ifEmpty { null }
            if (o.optLong("installed") == installed) {
                unfinished = o.optInt("unfinished")
                crashed = o.optBoolean("crashed")
            }
        }
    }

    /** Called before anything of a theme is touched. Returns false when only the rescue screen is left. */
    fun starting(): Boolean {
        // Switching the ignition off during a start looks like a crash that left no trace, so without a trace
        // one more attempt is allowed.
        val ok = unfinished < (if (crashed) 2 else 3) || fallBack()
        // After the rescue screen the next start is an ordinary one again.
        unfinished = if (ok) unfinished + 1 else 0
        save()
        return ok
    }

    /** The launcher has been running for a while. */
    fun stable() {
        if (unfinished == 0) return
        unfinished = 0
        crashed = false
        save()
    }

    /** The process is about to die from an exception. */
    fun crashing() {
        crashed = true
        save()
    }

    /** The active theme failed without taking the launcher with it. Returns whether there is another one to try. */
    fun failed(): Boolean {
        val ok = fallBack()
        save()
        return ok
    }

    /** The user chose a theme. Null is the one the launcher brings along. */
    fun activate(theme: String?) {
        if (theme != active) lastGood = active
        active = theme
        givenUp = null
        unfinished = 0
        crashed = false
        save()
    }

    /** A theme file was deleted. */
    fun removed(theme: String) {
        if (lastGood == theme) lastGood = null
        if (active == theme) active = null
        save()
    }

    fun seenGivenUp() {
        givenUp = null
        save()
    }

    /** Goes back to the theme before. Returns false if even the one inside the app fails. */
    private fun fallBack(): Boolean {
        unfinished = 0
        crashed = false
        val failed = active ?: return false
        givenUp = failed
        val previous = lastGood
        lastGood = null
        active = if (previous == failed) null else previous
        return true
    }

    private fun save() {
        val o = JSONObject()
        active?.let { o.put("active", it) }
        lastGood?.let { o.put("lastGood", it) }
        givenUp?.let { o.put("givenUp", it) }
        o.put("unfinished", unfinished)
        o.put("crashed", crashed)
        o.put("installed", installed)
        write(o.toString())
    }
}
