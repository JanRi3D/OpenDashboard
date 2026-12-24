package me.ri3d.dashboard.page

import android.content.Context
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Prefs
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Texts, numbers and units, in the language and the units the user has chosen. While the car drives this is asked many
 * times a second, and an old Android takes long to make a calendar or a format. So they are made once, or not at all.
 */
class Words(private val context: Context, private val prefs: Prefs) {
    @Suppress("DEPRECATION")
    val locale: Locale = Locale(context.getString(R.string.language_code))
    private val whole = NumberFormat.getIntegerInstance(locale)
    private val parts = NumberFormat.getNumberInstance(locale)

    operator fun get(id: Int, vararg values: Any): String =
        if (values.isEmpty()) context.getString(id) else context.getString(id, *values)

    fun count(id: Int, count: Int): String = context.resources.getQuantityString(id, count, count)

    fun apps(count: Int): String = count(R.plurals.apps, count)

    fun time(at: Long): String = clock(at).let { (hour, minute) -> two(hour, minute) }

    private fun clock(at: Long): Pair<Int, Int> {
        val minutes = (here(at) / 60_000 % (24 * 60)).toInt()
        val hour = minutes / 60
        return (if (prefs.hours24) hour else (hour + 11) % 12 + 1) to minutes % 60
    }

    private fun here(at: Long) = at + TimeZone.getDefault().getOffset(at)

    private fun two(hour: Int, minute: Int): String {
        val h = if (prefs.hours24) hour.toString().padStart(2, '0') else hour.toString()
        return h + ":" + minute.toString().padStart(2, '0')
    }

    /** "Wednesday, December 23" */
    fun date(at: Long, short: Boolean = false): String {
        val day = here(at) / 86_400_000
        val last = dates[short]
        if (last != null && last.first == day) return last.second
        return SimpleDateFormat(this[if (short) R.string.date_short else R.string.date_long], locale).format(Date(at)).also { dates[short] = day to it }
    }

    private val dates = HashMap<Boolean, Pair<Long, String>>()

    fun day(at: Long): String = SimpleDateFormat(this[R.string.date_file], locale).format(Date(at))

    fun count(value: Float): String = whole.format(value.roundToLong())

    fun decimal(value: Float, digits: Int = 1): String = parts.run {
        maximumFractionDigits = digits
        minimumFractionDigits = digits
        format(value.toDouble())
    }

    /** With a digit after the point, but only if it says something: "1", "1.5". */
    fun short(value: Float): String = parts.run {
        minimumFractionDigits = 0
        maximumFractionDigits = 1
        format(value.toDouble())
    }

    val speedUnit: String get() = this[if (prefs.miles) R.string.mph else R.string.kmh]
    val distanceUnit: String get() = this[if (prefs.miles) R.string.mi else R.string.km]
    val degreeUnit: String get() = if (prefs.fahrenheit) "°F" else "°C"

    fun speedNumber(kmh: Float): Int = far(kmh).roundToInt()

    fun speed(kmh: Float): String = "${speedNumber(kmh)} $speedUnit"

    fun distanceNumber(km: Float): String = count(far(km))

    fun distance(km: Float): String = "${distanceNumber(km)} $distanceUnit"

    /** Short ways get a digit after the point: a trip begins with 0.4 km. */
    fun way(km: Float): String = if (far(km) < 10) "${decimal(far(km))} $distanceUnit" else distance(km)

    /** How far the next turn is, as a number and a unit: rounded the more the farther away. */
    fun ahead(metres: Int): Pair<String, String> {
        val unit = if (prefs.miles) 0.3048f else 1f
        val near = metres / unit
        return when {
            near < 100 -> ((near / 10).roundToInt() * 10).toString() to this[if (prefs.miles) R.string.ft else R.string.metres]
            near < 1000 -> ((near / 50).roundToInt() * 50).toString() to this[if (prefs.miles) R.string.ft else R.string.metres]
            else -> far(metres / 1000f).let { if (it < 10) short(it) else count(it) } to distanceUnit
        }
    }

    fun degreesNumber(celsius: Float): Int = (if (prefs.fahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()

    /** "−2°", with a real minus. */
    fun degrees(celsius: Float): String = signed(degreesNumber(celsius)) + "°"

    fun signed(value: Int): String = (if (value < 0) "−" else "") + abs(value)

    /** "24 min", "1 h 5 min" */
    fun duration(seconds: Long): String {
        val minutes = seconds / 60
        return if (minutes < 60) this[R.string.minutes, minutes.toInt()]
        else this[R.string.hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt()]
    }

    /** "4:02" */
    fun length(seconds: Int): String =
        if (seconds < 3600) "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
        else "${seconds / 3600}:${(seconds / 60 % 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"

    private fun far(km: Float) = if (prefs.miles) km * 0.621371f else km
}
