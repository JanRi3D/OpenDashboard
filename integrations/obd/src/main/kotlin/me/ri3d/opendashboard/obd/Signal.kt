package me.ri3d.opendashboard.obd

/**
 * One value OBD-II knows: which parameter of service 01 carries it, and how it becomes a value in the unit of
 * OpenDashboard's specification (a number, or true or false).
 */
class Signal(
    val key: String,
    val pid: Int,
    val length: Int,
    /** Asking more often than every so many milliseconds is a waste: it does not change that fast. */
    val pace: Int,
    val value: (IntArray) -> Any,
) {
    companion object {
        const val WARNINGS = "vehicle.warnings"
        const val CONSUMPTION = "vehicle.consumption"
        const val SPEED_PID = 0x0D
        const val STATUS_PID = 0x01

        private fun word(b: IntArray) = b[0] * 256 + b[1]

        val ALL = listOf(
            Signal("vehicle.speed", SPEED_PID, 1, 0) { it[0] / 3.6 },
            Signal("vehicle.rpm", 0x0C, 2, 0) { word(it) / 4.0 },
            Signal("vehicle.running", 0x0C, 2, 1_000) { word(it) > 0 },
            Signal("vehicle.temperature.coolant", 0x05, 1, 3_000) { it[0] - 40.0 },
            Signal("vehicle.temperature.oil", 0x5C, 1, 3_000) { it[0] - 40.0 },
            Signal("vehicle.temperature.outside", 0x46, 1, 20_000) { it[0] - 40.0 },
            Signal("vehicle.fuel.level", 0x2F, 1, 10_000) { it[0] / 255.0 },
            Signal("vehicle.battery.level", 0x5B, 1, 10_000) { it[0] / 255.0 },
            Signal("vehicle.battery.voltage", 0x42, 2, 3_000) { word(it) / 1000.0 },
            Signal("vehicle.odometer", 0xA6, 4, 20_000) { (it[0] * 16_777_216.0 + it[1] * 65_536.0 + it[2] * 256.0 + it[3]) * 100.0 },
            // Litres per hour. Poller makes litres per 100 km of it.
            Signal(CONSUMPTION, 0x5E, 2, 500) { word(it) / 20.0 },
            Signal("ext.obd.fuelRate", 0x5E, 2, 500) { word(it) / 20.0 },
            Signal("ext.obd.load", 0x04, 1, 300) { it[0] / 255.0 },
            Signal("ext.obd.throttle", 0x11, 1, 300) { it[0] / 255.0 },
            Signal("ext.obd.manifold", 0x0B, 1, 300) { it[0].toDouble() },
            Signal("ext.obd.barometer", 0x33, 1, 20_000) { it[0].toDouble() },
            Signal("ext.obd.intake", 0x0F, 1, 3_000) { it[0] - 40.0 },
            Signal("ext.obd.air", 0x10, 2, 500) { word(it) / 100.0 },
            Signal("ext.obd.runtime", 0x1F, 2, 1_000) { word(it).toDouble() },
            // True while the engine's fault light is on. Poller turns it into words.
            Signal(WARNINGS, STATUS_PID, 4, 4_000) { it[0] and 0x80 != 0 },
        )
    }
}
