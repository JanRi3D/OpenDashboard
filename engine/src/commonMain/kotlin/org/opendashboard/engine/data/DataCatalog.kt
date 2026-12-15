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
)

/**
 * The keys themes can rely on (architecture 5.1). A key outside this list is not an error: an integration may
 * offer more. Whether a device offers a key is only known on the device.
 */
object DataCatalog {
    private val list = ArrayList<DataKey>()

    val keys: List<DataKey> get() = list

    fun find(key: String): DataKey? = list.firstOrNull { it.key == key }

    private fun add(group: String, key: String, kind: Int, label: String, quantity: Int = Quantity.NONE, example: String? = null) {
        val shown = example ?: when {
            kind == Kind.TEXT || (kind == Kind.NUMBER && quantity == Quantity.NONE) -> key
            quantity == Quantity.SPEED -> "format($key, 'speed')"
            quantity == Quantity.DISTANCE -> "format($key, 'distance')"
            quantity == Quantity.TEMPERATURE -> "format($key, 'temperature')"
            quantity == Quantity.FRACTION -> "format($key, 'percent')"
            quantity == Quantity.ROTATION -> "format($key, '0')"
            quantity == Quantity.DURATION -> "format($key, 'duration')"
            else -> ""
        }
        list.add(DataKey(key, kind, quantity, group, label, shown))
    }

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
        add(system, "nav.page", Kind.TEXT, "Id of the page on screen")
        add(system, "nav.canGoBack", Kind.BOOL, "There is a page to go back to")

        val media = "Media"
        add(media, "media.state", Kind.TEXT, "'playing', 'paused' or 'stopped'")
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
        add(vehicle, "vehicle.speed", Kind.NUMBER, "Speed", Quantity.SPEED)
        add(vehicle, "vehicle.rpm", Kind.NUMBER, "Engine speed", Quantity.ROTATION)
        add(vehicle, "vehicle.fuel.level", Kind.NUMBER, "Fuel level", Quantity.FRACTION)
        add(vehicle, "vehicle.battery.level", Kind.NUMBER, "Drive battery level", Quantity.FRACTION)
        add(vehicle, "vehicle.battery.voltage", Kind.NUMBER, "Voltage of the 12 V battery", example = "format(vehicle.battery.voltage, '0.0')")
        add(vehicle, "vehicle.range", Kind.NUMBER, "Range", Quantity.DISTANCE)
        add(vehicle, "vehicle.odometer", Kind.NUMBER, "Odometer", Quantity.DISTANCE)
        add(vehicle, "vehicle.consumption", Kind.NUMBER, "Consumption in litres per 100 km", example = "format(vehicle.consumption, '0.0')")
        add(vehicle, "vehicle.temperature.outside", Kind.NUMBER, "Outside temperature", Quantity.TEMPERATURE)
        add(vehicle, "vehicle.temperature.inside", Kind.NUMBER, "Inside temperature", Quantity.TEMPERATURE)
        add(vehicle, "vehicle.temperature.coolant", Kind.NUMBER, "Coolant temperature", Quantity.TEMPERATURE)
        add(vehicle, "vehicle.gear", Kind.TEXT, "Gear")
        add(vehicle, "vehicle.doors.open", Kind.BOOL, "A door is open")
        add(vehicle, "vehicle.locked", Kind.BOOL, "The car is locked")
        add(vehicle, "vehicle.lights.low", Kind.BOOL, "Low beam is on")
        add(vehicle, "vehicle.warnings", Kind.LIST, "Warnings: text, severity", example = "first(vehicle.warnings).text")

        val weather = "Weather"
        add(weather, "weather.temperature", Kind.NUMBER, "Temperature", Quantity.TEMPERATURE)
        add(weather, "weather.condition", Kind.TEXT, "Conditions in words")
    }
}
