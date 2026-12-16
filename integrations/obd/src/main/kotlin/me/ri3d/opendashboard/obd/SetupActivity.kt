package me.ri3d.opendashboard.obd

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import me.ri3d.opendashboard.provider.Contract
import me.ri3d.opendashboard.provider.Language

/** Which adapter, and the permissions. While it is open, the connection is tried, so that its state can be seen here. */
open class SetupActivity : Activity(), Obd.Watcher {
    /** Whoever only wants the speed from the position need not read about adapters. */
    protected open val adapter = true
    private lateinit var column: LinearLayout
    private var status: TextView? = null
    private var words = ""
    private var translated: Resources? = null

    override fun getResources(): Resources = translated ?: super.getResources()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        translated = Language.resources(this, intent.getStringExtra(Contract.EXTRA_LANGUAGE))
        setTitle(if (adapter) R.string.obd_name else R.string.gps_name)
        column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(32), dp(16), dp(32), dp(32))
        val scroll = ScrollView(this)
        // Since Android 15 a window lies behind the bars and the keyboard, and has to keep clear of them itself.
        if (Build.VERSION.SDK_INT >= 30) Edges.keepClear(scroll) else scroll.fitsSystemWindows = true
        scroll.addView(column)
        setContentView(scroll)
    }

    override fun onStart() {
        super.onStart()
        fill()
        if (!adapter) return
        val obd = Obd.get(this)
        obd.resources = resources
        obd.watch(this)
    }

    override fun onStop() {
        super.onStop()
        Obd.get(this).leave(this)
    }

    override fun onState(state: Int, text: String) {
        words = text
        status?.text = text
    }

    private fun fill() {
        column.removeAllViews()
        if (adapter) adapter()
        position()
    }

    @SuppressLint("MissingPermission") // Without the permission there are no devices.
    private fun adapter() {
        heading(R.string.setup_adapter)
        val choice = Choice.load(this)
        if (choice != null) text(getString(R.string.setup_chosen, choice.name))
        status = if (choice != null) text(words, large = true) else null
        text(getString(R.string.setup_help))
        val bluetooth = Links.bluetooth(this)
        if (bluetooth != null) {
            if (!Links.mayUseBluetooth(this)) {
                button(R.string.setup_allow_bluetooth) { if (Build.VERSION.SDK_INT >= 31) ask(Manifest.permission.BLUETOOTH_CONNECT) }
            } else {
                val devices = Links.paired(this)
                for (d in devices) {
                    val name = d.name ?: d.address
                    button("$name\n${d.address}") { use(Choice(d.address, name, "", 0)) }
                }
                if (devices.isEmpty()) text(getString(R.string.setup_none))
                button(R.string.setup_bluetooth) { open(Settings.ACTION_BLUETOOTH_SETTINGS) }
            }
        }
        heading(R.string.setup_wifi)
        val host = field(R.string.setup_address, choice?.host?.ifEmpty { null } ?: Choice.HOST, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val port = field(R.string.setup_port, (choice?.port?.takeIf { it > 0 } ?: Choice.PORT).toString(), InputType.TYPE_CLASS_NUMBER)
        button(R.string.setup_use) {
            val h = host.text.toString().trim()
            val p = port.text.toString().toIntOrNull() ?: 0
            val wrong = if (!ADDRESS.matches(h)) host else if (p !in 1..65_535) port else null
            if (wrong != null) wrong.error = getString(R.string.setup_wrong) else use(Choice(null, "$h:$p", h, p))
        }
        text(getString(R.string.setup_unplug))
    }

    private fun position() {
        heading(R.string.setup_position)
        text(getString(R.string.gps_about))
        if (GpsProvider.mayLocate(this)) {
            text(getString(R.string.setup_position_allowed))
        } else {
            // Android wants both to be asked for, and lets the user choose the exact one.
            button(R.string.setup_allow_position) { ask(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION) }
        }
    }

    private fun use(choice: Choice) {
        Choice.save(this, choice)
        Obd.get(this).again()
        fill()
    }

    private fun ask(vararg permissions: String) {
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(permissions, 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            Obd.get(this).again()
            GpsProvider.running?.begin()
        } else if (grantResults.isNotEmpty() && Build.VERSION.SDK_INT >= 23 && permissions.none { shouldShowRequestPermissionRationale(it) }) {
            // Android no longer asks. The app's own page there is the only way left.
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
            } catch (_: ActivityNotFoundException) {
                // A device without that page.
            }
        }
        fill()
    }

    private fun open(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: ActivityNotFoundException) {
            // Some head units have no such page; they pair in a menu of their own.
        }
    }

    // ---------------------------------------------------------------- the page

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun add(v: View, above: Int) = column.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(above) })

    private fun text(words: String, large: Boolean = false): TextView = TextView(this).apply {
        text = words
        setTextColor(INK)
        textSize = if (large) 22f else 16f
        add(this, 8)
    }

    private fun heading(words: Int) = TextView(this).apply {
        setText(words)
        setTextColor(Color.WHITE)
        textSize = 26f
        add(this, 24)
    }

    private fun button(words: Int, tapped: () -> Unit) = button(getString(words), tapped)

    private fun button(words: String, tapped: () -> Unit) = Button(this).apply {
        text = words
        textSize = 18f
        plain()
        minHeight = dp(64)
        setOnClickListener { tapped() }
        add(this, 8)
    }

    /** Names of devices are not to be shouted. */
    private fun Button.plain() {
        transformationMethod = null
    }

    private fun field(words: Int, value: String, type: Int): EditText {
        text(getString(words))
        return EditText(this).apply {
            inputType = type
            setText(value)
            textSize = 20f
            setSelectAllOnFocus(true)
            minHeight = dp(56)
            contentDescription = getString(words)
            add(this, 0)
        }
    }

    @TargetApi(30)
    private object Edges {
        fun keepClear(view: View) = view.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }
    }

    private companion object {
        /** Newer versions of Android write too faintly for a car. */
        const val INK = 0xFFC8CCD0.toInt()

        /** Four numbers. Adapters have no names, and Android can take a minute to find out that a mistyped one has none. */
        val ADDRESS = "(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])".let { Regex("$it(\\.$it){3}") }
    }
}

/** The page the source "speed from the position" opens. */
class PositionActivity : SetupActivity() {
    override val adapter = false
}
