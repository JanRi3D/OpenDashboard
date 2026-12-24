package me.ri3d.dashboard.live

import android.annotation.TargetApi
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import me.ri3d.dashboard.keep.Log
import java.util.concurrent.Executors

/** Since Android 5 every player opens a session, and an app that may see the notifications may see these too. */
@TargetApi(21)
class Sessions(private val context: Context, private val music: Music) : Music.Way {
    private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val changes = MediaSessionManager.OnActiveSessionsChangedListener { take(it.orEmpty()) }
    private var listens = false
    private var all: List<One> = emptyList()
    private var shown: One? = null

    /** A player, with what it has said last. Asking for it each time would send the picture around every second. */
    private inner class One(val controller: MediaController) : MediaController.Callback() {
        var data: MediaMetadata? = controller.metadata
        var state: PlaybackState? = controller.playbackState
        var queue: List<MediaSession.QueueItem> = controller.queue.orEmpty()
        var art: Bitmap? = null
        private var from: Uri? = null

        val title get() = text(MediaMetadata.METADATA_KEY_TITLE).ifEmpty { text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }
        val plays get() = state?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }

        init {
            picture()
        }

        fun text(key: String) = data?.getText(key)?.toString().orEmpty()

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            this.state = state
            choose()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            data = metadata
            picture()
            choose()
        }

        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
            this.queue = queue.orEmpty()
            choose()
        }

        override fun onSessionDestroyed() = listen()

        private fun picture() {
            val data = data
            art = PICTURES.firstNotNullOfOrNull { data?.getBitmap(it) }
            val uri = if (art != null) null else ADDRESSES.firstNotNullOfOrNull { data?.getString(it) }?.let(Uri::parse)
            from = uri
            // A picture in the net stays there: the app asks nobody but the weather.
            if (uri?.scheme !in listOf(ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE, ContentResolver.SCHEME_ANDROID_RESOURCE)) return
            worker.execute {
                val found = try {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri!!)?.use { BitmapFactory.decodeStream(it, null, options) }
                    options.inSampleSize = maxOf(1, minOf(options.outWidth, options.outHeight) / 400)
                    options.inJustDecodeBounds = false
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                } catch (e: Exception) {
                    Log.write("Music", "No picture at the player's address", e)
                    null
                }
                main.post {
                    if (from != uri || found == null) return@post
                    art = found
                    choose()
                }
            }
        }
    }

    override fun listen() {
        val ear = Music.ear(context)
        try {
            if (!listens) manager.addOnActiveSessionsChangedListener(changes, ear)
            listens = true
            take(manager.getActiveSessions(ear))
        } catch (e: SecurityException) {
            // Not allowed yet. It is asked for in the settings.
            listens = false
            take(emptyList())
        }
    }

    override fun end() {
        manager.removeOnActiveSessionsChangedListener(changes)
        listens = false
        take(emptyList())
    }

    private fun take(controllers: List<MediaController>) {
        val old = all
        all = controllers.filter { it.packageName != context.packageName }.map { new -> old.find { it.controller.sessionToken == new.sessionToken } ?: One(new).also { new.registerCallback(it, main) } }
        for (one in old) if (one !in all) one.controller.unregisterCallback(one)
        choose()
    }

    /** The one that plays; if none does, the one that did. */
    private fun choose() {
        val ready = all.filter { it.title.isNotBlank() }
        val now = ready.firstOrNull { it.plays } ?: ready.find { it === shown } ?: ready.firstOrNull()
        shown = now
        music.hear(now?.let(::song))
    }

    private fun song(one: One): Song {
        val state = one.state
        val can = state?.actions ?: 0
        val length = one.data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val position = state?.position ?: -1
        val known = length > 0 && position >= 0
        val app = one.controller.packageName
        return Song(
            one.title.trim(),
            one.text(MediaMetadata.METADATA_KEY_ARTIST).ifEmpty { one.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) }.ifEmpty { one.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) }.trim(),
            one.text(MediaMetadata.METADATA_KEY_ALBUM).trim(),
            one.art, one.plays, if (known) (position / 1000).toInt() else 0, if (known) (length / 1000).toInt() else 0, music.isRadio(app), app,
            one.queue.map { Song.Track(it.description.title?.toString().orEmpty(), it.description.subtitle?.toString().orEmpty(), it.queueId) },
            one.queue.indexOfFirst { it.queueId == state?.activeQueueItemId },
            can and (PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L,
            can and PlaybackState.ACTION_SEEK_TO != 0L,
            if (one.plays) state?.lastPositionUpdateTime ?: 0 else 0,
        )
    }

    override fun key(code: Int): Boolean {
        val controls = shown?.controller?.transportControls ?: return false
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> controls.play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> controls.pause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> controls.skipToNext()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> controls.skipToPrevious()
            else -> return false
        }
        return true
    }

    override fun seek(seconds: Int) {
        shown?.controller?.transportControls?.seekTo(seconds * 1000L)
    }

    override val players get() = all.map { it.controller.packageName }.distinct()

    private companion object {
        val PICTURES = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val ADDRESSES = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
    }
}
