package me.ri3d.dashboard

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import me.ri3d.dashboard.keep.Backup
import me.ri3d.dashboard.keep.Layout
import me.ri3d.dashboard.keep.Slot
import me.ri3d.dashboard.keep.Theme
import me.ri3d.dashboard.keep.Things
import me.ri3d.dashboard.keep.Tint
import me.ri3d.dashboard.live.AdayoCar
import me.ri3d.dashboard.live.AdayoLink
import me.ri3d.dashboard.live.Apps
import me.ri3d.dashboard.live.Forecast
import me.ri3d.dashboard.live.Glyph
import me.ri3d.dashboard.live.Route
import me.ri3d.dashboard.live.Signal
import me.ri3d.dashboard.live.Song
import me.ri3d.dashboard.live.Source
import me.ri3d.dashboard.live.Trip
import me.ri3d.dashboard.live.Weather
import me.ri3d.dashboard.look.Fonts
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.IconView
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Plate
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.rgb
import me.ri3d.dashboard.page.AllowPage
import me.ri3d.dashboard.page.AppMenu
import me.ri3d.dashboard.page.AppsPage
import me.ri3d.dashboard.page.CarPage
import me.ri3d.dashboard.page.ClimatePage
import me.ri3d.dashboard.page.ConnectPage
import me.ri3d.dashboard.page.FolderPage
import me.ri3d.dashboard.page.HomePage
import me.ri3d.dashboard.page.MusicPage
import me.ri3d.dashboard.page.Page
import me.ri3d.dashboard.page.PickPage
import me.ri3d.dashboard.page.RescuePage
import me.ri3d.dashboard.page.RestorePage
import me.ri3d.dashboard.page.ReversePage
import me.ri3d.dashboard.page.ThemePage
import me.ri3d.dashboard.page.WelcomePage
import me.ri3d.dashboard.page.settings.AdapterPage
import me.ri3d.dashboard.page.settings.BackupPage
import me.ri3d.dashboard.page.settings.CanReaderPage
import me.ri3d.dashboard.page.settings.CarCheckPage
import me.ri3d.dashboard.page.settings.CarDataPage
import me.ri3d.dashboard.page.settings.DiagnosticsPage
import me.ri3d.dashboard.page.settings.GeneralPage
import me.ri3d.dashboard.page.settings.LookPage
import me.ri3d.dashboard.page.settings.PlacesPage
import me.ri3d.dashboard.page.settings.ProfilesPage
import me.ri3d.dashboard.page.settings.ThemesPage
import me.ri3d.dashboard.page.settings.ThisCarPage
import me.ri3d.dashboard.page.settings.WeatherPage
import org.json.JSONObject
import java.util.Calendar

/**
 * Shows the boards of the design with their sample values, so that pictures of them can be compared with the design.
 * It waits for broadcasts "me.ri3d.dashboard.BOARD" with the name of a board, see tools/boards.py. The app itself holds
 * no sample values, and the settings on the device stay as they are: the boards have a file of their own.
 */
class Boards : Instrumentation() {
    private lateinit var home: HomeActivity
    private val app get() = home.app
    private val live get() = home.app.live
    private val prefs get() = home.app.prefs
    private val done = Object()
    private var language = "en"
    private var checkCan = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        language = arguments?.getString("language") ?: language
        checkCan = arguments?.getString("check") == "can"
        start()
    }

    override fun newApplication(loader: ClassLoader, name: String, context: Context): Application =
        newApplication(BoardsApp::class.java, context)

    /** The app with settings and files of its own. */
    class BoardsApp : App() {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = super.getSharedPreferences("boards", mode)
        override fun getFilesDir() = java.io.File(super.getFilesDir(), "boards").apply { mkdirs() }

        internal var service: CanServiceTest? = null

        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            if (service.component?.packageName != "com.adayo.canservice") return super.bindService(service, conn, flags)
            return this.service?.bind(conn, flags) ?: false
        }

        override fun sendBroadcast(intent: Intent) {
            // No other app may hear of a change. The pictures only show it, and with the service none may be sent.
            if (intent.action == "me.ri3d.dashboard.CAR_CHANGE") check(service == null) { "Unexpected broadcast in the test app" }
            else super.sendBroadcast(intent)
        }
    }

    override fun callApplicationOnCreate(app: Application) {
        (app as App).still = true
        super.callApplicationOnCreate(app)
        app.prefs.language = language
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onStart() {
        super.onStart()
        home = startActivitySync(Intent(Intent.ACTION_MAIN).setClass(targetContext, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as HomeActivity
        if (checkCan) {
            val result = runCatching {
                val link = private(private(app.sources, "radio")!!, "adayo") as AdayoLink
                val service = CanServiceTest()
                (app as BoardsApp).service = service
                service.verify(this, home, link)
            }
            finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
                putString("can", result.exceptionOrNull()?.stackTraceToString() ?: "passed")
            })
            return
        }
        val orders = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val board = intent.getStringExtra("board") ?: return synchronized(done) { done.notify() }
                val answer = goAsync()
                try {
                    show(board, intent.getIntExtra("w", 1920), intent.getIntExtra("h", 720))
                } catch (e: Throwable) {
                    android.util.Log.e("Boards", board, e)
                    answer.resultData = e.toString()
                }
                home.window.decorView.postDelayed({
                    try {
                        write(board)
                    } catch (e: Throwable) {
                        android.util.Log.e("Boards", board, e)
                    }
                    answer.finish()
                }, intent.getIntExtra("wait", 350).toLong())
            }
        }
        val filter = IntentFilter("me.ri3d.dashboard.BOARD")
        if (Build.VERSION.SDK_INT >= 33) targetContext.registerReceiver(orders, filter, Context.RECEIVER_EXPORTED) else targetContext.registerReceiver(orders, filter)
        android.util.Log.i("Boards", "ready")
        synchronized(done) { done.wait() }
        finish(Activity.RESULT_OK, Bundle())
    }

    /**
     * Writes down what stands where: every text, icon and plate with its place, size and colour, one in a line. That is
     * easier to compare with the design than a picture. A text that is cut off or a lot smaller than wanted is named again.
     */
    private fun write(board: String) {
        val lines = ArrayList<String>()
        val at = IntArray(2)
        fun hex(color: Int) = "%08x".format(color)
        fun look(view: View) {
            if (view.visibility != View.VISIBLE || view.width == 0 && view.height == 0) return
            view.getLocationOnScreen(at)
            val place = "${at[0]}\t${at[1]}\t${view.width}\t${view.height}"
            (view.background as? Plate)?.let { plate ->
                val radii = private(plate, "radii") as FloatArray
                if (plate.fill ushr 24 != 0 || plate.edge ushr 24 != 0) lines += "plate\t$place\t${hex(plate.fill)}\t${hex(plate.edge)}\t${radii.joinToString(",")}"
            }
            (view.background as? android.graphics.drawable.ColorDrawable)?.let { lines += "plate\t$place\t${hex(it.color)}\t00000000\t0,0,0,0" }
            when (view) {
                is Label -> if (view.text.isNotEmpty()) {
                    val paint = private(view, "paint") as Paint
                    val shown = (private(view, "lines") as List<*>).joinToString("/")
                    val broken = (private(view, "lines") as List<*>).size
                    val weight = Weight.entries.first { view.kitFonts()[it] === paint.typeface }
                    val wide = (private(view, "lines") as List<*>).maxOfOrNull { paint.measureText(it as String) + it.length * (private(view, "spacing") as Float) * paint.textSize } ?: 0f
                    lines += "text\t$place\t${hex(view.color)}\t${paint.textSize}\t${weight.name}\t${private(view, "line")}\t${view.side}\t$broken\t$wide\t" +
                        (view.text + "|" + view.unitText).replace("\n", "/")
                    if (shown.endsWith("…") && !view.text.endsWith("…")) lines += "cut\t$place\t$shown\t${view.text}"
                    val part = paint.textSize / (private(view, "size") as Float)
                    if (part < .8f) lines += "small\t$place\t${(part * 100).toInt()} %\t${view.text}"
                }
                is IconView -> if (view.path.isNotEmpty()) lines += "icon\t$place\t${hex(view.color)}\t${private(view, "stroke")}\t${view.path}"
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) look(view.getChildAt(i))
            else if (view !is Label && view !is IconView && view.background == null) lines += "view\t$place\t${view.javaClass.simpleName}"
        }
        look(home.window.decorView)
        val folder = java.io.File(targetContext.getExternalFilesDir(null), "boards").apply { mkdirs() }
        java.io.File(folder, "$board.txt").writeText(lines.joinToString("\n"))
    }

    private fun Label.kitFonts() = private(this, "fonts") as Fonts

    private fun private(of: Any, name: String): Any? = of.javaClass.getDeclaredField(name).run {
        isAccessible = true
        get(of)
    }

    // ---- The sample values

    private val apps = listOf(
        "Android Auto" to Glyph.AUTO, "Android settings" to Glyph.SETTINGS, "Audiobooks" to Glyph.AUDIOBOOKS, "Bluetooth" to Glyph.BLUETOOTH,
        "Browser" to Glyph.BROWSER, "Dashcam" to Glyph.DASHCAM, "Equaliser" to Glyph.EQUALISER, "Files" to Glyph.FILES, "Maps" to Glyph.MAPS,
        "Music" to Glyph.MUSIC, "Phone" to Glyph.PHONE, "Podcasts" to Glyph.PODCASTS, "Radio" to Glyph.RADIO, "Steering buttons" to Glyph.BUTTONS,
        "Video" to Glyph.VIDEO,
    ).map { (label, glyph) -> Apps.App(id(glyph), label, "board.${glyph.name.lowercase()}", glyph, false) }

    private fun id(glyph: Glyph) = "board.${glyph.name.lowercase()}/.Main"

    private fun app(glyph: Glyph) = apps.first { it.glyph == glyph }

    private fun time(hour: Int, minute: Int) = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 23, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun weather(degrees: Int, kind: Weather.Kind, vararg hours: Int, night: Boolean = true) = Weather(
        degrees.toFloat(), kind, night, hours.mapIndexed { i, it -> Weather.Hour(time(23, 0) + i * 2 * 3_600_000L, it.toFloat()) }, live.clock(),
    )

    private fun art(): Bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also { picture ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(picture).apply {
            drawColor(rgb(0x54273B))
            scale(4f, 4f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 9f
            for ((radius, color) in listOf(86f to 0x8A3B49, 68f to 0xC4574A, 50f to 0xEF8354, 32f to 0xFFB063)) {
                paint.color = rgb(color)
                drawCircle(0f, 100f, radius, paint)
            }
            paint.style = Paint.Style.FILL
            paint.color = rgb(0xFFE2BD)
            drawCircle(0f, 100f, 18f, paint)
        }
    }

    private fun song() = Song("Long Way Home", "Night Drive", "Second Exit", art(), true, 108, 242, seeks = true, app = "board.music")

    private fun route() = Route(Icon.TURN_RIGHT, "350", "m", "Wilhelmshöher Allee", "Turn right")

    private fun car(vararg values: Pair<Signal, Number>, source: Source = Source.RADIO) {
        for ((signal, value) in values) live.car.set(source, signal, value.toFloat())
    }

    /** As if the app had just been installed, except that the first page is behind the user. */
    private fun fresh() {
        prefs.store.edit().clear().putString("language", language).commit()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.themes.use()
        app.things.forgetPictures()
        prefs.welcomed = true
        app.rescue = false
        for (source in Source.entries) live.car.forget(source)
        live.car.hasSource = false
        answered(false)
        live.song = null
        live.route = null
        live.weather = null
        live.trip = null
        live.phone = "Pixel 9"
        live.autoRuns = false
        live.seen = null
        live.clock = { time(21, 47) }
        app.apps.show(apps)
    }

    /** Whether the radio and the adapter count as connected. */
    private fun answered(yes: Boolean) {
        @Suppress("UNCHECKED_CAST")
        val heard = private(private(app.sources, "radio")!!, "heard") as MutableMap<Signal, Float>
        heard.clear()
        if (yes) heard[Signal.SPEED] = 0f
        val adapter = private(app.sources, "adapter")!!
        adapter.javaClass.getDeclaredField("answers").apply { isAccessible = true }.setBoolean(adapter, yes)
    }

    /** What the board "Main" shows. */
    private fun main() {
        prefs.radioCar = true
        prefs.mayChange = true
        live.car.hasSource = true
        car(Signal.SPEED to 0, Signal.FUEL to 62, Signal.RANGE to 410, Signal.GEAR to 0, Signal.RPM to 820, Signal.INSIDE to 20, Signal.OUTSIDE to 9, Signal.TOTAL to 48210)
        for (signal in Signal.DOORS + Signal.TYRES + Signal.WARNINGS + Signal.WINDOWS) car(signal to 0)
        car(
            Signal.TEMP_LEFT to 22, Signal.TEMP_RIGHT to 20, Signal.FAN to 3, Signal.AIR to 1, Signal.AUTO to 1, Signal.COOL to 1, Signal.MAX to 0, Signal.LOOP to 0,
            Signal.FRONT to 0, Signal.REAR to 0, Signal.HEAT_LEFT to 2, Signal.HEAT_RIGHT to 0,
        )
        place()
        live.weather = weather(4, Weather.Kind.CLEAR, 3, 2, 1, 1)
        live.song = song()
        live.trip = Trip(24 * 60, 18f, false)
        prefs.slot(Slot.APP1, "app:" + id(Glyph.MAPS))
        prefs.slot(Slot.APP2, "app:" + id(Glyph.RADIO))
        prefs.slot(Slot.APP3, "app:" + id(Glyph.PHONE))
        prefs.slot(Slot.APP4, "app:" + id(Glyph.DASHCAM))
        prefs.slot(Slot.APP5, "folder:1")
        app.things.keep(Things.Folder(0, "Tools", listOf(id(Glyph.EQUALISER), id(Glyph.BUTTONS), id(Glyph.FILES))))
    }

    private fun place() {
        prefs.weatherPlace = "Kassel"
        prefs.weatherLand = "Hesse, Germany"
        prefs.weatherLat = "51.32"
        prefs.weatherLon = "9.5"
    }

    private fun drive() {
        car(Signal.SPEED to 72, Signal.GEAR to 3)
        live.trip = Trip(24 * 60, 18f, true)
        live.autoRuns = true
    }

    /** The two themes of the design: one keeps the colours of the evening all day, the other those of the day. */
    private fun theme(name: String, version: Int, hour: String, layout: String, accent: String) = JSONObject(Theme("", name, version).asText()).apply {
        val skies = getJSONObject("skies")
        val sky = skies.getJSONObject(hour)
        for (other in listOf("dawn", "day", "dusk", "night")) skies.put(other, sky)
        put("layout", layout)
        put("accent", accent)
        put("made", "studio")
    }.toString()

    private fun weekend() = theme("Weekend", 3, "dusk", "scale", "mint")

    private fun backup(at: Long) = Backup.read(
        JSONObject().put("odbackup", 1).put("at", at).put("weather", JSONObject()).put("themes", org.json.JSONArray(listOf(weekend()))).put(
            "profiles", org.json.JSONArray(listOf("", "Long trips", "Guest").map { JSONObject().put("values", JSONObject().put("name", it)) }),
        ).toString(),
    )

    private fun profiles() {
        prefs.profiles = listOf(0, 1, 2)
        prefs.putAll(mapOf("name" to "Long trips", "layout" to "SCALE", "tint" to "BLUE", "slot.go" to "MAPS"), "1.")
        prefs.putAll(mapOf("name" to "Guest", "layout" to "LARGE", "tint" to "MINT", "slot.go" to "RADIO"), "2.")
    }

    // ---- The boards

    private fun show(name: String, w: Int, h: Int) {
        val root = home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        if (root.layoutParams.width != w || root.layoutParams.height != h) root.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.LEFT)
        fresh()
        main()
        val parts = name.removePrefix("x-").split('-')
        val state = parts.drop(1).joinToString("-")
        val pages = ArrayList<Page>()
        var last: () -> Unit = {}
        fun page(page: Page): Page = page.also { pages += it }
        when (parts[0]) {
            "Main", "Large", "Scale", "Round", "HomeLarge", "HomeScale", "HomeRound" -> {
                prefs.layout = when (parts[0].removePrefix("Home")) {
                    "Large" -> Layout.LARGE
                    "Scale" -> Layout.SCALE
                    "Round" -> Layout.ROUND
                    else -> Layout.ALL
                }
                val drives = state.startsWith("drive") || name == "HomeScale" || name == "HomeRound"
                if (drives) {
                    drive()
                    live.route = route()
                }
                when (state) {
                    "drive-night" -> {
                        prefs.tint = Tint.MINT
                        live.route = null
                        live.weather = weather(-2, Weather.Kind.SNOW, -3, -4, -5, -5)
                    }
                    "drive" -> {
                        prefs.hour = "day"
                        live.weather = weather(9, Weather.Kind.CLOUDY, 8, 8, 7, 7, night = false)
                    }
                    "none" -> if (parts[0] == "Main") {
                        prefs.hour = "day"
                        for (source in Source.entries) live.car.forget(source)
                        live.car.hasSource = false
                        live.weather = weather(4, Weather.Kind.CLEAR, 3, 2, 1, 1, night = false)
                        live.trip = null
                    } else {
                        nothing()
                        prefs.hour = "dawn"
                    }
                    "park" -> {
                        prefs.hour = if (parts[0] == "Round") "day" else "dusk"
                        live.weather = weather(4, Weather.Kind.CLEAR, 3, 2, 1, 1, night = false)
                    }
                    "empty-car" -> {
                        live.song = null
                        for (slot in Slot.APPS) prefs.slot(slot, null)
                    }
                    "warn" -> warn()
                }
            }
            "Driving" -> {
                prefs.hour = "day"
                drive()
                live.route = route()
                live.weather = weather(9, Weather.Kind.CLOUDY, 8, 8, 7, 7, night = false)
            }
            "AllRadio" -> {
                prefs.hour = "dusk"
                live.weather = weather(7, Weather.Kind.RAIN, 6, 5, 4, 4)
                live.song = Song(
                    "Late Station", "Quiet songs for the way home", "Digital radio", null, true, radio = true, app = "board.radio",
                    list = List(12) { Song.Track("$it") }, index = 2,
                )
            }
            "Warning" -> warn()
            "Fresh" -> {
                nothing()
                prefs.hour = "dawn"
            }
            "Square", "Compact" -> {
                prefs.hour = "night"
                live.clock = { time(14, 12) }
                prefs.slot(Slot.APP2, "app:" + id(Glyph.PHONE))
                prefs.slot(Slot.APP3, "folder:1")
                if (state == "drive") {
                    drive()
                    live.route = route()
                }
                if (state == "warn") warn()
                if (state == "none") nothing()
            }
            "Reverse" -> {
                if (state == "front") car(Signal.GEAR to 3, Signal.PARKING to 1, Signal.FRONT_1 to 0, Signal.FRONT_2 to 1, Signal.FRONT_3 to 2, Signal.FRONT_4 to 3)
                else car(Signal.GEAR to 1, Signal.REAR_1 to 1, Signal.REAR_2 to 0, Signal.REAR_3 to 0, Signal.REAR_4 to 2)
                page(ReversePage(home, state == "front"))
            }
            "Music" -> {
                prefs.hour = "dusk"
                page(MusicPage(home))
            }
            "Car", "Seats", "Windows", "Light", "More" -> {
                prefs.hour = if (parts[0] == "Seats") "dawn" else if (parts[0] == "Light") "" else "day"
                car(
                    Signal.VENT_LEFT to 0, Signal.VENT_RIGHT to 0, Signal.RUB_LEFT to 0, Signal.RUB_RIGHT to 1, Signal.PROGRAMME_LEFT to 0, Signal.PROGRAMME_RIGHT to 1,
                    Signal.WHEEL to 1, Signal.WARM_ITSELF to 1, Signal.COOL_ITSELF to 0, Signal.ENTRY to 0,
                    Signal.WINDOW_FL to 1, Signal.ROOF to 0, Signal.SHADE to 1, Signal.MIRRORS to 1,
                    Signal.LIGHT_COLOR to 0xFFB063, Signal.LIGHT_LEVEL to 70, Signal.LIGHT_DASH to 1, Signal.LIGHT_DOORS to 1, Signal.LIGHT_ROOF to 0, Signal.LIGHT_MUSIC to 0,
                    Signal.LIGHT_WELCOME to 1, Signal.LIGHT_OUTSIDE to 0,
                )
                for (signal in Signal.EXTRAS) car(signal to if (signal == Signal.AQS) 1 else 0)
                for (signal in Signal.entries.filter { it.kind == Signal.Kind.LOCKS || it.kind == Signal.Kind.CAMERAS }) car(signal to if (signal == Signal.LOCK_DRIVING) 1 else 0)
                car(Signal.RAIN to 1, Signal.MIRRORS_FOLD to 1, Signal.MIRRORS_TILT to 0, Signal.PLACE to 1)
                for (place in 1..2) prefs.put("seat.place.$place", "1,2,3,4,5,6,7")
                if (state == "rear") car(Signal.HEAT_RL to 1, Signal.HEAT_RR to 0, Signal.VENT_RL to 0, Signal.VENT_RR to 2)
                page(CarPage(home))
                if (parts[0] != "Car") last = { click(mapOf("Seats" to R.string.seats, "Windows" to R.string.windows, "Light" to R.string.light, "More" to R.string.more).getValue(parts[0])) }
            }
            "Climate" -> {
                if (state == "windscreen") car(Signal.AIR to 4)
                page(ClimatePage(home))
            }
            "Allow" -> {
                prefs.mayChange = false
                page(ClimatePage(home))
                page(AllowPage(home, Signal.FAN, 3f) {})
            }
            "Apps" -> {
                page(AppsPage(home))
                if (state == "none") last = { type("zzz") }
            }
            "AppMenu" -> {
                page(AppsPage(home))
                page(AppMenu(home, app(Glyph.PODCASTS)))
            }
            "Folder" -> page(FolderPage(home, 1))
            "Pick" -> {
                page(PickPage(home, Slot.APP5))
                if (state == "none") last = { type("zzz") }
            }
            "General" -> {
                prefs.startAuto = true
                prefs.resumeMusic = true
                page(GeneralPage(home))
            }
            "Places" -> page(PlacesPage(home, if (state == "go") Slot.GO else if (state == "sky") Slot.SKY else if (state == "p4") Slot.APP5 else Slot.UPPER))
            "Look" -> {
                if (state.isNotEmpty()) {
                    prefs.hour = parts[1]
                    prefs.layout = Layout.valueOf(parts[2].uppercase())
                    prefs.tint = mapOf("day" to Tint.MINT, "dusk" to Tint.BLUE)[parts[1]] ?: Tint.AMBER
                }
                page(LookPage(home))
            }
            "CarData" -> {
                answered(true)
                page(CarDataPage(home))
            }
            "CanReader" -> {
                val reader = AdayoCar()
                for (table in AdayoCar.Table.entries) for (i in 0 until table.size) {
                    if (table.isRead(i)) reader.put(table, i, table.preset(i), false)
                }
                reader.speed = 0f
                reader.volts = 13.4f
                reader.put(AdayoCar.Table.BODY, 1, 7f, true)
                reader.put(AdayoCar.Table.BODY, 11, 820f, true)
                reader.put(AdayoCar.Table.CLIMATE, 17, 22.5f, true)
                page(CanReaderPage(home, reader::snapshot))
                if (state == "comfort") last = { click(R.string.can_comfort) }
            }
            "ThisCar" -> {
                for (signal in listOf(Signal.TEMP_LEFT, Signal.FAN, Signal.COOL)) prefs.put("check.${signal.key}", "yes")
                tries()
                answered(true)
                page(ThisCarPage(home))
            }
            "CarCheck" -> {
                tries()
                for (signal in listOf(Signal.TEMP_LEFT, Signal.FAN, Signal.COOL)) prefs.put("check.${signal.key}", "yes")
                if (state == "done") for (one in CarCheckPage.tries(live.car)) prefs.put("check.${one.signal.key}", if (one.signal == Signal.HEAT_LEFT || one.signal == Signal.ROOF) "no" else "yes")
                page(CarCheckPage(home))
                if (state != "done") last = {
                    click(R.string.drivers_seat_heating)
                    car(Signal.HEAT_LEFT to 1)
                }
            }
            "Source" -> {
                prefs.obd = "bt:00:00:00:00:00:00"
                prefs.obdName = "OBDII"
                car(Signal.RUNNING to 1)
                car(
                    Signal.SPEED to 0, Signal.RPM to 820, Signal.COOLANT to 88, Signal.FUEL to 62, Signal.RUNNING to 1, Signal.OUTSIDE to 9, Signal.VOLTAGE to 14.1,
                    Signal.USE to 6.4, Signal.OIL to 94, Signal.TOTAL to 48210, source = Source.OBD,
                )
                answered(true)
                page(AdapterPage(home))
            }
            "Weather" -> {
                val page = page(WeatherPage(home))
                field(page, "find", if (state == "none") "zzz" else "Kas")
                field(
                    page, "found",
                    if (state == "none") emptyList() else listOf(
                        Forecast.Spot("Kassel", "Hesse, Germany", "51.32", "9.5"), Forecast.Spot("Kastellaun", "Rhineland-Palatinate, Germany", "50.07", "7.44"),
                        Forecast.Spot("Kastl", "Bavaria, Germany", "49.37", "11.68"),
                    ),
                )
            }
            "Profiles" -> {
                profiles()
                if (state.isNotEmpty()) prefs.profile = 1
                page(ProfilesPage(home))
                if (state == "remove") last = { click(R.string.remove_this_profile) }
            }
            "Themes" -> {
                val theme = app.themes.keep(weekend())
                if (state.isNotEmpty()) app.themes.choose(theme)
                page(ThemesPage(home))
                if (state == "remove") last = { click(R.string.remove_this_theme) }
            }
            "ThemeOpen" -> {
                app.themes.keep(weekend())
                page(ThemesPage(home))
                val text = theme("Clear morning", 1, "day", "round", "blue")
                page(ThemePage(home, text, Theme.read(text, ""), true))
            }
            "Backup", "Restore" -> {
                val page = page(BackupPage(home))
                val calendar = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 20, 18, 5, 0) }
                if (name == "Restore") page(RestorePage(home, backup(calendar.timeInMillis), true))
                last = { found(page, calendar) }
            }
            "Diagnostics" -> page(DiagnosticsPage(home))
            "Welcome" -> {
                prefs.hour = "dawn"
                page(WelcomePage(home))
            }
            "Connect" -> {
                prefs.hour = "dawn"
                answered(true)
                page(ConnectPage(home, ConnectPage.Way.entries[state.ifEmpty { "0" }.toInt()]))
            }
            "Rescue" -> {
                app.themes.choose(app.themes.keep(weekend()))
                app.rescue = true
                page(RescuePage(home))
            }
            else -> throw IllegalArgumentException("There is no board $name")
        }
        home.begin(HomePage(home))
        for (page in pages) home.open(page)
        home.redraw()
        root.post {
            last()
            home.refresh()
        }
    }

    private fun nothing() {
        val layout = prefs.layout
        prefs.store.edit().clear().putString("language", language).commit()
        prefs.layout = layout
        for (source in Source.entries) live.car.forget(source)
        live.car.hasSource = false
        live.song = null
        live.weather = null
        live.trip = null
        live.route = null
    }

    private fun warn() {
        drive()
        live.autoRuns = false
        car(Signal.WARN_OIL to 1)
    }

    /** What a car offers that has everything. */
    private fun tries() = car(Signal.VENT_LEFT to 0, Signal.WHEEL to 0, Signal.ROOF to 0, Signal.LIGHT_COLOR to 0xFFB063)

    private fun found(page: Page, calendar: Calendar) {
        val type = page.javaClass.declaredClasses.first { it.simpleName == "Found" }.declaredConstructors.first { it.parameterTypes.size == 2 }.apply { isAccessible = true }
        val file = me.ri3d.dashboard.keep.Files.file(java.io.File("/none"), true)
        val other = me.ri3d.dashboard.keep.Files.file(java.io.File("/none"), false)
        val first = backup(calendar.timeInMillis)
        calendar.set(2026, Calendar.NOVEMBER, 2, 9, 41, 0)
        val second = backup(calendar.timeInMillis)
        field(page, "found", listOf(type.newInstance(file, first), type.newInstance(other, Backup(second.at, second.profiles.take(2), emptyList(), second.weather))))
    }

    private fun field(page: Page, name: String, value: Any?) = page.javaClass.getDeclaredField(name).run {
        isAccessible = true
        set(page, value)
    }

    private fun all(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in view.childCount - 1 downTo 0) yieldAll(all(view.getChildAt(i)))
    }

    private fun click(text: Int) {
        val name = home.getString(text)
        val view = all(home.window.decorView).firstOrNull { it.isClickable && it.contentDescription?.startsWith(name) == true }
        checkNotNull(view) { "There is nothing called $name" }.performClick()
    }

    private fun type(text: String) = all(home.window.decorView).first { it is EditText }.let { (it as EditText).setText(text) }
}
