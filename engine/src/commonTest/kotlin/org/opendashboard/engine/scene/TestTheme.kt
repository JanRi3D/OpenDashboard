package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.readFixture
import org.opendashboard.engine.theme.Theme
import org.opendashboard.engine.theme.ThemeFiles
import org.opendashboard.engine.theme.ThemeReader
import org.opendashboard.engine.theme.TokenTable
import kotlin.math.floor

/** A small theme around one page, for tests that look at one rule at a time. The screen is 1000 by 500 units. */
class TestTheme(root: String) {
    val files = ThemeFiles()
    val diagnostics = Diagnostics()
    val data = DataStore()

    init {
        files.putText("manifest.json", """{"format":1,"kind":"theme","id":"org.test.theme","name":"Test","version":"1.0.0"}""")
        theme()
        files.putText("pages/main.json", """{"id":"main","root":$root}""")
        files.putBytes("assets/Outfit.ttf", FONT)
    }

    fun theme(pages: String = """[{"id":"main","src":"pages/main.json"}]""") {
        files.putText(
            "theme.json",
            """{"tokens":{"color":{"ink":"#112233","warn":"#FF0000"},"type":{"body":{"font":"Outfit","size":100}},"size":{"s":40},"space":{"m":10}},
            "palettes":{"p":{"scheme":"dark"}},
            "fonts":[{"family":"Outfit","weight":400,"src":"assets/Outfit.ttf"}],
            "screens":[{"id":"only","when":"aspect > 0","reference":[1000,500]}],
            "state":{"open":{"type":"boolean"},"tab":{"type":"choice","values":["a","b"],"default":"a"},"n":{"type":"number","default":2},"search":{"type":"text"}},
            "pages":$pages}""",
        )
    }

    fun component(name: String, json: String): TestTheme {
        files.putText("components/$name.json", json)
        return this
    }

    /** What the validator says, as `code@file:line:column`. */
    fun findings(): List<String> {
        val d = Diagnostics()
        val theme = ThemeReader.read(files, d)
        if (theme != null) ThemeValidator.validate(theme, d)
        return d.items.map { "${it.code}@${it.file}:${it.line}:${it.column}" }
    }

    /** Only the codes, for faults whose place does not matter to the test. */
    fun codes(): List<String> = findings().map { it.substringBefore('@') }

    lateinit var state: UiState
    lateinit var theme: Theme

    fun scene(): Scene {
        theme = ThemeReader.read(files, diagnostics)!!
        state = UiState(theme)
        val scene = Scene.build(theme, "main", theme.matchScreen(1000.0, 500.0)!!, data, state, TokenTable(theme), Formats(), diagnostics)
        check(!diagnostics.hasErrors) { diagnostics.items.joinToString("\n") }
        scene!!.update()
        return scene
    }

    companion object {
        private val FONT = readFixture("fonts/Outfit-Regular.ttf")
    }
}

/** `left top width height` of a node, rounded to thousandths, without a fraction where there is none. */
fun Scene.boxOf(id: String): String {
    val n = find(id) ?: error("no node '$id'")
    return listOf(n.left, n.top, n.width, n.height).joinToString(" ") { v ->
        val rounded = floor(v * 1000 + 0.5) / 1000
        if (rounded == floor(rounded)) rounded.toInt().toString() else rounded.toString()
    }
}
