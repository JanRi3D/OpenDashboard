package me.ri3d.dashboard

import android.app.Instrumentation
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import me.ri3d.dashboard.live.AdayoCar.Table
import me.ri3d.dashboard.live.AdayoLink
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Source
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Run with the Boards runner and "-e check can". Only these local Binders ever receive commands. */
internal class CanServiceTest {
    private val name = ComponentName("com.adayo.canservice", "com.adayo.can.service.CanService")
    private lateinit var connection: ServiceConnection
    private val writes = LinkedBlockingQueue<Map<Int, Int>>()
    private val reads = mutableSetOf<Pair<Int, Int>>()
    private lateinit var carEar: IBinder
    private lateinit var cameraEar: IBinder
    @Volatile private var seat = 1f
    @Volatile private var camera = 0f
    @Volatile private var withCamera = true

    fun bind(conn: ServiceConnection, flags: Int): Boolean {
        check(flags == 0)
        connection = conn
        return true
    }

    private fun service(type: String, handle: Parcel.(Int, Parcel) -> Unit) = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface("com.adayo.canproxy.binder.service.$type")
            checkNotNull(reply).writeNoException()
            reply.handle(code, data)
            return true
        }
    }

    private val air = service("IACInterface") { code, data ->
        when (code) {
            1 -> checkNotNull(data.readStrongBinder())
            3 -> writes.add(mapOf(data.readInt() to data.readInt()))
            4 -> {
                reads += 1 to data.readInt()
                writeFloat(0f)
            }
            else -> error("Unexpected climate call $code")
        }
    }

    private val avm = service("IAVMInterface") { code, data ->
        when (code) {
            1 -> cameraEar = checkNotNull(data.readStrongBinder())
            3 -> writes.add(mapOf(1000 + data.readInt() to data.readInt()))
            4 -> {
                val index = data.readInt()
                reads += 2 to index
                writeFloat(if (index == 8) camera else 0f)
            }
            else -> error("Unexpected camera call $code")
        }
    }

    private val box = service("ICanboxInterface") { code, data ->
        when (code) {
            1 -> writeStrongBinder(air)
            2 -> writeStrongBinder(if (withCamera) avm else null)
            3 -> carEar = checkNotNull(data.readStrongBinder())
            in 6..10 -> {
                val index = data.readInt()
                check(code != 7 || index !in 80..83)
                reads += code to index
                when (code) {
                    6 -> writeFloat(if (index == 1) 4f else 0f)
                    7 -> writeFloat(when (index) {
                        60, 98 -> 1f
                        in 84..90 -> index.toFloat()
                        94 -> seat
                        else -> 0f
                    })
                    10 -> writeInt(when (index) {
                        0 -> 67
                        5, 9, 18, 23, 25, 33, 45 -> 1
                        else -> 0
                    })
                    else -> writeFloat(0f)
                }
            }
            11 -> writeFloat(72f)
            15 -> {
                // Legacy Android map format consumed by HM4Q02D.
                val settings = mutableMapOf<Int, Int>()
                repeat(data.readInt()) {
                    check(data.readInt() == 4 && data.readString() == "com.adayo.canproxy.bean.VehicleSettingType")
                    val key = data.readInt()
                    check(data.readInt() == 7)
                    settings[key] = data.readFloat().toInt()
                }
                check(data.dataAvail() == 0)
                writes.add(settings)
            }
            else -> error("Unexpected vehicle call $code")
        }
    }

    private fun changed(ear: IBinder, type: String, code: Int, number: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken("com.adayo.canproxy.binder.callback.$type")
            data.writeInt(number)
            check(ear.transact(code, data, reply, 0))
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun verify(runner: Instrumentation, home: HomeActivity, link: AdayoLink) {
        val prefs = home.app.prefs
        val sources = home.app.sources
        val car = home.app.live.car
        fun await(label: String, test: () -> Boolean) {
            val until = SystemClock.elapsedRealtime() + 5000
            while (SystemClock.elapsedRealtime() < until) {
                var ok = false
                runner.runOnMainSync { ok = test() }
                if (ok) return
                SystemClock.sleep(25)
            }
            error("Timed out waiting for $label")
        }
        runner.runOnMainSync {
            prefs.radioCar = true
            prefs.mayChange = true
            prefs.turn("may.SEATS", true)
            for (kind in listOf("CLIMATE", "MIRRORS", "WINDOWS", "CAMERAS")) prefs.turn("may.$kind", true)
            link.start()
            connection.onServiceConnected(name, box)
        }
        await("initial read") { car.speed == 72f && car.said(Source.RADIO)[Signal.HEAT_LEFT] == 0f }
        check(reads.size == 400 && 6 to 94 in reads && 7 to 91 in reads)
        check(writes.isEmpty())
        seat = 3f
        camera = 2f
        changed(carEar, "ICarInfoCallbackInterface", 2, 94)
        changed(cameraEar, "IAVMCallbackInterface", 1, 8)
        await("seat and camera callbacks") { car.int(Signal.HEAT_LEFT) == 2 && sources.canReader?.invoke(Table.AVM)?.text(8) == "2" }
        runner.runOnMainSync {
            prefs.turn("may.SEATS", false)
            sources.change(home, Signal.HEAT_LEFT, 1f) { error("Disabled seat control was accepted") }
            check(car.int(Signal.HEAT_LEFT) == 2)
            prefs.turn("may.SEATS", true)
        }
        runner.runOnMainSync {
            check(sources.keepPlace(2) && sources.placeKept(2) && !sources.placeKept(1))
        }
        await("the saved position") { car.int(Signal.PLACE) == 2 }
        runner.runOnMainSync {
            // At 72 km/h in D the driver's seat stays where it is. Everything else goes through.
            sources.change(home, Signal.PLACE, 2f) { error("The seat moved while driving") }
            sources.change(home, Signal.MIRRORS, 1f)
            sources.change(home, Signal.WINDOW_FR, 1f)
            sources.change(home, Signal.DASHCAM_PHOTO, 1f)
            sources.change(home, Signal.FAN, 1f, checking = true)
            sources.change(home, Signal.HEAT_LEFT, 3f)
            sources.change(home, Signal.FAN, 5f)
        }
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(31 to 2))
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(49 to 1))
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(1013 to 6))
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(93 to 4, 97 to 1))
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(12 to 5))
        check(writes.poll(350, TimeUnit.MILLISECONDS) == null)
        // The roof is asked twice to open all the way, but not once somebody closes it in between.
        runner.runOnMainSync { sources.change(home, Signal.ROOF, 2f) }
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(10 to 1))
        check(writes.poll(7, TimeUnit.SECONDS) == mapOf(10 to 1))
        runner.runOnMainSync { sources.change(home, Signal.ROOF, 2f) }
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(10 to 1))
        runner.runOnMainSync { sources.change(home, Signal.ROOF, 0f) }
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(10 to 2))
        check(writes.poll(6, TimeUnit.SECONDS) == null)
        var exclusive = false
        runner.runOnMainSync {
            sources.change(home, Signal.VENT_LEFT, 2f)
            exclusive = car.int(Signal.HEAT_LEFT) == 0 && car.int(Signal.VENT_LEFT) == 2
        }
        check(exclusive) { "Heating and ventilation shown together after switching modes" }
        check(writes.poll(3, TimeUnit.SECONDS) == mapOf(93 to 1, 97 to 3))
        check(writes.poll(350, TimeUnit.MILLISECONDS) == null)
        runner.runOnMainSync { connection.onServiceDisconnected(name) }
        await("disconnect") { car.said(Source.RADIO).isEmpty() }
        runner.runOnMainSync {
            // The UI can still show the last level while the connection goes away.
            car.set(Source.RADIO, Signal.HEAT_LEFT, 2f)
            sources.change(home, Signal.HEAT_LEFT, 1f) { error("Accepted a change while disconnected") }
            check(car.int(Signal.HEAT_LEFT) == 2)
            car.forget(Source.RADIO)
            withCamera = false
            connection.onServiceConnected(name, box)
        }
        await("reconnection without cameras") {
            car.speed == 72f && car.int(Signal.HEAT_LEFT) == 2 && car.knows(Signal.FAN) &&
                sources.canReader?.invoke(Table.AVM)?.available == false
        }
        check(writes.isEmpty())
        runner.runOnMainSync { connection.onServiceDisconnected(name) }
        await("final disconnect") { car.said(Source.RADIO).isEmpty() }
    }
}
