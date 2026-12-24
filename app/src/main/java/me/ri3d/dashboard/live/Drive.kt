package me.ri3d.dashboard.live

import android.content.SharedPreferences

/**
 * Counts the trip. It begins when the car moves after half an hour of rest; a stop at a traffic light or for bread
 * belongs to it.
 */
class Drive(private val store: SharedPreferences?) {
    var seconds = 0.0
        private set
    var km = 0.0
        private set

    /** How long the car has been standing. */
    private var rest = 0.0
    private var kept = 0.0

    val trip: Trip? get() = if (km < 0.05) null else Trip(seconds.toLong(), km.toFloat(), rest < SHORT)

    /** Goes on where the last run of the app has ended. */
    fun begin(now: Long) {
        val store = store ?: return
        seconds = store.getFloat("trip.seconds", 0f).toDouble()
        km = store.getFloat("trip.km", 0f).toDouble()
        // A radio without a battery for its clock wakes up in the past.
        rest = ((now - store.getLong("trip.at", 0)) / 1000.0).takeIf { it >= 0 } ?: LONG
        // Up to version 2.0.1, a parked car could count 461 km/h. The next trip begins anew then.
        if (km * 3600 > seconds * Car.TOO_FAST) {
            seconds = 0.0
            km = 0.0
            rest = LONG
        }
        kept = km
    }

    /** [passed] seconds have gone by at a speed of [kmh]. */
    fun tick(passed: Double, kmh: Float, now: Long) {
        // The radio was asleep. Nobody knows how far the car went.
        val moves = kmh >= 3 && passed <= 10
        if (!moves) {
            val before = rest
            rest += passed
            if (before < SHORT && rest >= SHORT) keep(now)
            return
        }
        if (rest >= LONG) {
            seconds = 0.0
            km = 0.0
            kept = 0.0
        } else seconds += rest
        rest = 0.0
        seconds += passed
        km += kmh * passed / 3600
        if (km - kept >= 0.5) keep(now)
    }

    private fun keep(now: Long) {
        kept = km
        store?.edit()?.putFloat("trip.seconds", seconds.toFloat())?.putFloat("trip.km", km.toFloat())?.putLong("trip.at", now)?.apply()
    }

    private companion object {
        const val LONG = 30 * 60.0
        /** After a minute of standing the trip counts as over, until the car moves on. */
        const val SHORT = 60.0
    }
}
