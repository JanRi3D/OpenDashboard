package me.ri3d.opendashboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private fun answer(temperature: String, code: Int) =
        """{"current":{"time":"2026-12-16T17:15","temperature_2m":$temperature,"weather_code":$code,"is_day":0},"daily":{"time":["2026-12-16"],"temperature_2m_max":[10.4],"temperature_2m_min":[7.3]}}"""

    @Test
    fun readsTheAnswerOfTheService() {
        val w = Weather.parse(answer("9.3", 2), 5L)
        assertEquals(9.3, w.temperature, 0.0)
        assertEquals(10.4, w.high, 0.0)
        assertEquals("cloudy", w.kind)
        assertEquals("Teils bewölkt", w.words(true))
        assertEquals("Clear", Weather.parse(answer("1", 0), 5L).words(false))
    }

    @Test
    fun everyCodeHasWordsAndAPicture() {
        val pictures = setOf("clear", "cloudy", "fog", "rain", "snow", "thunder")
        for (code in 0..120) {
            val w = Weather.parse(answer("0", code), 0L)
            assertTrue(w.kind in pictures)
            assertTrue(w.words(true).isNotEmpty() && w.words(false).isNotEmpty())
        }
        assertEquals("snow", Weather.parse(answer("0", 86), 0L).kind)
        assertEquals("rain", Weather.parse(answer("0", 82), 0L).kind)
    }

    @Test
    fun nonsenseIsRefused() {
        for (bad in listOf("", "{}", "<html>", answer("null", 1), answer("9999", 1), """{"error":true,"reason":"x"}""")) {
            assertTrue(bad, try { Weather.parse(bad, 0L); false } catch (_: Exception) { true })
        }
    }

    @Test
    fun readsPlaces() {
        val list = Weather.parseSpots("""{"results":[{"name":"Hamburg","latitude":53.55,"longitude":9.99,"admin1":"Hamburg","country":"Deutschland"},{"name":"X","latitude":1,"longitude":2}]}""")
        assertEquals(listOf("Hamburg, Deutschland", "X"), list.map { it.name })
        assertTrue(Weather.parseSpots("""{"generationtime_ms":0.2}""").isEmpty())
    }
}
