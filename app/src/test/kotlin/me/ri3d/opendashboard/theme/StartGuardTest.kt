package me.ri3d.opendashboard.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartGuardTest {
    /** What is on disk; a new guard on it is a new process. */
    private var disk: String? = null

    private fun process() = StartGuard({ disk }, { disk = it })

    @Test
    fun ordinaryStartsNeverFallBack() {
        process().activate("a.odtheme")
        repeat(10) {
            val g = process()
            assertTrue(g.starting())
            g.stable()
            assertEquals("a.odtheme", g.active)
        }
        assertNull(process().givenUp)
    }

    @Test
    fun twoCrashesGiveTheThemeUp() {
        process().activate("good.odtheme")
        process().activate("bad.odtheme")
        repeat(2) {
            val g = process()
            assertTrue(g.starting())
            assertEquals("bad.odtheme", g.active)
            g.crashing()
        }
        val g = process()
        assertTrue(g.starting())
        assertEquals("good.odtheme", g.active)
        assertEquals("bad.odtheme", g.givenUp)
    }

    @Test
    fun switchingTheIgnitionOffCountsLess() {
        process().activate("a.odtheme")
        repeat(3) {
            val g = process()
            assertTrue(g.starting())
            assertEquals("a.odtheme", g.active)
        }
        val g = process()
        assertTrue(g.starting())
        assertNull("the theme inside the app", g.active)
        assertEquals("a.odtheme", g.givenUp)
    }

    @Test
    fun anUpdateOfTheLauncherStartsAfresh() {
        process().activate("a.odtheme")
        repeat(12) { n ->
            val g = StartGuard({ disk }, { disk = it }, installed = n / 2L)
            assertTrue(g.starting())
            g.crashing()
            assertEquals("a.odtheme", g.active)
        }
        assertNull(process().givenUp)
    }

    @Test
    fun allTheWayDownToTheRescueScreenAndBack() {
        process().activate("one.odtheme")
        process().activate("two.odtheme")
        var starts = 0
        while (true) {
            val g = process()
            starts++
            if (!g.starting()) break
            g.crashing()
            assertTrue("it must end", starts < 20)
        }
        // Two for each of the three themes, then the rescue screen.
        assertEquals(7, starts)
        assertTrue("the next start is an ordinary one", process().starting())
    }

    @Test
    fun failingWithoutACrash() {
        val g = process()
        g.activate("one.odtheme")
        g.activate("two.odtheme")
        assertTrue(g.failed())
        assertEquals("one.odtheme", g.active)
        assertTrue(g.failed())
        assertNull(g.active)
        assertFalse(g.failed())
    }

    @Test
    fun deletedThemesAreForgotten() {
        val g = process()
        g.activate("one.odtheme")
        g.activate("two.odtheme")
        g.removed("one.odtheme")
        assertTrue(g.failed())
        assertNull(g.active)
        g.activate("three.odtheme")
        g.removed("three.odtheme")
        assertNull(process().active)
    }
}
