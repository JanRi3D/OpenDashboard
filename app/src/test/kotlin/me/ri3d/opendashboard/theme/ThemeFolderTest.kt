package me.ri3d.opendashboard.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemeFolderTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val folder by lazy { ThemeFolder(disk.root) }

    private fun add(id: String, version: String, inUse: String? = null) = folder.add(id, "Theme $id", version, "$id $version".toByteArray(), inUse)

    private fun listed(inUse: String? = null) = folder.list(inUse).map { "${it.id} ${it.version}" }

    @Test
    fun aNewVersionTakesThePlaceOfTheOld() {
        val one = add("a", "1.0.0")
        add("b", "1.0.0")
        val two = add("a", "1.1.0")
        assertEquals(listOf("a 1.1.0", "b 1.0.0"), listed())
        assertFalse(folder.exists(one))
        assertArrayEquals("a 1.1.0".toByteArray(), folder.file(two).readBytes())
    }

    @Test
    fun theVersionInUseStaysForFallingBack() {
        val one = add("a", "1.0.0")
        val two = add("a", "1.1.0", inUse = one)
        assertTrue(folder.exists(one))
        assertEquals(listOf("a 1.1.0"), listed(inUse = two))
        assertEquals(listOf("a 1.1.0"), listed())
        // The new one failed and the launcher went back: what is on the screen is always in the list.
        assertEquals(listOf("a 1.0.0", "a 1.1.0"), listed(inUse = one))
        // A repaired version replaces both, and again only the one in use is kept.
        val three = add("a", "1.2.0", inUse = one)
        assertEquals(listOf("a 1.2.0"), listed(inUse = three))
        assertTrue(folder.exists(one))
        assertFalse(folder.exists(two))
    }

    @Test
    fun anEarlierVersionCanBeInstalledAgain() {
        val one = add("a", "1.0.0")
        val two = add("a", "1.1.0", inUse = one)
        assertEquals(one, add("a", "1.0.0", inUse = two))
        assertEquals(listOf("a 1.0.0"), listed(inUse = one))
    }

    @Test
    fun theSameFileTwiceIsOneTheme() {
        val one = add("a", "1.0.0")
        assertEquals(one, add("a", "1.0.0", inUse = one))
        assertEquals(listOf("a 1.0.0"), listed())
    }

    @Test
    fun deletingLeavesNothingBehind() {
        val one = add("a", "1.0.0")
        val two = add("a", "1.1.0", inUse = one)
        add("b", "1.0.0")
        folder.delete(two, inUse = null)
        assertEquals(listOf("b 1.0.0"), listed())
        assertEquals(2, disk.root.listFiles()!!.size)
    }

    @Test
    fun aFileWithoutItsNoteIsStillListed() {
        val one = add("a", "1.0.0")
        folder.file("$one.json").delete()
        assertEquals(listOf(one), folder.list(null).map { it.name })
    }
}
