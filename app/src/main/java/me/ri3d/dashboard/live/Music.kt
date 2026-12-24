package me.ri3d.dashboard.live

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs

/** What plays, whoever plays it, and the buttons for it. Android has changed the way to this three times. */
class Music(private val context: Context, private val prefs: Prefs, private val live: Live, private val apps: Apps) {
    /** One way to hear about songs. */
    interface Way {
        /** Begins, or looks again. */
        fun listen()
        fun end()

        /** Presses a button of the player that is showing; false when there is none to press. */
        fun key(code: Int): Boolean
        fun seek(seconds: Int) = Unit
        /** The packages of all apps that could play now. */
        val players: List<String> get() = emptyList()
    }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val way: Way? = when {
        Build.VERSION.SDK_INT >= 21 -> Sessions(context, this)
        // Android 4.4 only speaks to the service itself, which joins in as soon as it runs.
        Build.VERSION.SDK_INT >= 19 -> null
        else -> Display(context, audio, this)
    }

    /** The service of Android 4.4, while it runs. */
    var ear: Way? = null
        set(value) {
            field = value
            look()
        }

    /** What a player has told everyone, for those who can do no better. */
    private var announced: Song? = null
    private var heard: Song? = null

    val players: List<String> get() = (way ?: ear)?.players.orEmpty()

    /** Android can call the service before the app has begun, or while it only shows the rescue screen. */
    private var runs = false

    fun start() {
        runs = true
        val filter = IntentFilter()
        for (player in SPEAKERS) for (what in listOf("metachanged", "playstatechanged", "metadatachanged", "playbackstatechanged")) filter.addAction("$player.$what")
        Radio.listen(context, filter, ::announce)
    }

    fun look() {
        if (!runs) return
        val way = way ?: ear
        if (prefs.showMusic) way?.listen() else {
            way?.end()
            heard = null
            announced = null
        }
        show()
    }

    /** Only for the main thread. */
    fun hear(song: Song?) {
        heard = song
        show()
    }

    /** Whether an app is the radio of this device, which has stations instead of songs. */
    fun isRadio(packageName: String) = apps.ofPackage(packageName)?.glyph == Glyph.RADIO

    private fun show() {
        val song = if (prefs.showMusic) heard ?: announced else null
        if (song === live.song) return
        live.song = song
        live.changed()
    }

    private fun announce(said: Intent) {
        val title = said.getStringExtra("track")
        val old = announced
        val playing = said.getBooleanExtra("playing", said.getBooleanExtra("isPlaying", old?.playing ?: true))
        announced = if (title.isNullOrBlank()) old?.let { Song(it.title, it.artist, it.album, playing = playing, app = it.app) }
        else Song(title, said.getStringExtra("artist").orEmpty(), said.getStringExtra("album").orEmpty(), playing = playing, app = said.`package`.orEmpty())
        show()
    }

    // ---- The buttons

    fun previous() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    fun next() = press(KeyEvent.KEYCODE_MEDIA_NEXT)

    fun toggle() = press(if (Build.VERSION.SDK_INT < 21) KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE else if (live.song?.playing == true) KeyEvent.KEYCODE_MEDIA_PAUSE else KeyEvent.KEYCODE_MEDIA_PLAY)

    fun seek(seconds: Int) {
        (way ?: ear)?.seek(seconds)
    }

    /** Goes on with what played last, if nothing plays yet. */
    fun resume() {
        if (live.song?.playing != true) press(KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    private fun press(code: Int) {
        if ((way ?: ear)?.key(code) == true) return
        for (event in events(code)) {
            if (Build.VERSION.SDK_INT >= 19) audio.dispatchMediaKeyEvent(event)
            else context.sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event), null)
        }
    }

    companion object {
        /** Players that tell everyone what they play, each with a name of its own in front. */
        private val SPEAKERS = listOf(
            "com.android.music", "com.htc.music", "com.miui.player", "com.sec.android.app.music", "com.sonyericsson.music", "com.amazon.mp3", "com.andrew.apollo", "com.spotify.music",
        )

        fun events(code: Int): List<KeyEvent> {
            val now = SystemClock.uptimeMillis()
            return listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { KeyEvent(now, now, it, code, 0) }
        }

        /** The service that Android 4.4 and later want to be allowed. By name: older ones do not even know what it is made of. */
        fun ear(context: Context) = ComponentName(context.packageName, "me.ri3d.dashboard.live." + if (Build.VERSION.SDK_INT >= 21) "MediaEar" else "KitKatEar")

        fun allowed(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 19) return true
            val all = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            return all.split(':').any { ComponentName.unflattenFromString(it) == ear(context) }
        }

        fun ask(home: HomeActivity) = home.start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
    }
}

/** Puts a song together out of what the Androids before 5 tell piece by piece. */
class Pieces(private val music: Music) {
    var title = ""
    var artist = ""
    var album = ""
    var art: Bitmap? = null
    var length = 0L
    var playing = false
    /** Milliseconds; below 0 the player does not tell. */
    var position = -1L
    var since = 0L
    var app = ""
    var seeks = false

    fun forget() {
        title = ""
        artist = ""
        album = ""
        art = null
        length = 0
        position = -1
    }

    fun show() {
        // Without a place in the song, its length would only draw a line that stands still.
        val known = position >= 0 && length > 0
        music.hear(
            if (title.isBlank()) null
            else Song(
                title, artist, album, art, playing, if (known) (position / 1000).toInt() else 0, if (known) (length / 1000).toInt() else 0, music.isRadio(app), app,
                seeks = seeks && known, since = if (playing) since else 0,
            ),
        )
    }
}

/**
 * Before Android 4.4, only the lock screen could see what plays. The app stands in its place. What it needs for that is
 * hidden, but only the way in; the rest are plain messages from one process to the other.
 */
@SuppressLint("PrivateApi")
private class Display(private val context: Context, private val audio: AudioManager, music: Music) : Binder(), Music.Way {
    private val main = Handler(Looper.getMainLooper())
    private val pieces = Pieces(music)
    private var generation = 0
    private var button: PendingIntent? = null
    private var works = true

    init {
        attachInterface(null, NAME)
    }

    override fun listen() {
        if (!works) return
        try {
            val type = Class.forName(NAME)
            val self = Class.forName("$NAME\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, this)
            // Again and again: only one can stand here, and the lock screen steps in when it shows.
            AudioManager::class.java.getMethod("registerRemoteControlDisplay", type).invoke(audio, self)
            AudioManager::class.java.getMethod("remoteControlDisplayUsesBitmapSize", type, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(audio, self, 400, 400)
        } catch (e: Exception) {
            works = false
            Log.write("Music", "The lock screen's place is not free", e)
        }
    }

    override fun end() {
        try {
            val self = Class.forName("$NAME\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, this)
            AudioManager::class.java.getMethod("unregisterRemoteControlDisplay", Class.forName(NAME)).invoke(audio, self)
        } catch (e: Exception) {
            Log.write("Music", "Could not leave the lock screen's place", e)
        }
    }

    override fun key(code: Int): Boolean {
        val button = button ?: return false
        return try {
            for (event in Music.events(code)) button.send(context, 0, Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, event))
            true
        } catch (e: Exception) {
            Log.write("Music", "The player does not listen", e)
            false
        }
    }

    override val players get() = listOf(pieces.app).filter { it.isNotEmpty() }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code !in 1..6) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(NAME)
        val from = data.readInt()
        when (code) {
            1 -> {
                val button = if (data.readInt() != 0) PendingIntent.CREATOR.createFromParcel(data) else null
                val clears = data.readInt() != 0
                main.post {
                    generation = from
                    this.button = button
                    pieces.app = button?.let { @Suppress("DEPRECATION") it.targetPackage }.orEmpty()
                    if (clears) pieces.forget()
                    pieces.show()
                }
            }
            2 -> {
                val state = data.readInt()
                val since = data.readLong()
                // Since Android 4.3 it also tells the place in the song.
                val position = if (data.dataAvail() >= 8) data.readLong() else -1
                own(from) {
                    playing = state == PLAYS || state == LOADS
                    this.since = since
                    this.position = position
                }
            }
            4, 5, 6 -> {
                val values = if (code != 5 && data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                val art = if (code != 4 && data.readInt() != 0) Bitmap.CREATOR.createFromParcel(data) else null
                own(from) {
                    if (values != null) {
                        title = values.getString(named(MediaMetadataRetriever.METADATA_KEY_TITLE)).orEmpty()
                        artist = (values.getString(named(MediaMetadataRetriever.METADATA_KEY_ARTIST)) ?: values.getString(named(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))).orEmpty()
                        album = values.getString(named(MediaMetadataRetriever.METADATA_KEY_ALBUM)).orEmpty()
                        length = values.getLong(named(MediaMetadataRetriever.METADATA_KEY_DURATION))
                    }
                    if (code != 4) this.art = art
                }
            }
        }
        return true
    }

    /** The numbers of the values are their names here. */
    private fun named(id: Int) = id.toString()

    /** What an earlier player still sends is of no use. */
    private fun own(from: Int, change: Pieces.() -> Unit) {
        main.post {
            if (from != generation) return@post
            pieces.change()
            pieces.show()
        }
    }

    private companion object {
        const val NAME = "android.media.IRemoteControlDisplay"
        const val PLAYS = 3
        const val LOADS = 8
    }
}
