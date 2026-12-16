package org.opendashboard.engine.expr

import org.opendashboard.engine.text.Decimal
import kotlin.math.floor

/**
 * The user's choices that decide how values are written. They belong to the profile, never to a theme:
 * a theme asks for "the speed", and gets it in the unit its user reads.
 */
class FormatSettings(
    val clock24: Boolean = true,
    val speedUnit: Int = KMH,
    val distanceUnit: Int = KM,
    val temperatureUnit: Int = CELSIUS,
    /** The language of names of days and months and of the theme's own translations: `en`, `de`. */
    val language: String = "en",
) {
    companion object {
        const val KMH = 0
        const val MPH = 1
        const val KM = 0
        const val MILES = 1
        const val CELSIUS = 0
        const val FAHRENHEIT = 1
    }
}

/**
 * The styles `format(value, 'style')` accepts, and what `unit(key)` answers.
 *
 * Date and time are computed here from a plain number, because old Android has no usable date library and the
 * Studio must show the same text as the car. Month and weekday names exist in English and German; any other
 * language shows the English ones.
 */
class Formats(var settings: FormatSettings = FormatSettings()) {
    private val decimal = Decimal()

    /**
     * Writes [value] in [style] to [sb]. Returns false, and appends nothing, when the value is of the wrong
     * kind for the style or cannot be written.
     */
    fun append(sb: StringBuilder, style: Int, value: Cell): Boolean {
        val needsInstant = style <= DATE
        if (needsInstant) {
            if (value.kind != Kind.INSTANT) return false
        } else if (value.kind != Kind.NUMBER) {
            return false
        }
        val v = value.number
        val start = sb.length
        val done = when (style) {
            TIME -> time(sb, v)
            PERIOD -> {
                if (!settings.clock24) sb.append(if (millisOfDay(v) < 12 * 3_600_000.0) "AM" else "PM")
                true
            }

            WEEKDAY -> date(sb, v, weekday = 1, dayMonth = false, year = false)
            WEEKDAY_SHORT -> date(sb, v, weekday = 2, dayMonth = false, year = false)
            DAY_MONTH -> date(sb, v, weekday = 0, dayMonth = true, year = false)
            DATE -> date(sb, v, weekday = 0, dayMonth = true, year = true)
            SPEED -> decimal.appendFixed(sb, if (settings.speedUnit == FormatSettings.MPH) v * 3600.0 / 1609.344 else v * 3.6, 0)
            DISTANCE -> decimal.appendFixed(sb, if (settings.distanceUnit == FormatSettings.MILES) v / 1609.344 else v / 1000.0, 0)
            TEMPERATURE -> decimal.appendFixed(sb, if (settings.temperatureUnit == FormatSettings.FAHRENHEIT) v * 9.0 / 5.0 + 32.0 else v, 0)
            PERCENT -> decimal.appendFixed(sb, v * 100.0, 0)
            DURATION -> duration(sb, v)
            FIXED_0 -> decimal.appendFixed(sb, v, 0)
            FIXED_1 -> decimal.appendFixed(sb, v, 1)
            FIXED_2 -> decimal.appendFixed(sb, v, 2)
            FIXED_3 -> decimal.appendFixed(sb, v, 3)
            PRESSURE -> if (settings.distanceUnit == FormatSettings.MILES) decimal.appendFixed(sb, v / 6.894757, 0) else decimal.appendFixed(sb, v / 100.0, 1)
            TEMPERATURE_FINE -> if (settings.temperatureUnit == FormatSettings.FAHRENHEIT) decimal.appendFixed(sb, v * 9.0 / 5.0 + 32.0, 0) else decimal.appendFixed(sb, v, 1)
            else -> false
        }
        if (style >= FIXED_1) comma(sb, start)
        return done
    }

    /** The unit a quantity is shown in under the current settings: "km/h", "°C". Empty when it has none. */
    fun unitLabel(quantity: Int): String = when (quantity) {
        Quantity.SPEED -> if (settings.speedUnit == FormatSettings.MPH) "mph" else "km/h"
        Quantity.DISTANCE -> if (settings.distanceUnit == FormatSettings.MILES) "mi" else "km"
        Quantity.TEMPERATURE -> if (settings.temperatureUnit == FormatSettings.FAHRENHEIT) "°F" else "°C"
        Quantity.FRACTION -> "%"
        Quantity.ROTATION -> "rpm"
        // Where people read miles, they read tyre pressures in psi.
        Quantity.PRESSURE -> if (settings.distanceUnit == FormatSettings.MILES) "psi" else "bar"
        else -> ""
    }

    /** How a number appears in a text when the theme chose no format. */
    fun appendPlain(sb: StringBuilder, value: Double): Boolean {
        val start = sb.length
        val done = decimal.appendShort(sb, value)
        comma(sb, start)
        return done
    }

    private val german: Boolean get() = settings.language == "de"

    /** German writes 3,5 where English writes 3.5. */
    private fun comma(sb: StringBuilder, start: Int) {
        if (!german) return
        for (i in start until sb.length) {
            if (sb[i] == '.') {
                val rest = sb.substring(i + 1)
                sb.setLength(i)
                sb.append(',').append(rest)
                return
            }
        }
    }

    internal fun millisOfDay(localMillis: Double): Double = localMillis - floor(localMillis / DAY) * DAY

    private fun time(sb: StringBuilder, localMillis: Double): Boolean {
        if (!inRange(localMillis)) return false
        val minutes = floor(millisOfDay(localMillis) / 60_000.0).toInt()
        val hour = minutes / 60
        if (settings.clock24) {
            Decimal.appendTwoDigits(sb, hour)
        } else {
            val h = hour % 12
            sb.append(if (h == 0) 12 else h)
        }
        sb.append(':')
        Decimal.appendTwoDigits(sb, minutes % 60)
        return true
    }

    private fun duration(sb: StringBuilder, seconds: Double): Boolean {
        // Negative or absurd durations are a fault of the source, not something to print.
        if (!(seconds >= 0.0 && seconds < 360_000.0)) return false
        val total = floor(seconds).toInt()
        val hours = total / 3600
        val minutes = total / 60 % 60
        if (hours > 0) {
            sb.append(hours).append(':')
            Decimal.appendTwoDigits(sb, minutes)
        } else {
            sb.append(minutes)
        }
        sb.append(':')
        Decimal.appendTwoDigits(sb, total % 60)
        return true
    }

    private fun inRange(localMillis: Double): Boolean = localMillis >= MIN_MILLIS && localMillis < MAX_MILLIS

    /** [weekday]: 0 none, 1 full name, 2 short name. */
    private fun date(sb: StringBuilder, localMillis: Double, weekday: Int, dayMonth: Boolean, year: Boolean): Boolean {
        if (!inRange(localMillis)) return false
        val days = floor(localMillis / DAY).toInt()
        if (weekday != 0) {
            // 1 January 1970 was a Thursday.
            val name = (if (german) WEEKDAYS_DE else WEEKDAYS)[((days % 7) + 11) % 7]
            if (weekday == 1) sb.append(name) else sb.append(name, 0, if (german) 2 else 3)
        }
        if (dayMonth) {
            // Days since 1970 to a calendar date, in whole-number arithmetic that fits 32 bits
            // (the well-known "civil from days" method for the Gregorian calendar).
            val z = days + 719468
            val era = (if (z >= 0) z else z - 146096) / 146097
            val dayOfEra = z - era * 146097
            val yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36524 - dayOfEra / 146096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val mp = (5 * dayOfYear + 2) / 153
            val day = dayOfYear - (153 * mp + 2) / 5 + 1
            val month = if (mp < 10) mp + 3 else mp - 9
            sb.append(day).append(if (german) ". " else " ").append((if (german) MONTHS_DE else MONTHS)[month - 1])
            if (year) sb.append(' ').append(yearOfEra + era * 400 + (if (month <= 2) 1 else 0))
        }
        return true
    }

    companion object {
        // Styles that take a time come first; see the kind check in append().
        const val TIME = 0
        const val PERIOD = 1
        const val WEEKDAY = 2
        const val WEEKDAY_SHORT = 3
        const val DAY_MONTH = 4
        const val DATE = 5
        const val SPEED = 6
        const val DISTANCE = 7
        const val TEMPERATURE = 8
        const val PERCENT = 9
        const val DURATION = 10
        const val FIXED_0 = 11
        const val FIXED_1 = 12
        const val FIXED_2 = 13
        const val FIXED_3 = 14
        const val PRESSURE = 15
        const val TEMPERATURE_FINE = 16

        private val STYLE_NAMES = arrayOf(
            "time", "period", "weekday", "weekday-short", "day-month", "date",
            "speed", "distance", "temperature", "percent", "duration",
            "0", "0.0", "0.00", "0.000", "pressure", "temperature-fine",
        )

        fun styleByName(name: String): Int = STYLE_NAMES.indexOf(name)

        fun styleName(style: Int): String = STYLE_NAMES[style]

        val styleNames: List<String> get() = STYLE_NAMES.asList()

        /** Whether the style formats a time (true) or a number (false). */
        fun styleTakesInstant(style: Int): Boolean = style <= DATE

        private const val DAY = 86_400_000.0

        // 1 January 0001 to 31 December 9999. Outside it a clock value is a fault, not a date.
        private const val MIN_MILLIS = -62_135_596_800_000.0
        private const val MAX_MILLIS = 253_402_300_800_000.0

        private val WEEKDAYS = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        private val WEEKDAYS_DE = arrayOf("Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag")
        private val MONTHS_DE = arrayOf(
            "Januar", "Februar", "März", "April", "Mai", "Juni",
            "Juli", "August", "September", "Oktober", "November", "Dezember",
        )
        private val MONTHS = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December",
        )
    }
}
