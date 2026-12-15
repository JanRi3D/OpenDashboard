package me.ri3d.opendashboard

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import me.ri3d.opendashboard.ui.HomeActivity
import me.ri3d.opendashboard.ui.SystemActivity

/**
 * Checks that need a real screen. Runs on every Android from 4.1 on, without a test library:
 *
 *     ./gradlew :app:installDebug :app:installDebugAndroidTest
 *     adb shell am instrument -w me.ri3d.opendashboard.test/me.ri3d.opendashboard.DeviceChecks
 *
 * The way to the menu that no theme can take away: three fingers held on the home screen.
 */
class DeviceChecks : Instrumentation() {
    private val report = StringBuilder()
    private var failed = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        try {
            val home = startActivitySync(Intent(targetContext, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitForIdleSync()
            // The first frame, and on a new device the theme's own start.
            SystemClock.sleep(2000)
            if (home.hasWindowFocus()) gesture(home) else check("nothing covers the home screen (unlock the screen first)", false)
        } catch (e: Throwable) {
            check("the checks ran to their end: $e", false)
        }
        val result = Bundle()
        result.putString(REPORT_KEY_STREAMRESULT, "\n$report${if (failed) "FAILED" else "OK"}\n")
        finish(if (failed) Activity.RESULT_CANCELED else Activity.RESULT_OK, result)
    }

    private fun gesture(home: Activity) {
        check("two fingers do nothing", !opensMenu(home, 2, 1500))
        check("three fingers that leave at once do nothing", !opensMenu(home, 3, 250))
        check("three fingers that stay open the menu", opensMenu(home, 3, 1500))
    }

    private fun check(what: String, ok: Boolean) {
        if (!ok) failed = true
        report.append(if (ok) "ok      " else "FAILED  ").append(what).append('\n')
    }

    private fun opensMenu(home: Activity, fingers: Int, millis: Long): Boolean {
        val monitor = addMonitor(SystemActivity::class.java.name, null, false)
        try {
            hold(home, fingers, millis)
            val menu = monitor.waitForActivityWithTimeout(2000) ?: return false
            runOnMainSync { menu.finish() }
            return true
        } finally {
            removeMonitor(monitor)
        }
    }

    /** Puts the fingers down one after the other beside each other, waits, and lifts them in reverse order. */
    private fun hold(home: Activity, fingers: Int, millis: Long) {
        val view = home.window.decorView
        val properties = Array(fingers) { i -> PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val places = Array(fingers) { i ->
            PointerCoords().apply { x = view.width * (0.3f + 0.15f * i); y = view.height * 0.4f; pressure = 1f; size = 1f }
        }
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, count: Int) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, count, properties, places, 0, 0, 1f, 1f, 0, 0, SCREEN, 0)
            sendPointerSync(event)
            event.recycle()
        }
        for (i in 0 until fingers) send(if (i == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or (i shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), i + 1)
        SystemClock.sleep(millis)
        for (i in fingers - 1 downTo 0) send(if (i == 0) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or (i shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), i + 1)
    }

    private companion object {
        const val SCREEN = android.view.InputDevice.SOURCE_TOUCHSCREEN
    }
}
