package me.ri3d.dashboard.page

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.live.Apps
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.grid
import me.ri3d.dashboard.look.text

/**
 * Links to something inside an app: a route, a contact, a playlist. Apps offer them to home screens as shortcuts. Newer
 * apps hand over a shortcut that only Android can start; it is kept as an intent of our own with its number.
 */
object Links {
    private const val PINNED = "me.ri3d.dashboard.PINNED"

    /** Lets the user choose an app and then something in it. [then] gets what the place has to hold. */
    fun ask(home: HomeActivity, then: (String) -> Unit) = home.open(LinksPage(home, then))

    fun start(home: HomeActivity, intent: Intent) {
        if (intent.action != PINNED || Build.VERSION.SDK_INT < 25) {
            home.start(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        try {
            val launcher = home.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            launcher.startShortcut(intent.getStringExtra("package")!!, intent.getStringExtra("id")!!, null, null, Process.myUserHandle())
        } catch (e: RuntimeException) {
            Log.write("Links", "Android cannot start $intent", e)
            home.hint(R.string.nothing_opens_this)
        }
    }

    /** The apps that offer something, by the activity that lets the user choose. */
    fun offers(home: HomeActivity): List<Pair<Apps.App, ComponentName>> = try {
        home.packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0).mapNotNull { found ->
            val name = ComponentName(found.activityInfo.packageName, found.activityInfo.name)
            val label = found.loadLabel(home.packageManager).toString()
            home.app.apps.ofPackage(name.packageName)?.let { Apps.App(name.flattenToShortString(), label, it.packageName, null, it.system) to name }
        }.sortedBy { it.first.label.lowercase() }
    } catch (e: RuntimeException) {
        Log.write("Links", "Cannot list what the apps offer", e)
        emptyList()
    }

    /** Keeps what the app has answered. Returns null when it has given nothing that could be used. */
    @SuppressLint("NewApi")
    fun keep(home: HomeActivity, answer: Intent, packageName: String): String? {
        val things = home.app.things
        if (Build.VERSION.SDK_INT >= 26) {
            val launcher = home.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val request = launcher.getPinItemRequest(answer)
            val shortcut = request?.shortcutInfo
            if (request != null && shortcut != null && request.isValid && request.accept()) {
                val intent = Intent(PINNED).putExtra("package", shortcut.`package`).putExtra("id", shortcut.id)
                val picture = try {
                    launcher.getShortcutIconDrawable(shortcut, home.resources.displayMetrics.densityDpi)
                } catch (e: SecurityException) {
                    // Only the home screen in use may see the picture of a shortcut.
                    null
                }
                return "link:" + things.keepLink((shortcut.shortLabel ?: shortcut.id).toString(), intent, shortcut.`package`, picture?.let(::bitmap))
            }
        }
        @Suppress("DEPRECATION")
        val intent = answer.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) ?: return null
        @Suppress("DEPRECATION")
        val name = answer.getStringExtra(Intent.EXTRA_SHORTCUT_NAME) ?: return null
        return "link:" + things.keepLink(name, intent, packageName, picture(home, answer))
    }

    /** The other app only tells the name of its picture. */
    @SuppressLint("DiscouragedApi")
    @Suppress("DEPRECATION")
    private fun picture(home: HomeActivity, answer: Intent): Bitmap? {
        answer.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON)?.let { return it }
        val from = answer.getParcelableExtra<Intent.ShortcutIconResource>(Intent.EXTRA_SHORTCUT_ICON_RESOURCE) ?: return null
        return try {
            val resources = home.packageManager.getResourcesForApplication(from.packageName)
            resources.getDrawable(resources.getIdentifier(from.resourceName, null, null))?.let(::bitmap)
        } catch (e: Exception) {
            Log.write("Links", "No picture ${from.resourceName}", e)
            null
        }
    }

    private fun bitmap(drawable: Drawable): Bitmap {
        val out = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, out.width, out.height)
        drawable.draw(Canvas(out))
        return out
    }
}

private class LinksPage(home: HomeActivity, private val then: (String) -> Unit) : Dialog(home) {
    override fun Box.build() = window(1160, 560) {
        text(s(R.string.which_app), 40, Weight.SEMI, line = 48, place = Place(left = 42, right = 280, top = 36)).shrinks()
        button(s(R.string.cancel), 24, Place(right = 42, top = 28, w = 200, h = 64), 18, kit.colors.ground, kit.colors.text, kit.colors.edge) { home.close(this@LinksPage) }
        val offers = Links.offers(home)
        scroll(Place(left = 42, right = 42, top = 112, bottom = 0)) {
            if (offers.isEmpty()) text(s(R.string.no_app_offers_this), 26, Weight.REGULAR, kit.colors.muted, 36, Place(top = 12, w = FILL), lines = 3)
            grid(((minOf(1160f, kit.screen.w - 48) - 84) / 200).toInt(), 12, 8) {
                for ((app, component) in offers) app(this@LinksPage, app, 158, 9, 100, 26, 54, 12) {
                    val asked = home.ask(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(component)) { answer ->
                        val key = answer?.let { Links.keep(home, it, app.packageName) }
                        if (answer != null && key == null) home.hint(R.string.nothing_opens_this)
                        if (key != null) {
                            home.close(this@LinksPage)
                            then(key)
                        }
                    }
                    if (!asked) home.hint(R.string.nothing_opens_this)
                }
            }
        }
    }
}
