package me.ri3d.opendashboard

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import me.ri3d.opendashboard.data.CarSources
import me.ri3d.opendashboard.data.ProviderDescription
import me.ri3d.opendashboard.data.ProviderLink
import me.ri3d.opendashboard.data.RawValue
import me.ri3d.opendashboard.platform.DecoderService
import me.ri3d.opendashboard.platform.PictureDecoder
import me.ri3d.opendashboard.ui.HomeActivity
import me.ri3d.opendashboard.ui.SystemActivity
import org.opendashboard.engine.expr.Status
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Checks that need a real screen. Runs on every Android from 4.1 on, without a test library:
 *
 *     ./gradlew :app:installDebug :app:installDebugAndroidTest
 *     adb shell am instrument -w me.ri3d.opendashboard.test/me.ri3d.opendashboard.DeviceChecks
 *
 * The way to the menu that no theme can take away: three fingers held on the home screen. The process in which
 * pictures from outside are decoded. And what other apps can do to the launcher through the interface for car data.
 */
class DeviceChecks : Instrumentation() {
    private val report = StringBuilder()
    private var failed = false

    /** Where the launcher is the home app, Android opens it by itself before the checks do, and only once. */
    private lateinit var homes: ActivityMonitor

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        homes = addMonitor(HomeActivity::class.java.name, null, false)
        start()
    }

    override fun onStart() {
        super.onStart()
        try {
            pictures()
            carDataApps()
            targetContext.startActivity(Intent(targetContext, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val home = homes.waitForActivityWithTimeout(10_000) ?: throw IllegalStateException("the home screen did not open")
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

    /** Pictures from outside go through a process of their own and come back unchanged. */
    private fun pictures() {
        val folder = File(targetContext.cacheDir, "device-checks")
        folder.deleteRecursively()
        val decoder = PictureDecoder(targetContext, folder)
        try {
            val original = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
            for (y in 0 until 200) for (x in 0 until 300) original.setPixel(x, y, Color.argb(255, x * 255 / 300, y * 255 / 200, (x * y) and 255))
            val png = ByteArrayOutputStream().also { original.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            val start = SystemClock.elapsedRealtime()
            val first = decoder.decode(png, 1000)
            val first1 = SystemClock.elapsedRealtime()
            check("a picture comes back from the other process as it was (${first1 - start} ms)", first != null && first.sameAs(original))
            val again = decoder.decode(png, 1000)
            check("the second time it is taken from the store (${SystemClock.elapsedRealtime() - first1} ms)", again != null && again.sameAs(original))
            check("a large picture is made smaller", decoder.decode(png, 100).let { it != null && it.width == 150 && it.height == 100 })
            check("what is not a picture gives none", decoder.decode(ByteArray(5000) { it.toByte() }, 1000) == null)
            check("a picture cut off in the middle does no harm", decoder.decode(png.copyOf(png.size / 2), 1000).let { true } && decoder.decode(png.copyOf(png.size - 1), 900).let { true })
            val info = targetContext.packageManager.getServiceInfo(ComponentName(targetContext, DecoderService::class.java), 0)
            check("the other process is isolated", info.flags and ServiceInfo.FLAG_ISOLATED_PROCESS != 0)
        } finally {
            decoder.release()
            folder.deleteRecursively()
        }
    }

    /** What a car data app that does everything wrong gets from the launcher: nothing, and quickly. */
    private fun carDataApps() {
        val thread = HandlerThread("car").apply { start() }
        val handler = Handler(thread.looper)
        val offers = ProviderDescription.parse("""{"interface": 1, "id": "hostile", "keys": ["vehicle.speed", "vehicle.gear", "vehicle.warnings"], "commands": ["vehicle.climate.fan.set"]}""")

        class Heard(name: String) : ProviderLink.Host {
            val events = Collections.synchronizedList(ArrayList<String>())
            val values = Collections.synchronizedList(ArrayList<String>())
            val link = ProviderLink(targetContext, ComponentName(context.packageName, "me.ri3d.opendashboard.Hostile\$$name"), "en", offers.keys.keys, handler, this)

            override fun onLinked() {
                events.add("linked")
            }

            override fun onValues(values: Map<String, RawValue>) {
                for ((k, v) in values) CarSources.check(offers.keys.getValue(k), v, SystemClock.elapsedRealtime()).let { this.values.add("$k ${Status.name(it.status)} ${it.number}") }
            }

            override fun onLost() {
                events.add("lost")
            }

            override fun onRefused() {
                events.add("refused")
            }

            override fun onFlood() {
                events.add("flood")
            }

            override fun onState(state: Int, text: String) {
                events.add("state $state ${text.length}")
            }

            override fun onResult(call: Int, result: Int, text: String) = Unit

            fun wait(millis: Long, until: () -> Boolean): Boolean {
                val end = SystemClock.elapsedRealtime() + millis
                while (!until() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(20)
                return until()
            }
        }

        /** How long something takes on the thread that would be the launcher's main thread. */
        fun <T> on(what: () -> T): Pair<T, Long> {
            val task = FutureTask {
                val start = SystemClock.elapsedRealtime()
                what() to SystemClock.elapsedRealtime() - start
            }
            handler.post(task)
            return task.get(20, TimeUnit.SECONDS)
        }

        fun <T> with(name: String, what: (Heard) -> T): T {
            val h = Heard(name)
            on {
                h.link.open()
                h.link.want(offers.keys, emptySet())
            }
            return try {
                what(h)
            } finally {
                on { h.link.close() }
            }
        }
        with("Flooding") { h ->
            check("an app that never stops talking is cut off", h.wait(15_000) { "flood" in h.events })
            val before = h.values.size
            SystemClock.sleep(1_000)
            check("and is not heard any more", h.values.size == before && on { }.second < 100)
        }
        with("Garbage") { h ->
            val good = h.wait(15_000) { "vehicle.speed ok 42.0" in h.values }
            check("an app that sends nonsense does no harm, and its first proper value counts ${if (good) "" else "${h.events} ${h.values}"}", good)
            check("nothing else of it did", h.values.filter { " ok " in it }.distinct().let { it.size <= 2 && it.all { v -> v.startsWith("vehicle.speed ok 42") || v.startsWith("vehicle.gear ok") } })
        }
        with("Hanging") { h ->
            check("an app that hangs is connected", h.wait(15_000) { "linked" in h.events })
            val fan = offers.commands.values.first()
            val (_, took) = on {
                for (i in 0 until 2_000) {
                    h.link.want(if (i % 2 == 0) emptyMap() else offers.keys, emptySet())
                    h.link.invoke(i, fan, 0.5, null)
                }
            }
            check("4000 calls to it keep nobody waiting ($took ms)", took < 3_000)
        }
        with("Crashing") { h ->
            check("an app that crashes is noticed", h.wait(15_000) { "lost" in h.events })
            SystemClock.sleep(12_000)
            val starts = h.events.count { it == "lost" }
            check("and is started again, but not all the time ($starts in 12 seconds)", starts in 2..6)
        }
        thread.quit()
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
