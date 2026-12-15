package me.ri3d.opendashboard.data

import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore

/** Android only tells apps with notification access what is playing. Nothing is read from the notifications. */
@TargetApi(18)
class MediaAccessService : NotificationListenerService() {
    // Before Android 5 both have to exist.
    override fun onNotificationPosted(notification: StatusBarNotification?) = Unit

    override fun onNotificationRemoved(notification: StatusBarNotification?) = Unit
}

/**
 * What is playing, and the keys to control it.
 *
 * - Android 5 and later: the players' media sessions, if the user granted notification access.
 * - Before: only what players announce by themselves. Many do, in the form Android's own player started; some
 *   never do, and then there is nothing to show. Keys work everywhere.
 */
class MediaData(private val context: Context, private val store: DataStore, private val pictures: HostPictures, private val changed: () -> Unit) {
    /** One way of learning what plays. */
    private interface Source {
        fun start()

        fun stop()

        fun seek(to: Double): Boolean
    }

    private val main = Handler(Looper.getMainLooper())
    private val source: Source = if (Build.VERSION.SDK_INT >= 21) Sessions() else Broadcasts()

    // The position is computed from the last report, so nobody has to ask the player every second.
    private var position = 0.0
    private var duration = 0.0
    private var reportedAt = 0L
    private var speed = 0.0

    /** Whether the scene on screen shows the position; without it the second hand does not run. */
    var showsProgress = false
        set(value) {
            if (field == value) return
            field = value
            schedule()
        }

    private val second = Runnable {
        writePosition()
        changed()
        schedule()
    }

    fun start() {
        source.start()
        schedule()
    }

    fun stop() {
        source.stop()
        main.removeCallbacks(second)
    }

    /** Whether the user could allow more than is known now. */
    fun needsAccess(): Boolean = Build.VERSION.SDK_INT >= 21 && !hasAccess(context)

    private fun schedule() {
        main.removeCallbacks(second)
        if (showsProgress && speed > 0.0 && duration > 0.0) main.postDelayed(second, 1000)
    }

    private fun clear(status: Int) {
        for (k in KEYS) store.setMissing("media.$k", status)
        speed = 0.0
        duration = 0.0
        schedule()
        changed()
    }

    private fun text(key: String, value: String?) {
        if (value.isNullOrBlank()) store.setMissing("media.$key", Status.UNAVAILABLE) else store.setText("media.$key", value)
    }

    private fun time(positionSeconds: Double, durationSeconds: Double, rate: Double) {
        position = positionSeconds
        duration = durationSeconds
        speed = rate
        reportedAt = SystemClock.elapsedRealtime()
        writePosition()
        schedule()
    }

    private fun positionNow(): Double = position + speed * (SystemClock.elapsedRealtime() - reportedAt) / 1000.0

    private fun writePosition() {
        if (!(duration > 0.0)) {
            for (k in listOf("progress", "position", "duration")) store.setMissing("media.$k", Status.UNAVAILABLE)
            return
        }
        val now = positionNow().coerceIn(0.0, duration)
        store.setNumber("media.position", now, Quantity.DURATION)
        store.setNumber("media.duration", duration, Quantity.DURATION)
        store.setNumber("media.progress", now / duration, Quantity.FRACTION)
    }

    // ---------------------------------------------------------------- control

    fun playPause() = key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

    fun next() = key(KeyEvent.KEYCODE_MEDIA_NEXT)

    fun previous() = key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** Returns false if the player cannot be told. Only media sessions have this. */
    fun seek(toSeconds: Double, bySeconds: Double): Boolean {
        val to = if (!toSeconds.isNaN()) toSeconds else positionNow() + bySeconds
        return !to.isNaN() && source.seek(to.coerceIn(0.0, duration))
    }

    /** The key every headset has. Android passes it to the player that played last. */
    private fun key(code: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val now = SystemClock.uptimeMillis()
            val event = KeyEvent(now, now, action, code, 0)
            if (Build.VERSION.SDK_INT >= 19) {
                audio.dispatchMediaKeyEvent(event)
            } else {
                context.sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event), null)
            }
        }
    }

    // ---------------------------------------------------------------- before Android 5

    private inner class Broadcasts : BroadcastReceiver(), Source {
        private var running = false
        private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        override fun start() {
            if (running) return
            running = true
            val filter = IntentFilter()
            for (player in PLAYERS) for (what in listOf("metachanged", "playstatechanged", "playbackcomplete")) filter.addAction("$player.$what")
            context.registerReceiver(this, filter)
            // Something may be playing that started before the launcher; what it is will be known with the next track.
            if (store.statusOf("media.state") != Status.OK) {
                clear(Status.UNAVAILABLE)
                if (audio.isMusicActive) store.setText("media.state", "playing")
            }
        }

        override fun stop() {
            if (!running) return
            running = false
            context.unregisterReceiver(this)
        }

        override fun seek(to: Double): Boolean = false

        override fun onReceive(c: Context, i: Intent) {
            if (i.action?.endsWith("playbackcomplete") == true) {
                store.setText("media.state", "stopped")
                time(0.0, duration, 0.0)
                changed()
                return
            }
            val playing = i.getBooleanExtra("playing", i.getBooleanExtra("playstate", audio.isMusicActive))
            store.setText("media.state", if (playing) "playing" else "paused")
            if (i.hasExtra("track")) {
                text("title", i.getStringExtra("track"))
                text("artist", i.getStringExtra("artist"))
                text("album", i.getStringExtra("album"))
            }
            store.setMissing("media.albumArt", Status.UNAVAILABLE)
            val length = number(i, "duration")
            val at = number(i, "position")
            time(if (at.isNaN()) 0.0 else at / 1000.0, if (length.isNaN()) 0.0 else length / 1000.0, if (playing) 1.0 else 0.0)
            changed()
        }

        /** Players disagree on whether these are 32 or 64 bits wide. */
        @Suppress("DEPRECATION")
        private fun number(i: Intent, name: String): Double = (i.extras?.get(name) as? Number)?.toDouble() ?: Double.NaN
    }

    // ---------------------------------------------------------------- Android 5 and later

    /** In a class of its own, because older Android cannot even load code that mentions these types. */
    @TargetApi(21)
    private inner class Sessions : Source {
        private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        private val listener = ComponentName(context, MediaAccessService::class.java)
        private var controller: MediaController? = null
        private var listening = false
        private var art: Bitmap? = null

        private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { choose(it.orEmpty()) }

        private val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = write()

            override fun onMetadataChanged(metadata: MediaMetadata?) = write()

            override fun onSessionDestroyed() = refresh()
        }

        override fun start() {
            if (!hasAccess(context)) {
                clear(Status.DENIED)
                return
            }
            try {
                if (!listening) manager.addOnActiveSessionsChangedListener(onSessions, listener, main)
                listening = true
                refresh()
            } catch (_: SecurityException) {
                clear(Status.DENIED)
            }
        }

        override fun stop() {
            if (listening) manager.removeOnActiveSessionsChangedListener(onSessions)
            listening = false
            controller?.unregisterCallback(callback)
            controller = null
        }

        override fun seek(to: Double): Boolean {
            val c = controller ?: return false
            c.transportControls.seekTo((to * 1000).toLong())
            return true
        }

        private fun refresh() {
            try {
                choose(manager.getActiveSessions(listener))
            } catch (_: SecurityException) {
                clear(Status.DENIED)
            }
        }

        /** The one that plays, else the one Android would give the keys to. */
        private fun choose(all: List<MediaController>) {
            val next = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: all.firstOrNull()
            if (next?.sessionToken != controller?.sessionToken) {
                controller?.unregisterCallback(callback)
                controller = next
                next?.registerCallback(callback, main)
            }
            write()
        }

        private fun write() {
            val c = controller
            if (c == null) {
                clear(Status.UNAVAILABLE)
                return
            }
            val state = c.playbackState
            val playing = state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING
            store.setText("media.state", if (playing) "playing" else if (state?.state == PlaybackState.STATE_PAUSED) "paused" else "stopped")
            val m = c.metadata
            text("title", m?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
            text("artist", m?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))
            text("album", m?.getString(MediaMetadata.METADATA_KEY_ALBUM))
            text("app", label(c.packageName))
            val cover = m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (cover == null) {
                store.setMissing("media.albumArt", Status.UNAVAILABLE)
            } else if (store.statusOf("media.albumArt") != Status.OK || !cover.sameAs(art)) {
                store.setImage("media.albumArt", pictures.cover(cover))
            }
            art = cover
            val length = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val since = if (playing && state != null && state.lastPositionUpdateTime > 0) SystemClock.elapsedRealtime() - state.lastPositionUpdateTime else 0L
            val rate = if (playing) (state?.playbackSpeed ?: 1f).toDouble() else 0.0
            time(((state?.position ?: 0L) + since * rate) / 1000.0, length / 1000.0, rate)
            changed()
        }

        private fun label(packageName: String): String? = try {
            context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    companion object {
        private val KEYS = listOf("state", "title", "artist", "album", "app", "albumArt", "progress", "position", "duration")

        /** The prefixes under which well-known players announce tracks the way Android's first player did. */
        private val PLAYERS = listOf(
            "com.android.music", "com.htc.music", "com.miui.player", "com.sec.android.app.music", "com.samsung.sec.android.MusicPlayer",
            "com.sonyericsson.music", "com.spotify.music", "com.maxmpz.audioplayer", "com.jrtstudio.music", "com.real.IMP", "fm.last.android",
            "com.amazon.mp3", "com.rdio.android", "com.andrew.apollo", "com.lge.music", "com.nullsoft.winamp",
        )

        fun hasAccess(context: Context): Boolean {
            val all = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return all.split(':').any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
        }
    }
}
