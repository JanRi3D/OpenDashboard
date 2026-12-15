package org.opendashboard.spike.headunit

import android.app.Activity
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.Rect
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.MotionEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext

/** What a View learned about the drawing surface it was given. Filled by the menu screen. */
object CanvasInfo {
    @Volatile var hardwareAccelerated: Boolean? = null
    @Volatile var maxBitmapWidth = 0
    @Volatile var maxBitmapHeight = 0
}

/**
 * Gathers the device report. Every section is collected on its own, so one failing call
 * costs one section and not the report. Nothing here changes the device.
 *
 * Deliberately not recorded: serial numbers, network addresses, network names, account names,
 * the list of apps the user installed, and the content of media broadcasts. Two exceptions the
 * launcher needs: apps that offer themselves as home app or as music player are named.
 */
@Suppress("DEPRECATION")
object Collector {
    const val PREFS = "probe"

    private inline fun section(root: JSONObject, name: String, block: (JSONObject) -> Unit) {
        val o = JSONObject()
        try {
            block(o)
        } catch (t: Throwable) {
            o.put("error", t.toString())
        }
        root.put(name, o)
    }

    fun collect(activity: Activity): JSONObject {
        val root = JSONObject()
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pm = activity.packageManager
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

        section(root, "probe") { o ->
            o.put("version", "0.5-1")
            o.put("generatedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()))
            o.put("elapsedRealtimeMs", SystemClock.elapsedRealtime())
            o.put("uptimeMs", SystemClock.uptimeMillis())
            o.put("probeStarts", prefs.getInt("starts", 0))
        }

        section(root, "device") { o ->
            o.put("manufacturer", Build.MANUFACTURER)
            o.put("brand", Build.BRAND)
            o.put("model", Build.MODEL)
            o.put("device", Build.DEVICE)
            o.put("product", Build.PRODUCT)
            o.put("board", Build.BOARD)
            o.put("hardware", Build.HARDWARE)
            o.put("display", Build.DISPLAY)
            o.put("fingerprint", Build.FINGERPRINT)
            o.put("tags", Build.TAGS)
            o.put("type", Build.TYPE)
            o.put("abi", Build.CPU_ABI)
            o.put("abi2", Build.CPU_ABI2)
            o.put("sdk", Build.VERSION.SDK_INT)
            o.put("release", Build.VERSION.RELEASE)
            o.put("kernel", System.getProperty("os.version"))
            o.put("vm", System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version"))
            o.put("cores", Runtime.getRuntime().availableProcessors())
            o.put("heapMaxMb", Runtime.getRuntime().maxMemory() / 1048576)
            o.put("memoryClassMb", am.memoryClass)
            o.put("largeMemoryClassMb", am.largeMemoryClass)
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            o.put("totalMemMb", mi.totalMem / 1048576)
            o.put("availMemMb", mi.availMem / 1048576)
            o.put("lowMemoryThresholdMb", mi.threshold / 1048576)
            o.put("glEsVersionDeclared", am.deviceConfigurationInfo.glEsVersion)
            o.put("cpuMaxFreqKhz", readFirstLine("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq"))
            val cpu = JSONArray()
            val seen = HashSet<String>()
            val keep = listOf("Processor", "model name", "Hardware", "Features", "CPU architecture", "CPU implementer", "CPU part", "CPU variant", "BogoMIPS", "cpu MHz", "Revision")
            for (line in readLines("/proc/cpuinfo")) {
                if (keep.any { line.startsWith(it) } && seen.add(line)) cpu.put(line.replace("\t", " "))
            }
            o.put("cpuinfo", cpu)
        }

        section(root, "graphics") { o ->
            o.put("canvasHardwareAccelerated", CanvasInfo.hardwareAccelerated)
            o.put("canvasMaxBitmapWidth", CanvasInfo.maxBitmapWidth)
            o.put("canvasMaxBitmapHeight", CanvasInfo.maxBitmapHeight)
            o.put("gl", glInfo())
        }

        section(root, "screen") { o ->
            val d = activity.windowManager.defaultDisplay
            val size = Point()
            d.getSize(size)
            o.put("appAreaWidth", size.x)
            o.put("appAreaHeight", size.y)
            if (Build.VERSION.SDK_INT >= 17) {
                val real = Point()
                d.getRealSize(real)
                o.put("realWidth", real.x)
                o.put("realHeight", real.y)
            }
            val dm = DisplayMetrics()
            d.getMetrics(dm)
            o.put("densityDpi", dm.densityDpi)
            o.put("density", dm.density.toDouble())
            o.put("scaledDensity", dm.scaledDensity.toDouble())
            o.put("xdpi", dm.xdpi.toDouble())
            o.put("ydpi", dm.ydpi.toDouble())
            o.put("rotation", d.rotation)
            o.put("refreshRate", d.refreshRate.toDouble())
            o.put("statusBarHeightResource", systemDimen(activity, "status_bar_height"))
            o.put("navigationBarHeightResource", systemDimen(activity, "navigation_bar_height"))
            val showNav = activity.resources.getIdentifier("config_showNavigationBar", "bool", "android")
            if (showNav != 0) o.put("configShowNavigationBar", activity.resources.getBoolean(showNav))
            val frame = Rect()
            activity.window.decorView.getWindowVisibleDisplayFrame(frame)
            o.put("visibleFrame", "${frame.left},${frame.top},${frame.right},${frame.bottom}")
            o.put("immersiveModeAvailable", Build.VERSION.SDK_INT >= 19)
            o.put("testNormalSize", prefs.getString("screen.normal", null))
            o.put("testFullscreenSize", prefs.getString("screen.fullscreen", null))
            o.put("testAllEdgesVisible", prefs.getString("screen.edgesVisible", null))
            o.put("testSystemBarsReturnedOnTouch", prefs.getString("screen.barsReturnOnTouch", "not observed"))
        }

        section(root, "touch") { o ->
            o.put("featureTouchscreen", pm.hasSystemFeature("android.hardware.touchscreen"))
            o.put("featureMultitouch", pm.hasSystemFeature("android.hardware.touchscreen.multitouch"))
            o.put("featureMultitouchDistinct", pm.hasSystemFeature("android.hardware.touchscreen.multitouch.distinct"))
            o.put("featureMultitouchJazzhand", pm.hasSystemFeature("android.hardware.touchscreen.multitouch.jazzhand"))
            o.put("testMaxSimultaneousTouches", prefs.getInt("touch.max", -1))
            val devices = JSONArray()
            for (id in InputDevice.getDeviceIds()) {
                val dev = InputDevice.getDevice(id) ?: continue
                val isTouch = dev.sources and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN
                val isKeys = dev.sources and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD
                val j = JSONObject()
                j.put("name", dev.name)
                j.put("touchscreen", isTouch)
                j.put("keys", isKeys)
                j.put("virtual", dev.isVirtual)
                if (isTouch) {
                    dev.getMotionRange(MotionEvent.AXIS_X)?.let { j.put("xMax", it.max.toDouble()) }
                    dev.getMotionRange(MotionEvent.AXIS_Y)?.let { j.put("yMax", it.max.toDouble()) }
                }
                devices.put(j)
            }
            o.put("inputDevices", devices)
            o.put("keyCodesSeen", prefs.getString("keys.seen", ""))
        }

        section(root, "home") { o ->
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val all = JSONArray()
            for (ri in pm.queryIntentActivities(homeIntent, 0)) {
                val ai = ri.activityInfo ?: continue
                val j = JSONObject()
                j.put("package", ai.packageName)
                j.put("activity", ai.name)
                j.put("system", ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
                j.put("priority", ri.priority)
                all.put(j)
            }
            o.put("homeApps", all)
            val def = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            o.put("currentDefault", if (def == null) null else def.packageName + "/" + def.name)
            o.put("noteOnDefault", "package 'android' means no default is set and the system asks")
            val alias = ComponentName(activity, activity.packageName + ".HomeAlias")
            o.put("probeHomeRoleEnabled", pm.getComponentEnabledSetting(alias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            o.put("probeHomeRoleEverEnabled", prefs.getBoolean("home.everEnabled", false))
            o.put("timesStartedAsHome", prefs.getInt("home.starts", 0))
            o.put("timesHomeKeyReachedProbe", prefs.getInt("home.newIntents", 0))
            o.put("firstStartAfterBootWasAsHome", prefs.getString("home.firstStartAfterBoot", null))
        }

        section(root, "storage") { o ->
            o.put("externalStorageDirectory", Environment.getExternalStorageDirectory().absolutePath)
            o.put("externalStorageState", Environment.getExternalStorageState())
            o.put("externalStorageRemovable", Environment.isExternalStorageRemovable())
            o.put("envExternalStorage", System.getenv("EXTERNAL_STORAGE"))
            o.put("envSecondaryStorage", System.getenv("SECONDARY_STORAGE"))
            o.put("appExternalFilesDir", activity.getExternalFilesDir(null)?.absolutePath)
            o.put("appInternalFilesDir", activity.filesDir.absolutePath)
            o.put("internalFreeMb", freeMb(activity.filesDir))
            o.put("externalFreeMb", freeMb(Environment.getExternalStorageDirectory()))
            val mounts = JSONArray()
            for (m in Storage.mounts()) {
                if (m.type in setOf("proc", "sysfs", "devpts", "cgroup", "debugfs", "selinuxfs", "tmpfs", "rootfs", "configfs", "pstore", "functionfs", "bpf", "tracefs", "fusectl", "securityfs")) continue
                mounts.put(m.device + " " + m.point + " " + m.type + " " + m.options.substringBefore(','))
            }
            o.put("mounts", mounts)
            o.put("candidateRoots", JSONArray(Storage.candidateRoots()))
            o.put("lastWriteResults", prefs.getString("storage.lastWrite", null))
        }

        section(root, "media") { o ->
            val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            o.put("musicActive", audio.isMusicActive)
            o.put("musicVolume", "" + audio.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            val receivers = JSONArray()
            for (ri in pm.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), 0)) {
                ri.activityInfo?.let { receivers.put(it.packageName + "/" + it.name + " priority=" + ri.priority) }
            }
            o.put("mediaButtonReceivers", receivers)
            val players = JSONArray()
            val seen = HashSet<String>()
            val intents = listOf(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC),
                Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER),
            )
            for (i in intents) {
                for (ri in pm.queryIntentActivities(i, 0)) {
                    val p = ri.activityInfo?.packageName ?: continue
                    if (seen.add(p)) players.put(p)
                }
            }
            o.put("musicPlayers", players)
            o.put("broadcastActionsSeen", JSONArray(WatchService.mediaActionsSeen.toList()))
            o.put("lastBroadcastAction", WatchService.lastMediaAction)
            o.put("lastBroadcastExtras", WatchService.lastMediaExtras)
            o.put("testPlayPauseReacted", prefs.getString("media.playpause", null))
            o.put("testNextReacted", prefs.getString("media.next", null))
            o.put("testPreviousReacted", prefs.getString("media.previous", null))
            o.put("notificationListenerAvailable", Build.VERSION.SDK_INT >= 18)
            o.put("mediaSessionAvailable", Build.VERSION.SDK_INT >= 21)
        }

        section(root, "connectivity") { o ->
            val f = JSONObject()
            for (name in listOf("android.hardware.wifi", "android.hardware.bluetooth", "android.hardware.telephony", "android.hardware.location.gps", "android.hardware.usb.host", "android.hardware.usb.accessory", "android.hardware.microphone", "android.hardware.camera")) {
                f.put(name.removePrefix("android.hardware."), pm.hasSystemFeature(name))
            }
            o.put("features", f)
            try {
                val wifi = activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                o.put("wifiState", when (wifi.wifiState) {
                    WifiManager.WIFI_STATE_DISABLED -> "disabled"
                    WifiManager.WIFI_STATE_DISABLING -> "disabling"
                    WifiManager.WIFI_STATE_ENABLED -> "enabled"
                    WifiManager.WIFI_STATE_ENABLING -> "enabling"
                    else -> "unknown"
                })
            } catch (t: Throwable) {
                o.put("wifiState", "error: " + t.javaClass.simpleName)
            }
            try {
                val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val ni = cm.activeNetworkInfo
                o.put("activeNetwork", if (ni == null) "none" else ni.typeName + (if (ni.isConnected) " connected" else " not connected"))
            } catch (t: Throwable) {
                o.put("activeNetwork", "error: " + t.javaClass.simpleName)
            }
            try {
                val bt = BluetoothAdapter.getDefaultAdapter()
                if (bt == null) {
                    o.put("bluetoothAdapter", "none: Android's own Bluetooth interface is not available")
                } else {
                    o.put("bluetoothAdapter", "present")
                    o.put("bluetoothState", when (bt.state) {
                        BluetoothAdapter.STATE_OFF -> "off"
                        BluetoothAdapter.STATE_ON -> "on"
                        BluetoothAdapter.STATE_TURNING_ON -> "turning on"
                        BluetoothAdapter.STATE_TURNING_OFF -> "turning off"
                        else -> "unknown"
                    })
                    o.put("bluetoothBondedCount", bt.bondedDevices?.size ?: -1)
                    o.put("bluetoothHeadsetProfile", profileState(bt.getProfileConnectionState(BluetoothProfile.HEADSET)))
                    o.put("bluetoothA2dpProfile", profileState(bt.getProfileConnectionState(BluetoothProfile.A2DP)))
                }
            } catch (t: Throwable) {
                o.put("bluetoothAdapter", "error: " + t.javaClass.simpleName)
            }
        }

        section(root, "packages") { o ->
            val all = pm.getInstalledPackages(0)
            val system = all.filter { (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0 }
            o.put("totalCount", all.size)
            o.put("systemCount", system.size)
            o.put("userInstalledCount", all.size - system.size)
            o.put("systemPackages", JSONArray(system.map { it.packageName }.sorted()))
            val vendor = JSONArray()
            for (p in system.sortedBy { it.packageName }) {
                val name = p.packageName
                if (name == "android" || name.startsWith("com.android.") || name.startsWith("com.google.")) continue
                vendor.put(describePackage(pm, name))
            }
            o.put("vendorPackages", vendor)
            o.put("note", "Vendor packages: pre-installed, not from Android or Google. Only what each declares publicly is listed.")
        }

        section(root, "runtime") { o ->
            // Apps the user installed are counted, not named.
            val userPackages = pm.getInstalledPackages(0)
                .filter { (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM == 0 }
                .map { it.packageName }
                .toSet()
            var hidden = 0
            val services = JSONArray()
            for (s in am.getRunningServices(300) ?: emptyList()) {
                if (s.service.packageName in userPackages) {
                    hidden++
                    continue
                }
                services.put(s.service.packageName + "/" + s.service.className + (if (s.foreground) " foreground" else ""))
            }
            o.put("runningServices", services)
            val processes = JSONArray()
            for (p in am.runningAppProcesses ?: emptyList()) {
                if (p.processName.substringBefore(':') in userPackages) {
                    hidden++
                    continue
                }
                processes.put(p.processName)
            }
            o.put("runningProcesses", processes)
            o.put("userInstalledEntriesLeftOut", hidden)
            o.put("binderServices", JSONArray(exec("service list", 5000)))
            o.put("systemProperties", JSONArray(filteredProperties()))
        }

        section(root, "events") { o ->
            o.put("watchServiceRunning", WatchService.running)
            o.put("tail", JSONArray(EventLog.tail(activity, 400)))
        }
        return root
    }

    private fun describePackage(pm: PackageManager, name: String): JSONObject {
        val j = JSONObject()
        j.put("package", name)
        try {
            val flags = PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS
            val info = pm.getPackageInfo(name, flags)
            j.put("versionName", info.versionName)
            j.put("sharedUserId", info.sharedUserId)
            val services = JSONArray()
            info.services?.forEach { if (it.exported) services.put(it.name + (if (it.permission != null) " permission=" + it.permission else "")) }
            j.put("exportedServices", services)
            val receivers = JSONArray()
            info.receivers?.forEach { if (it.exported) receivers.put(it.name + (if (it.permission != null) " permission=" + it.permission else "")) }
            j.put("exportedReceivers", receivers)
            val providers = JSONArray()
            info.providers?.forEach { if (it.exported) providers.put(it.authority + " read=" + it.readPermission + " write=" + it.writePermission) }
            j.put("exportedProviders", providers)
            val permissions = JSONArray()
            info.permissions?.forEach { permissions.put(it.name + " level=" + it.protectionLevel) }
            j.put("declaredPermissions", permissions)
        } catch (t: Throwable) {
            j.put("error", t.javaClass.simpleName)
        }
        return j
    }

    /** Reads the graphics chip's name and limits through an off-screen surface. Returns an error text instead of failing. */
    private fun glInfo(): JSONObject {
        val result = JSONObject()
        val thread = Thread {
            try {
                val egl = EGLContext.getEGL() as EGL10
                val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
                val version = IntArray(2)
                if (!egl.eglInitialize(display, version)) {
                    result.put("error", "eglInitialize failed")
                    return@Thread
                }
                result.put("egl", "${version[0]}.${version[1]}")
                val es2Bit = 4
                val attribs = intArrayOf(EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT, EGL10.EGL_RENDERABLE_TYPE, es2Bit, EGL10.EGL_NONE)
                val configs = arrayOfNulls<EGLConfig>(1)
                val count = IntArray(1)
                if (!egl.eglChooseConfig(display, attribs, configs, 1, count) || count[0] == 0) {
                    result.put("error", "no off-screen configuration")
                    return@Thread
                }
                val contextClientVersion = 0x3098
                val context = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, intArrayOf(contextClientVersion, 2, EGL10.EGL_NONE))
                if (context == null || context == EGL10.EGL_NO_CONTEXT) {
                    result.put("error", "no context")
                    return@Thread
                }
                val surface = egl.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL10.EGL_WIDTH, 16, EGL10.EGL_HEIGHT, 16, EGL10.EGL_NONE))
                if (surface == null || surface == EGL10.EGL_NO_SURFACE) {
                    egl.eglDestroyContext(display, context)
                    result.put("error", "no off-screen surface")
                    return@Thread
                }
                if (egl.eglMakeCurrent(display, surface, surface, context)) {
                    result.put("vendor", GLES20.glGetString(GLES20.GL_VENDOR))
                    result.put("renderer", GLES20.glGetString(GLES20.GL_RENDERER))
                    result.put("version", GLES20.glGetString(GLES20.GL_VERSION))
                    val max = IntArray(1)
                    GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0)
                    result.put("maxTextureSize", max[0])
                    val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
                    result.put("extensionCount", ext.trim().split(' ').count { it.isNotEmpty() })
                } else {
                    result.put("error", "could not activate context")
                }
                egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                egl.eglDestroySurface(display, surface)
                egl.eglDestroyContext(display, context)
            } catch (t: Throwable) {
                result.put("error", t.toString())
            }
        }
        thread.start()
        thread.join(5000)
        if (thread.isAlive) return JSONObject().put("error", "timed out")
        return result
    }

    private fun profileState(s: Int) = when (s) {
        BluetoothProfile.STATE_CONNECTED -> "connected"
        BluetoothProfile.STATE_CONNECTING -> "connecting"
        BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
        BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
        else -> "unknown"
    }

    private fun systemDimen(context: Context, name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id == 0) -1 else context.resources.getDimensionPixelSize(id)
    }

    private fun freeMb(dir: File): Long = try {
        val s = StatFs(dir.absolutePath)
        s.availableBlocks.toLong() * s.blockSize.toLong() / 1048576
    } catch (t: Throwable) {
        -1
    }

    private fun readLines(path: String): List<String> = try {
        File(path).readLines()
    } catch (t: Throwable) {
        emptyList()
    }

    private fun readFirstLine(path: String): String? = readLines(path).firstOrNull()?.trim()

    /** Runs a read-only shell command and returns its output lines, or a single line saying why not. */
    private fun exec(command: String, timeoutMs: Long): List<String> {
        val lines = java.util.Collections.synchronizedList(ArrayList<String>())
        var process: Process? = null
        val thread = Thread {
            try {
                val p = Runtime.getRuntime().exec(command)
                process = p
                p.inputStream.bufferedReader().forEachLine { lines.add(it) }
            } catch (t: Throwable) {
                lines.add("error: $t")
            }
        }
        thread.start()
        thread.join(timeoutMs)
        if (thread.isAlive) {
            process?.destroy()
            lines.add("error: timed out")
        }
        return ArrayList(lines)
    }

    /** System properties from an allow-list of prefixes. Anything that could identify the unit or its owner is left out. */
    private fun filteredProperties(): List<String> {
        val prefixes = listOf(
            "ro.build.", "ro.product.", "ro.board.", "ro.hardware", "ro.sf.", "ro.opengles.", "ro.config.", "ro.hwui.",
            "hwui.", "debug.hwui.", "debug.sf.", "dalvik.vm.", "persist.sys.dalvik", "ro.kernel.", "ro.bootmode", "ro.revision",
            "ro.secure", "ro.debuggable", "ro.adb.", "service.adb.", "persist.service.adb.", "sys.boot_completed", "sys.usb.",
            "persist.sys.usb.", "init.svc.", "ro.zygote", "ro.carrier",
        )
        val blocked = listOf("serial", "mac", "imei", "meid", "bdaddr", "addr", "hostname", "ssid")
        return exec("getprop", 5000).filter { line ->
            val key = line.substringAfter('[', "").substringBefore(']')
            key.isNotEmpty() && prefixes.any { key.startsWith(it) } && blocked.none { key.lowercase(Locale.US).contains(it) }
        }.sorted()
    }
}
