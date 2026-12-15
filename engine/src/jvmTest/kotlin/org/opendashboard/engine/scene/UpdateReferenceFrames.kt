package org.opendashboard.engine.scene

import java.io.File
import kotlin.test.Test

/** Writes the reference frames anew, only when asked: `./gradlew :engine:jvmTest -Pod.update`. */
class UpdateReferenceFrames {
    @Test
    fun write() {
        if (System.getProperty("od.update") == null) return
        val folder = File(System.getProperty("od.fixtures"), "themes/minimal-black/expected")
        folder.mkdirs()
        for (case in ReferenceFrames.cases) File(folder, "${case.name}.txt").writeText(ReferenceFrames.render(case))
    }
}
