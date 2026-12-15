package org.opendashboard.engine.pack

import org.opendashboard.engine.minimalBlack
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.scene.ThemeValidator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class PersonalPartTest {
    private fun read(json: String): Pair<List<String>, List<String>> {
        val d = Diagnostics()
        val apps = PersonalPart.apps(minimalBlack().also { it.putText(PersonalPart.APPS, json) }, d)
        assertEquals(false, d.hasErrors)
        return apps.map { "${it.place}=${it.packageName} (${it.label})" } to d.items.map { it.code }
    }

    @Test
    fun readsTheChosenApps() {
        assertEquals(
            listOf("home.1=org.maps.app (Maps)", "dock.2=com.music_2 (com.music_2)") to emptyList(),
            read("""{"places":{"home.1":{"package":"org.maps.app","label":"Maps"},"dock.2":{"package":"com.music_2"}}}"""),
        )
        assertEquals(emptyList<String>() to emptyList(), read("""{"places":{}}"""))
    }

    @Test
    fun leavesOutWhatCannotBeMeant() {
        assertEquals(
            listOf("a=org.x (org.x)") to List(6) { "personal.invalid" },
            read("""{"places":{"../a":{"package":"org.x"},"b":{"package":"org.x/evil"},"c":{"package":""},"d":"org.x","e":{},"f":{"package":"org..x"},"a":{"package":"org.x"}}}"""),
        )
        for (broken in listOf("", "{", "[]", "{}", """{"places":[]}""")) assertEquals(emptyList<String>() to listOf("personal.invalid"), read(broken), broken)
    }

    @Test
    fun isLeftOutWhenAThemeIsPassedOn() {
        val plain = ThemePackage.write(minimalBlack())
        assertSame(plain, PersonalPart.without(plain))
        val mine = ThemePackage.write(minimalBlack().also { it.putText(PersonalPart.APPS, """{"places":{}}""") })
        assertContentEquals(plain, PersonalPart.without(mine))
        // It is an ordinary file of the package: covered by the hashes, and no reason to refuse the theme.
        val d = Diagnostics()
        assertNotNull(ThemeValidator.load(assertNotNull(ThemePackage.open(mine, d)), d))
        assertEquals(emptyList(), d.items.map { it.toString() })
    }
}
