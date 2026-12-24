package me.ri3d.dashboard.page

import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.live.Route
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Weather
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.page.settings.WeatherPage

/** What the user can put into the places of the home screen that are not for apps. */
enum class Show(val label: Int) {
    CLOCK_SPEED(R.string.clock_and_speed),
    SPEED(R.string.speed),
    CLOCK(R.string.clock),
    RANGE(R.string.range),
    WEATHER(R.string.weather),
    DOORS(R.string.doors_and_tyres),
    TRIP(R.string.this_trip),
    TURN(R.string.next_turn),
    RPM(R.string.engine_speed),
    MUSIC(R.string.music),
    TEMPERATURE(R.string.temperature),
    OUTSIDE(R.string.outside),
    NOTHING(R.string.nothing);

    companion object {
        private val SIDE = listOf(RANGE, WEATHER, DOORS, TRIP, TURN, RPM, NOTHING)

        /** What a place can show; the first one is how it was designed. */
        fun choices(slot: Slot): List<Show> = when (slot) {
            Slot.SKY -> listOf(CLOCK_SPEED, SPEED, CLOCK, RANGE)
            Slot.UPPER -> listOf(WEATHER, RANGE, TRIP, CLOCK, NOTHING)
            Slot.LEFT -> SIDE
            Slot.RIGHT -> SIDE
            Slot.SIDE -> listOf(MUSIC, WEATHER, TRIP, NOTHING)
            Slot.BAR_LEFT -> listOf(TEMPERATURE, OUTSIDE, NOTHING)
            Slot.BAR_RIGHT -> listOf(TRIP, MUSIC, CLOCK, NOTHING)
            else -> emptyList()
        }

        fun designed(slot: Slot): Show = if (slot == Slot.RIGHT) DOORS else choices(slot).first()
    }
}

/** What stands in a place that is not for apps. */
fun Page.showIn(slot: Slot): Show {
    val chosen = prefs.slot(slot)
    return Show.choices(slot).find { it.name == chosen } ?: Show.designed(slot)
}

/** Puts the values of the moment into words, for the tiles of the home screen. */
class Facts(private val page: Page, private val roomy: Boolean = false) {
    private val live get() = page.live
    private val car get() = page.live.car
    private val words get() = page.words

    fun of(show: Show): Fact = when (show) {
        Show.RANGE -> range()
        Show.WEATHER -> weather()
        Show.DOORS -> doors()
        Show.TRIP -> trip()
        Show.TURN -> live.route?.let { turn(it) } ?: Fact(Icon.STRAIGHT, page.s(R.string.no_route), page.s(R.string.next_turn)) { page.home.startAuto() }
        Show.RPM -> rpm()
        Show.CLOCK, Show.CLOCK_SPEED -> Fact(Icon.CLOCK, words.time(live.clock()), words.date(live.clock()))
        Show.SPEED -> Fact(Icon.PULSE, words.speed(car.speed), page.s(R.string.speed), ::openCar)
        Show.OUTSIDE -> outside()
        Show.TEMPERATURE -> Fact(Icon.HEAT, car[Signal.INSIDE]?.let { words.degrees(it) } ?: "–", page.s(R.string.inside), ::openCar)
        Show.MUSIC -> Fact(Icon.NOTE, live.song?.title ?: page.s(R.string.nothing_is_playing), live.song?.artist.orEmpty()) { page.home.open(MusicPage(page.home)) }
        Show.NOTHING -> Fact("", "")
    }

    private fun openCar() = page.home.open(CarPage(page.home))

    private fun range(): Fact {
        if (!car.hasSource) return Fact(Icon.CAR, page.s(R.string.connect_your_car), page.s(R.string.for_speed_and_fuel)) { page.home.open(ConnectPage(page.home)) }
        val range = car[Signal.RANGE]
        val fuel = car[Signal.FUEL]
        return when {
            range != null -> Fact(Icon.FUEL, words.distance(range), fuel?.let { page.s(R.string.percent_fuel, it.toInt()) } ?: page.s(R.string.range), ::openCar)
            fuel != null -> Fact(Icon.FUEL, "${fuel.toInt()}%", page.s(R.string.fuel), ::openCar)
            else -> anything(Icon.FUEL, R.string.range)
        }
    }

    private fun doors(): Fact {
        val open = Signal.DOORS.filter { car.on(it) }
        val flat = Signal.TYRES.filter { car.on(it) }
        val knowsDoors = car.knowsAny(Signal.DOORS)
        val knowsTyres = car.knowsAny(Signal.TYRES)
        val tyres = if (!knowsTyres) "" else if (flat.isEmpty()) page.s(if (roomy) R.string.tyres_are_fine_too else R.string.tyres_are_fine)
        else page.s(R.string.tyre_is_low, page.s(name(flat[0])))
        return when {
            open.size == 1 -> Fact(Icon.CAR, page.s(name(open[0])), page.s(R.string.is_open), ::openCar)
            open.isNotEmpty() -> Fact(Icon.CAR, page.s(R.string.n_open, open.size), open.joinToString(", ") { page.s(name(it)) }, ::openCar)
            flat.isNotEmpty() -> Fact(Icon.CAR, page.s(R.string.tyre_low), flat.joinToString(", ") { page.s(name(it)) }, ::openCar)
            knowsDoors -> Fact(Icon.CAR, page.s(R.string.all_closed), tyres.ifEmpty { page.s(R.string.doors) }, ::openCar)
            knowsTyres -> Fact(Icon.CAR, page.s(R.string.tyres_ok), page.s(R.string.tyres), ::openCar)
            else -> anything(Icon.CAR, R.string.doors_and_tyres)
        }
    }

    /** Many cars tell little. Rather than a dash, a place then shows the next best thing the car does tell. */
    private fun anything(icon: String, label: Int): Fact {
        car[Signal.COOLANT]?.let { return Fact(Icon.HEAT, words.degrees(it), page.s(R.string.engine), ::openCar) }
        car[Signal.VOLTAGE]?.let { return Fact(Icon.PULSE, "${words.decimal(it)} V", page.s(R.string.battery), ::openCar) }
        car[Signal.OUTSIDE]?.let { return outside() }
        return Fact(icon, "–", page.s(label), ::openCar)
    }

    private fun outside() = Fact(Icon.CLOUD, car[Signal.OUTSIDE]?.let { words.degrees(it) } ?: live.weather?.let { words.degrees(it.degrees) } ?: "–", page.s(R.string.outside), ::openCar)

    private fun rpm() = Fact(Icon.PULSE, car[Signal.RPM]?.let { words.count(it) } ?: "–", page.s(R.string.engine_speed), ::openCar)

    private fun trip(): Fact {
        val trip = live.trip ?: return Fact(Icon.CLOCK, page.s(R.string.no_trip_yet), page.s(R.string.it_counts_by_itself))
        return Fact(Icon.CLOCK, words.way(trip.km), words.duration(trip.seconds), ::openCar)
    }

    fun turn(route: Route) = Fact(route.icon, "${route.distance} ${route.unit}".trim(), route.road.ifEmpty { route.action }) { page.home.startAuto() }

    val weatherOn: Boolean get() = page.prefs.weatherShown && page.prefs.weatherLat.isNotEmpty()

    fun weather(short: Boolean = false): Fact {
        val open = { page.home.open(WeatherPage(page.home)) }
        if (!weatherOn) return Fact(Icon.CLOUD, page.s(R.string.show_the_weather), page.s(R.string.choose_a_place_first), open)
        val weather = live.weather ?: return Fact(Icon.CLOUD, page.prefs.weatherPlace, page.s(R.string.asking), open)
        return Fact(sky(weather), "${words.degrees(weather.degrees)} ${page.prefs.weatherPlace}", if (short) "" else page.s(name(weather)), open)
    }

    fun sky(weather: Weather): String = when (weather.kind) {
        Weather.Kind.CLEAR -> if (weather.night) Icon.MOON else Icon.SUN
        Weather.Kind.CLOUDY -> Icon.CLOUD
        Weather.Kind.FOG -> Icon.FOG
        Weather.Kind.RAIN -> Icon.RAIN
        Weather.Kind.SNOW -> Icon.SNOW
        Weather.Kind.THUNDER -> Icon.THUNDER
    }

    fun name(weather: Weather): Int = when (weather.kind) {
        Weather.Kind.CLEAR -> R.string.clear
        Weather.Kind.CLOUDY -> R.string.cloudy
        Weather.Kind.FOG -> R.string.fog
        Weather.Kind.RAIN -> R.string.rain
        Weather.Kind.SNOW -> R.string.snow
        Weather.Kind.THUNDER -> R.string.thunderstorm
    }

    companion object {
        /** The name of a door, a tyre or a warning. */
        fun name(signal: Signal): Int = when (signal) {
            Signal.DOOR_FL, Signal.TYRE_FL, Signal.WINDOW_FL -> R.string.front_left
            Signal.DOOR_FR, Signal.TYRE_FR, Signal.WINDOW_FR -> R.string.front_right
            Signal.DOOR_RL, Signal.TYRE_RL, Signal.WINDOW_RL -> R.string.rear_left
            Signal.DOOR_RR, Signal.TYRE_RR, Signal.WINDOW_RR -> R.string.rear_right
            Signal.BOOT -> R.string.boot
            Signal.BONNET -> R.string.bonnet
            Signal.WARN_OIL -> R.string.warn_oil
            Signal.WARN_BRAKES -> R.string.warn_brakes
            Signal.WARN_COOLANT -> R.string.warn_coolant
            Signal.WARN_STEERING -> R.string.warn_steering
            Signal.WARN_BATTERY -> R.string.warn_battery
            Signal.WARN_ENGINE -> R.string.warn_engine
            Signal.WARN_TYRE -> R.string.warn_tyre
            Signal.WARN_AIRBAG -> R.string.warn_airbag
            Signal.WARN_ABS -> R.string.warn_abs
            Signal.WARN_STABILITY -> R.string.warn_stability
            Signal.WARN_GEARBOX -> R.string.warn_gearbox
            Signal.WARN_PARKING_BRAKE -> R.string.warn_parking_brake
            Signal.WARN_WASHER -> R.string.warn_washer
            Signal.WARN_KEY -> R.string.warn_key
            else -> R.string.unknown
        }

        /** What to do when the car warns. */
        fun advice(signal: Signal): Int = when (signal) {
            Signal.WARN_OIL -> R.string.advice_oil
            Signal.WARN_BRAKES -> R.string.advice_brakes
            Signal.WARN_COOLANT -> R.string.advice_coolant
            Signal.WARN_STEERING -> R.string.advice_steering
            Signal.WARN_BATTERY -> R.string.advice_battery
            Signal.WARN_TYRE -> R.string.advice_tyre
            Signal.WARN_ABS, Signal.WARN_STABILITY -> R.string.advice_grip
            Signal.WARN_GEARBOX -> R.string.advice_battery
            else -> R.string.advice_engine
        }
    }
}
