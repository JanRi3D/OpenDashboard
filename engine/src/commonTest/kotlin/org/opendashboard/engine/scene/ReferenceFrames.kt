package org.opendashboard.engine.scene

import org.opendashboard.engine.expr.Formats
import org.opendashboard.engine.expr.Quantity
import org.opendashboard.engine.minimalBlack
import org.opendashboard.engine.model.Diagnostics
import org.opendashboard.engine.theme.TokenTable

/**
 * The drawing operations of the fixture theme in fixed situations, as text: one line for each layer and each
 * operation, with the operation's number and arguments as the display list holds them.
 *
 * The files in `spec/fixtures/themes/minimal-black/expected` hold the agreed result. Every target has to
 * produce them exactly. After an intended change they are written anew with
 * `./gradlew :engine:jvmTest -Pod.update`, and the difference belongs into the review.
 */
object ReferenceFrames {
    class Case(val name: String, val page: String, val width: Double, val height: Double, val palette: String, val full: Boolean)

    val cases = listOf(
        Case("home-ultrawide", "home", 1920.0, 720.0, "black", true),
        Case("home-ultrawide-no-data", "home", 1920.0, 720.0, "black", false),
        Case("home-wide-paper", "home", 1280.0, 800.0, "paper", true),
        Case("vehicle-ultrawide", "vehicle", 1920.0, 720.0, "graphite", true),
    )

    fun fill(data: DataStore) {
        data.setInstant("system.time", 1797338820000.0) // 15 December 2026, 12:47
        data.setNumber("vehicle.speed", 20.0, Quantity.SPEED)
        data.setNumber("vehicle.range", 420_000.0, Quantity.DISTANCE)
        data.setNumber("vehicle.fuel.level", 0.1, Quantity.FRACTION)
        data.setNumber("vehicle.climate.wheelHeat", 1.0)
        data.setNumber("vehicle.temperature.outside", -4.0, Quantity.TEMPERATURE)
        data.setList("vehicle.warnings", ItemList(listOf(Item(mapOf("text" to "Tyre pressure low")))))
    }

    fun render(case: Case): String {
        val d = Diagnostics()
        val theme = ThemeValidator.load(minimalBlack(), d) ?: error(d.items.joinToString("\n"))
        val data = DataStore()
        if (case.full) fill(data)
        val tokens = TokenTable(theme)
        tokens.select(case.palette, true, emptyMap())
        val match = theme.matchScreen(case.width, case.height)!!
        val scene = Scene.build(theme, case.page, match, data, UiState(theme), tokens, Formats(), d)!!
        return text(scene.update())
    }

    fun text(frame: Frame): String {
        val sb = StringBuilder()
        for (layer in frame.layers) {
            sb.append("layer ").append(layer.id).append('\n')
            var p = 0
            while (p < layer.size) {
                val op = layer.ops[p]
                val fixed = Ops.argumentCount(op)
                val n = if (fixed >= 0) fixed else 5 + 3 * layer.ops[p + 5]
                sb.append(op)
                for (i in 1..n) sb.append(' ').append(layer.ops[p + i])
                sb.append('\n')
                p += n + 1
            }
            check(p == layer.size) { "the operations of layer ${layer.id} do not add up" }
        }
        return sb.toString()
    }
}
