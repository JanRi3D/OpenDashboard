package me.ri3d.opendashboard.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import me.ri3d.opendashboard.data.CarData
import me.ri3d.opendashboard.provider.Contract

/** Asks a car data app to let the launcher use it. The question is the app's own; the launcher only opens it. */
object CarLinks {
    const val CONNECT = 44

    fun ask(activity: Activity, found: CarData.Found): Boolean {
        if (found.offers == null) return false
        val question = Intent(Contract.ACTION_CONNECT).setPackage(found.component.packageName).putExtra(Contract.EXTRA_SERVICE, found.component.className)
        return try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(question, CONNECT)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
