package me.ri3d.dashboard.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.page.Words

/** What happens beside the app: which phone is connected, whether Android Auto runs, and where it leads. */
class Around(private val context: Context, private val prefs: Prefs, private val live: Live, private val apps: Apps) {
    private var words: Words? = null
    private var language: String? = null

    /** The packages that show a lasting notification, as far as the app may see them. */
    var busy: Set<String> = emptySet()

    fun start() {
        Radio.listen(context, IntentFilter(Turns.SAID)) { intent ->
            live.route = intent.extras?.let { Turns.route(it, words()) }
            look()
            live.changed()
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        Radio.listen(context, filter) { phone() }
        phone()
    }

    /** The turns are named in the language of the app. */
    private fun words(): Words {
        val old = words
        if (old != null && language == prefs.language) return old
        language = prefs.language
        return Words(HomeActivity.inLanguage(context, prefs.language), prefs).also { words = it }
    }

    /** Whether Android Auto runs. Nothing tells this by itself, so somebody has to look now and then. */
    fun look() {
        val runs = live.route != null || autoRuns()
        if (runs != live.autoRuns) {
            live.autoRuns = runs
            live.changed()
        }
    }

    private fun autoRuns(): Boolean {
        val auto = apps.of(Glyph.AUTO)?.packageName ?: return false
        if (auto in busy) return true
        // Later versions of Android only show an app its own services.
        if (Build.VERSION.SDK_INT >= 26) return false
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        @Suppress("DEPRECATION")
        return manager.getRunningServices(200).any { it.foreground && it.service.packageName == auto }
    }

    /** Finds the connected phone. There is no official way to ask for it, but the question has an answer since Android 4.2. */
    @SuppressLint("MissingPermission")
    fun phone() {
        val name = try {
            if (!prefs.showPhone || Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) null
            else {
                @Suppress("DEPRECATION")
                val bluetooth = BluetoothAdapter.getDefaultAdapter()?.takeIf { it.isEnabled }
                bluetooth?.bondedDevices.orEmpty().filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE }
                    .firstOrNull { it.javaClass.getMethod("isConnected").invoke(it) == true }?.name
            }
        } catch (e: Exception) {
            Log.write("Phone", "Cannot be asked for", e)
            null
        }
        if (name != live.phone) {
            live.phone = name
            live.changed()
        }
    }
}
