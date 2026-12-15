package me.ri3d.opendashboard.data

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import java.util.TimeZone

/**
 * What Android itself knows: time, connections, battery, volume. Nothing here is guessed: what the device does
 * not say has no value and a status that says why.
 */
class SystemData(private val context: Context, private val store: DataStore, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            time()
            // A little after the minute begins, so that rounding can never show the minute before.
            main.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L + 20L)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_TICK -> time()
                Intent.ACTION_BATTERY_CHANGED -> battery(intent)
                VOLUME_CHANGED -> volume()
                BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> bluetooth()
                else -> network()
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        val filter = IntentFilter()
        for (a in listOf(
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_TICK, Intent.ACTION_BATTERY_CHANGED,
            VOLUME_CHANGED, BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED,
            WifiManager.WIFI_STATE_CHANGED_ACTION, WifiManager.NETWORK_STATE_CHANGED_ACTION, WifiManager.RSSI_CHANGED_ACTION, CONNECTIVITY,
        )) filter.addAction(a)
        val battery = context.registerReceiver(receiver, filter)
        if (battery?.action == Intent.ACTION_BATTERY_CHANGED) battery(battery)
        main.removeCallbacks(tick)
        tick.run()
        // Head units sleep for days without a word; nothing from before counts as known.
        network()
        bluetooth()
        volume()
    }

    fun stop() {
        if (!running) return
        running = false
        context.unregisterReceiver(receiver)
        main.removeCallbacks(tick)
    }

    private fun time() {
        val now = System.currentTimeMillis()
        // Whole minutes only: a theme cannot show seconds, and every change costs a look at the whole scene.
        val local = now + TimeZone.getDefault().getOffset(now)
        store.setInstant("system.time", (local - ((local % 60_000L) + 60_000L) % 60_000L).toDouble())
        changed()
    }

    private fun battery(i: Intent) {
        // A head unit has no battery of its own, and some report a full one nevertheless unless asked this way.
        if (!i.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
            store.setMissing("system.battery.level", Status.UNSUPPORTED)
            store.setMissing("system.battery.charging", Status.UNSUPPORTED)
        } else {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) store.setNumber("system.battery.level", level.toDouble() / scale, Quantity.FRACTION)
            store.setBoolean("system.battery.charging", i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
        }
        changed()
    }

    private fun volume() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val most = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (most > 0) store.setNumber("system.volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / most, Quantity.FRACTION)
        changed()
    }

    @Suppress("DEPRECATION") // The newer calls do not exist on the devices this is written for.
    private fun network() {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val onWifi = connectivity.getNetworkInfo(ConnectivityManager.TYPE_WIFI)?.isConnected ?: false
        store.setBoolean("system.wifi.connected", onWifi)
        store.setBoolean("system.mobile.connected", connectivity.getNetworkInfo(ConnectivityManager.TYPE_MOBILE)?.isConnected ?: false)
        val info = if (onWifi) wifi?.connectionInfo else null
        if (info == null) {
            store.setMissing("system.wifi.level", Status.UNAVAILABLE)
            store.setMissing("system.wifi.name", Status.UNAVAILABLE)
        } else {
            store.setNumber("system.wifi.level", WifiManager.calculateSignalLevel(info.rssi, 5) / 4.0, Quantity.FRACTION)
            val name = info.ssid?.trim('"') ?: ""
            // Since Android 8 the name counts as a hint to the place and needs the location permission.
            if (name.isEmpty() || name == "<unknown ssid>") {
                store.setMissing("system.wifi.name", if (Build.VERSION.SDK_INT >= 26) Status.DENIED else Status.UNAVAILABLE)
            } else {
                store.setText("system.wifi.name", name)
            }
        }
        changed()
    }

    @Suppress("DEPRECATION")
    private fun bluetooth() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            store.setMissing("system.bluetooth.enabled", Status.UNSUPPORTED)
            store.setMissing("system.bluetooth.connected", Status.UNSUPPORTED)
            changed()
            return
        }
        store.setBoolean("system.bluetooth.enabled", adapter.isEnabled)
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            store.setMissing("system.bluetooth.connected", Status.DENIED)
        } else {
            val any = intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).any {
                adapter.getProfileConnectionState(it) == BluetoothAdapter.STATE_CONNECTED
            }
            store.setBoolean("system.bluetooth.connected", any)
        }
        changed()
    }

    private companion object {
        const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

        @Suppress("DEPRECATION")
        const val CONNECTIVITY = ConnectivityManager.CONNECTIVITY_ACTION
    }
}
