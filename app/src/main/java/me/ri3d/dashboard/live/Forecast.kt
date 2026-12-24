package me.ri3d.dashboard.live

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** The weather of Open-Meteo.com. It is told the place, to about a kilometre, and nothing else. */
class Forecast(private val context: Context, private val prefs: Prefs, private val live: Live) {
    class Spot(val name: String, val land: String, val lat: String, val lon: String)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var next = 0L
    private var failed = 0
    private var place = ""

    /** Asks when it is time to. Called again and again, it costs nothing in between. */
    fun look() {
        val now = live.clock()
        if (live.weather?.let { now - it.at !in 0..OLD } == true) live.weather = null
        val here = "${prefs.weatherLat}&longitude=${prefs.weatherLon}"
        if (prefs.weatherLat.isEmpty() || !prefs.weatherShown) return
        if (here != place) next = 0
        if (now < next && next - now <= OFTEN) return
        place = here
        next = now + OFTEN
        worker.execute {
            val weather = try {
                weather(get("api", "forecast?latitude=$here$WANTED"), live.clock())
            } catch (e: Exception) {
                Log.write("Weather", "No answer", e)
                null
            }
            main.post {
                if (here != place) return@post
                if (weather == null) {
                    // Soon at first: the radio may still be looking for its network.
                    next = live.clock() + minOf(OFTEN, 30_000L shl minOf(failed++, 6))
                } else {
                    failed = 0
                    live.weather = weather
                    live.changed()
                }
            }
        }
    }

    /** A network has appeared. */
    fun connected() {
        if (failed > 0) next = 0
        failed = 0
        look()
    }

    // ---- Places

    private var waiting: Runnable? = null

    /** Looks for a place while the user types. [then] gets null when there is no connection. */
    fun find(text: String, language: String, then: (asked: String, found: List<Spot>?) -> Unit) {
        waiting?.let { main.removeCallbacks(it) }
        val name = text.trim()
        if (name.length < 2) return
        val ask = Runnable {
            worker.execute {
                val found = try {
                    spots(get("geocoding-api", "search?name=${URLEncoder.encode(name, "UTF-8")}&count=8&language=$language&format=json"))
                } catch (e: Exception) {
                    Log.write("Weather", "Could not look for a place", e)
                    null
                }
                main.post { then(text, found) }
            }
        }
        waiting = ask
        main.postDelayed(ask, 400)
    }

    // ---- The network

    private fun get(service: String, what: String): String {
        // Android 4 knows neither the encryption nor the certificates of today.
        val scheme = if (Build.VERSION.SDK_INT < 21) "http" else "https"
        val connection = URL("$scheme://$service.open-meteo.com/v1/$what").openConnection() as HttpURLConnection
        if (connection is HttpsURLConnection && Build.VERSION.SDK_INT < 26) sockets?.let { connection.sslSocketFactory = it }
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        // Otherwise Android names the model of the device here.
        connection.setRequestProperty("User-Agent", "OpenDashboard")
        try {
            if (connection.responseCode != 200) throw java.io.IOException("Answer ${connection.responseCode}")
            return connection.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    /** Up to Android 7.1 the root certificate of Let's Encrypt is missing, so the app brings it along. */
    private val sockets: SSLSocketFactory? by lazy {
        try {
            val root = context.resources.openRawResource(R.raw.isrg_root_x1).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            val own = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("isrg", root)
            }
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(Both(manager(null), manager(own))), null) }.socketFactory
        } catch (e: Exception) {
            Log.write("Weather", "The own certificate cannot be used", e)
            null
        }
    }

    private fun manager(store: KeyStore?): X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(store) }.trustManagers.filterIsInstance<X509TrustManager>().first()

    /** Trusts what Android trusts, and what [other] trusts. */
    @SuppressLint("CustomX509TrustManager")
    private class Both(private val android: X509TrustManager, private val other: X509TrustManager) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, type: String?) = throw CertificateException("Nobody asks us")

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, type: String?) = try {
            android.checkServerTrusted(chain, type)
        } catch (e: CertificateException) {
            other.checkServerTrusted(chain, type)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = android.acceptedIssuers + other.acceptedIssuers
    }

    companion object {
        private const val OFTEN = 30 * 60_000L
        private const val OLD = 3 * 60 * 60_000L
        private const val WANTED = "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m&forecast_hours=12&timeformat=unixtime&timezone=auto"

        /** Reads the answer. The hours begin with the next one that is at least an hour away, then every second one. */
        fun weather(text: String, now: Long): Weather {
            val json = JSONObject(text)
            val current = json.getJSONObject("current")
            val hourly = json.getJSONObject("hourly")
            val times = hourly.getJSONArray("time")
            val degrees = hourly.getJSONArray("temperature_2m")
            val hours = (0 until minOf(times.length(), degrees.length())).filter { !degrees.isNull(it) }
                .map { Weather.Hour(times.getLong(it) * 1000, degrees.getDouble(it).toFloat()) }
                .filter { it.time >= now + 60 * 60_000L }.filterIndexed { i, _ -> i % 2 == 0 }.take(4)
            return Weather(current.getDouble("temperature_2m").toFloat(), kind(current.getInt("weather_code")), current.optInt("is_day", 1) == 0, hours, now)
        }

        /** The numbers of the World Meteorological Organization. */
        fun kind(code: Int): Weather.Kind = when (code) {
            0, 1 -> Weather.Kind.CLEAR
            2, 3 -> Weather.Kind.CLOUDY
            45, 48 -> Weather.Kind.FOG
            in 71..77, 85, 86 -> Weather.Kind.SNOW
            in 95..99 -> Weather.Kind.THUNDER
            in 51..82 -> Weather.Kind.RAIN
            else -> Weather.Kind.CLOUDY
        }

        fun spots(text: String): List<Spot> {
            val list = JSONObject(text).optJSONArray("results") ?: return emptyList()
            return (0 until list.length()).map { i ->
                val one = list.getJSONObject(i)
                // Two digits are about a kilometre. More is nobody's business.
                fun round(key: String) = "%.2f".format(Locale.US, one.getDouble(key))
                Spot(one.getString("name"), listOf(one.optString("admin1"), one.optString("country")).filter { it.isNotEmpty() }.joinToString(", "), round("latitude"), round("longitude"))
            }.distinctBy { it.name to it.land }
        }
    }
}
