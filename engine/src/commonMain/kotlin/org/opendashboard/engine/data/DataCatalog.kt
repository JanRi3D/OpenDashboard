package org.opendashboard.engine.data

import org.opendashboard.engine.expr.Kind
import org.opendashboard.engine.expr.Quantity

/** One data key with its exact meaning. Providers write it, themes read it. */
class DataKey internal constructor(
    val key: String,
    /** One of [Kind]. */
    val kind: Int,
    /** One of [Quantity]: the unit in which providers write a number. */
    val quantity: Int,
    val group: String,
    /** What the key means, for people. */
    val label: String,
    /** A binding that shows the value in a text the usual way, without the braces. Empty if it is not a text. */
    val example: String,
    /** The smallest and largest number that can be true. Anything outside is a fault of its source. */
    val min: Double,
    val max: Double,
    /** Milliseconds between two values at most: more often, nobody could read it. */
    val interval: Int,
    /** Milliseconds after which a value that nobody confirmed is old. */
    val lifetime: Int,
    /** The same thing in COVESA's Vehicle Signal Specification 6.1, or empty where it has none. */
    val vss: String,
) {
    /** Milliseconds after which a value that nobody confirmed is no longer shown at all. */
    val timeout: Int get() = lifetime * 5
}

/**
 * The keys themes can rely on (architecture 5.1). A key outside this list is not an error: an integration may
 * offer more, under `ext.`. Whether a device offers a key is only known on the device.
 */
object DataCatalog {
    /**
     * What a source may let the user change is named after the key it changes, with this at the end. While some
     * source offers it, the launcher gives that name the value `true`, so that a theme can show its buttons only then.
     */
    const val SET = ".set"

    private val list = ArrayList<DataKey>()

    val keys: List<DataKey> get() = list

    private val byName = HashMap<String, DataKey>()

    fun find(key: String): DataKey? = byName[key]

    private fun add(
        group: String, key: String, kind: Int, label: String, quantity: Int = Quantity.NONE, example: String? = null,
        range: ClosedFloatingPointRange<Double> = ANY, pace: Pace = Pace.CALM, vss: String = "",
    ) {
        val shown = example ?: when {
            kind == Kind.TEXT || (kind == Kind.NUMBER && quantity == Quantity.NONE) -> key
            quantity == Quantity.SPEED -> "format($key, 'speed')"
            quantity == Quantity.DISTANCE -> "format($key, 'distance')"
            quantity == Quantity.TEMPERATURE -> "format($key, 'temperature')"
            quantity == Quantity.FRACTION -> "format($key, 'percent')"
            quantity == Quantity.ROTATION -> "format($key, '0')"
            quantity == Quantity.DURATION -> "format($key, 'duration')"
            quantity == Quantity.PRESSURE -> "format($key, 'pressure')"
            else -> ""
        }
        val limits = if (range === ANY && quantity == Quantity.FRACTION) 0.0..1.0 else range
        val k = DataKey(key, kind, quantity, group, label, shown, limits.start, limits.endInclusive, pace.interval, pace.lifetime, vss)
        list.add(k)
        byName[key] = k
    }

    /** How quickly something changes, and how soon its last value says nothing any more. */
    private enum class Pace(val interval: Int, val lifetime: Int) { QUICK(100, 2_000), CALM(1_000, 10_000), SLOW(5_000, 60_000) }

    private val ANY = -1.0e15..1.0e15

    init {
        val system = "System"
        add(system, "system.time", Kind.INSTANT, "Time and date", example = "format(system.time, 'time')")
        add(system, "system.battery.level", Kind.NUMBER, "Battery of the head unit", Quantity.FRACTION)
        add(system, "system.battery.charging", Kind.BOOL, "Battery is charging")
        add(system, "system.wifi.connected", Kind.BOOL, "Wi-Fi is connected")
        add(system, "system.wifi.level", Kind.NUMBER, "Wi-Fi signal", Quantity.FRACTION)
        add(system, "system.wifi.name", Kind.TEXT, "Name of the Wi-Fi network")
        add(system, "system.mobile.connected", Kind.BOOL, "Mobile data is connected")
        add(system, "system.bluetooth.enabled", Kind.BOOL, "Bluetooth is switched on")
        add(system, "system.bluetooth.connected", Kind.BOOL, "A Bluetooth device is connected")
        add(system, "system.volume", Kind.NUMBER, "Media volume", Quantity.FRACTION)
        add(system, "nav.page", Kind.TEXT, "Page on screen, by its id")
        add(system, "nav.canGoBack", Kind.BOOL, "There is a page to go back to")

        val media = "Media"
        add(media, "media.state", Kind.TEXT, "State of the music: 'playing', 'paused' or 'stopped'")
        add(media, "media.title", Kind.TEXT, "Title")
        add(media, "media.artist", Kind.TEXT, "Artist")
        add(media, "media.album", Kind.TEXT, "Album")
        add(media, "media.app", Kind.TEXT, "Name of the playing app")
        add(media, "media.albumArt", Kind.OPAQUE, "Cover")
        add(media, "media.progress", Kind.NUMBER, "Progress", Quantity.FRACTION)
        add(media, "media.position", Kind.NUMBER, "Position", Quantity.DURATION)
        add(media, "media.duration", Kind.NUMBER, "Duration", Quantity.DURATION)

        val apps = "Apps"
        add(apps, "apps.all", Kind.LIST, "All apps: label, package, icon")
        add(apps, "apps.favorites", Kind.LIST, "Favourite apps: label, package, icon")

        val vehicle = "Vehicle"
        val engine = "Vehicle.Powertrain.CombustionEngine"
        add(vehicle, "vehicle.speed", Kind.NUMBER, "Speed", Quantity.SPEED, range = 0.0..140.0, pace = Pace.QUICK, vss = "Vehicle.Speed")
        add(vehicle, "vehicle.rpm", Kind.NUMBER, "Engine speed", Quantity.ROTATION, range = 0.0..20_000.0, pace = Pace.QUICK, vss = "$engine.Speed")
        add(vehicle, "vehicle.running", Kind.BOOL, "The engine is running", pace = Pace.CALM, vss = "$engine.IsRunning")
        add(vehicle, "vehicle.gear", Kind.TEXT, "Gear", pace = Pace.QUICK, vss = "Vehicle.Powertrain.Transmission.SelectedGear")
        add(vehicle, "vehicle.fuel.level", Kind.NUMBER, "Fuel level", Quantity.FRACTION, pace = Pace.SLOW, vss = "Vehicle.Powertrain.FuelSystem.RelativeLevel")
        add(vehicle, "vehicle.battery.level", Kind.NUMBER, "Drive battery level", Quantity.FRACTION, pace = Pace.SLOW, vss = "Vehicle.Powertrain.TractionBattery.StateOfCharge.Displayed")
        add(vehicle, "vehicle.battery.voltage", Kind.NUMBER, "Voltage of the 12 V battery", example = "format(vehicle.battery.voltage, '0.0')", range = 0.0..60.0, vss = "Vehicle.LowVoltageBattery.CurrentVoltage")
        add(vehicle, "vehicle.range", Kind.NUMBER, "Range", Quantity.DISTANCE, range = 0.0..3.0e6, pace = Pace.SLOW, vss = "Vehicle.Powertrain.Range")
        add(vehicle, "vehicle.odometer", Kind.NUMBER, "Odometer", Quantity.DISTANCE, range = 0.0..1.0e10, pace = Pace.SLOW, vss = "Vehicle.TraveledDistance")
        add(vehicle, "vehicle.consumption", Kind.NUMBER, "Consumption in litres per 100 km", example = "format(vehicle.consumption, '0.0')", range = 0.0..100.0, vss = "Vehicle.Powertrain.FuelSystem.InstantConsumption")
        add(vehicle, "vehicle.temperature.outside", Kind.NUMBER, "Outside temperature", Quantity.TEMPERATURE, range = -70.0..80.0, pace = Pace.SLOW, vss = "Vehicle.Exterior.AirTemperature")
        add(vehicle, "vehicle.temperature.inside", Kind.NUMBER, "Inside temperature", Quantity.TEMPERATURE, range = -70.0..100.0, pace = Pace.SLOW, vss = "Vehicle.Cabin.HVAC.AmbientAirTemperature")
        add(vehicle, "vehicle.temperature.coolant", Kind.NUMBER, "Coolant temperature", Quantity.TEMPERATURE, range = -70.0..250.0, vss = "$engine.EngineCoolant.Temperature")
        add(vehicle, "vehicle.temperature.oil", Kind.NUMBER, "Oil temperature", Quantity.TEMPERATURE, range = -70.0..250.0, vss = "$engine.EngineOil.Temperature")
        add(vehicle, "vehicle.doors.open", Kind.BOOL, "A door is open", vss = "Vehicle.Cabin.Door.*.*.IsOpen")
        for ((side, words) in listOf("frontLeft" to "Front left", "frontRight" to "Front right", "rearLeft" to "Rear left", "rearRight" to "Rear right")) {
            add(vehicle, "vehicle.doors.$side", Kind.BOOL, "$words door is open", vss = "Vehicle.Cabin.Door.Row${if (side.startsWith("front")) 1 else 2}.*.IsOpen")
        }
        add(vehicle, "vehicle.trunk", Kind.BOOL, "The boot is open", vss = "Vehicle.Body.Trunk.Rear.IsOpen")
        add(vehicle, "vehicle.hood", Kind.BOOL, "The bonnet is open", vss = "Vehicle.Body.Hood.IsOpen")
        add(vehicle, "vehicle.locked", Kind.BOOL, "The car is locked", vss = "Vehicle.Cabin.Door.*.*.IsLocked")
        add(vehicle, "vehicle.parkingBrake", Kind.BOOL, "The parking brake is on", vss = "Vehicle.Chassis.ParkingBrake.IsEngaged")
        add(vehicle, "vehicle.lights.low", Kind.BOOL, "Low beam is on", vss = "Vehicle.Body.Lights.Beam.Low.IsOn")
        add(vehicle, "vehicle.lights.high", Kind.BOOL, "High beam is on", vss = "Vehicle.Body.Lights.Beam.High.IsOn")
        add(vehicle, "vehicle.lights.left", Kind.BOOL, "Indicating left", pace = Pace.QUICK, vss = "Vehicle.Body.Lights.DirectionIndicator.Left.IsSignaling")
        add(vehicle, "vehicle.lights.right", Kind.BOOL, "Indicating right", pace = Pace.QUICK, vss = "Vehicle.Body.Lights.DirectionIndicator.Right.IsSignaling")
        for ((side, words) in listOf("frontLeft" to "front left", "frontRight" to "front right", "rearLeft" to "rear left", "rearRight" to "rear right")) {
            val wheel = "Row${if (side.startsWith("front")) 1 else 2}.Wheel.${if (side.endsWith("Left")) "Left" else "Right"}"
            add(vehicle, "vehicle.tyres.$side", Kind.NUMBER, "Tyre pressure $words", Quantity.PRESSURE, range = 0.0..1_500.0, pace = Pace.SLOW, vss = "Vehicle.Chassis.Axle.$wheel.Tire.Pressure")
        }
        add(vehicle, "vehicle.warnings", Kind.LIST, "Warnings: text, severity", example = "first(vehicle.warnings).text")

        val climate = "Climate"
        val air = "Vehicle.Cabin.HVAC"
        for ((seat, words, side) in listOf(Triple("driver", "driver", "Driver"), Triple("passenger", "passenger", "Passenger"))) {
            add(climate, "vehicle.climate.temperature.$seat", Kind.NUMBER, "Chosen temperature, $words", Quantity.TEMPERATURE, range = 5.0..40.0, vss = "$air.Station.Row1.$side.Temperature")
            add(climate, "vehicle.climate.seat.$seat", Kind.NUMBER, "Seat heating, $words", Quantity.FRACTION, vss = "Vehicle.Cabin.Seat.Row1.${side}Side.HeatingCooling")
        }
        add(climate, "vehicle.climate.fan", Kind.NUMBER, "Fan", Quantity.FRACTION, vss = "$air.Station.Row1.Driver.FanSpeed")
        add(climate, "vehicle.climate.cooling", Kind.BOOL, "Air conditioning is on", vss = "$air.IsAirConditioningActive")
        add(climate, "vehicle.climate.defrost.front", Kind.BOOL, "Windscreen is being cleared", vss = "$air.IsFrontDefrosterActive")
        add(climate, "vehicle.climate.defrost.rear", Kind.BOOL, "Rear window is being heated", vss = "$air.IsRearDefrosterActive")
        add(climate, "vehicle.climate.recirculation", Kind.BOOL, "Air inside is recirculated", vss = "$air.IsRecirculationActive")

        val parking = "Parking"
        for (end in listOf("front", "rear")) for (part in listOf("left", "centre", "right")) {
            val place = "${end.replaceFirstChar { it.uppercaseChar() }}.${if (part == "centre") "Center" else part.replaceFirstChar { it.uppercaseChar() }}"
            add(parking, "vehicle.parking.$end.$part", Kind.NUMBER, "Metres to the next obstacle, $end $part", range = 0.0..50.0, pace = Pace.QUICK, vss = "Vehicle.ADAS.ObstacleDetection.$place.Distance", example = "format(vehicle.parking.$end.$part, '0.0')")
        }

        add("Vehicle", "signals.picked", Kind.LIST, "Values the user picked from everything the car offers: label, value", example = "")

        val weather = "Weather"
        add(weather, "weather.temperature", Kind.NUMBER, "Temperature", Quantity.TEMPERATURE)
        add(weather, "weather.high", Kind.NUMBER, "Highest temperature today", Quantity.TEMPERATURE)
        add(weather, "weather.low", Kind.NUMBER, "Lowest temperature today", Quantity.TEMPERATURE)
        add(weather, "weather.condition", Kind.TEXT, "Conditions in words")
        add(weather, "weather.kind", Kind.TEXT, "Conditions for choosing a picture: clear, cloudy, fog, rain, snow, thunder")
        add(weather, "weather.day", Kind.BOOL, "Whether it is day there")
        add(weather, "weather.place", Kind.TEXT, "The place the weather is for")
        add(weather, "weather.source", Kind.TEXT, "Who the weather comes from; has to be shown beside it")
    }
}
