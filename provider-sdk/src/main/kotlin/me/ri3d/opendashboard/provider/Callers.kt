package me.ri3d.opendashboard.provider

import android.content.Context
import android.os.Process

/**
 * Which apps may use which source. Only the user adds one, in [ConnectActivity]; without it any app on the device
 * could read the car's data or send it commands.
 */
internal class Callers(private val context: Context) {
    private val kept = context.getSharedPreferences("opendashboard_callers", Context.MODE_PRIVATE)

    fun allow(service: String, packageName: String): Boolean {
        val signer = Signer.of(context, packageName) ?: return false
        return kept.edit().putString("$service|$packageName", signer).commit()
    }

    /**
     * An app may use its own sources: the launcher has some built in. Several apps can share one uid; then each of
     * them can act as the other, so one allowed is enough.
     */
    fun allows(service: String, uid: Int): Boolean = uid == Process.myUid() || context.packageManager.getPackagesForUid(uid).orEmpty().any { name ->
        val signer = kept.getString("$service|$name", null)
        signer != null && signer == Signer.of(context, name)
    }
}
