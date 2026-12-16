package me.ri3d.opendashboard.obd

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import me.ri3d.opendashboard.provider.Provider
import me.ri3d.opendashboard.provider.Reason
import me.ri3d.opendashboard.provider.State

/** Speed from satellites, for cars that tell nothing else. The position itself does not leave this app. */
class GpsProvider : Provider(), LocationListener {
    private var keys: Set<String> = emptySet()
    private var listening = false

    private val manager: LocationManager? get() = getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    override fun onDestroy() {
        super.onDestroy()
        if (running === this) running = null
    }

    override fun onWanted(wanted: Map<String, Int>) {
        keys = wanted.keys
        begin()
    }

    /** Also called when the user gave the permission meanwhile. */
    fun begin() {
        val m = manager
        if (listening) m?.removeUpdates(this)
        listening = false
        if (keys.isEmpty()) return
        when {
            m == null || LocationManager.GPS_PROVIDER !in m.allProviders -> none(State.FAILED, R.string.no_gps, Reason.UNSUPPORTED)
            !mayLocate(this) -> none(State.NEEDS_SETTINGS, R.string.needs_permission, Reason.DENIED)
            else -> try {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0f, this, Looper.getMainLooper())
                listening = true
                if (m.isProviderEnabled(LocationManager.GPS_PROVIDER)) state(State.CONNECTING, getString(R.string.no_fix)) else onProviderDisabled(LocationManager.GPS_PROVIDER)
            } catch (_: SecurityException) {
                none(State.NEEDS_SETTINGS, R.string.needs_permission, Reason.DENIED)
            }
        }
    }

    private fun none(state: Int, words: Int, reason: Int) {
        state(state, getString(words))
        for (k in keys) missing(k, reason)
    }

    override fun onLocationChanged(location: Location) {
        state(State.READY)
        // Standing still, the position wanders a little, and that looks like driving slowly.
        if (location.hasSpeed()) set("vehicle.speed", location.speed.toDouble().let { if (it < 0.5) 0.0 else it }) else missing("vehicle.speed")
        if (location.hasAltitude()) set("ext.gps.altitude", location.altitude) else missing("ext.gps.altitude")
        // Only what moves has a direction.
        if (location.hasBearing() && location.speed > 1f) set("ext.gps.direction", location.bearing.toDouble()) else missing("ext.gps.direction")
    }

    override fun onProviderDisabled(provider: String) = none(State.FAILED, R.string.gps_off, Reason.UNAVAILABLE)

    override fun onProviderEnabled(provider: String) = state(State.CONNECTING, getString(R.string.no_fix))

    @Deprecated("Old versions of Android call it and crash if it is missing")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    companion object {
        /** The service while it runs, to tell it about a new permission. */
        var running: GpsProvider? = null
            private set

        fun mayLocate(context: Context): Boolean = Build.VERSION.SDK_INT < 23 || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
