package me.ri3d.opendashboard.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import me.ri3d.opendashboard.platform.writeSafely
import java.io.File
import java.util.Locale

/**
 * The last resort: every app can still be opened and the theme inside the app restored. It has an icon of its own
 * and uses nothing of the launcher, neither the engine nor its data, so it works when they do not.
 */
class RescueActivity : Activity() {
    private val german = Locale.getDefault().language == "de"

    private fun t(en: String, de: String) = if (german) de else en

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val unit = resources.displayMetrics.density
        val pad = (16 * unit).toInt()
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(pad, pad, pad, pad)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        scroll.fitsSystemWindows = true
        scroll.addView(list)
        setContentView(scroll)

        text(list, t("OpenDashboard rescue", "OpenDashboard-Rettung"), 24f)
        text(
            list,
            t(
                "The home screen did not start, or you opened this on purpose. Your apps are below.",
                "Der Startbildschirm ist nicht gestartet, oder du hast dies selbst geöffnet. Deine Apps stehen unten.",
            ),
            16f,
        )
        button(list, t("Use the built-in theme and start again", "Mitgeliefertes Theme verwenden und neu starten")) { restore() }
        button(list, t("Try again without changes", "Ohne Änderung neu versuchen")) { restart() }
        button(list, t("Android settings", "Android-Einstellungen")) { open(Intent(Settings.ACTION_SETTINGS)) }

        val problem = listOf("crash.txt", "problem.txt").map { File(filesDir, it) }.filter { it.isFile }.maxByOrNull { it.lastModified() }
        if (problem != null) text(list, t("What went wrong last: ", "Was zuletzt schiefging: ") + problem.readLines().drop(2).take(3).joinToString(" "), 13f)

        text(list, t("All apps", "Alle Apps"), 20f)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0).map { it.loadLabel(packageManager).toString() to it.activityInfo }
        for ((label, info) in apps.sortedBy { it.first.lowercase() }) {
            if (info.packageName == packageName) continue
            button(list, label) {
                open(Intent(intent).setComponent(ComponentName(info.packageName, info.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun text(into: LinearLayout, value: String, size: Float) {
        val v = TextView(this)
        v.text = value
        v.textSize = size
        v.setTextColor(Color.WHITE)
        v.setPadding(0, 12, 0, 12)
        into.addView(v)
    }

    private fun button(into: LinearLayout, label: String, action: () -> Unit) {
        val b = Button(this)
        b.text = label
        b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        b.setOnClickListener { action() }
        into.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (60 * resources.displayMetrics.density).toInt()))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /** The themes and settings of the user stay; only the choice of the theme and the count of failures go. */
    private fun restore() {
        File(filesDir, "start.json").writeSafely("{}".toByteArray())
        File(filesDir, "start.json.old").delete()
        restart()
    }

    private fun restart() {
        open(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        // A fresh process is the point: whatever the old one had loaded is suspect.
        Process.killProcess(Process.myPid())
    }
}
