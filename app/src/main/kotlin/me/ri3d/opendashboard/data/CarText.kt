package me.ri3d.opendashboard.data

import org.opendashboard.engine.expr.Cell
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.ListValue
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status

/** Puts values from the car into words, in the user's language and units. */
class CarText(private val formats: Formats, private val language: () -> String) {
    private val cell = Cell()

    private fun t(en: String, de: String) = if (language() == "de") de else en

    fun label(label: Pair<String, String>): String = t(label.first, label.second)

    fun value(status: Int, offer: OfferedKey, reading: Reading?): String = when (status) {
        Status.OK, Status.STALE -> {
            val now = value(offer.kind, offer.quantity, reading!!.number, reading.text, reading.list)
            if (status == Status.OK) now else now + t(" (old)", " (alt)")
        }

        Status.LOADING -> "…"
        Status.UNSUPPORTED -> t("Not in this car", "Nicht in diesem Auto")
        Status.DENIED -> t("A permission is missing", "Eine Berechtigung fehlt")
        Status.ERROR -> t("Faulty", "Fehlerhaft")
        else -> t("Not now", "Gerade nicht")
    }

    /** With its unit. */
    fun value(kind: Int, quantity: Int, number: Double, text: String, list: ListValue?): String = when (kind) {
        Kind.BOOL -> if (number != 0.0) t("Yes", "Ja") else t("No", "Nein")
        Kind.TEXT -> text
        Kind.LIST -> if (list == null || list.size == 0) t("None", "Keine") else list.size.toString()
        else -> {
            val out = StringBuilder()
            cell.setNumber(number)
            val style = STYLES[quantity]
            // Without a known quantity: two decimals at most, and none that say nothing.
            val written = if (style != null) formats.append(out, style, cell) else formats.appendPlain(out, Math.round(number * 100) / 100.0)
            if (!written) out.append("–")
            formats.unitLabel(quantity).let { if (it.isNotEmpty()) out.append(' ').append(it) }
            out.toString()
        }
    }

    private companion object {
        val STYLES = mapOf(
            Quantity.SPEED to Formats.SPEED, Quantity.DISTANCE to Formats.DISTANCE, Quantity.TEMPERATURE to Formats.TEMPERATURE_FINE, Quantity.FRACTION to Formats.PERCENT,
            Quantity.ROTATION to Formats.FIXED_0, Quantity.DURATION to Formats.DURATION, Quantity.PRESSURE to Formats.PRESSURE,
        )
    }
}
