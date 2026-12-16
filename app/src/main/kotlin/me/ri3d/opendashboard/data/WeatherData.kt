package me.ri3d.opendashboard.data

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import me.ri3d.opendashboard.R
import me.ri3d.opendashboard.platform.deleteSafely
import me.ri3d.opendashboard.platform.readSafely
import me.ri3d.opendashboard.platform.readUpTo
import me.ri3d.opendashboard.platform.writeSafely
import org.json.JSONObject
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.expr.Status
import org.opendashboard.engine.scene.DataStore
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import kotlin.math.roundToInt

/** What the service said about one place at one time. */
class Weather(val at: Long, val temperature: Double, val code: Int, val day: Boolean, val high: Double, val low: Double) {
    /** One of `clear`, `cloudy`, `fog`, `rain`, `snow`, `thunder`: enough to choose a picture. */
    val kind: String get() = when (code) {
        0, 1 -> "clear"
        2, 3 -> "cloudy"
        45, 48 -> "fog"
        in 71..77, 85, 86 -> "snow"
        in 95..99 -> "thunder"
        in 51..82 -> "rain"
        else -> "cloudy"
    }

    fun words(german: Boolean): String = when (code) {
        0 -> if (day) "Sunny|Sonnig" else "Clear|Klar"
        1 -> "Mostly clear|Überwiegend klar"
        2 -> "Partly cloudy|Teils bewölkt"
        3 -> "Overcast|Bedeckt"
        45, 48 -> "Fog|Nebel"
        51, 53, 55 -> "Drizzle|Nieselregen"
        56, 57, 66, 67 -> "Freezing rain|Gefrierender Regen"
        61 -> "Light rain|Leichter Regen"
        63 -> "Rain|Regen"
        65 -> "Heavy rain|Starker Regen"
        71, 77 -> "Light snow|Leichter Schneefall"
        73 -> "Snow|Schneefall"
        75 -> "Heavy snow|Starker Schneefall"
        80, 81 -> "Showers|Regenschauer"
        82 -> "Heavy showers|Starke Schauer"
        85, 86 -> "Snow showers|Schneeschauer"
        95 -> "Thunderstorm|Gewitter"
        in 96..99 -> "Thunderstorm with hail|Gewitter mit Hagel"
        else -> "Changeable|Wechselhaft"
    }.split('|')[if (german) 1 else 0]

    companion object {
        /** Throws if the answer is not what the service promises. */
        fun parse(text: String, at: Long): Weather {
            val o = outsideJson { JSONObject(text) }
            val now = o.getJSONObject("current")
            val day = o.getJSONObject("daily")
            return Weather(
                at, number(now.getDouble("temperature_2m")), now.getInt("weather_code"), now.getInt("is_day") == 1,
                number(day.getJSONArray("temperature_2m_max").getDouble(0)), number(day.getJSONArray("temperature_2m_min").getDouble(0)),
            )
        }

        private fun number(v: Double): Double = if (v in -120.0..80.0) v else throw IOException("No temperature: $v")

        fun parseSpots(text: String): List<Profile.Spot> {
            val list = outsideJson { JSONObject(text) }.optJSONArray("results") ?: return emptyList()
            return List(list.length()) { i ->
                val o = list.getJSONObject(i)
                val region = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotEmpty() && it != o.optString("name") }
                Profile.Spot((listOf(o.getString("name")) + region).joinToString(), o.getDouble("latitude"), o.getDouble("longitude"))
            }
        }
    }
}

/**
 * The weather from Open-Meteo (ADR 0024). Off until the user chooses a place. The service learns that place, rounded
 * to about a kilometre, and the address the device has in the network; nothing else.
 */
class WeatherData(private val context: Context, private val store: DataStore, private val language: () -> String, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "weather").apply { priority = Thread.MIN_PRIORITY } }
    private val cache = File(context.cacheDir, "weather.json")

    private var spot: Profile.Spot? = null
    private var last: Weather? = null
    private var running = false
    private var failures = 0

    private val next = Runnable { fetch() }

    fun start() {
        running = true
        schedule()
    }

    fun stop() {
        running = false
        main.removeCallbacks(next)
    }

    /** The place of the profile, or null for no weather. */
    fun use(place: Profile.Spot?) {
        val same = place?.latitude == spot?.latitude && place?.longitude == spot?.longitude
        spot = place
        if (!same) {
            last = null
            failures = 0
            if (place == null) {
                // No weather means that nothing of the place stays behind either.
                worker.execute { cache.deleteSafely() }
            } else {
                worker.execute {
                    val kept = cache.readSafely { JSONObject(String(it, Charsets.UTF_8)).takeIf { o -> o.optString("for") == query(place) } }
                        ?.let { o -> try { Weather.parse(o.getString("answer"), o.getLong("at")) } catch (_: Exception) { null } }
                    main.post {
                        if (spot === place && last == null && kept != null) last = kept
                        publish()
                        schedule()
                    }
                }
            }
        }
        publish()
    }

    /** Writes what is known. Old weather is marked as such, and very old weather is none. */
    fun publish() {
        if (silent) return
        val place = spot
        val w = last
        val age = if (w == null) 0L else System.currentTimeMillis() - w.at
        if (place == null || w == null || age > GONE || age < -GONE) {
            for (k in KEYS) store.setMissing(k, if (place == null) Status.UNSUPPORTED else if (failures > 0) Status.ERROR else Status.LOADING)
        } else {
            val status = if (age > OLD) Status.STALE else Status.OK
            store.setNumber("weather.temperature", w.temperature, Quantity.TEMPERATURE, status)
            store.setNumber("weather.high", w.high, Quantity.TEMPERATURE, status)
            store.setNumber("weather.low", w.low, Quantity.TEMPERATURE, status)
            store.setText("weather.condition", w.words(language() == "de"), status)
            store.setText("weather.kind", w.kind, status)
            store.setBoolean("weather.day", w.day, status)
            store.setText("weather.place", place.name.substringBefore(','), status)
            store.setText("weather.source", if (language() == "de") "Wetterdaten: Open-Meteo.com" else "Weather data by Open-Meteo.com", status)
        }
        changed()
    }

    /** Nothing is written while invented data is shown. */
    var silent = false

    private fun schedule() {
        main.removeCallbacks(next)
        if (!running || spot == null) return
        val since = last?.let { System.currentTimeMillis() - it.at } ?: Long.MAX_VALUE
        // After a failure soon again, then ever less often: in a car the network comes and goes.
        val wait = if (failures > 0) minOf(EVERY, 30_000L shl minOf(failures - 1, 6)) else if (since in 0 until EVERY) EVERY - since else 0
        main.postDelayed(next, wait)
    }

    private fun fetch() {
        val place = spot ?: return
        worker.execute {
            val now = System.currentTimeMillis()
            val found = try {
                val text = get("api.open-meteo.com/v1/forecast?" + query(place))
                Weather.parse(text, now).also { cache.writeSafely(JSONObject().put("for", query(place)).put("at", now).put("answer", text).toString().toByteArray()) }
            } catch (e: Exception) {
                Log.w("OpenDashboard", "No weather: $e")
                null
            }
            main.post {
                if (spot !== place) return@post
                if (found != null) last = found
                failures = if (found != null) 0 else failures + 1
                publish()
                schedule()
            }
        }
    }

    /** Looks for places with this name. [then] gets null if there was no answer. */
    fun search(name: String, then: (List<Profile.Spot>?) -> Unit) {
        val language = language()
        worker.execute {
            val found = try {
                Weather.parseSpots(get("geocoding-api.open-meteo.com/v1/search?count=12&format=json&language=$language&name=" + URLEncoder.encode(name, "UTF-8")))
            } catch (e: Exception) {
                Log.w("OpenDashboard", "No places: $e")
                null
            }
            main.post { then(found) }
        }
    }

    private fun query(p: Profile.Spot) = String.format(
        Locale.ROOT, "latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1",
        p.latitude, p.longitude,
    )

    private fun get(address: String): String {
        val connection = URL((if (isPrivate) "https://" else "http://") + address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            // Left alone, Android would send the model of the device.
            connection.setRequestProperty("User-Agent", "android-launcher")
            if (connection is HttpsURLConnection && Build.VERSION.SDK_INT < 25) connection.sslSocketFactory = ownRoots
            if (connection.responseCode != 200) throw IOException("Answer ${connection.responseCode}")
            return String(connection.inputStream.use { it.readUpTo(256 * 1024) } ?: throw IOException("Too long"), Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    /** Android before 7.1 does not know the authority that signs for the service, so the app brings it along. */
    private val ownRoots: SSLSocketFactory by lazy {
        val keys = KeyStore.getInstance(KeyStore.getDefaultType())
        keys.load(null, null)
        val reader = CertificateFactory.getInstance("X.509")
        for (id in intArrayOf(R.raw.isrg_root_x1, R.raw.isrg_root_x2)) keys.setCertificateEntry("root$id", context.resources.openRawResource(id).use { reader.generateCertificate(it) })
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }.socketFactory
    }

    companion object {
        private val KEYS = listOf("temperature", "high", "low", "condition", "kind", "day", "place", "source").map { "weather.$it" }
        private const val MINUTE = 60_000L
        private const val EVERY = 30 * MINUTE
        private const val OLD = 2 * 60 * MINUTE
        private const val GONE = 12 * 60 * MINUTE

        /**
         * Whether the connection is encrypted. The service wants ciphers that came with Android 5. Older devices can
         * reach it only in the open, and the user is told so before choosing a place.
         */
        val isPrivate: Boolean get() = Build.VERSION.SDK_INT >= 21
    }
}
