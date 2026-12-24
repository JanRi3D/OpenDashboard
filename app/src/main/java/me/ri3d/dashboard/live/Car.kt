package me.ri3d.dashboard.live

import kotlin.math.roundToInt

/**
 * Everything a car can tell, and what can be changed in it. The [key] is the name on the open interface,
 * see docs/car-interface.md. Every value is a number: km, km/h, °C, %, bar, or 0 and 1.
 * What never stands still has a [step]: less than that is not worth drawing the screen again.
 */
enum class Signal(val key: String, val kind: Kind, val step: Float = 0f) {
    SPEED("speed", Kind.READ, .5f),
    /** 0 P, 1 R, 2 N, 3 D, from 11 on the first, second … gear. */
    GEAR("gear", Kind.READ),
    RPM("rpm", Kind.READ, 50f),
    COOLANT("coolant", Kind.READ),
    FUEL("fuel", Kind.READ),
    RANGE("range", Kind.READ),
    RUNNING("running", Kind.READ),
    INSIDE("inside", Kind.READ),
    OUTSIDE("outside", Kind.READ),
    VOLTAGE("voltage", Kind.READ),
    USE("use", Kind.READ),
    OIL("oil", Kind.READ),
    TOTAL("total", Kind.READ),
    FAULTS("faults", Kind.READ),
    CHARGE("charge", Kind.READ),
    /** Air quality level, 1 to 9, without a concentration unit. */
    PM25("pm25", Kind.READ),
    CLIMATE_POWER("climate.power", Kind.READ),
    TEMP_REAR("climate.rear.temp", Kind.READ),

    /** 1 is open. */
    DOOR_FL("door.fl", Kind.READ),
    DOOR_FR("door.fr", Kind.READ),
    DOOR_RL("door.rl", Kind.READ),
    DOOR_RR("door.rr", Kind.READ),
    BOOT("door.boot", Kind.READ),
    BONNET("door.bonnet", Kind.READ),

    /** 1 is too low. */
    TYRE_FL("tyre.fl", Kind.READ),
    TYRE_FR("tyre.fr", Kind.READ),
    TYRE_RL("tyre.rl", Kind.READ),
    TYRE_RR("tyre.rr", Kind.READ),

    /** Room behind the car, from left to right: 0 very close, 1 close, 2 some room, more is free. */
    REAR_1("rear.1", Kind.READ),
    REAR_2("rear.2", Kind.READ),
    REAR_3("rear.3", Kind.READ),
    REAR_4("rear.4", Kind.READ),

    /** The same in front of the car, from left to right as the driver sees it. */
    FRONT_1("front.1", Kind.READ),
    FRONT_2("front.2", Kind.READ),
    FRONT_3("front.3", Kind.READ),
    FRONT_4("front.4", Kind.READ),
    /** 1 while the car wants its parking sensors to be seen, in any gear. */
    PARKING("parking", Kind.READ),

    WARN_OIL("warn.oil", Kind.WARN),
    WARN_BRAKES("warn.brakes", Kind.WARN),
    WARN_COOLANT("warn.coolant", Kind.WARN),
    WARN_STEERING("warn.steering", Kind.WARN),
    WARN_AIRBAG("warn.airbag", Kind.WARN),
    WARN_ABS("warn.abs", Kind.WARN),
    WARN_STABILITY("warn.stability", Kind.WARN),
    WARN_GEARBOX("warn.gearbox", Kind.WARN),
    WARN_PARKING_BRAKE("warn.parkingbrake", Kind.WARN),
    WARN_BATTERY("warn.battery", Kind.WARN),
    WARN_ENGINE("warn.engine", Kind.WARN),
    WARN_TYRE("warn.tyre", Kind.WARN),
    WARN_WASHER("warn.washer", Kind.WARN),
    WARN_KEY("warn.key", Kind.WARN),

    TEMP_LEFT("climate.left", Kind.CLIMATE),
    TEMP_RIGHT("climate.right", Kind.CLIMATE),
    /** 0 to 8. */
    FAN("climate.fan", Kind.CLIMATE),
    /** 0 face, 1 face and feet, 2 feet, 3 feet and window, 4 windscreen only. */
    AIR("climate.air", Kind.CLIMATE),
    AUTO("climate.auto", Kind.CLIMATE),
    COOL("climate.cool", Kind.CLIMATE),
    MAX("climate.max", Kind.CLIMATE),
    LOOP("climate.loop", Kind.CLIMATE),
    FRONT("climate.front", Kind.CLIMATE),
    REAR("climate.rear", Kind.CLIMATE),
    AQS("climate.aqs", Kind.CLIMATE),
    REAR_CLIMATE("climate.rear.active", Kind.CLIMATE),
    IONS("climate.ions", Kind.CLIMATE),
    ECO("climate.eco", Kind.CLIMATE),
    QUICK_HEAT("climate.quickheat", Kind.CLIMATE),
    DEFOG("climate.defog", Kind.CLIMATE),

    /** 0 to 3 each. */
    HEAT_LEFT("seat.left.heat", Kind.SEATS),
    HEAT_RIGHT("seat.right.heat", Kind.SEATS),
    VENT_LEFT("seat.left.cool", Kind.SEATS),
    VENT_RIGHT("seat.right.cool", Kind.SEATS),
    HEAT_RL("seat.rl.heat", Kind.SEATS),
    HEAT_RR("seat.rr.heat", Kind.SEATS),
    VENT_RL("seat.rl.cool", Kind.SEATS),
    VENT_RR("seat.rr.cool", Kind.SEATS),
    RUB_LEFT("seat.left.massage", Kind.SEATS),
    RUB_RIGHT("seat.right.massage", Kind.SEATS),
    /** Programme 0 to 3. */
    PROGRAMME_LEFT("seat.left.programme", Kind.SEATS),
    PROGRAMME_RIGHT("seat.right.programme", Kind.SEATS),
    WHEEL("wheel.heat", Kind.SEATS),
    WARM_ITSELF("seat.warm.auto", Kind.SEATS),
    COOL_ITSELF("seat.cool.auto", Kind.SEATS),
    ENTRY("seat.entry", Kind.SEATS),
    /** The saved position of the driver's seat and the mirrors, 1 to 3. 0 is none of them. */
    PLACE("seat.place", Kind.SEATS),

    /** 0 closed, 1 a little open, 2 open. Below 0 the car takes orders, but does not say where it stands. */
    WINDOW_FL("window.fl", Kind.WINDOWS),
    WINDOW_FR("window.fr", Kind.WINDOWS),
    WINDOW_RL("window.rl", Kind.WINDOWS),
    WINDOW_RR("window.rr", Kind.WINDOWS),
    ROOF("window.roof", Kind.WINDOWS),
    /** 0 closed, 1 open. */
    SHADE("window.shade", Kind.WINDOWS),
    /** Closes by itself when it rains. */
    RAIN("window.rain", Kind.WINDOWS),
    /** 0 folded, 1 out. */
    MIRRORS("mirrors", Kind.MIRRORS),
    /** They fold when the car is locked. */
    MIRRORS_FOLD("mirrors.fold", Kind.MIRRORS),
    /** They look down in reverse gear. */
    MIRRORS_TILT("mirrors.tilt", Kind.MIRRORS),

    /** Locks again when nobody has opened a door. */
    LOCK_AGAIN("lock.again", Kind.LOCKS),
    LOCK_DRIVING("lock.driving", Kind.LOCKS),
    LOCK_SOUND("lock.sound", Kind.LOCKS),

    /** RGB as one number. */
    LIGHT_COLOR("light.color", Kind.LIGHT),
    /** 0 to 100. */
    LIGHT_LEVEL("light.level", Kind.LIGHT),
    LIGHT_DASH("light.dashboard", Kind.LIGHT),
    LIGHT_DOORS("light.doors", Kind.LIGHT),
    LIGHT_ROOF("light.roof", Kind.LIGHT),
    LIGHT_MUSIC("light.music", Kind.LIGHT),
    LIGHT_WELCOME("light.welcome", Kind.LIGHT),
    LIGHT_OUTSIDE("light.outside", Kind.LIGHT),

    /** Three that only do something: 1 asks for it, and nothing stays on. */
    CAMERA_AROUND("camera.around", Kind.CAMERAS),
    DASHCAM_PHOTO("dashcam.photo", Kind.CAMERAS),
    DASHCAM_CLIP("dashcam.clip", Kind.CAMERAS);

    enum class Kind { READ, WARN, CLIMATE, SEATS, WINDOWS, MIRRORS, LOCKS, LIGHT, CAMERAS }

    /** Whether it can be changed, not only read. */
    val changes get() = kind != Kind.READ && kind != Kind.WARN

    companion object {
        val DOORS = listOf(DOOR_FL, DOOR_FR, DOOR_RL, DOOR_RR, BOOT, BONNET)
        val TYRES = listOf(TYRE_FL, TYRE_FR, TYRE_RL, TYRE_RR)
        val WINDOWS = listOf(WINDOW_FL, WINDOW_FR, WINDOW_RL, WINDOW_RR)
        val SENSORS = listOf(REAR_1, REAR_2, REAR_3, REAR_4)
        val AHEAD = listOf(FRONT_1, FRONT_2, FRONT_3, FRONT_4)
        val WARNINGS = entries.filter { it.kind == Kind.WARN }
        /** Nothing that has to take over the home screen. The page Car names them. */
        val MINOR = listOf(WARN_WASHER, WARN_KEY)
        /** What the climate can do besides its own page. */
        val EXTRAS = listOf(REAR_CLIMATE, AQS, IONS, ECO, QUICK_HEAT, DEFOG)
        private val byKey = entries.associateBy { it.key }

        operator fun get(key: String): Signal? = byKey[key]
    }
}

/** Where a value comes from. */
enum class Source { RADIO, OBD, POSITION }

/** What is known about the car. Each source keeps its own values, so that one can stand in for the other. */
class Car(val allowed: (Source, Signal) -> Boolean = { _, _ -> true }, private val first: () -> Source = { Source.RADIO }) {
    private val values = HashMap<Source, HashMap<Signal, Float>>()

    /** Who speaks for a signal. Every picture asks for it dozens of times, so it is kept until [sort]. */
    private val speakers = HashMap<Signal, Source?>()

    /** Is a source set up at all? Without one the home screen shows the way to one. */
    var hasSource = false

    /** The source that answered last, for the page "Car data". */
    fun from(signal: Signal): Source? {
        if (signal !in speakers) speakers[signal] = order().firstOrNull { values[it]?.get(signal) != null && allowed(it, signal) }
        return speakers[signal]
    }

    /** The settings have changed: another source could be the right one now. */
    fun sort() = speakers.clear()

    operator fun get(signal: Signal): Float? = from(signal)?.let { values[it]?.get(signal) }

    /** Returns whether anybody could see the difference. */
    fun set(source: Source, signal: Signal, value: Float?): Boolean {
        if (signal == Signal.SPEED && value != null && value !in 0f..TOO_FAST) return set(source, signal, null)
        val own = values.getOrPut(source) { HashMap() }
        val old = if (value == null) own.remove(signal) else own.put(signal, value)
        if (old == null || value == null) {
            speakers -= signal
            return old != value
        }
        return if (signal.step == 0f) old != value else (old / signal.step).roundToInt() != (value / signal.step).roundToInt()
    }

    /** What a source has said, whether it is used or not. */
    fun said(source: Source): Map<Signal, Float> = values[source].orEmpty()

    fun forget(source: Source) {
        values.remove(source)
        sort()
    }

    fun int(signal: Signal, default: Int = 0): Int = get(signal)?.toInt() ?: default

    fun on(signal: Signal): Boolean = int(signal) > 0

    /** The temperature to ask for, some degrees from here. 33 is what comes after 32: as warm as it gets. */
    fun warmer(signal: Signal, by: Int): Int = (int(signal) + by).coerceIn(16, 33)

    fun knows(signal: Signal): Boolean = get(signal) != null

    fun knowsAny(signals: List<Signal>): Boolean = signals.any { knows(it) }

    val speed: Float get() = get(Signal.SPEED) ?: 0f

    /** Walking pace and less counts as standing: the speed of a position is never quite still. */
    val moves: Boolean get() = speed >= 3f

    val reverses: Boolean get() = int(Signal.GEAR) == 1

    val warning: Signal? get() = Signal.WARNINGS.firstOrNull { it !in Signal.MINOR && on(it) }

    private fun order(): List<Source> =
        if (first() == Source.OBD) listOf(Source.OBD, Source.RADIO, Source.POSITION)
        else listOf(Source.RADIO, Source.OBD, Source.POSITION)

    companion object {
        /** km/h. Above this it is no speed: cars say with the highest number they have that they do not know, and a position can jump. */
        const val TOO_FAST = 300f
    }
}
