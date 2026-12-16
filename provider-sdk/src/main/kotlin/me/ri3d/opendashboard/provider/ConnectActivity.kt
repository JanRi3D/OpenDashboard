package me.ri3d.opendashboard.provider

import android.app.Activity
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Asks whether the app that opened it may use a source of this app. Android says who that is; the caller cannot.
 * The answer is given once and holds until this app's data is cleared.
 */
class ConnectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val caller = callingPackage
        val service = intent.getStringExtra(Contract.EXTRA_SERVICE)
        val info = try {
            service?.let { packageManager.getServiceInfo(ComponentName(packageName, it), PackageManager.GET_META_DATA) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        // Only a source of this app, and only for somebody who waits for the answer.
        if (caller == null || service == null || info?.metaData?.containsKey(Contract.META_DESCRIPTION) != true) {
            finish()
            return
        }
        val name = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(caller, 0))
        } catch (_: PackageManager.NameNotFoundException) {
            caller
        }
        val unit = resources.displayMetrics.density
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val edge = (24 * unit).toInt()
        column.setPadding(edge, edge / 2, edge, edge / 2)
        val description = JSONObject(resources.openRawResource(info.metaData.getInt(Contract.META_DESCRIPTION)).use { it.readBytes() }.toString(Charsets.UTF_8))
        val commands = (description.optJSONArray("commands")?.length() ?: 0) > 0
        val text = TextView(this)
        text.textSize = 18f
        text.text = getString(R.string.provider_question, name, info.loadLabel(packageManager)) + if (commands) "\n\n" + getString(R.string.provider_commands) else ""
        column.addView(text)
        val row = LinearLayout(this)
        row.gravity = Gravity.END
        row.setPadding(0, edge, 0, 0)
        row.addView(button(R.string.provider_deny) { finish() })
        row.addView(button(R.string.provider_allow) {
            // Whoever asked opens the settings of the source next, if it has any. Opened from here, they would stand
            // between the answer and the one waiting for it, and the user may not come back the way they went.
            if (Callers(this).allow(service, caller)) setResult(RESULT_OK)
            finish()
        })
        column.addView(row)
        setContentView(column)
    }

    private fun button(label: Int, tapped: () -> Unit): Button {
        val b = Button(this)
        b.setText(label)
        b.textSize = 18f
        b.minHeight = (56 * resources.displayMetrics.density).toInt()
        // Nothing drawn over this window can trick a finger into the answer.
        b.filterTouchesWhenObscured = true
        b.setOnClickListener { tapped() }
        return b
    }
}
