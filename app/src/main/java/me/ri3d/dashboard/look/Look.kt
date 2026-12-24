package me.ri3d.dashboard.look

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** The colours of one time of day. */
class Palette(
    /** The large, open areas: behind the clock, behind an open page. */
    val sky: Int,
    /** The calmer areas: the bar, the right half of the home screen, side bars. */
    val ground: Int,
    val text: Int,
    val muted: Int,
    /** Buttons and tiles, and the line around them. */
    val tile: Int,
    val edge: Int,
    /** Thin lines between areas and rows. */
    val line: Int,
    /** The strokes of the speed scale that have not been reached. */
    val tick: Int,
    val light: Boolean,
)

/** The one colour that stands out. [top] is for dark skies, [low] for light ones, [ink] is written on it. */
class Accent(val top: Int, val low: Int, val ink: Int)

enum class Hour { DAWN, DAY, DUSK, NIGHT }

/** The colours a page is drawn with. */
class Look(val palette: Palette, val accent: Accent) {
    val main: Int get() = if (palette.light) accent.low else accent.top
}

object Looks {
    val DAWN = Palette(
        sky = rgb(0xCDCFE6), ground = rgb(0xE6E7F2), text = rgb(0x1B1D33), muted = rgb(0x474A6A),
        tile = rgb(0xFBFBFE), edge = rgb(0xB9BCD6), line = rgb(0xCDCFE6), tick = 0x6B1B1D33, light = true,
    )
    val DAY = Palette(
        sky = rgb(0xC5DEE2), ground = rgb(0xE2EBE8), text = rgb(0x0E2526), muted = rgb(0x3B5553),
        tile = rgb(0xFBFDFC), edge = rgb(0xAFC4BE), line = rgb(0xC9D8D3), tick = 0x6B0E2526, light = true,
    )
    val DUSK = Palette(
        sky = rgb(0x55374F), ground = rgb(0x22151F), text = rgb(0xFFF3EA), muted = rgb(0xDCC3CC),
        tile = rgb(0x3A2735), edge = rgb(0x5F4358), line = rgb(0x3A2735), tick = 0x75FFF3EA, light = false,
    )
    val NIGHT = Palette(
        sky = rgb(0x15302F), ground = rgb(0x0B1B1C), text = rgb(0xF2F6F1), muted = rgb(0xA9C2BD),
        tile = rgb(0x1A3231), edge = rgb(0x335552), line = rgb(0x1F3B3A), tick = 0x75E4EDDD, light = false,
    )

    /** While the car warns, the home screen above the bar is drawn with these. */
    val WARNING = Palette(
        sky = rgb(0x8E1A11), ground = rgb(0x6B110A), text = rgb(0xFFFFFF), muted = rgb(0xFFD9D2),
        tile = rgb(0x7A150D), edge = rgb(0xC4584C), line = rgb(0xC4584C), tick = 0x73FFE6E1, light = false,
    )

    val AMBER = Accent(rgb(0xFFB063), rgb(0xFF8F45), rgb(0x1C1712))
    val MINT = Accent(rgb(0x96EBD7), rgb(0x51C9AC), rgb(0x0D211C))
    val BLUE = Accent(rgb(0xACD8FF), rgb(0x66B8FF), rgb(0x0D1B29))

    fun palette(hour: Hour): Palette = when (hour) {
        Hour.DAWN -> DAWN
        Hour.DAY -> DAY
        Hour.DUSK -> DUSK
        Hour.NIGHT -> NIGHT
    }

    /**
     * The sky at this time. Where the place is known, the height of the sun decides: dawn and dusk are the time in
     * which it stands between 6° below and 8° above the horizon. Elsewhere it goes by the clock.
     */
    fun hour(at: Long, latitude: Double? = null, longitude: Double? = null): Hour {
        val time = Calendar.getInstance().apply { timeInMillis = at }
        if (latitude == null || longitude == null) return when (time[Calendar.HOUR_OF_DAY]) {
            in 6..8 -> Hour.DAWN
            in 9..16 -> Hour.DAY
            in 17..20 -> Hour.DUSK
            else -> Hour.NIGHT
        }
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = at }
        val hours = utc[Calendar.HOUR_OF_DAY] + utc[Calendar.MINUTE] / 60.0
        val day = 2 * PI / 365 * (utc[Calendar.DAY_OF_YEAR] - 1 + (hours - 12) / 24)
        val tilt = 0.006918 - 0.399912 * cos(day) + 0.070257 * sin(day) - 0.006758 * cos(2 * day) + 0.000907 * sin(2 * day)
        val late = 229.18 * (0.000075 + 0.001868 * cos(day) - 0.032077 * sin(day) - 0.014615 * cos(2 * day) - 0.040849 * sin(2 * day))
        // 0 at noon, negative before it.
        val angle = (((hours * 60 + late + 4 * longitude) / 4 - 180) % 360 + 540) % 360 - 180
        val north = Math.toRadians(latitude)
        val height = Math.toDegrees(asin(sin(north) * sin(tilt) + cos(north) * cos(tilt) * cos(Math.toRadians(angle))))
        return when {
            height > 8 -> Hour.DAY
            height < -6 -> Hour.NIGHT
            angle < 0 -> Hour.DAWN
            else -> Hour.DUSK
        }
    }
}

/** The colours only the settings use. They are always drawn as at night, like the workshop behind the shop. */
object Shop {
    val DIVIDER = rgb(0x2B4A48)
    val SWITCH_EDGE = rgb(0x7FA09A)
    val DANGER = rgb(0xFFC3B7)
    val DANGER_EDGE = rgb(0xF0A89A)
    val SLIDER = rgb(0x2A5653)
    /** The sky in the plan of the home screen. */
    val PREVIEW = rgb(0x21484A)
    /** Longer texts in a dialog. */
    val SOFT = rgb(0xC3D6D2)
}

fun rgb(value: Int): Int = value or (0xFF shl 24)

/** The same colour, seen through: [part] of 0 is nothing, 1 is all of it. */
fun Int.fade(part: Float): Int = (this and 0xFFFFFF) or (((this ushr 24) * part + 0.5f).toInt() shl 24)

/** [part] of the way from this colour to [other]. */
fun Int.mix(other: Int, part: Float): Int {
    var out = 0
    for (shift in intArrayOf(24, 16, 8, 0)) {
        val a = this ushr shift and 0xFF
        val b = other ushr shift and 0xFF
        out = out or ((a + (b - a) * part + 0.5f).toInt() shl shift)
    }
    return out
}
