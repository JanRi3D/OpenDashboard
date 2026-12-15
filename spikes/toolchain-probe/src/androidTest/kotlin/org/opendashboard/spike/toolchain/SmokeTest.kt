package org.opendashboard.spike.toolchain

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks whether an instrumented test with a pinned old AndroidX runner still works on Android 4.1. */
class SmokeTest {
    @Test
    fun targetContextIsTheProbe() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("org.opendashboard.spike.toolchain", context.packageName)
    }

    @Test
    fun handWrittenReaderAgreesOnASmallDocument() {
        val parsed = MiniJson.parse("""{"a":[1,2,{"b":null}],"c":"xé\n"}""")
        assertEquals(7, countJsonValues(parsed))
    }
}
