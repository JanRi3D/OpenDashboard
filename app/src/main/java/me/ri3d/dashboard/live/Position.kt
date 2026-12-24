package me.ri3d.dashboard.live

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import me.ri3d.dashboard.keep.Log

/** The speed as the satellites see it. Where the car is, the app neither keeps nor sends. */
class Position(private val context: Context, private val live: Live) : LocationListener {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var runs = false
    private var last = 0L

    private val allowed get() = Build.VERSION.SDK_INT < 23 || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun use(wanted: Boolean) {
        val on = wanted && allowed
        if (on == runs) return
        try {
            if (on) manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this) else manager.removeUpdates(this)
            runs = on
        } catch (e: RuntimeException) {
            // A device without satellites throws here.
            Log.write("Position", "Cannot be used", e)
        }
        if (!on) live.car.forget(Source.POSITION)
    }

    override fun onLocationChanged(location: Location) {
        if (!location.hasSpeed()) return
        last = SystemClock.elapsedRealtime()
        // The position of a parked car wanders about a little.
        val kmh = location.speed * 3.6f
        if (live.car.set(Source.POSITION, Signal.SPEED, if (kmh < 2) 0f else kmh)) live.changed()
    }

    /** In a tunnel the last speed says nothing any more. */
    fun look() {
        if (last > 0 && SystemClock.elapsedRealtime() - last > 6000 && live.car.set(Source.POSITION, Signal.SPEED, null)) live.changed()
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) = Unit
}
