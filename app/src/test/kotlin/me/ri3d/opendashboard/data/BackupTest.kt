package me.ri3d.opendashboard.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    private val picture = "0123456789abcdef0123456789abcdef.png"

    private fun example(): ByteArray {
        val first = Profile().apply { looks["a"] = Profile.Look("A", picture) }
        val second = Profile().apply { miles = true }
        val b = Backup(1_000L, "0.1.0", linkedMapOf("1" to ("" to first), "3" to ("Anna" to second)), "3", mapOf(picture to byteArrayOf(1, 2, 3)), listOf(byteArrayOf(9), byteArrayOf(8)))
        return ByteArrayOutputStream().also { b.write(it) }.toByteArray()
    }

    private fun read(bytes: ByteArray) = Backup.read(ByteArrayInputStream(bytes))

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, t) in entries) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    @Test
    fun everythingComesBack() {
        val b = read(example())!!
        assertEquals(1_000L, b.made)
        assertEquals(listOf("1", "3"), b.profiles.keys.toList())
        assertEquals("Anna", b.profiles["3"]!!.first)
        assertEquals(true, b.profiles["3"]!!.second.miles)
        assertEquals(picture, b.profiles["1"]!!.second.looks["a"]!!.icon)
        assertEquals("3", b.active)
        assertArrayEquals(byteArrayOf(1, 2, 3), b.pictures[picture])
        assertEquals(2, b.themes.size)
    }

    @Test
    fun otherFilesAreRefused() {
        assertNull(read(ByteArray(0)))
        assertNull(read(ByteArray(500) { it.toByte() }))
        assertNull(read(zip("manifest.json" to "{}")))
        assertNull(read(zip("backup.json" to "[]")))
        assertNull(read(zip("backup.json" to """{"format":2,"kind":"backup","profiles":[]}""")))
        // A head that promises a profile that is not there
        assertNull(read(zip("backup.json" to """{"format":1,"kind":"backup","active":"1","profiles":[{"id":"1","name":"x"}]}""")))
        assertNull(read(zip("backup.json" to """{"format":1,"kind":"backup","active":"1","profiles":[{"id":"1"}]}""", "profiles/1.json" to "broken")))
        assertNull(read(zip("backup.json" to "[".repeat(100_000))))
    }

    @Test
    fun aFileCutOffIsRefusedOrSmaller() {
        val whole = example()
        for (n in 0 until whole.size step 7) read(whole.copyOf(n)) // none of them may throw
    }

    @Test
    fun namesThatLeadElsewhereAreIgnored() {
        val b = read(
            zip(
                "backup.json" to """{"format":1,"kind":"backup","active":"7","profiles":[{"id":"1","name":"x"},{"id":"../2","name":"y"}]}""",
                "profiles/1.json" to Profile().toJson(), "profiles/../2.json" to "{}", "../start.json" to "{}", "pictures/../../x.png" to "x",
            ),
        )
        assertNotNull(b)
        assertEquals(setOf("1"), b!!.profiles.keys)
        assertEquals("1", b.active)
        assertEquals(0, b.pictures.size)
    }
}
