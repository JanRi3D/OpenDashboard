package me.ri3d.dashboard.keep

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a second file with the same name does not replace the first`() {
        val names = listOf("morning", "noon", "evening").map { folder.root.writeNew("OpenDashboard-2026-12-24.odbackup", it) }
        assertEquals(listOf("OpenDashboard-2026-12-24.odbackup", "OpenDashboard-2026-12-24 (1).odbackup", "OpenDashboard-2026-12-24 (2).odbackup"), names)
        assertEquals(listOf("morning", "noon", "evening"), names.map { File(folder.root, it).readText() })
    }
}
