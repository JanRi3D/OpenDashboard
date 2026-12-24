package me.ri3d.dashboard.live

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.RemoteException
import android.os.SystemClock
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.keep.Prefs
import me.ri3d.dashboard.live.AdayoCar.Order
import me.ri3d.dashboard.live.AdayoCar.Table
import me.ri3d.dashboard.live.AdayoCar.To
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Speaks with the service of an ADAYO radio that knows the car. Nobody has published how, so every call is written by
 * hand, with the numbers the maker's own apps use. On all other radios there is no such service, and nothing happens here.
 * [hear] gets what is new on the main thread; null means that it is not known any more.
 */
class AdayoLink(private val context: Context, private val prefs: Prefs, private val hear: (Map<Signal, Float?>) -> Unit) {
    val window = AdayoWindow(context, prefs)
    private val car = AdayoCar()
    private val main = Handler(Looper.getMainLooper())
    /** All talking happens here. The service can take its time, and there are hundreds of numbers. */
    private lateinit var own: Handler

    @Volatile
    private var box: Remote? = null
    private val readers = mutableMapOf<Table, Remote>()

    /** Keep this route while waiting for the same service to come back. */
    val present get() = ::own.isInitialized

    /** A radio using the broadcast interface has no ADAYO speed or gear. */
    val stands get() = !present || box != null && car.stands
    val parked get() = !present || box != null && car.parked

    val reader get() = if (present) car::snapshot else null

    fun start() {
        if (!bind()) return
        own = Handler(HandlerThread("Car").apply { start() }.looper)
        car.places = places()
        own.postDelayed(beat, BEAT)
    }

    /**
     * Waits for the service, but does not start it: when it starts, it sends all the settings it remembers to the car,
     * and when that happens is for the maker to say.
     */
    private fun bind() = try {
        context.bindService(Intent().setClassName(SERVICE, "com.adayo.can.service.CanService"), connection, 0)
    } catch (e: SecurityException) {
        false
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            own.post { meet(service) }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            own.post { part() }
        }
    }

    private fun meet(service: IBinder) = trying {
        if (box != null) part()
        val box = Remote(service, "com.adayo.canproxy.binder.service.ICanboxInterface")
        box.call(3, { writeStrongBinder(carEar) }) { }
        for (table in Table.entries) {
            val reader = when (table) {
                Table.CLIMATE -> optional(box, 1, "IACInterface", airEar)
                Table.AVM -> optional(box, 2, "IAVMInterface", cameraEar)
                else -> box
            } ?: continue
            readers[table] = reader
            read(table, 0 until table.size, false)
        }
        this.box = box
        Log.write("Radio", "The car service of the radio answers")
        look()
    }

    /** An absent climate or camera service must not take the rest of the reader down. */
    private fun optional(box: Remote, call: Int, name: String, ear: Ear): Remote? = try {
        box.call(call) { readStrongBinder() }?.let {
            val remote = Remote(it, "com.adayo.canproxy.binder.service.$name")
            remote.call(1, { writeStrongBinder(ear) }) { }
            remote
        }
    } catch (e: Exception) {
        Log.write("Radio", "$name is unavailable", e)
        null
    }

    private fun part() {
        if (box != null) Log.write("Radio", "The car service of the radio is gone")
        box = null
        readers.clear()
        for (numbers in changed) numbers.clear()
        own.removeCallbacks(close)
        own.removeCallbacks(roof)
        wishes.clear()
        car.forget()
        tell()
    }

    /** The service can vanish at any time, in the middle of a word. */
    private inline fun trying(what: () -> Unit) = try {
        what()
    } catch (e: RemoteException) {
        failed(e)
    } catch (e: RuntimeException) {
        failed(e)
    }

    private fun failed(e: Exception) {
        Log.write("Radio", "The car service of the radio does not answer", e)
        part()
    }

    private fun read(table: Table, numbers: Iterable<Int>, told: Boolean) {
        val reader = readers[table] ?: return
        try {
            for (number in numbers) if (table.isRead(number)) {
                val value = reader.call(table.call, { writeInt(number) }) {
                    check(dataAvail() >= 4) { "Empty reply for $table $number" }
                    if (table == Table.HAS) readInt().toFloat() else readFloat()
                }
                car.put(table, number, value, told)
            }
        } catch (e: Exception) {
            if (table != Table.CLIMATE && table != Table.AVM) throw e
            readers.remove(table)
            car.forget(table)
            Log.write("Radio", "$table is unavailable", e)
        }
    }

    // ---- What the car tells

    private val beat = object : Runnable {
        override fun run() {
            if (box != null) trying(::look) else try {
                context.unbindService(connection)
                bind()
            } catch (e: IllegalArgumentException) {
                Log.write("Radio", "Cannot wait for the car service", e)
            }
            own.postDelayed(this, BEAT)
        }
    }

    /** What has to be asked for again and again. A speed that nobody repeats counts as unknown after a while. */
    private fun look() {
        car.speed = speed() ?: return
        car.volts = volts()
        tell(true)
    }

    private fun speed(): Float? = box?.call(11) { if (dataAvail() >= 4) readFloat() else -1f }

    /** The battery belongs to another service. That one cannot be bound, but Android knows it by its name. */
    @SuppressLint("PrivateApi")
    private fun volts(): Float = try {
        val service = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "adayo.mcu.device") as IBinder?
        if (service == null) 0f else Remote(service, "com.adayo.proxy.mcu.aidl.IMCUDeviceService").call(18) { readFloat() }
    } catch (e: Exception) {
        0f
    }

    private var told: Map<Signal, Float> = emptyMap()

    /** Passes on what has changed, and the speed again if it is time. */
    private fun tell(again: Boolean = false) {
        val now = car.tells(SystemClock.elapsedRealtime())
        val news = HashMap<Signal, Float?>()
        for ((signal, value) in now) if (told[signal] != value || again && (signal == Signal.SPEED || signal == Signal.RPM)) news[signal] = value
        for (signal in told.keys) if (signal !in now) news[signal] = null
        told = now
        if (news.isNotEmpty()) main.post { hear(news) }
    }

    /** The numbers that have changed since the last look, by table. */
    private val changed = Array(Table.entries.size) { LinkedHashSet<Int>() }
    private var waiting = false

    /** Several numbers change at once, and some all the time. Ten looks a second are enough. */
    private fun soon() {
        if (waiting) return
        waiting = true
        own.postDelayed({
            waiting = false
            trying(::read)
        }, 100)
    }

    private fun read() {
        for (table in Table.entries) {
            val numbers = changed[table.ordinal]
            if (numbers.isNotEmpty()) read(table, numbers, true)
            if (table == Table.CLIMATE && numbers.isNotEmpty() && car.opensWindow && window.state == AdayoWindow.State.CLOSED) {
                closes = 25
                own.removeCallbacks(close)
                own.post(close)
            }
            numbers.clear()
        }
        tell()
    }

    /**
     * What the service calls when a number has changed. It waits until this returns, and what goes wrong in here would go
     * wrong over there as well: the whole radio would lose the car. So this takes a note, and nothing else.
     */
    private inner class Ear(private val name: String, private vararg val tables: Table?) : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in 1..tables.size) return super.onTransact(code, data, reply, flags)
            try {
                data.enforceInterface(name)
                check(data.dataAvail() >= 4) { "Empty service callback" }
                val table = tables[code - 1]
                if (table == null) {
                    val speed = data.readFloat()
                    own.post {
                        if (box == null) return@post
                        car.speed = speed
                        soon()
                    }
                } else {
                    val number = data.readInt()
                    if (table.isRead(number)) own.post {
                        if (table !in readers) return@post
                        changed[table.ordinal] += number
                        soon()
                    }
                }
            } catch (e: RuntimeException) {
                Log.write("Radio", "Cannot use what the car service says", e)
            }
            reply?.writeNoException()
            return true
        }
    }

    private val carEar = Ear("com.adayo.canproxy.binder.callback.ICarInfoCallbackInterface", Table.BODY, Table.COMFORT, Table.TYRES, Table.PARKING, null, Table.HAS)
    private val airEar = Ear("com.adayo.canproxy.binder.callback.IACCallbackInterface", Table.CLIMATE)
    private val cameraEar = Ear("com.adayo.canproxy.binder.callback.IAVMCallbackInterface", Table.AVM)

    // ---- What the car is told

    private val wishes = AdayoCommands(car) { signal ->
        prefs.on("car.radio", false) && prefs.on("car.mayChange", false) && prefs.on("may.${signal.kind}", true)
    }

    /** Passes a wish on to the car. False if there is nobody to hear it. */
    internal fun change(request: CarChange): Boolean {
        val connection = box ?: return false
        own.post {
            if (box !== connection) return@post
            if (request.signal == Signal.ROOF) {
                own.removeCallbacks(roof)
                if (request.value >= 2 && !request.checking) own.postDelayed(roof, ROOF)
            }
            if (wishes.add(request)) own.post(::next)
        }
        return true
    }

    /** The roof first stops on its way. The maker's own voice control asks a second time as well, after as long as this. */
    private val roof = Runnable { if (wishes.add(CarChange(Signal.ROOF, 1f))) next() }

    private fun places() = List(3) { i ->
        prefs.store.getString("$PLACE${i + 1}", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 7 }
    }

    /** Remembers where the driver's seat and the mirrors stand now. Only here, the car does not hear of it. */
    fun keep(place: Int): Boolean {
        val now = car.place()
        if (box == null || now == null) return false
        prefs.put("$PLACE$place", now.joinToString(","))
        own.post {
            car.places = places()
            tell()
        }
        return true
    }

    /** Whether something is saved there. */
    fun kept(place: Int) = prefs.store.contains("$PLACE$place")

    private fun next(): Unit = trying {
        if (box == null) return@trying
        val more = wishes.next(SystemClock.elapsedRealtime(), {
            car.speed = speed() ?: -1f
            read(Table.BODY, listOf(1), false)
        }) { order ->
            send(order)
            car.sent(order)
            // The way to the car is slow, and what comes too fast gets lost.
            Thread.sleep(120)
        }
        tell()
        if (more) own.post(::next)
    }

    private fun send(order: Order) {
        if (order.to != To.REST) for ((number, value) in order.settings) readers.getValue(if (order.to == To.CLIMATE) Table.CLIMATE else Table.AVM).call(3, {
            writeInt(number)
            writeInt(value)
        }) { }
        else checkNotNull(box).call(15, {
            // A map, as Android writes it: its size, then each key and value with its kind in front.
            writeInt(order.settings.size)
            for ((number, value) in order.settings) {
                writeInt(4)
                writeString("com.adayo.canproxy.bean.VehicleSettingType")
                writeInt(number)
                writeInt(7)
                writeFloat(value.toFloat())
            }
        }) { }
    }

    // ---- The maker's window for the climate

    private var closes = 0

    /** Closes it as long as the car asks for it, and once more after that. Slower than its way out of the picture, which would begin anew each time. */
    private val close = object : Runnable {
        override fun run() {
            window.close()
            if (car.opensWindow && --closes > 0) own.postDelayed(this, 400)
        }
    }

    /** For a report. Null if this is no such radio. */
    fun asText(): String? = if (::own.isInitialized) "  Service ${if (box == null) "silent" else "answers"}, climate window ${window.state}\n${car.asText()}" else null

    private companion object {
        const val SERVICE = "com.adayo.canservice"
        const val BEAT = 5000L
        const val ROOF = 5000L
        const val PLACE = "seat.place."
    }
}

/** An object in another app. Its calls have numbers instead of names. */
private class Remote(private val binder: IBinder, private val name: String) {
    fun <T> call(code: Int, say: Parcel.() -> Unit = {}, hear: Parcel.() -> T): T {
        val question = Parcel.obtain()
        val answer = Parcel.obtain()
        try {
            question.writeInterfaceToken(name)
            question.say()
            check(binder.transact(code, question, answer, 0) && answer.dataAvail() >= 4) { "No reply from $name, call $code" }
            answer.readException()
            return answer.hear()
        } finally {
            question.recycle()
            answer.recycle()
        }
    }
}

/**
 * The window in which an ADAYO radio shows the climate. It slides over everything for some seconds whenever something about
 * the climate changes. Those who have it on their home screen can do without.
 */
class AdayoWindow(private val context: Context, private val prefs: Prefs) {
    /** [CLOSED] is for a radio that does not let it be switched off: it opens, and is closed at once. */
    enum class State { ON, CLOSED, OFF }

    private val name = ComponentName("com.adayo.ac", "com.adayo.ac.ACService")

    /** Null if this radio has none. */
    val state: State?
        get() = try {
            if (context.packageManager.getComponentEnabledSetting(name) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) State.OFF
            else if (prefs.on(WINDOW, true)) State.ON else State.CLOSED
        } catch (e: IllegalArgumentException) {
            null
        }

    /** Switches it on or off. Only an administrator can do that, so the radio may ask first; [then] follows when it is done. */
    fun use(on: Boolean, then: () -> Unit) {
        prefs.turn(WINDOW, on)
        if (on != (state == State.OFF)) return
        val main = Handler(Looper.getMainLooper())
        thread(name = "Window") {
            val answer = try {
                val su = ProcessBuilder("su").redirectErrorStream(true).start()
                try {
                    // Some versions of su lose the way to Android's own libraries, and pm needs them.
                    su.outputStream.use { it.write("export LD_LIBRARY_PATH=/vendor/lib:/system/lib\npm ${if (on) "enable" else "disable"} ${name.flattenToString()}\nexit\n".toByteArray()) }
                } catch (e: IOException) {
                    // It has refused and is gone. What it said about it can still be read.
                }
                su.inputStream.bufferedReader().readText().trim()
            } catch (e: IOException) {
                e.message
            }
            Log.write("Radio", "The climate window of the radio is $state. $answer")
            main.post(then)
        }
    }

    fun close() = try {
        context.startService(Intent().setComponent(name).putExtra("AC_DISPLAY_CONTROL", 0))
    } catch (e: RuntimeException) {
        Log.write("Radio", "Cannot close the climate window", e)
    }

    private companion object {
        const val WINDOW = "adayo.window"
    }
}
