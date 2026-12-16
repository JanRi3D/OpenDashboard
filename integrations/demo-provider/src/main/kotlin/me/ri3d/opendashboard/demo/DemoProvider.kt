package me.ri3d.opendashboard.demo

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import me.ri3d.opendashboard.provider.Provider
import me.ri3d.opendashboard.provider.Result
import me.ri3d.opendashboard.provider.State
import kotlin.math.max
import kotlin.math.sin

/** Drives an invented car around. Everything a real one would ask the car is calculated in [drive]. */
class DemoProvider : Provider() {
    private val main = Handler(Looper.getMainLooper())
    private var start = SystemClock.elapsedRealtime()
    private var temperature = 21.0
    private var fan = 0.4
    private var speed = 0.0

    private val next = object : Runnable {
        override fun run() {
            drive((SystemClock.elapsedRealtime() - start) / 1000.0)
            main.postDelayed(this, 100)
        }
    }

    /** Somebody looks, or nobody any more. A real source opens and closes its connection to the car here. */
    override fun onWanted(wanted: Map<String, Int>) {
        main.removeCallbacks(next)
        if (wanted.isEmpty()) return
        state(State.READY)
        next.run()
    }

    /** Units are those of the specification: metres per second, kilopascals, 0 to 1. */
    private fun drive(seconds: Double) {
        // Half a minute in town, then a stop.
        val around = seconds % 45.0
        val kmh = if (around < 30.0) max(0.0, 50.0 * sin(around / 30.0 * Math.PI) + 4.0 * sin(seconds * 1.7)) else 0.0
        speed = kmh / 3.6
        set("vehicle.speed", speed)
        set("vehicle.rpm", if (kmh == 0.0) 800.0 else 1_100.0 + kmh * 28.0)
        set("vehicle.gear", if (kmh == 0.0) "P" else "D")
        val fuel = max(0.05, 0.6 - seconds / 600.0)
        set("vehicle.fuel.level", fuel)
        set("vehicle.range", fuel * 700_000.0)
        set("vehicle.temperature.outside", 17.5)
        set("vehicle.temperature.coolant", 88.0)
        set("vehicle.doors.open", around > 38.0)
        for (tyre in listOf("frontLeft", "frontRight", "rearLeft")) set("vehicle.tyres.$tyre", 240.0)
        // Something a car does not always have.
        missing("vehicle.tyres.rearRight")
        set("vehicle.climate.temperature.driver", temperature)
        set("vehicle.climate.fan", fan)
        setWarnings(if (fuel < 0.1) listOf(Warning(getString(R.string.low_fuel), critical = false)) else emptyList())
        set("ext.demo.boost", kmh * 1.6)
    }

    override fun onCommand(command: String, argument: Argument, answer: (Int, String?) -> Unit) {
        when (command) {
            "vehicle.climate.temperature.driver.set" -> {
                temperature = argument.number
                answer(Result.DONE, null)
            }

            "vehicle.climate.fan.set" -> {
                fan = argument.number
                answer(Result.DONE, null)
            }

            // Whether something is safe now is for the source to decide: only it knows the car.
            "ext.demo.trip.reset" -> if (speed > 0.0) {
                answer(Result.REFUSED, getString(R.string.driving))
            } else {
                start = SystemClock.elapsedRealtime()
                answer(Result.DONE, null)
            }

            else -> answer(Result.UNKNOWN_COMMAND, null)
        }
    }
}
