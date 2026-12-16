package me.ri3d.opendashboard.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.opendashboard.engine.data.SampleData
import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.Scene
import org.opendashboard.engine.scene.SceneNode
import org.opendashboard.engine.scene.ThemeValidator
import org.opendashboard.engine.scene.UiState
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.TokenTable
import java.io.File

/** The theme the launcher starts with and the examples, on many screens, with and without a car. */
@RunWith(Parameterized::class)
class ExampleThemesTest(name: String) {
    private val theme: Theme
    private val data = DataStore()

    init {
        val folder = File("../themes/$name")
        val files = ThemeFiles()
        for (f in folder.walk().filter { it.isFile }) {
            val path = f.relativeTo(folder).invariantSeparatorsPath
            if (f.extension == "json" || f.extension == "svg") files.putText(path, f.readText()) else files.putBytes(path, f.readBytes())
        }
        val found = Diagnostics()
        theme = ThemeValidator.load(files, found) ?: error(found.items.joinToString("\n"))
        assertEquals(emptyList<String>(), found.items.map { it.toString() })
    }

    private fun scene(page: String, width: Double, height: Double): Scene {
        val found = Diagnostics()
        val state = UiState(theme)
        val scene = Scene.build(theme, page, theme.matchScreen(width, height)!!, data, state, TokenTable(theme).also { it.select(null, true, emptyMap()) }, Formats(), found)
        assertEquals("$page on $width x $height", emptyList<String>(), found.items.map { it.toString() })
        scene!!.update()
        return scene
    }

    private fun collect(n: SceneNode, into: MutableList<String>) {
        if (!n.isShown) return
        if (n.text.isNotEmpty()) into.add(n.text)
        for (i in 0 until n.childCount) collect(n.child(i), into)
    }

    @Test
    fun everyPageWorksOnEveryScreenWithAndWithoutACar() {
        for (car in SampleData.scenarios.map { it.id } + null) {
            SampleData.write(data, car, 3.0)
            for ((w, h) in SCREENS) for (page in theme.pages.map { it.id }) scene(page, w, h)
        }
    }

    @Test
    fun withoutACarNothingOfItIsOnTheHomeScreen() {
        SampleData.write(data, null, 0.0)
        for ((w, h) in SCREENS) {
            val s = scene("home", w, h)
            val shown = ArrayList<String>().also { collect(s.root, it) }
            for (word in listOf("Speed", "Range", "Fuel", "km/h")) assertTrue("$word on $w x $h: $shown", word !in shown)
            // A swipe leads to the music and no further.
            assertEquals("media", s.neighbour(1))
            assertEquals(null, scene("media", w, h).neighbour(1))
        }
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun themes(): List<String> = File("../themes").listFiles { f: File -> f.isDirectory }!!.map { it.name }.sorted()

        private val SCREENS = listOf(1920.0 to 720.0, 1280.0 to 480.0, 1024.0 to 600.0, 1280.0 to 800.0, 800.0 to 480.0, 720.0 to 1280.0, 1080.0 to 2400.0, 1000.0 to 1000.0)
    }
}
