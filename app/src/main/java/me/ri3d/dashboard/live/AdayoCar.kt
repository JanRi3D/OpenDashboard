package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Table.BODY
import me.ri3d.dashboard.live.AdayoCar.Table.CLIMATE
import me.ri3d.dashboard.live.AdayoCar.Table.COMFORT
import me.ri3d.dashboard.live.AdayoCar.Table.HAS
import me.ri3d.dashboard.live.AdayoCar.Table.PARKING
import me.ri3d.dashboard.live.AdayoCar.Table.TYRES
import java.text.SimpleDateFormat
import java.util.EnumMap
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The car as an ADAYO radio knows it: tables of bare numbers in a service of the maker. This class keeps them and knows
 * what they mean, in both directions; [AdayoLink] is the one that speaks with the service.
 * What stands behind each number, and which ones are still a riddle, is written down in docs/adayo.md.
 */
class AdayoCar {
    /** The tables: the call that reads from one, how many numbers it has, and which are not 0 before the car has spoken. */
    enum class Table(val call: Int, val size: Int, vararg val preset: Int) {
        CLIMATE(4, 39, 3, 8, 17, 18, 19, 25),
        BODY(6, 115, 79),
        COMFORT(7, 122, 2, 6, 7, 24, 25, 26, 27, 28, 29, 30, 46, 47, 48, 54, 55, 63, 65, 66, 67, 69, 70, 71),
        TYRES(8, 15),
        PARKING(9, 35, 11),
        /** What the car was built with. The radio remembers it, so it is known from the start. */
        HAS(10, 68);

        /** 80 to 83 name the key of the car, which is nobody's business. The other two change all the time, for nothing. */
        fun isRead(number: Int) = !(this == COMFORT && (number in 80..83 || number == 91) || this == BODY && number == 94)
    }

    /** One message to the service: a setting of the climate, or some of the rest of the car together. */
    data class Order(val climate: Boolean, val settings: Map<Int, Int>)

    private val numbers = Array(Table.entries.size) { FloatArray(Table.entries[it].size) }
    private val spoke = BooleanArray(Table.entries.size)

    /**
     * km/h. Below 0 as long as the car does not say it. A car that does not know sets all 13 bits, which is 460.74 km/h.
     * The service only knows that sign with 16 bits, and passes this one on as if it were a speed.
     */
    @Volatile
    var speed = -1f
        set(value) {
            heard = value
            field = if (value < Car.TOO_FAST) value else -1f
        }

    /** The speed as the service says it, for a report. */
    @Volatile
    private var heard = -1f

    /** Volts of the 12-volt battery, or 0. */
    var volts = 0f
    /** When the engine began to run, or 0 while it does not. */
    private var started = 0L

    /** Only then the car may be told something. As long as it does not say how fast it is, a lever in P will do. */
    val stands get() = if (speed < 0) body(1) == 7 else speed < 1

    /** The radio is about to show its own window for the climate. */
    val opensWindow get() = climate(6) == 1

    operator fun get(table: Table, number: Int): Float = numbers[table.ordinal][number]

    /**
     * Keeps a number. The service answers with presets until the car has spoken; [told] says that it has, and so does a
     * number that is no preset.
     */
    @Synchronized
    fun put(table: Table, number: Int, value: Float, told: Boolean) {
        if (told && value != get(table, number)) note("$table $number", value)
        numbers[table.ordinal][number] = value
        if (told || value != 0f && number !in table.preset) spoke[table.ordinal] = true
    }

    /** The service has gone. What the car was built with stays true. */
    fun forget() {
        spoke.fill(false)
        speed = -1f
        volts = 0f
        started = 0
        asked.clear()
    }

    private fun climate(number: Int) = get(CLIMATE, number).toInt()
    private fun body(number: Int) = get(BODY, number).toInt()
    private fun comfort(number: Int) = get(COMFORT, number).toInt()
    private fun parking(number: Int) = get(PARKING, number).toInt()
    private fun has(number: Int) = get(HAS, number) == 1f

    /** The kind of car, as the maker counts them. */
    private val kind get() = get(HAS, 0).toInt()

    // ---- What the car tells

    /** Everything that is known, in the words of the launcher. What this car does not have, or does not say, is missing. */
    fun tells(now: Long): Map<Signal, Float> = Words().apply {
        if (speed >= 0) say(Signal.SPEED, speed)
        if (volts in 6f..18f) say(Signal.VOLTAGE, volts)
        if (spoke[BODY.ordinal]) status(now)
        if (spoke[CLIMATE.ordinal]) climate()
        if (spoke[COMFORT.ordinal]) comfort()
        if (spoke[TYRES.ordinal]) lamp(Signal.WARN_TYRE, true, *IntArray(3) { get(TYRES, 7 + it).toInt() })
        if (spoke[PARKING.ordinal]) parking()
    }.all

    private class Words {
        val all = EnumMap<Signal, Float>(Signal::class.java)

        fun say(signal: Signal, value: Number) {
            all[signal] = value.toFloat()
        }

        fun say(signal: Signal, on: Boolean) = say(signal, if (on) 1 else 0)

        /** Lamps of the dashboard: 1 is off, 2 is on, and 0 does not say. */
        fun lamp(signal: Signal, counts: Boolean, vararg states: Int) {
            if (states.any { it == 1 || it == 2 }) say(signal, counts && 2 in states)
        }
    }

    private fun Words.status(now: Long) {
        // P, R, N and D count down from 7. A manual gearbox says something else, or nothing.
        if (body(1) in 4..7) say(Signal.GEAR, 7 - body(1))
        for ((i, door) in DOORS.withIndex()) say(door, body(2 + i) == 1)
        // An empty tank and a car that does not know look the same.
        if (body(13) in 1..100) say(Signal.FUEL, body(13))
        if (body(12) in 1..1022) say(Signal.RANGE, body(12))
        val runs = body(11) in 1 until 0xFFFF
        if (get(HAS, 37) != 1f) say(Signal.RUNNING, runs)
        if (!runs) started = 0 else if (started == 0L) started = now
        // Every car lights its lamps until the engine runs, and a moment longer. That is no reason to worry.
        val steady = runs && now - started >= 5000
        lamp(Signal.WARN_OIL, steady, body(27))
        lamp(Signal.WARN_BATTERY, steady, body(28))
        // Some cars drive without their engine.
        val counts = steady || speed >= 1
        lamp(Signal.WARN_COOLANT, counts, body(29), body(30))
        lamp(Signal.WARN_BRAKES, counts, body(31), body(64))
        lamp(Signal.WARN_ENGINE, counts, body(33), body(34))
        lamp(Signal.WARN_STEERING, counts, body(60))
        if (has(64)) say(Signal.WHEEL, body(111) == 2)
    }

    /** Three control units speak in here, and each of them can fall silent for itself: that is what 20, 22 and 33 say. */
    private fun Words.climate() {
        val on = climate(3) == 0
        if (climate(20) == 0) {
            get(CLIMATE, 16).let { if (it in SENSIBLE) say(Signal.OUTSIDE, it) }
            // Without an automatic, the car only knows warmer and colder. That is no temperature.
            if (climate(27) == 1) {
                say(Signal.TEMP_LEFT, warmth(17))
                if (climate(7) == 1) say(Signal.TEMP_RIGHT, warmth(18))
                say(Signal.AUTO, on && climate(4) == 1)
            }
            say(Signal.FAN, if (on) climate(12).coerceAtMost(8) else 0)
            say(Signal.AIR, climate(8).let { if (it in 0..3) it else -1 })
            say(Signal.COOL, on && climate(2) == 1)
            say(Signal.LOOP, climate(9) == 1)
            say(Signal.FRONT, climate(0) == 1)
        }
        if (climate(33) == 0) {
            get(CLIMATE, 38).let { if (it in SENSIBLE) say(Signal.INSIDE, it) }
            say(Signal.MAX, on && climate(31) == 1)
        }
        if (climate(22) == 0) say(Signal.REAR, climate(21) == 1)
    }

    /** Below 18° the dashboard says LO, above 32° HI: here that is one more step in each direction. */
    private fun warmth(number: Int) = get(CLIMATE, number).coerceIn(17f, 33f)

    private fun Words.comfort() {
        for (seat in SEATS) {
            if (has(seat.has)) say(seat.heat, seat.level(seat.air.heats))
            if (has(seat.has + 4)) say(seat.vent, seat.level(seat.air.vents))
            if (has(seat.has + 6)) {
                say(seat.rub, comfort(seat.rubs).coerceIn(0, 3))
                say(seat.programme, (comfort(seat.programmes) - 1).coerceIn(0, 3))
            }
        }
        itself(56).let { if (it.isNotEmpty()) say(Signal.WARM_ITSELF, it.all { seat -> comfort(102 + seat) == 2 }) }
        itself(57).let { if (it.isNotEmpty()) say(Signal.COOL_ITSELF, it.all { seat -> comfort(106 + seat) == 2 }) }
        if (has(45)) say(Signal.ENTRY, comfort(110) == 2)
        // They fold by themselves (3), on command (33), or both.
        if (has(3) || has(33)) say(Signal.MIRRORS, comfort(60) != 1)
        if (has(31)) {
            say(Signal.LIGHT_COLOR, if (comfort(40) == lampsTold) colorAsked else AdayoLight.color(comfort(40), lamps))
            if (comfort(72) in 0..100) say(Signal.LIGHT_LEVEL, comfort(72))
        }
        if (has(43)) say(Signal.LIGHT_OUTSIDE, comfort(63) == 2)
    }

    /** From left to right. The outer sensors know three steps and the inner ones seven; 0 is nothing in sight. */
    private fun Words.parking() {
        if (parking(25) == 1 || parking(10) == 1) return
        for ((i, sensor) in Signal.SENSORS.withIndex()) {
            if (parking(4 + i) == 1) continue
            val step = parking(BEHIND[i])
            say(sensor, if (step == 0) 3 else if (i == 0 || i == 3) step - 1 else step / 2)
        }
    }

    // ---- What the car is told

    /** What was asked of the car a moment ago. It takes a while until the tables show it. */
    private class Asked(val value: Int, val at: Long)

    private val asked = HashMap<Signal, Asked>()
    /** The colour that was asked for last, and what the lamps were told for it. */
    private var colorAsked = 0
    private var lampsTold = -1

    private fun latest(signal: Signal, told: Int, now: Long) = asked[signal]?.takeIf { now - it.at < PATIENCE }?.value ?: told

    /** What the service has to hear so that a wish comes true, message by message. */
    fun orders(signal: Signal, value: Float, now: Long): List<Order> {
        val n = value.roundToInt()
        val on = n > 0
        val yes = if (on) 2 else 1
        // The climate only takes wishes while it is on.
        val awake = if (climate(3) == 1) air(0, 1) else emptyList()
        val orders = when (signal) {
            Signal.TEMP_LEFT -> awake + warmth(7, 10, n)
            // The passenger's side only follows its own wishes once the two sides are apart.
            Signal.TEMP_RIGHT -> awake + (if (climate(5) == 1) emptyList() else air(4, 1)) + warmth(20, 18, n)
            Signal.FAN -> if (on) awake + air(12, minOf(n, 8)) else air(0, 0)
            Signal.AIR -> awake + air(13, n.coerceIn(0, 3))
            Signal.AUTO -> if (on) awake + air(1, 1) else air(1, 0)
            Signal.COOL -> if (on) awake + air(2, 1) else air(2, 0)
            Signal.MAX -> air(19, yes)
            Signal.LOOP -> air(3, if (on) 1 else 0)
            Signal.FRONT -> air(5, if (on) 1 else 0)
            Signal.REAR -> air(6, if (on) 1 else 0)
            Signal.WHEEL -> rest(120 to yes)
            Signal.ENTRY -> rest(109 to yes)
            Signal.WARM_ITSELF -> rest(*itself(56).map { 101 + it to yes }.toTypedArray())
            Signal.COOL_ITSELF -> rest(*itself(57).map { 105 + it to yes }.toTypedArray())
            Signal.MIRRORS -> rest(31 to yes)
            Signal.LIGHT_OUTSIDE -> rest(57 to yes)
            Signal.LIGHT_LEVEL -> rest(68 to n.coerceIn(0, 100))
            Signal.LIGHT_COLOR -> {
                colorAsked = n
                lampsTold = AdayoLight.lamps(n, lamps)
                // As the maker does it: the colour, that it counts, and how bright it was.
                val level = latest(Signal.LIGHT_LEVEL, comfort(72), now)
                rest(92 to lampsTold, 40 to 1, *if (level in 0..100) arrayOf(68 to level) else emptyArray())
            }
            else -> SEATS.firstNotNullOfOrNull { it.orders(signal, n.coerceIn(0, 3), now) }.orEmpty()
        }
        asked[signal] = Asked(n, now)
        return orders
    }

    private fun air(number: Int, value: Int) = listOf(Order(true, mapOf(number to value)))

    private fun rest(vararg settings: Pair<Int, Int>) = if (settings.isEmpty()) emptyList() else listOf(Order(false, mapOf(*settings)))

    /** LO and HI have a setting of their own. */
    private fun warmth(ends: Int, between: Int, degrees: Int) = if (degrees < 18) air(ends, 1) else if (degrees > 32) air(ends, 2) else air(between, degrees - 18)

    // ---- The seats

    /** Where the warmth and the wind of a seat stand, what they are set with, and the number that means off. */
    private class Air(val heats: Int, val vents: Int, val setHeat: Int, val setVent: Int, val off: Int)

    /** A front seat. [has] is where the equipment begins: heating, 4 further ventilation, and 6 further massage. */
    private class Seat(
        val heat: Signal, val vent: Signal, val rub: Signal, val programme: Signal,
        val has: Int, val rubs: Int, val programmes: Int, val setRub: Int, val old: Air, val new: Air,
    )

    /** Newer cars have a control unit in each seat, with numbers of its own. */
    private val Seat.air get() = if (kind in NEW_SEATS) new else old

    private fun Seat.level(number: Int) = (comfort(number) - air.off).coerceIn(0, 3)

    private fun Seat.orders(signal: Signal, n: Int, now: Long): List<Order>? = when (signal) {
        // The two always go together, and only one of them runs.
        heat, vent -> {
            val other = if (signal == heat) vent else heat
            val stays = if (n > 0) 0 else latest(other, level(if (other == heat) air.heats else air.vents), now)
            asked[other] = Asked(stays, now)
            rest(air.setHeat to 1 + (if (signal == heat) n else stays), air.setVent to 1 + (if (signal == vent) n else stays))
        }
        // From off, a massage has to be told its programme as well.
        rub -> rest(setRub to n + 1) + if (n > 0 && comfort(rubs) == 0) rest(setRub + 1 to comfort(programmes).coerceIn(1, 5)) else emptyList()
        programme -> rest(setRub + 1 to n + 1)
        else -> null
    }

    /** The front seats that can warm (56) or cool (57) by themselves: 0 for the driver's, 1 for the passenger's. */
    private fun itself(first: Int) = (0..1).filter { has(first + 2 * it) && has((if (first == 56) 5 else 9) + it) }

    /** How the lamps of this car want to hear a colour. */
    private val lamps get() = if (kind !in M4) null else when (get(HAS, 8).toInt()) {
        0 -> AdayoLight.TINTED
        7 -> AdayoLight.DEEP
        else -> null
    }

    // ---- For a report

    private class Step(val at: Long, val value: Float)

    /** The last changes of each number, and what was sent. They show what a door or a button does to them. */
    private val steps = HashMap<String, ArrayDeque<Step>>()

    private fun note(name: String, value: Float) {
        val last = steps.getOrPut(name) { ArrayDeque() }
        last += Step(System.currentTimeMillis(), value)
        if (last.size > 10) last.removeFirst()
    }

    @Synchronized
    fun sent(order: Order) {
        for ((number, value) in order.settings) note(if (order.climate) "sent climate $number" else "sent $number", value.toFloat())
    }

    /** All numbers as they came, for those who want to find out what they mean. */
    @Synchronized
    fun asText(): String = buildString {
        fun short(value: Float) = if (value % 1 == 0f) value.toInt().toString() else value.toString()
        appendLine("  Speed $heard, volts $volts")
        for (table in Table.entries) {
            appendLine("  $table" + if (spoke[table.ordinal] || table == HAS) "" else ", not heard of yet")
            for ((i, row) in numbers[table.ordinal].toList().chunked(10).withIndex()) appendLine("    %3d  ".format(i * 10) + row.joinToString(" ") { short(it) })
        }
        appendLine("  Last changes")
        val time = SimpleDateFormat("HH:mm:ss", Locale.US)
        for ((name, step) in steps.flatMap { (name, steps) -> steps.map { name to it } }.sortedBy { it.second.at }) appendLine("    ${time.format(step.at)}  $name = ${short(step.value)}")
    }

    private companion object {
        /** As long as the page waits for the car. */
        const val PATIENCE = 2500L
        val SENSIBLE = -39f..85f
        val DOORS = listOf(Signal.BONNET, Signal.BOOT, Signal.DOOR_RR, Signal.DOOR_RL, Signal.DOOR_FR, Signal.DOOR_FL)
        val BEHIND = intArrayOf(16, 18, 19, 17)
        val NEW_SEATS = setOf(63, 66, 67, 68, 70, 71, 74)
        val M4 = setOf(67, 68, 70)
        val SEATS = listOf(
            Seat(Signal.HEAT_LEFT, Signal.VENT_LEFT, Signal.RUB_LEFT, Signal.PROGRAMME_LEFT, 5, 51, 54, 12, Air(49, 50, 14, 15, 0), Air(94, 98, 93, 97, 1)),
            Seat(Signal.HEAT_RIGHT, Signal.VENT_RIGHT, Signal.RUB_RIGHT, Signal.PROGRAMME_RIGHT, 6, 58, 55, 53, Air(56, 57, 55, 56, 0), Air(95, 99, 94, 98, 1)),
        )
    }
}

/**
 * The colours of the light in the cabin. Its lamps are not as evenly strong as those of a screen, so for some cars the
 * maker has written down what to tell them for each of 63 colours. In all others a colour is simply itself.
 */
object AdayoLight {
    val TINTED = intArrayOf(
        0x0230E6, 0x0230C6, 0x0730CF, 0x072FF4, 0x032BFD, 0x0322FF, 0x0826FF, 0x081DFF, 0x0319FF, 0x030FFF, 0x0911FF, 0x0D13FE, 0x0D1FFC,
        0x0F1FE4, 0x0F13EE, 0x1011C9, 0x100EA4, 0x100E81, 0x100D60, 0x10188F, 0x101667, 0x10229D, 0xFF0000, 0xFF4B09, 0xFF4830, 0x823834,
        0x101E75, 0x101C52, 0x101C3E, 0xFF7B04, 0x82380D, 0xC89901, 0x10200B, 0x102401, 0x102329, 0x10270E, 0x102B01, 0x0F2C42, 0x0F2F0A,
        0x0E2F01, 0x0C300D, 0x0B3001, 0x0D5056, 0x0E4684, 0x093043, 0x08300B, 0x073000, 0x033040, 0x03300B, 0x023000, 0x003000, 0x003009,
        0x00303A, 0x01307A, 0x0530A3, 0x013097, 0x0A308A, 0x0B78AF, 0x0F2CB1, 0x10287D, 0x0F27D1, 0x0D29F7, 0x1030FF,
    )
    val DEEP = intArrayOf(
        0x1270FA, 0x1CBCFA, 0x1655F4, 0x1955F4, 0x1464FD, 0x0A50FF, 0x0F4BFF, 0x0A2D9B, 0x0F3CFF, 0x0537FF, 0x8B5BFF, 0x0F0A28, 0x0C031E,
        0xF7A5E4, 0xF465EE, 0xFF2AF8, 0xFF00FF, 0xFF194B, 0xFF1423, 0x3C142D, 0x822D32, 0xFF9187, 0xFF0000, 0xFF4B09, 0xFF4830, 0xFD7234,
        0x553232, 0xFF5F02, 0xFF953D, 0xFF7B04, 0xFD870D, 0xFF9901, 0xFFAC0B, 0xFFBE01, 0x7D3700, 0x827800, 0xC3FF00, 0x87FF69, 0x8CFF66,
        0x9BFF4B, 0x32A528, 0x41C326, 0x34822A, 0x37692D, 0x41DC8C, 0x2DF05F, 0x28FF55, 0x0FC823, 0x0AE61E, 0x00FF00, 0x0ABE28, 0x0AAF32,
        0x14B41E, 0x19B432, 0x0F7850, 0x0DA05A, 0x1EB9A5, 0x2DA59B, 0x37482D, 0xD2EB91, 0x2A232D, 0x0A2369, 0xBEFFFF,
    )

    /** The same 63 as the eye sees them. The last one is white. */
    private val SCREEN = intArrayOf(
        0x26FDE6, 0x20FFC6, 0x6CFFCF, 0x71F8F4, 0x32E4FD, 0x37B5FF, 0x85C8FF, 0x8798FF, 0x4587FF, 0x4D50FF, 0x8B5BFF, 0xCC64FE, 0xD0A3FC,
        0xF7A5E4, 0xF465EE, 0xFF5CC9, 0xFF49A4, 0xFF4C81, 0xFF4460, 0xFF7D8F, 0xFF7567, 0xFFB69D, 0xFF2E03, 0xFF4B09, 0xFF4830, 0xFF7234,
        0xFF9D75, 0xFF9252, 0xFF953E, 0xFF7B04, 0xFF870D, 0xFF9901, 0xFFAC0B, 0xFFBE01, 0xFFB729, 0xFED10E, 0xFBE301, 0xF6EA42, 0xE9F70A,
        0xDDFB01, 0xBEFF0D, 0xABFF01, 0xCDFD56, 0xE1F784, 0x89FF43, 0x78FF0B, 0x69FF00, 0x31FF40, 0x28FF0B, 0x20FF00, 0x03FF00, 0x05FF09,
        0x07FF3A, 0x09FF7A, 0x56FFA3, 0x12FF97, 0x98FF8A, 0xB4FEAF, 0xF0E9B1, 0xFCD47D, 0xF7D1D1, 0xD2D8F7, 0xFFFFFF,
    )

    /** What the lamps have to be told so that a colour looks like it does on the screen. */
    fun lamps(color: Int, table: IntArray?): Int {
        if (table == null) return color
        val (turn, strength) = hue(color)
        // What is nearly white has no hue to go by. For the rest it counts more than how strong it is.
        val nearest = if (strength < .2f) SCREEN.lastIndex else SCREEN.indices.minBy {
            val (otherTurn, otherStrength) = hue(SCREEN[it])
            val away = abs((turn - otherTurn + 540) % 360 - 180) * PI / 180
            hypot(away * minOf(strength, otherStrength), (strength - otherStrength) / 2.0)
        }
        return table[nearest]
    }

    /** The colour to show for what the lamps say. */
    fun color(lamps: Int, table: IntArray?): Int {
        if (table == null || lamps == 0) return lamps
        fun away(other: Int) = (0..16 step 8).sumOf { abs((lamps shr it and 255) - (other shr it and 255)) }
        return SCREEN[table.indices.minBy { away(table[it]) }]
    }

    /** Degrees around the wheel of colours, and how far a colour is from white, from 0 to 1. */
    private fun hue(color: Int): Pair<Float, Float> {
        val r = color shr 16 and 255
        val g = color shr 8 and 255
        val b = color and 255
        val most = maxOf(r, g, b)
        val spread = most - minOf(r, g, b)
        if (spread == 0) return 0f to 0f
        val part = when (most) {
            r -> (g - b).toFloat() / spread + 6
            g -> (b - r).toFloat() / spread + 2
            else -> (r - g).toFloat() / spread + 4
        }
        return part * 60 % 360 to spread / most.toFloat()
    }
}
