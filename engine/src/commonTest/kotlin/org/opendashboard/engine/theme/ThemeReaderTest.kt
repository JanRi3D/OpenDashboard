package org.opendashboard.engine.theme

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.minimalBlack
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.scene.DataStore
import org.opendashboard.engine.scene.ReferenceFrames
import org.opendashboard.engine.scene.Scene
import org.opendashboard.engine.scene.ThemeValidator
import org.opendashboard.engine.scene.UiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThemeReaderTest {
    private fun codes(files: ThemeFiles): List<String> {
        val d = Diagnostics()
        ThemeReader.read(files, d)
        return d.items.map { it.code }
    }

    /** The fixture theme with one piece of one file replaced. */
    private fun changed(path: String, old: String, new: String): ThemeFiles {
        val files = minimalBlack()
        val text = files.text(path)!!
        assertTrue(text.contains(old), "'$old' is not in $path")
        files.putText(path, text.replaceFirst(old, new))
        return files
    }

    private fun expect(code: String, path: String, old: String, new: String) =
        assertEquals(listOf(code), codes(changed(path, old, new)).distinct(), "$old -> $new")

    @Test
    fun manifest() {
        expect("manifest.format", "manifest.json", "\"format\": 1", "\"format\": 2")
        expect("manifest.kind", "manifest.json", "\"theme\"", "\"module\"")
        expect("manifest.id", "manifest.json", "org.opendashboard.fixture.minimal-black", "Minimal Black")
        expect("manifest.version", "manifest.json", "\"1.0.0\"", "\"1.0\"")
        expect("manifest.requires", "manifest.json", "\"requires\": []", "\"requires\": [\"media.metadata\"]")
        assertEquals(listOf("property.unknown", "property.missing"), codes(changed("manifest.json", "\"version\"", "\"versoin\"")))
    }

    @Test
    fun tokensPalettesAndOptions() {
        expect("color.invalid", "theme.json", "\"#A0A0A0\"", "\"grey\"")
        expect("value.range", "theme.json", "\"size\": 128", "\"size\": 0")
        expect("value.choice", "theme.json", "\"scheme\": \"light\"", "\"scheme\": \"bright\"")
        expect("token.unknown", "theme.json", "{ \"ground\": \"#16171A\"", "{ \"grund\": \"#16171A\"")
        expect("palette.unknown", "theme.json", "\"day\": \"paper\"", "\"day\": \"sepia\"")
        expect("option.default", "theme.json", "\"default\": \"plain\"", "\"default\": \"gold\"")
        expect("token.unknown", "theme.json", "\"size.control\": 104", "\"size.contrl\": 104")
    }

    @Test
    fun aFaultyTokenIsReportedOnceAndNotAtEveryUse() {
        fun all(old: String, new: String): List<String> {
            val d = Diagnostics()
            ThemeValidator.load(changed("theme.json", old, new), d)
            return d.items.map { it.code }
        }
        assertEquals(listOf("color.invalid"), all("\"#A0A0A0\"", "\"grey\""))
        assertEquals(listOf("value.range"), all("\"size\": 24", "\"size\": 0"))
        assertEquals(listOf("value.type"), all("\"grid\": 28", "\"grid\": \"28\""))
        assertEquals(listOf("file.missing"), all("Outfit-Medium.ttf", "Outfit-Bold.ttf"))
    }

    @Test
    fun filesFontsScreensAndPages() {
        expect("file.missing", "theme.json", "Outfit-Medium.ttf", "Outfit-Bold.ttf")
        expect("file.path", "theme.json", "assets/fonts/Outfit-Medium.ttf", "../Outfit-Medium.ttf")
        expect("font.duplicate", "theme.json", "\"weight\": 500, \"src\"", "\"weight\": 400, \"src\"")
        expect("expr.name", "theme.json", "aspect >= 2.2", "speed >= 2.2")
        expect("expr.kind", "theme.json", "aspect >= 2.2", "aspect + 2.2")
        expect("state.default", "theme.json", "\"default\": \"none\"", "\"default\": \"both\"")
        expect("file.missing", "theme.json", "pages/vehicle.json", "pages/car.json")
        expect("page.unknown", "theme.json", "\"start\": \"home\"", "\"start\": \"main\"")
        expect("param.type", "components/shortcut.json", "\"type\": \"condition\"", "\"type\": \"action\"")
        val broken = minimalBlack()
        broken.putBytes("assets/fonts/Outfit-Medium.ttf", ByteArray(100))
        assertEquals(listOf("font.invalid"), codes(broken))
    }

    @Test
    fun refusesWhatIsNotATheme() {
        val d = Diagnostics()
        assertNull(ThemeReader.read(ThemeFiles(), d))
        assertEquals(listOf("file.missing", "file.missing"), d.items.map { it.code })
        val cut = minimalBlack()
        cut.putText("theme.json", cut.text("theme.json")!!.substring(0, 500))
        assertNull(ThemeValidator.load(cut, Diagnostics()))
    }

    @Test
    fun screensAndScale() {
        val theme = ThemeReader.read(minimalBlack(), Diagnostics())!!
        val unit = theme.matchScreen(1920.0, 720.0)!!
        assertEquals("ultrawide 1.0 1920.0 720.0 false", describe(unit))
        // A smaller screen of the same shape shows the same, scaled down.
        assertEquals("ultrawide 0.5 1920.0 720.0 false", describe(theme.matchScreen(960.0, 360.0)!!))
        // Wider than drawn: the height fits, the layout gets more width.
        assertEquals("ultrawide 1.0 2400.0 720.0 false", describe(theme.matchScreen(2400.0, 720.0)!!))
        assertEquals("wide 0.8 1280.0 750.0 false", describe(theme.matchScreen(1024.0, 600.0)!!))
        // No class fits a portrait screen: the first one is shown whole, with bars.
        assertEquals("ultrawide 0.375 1920.0 720.0 true", describe(theme.matchScreen(720.0, 1280.0)!!))
    }

    private fun describe(m: ScreenMatch) = "${m.screen.id} ${number(m.scale)} ${number(m.width)} ${number(m.height)} ${m.letterboxed}"

    /** "1.0" on both targets; JavaScript alone would write "1". */
    private fun number(v: Double): String = v.toString().let { if (it.contains('.')) it else "$it.0" }

    /**
     * A theme that was damaged anywhere must be refused or shown, never bring the engine down.
     * Each round changes a few characters in one file.
     */
    @Test
    fun damagedThemesNeverBringTheEngineDown() {
        val paths = listOf(
            "manifest.json", "theme.json", "shell.json", "pages/home.json", "pages/vehicle.json",
            "components/dock.json", "components/reading.json", "components/shortcut.json",
        )
        val pieces = listOf(
            "", "{", "}", "[", "]", "\"", ",", ":", "0", "-1", "1e999", "null", "true", "{{", "}}", "$", "props.value", "\\u0000", "9999999999", "%",
        )
        val good = minimalBlack()
        var state = 4711
        fun next(below: Int): Int {
            state = state * 1103515245 + 12345
            return (state ushr 16) % below
        }
        var shown = 0
        for (round in 0 until 1500) {
            val path = paths[next(paths.size)]
            var text = good.text(path)!!
            for (k in 0..next(3)) {
                val at = next(text.length)
                val end = minOf(text.length, at + next(12))
                text = text.substring(0, at) + pieces[next(pieces.size)] + text.substring(end)
            }
            val files = minimalBlackWith(good, paths, path, text)
            val d = Diagnostics()
            try {
                val theme = ThemeValidator.load(files, d) ?: continue
                val data = DataStore()
                ReferenceFrames.fill(data)
                for (page in theme.pages) {
                    Scene.build(theme, page.id, theme.matchScreen(1920.0, 720.0)!!, data, UiState(theme), TokenTable(theme), Formats(), d)?.update()
                }
                shown++
            } catch (e: Throwable) {
                throw AssertionError("round $round, $path: $e\n$text")
            }
        }
        // Both outcomes have to occur, or the test tests nothing.
        assertTrue(shown in 20..1400, "$shown of 1500 damaged themes could still be shown")
    }

    private fun minimalBlackWith(good: ThemeFiles, paths: List<String>, path: String, text: String): ThemeFiles {
        val files = ThemeFiles()
        for (p in paths) files.putText(p, if (p == path) text else good.text(p)!!)
        for (name in listOf("Outfit-ExtraLight.ttf", "Outfit-Regular.ttf", "Outfit-Medium.ttf")) {
            files.putBytes("assets/fonts/$name", good.bytes("assets/fonts/$name")!!)
        }
        return files
    }
}
