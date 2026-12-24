package me.ri3d.dashboard.live

import me.ri3d.dashboard.live.AdayoCar.Order

/** A direct control and a test can request the same value. The test must remain stationary throughout. */
internal class CarChange(val signal: Signal, val value: Float, val checking: Boolean = false) {
    /** Keep new controls stop-only unless explicitly included here. */
    fun allowed(stands: Boolean) = signal.changes && value.isFinite() && (stands || !checking && when (signal) {
        Signal.HEAT_LEFT, Signal.HEAT_RIGHT, Signal.VENT_LEFT, Signal.VENT_RIGHT,
        Signal.HEAT_RL, Signal.HEAT_RR, Signal.VENT_RL, Signal.VENT_RR, Signal.WHEEL,
        Signal.TEMP_LEFT, Signal.TEMP_RIGHT, Signal.FAN, Signal.AIR, Signal.AUTO, Signal.COOL,
        Signal.MAX, Signal.LOOP, Signal.FRONT, Signal.REAR -> true
        else -> false
    })
}

/** Owned by the radio thread. A finger sliding over a control only needs its latest setting sent. */
internal class AdayoCommands(private val car: AdayoCar, private val permitted: (Signal) -> Boolean = { true }) {
    private val pending = LinkedHashMap<Signal, CarChange>()

    /** True when the caller must schedule the first send. */
    fun add(change: CarChange): Boolean {
        val first = pending.isEmpty()
        pending[change.signal] = change
        return first
    }

    fun clear() = pending.clear()

    /** True when another request is waiting. */
    fun next(now: Long, refreshMotion: () -> Unit, send: (Order) -> Unit): Boolean {
        val change = pending.values.firstOrNull() ?: return false
        pending.remove(change.signal)
        // The equipment or connection may have changed since the tap. Never drop unrelated requests.
        refreshMotion()
        if (change.allowed(car.stands) && permitted(change.signal) && change.signal in car.tells(now)) {
            for ((i, order) in car.orders(change.signal, change.value, now).withIndex()) {
                if (i > 0) {
                    refreshMotion()
                    if (!change.allowed(car.stands) || !permitted(change.signal)) break
                }
                send(order)
            }
        }
        return pending.isNotEmpty()
    }
}
