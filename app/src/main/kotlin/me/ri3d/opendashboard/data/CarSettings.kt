package me.ri3d.opendashboard.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Which car data apps the user connected, in their order, and which themes may send them commands. It belongs to the
 * device and not to a profile, and is not part of a backup: both are decisions about the apps on this device.
 */
class CarSettings {
    /** [signer] names the key the app was signed with when the user connected it. */
    class Chosen(val id: String, val signer: String)

    /** The first one that knows a value wins. */
    val sources = ArrayList<Chosen>()

    /** What the user wants to see on the dashboard, by its key. Whichever source knows it. */
    val picked = LinkedHashSet<String>()

    /** Theme and source, as [approval] writes them. A theme's file is named after its content, so a changed theme asks again. */
    private val approvals = LinkedHashSet<String>()

    fun approves(theme: String, source: String): Boolean = approval(theme, source) in approvals

    fun approve(theme: String, source: String) {
        approvals.add(approval(theme, source))
    }

    fun connect(id: String, signer: String) {
        val at = sources.indexOfFirst { it.id == id }
        // Signed by somebody else it is another app. What the one before it was trusted with does not pass on.
        if (at >= 0 && sources[at].signer != signer) forget(id)
        if (at >= 0) sources[at] = Chosen(id, signer) else sources.add(Chosen(id, signer))
    }

    fun disconnect(id: String) {
        sources.removeAll { it.id == id }
        forget(id)
    }

    private fun forget(id: String) = approvals.removeAll { it.endsWith("|$id") }

    /** Makes it the one that is asked first. */
    fun prefer(id: String) {
        val at = sources.indexOfFirst { it.id == id }
        if (at > 0) sources.add(0, sources.removeAt(at))
    }

    fun toJson(): String {
        val o = JSONObject().put("version", 1)
        val list = JSONArray()
        for (s in sources) list.put(JSONObject().put("id", s.id).put("signer", s.signer))
        return o.put("sources", list).put("commands", JSONArray(approvals)).put("picked", JSONArray(picked)).toString(2)
    }

    companion object {
        private fun approval(theme: String, source: String) = "$theme|$source"

        /** Throws if [text] is not what [toJson] writes. */
        fun parse(text: String): CarSettings {
            val o = JSONObject(text)
            val s = CarSettings()
            val list = o.getJSONArray("sources")
            for (i in 0 until list.length()) list.getJSONObject(i).let { s.sources.add(Chosen(it.getString("id"), it.getString("signer"))) }
            o.optJSONArray("commands")?.let { for (i in 0 until it.length()) s.approvals.add(it.getString(i)) }
            o.optJSONArray("picked")?.let { for (i in 0 until it.length()) s.picked.add(it.getString(i)) }
            return s
        }
    }
}
