package org.opendashboard.engine.data

import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Item
import org.opendashboard.engine.scene.ItemList
import org.opendashboard.engine.vector.Trig
import kotlin.math.floor

/**
 * Invented values, so that a theme can be designed at a desk: the Studio's preview shows them and names the
 * scenario. The launcher never uses them, and they are not in its APK (ADR 0027).
 */
object SampleData {
    class Scenario internal constructor(
        val id: String,
        val label: String,
        internal val speed: Double,
        internal val swing: Double,
        internal val fuel: Double,
        internal val outside: Double,
        internal val playing: Boolean,
        internal val warnings: List<Pair<String, String>>,
    )

    val scenarios: List<Scenario> = listOf(
        Scenario("city", "City", 34.0, 18.0, 0.62, 18.0, true, emptyList()),
        Scenario("highway", "Highway", 124.0, 6.0, 0.48, 21.0, true, emptyList()),
        Scenario("parked", "Parked", 0.0, 0.0, 0.62, 16.0, false, emptyList()),
        Scenario("warning", "Warnings", 88.0, 9.0, 0.08, -2.0, true, listOf("Tyre pressure, rear left" to "crit", "Low fuel" to "warn")),
    )

    /**
     * Writes the values of [scenario] at [seconds] since it started. With an unknown name, every key that is not
     * about the device itself goes back to "unsupported", as on a head unit without any connection to the car.
     */
    fun write(store: DataStore, scenario: String?, seconds: Double) {
        val s = scenarios.firstOrNull { it.id == scenario }
        if (s == null) {
            clear(store)
            return
        }
        val wave = Trig.sin(seconds * 0.35) * 0.7 + Trig.sin(seconds * 0.9) * 0.3
        val kmh = if (s.speed == 0.0) 0.0 else s.speed + s.swing * wave
        store.setNumber("vehicle.speed", kmh / 3.6, Quantity.SPEED)
        store.setNumber("vehicle.rpm", if (kmh == 0.0) 0.0 else 900.0 + kmh * 17.0 + 250.0 * wave, Quantity.ROTATION)
        store.setNumber("vehicle.fuel.level", s.fuel, Quantity.FRACTION)
        store.setNumber("vehicle.battery.level", 0.71, Quantity.FRACTION)
        store.setNumber("vehicle.battery.voltage", if (kmh == 0.0) 12.5 else 14.2)
        store.setNumber("vehicle.range", s.fuel * 720_000.0, Quantity.DISTANCE)
        store.setNumber("vehicle.odometer", 84_213_000.0, Quantity.DISTANCE)
        store.setNumber("vehicle.consumption", if (kmh == 0.0) 0.0 else 6.8 + wave * 0.6)
        store.setNumber("vehicle.temperature.outside", s.outside, Quantity.TEMPERATURE)
        store.setNumber("vehicle.temperature.inside", 21.0, Quantity.TEMPERATURE)
        store.setNumber("vehicle.temperature.coolant", 90.0, Quantity.TEMPERATURE)
        store.setNumber("vehicle.temperature.oil", 96.0, Quantity.TEMPERATURE)
        store.setText("vehicle.gear", if (kmh == 0.0) "P" else "D")
        val parked = kmh == 0.0
        store.setBoolean("vehicle.running", !parked)
        // Somebody is getting in.
        store.setBoolean("vehicle.doors.open", parked)
        store.setBoolean("vehicle.doors.frontLeft", parked)
        for (k in CLOSED) store.setBoolean(k, false)
        store.setBoolean("vehicle.locked", false)
        store.setBoolean("vehicle.parkingBrake", parked)
        store.setBoolean("vehicle.lights.low", s.id == "warning")
        store.setBoolean("vehicle.lights.high", false)
        store.setBoolean("vehicle.lights.left", s.id == "city" && seconds % 40.0 > 35.0 && seconds % 0.8 < 0.4)
        store.setBoolean("vehicle.lights.right", false)
        store.setNumber("vehicle.tyres.frontLeft", 240.0, Quantity.PRESSURE)
        store.setNumber("vehicle.tyres.frontRight", 240.0, Quantity.PRESSURE)
        store.setNumber("vehicle.tyres.rearLeft", if (s.id == "warning") 150.0 else 230.0, Quantity.PRESSURE)
        store.setNumber("vehicle.tyres.rearRight", 230.0, Quantity.PRESSURE)
        store.setNumber("vehicle.climate.temperature.driver", 21.0, Quantity.TEMPERATURE)
        store.setNumber("vehicle.climate.temperature.passenger", 22.0, Quantity.TEMPERATURE)
        store.setNumber("vehicle.climate.seat.driver", if (s.outside < 3.0) 0.66 else 0.0, Quantity.FRACTION)
        store.setNumber("vehicle.climate.seat.passenger", 0.0, Quantity.FRACTION)
        store.setNumber("vehicle.climate.fan", 0.4, Quantity.FRACTION)
        store.setBoolean("vehicle.climate.cooling", s.outside > 15.0)
        store.setBoolean("vehicle.climate.defrost.front", false)
        store.setBoolean("vehicle.climate.defrost.rear", s.outside < 3.0)
        store.setBoolean("vehicle.climate.recirculation", false)
        for ((i, k) in OBSTACLES.withIndex()) {
            // Sensors near the bumper are silent at speed.
            if (parked) store.setNumber(k, 0.6 + 0.35 * i) else store.setMissing(k, Status.UNAVAILABLE)
        }
        if (lastWarnings !== s) {
            lastWarnings = s
            warnings = ItemList(s.warnings.map { Item(mapOf("text" to it.first, "severity" to it.second)) })
        }
        store.setList("vehicle.warnings", warnings)
        store.setList("signals.picked", PICKED)
        for (k in SETTABLE) store.setBoolean(k, true)
        store.setNumber("weather.temperature", s.outside, Quantity.TEMPERATURE)
        store.setNumber("weather.high", s.outside + 3.0, Quantity.TEMPERATURE)
        store.setNumber("weather.low", s.outside - 6.0, Quantity.TEMPERATURE)
        store.setText("weather.condition", if (s.outside < 3.0) "Snow" else "Partly cloudy")
        store.setText("weather.kind", if (s.outside < 3.0) "snow" else "cloudy")
        store.setBoolean("weather.day", true)
        store.setText("weather.place", "Example City")
        store.setText("weather.source", "Example data")
        val at = if (s.playing) seconds - TRACK * floor(seconds / TRACK) else 72.0
        store.setText("media.state", if (s.playing) "playing" else "paused")
        store.setText("media.title", "Night Drive")
        store.setText("media.artist", "The Example Band")
        store.setText("media.album", "Example")
        store.setText("media.app", "Music")
        store.setNumber("media.position", at, Quantity.DURATION)
        store.setNumber("media.duration", TRACK, Quantity.DURATION)
        store.setNumber("media.progress", at / TRACK, Quantity.FRACTION)
    }

    private fun clear(store: DataStore) {
        for (k in DataCatalog.keys) {
            if (INVENTED.any { k.key.startsWith(it) }) store.setMissing(k.key, Status.UNSUPPORTED)
        }
        for (k in SETTABLE) store.setMissing(k, Status.UNSUPPORTED)
    }

    private var lastWarnings: Scenario? = null
    private var warnings = ItemList(emptyList())

    /** Names of apps for previews, where no real device is at hand. */
    val apps: List<Pair<String, String>> = listOf(
        "Maps" to "example.maps", "Music" to "example.music", "Phone" to "example.phone", "Radio" to "example.radio", "Podcasts" to "example.podcasts",
        "Browser" to "example.browser", "Camera" to "example.camera", "Files" to "example.files", "Gallery" to "example.gallery", "Messages" to "example.messages",
        "Weather" to "example.weather", "Calendar" to "example.calendar", "Clock" to "example.clock", "Settings" to "example.settings", "Video" to "example.video",
    )

    private const val TRACK = 214.0

    private val INVENTED = listOf("vehicle.", "signals.", "weather.", "media.")
    private val SETTABLE = DataCatalog.keys.map { it.key }.filter { it.startsWith("vehicle.climate.") }.map { it + DataCatalog.SET }
    private val PICKED = ItemList(listOf("Boost pressure" to "0.8 bar", "Gearbox oil" to "74 °C", "Steering angle" to "3°").map { Item(mapOf("label" to it.first, "value" to it.second)) })
    private val CLOSED = listOf("vehicle.doors.frontRight", "vehicle.doors.rearLeft", "vehicle.doors.rearRight", "vehicle.trunk", "vehicle.hood")
    private val OBSTACLES = DataCatalog.keys.map { it.key }.filter { it.startsWith("vehicle.parking.") }
}
