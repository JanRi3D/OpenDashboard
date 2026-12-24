package me.ri3d.dashboard.keep

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val theme = Theme("", "Sunset").asText()
    private val text = JSONObject("""{"odbackup":1,"at":1798124400000,"profiles":[{"values":{"hours24":false},"pictures":{}},{"values":{"name":"Winter"}}],"weather":{"weather.place":"Berlin"}}""")
        .put("themes", listOf(theme, "{}")).toString()

    @Test
    fun `shows what is in it`() {
        val backup = Backup.read(text)
        assertEquals(1798124400000, backup.at)
        assertEquals(listOf("", "Winter"), backup.names)
        // The second one is broken. It does not keep the rest from being used.
        assertEquals(listOf("Sunset"), backup.themeNames())
        assertEquals("Berlin", backup.weather.getString("weather.place"))
    }

    @Test
    fun `refuses everything else`() {
        for (other in listOf("", "Hello", "{}", theme, """{"odbackup":2}""", """{"odbackup":1,"at":1,"profiles":[],"themes":[]}""", """{"odbackup":1,"at":1,"profiles":[{}],"themes":[]}""")) {
            assertThrows(Exception::class.java) { Backup.read(other) }
        }
    }
}
