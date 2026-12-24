package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Table.AVM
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
    /** The getter, field count and nonzero replies before the first packet on HM4Q02D. */
    enum class Table(val call: Int, val size: Int, private val presets: Map<Int, Int> = emptyMap()) {
        CLIMATE(4, 39, mapOf(3 to 1, 8 to 15, 17 to 18, 18 to 18, 19 to 18, 25 to 1)),
        BODY(6, 115, mapOf(79 to 3)),
        COMFORT(7, 122, mapOf(
            2 to 1, 6 to 2, 7 to 1, 24 to 2, 25 to 2, 26 to 2, 27 to 2, 28 to 2, 29 to 2, 30 to 1,
            46 to 4, 47 to 2, 48 to 1, 54 to 1, 55 to 1, 63 to 1, 65 to 1, 66 to 1, 67 to 2, 69 to 1, 70 to 1, 71 to 2,
        )),
        TYRES(8, 15),
        PARKING(9, 35, mapOf(11 to 4)),
        /** What the car was built with. The radio remembers it, so it is known from the start. */
        HAS(10, 68),
        /** Separate, optional surround-view and recorder service. */
        AVM(4, 10);

        /** The four bytes that identify the car key must never be requested or recorded. */
        fun isRead(number: Int) = number in 0 until size && !(this == COMFORT && number in 80..83)

        fun preset(number: Int) = presets[number]?.toFloat() ?: 0f
    }

    /** Which part of the service hears an order. */
    enum class To { CLIMATE, CAMERAS, REST }

    /** One message to the service: a setting of the climate or the cameras, or some of the rest of the car together. */
    data class Order(val to: To, val settings: Map<Int, Int>)

    private val numbers = Array(Table.entries.size) { FloatArray(Table.entries[it].size) { Float.NaN } }
    private val revisions = Array(Table.entries.size) { IntArray(Table.entries[it].size) }
    private val sessions = IntArray(Table.entries.size)
    private val spoke = BooleanArray(Table.entries.size)

    /**
     * km/h. Below 0 as long as the car does not say it. A car that does not know sets all 13 bits, which is 460.74 km/h.
     * The service only knows that sign with 16 bits, and passes this one on as if it were a speed.
     */
    @Volatile
    var speed = -1f
        set(value) {
            heard = value
            field = if (value in 0f..Car.TOO_FAST) value else -1f
        }

    /** The speed as the service says it, for a report. */
    @Volatile
    private var heard = -1f

    /** Volts of the 12-volt battery, or 0. */
    @Volatile
    var volts = 0f
    /** When the engine began to run, or 0 while it does not. */
    private var started = 0L

    /** If the speed is unknown, only an explicit Park reading counts. */
    val stands @Synchronized get() = speed.let { if (it < 0) get(BODY, 1) == 7f else it < 1 }

    /** The maker's own apps only move the driver's seat in Park as well. */
    val parked @Synchronized get() = stands && get(BODY, 1) == 7f

    /** The radio is about to show its own window for the climate. */
    val opensWindow get() = climate(6) == 1

    operator fun get(table: Table, number: Int): Float = numbers[table.ordinal][number]

    /**
     * A callback or a value different from the preset proves the service has a packet. In particular,
     * climate power can start at zero (on) even if none of the other fields has changed.
     */
    @Synchronized
    fun put(table: Table, number: Int, value: Float, told: Boolean) {
        if (!table.isRead(number)) return
        if (value.compareTo(get(table, number)) != 0) {
            revisions[table.ordinal][number]++
            if (told && value.isFinite()) note("$table $number", value)
        }
        numbers[table.ordinal][number] = value
        if (value.isFinite() && (told || value != table.preset(number))) spoke[table.ordinal] = true
    }

    /** The next connection will supply a fresh snapshot, including the equipment. */
    @Synchronized
    fun forget() {
        for (table in Table.entries) forget(table)
        speed = -1f
        volts = 0f
        started = 0
        asked.clear()
        lampsTold = -1
        // A new service begins with all of them lit.
        lit.fill(1)
    }

    @Synchronized
    fun forget(table: Table) {
        sessions[table.ordinal]++
        spoke[table.ordinal] = false
        numbers[table.ordinal].fill(Float.NaN)
    }

    /** All codes are unsigned integers. NaN.toInt() would silently turn a failed read into zero. */
    private fun code(table: Table, number: Int): Int {
        val value = get(table, number)
        return if (value >= 0 && value % 1 == 0f) value.toInt() else -1
    }

    private fun climate(number: Int) = code(CLIMATE, number)
    private fun body(number: Int) = code(BODY, number)
    private fun comfort(number: Int) = code(COMFORT, number)
    private fun parking(number: Int) = code(PARKING, number)
    private fun has(number: Int) = get(HAS, number) == 1f

    /** The kind of car, as the maker counts them. */
    private val kind get() = code(HAS, 0)

    // ---- What the car tells

    /** Everything that is known, in the words of the launcher. What this car does not have, or does not say, is missing. */
    fun tells(now: Long): Map<Signal, Float> = Words().apply {
        if (speed >= 0) say(Signal.SPEED, speed)
        if (volts in 6f..18f) say(Signal.VOLTAGE, volts)
        if (spoke[BODY.ordinal]) status(now)
        if (spoke[CLIMATE.ordinal]) climate()
        if (spoke[COMFORT.ordinal]) comfort()
        if (spoke[TYRES.ordinal]) tyres()
        if (spoke[PARKING.ordinal]) parking()
        if (has(46) && get(AVM, 0).isFinite()) say(Signal.CAMERA_AROUND, code(AVM, 0) == 1)
        if (has(25) && get(AVM, 0).isFinite()) for (signal in listOf(Signal.DASHCAM_PHOTO, Signal.DASHCAM_CLIP)) say(signal, 0)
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
        for ((i, door) in DOORS.withIndex()) if (body(2 + i) in 0..1) say(door, body(2 + i))
        // An empty tank and a car that does not know look the same.
        if (body(13) in 1..100) say(Signal.FUEL, body(13))
        if (body(12) in 1..1022) say(Signal.RANGE, body(12))
        // The instrument cluster reports whole percent. The BMS reports tenths.
        if (body(104) in 1..100) say(Signal.CHARGE, body(104))
        else if (body(108) in 1..1000) say(Signal.CHARGE, body(108) / 10f)
        val runs = body(11) in 1 until 0xFFFF
        if (!has(37) && body(11) in 0 until 0xFFFF) say(Signal.RUNNING, runs)
        // The service has a factor for everything that needs one. These two have none, so they are taken as they come.
        if (!has(37) && body(11) in 0..9000) say(Signal.RPM, body(11))
        if (body(10) in 1..999_999) say(Signal.TOTAL, body(10))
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
        lamp(Signal.WARN_AIRBAG, counts, body(65))
        lamp(Signal.WARN_ABS, counts, body(61))
        lamp(Signal.WARN_STABILITY, counts, body(62))
        lamp(Signal.WARN_GEARBOX, counts, body(67))
        lamp(Signal.WARN_PARKING_BRAKE, counts, body(63))
        lamp(Signal.WARN_WASHER, counts, body(32))
        lamp(Signal.WARN_KEY, counts, body(76))
        if (has(64) && body(111) in 1..2) say(Signal.WHEEL, body(111) == 2)
    }

    /** AC1, the rear defogger, air quality and AC2 can fall silent independently. */
    private fun Words.climate() {
        val powerKnown = climate(20) == 0 && climate(3) in 0..1
        val on = climate(3) == 0
        val ac2 = climate(33) == 0
        if (powerKnown) {
            say(Signal.CLIMATE_POWER, on)
            get(CLIMATE, 16).let { if (it in SENSIBLE) say(Signal.OUTSIDE, it) }
            // Some variants keep the automatic and dual-zone flags in the equipment table.
            if (has(21) || ac2 && climate(27) == 1) {
                warmth(17)?.let { say(Signal.TEMP_LEFT, it) }
                if (climate(7) == 1 || has(22)) warmth(18)?.let { say(Signal.TEMP_RIGHT, it) }
                if (climate(4) in 0..1) say(Signal.AUTO, on && climate(4) == 1)
            }
            if (has(27) && climate(1) in 0..1) say(Signal.AQS, climate(1))
            if (!on || climate(12) in 0..8) say(Signal.FAN, if (on) climate(12) else 0)
            say(Signal.AIR, climate(8).let { if (on && it in 0..4) it else -1 })
            if (climate(2) in 0..1) say(Signal.COOL, on && climate(2) == 1)
            if (climate(9) in 0..1) say(Signal.LOOP, climate(9))
            if (climate(0) in 0..1) say(Signal.FRONT, climate(0))
        }
        if (climate(26) == 0 && climate(24) in 1..9) say(Signal.PM25, climate(24))
        // This one says 1 while it is off.
        if (has(27) && climate(26) == 0 && climate(25) in 0..1) say(Signal.IONS, climate(25) == 0)
        if (ac2) {
            get(CLIMATE, 38).let { if (it in SENSIBLE) say(Signal.INSIDE, it) }
            if (powerKnown && climate(31) in 0..1) say(Signal.MAX, on && climate(31) == 1)
            if (climate(15) in 0..1) say(Signal.ECO, climate(15))
            if (climate(35) in 0..1) say(Signal.QUICK_HEAT, climate(35))
            if (climate(34) in 1..2) say(Signal.DEFOG, climate(34) == 1)
            if (has(4) && climate(28) in 0..1) {
                say(Signal.REAR_CLIMATE, climate(28))
                if (climate(20) == 0 && climate(28) == 1) warmth(19)?.let { say(Signal.TEMP_REAR, it) }
            }
        }
        if (climate(22) == 0 && climate(21) in 0..1) say(Signal.REAR, climate(21))
    }

    /** Below 18° the dashboard says LO, above 32° HI: here that is one more step in each direction. */
    private fun warmth(number: Int) = get(CLIMATE, number).takeIf { it.isFinite() }?.coerceIn(17f, 33f)

    private fun Words.comfort() {
        for (seat in SEATS) {
            val air = seat.air ?: continue
            if (has(seat.hasHeat)) air.level(air.heats)?.let { say(seat.heat, it) }
            if (has(seat.hasVent)) air.level(air.vents)?.let { say(seat.vent, it) }
        }
        for (seat in MASSAGES) if (has(seat.has)) {
            if (comfort(seat.rubs) in 0..3) say(seat.rub, comfort(seat.rubs))
            if (comfort(seat.programmes) in 1..4) say(seat.programme, comfort(seat.programmes) - 1)
        }
        itself(56).let { if (it.isNotEmpty()) say(Signal.WARM_ITSELF, it.all { seat -> comfort(102 + seat) == 2 }) }
        itself(57).let { if (it.isNotEmpty()) say(Signal.COOL_ITSELF, it.all { seat -> comfort(106 + seat) == 2 }) }
        if (has(45)) say(Signal.ENTRY, comfort(110) == 2)
        // They fold by themselves (3), on command (33), or both.
        if (has(3) || has(33)) say(Signal.MIRRORS, comfort(60) != 1)
        if (has(3) && comfort(121) in 1..3) say(Signal.MIRRORS_FOLD, comfort(121) == 1)
        // The maker offers these to cars whose windows can be told what to do.
        if (has(23)) {
            for (window in Signal.WINDOWS) say(window, -1)
            if (comfort(113) in 1..2) say(Signal.MIRRORS_TILT, comfort(113) == 2)
        }
        if (has(18)) {
            say(Signal.ROOF, -1)
            say(Signal.SHADE, -1)
        }
        if (has(38) && comfort(70) in 1..2) say(Signal.RAIN, comfort(70) == 2)
        for ((i, lock) in LOCKS.withIndex()) if (comfort(LOCK_SAYS[i]) in 0..1) say(lock, comfort(LOCK_SAYS[i]))
        if (has(45) && place() != null) say(Signal.PLACE, places.indexOfFirst { it != null && near(it) } + 1)
        if (has(31)) {
            say(Signal.LIGHT_COLOR, if (comfort(40) == lampsTold) colorAsked else AdayoLight.color(comfort(40), lamps))
            if (comfort(72) in 0..100) say(Signal.LIGHT_LEVEL, comfort(72))
            for ((i, part) in PARTS.withIndex()) if (i == 0 || has(40)) say(part, lit[i])
        }
        if (has(43)) say(Signal.LIGHT_OUTSIDE, comfort(63) == 2)
        if (has(42)) say(Signal.LIGHT_MUSIC, comfort(75) == 2)
        if (has(2) && comfort(2) in 0..1) say(Signal.LIGHT_WELCOME, comfort(2))
    }

    /** Which tyre it is, the car says in codes nobody has seen yet. So it only counts together with the lamp, and if it tells them apart. */
    private fun Words.tyres() {
        val lamps = IntArray(3) { code(TYRES, 7 + it) }
        lamp(Signal.WARN_TYRE, true, *lamps)
        if (lamps.none { it in 1..2 }) return
        val low = WHEELS.map { code(TYRES, it) > 0 }
        val lit = 2 in lamps
        if (!lit || low.any { it } && !low.all { it }) for ((i, tyre) in Signal.TYRES.withIndex()) say(tyre, lit && low[i])
    }

    /** From left to right. The outer sensors know three steps, the inner ones seven behind and five in front; 0 is nothing in sight. */
    private fun Words.parking() {
        if (parking(25) != 0 || parking(10) != 0) return
        fun row(sensors: List<Signal>, faults: IntArray, steps: IntArray, most: Int) {
            for ((i, sensor) in sensors.withIndex()) {
                if (parking(faults[i]) != 0) continue
                val step = parking(steps[i])
                val outer = i == 0 || i == 3
                if (step !in 0..(if (outer) 3 else most)) continue
                say(sensor, if (step == 0) 3 else if (outer) step - 1 else step / 2)
            }
        }
        row(Signal.SENSORS, intArrayOf(4, 5, 6, 7), BEHIND, 7)
        // Number 11 is 1 in a car that only has them behind, and 9 is 1 while those in front are switched on.
        if (parking(11) == 1 || parking(9) != 1) return
        row(Signal.AHEAD, intArrayOf(0, 2, 3, 1), BEFORE, 5)
        if (parking(8) in 0..1) say(Signal.PARKING, parking(8))
    }

    // ---- Where the driver sits

    /** The parts of the light in the cabin that were left on: dashboard, doors, roof. The car never says. */
    private val lit = intArrayOf(1, 1, 1)

    /** The saved positions, as the car says them: both mirrors, then the seat. Null where nothing is saved. */
    var places: List<List<Int>?> = emptyList()
        @Synchronized set
        @Synchronized get

    /** Where the seat and the mirrors stand now. Null as long as the car does not say all of it. */
    @Synchronized
    fun place(): List<Int>? = PLACE_SAYS.mapIndexed { i, number ->
        // All bits set is no position: eight of them for a mirror, seven for the seat.
        comfort(number).takeIf { it in 1 until (if (i < 4) 255 else 127) } ?: return null
    }

    /** Motors do not stop at the same step twice. */
    private fun near(place: List<Int>) = place().let { now -> now != null && now.indices.all { abs(now[it] - place[it]) <= 2 } }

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
        if (!value.isFinite()) return emptyList()
        // The paired request can reuse this number before feedback arrives. Keep the bounded value.
        val n = if (signal.kind == Signal.Kind.SEATS) value.roundToInt().coerceIn(0, 3) else value.roundToInt()
        val on = n > 0
        val yes = if (on) 2 else 1
        // The climate only takes wishes while it is on.
        val awake = if (climate(3) == 1) air(0, 1) else emptyList()
        val orders = when (signal) {
            Signal.TEMP_LEFT -> awake + warmth(7, 10, n)
            // The passenger's side only follows its own wishes once the two sides are apart.
            Signal.TEMP_RIGHT -> awake + (if (climate(5) == 1) emptyList() else air(4, 1)) + warmth(20, 18, n)
            Signal.FAN -> if (on) awake + air(12, minOf(n, 8)) else air(0, 0)
            Signal.AIR -> awake + air(13, n.coerceIn(0, 4))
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
            Signal.AQS -> if (on) air(16, 2) else air(3, 0)
            Signal.REAR_CLIMATE -> air(9, yes)
            Signal.IONS -> air(17, yes)
            Signal.ECO -> air(15, yes)
            Signal.QUICK_HEAT -> air(23, yes)
            Signal.DEFOG -> air(22, yes)
            Signal.WINDOW_FL, Signal.WINDOW_FR, Signal.WINDOW_RL, Signal.WINDOW_RR -> {
                val window = Signal.WINDOWS.indexOf(signal)
                if (n == 1) rest(48 + window to 1) else rest(44 + window to yes)
            }
            // Once is a part of the way. AdayoLink asks again if it shall open all the way.
            Signal.ROOF -> rest(10 to if (on) 1 else 2)
            Signal.SHADE -> rest(11 to if (on) 1 else 2)
            Signal.RAIN -> rest(63 to yes)
            Signal.MIRRORS -> rest(31 to yes)
            Signal.MIRRORS_FOLD -> rest(7 to yes)
            Signal.MIRRORS_TILT -> rest(112 to yes)
            // These have a 2 for "leave it as it is", so on and off are 1 and 0.
            Signal.LOCK_AGAIN -> rest(0 to if (on) 1 else 0)
            Signal.LOCK_DRIVING -> rest(1 to if (on) 1 else 0)
            Signal.LIGHT_WELCOME -> rest(2 to if (on) 1 else 0)
            Signal.LOCK_SOUND -> rest(5 to if (on) 1 else 0)
            Signal.PLACE -> places.getOrNull(n - 1)?.let { place -> rest(*place.mapIndexed { i, value -> 74 + i to value }.toTypedArray()) }.orEmpty()
            Signal.LIGHT_DASH, Signal.LIGHT_DOORS, Signal.LIGHT_ROOF -> {
                val part = PARTS.indexOf(signal)
                lit[part] = if (on) 1 else 0
                rest(71 + part to lit[part])
            }
            Signal.LIGHT_MUSIC -> rest(69 to yes)
            Signal.LIGHT_OUTSIDE -> rest(57 to yes)
            Signal.CAMERA_AROUND -> if (on) camera(3, 1) else emptyList()
            Signal.DASHCAM_PHOTO -> if (on) camera(13, 6) else emptyList()
            Signal.DASHCAM_CLIP -> if (on) camera(13, 3) else emptyList()
            Signal.LIGHT_LEVEL -> rest(68 to n.coerceIn(0, 100))
            Signal.LIGHT_COLOR -> {
                colorAsked = n
                lampsTold = AdayoLight.lamps(n, lamps)
                // As the maker does it: the colour, that it counts, and how bright it was.
                val level = latest(Signal.LIGHT_LEVEL, comfort(72), now)
                rest(92 to lampsTold, 40 to 1, *if (level in 0..100) arrayOf(68 to level) else emptyArray())
            }
            else -> SEATS.firstNotNullOfOrNull { it.orders(signal, n, now) }
                ?: MASSAGES.firstNotNullOfOrNull { it.orders(signal, n) }.orEmpty()
        }
        asked[signal] = Asked(n, now)
        return orders
    }

    private fun air(number: Int, value: Int) = listOf(Order(To.CLIMATE, mapOf(number to value)))

    private fun camera(number: Int, value: Int) = listOf(Order(To.CAMERAS, mapOf(number to value)))

    private fun rest(vararg settings: Pair<Int, Int>) = if (settings.isEmpty()) emptyList() else listOf(Order(To.REST, mapOf(*settings)))

    /** LO and HI have a setting of their own. */
    private fun warmth(ends: Int, between: Int, degrees: Int) = if (degrees < 18) air(ends, 1) else if (degrees > 32) air(ends, 2) else air(between, degrees - 18)

    // ---- The seats

    /** Where the warmth and the wind of a seat stand, what they are set with, and the number that means off. */
    private class Air(val heats: Int, val vents: Int, val setHeat: Int, val setVent: Int, val off: Int)

    private class Seat(
        val heat: Signal, val vent: Signal, val hasHeat: Int, val hasVent: Int, val new: Air, val old: Air? = null,
    ) {
        fun other(signal: Signal) = when (signal) {
            heat -> vent
            vent -> heat
            else -> null
        }
    }

    /** Only the newer controllers have a second row. Wait for the type before choosing a write layout. */
    private val Seat.air get() = if (kind in NEW_SEATS) new else if (kind in 1..254) old else null

    private fun Air.level(number: Int) = (comfort(number) - off).takeIf { it in 0..3 }

    private fun Seat.orders(signal: Signal, n: Int, now: Long): List<Order>? {
        val other = other(signal) ?: return null
        val air = air ?: return emptyList()
        // The two always go together, and only one of them runs.
        val stays = if (n > 0) 0 else latest(other, air.level(if (other == heat) air.heats else air.vents) ?: 0, now)
        asked[other] = Asked(stays, now)
        return rest(air.setHeat to 1 + (if (signal == heat) n else stays), air.setVent to 1 + (if (signal == vent) n else stays))
    }

    private class Massage(val rub: Signal, val programme: Signal, val has: Int, val rubs: Int, val programmes: Int, val setRub: Int)

    private fun Massage.orders(signal: Signal, n: Int): List<Order>? = when (signal) {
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
        val to = when (order.to) {
            To.CLIMATE -> "sent climate"
            To.CAMERAS -> "sent camera"
            To.REST -> "sent"
        }
        for ((number, value) in order.settings) note("$to $number", value.toFloat())
    }

    /** A copy for the reader page. Never call Binder or share its mutable buffers with the UI. */
    class Snapshot(
        val values: FloatArray, val received: Boolean, val speed: Float?, val volts: Float,
        val session: Int, private val revisions: IntArray,
    ) {
        val available = values.any { it.isFinite() }

        /** A switch can go on and back off between two screen refreshes. */
        fun changedSince(previous: Snapshot, number: Int) =
            session == previous.session && revisions[number] != previous.revisions[number]

        fun text(number: Int): String {
            val value = values[number]
            return when {
                !value.isFinite() -> "–"
                value % 1 == 0f -> value.toInt().toString()
                else -> value.toString()
            }
        }
    }

    @Synchronized
    fun snapshot(table: Table) = Snapshot(
        numbers[table.ordinal].copyOf(), spoke[table.ordinal] || table == HAS, speed.takeIf { it >= 0 }, volts,
        sessions[table.ordinal], revisions[table.ordinal].copyOf(),
    )

    /** All numbers as they came, for those who want to find out what they mean. */
    @Synchronized
    fun asText(): String = buildString {
        fun short(value: Float) = if (value % 1 == 0f) value.toInt().toString() else value.toString()
        appendLine("  Speed $heard, volts $volts")
        for (table in Table.entries) {
            val row = snapshot(table)
            appendLine("  $table" + when {
                !row.available -> ", unavailable"
                !row.received -> ", only service defaults so far"
                else -> ""
            })
            if (row.available) for (number in row.values.indices) if (table.isRead(number)) {
                appendLine("    ${number.toString().padStart(3)}  ${table.fieldName(number)} = ${row.text(number)}")
            }
        }
        appendLine("  Last changes")
        val time = SimpleDateFormat("HH:mm:ss", Locale.US)
        for ((name, step) in steps.flatMap { (name, steps) -> steps.map { name to it } }.sortedBy { it.second.at }) appendLine("    ${time.format(step.at)}  $name = ${short(step.value)}")
    }

    companion object {
        /** The other function in the same service command, also used for immediate feedback on screen. */
        internal fun otherSeatMode(signal: Signal) = SEATS.firstNotNullOfOrNull { it.other(signal) }

        /** As long as the page waits for the car. */
        private const val PATIENCE = 2500L
        private val SENSIBLE = -39f..85f
        private val DOORS = listOf(Signal.BONNET, Signal.BOOT, Signal.DOOR_RR, Signal.DOOR_RL, Signal.DOOR_FR, Signal.DOOR_FL)
        private val BEHIND = intArrayOf(16, 18, 19, 17)
        private val BEFORE = intArrayOf(12, 14, 15, 13)
        /** The wheels in the order of [Signal.TYRES]. The car counts them clockwise. */
        private val WHEELS = intArrayOf(0, 1, 3, 2)
        private val LOCKS = listOf(Signal.LOCK_AGAIN, Signal.LOCK_DRIVING, Signal.LOCK_SOUND)
        private val LOCK_SAYS = intArrayOf(0, 1, 5)
        private val PARTS = listOf(Signal.LIGHT_DASH, Signal.LIGHT_DOORS, Signal.LIGHT_ROOF)
        /** Left mirror, right mirror, seat. In this order they are also told, from 74 on. */
        private val PLACE_SAYS = listOf(86, 87, 84, 85, 88, 89, 90)
        private val NEW_SEATS = setOf(63, 66, 67, 68, 70, 71, 74)
        private val M4 = setOf(67, 68, 70)
        private val SEATS = listOf(
            Seat(Signal.HEAT_LEFT, Signal.VENT_LEFT, 5, 9, Air(94, 98, 93, 97, 1), Air(49, 50, 14, 15, 0)),
            Seat(Signal.HEAT_RIGHT, Signal.VENT_RIGHT, 6, 10, Air(95, 99, 94, 98, 1), Air(56, 57, 55, 56, 0)),
            Seat(Signal.HEAT_RL, Signal.VENT_RL, 53, 54, Air(96, 100, 95, 99, 1)),
            Seat(Signal.HEAT_RR, Signal.VENT_RR, 53, 54, Air(97, 101, 96, 100, 1)),
        )
        private val MASSAGES = listOf(
            Massage(Signal.RUB_LEFT, Signal.PROGRAMME_LEFT, 11, 51, 54, 12),
            Massage(Signal.RUB_RIGHT, Signal.PROGRAMME_RIGHT, 12, 58, 55, 53),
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
