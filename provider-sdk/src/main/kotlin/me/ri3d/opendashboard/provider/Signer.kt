package me.ri3d.opendashboard.provider

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest

/**
 * Who made an app, as far as Android can tell: a short name for its signing key. Another app can take the same
 * package name once the first one is gone, but not the same key.
 */
object Signer {
    /** Null if the app is not there or cannot be seen. */
    fun of(context: Context, packageName: String): String? {
        val signatures = try {
            if (Build.VERSION.SDK_INT >= 28) Signing.read(context.packageManager, packageName) else legacy(context.packageManager, packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        if (signatures == null || signatures.isEmpty()) return null
        val sha = MessageDigest.getInstance("SHA-256")
        // All of them, whatever their order: before Android 4.4 an app could add the certificate of somebody else.
        for (one in signatures.map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.sorted()) sha.update(one.toByteArray())
        return hex(sha.digest())
    }

    @Suppress("DEPRECATION")
    @SuppressLint("PackageManagerGetSignatures") // The result counts as a whole, see above.
    private fun legacy(manager: PackageManager, name: String): Array<Signature>? = manager.getPackageInfo(name, PackageManager.GET_SIGNATURES).signatures

    /** In a class of its own: these types do not exist on older Android. */
    @TargetApi(28)
    private object Signing {
        fun read(manager: PackageManager, name: String): Array<Signature>? {
            val info: PackageInfo = manager.getPackageInfo(name, PackageManager.GET_SIGNING_CERTIFICATES)
            val signing = info.signingInfo ?: return null
            // After a change of keys the oldest one still names the app, as it does on older Android.
            return if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory?.take(1)?.toTypedArray()
        }
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
