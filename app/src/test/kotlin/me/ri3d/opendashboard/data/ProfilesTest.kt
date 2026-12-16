package me.ri3d.opendashboard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProfilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun save(p: Profiles) = p.writeIndex(p.indexText())

    @Test
    fun theOneProfileOfEarlierVersionsIsKept() {
        File(folder.root, "profile.json").writeText(Profile().apply { miles = true }.toJson())
        val p = Profiles.open(folder.root)
        assertEquals(setOf("1"), p.names.keys)
        assertTrue(p.read(p.active).miles)
        assertFalse(File(folder.root, "profile.json").exists())
        assertTrue(Profiles.open(folder.root).read("1").miles)
    }

    @Test
    fun severalComeBackAndDeletedOnesAreGone() {
        val p = Profiles.open(folder.root)
        p.write("1", Profile().toJson())
        val second = p.add("Anna")
        p.write(second, Profile().apply { mode = "day" }.toJson())
        p.use(second)
        save(p)
        val q = Profiles.open(folder.root)
        assertEquals("Anna", q.names[second])
        assertEquals("day", q.read(q.active).mode)
        assertFalse(q.remove(second)) // in use
        q.use("1")
        assertTrue(q.remove(second))
        save(q)
        assertEquals(setOf("1"), Profiles.open(folder.root).names.keys)
        assertFalse(File(folder.root, "profiles/$second.json").exists())
        assertTrue(File(folder.root, "profiles/1.json").exists())
    }

    @Test
    fun aDamagedListOrProfileStopsNothing() {
        File(folder.root, "profiles").mkdirs()
        File(folder.root, "profiles/index.json").writeText("{ broken")
        File(folder.root, "profiles/1.json").writeText("also broken")
        val p = Profiles.open(folder.root)
        assertEquals("1", p.active)
        assertEquals("auto", p.read("1").mode)
        File(folder.root, "profiles/index.json").writeText("""{"active":"9","profiles":[{"id":"../x","name":"no"},{"id":"4","name":"yes"}]}""")
        val q = Profiles.open(folder.root)
        assertEquals(mapOf("4" to "yes"), q.names)
        assertEquals("4", q.active)
    }
}
