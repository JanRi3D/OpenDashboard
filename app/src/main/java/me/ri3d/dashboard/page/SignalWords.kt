package me.ri3d.dashboard.page

import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.Signal

/** Names and values of the car, in words. */
class SignalWords(private val page: Page) {
    private val words get() = page.words
    private fun s(id: Int, vararg values: Any): String = words.get(id, *values)

    fun name(signal: Signal): String = when (signal) {
        Signal.SPEED -> s(R.string.speed)
        Signal.RPM -> s(R.string.engine_speed)
        Signal.GEAR -> s(R.string.gear)
        Signal.COOLANT -> s(R.string.coolant)
        Signal.OIL -> s(R.string.oil)
        Signal.FUEL -> s(R.string.fuel)
        Signal.CHARGE -> s(R.string.traction_charge)
        Signal.PM25 -> s(R.string.pm25_level)
        Signal.CLIMATE_POWER -> s(R.string.climate_power)
        Signal.AQS -> s(R.string.air_quality_control)
        Signal.REAR_CLIMATE -> s(R.string.rear_climate)
        Signal.TEMP_REAR -> s(R.string.rear_temperature)
        Signal.RANGE -> s(R.string.range)
        Signal.USE -> s(R.string.consumption)
        Signal.RUNNING -> s(R.string.engine)
        Signal.VOLTAGE -> s(R.string.battery_12)
        Signal.INSIDE -> s(R.string.inside)
        Signal.OUTSIDE -> s(R.string.outside)
        Signal.TOTAL -> s(R.string.driven_in_total)
        Signal.FAULTS -> s(R.string.fault_codes)
        Signal.DOOR_FL, Signal.DOOR_FR, Signal.DOOR_RL, Signal.DOOR_RR -> s(R.string.door_of, s(Facts.name(signal)))
        Signal.TYRE_FL, Signal.TYRE_FR, Signal.TYRE_RL, Signal.TYRE_RR -> s(R.string.tyre_of, s(Facts.name(signal)))
        Signal.WINDOW_FL, Signal.WINDOW_FR, Signal.WINDOW_RL, Signal.WINDOW_RR -> s(R.string.window_of, s(Facts.name(signal)))
        Signal.BOOT, Signal.BONNET -> s(Facts.name(signal))
        Signal.REAR_1, Signal.REAR_2, Signal.REAR_3, Signal.REAR_4 -> s(R.string.room_behind)
        Signal.FRONT_1, Signal.FRONT_2, Signal.FRONT_3, Signal.FRONT_4 -> s(R.string.room_in_front)
        Signal.PARKING -> s(R.string.can_parking)
        Signal.IONS -> s(R.string.ioniser)
        Signal.ECO -> s(R.string.eco_climate)
        Signal.QUICK_HEAT -> s(R.string.quick_heat)
        Signal.DEFOG -> s(R.string.defog_by_itself)
        Signal.PLACE -> s(R.string.seat_and_mirrors)
        Signal.RAIN -> s(R.string.close_windows_by_themselves)
        Signal.MIRRORS_FOLD -> s(R.string.fold_the_mirrors)
        Signal.MIRRORS_TILT -> s(R.string.tilt_the_mirrors)
        Signal.LOCK_AGAIN -> s(R.string.lock_again)
        Signal.LOCK_DRIVING -> s(R.string.lock_while_driving)
        Signal.LOCK_SOUND -> s(R.string.lock_sound)
        Signal.CAMERA_AROUND -> s(R.string.surround_view)
        Signal.DASHCAM_PHOTO -> s(R.string.dashcam_photo)
        Signal.DASHCAM_CLIP -> s(R.string.dashcam_clip)
        Signal.TEMP_LEFT -> s(R.string.temperature_driver)
        Signal.TEMP_RIGHT -> s(R.string.temperature_passenger)
        Signal.FAN -> s(R.string.fan)
        Signal.AIR -> s(R.string.where_the_air_goes)
        Signal.AUTO -> s(R.string.automatic)
        Signal.COOL -> s(R.string.cooling)
        Signal.MAX -> s(R.string.full_cooling)
        Signal.LOOP -> s(R.string.recirculate)
        Signal.FRONT -> s(R.string.front_window_heating)
        Signal.REAR -> s(R.string.rear_window_heating)
        Signal.HEAT_LEFT -> s(R.string.seat_heating_driver)
        Signal.HEAT_RIGHT -> s(R.string.seat_heating_passenger)
        Signal.VENT_LEFT -> s(R.string.seat_cooling_driver)
        Signal.VENT_RIGHT -> s(R.string.seat_cooling_passenger)
        Signal.HEAT_RL -> s(R.string.seat_heating_rl)
        Signal.HEAT_RR -> s(R.string.seat_heating_rr)
        Signal.VENT_RL -> s(R.string.seat_cooling_rl)
        Signal.VENT_RR -> s(R.string.seat_cooling_rr)
        Signal.RUB_LEFT, Signal.PROGRAMME_LEFT -> s(R.string.massage_driver)
        Signal.RUB_RIGHT, Signal.PROGRAMME_RIGHT -> s(R.string.massage_passenger)
        Signal.WHEEL -> s(R.string.steering_wheel_heating)
        Signal.WARM_ITSELF -> s(R.string.warm_seats_by_themselves)
        Signal.COOL_ITSELF -> s(R.string.cool_seats_by_themselves)
        Signal.ENTRY -> s(R.string.make_room_to_get_in)
        Signal.ROOF -> s(R.string.sunroof)
        Signal.SHADE -> s(R.string.sunshade)
        Signal.MIRRORS -> s(R.string.mirrors)
        Signal.LIGHT_COLOR -> s(R.string.light_colour)
        Signal.LIGHT_LEVEL -> s(R.string.brightness)
        Signal.LIGHT_DASH -> s(R.string.light_in, s(R.string.dashboard))
        Signal.LIGHT_DOORS -> s(R.string.light_in, s(R.string.doors))
        Signal.LIGHT_ROOF -> s(R.string.light_in, s(R.string.roof))
        Signal.LIGHT_MUSIC -> s(R.string.move_with_the_music)
        Signal.LIGHT_WELCOME -> s(R.string.welcome_light)
        Signal.LIGHT_OUTSIDE -> s(R.string.light_strip_outside)
        else -> s(Facts.name(signal))
    }

    fun gear(value: Float): String = when (val gear = value.toInt()) {
        0 -> "P"
        1 -> "R"
        2 -> "N"
        3 -> "D"
        in 11..19 -> (gear - 10).toString()
        else -> "–"
    }

    /** A value and its unit; the unit is empty where there is none. */
    fun value(signal: Signal, value: Float): Pair<String, String> = when (signal) {
        Signal.SPEED -> words.speedNumber(value).toString() to words.speedUnit
        Signal.RPM -> words.count(value) to s(R.string.rpm)
        Signal.GEAR -> gear(value) to ""
        Signal.FUEL -> value.toInt().toString() to "%"
        Signal.CHARGE -> words.short(value) to "%"
        Signal.PM25 -> level(value, 9) to ""
        Signal.RANGE, Signal.TOTAL -> words.distanceNumber(value) to words.distanceUnit
        Signal.COOLANT, Signal.OIL, Signal.INSIDE, Signal.OUTSIDE, Signal.TEMP_LEFT, Signal.TEMP_RIGHT, Signal.TEMP_REAR -> words.signed(words.degreesNumber(value)) to words.degreeUnit
        Signal.VOLTAGE -> words.decimal(value) to "V"
        Signal.USE -> words.decimal(value) to s(R.string.litres_per_100)
        Signal.FAULTS -> (if (value < 1) s(R.string.none) else words.count(value)) to ""
        Signal.RUNNING -> s(if (value > 0) R.string.running else R.string.off) to ""
        Signal.FAN -> level(value, 8) to ""
        Signal.HEAT_LEFT, Signal.HEAT_RIGHT, Signal.VENT_LEFT, Signal.VENT_RIGHT, Signal.HEAT_RL, Signal.HEAT_RR,
        Signal.VENT_RL, Signal.VENT_RR, Signal.RUB_LEFT, Signal.RUB_RIGHT -> level(value, 3) to ""
        Signal.PROGRAMME_LEFT, Signal.PROGRAMME_RIGHT -> (value.toInt() + 1).toString() to ""
        Signal.AIR -> s(OUTLETS.getOrNull(value.toInt()) ?: R.string.unknown) to ""
        Signal.MIRRORS -> s(if (value > 0) R.string.out else R.string.folded) to ""
        Signal.LIGHT_COLOR -> "#%06X".format(value.toInt() and 0xFFFFFF) to ""
        Signal.LIGHT_LEVEL -> value.toInt().toString() to "%"
        Signal.PLACE -> (if (value < 1) "–" else value.toInt().toString()) to ""
        in Signal.SENSORS, in Signal.AHEAD ->
            s(listOf(R.string.very_close, R.string.close_by, R.string.some_room, R.string.free_behind)[value.toInt().coerceIn(0, 3)]) to ""
        else -> when {
            signal in Signal.TYRES -> s(if (value > 0) R.string.too_low else R.string.ok) to ""
            signal.kind == Signal.Kind.WINDOWS && value < 0 -> "–" to ""
            signal in Signal.DOORS || signal.kind == Signal.Kind.WINDOWS && signal != Signal.RAIN ->
                s(if (value <= 0) R.string.closed else if (value < 2 && signal in Signal.WINDOWS + Signal.ROOF) R.string.a_little else R.string.open_state) to ""
            else -> s(if (value > 0) R.string.on else R.string.off) to ""
        }
    }

    private fun level(value: Float, most: Int) = if (value <= 0) s(R.string.off) else s(R.string.n_of_m, value.toInt(), most)

    fun said(signal: Signal, value: Float): String = value(signal, value).let { (number, unit) -> if (unit.isEmpty()) number else if (unit == "%") "$number%" else "$number $unit" }

    /** What a command does, as a sentence. */
    fun command(signal: Signal, value: Float): String = when (signal) {
        Signal.FAN -> if (value < 1) s(R.string.switch_the_fan_off) else s(R.string.set_the_fan, value.toInt())
        else -> s(R.string.set_name_to, name(signal), said(signal, value))
    }

    companion object {
        val OUTLETS = listOf(R.string.face, R.string.face_feet, R.string.feet, R.string.feet_window, R.string.windscreen)
    }
}
