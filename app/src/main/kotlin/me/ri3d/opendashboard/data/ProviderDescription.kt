package me.ri3d.opendashboard.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.opendashboard.engine.data.DataCatalog
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Quantity

/** A value a car data app can deliver. */
class OfferedKey(
    val key: String,
    /** English and German. */
    val label: Pair<String, String>,
    /** One of [Kind]. */
    val kind: Int,
    /** One of [Quantity]. */
    val quantity: Int,
    val min: Double,
    val max: Double,
    val interval: Int,
    val lifetime: Int,
) {
    val timeout: Int get() = lifetime * 5
}

/** Something a car data app can do. [kind] is [Kind.NONE] if it takes no value. */
class OfferedCommand(val key: String, val label: Pair<String, String>, val kind: Int, val quantity: Int, val min: Double, val max: Double)

/**
 * What a car data app says it offers: a file in the app, read without starting any of it (spec/format/providers.md).
 * What it says about the keys of the catalogue is not asked for; those mean the same everywhere.
 */
class ProviderDescription(val id: String, val simulated: Boolean, val keys: Map<String, OfferedKey>, val commands: Map<String, OfferedCommand>) {
    companion object {
        const val MAX_SIZE = 512 * 1024
        private const val MAX_KEYS = 1_000

        private val ID = Regex("[a-z][a-z0-9]{1,23}")
        private val NAME = Regex("[a-z][A-Za-z0-9]*(\\.[a-z][A-Za-z0-9]*){0,5}")
        private val KINDS = mapOf("number" to Kind.NUMBER, "boolean" to Kind.BOOL, "text" to Kind.TEXT)
        private val QUANTITIES = mapOf(
            "speed" to Quantity.SPEED, "distance" to Quantity.DISTANCE, "temperature" to Quantity.TEMPERATURE, "fraction" to Quantity.FRACTION,
            "rotation" to Quantity.ROTATION, "duration" to Quantity.DURATION, "pressure" to Quantity.PRESSURE,
        )

        /** Throws an [IllegalArgumentException] that says what is wrong. */
        fun parse(text: String): ProviderDescription = try {
            outsideJson { read(JSONObject(text)) }
        } catch (e: JSONException) {
            throw IllegalArgumentException("It is not JSON: ${e.message}")
        }

        private fun read(o: JSONObject): ProviderDescription {
            require(o.optInt("interface") == 1) { "'interface' must be 1" }
            val id = o.optString("id")
            require(ID.matches(id)) { "'id' must be 2 to 24 small letters and digits" }
            val keys = LinkedHashMap<String, OfferedKey>()
            for (e in entries(o.optJSONArray("keys"))) key(e, id).let { require(keys.put(it.key, it) == null) { "'${it.key}' is there twice" } }
            val commands = LinkedHashMap<String, OfferedCommand>()
            for (e in entries(o.optJSONArray("commands"))) command(e, id).let { require(commands.put(it.key, it) == null) { "'${it.key}' is there twice" } }
            require(keys.isNotEmpty() || commands.isNotEmpty()) { "It offers nothing" }
            require(keys.size + commands.size <= MAX_KEYS) { "More than $MAX_KEYS keys" }
            return ProviderDescription(id, o.optBoolean("simulated"), keys, commands)
        }

        private fun entries(a: JSONArray?): List<Any> = List(a?.length() ?: 0) { a!!.get(it) }

        private fun key(entry: Any, id: String): OfferedKey {
            if (entry is String) {
                val known = DataCatalog.find(entry)?.takeIf { entry.startsWith("vehicle.") }
                requireNotNull(known) { "'$entry' is not a value of the car that OpenDashboard knows" }
                return OfferedKey(entry, known.label to CarWords.german(entry, known.label), known.kind, known.quantity, known.min, known.max, known.interval, known.lifetime)
            }
            val o = own(entry, id)
            val name = o.getString("key")
            val kind = requireNotNull(KINDS[o.optString("type", "number")]) { "'$name' needs the type 'number', 'boolean' or 'text'" }
            val quantity = quantity(o, name)
            val seconds = o.optDouble("lifetime", 10.0)
            require(seconds in 1.0..3600.0) { "The 'lifetime' of '$name' must be 1 to 3600 seconds" }
            val lifetime = (seconds * 1000).toInt()
            return OfferedKey(name, label(o, name), kind, quantity, min(o, quantity), max(o, quantity), (lifetime / 10).coerceIn(100, 5_000), lifetime)
        }

        private fun command(entry: Any, id: String): OfferedCommand {
            if (entry is String) {
                // To set something the catalogue knows takes what the catalogue says about it.
                val known = if (entry.endsWith(DataCatalog.SET)) DataCatalog.find(entry.removeSuffix(DataCatalog.SET)) else null
                requireNotNull(known?.takeIf { entry.startsWith("vehicle.") && (it.kind == Kind.NUMBER || it.kind == Kind.BOOL) }) { "'$entry' is not a command that OpenDashboard knows" }
                return OfferedCommand(entry, known!!.label to CarWords.german(known.key, known.label), known.kind, known.quantity, known.min, known.max)
            }
            val o = own(entry, id)
            val name = o.getString("key")
            val type = o.optString("type", "none")
            val kind = if (type == "none") Kind.NONE else requireNotNull(KINDS[type]) { "'$name' needs the type 'none', 'number', 'boolean' or 'text'" }
            val quantity = quantity(o, name)
            return OfferedCommand(name, label(o, name), kind, quantity, min(o, quantity), max(o, quantity))
        }

        /** An app describes only what is its own. Otherwise two apps could disagree about what a name means. */
        private fun own(entry: Any, id: String): JSONObject {
            require(entry is JSONObject) { "A key is a name or an object" }
            val name = entry.optString("key")
            val prefix = "ext.$id."
            require(name.startsWith(prefix) && name.length <= 100 && NAME.matches(name.removePrefix(prefix))) { "'$name' must begin with '$prefix' and go on with letters, digits and dots" }
            return entry
        }

        private fun quantity(o: JSONObject, name: String): Int {
            if (!o.has("quantity")) return Quantity.NONE
            return requireNotNull(QUANTITIES[o.optString("quantity")]) { "'$name' has an unknown quantity; there are ${QUANTITIES.keys.joinToString()}" }
        }

        private fun min(o: JSONObject, quantity: Int) = o.optDouble("min", if (quantity == Quantity.FRACTION) 0.0 else -1.0e15)

        private fun max(o: JSONObject, quantity: Int) = o.optDouble("max", if (quantity == Quantity.FRACTION) 1.0 else 1.0e15)

        /** One text for everybody, or one per language. */
        private fun label(o: JSONObject, name: String): Pair<String, String> {
            val v = o.opt("label")
            val en = (if (v is JSONObject) v.optString("en") else if (v is String) v else "").ifEmpty { name.substringAfterLast('.') }
            val de = (if (v is JSONObject) v.optString("de") else "").ifEmpty { en }
            return CarSources.plain(en, 80) to CarSources.plain(de, 80)
        }
    }
}
