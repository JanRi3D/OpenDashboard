package me.ri3d.dashboard.live

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** What is playing. [list] is the number of stations or tracks the player offers, [index] the one playing. */
class Song(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val art: Bitmap? = null,
    val playing: Boolean = false,
    /** Seconds; a [length] of 0 is unknown, as with a station. */
    private val position: Int = 0,
    val length: Int = 0,
    val radio: Boolean = false,
    /** The app it comes from. */
    val app: String = "",
    val list: List<Track> = emptyList(),
    val index: Int = -1,
    /** What the player can do. */
    val skips: Boolean = true,
    val seeks: Boolean = false,
    /** When [position] was true, on the clock that runs since the start; 0 if it does not move. */
    private val since: Long = 0,
) {
    /** The second that is playing now. */
    val now: Int
        get() = if (!playing || since == 0L) position
        else (position + ((SystemClock.elapsedRealtime() - since) / 1000).toInt()).let { if (length > 0) minOf(it, length) else it }

    class Track(val title: String, val artist: String = "", val id: Long = 0)

    fun sameAs(other: Song?) = other != null && title == other.title && artist == other.artist && album == other.album
}

/** The next turn, as the navigation shows it. */
class Route(
    val icon: String,
    val distance: String,
    val unit: String,
    val road: String,
    val action: String,
)

class Weather(val degrees: Float, val kind: Kind, val night: Boolean, val hours: List<Hour>, val at: Long) {
    enum class Kind { CLEAR, CLOUDY, FOG, RAIN, SNOW, THUNDER }
    class Hour(val time: Long, val degrees: Float)
}

/** The trip that runs, or the last one. */
class Trip(val seconds: Long, val km: Float, val runs: Boolean) {
    val average: Float get() = if (seconds < 1) 0f else km * 3600 / seconds
}

/** What is known at this moment. The sources write here, the pages read. Only for the main thread. */
class Live(val car: Car = Car()) {
    var song: Song? = null
    var route: Route? = null
    var weather: Weather? = null
    var trip: Trip? = null
    /** The name of the connected phone. */
    var phone: String? = null
    /** Android Auto is running, the main button leads back to it. */
    var autoRuns = false
    /** The warning that the driver has seen. It comes back when it was gone in between. */
    var seen: Signal? = null

    /** The time of day. The tests stop it. */
    var clock: () -> Long = { System.currentTimeMillis() }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<() -> Unit>()
    private var waiting = false

    val warning: Signal? get() = car.warning?.takeIf { it != seen }

    fun listen(listener: () -> Unit) {
        listeners += listener
    }

    fun forget(listener: () -> Unit) {
        listeners -= listener
    }

    /** Something changed. The pages hear of it at most ten times a second, however busy the sources are. */
    fun changed() {
        if (waiting) return
        waiting = true
        main.postDelayed({
            waiting = false
            if (car.warning != seen) seen = seen?.takeIf { car.on(it) }
            for (listener in listeners.toList()) listener()
        }, 100)
    }

    /** For the sources, which work on threads of their own. */
    fun post(change: Live.() -> Unit) {
        main.post {
            change()
            changed()
        }
    }
}
