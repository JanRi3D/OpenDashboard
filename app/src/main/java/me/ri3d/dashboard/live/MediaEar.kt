@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package me.ri3d.dashboard.live

import android.annotation.TargetApi
import android.media.AudioManager
import android.media.MediaMetadataEditor
import android.media.MediaMetadataRetriever
import android.media.RemoteController
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import me.ri3d.dashboard.App
import me.ri3d.dashboard.keep.Log

/**
 * Android only lets an app see what plays when it may see the notifications. Of those it looks at one thing: whether
 * Android Auto runs. What they say it does not read. Up to Android 6 all of this comes on a thread of its own.
 */
@TargetApi(21)
class MediaEar : NotificationListenerService() {
    private val app get() = application as App

    override fun onListenerConnected() {
        look()
        app.live.post { app.sources.music.look() }
    }

    override fun onListenerDisconnected() {
        app.live.post { app.sources.busy(emptySet()) }
        if (Build.VERSION.SDK_INT >= 24) requestRebind(Music.ear(this))
    }

    override fun onNotificationPosted(posted: StatusBarNotification) = change(posted)

    override fun onNotificationRemoved(removed: StatusBarNotification) = change(removed)

    private fun change(one: StatusBarNotification) {
        if (one.isOngoing && one.packageName == app.apps.of(Glyph.AUTO)?.packageName) look()
    }

    private fun look() = try {
        val busy = activeNotifications.orEmpty().filter { it.isOngoing }.map { it.packageName }.toSet()
        app.live.post { app.sources.busy(busy) }
    } catch (e: RuntimeException) {
        // Android has taken the permission back in this very moment.
        Log.write("Music", "Cannot look at the notifications", e)
    }
}

/** The same for Android 4.4, where the songs come to the service itself. */
@TargetApi(19)
class KitKatEar : NotificationListenerService(), RemoteController.OnClientUpdateListener, Music.Way {
    private lateinit var controller: RemoteController
    private lateinit var pieces: Pieces
    private val music get() = (application as App).sources.music
    private val audio get() = getSystemService(AUDIO_SERVICE) as AudioManager

    override fun onCreate() {
        super.onCreate()
        pieces = Pieces(music)
        controller = RemoteController(this, this).apply { setArtworkConfiguration(400, 400) }
        if (audio.registerRemoteController(controller)) music.ear = this else Log.write("Music", "Android does not let the app listen")
    }

    override fun onDestroy() {
        audio.unregisterRemoteController(controller)
        music.ear = null
        super.onDestroy()
    }

    override fun onNotificationPosted(posted: StatusBarNotification) = Unit

    override fun onNotificationRemoved(removed: StatusBarNotification) = Unit

    override fun onClientChange(clears: Boolean) {
        if (clears) pieces.forget()
        pieces.app = try {
            RemoteController::class.java.getMethod("getRemoteControlClientPackageName").invoke(controller) as String?
        } catch (e: Exception) {
            null
        }.orEmpty()
        pieces.show()
    }

    override fun onClientPlaybackStateUpdate(state: Int) = state(state, 0, -1)

    override fun onClientPlaybackStateUpdate(state: Int, since: Long, position: Long, speed: Float) = state(state, since, position)

    private fun state(state: Int, since: Long, position: Long) {
        pieces.playing = state == 3 || state == 8
        pieces.since = since
        pieces.position = position
        pieces.show()
    }

    override fun onClientTransportControlUpdate(flags: Int) {
        pieces.seeks = flags and 256 != 0
        pieces.show()
    }

    override fun onClientMetadataUpdate(data: RemoteController.MetadataEditor) {
        pieces.title = data.getString(MediaMetadataRetriever.METADATA_KEY_TITLE, "").orEmpty()
        pieces.artist = data.getString(MediaMetadataRetriever.METADATA_KEY_ARTIST, "").orEmpty().ifEmpty { data.getString(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, "").orEmpty() }
        pieces.album = data.getString(MediaMetadataRetriever.METADATA_KEY_ALBUM, "").orEmpty()
        pieces.length = data.getLong(MediaMetadataRetriever.METADATA_KEY_DURATION, 0)
        pieces.art = data.getBitmap(MediaMetadataEditor.BITMAP_KEY_ARTWORK, null)
        pieces.show()
    }

    override fun listen() = Unit

    override fun end() = Unit

    override fun key(code: Int): Boolean = Music.events(code).all { controller.sendMediaKeyEvent(it) }

    override fun seek(seconds: Int) {
        controller.seekTo(seconds * 1000L)
    }

    override val players get() = listOf(pieces.app).filter { it.isNotEmpty() }
}
