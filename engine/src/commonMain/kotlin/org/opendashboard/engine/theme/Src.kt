package org.opendashboard.engine.theme

import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.model.JsonArray
import org.opendashboard.engine.model.JsonBoolean
import org.opendashboard.engine.model.JsonNumber
import org.opendashboard.engine.model.JsonObject
import org.opendashboard.engine.model.JsonString
import org.opendashboard.engine.model.JsonValue
import org.opendashboard.engine.model.SourceFile

/**
 * Reads values out of one parsed file and reports what is wrong with them at their place in that file.
 * Every reader returns "nothing" after it has reported, so the caller goes on and one run finds many faults.
 */
internal class Src(val file: SourceFile, val d: Diagnostics) {
    fun error(code: String, message: String, at: JsonValue?) = d.error(code, message, file, at?.offset ?: -1)

    fun errorAt(code: String, message: String, offset: Int) = d.error(code, message, file, offset)

    fun warning(code: String, message: String, at: JsonValue?) = d.warning(code, message, file, at?.offset ?: -1)

    fun warningAt(code: String, message: String, offset: Int) = d.warning(code, message, file, offset)

    fun wrongKind(v: JsonValue, what: String, wanted: String) =
        error("value.type", "$what must be $wanted, but is ${v.kindName}", v)

    fun obj(v: JsonValue?, what: String): JsonObject? = when (v) {
        null -> null
        is JsonObject -> v
        else -> {
            wrongKind(v, what, "an object")
            null
        }
    }

    fun list(v: JsonValue?, what: String): JsonArray? = when (v) {
        null -> null
        is JsonArray -> v
        else -> {
            wrongKind(v, what, "a list")
            null
        }
    }

    fun text(v: JsonValue?, what: String): String? = when (v) {
        null -> null
        is JsonString -> v.value
        else -> {
            wrongKind(v, what, "a text")
            null
        }
    }

    /** The number, or NaN when it is absent or not a number. */
    fun number(v: JsonValue?, what: String): Double = when (v) {
        null -> Double.NaN
        is JsonNumber -> v.value
        else -> {
            wrongKind(v, what, "a number")
            Double.NaN
        }
    }

    fun bool(v: JsonValue?, what: String, default: Boolean): Boolean = when (v) {
        null -> default
        is JsonBoolean -> v.value
        else -> {
            wrongKind(v, what, "true or false")
            default
        }
    }

    /** Index of the text in [names], or -1 after reporting. Absent gives [default]. */
    fun choice(v: JsonValue?, what: String, names: Array<String>, default: Int): Int {
        if (v == null) return default
        val s = text(v, what) ?: return -1
        val i = names.indexOf(s)
        if (i < 0) error("value.choice", "$what must be one of ${names.joinToString(", ")}, but is '$s'", v)
        return i
    }

    fun need(parent: JsonObject, name: String, what: String): JsonValue? {
        val v = parent[name]
        if (v == null) d.error("property.missing", "$what has no '$name'", file, parent.offset)
        return v
    }

    /** Warns about every property of [obj] that is not in [known]. Unknown properties are ignored, not refused. */
    fun unknown(obj: JsonObject, known: Set<String>, what: String) {
        for (i in 0 until obj.size) {
            val name = obj.nameAt(i)
            if (name !in known) {
                d.warning("property.unknown", "$what has no property '$name'; it is ignored", file, obj.keyOffsetAt(i))
            }
        }
    }

    companion object {
        /** A token, option, palette or state name: letters, digits, `_` and `-`, starting with a letter. */
        fun isName(s: String): Boolean {
            if (s.isEmpty() || !isLetter(s[0])) return false
            for (c in s) if (!isLetter(c) && c !in '0'..'9' && c != '_' && c != '-') return false
            return true
        }

        /** A node id: like a name, and may contain dots. */
        fun isId(s: String): Boolean {
            if (s.isEmpty() || !isLetter(s[0])) return false
            for (c in s) if (!isLetter(c) && c !in '0'..'9' && c != '_' && c != '-' && c != '.') return false
            return true
        }

        private fun isLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'
    }
}
