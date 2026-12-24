package me.ri3d.dashboard.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ForecastTest {
    private val now = 1_798_124_400_000L

    /** An answer of Open-Meteo, shortened: the hours begin with the one that runs. */
    private fun answer(code: Int = 3, day: Int = 1, hours: Int = 12) = """{"current":{"time":${now / 1000},"temperature_2m":8.6,"weather_code":$code,"is_day":$day},
        "hourly":{"time":[${(0 until hours).joinToString { "${now / 1000 + it * 3600}" }}],"temperature_2m":[${(0 until hours).joinToString { if (it == 3) "null" else "${9 - it}" }}]}}"""

    @Test
    fun `reads the weather of now and of the next hours`() {
        val weather = Forecast.weather(answer(), now + 5 * 60_000)
        assertEquals(8.6f, weather.degrees, 0f)
        assertEquals(Weather.Kind.CLOUDY, weather.kind)
        assertFalse(weather.night)
        // The hour that is less than an hour away says nothing new; the third has no value.
        assertEquals(listOf(2, 5, 7, 9), weather.hours.map { ((it.time - now) / 3_600_000).toInt() })
        assertEquals(listOf(7f, 4f, 2f, 0f), weather.hours.map { it.degrees })
    }

    @Test
    fun `makes do with fewer hours`() {
        assertTrue(Forecast.weather(answer(hours = 1), now).hours.isEmpty())
        assertEquals(1, Forecast.weather(answer(hours = 3), now).hours.size)
        assertTrue(Forecast.weather(answer(day = 0), now).night)
    }

    @Test
    fun `an answer without weather is no weather`() {
        for (text in listOf("", "{}", """{"error":true,"reason":"Too many requests"}""", "<html>")) assertThrows(Exception::class.java) { Forecast.weather(text, now) }
    }

    @Test
    fun `knows the numbers of the weather`() {
        val kinds = mapOf(
            Weather.Kind.CLEAR to listOf(0, 1), Weather.Kind.CLOUDY to listOf(2, 3, 42), Weather.Kind.FOG to listOf(45, 48),
            Weather.Kind.RAIN to listOf(51, 57, 61, 67, 80, 82), Weather.Kind.SNOW to listOf(71, 75, 77, 85, 86), Weather.Kind.THUNDER to listOf(95, 96, 99),
        )
        for ((kind, codes) in kinds) for (code in codes) assertEquals("$code", kind, Forecast.kind(code))
    }

    @Test
    fun `finds places and rounds where they are`() {
        val spots = Forecast.spots(
            """{"results":[{"name":"Berlin","latitude":52.52437,"longitude":13.41053,"country":"Deutschland","admin1":"Berlin"},
            {"name":"Berlin","latitude":52.5,"longitude":13.4,"country":"Deutschland","admin1":"Berlin"},
            {"name":"Rio","latitude":-22.9064,"longitude":-43.18223}]}""",
        )
        assertEquals(listOf("Berlin", "Rio"), spots.map { it.name })
        assertEquals(listOf("Berlin, Deutschland", ""), spots.map { it.land })
        assertEquals(listOf("52.52" to "13.41", "-22.91" to "-43.18"), spots.map { it.lat to it.lon })
        assertTrue(Forecast.spots("""{"generationtime_ms":0.5}""").isEmpty())
    }
}
