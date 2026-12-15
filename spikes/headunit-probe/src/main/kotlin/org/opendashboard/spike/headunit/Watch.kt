package org.opendashboard.spike.headunit

import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

/** Actions that music players commonly broadcast when the track or play state changes. */
val MEDIA_ACTIONS = listOf(
    "com.android.music.metachanged",
    "com.android.music.playstatechanged",
    "com.android.music.playbackcomplete",
    "com.android.music.queuechanged",
    "com.htc.music.metachanged",
    "com.sec.android.app.music.metachanged",
    "com.samsung.sec.android.MusicPlayer.metachanged",
    "com.sonyericsson.music.metachanged",
    "com.miui.player.metachanged",
    "com.spotify.music.metadatachanged",
    "com.spotify.music.playbackstatechanged",
    "com.amazon.mp3.metachanged",
    "com.nullsoft.winamp.metachanged",
    "com.andrew.apollo.metachanged",
    "fm.last.android.metachanged",
    "com.real.IMP.metachanged",
    "com.rdio.android.metachanged",
)

/** Describes a broadcast without recording personal content: keys and value types only. */
fun describeExtras(intent: Intent): String {
    val extras = intent.extras ?: return "no extras"
    return try {
        extras.keySet().sorted().joinToString(", ") { key ->
            @Suppress("DEPRECATION")
            val v = extras.get(key)
            val kind = when (v) {
                null -> "null"
                is String -> "text(${v.length})"
                is Boolean -> "bool=$v"
                is Int, is Long -> "number"
                else -> v.javaClass.simpleName
            }
            "$key:$kind"
        }
    } catch (t: Throwable) {
        "extras unreadable: ${t.javaClass.simpleName}"
    }
}

/** Declared in the manifest, so the system can start the probe for these events. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val detail = if (action.startsWith("android.intent.action.MEDIA_")) "path=${intent.data?.path}" else ""
        EventLog.add(context, "broadcast(manifest) $action", detail)
    }
}

/**
 * Keeps the probe's process alive during the ignition test, listens to broadcasts that can only be
 * received while running, and writes a heartbeat so that gaps in the log show sleep or a kill.
 */
class WatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastWall = 0L
    private var lastElapsed = 0L
    private var lastUptime = 0L
    private var beats = 0

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            val detail = when {
                action in MEDIA_ACTIONS -> {
                    val described = describeExtras(intent)
                    lastMediaAction = action
                    lastMediaExtras = described
                    mediaActionsSeen.add(action)
                    described
                }
                action == BluetoothAdapter.ACTION_STATE_CHANGED -> "state=" + intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                else -> ""
            }
            EventLog.add(context, "broadcast $action", detail)
        }
    }

    private val heartbeat = object : Runnable {
        override fun run() {
            val wall = System.currentTimeMillis()
            val elapsed = SystemClock.elapsedRealtime()
            val uptime = SystemClock.uptimeMillis()
            if (lastWall != 0L) {
                val dWall = wall - lastWall
                val dElapsed = elapsed - lastElapsed
                val dUptime = uptime - lastUptime
                if (dWall > HEARTBEAT_MS + 5000 || dWall < 0 || dElapsed > HEARTBEAT_MS + 5000) {
                    EventLog.add(this@WatchService, "gap", "wall +${dWall / 1000}s, elapsed +${dElapsed / 1000}s, awake +${dUptime / 1000}s")
                } else if (++beats % 20 == 0) {
                    EventLog.add(this@WatchService, "heartbeat")
                }
            }
            lastWall = wall
            lastElapsed = elapsed
            lastUptime = uptime
            handler.postDelayed(this, HEARTBEAT_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        EventLog.add(this, "watch service created")
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SHUTDOWN)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            @Suppress("DEPRECATION")
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            for (a in MEDIA_ACTIONS) addAction(a)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
        } catch (t: Throwable) {
            EventLog.add(this, "could not register receiver", t.toString())
        }
        handler.post(heartbeat)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) EventLog.add(this, "watch service restarted by the system")
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(heartbeat)
        try {
            unregisterReceiver(receiver)
        } catch (t: Throwable) {
            // Was never registered.
        }
        EventLog.add(this, "watch service destroyed")
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        EventLog.add(this, "task removed")
    }

    override fun onLowMemory() {
        EventLog.add(this, "low memory")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val HEARTBEAT_MS = 15_000L

        @Volatile var running = false
        @Volatile var lastMediaAction: String? = null
        @Volatile var lastMediaExtras: String? = null
        val mediaActionsSeen: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())
    }
}
