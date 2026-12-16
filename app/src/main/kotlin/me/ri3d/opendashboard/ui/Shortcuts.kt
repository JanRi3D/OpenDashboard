package me.ri3d.opendashboard.ui

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import me.ri3d.opendashboard.data.Profile

/**
 * Things inside other apps that those apps offer as shortcuts: a route home, a playlist, a contact. This is the way
 * that exists since the first Android: an app has a screen that answers with a name, a picture and an intent.
 */
object Shortcuts {
    const val CREATE = 43

    /** A screen that makes shortcuts. */
    class Maker(val label: String, val app: String, val component: String)

    /** Reads the package list; not for the main thread. */
    fun makers(context: Context): List<Maker> {
        val packages = context.packageManager
        return packages.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0)
            .filter { it.activityInfo.exported && it.activityInfo.permission == null && it.activityInfo.packageName != context.packageName }
            .map {
                val a = it.activityInfo
                Maker(it.loadLabel(packages).toString(), a.applicationInfo.loadLabel(packages).toString(), ComponentName(a.packageName, a.name).flattenToString())
            }
            .sortedBy { it.app.lowercase() + it.label.lowercase() }
    }

    fun ask(activity: Activity, component: String): Boolean = try {
        @Suppress("DEPRECATION")
        activity.startActivityForResult(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(ComponentName.unflattenFromString(component)), CREATE)
        true
    } catch (_: Exception) {
        false
    }

    /** What an app answered. */
    class Answer(val label: String, val intent: String, val icon: Bitmap?)

    /** Null if it answered with something that cannot be kept, or may not be opened from here. */
    fun read(context: Context, data: Intent): Answer? = try {
        if (Build.VERSION.SDK_INT >= 26) Pinned.read(context, data) ?: plain(context, data) else plain(context, data)
    } catch (_: Exception) {
        // The content comes from another app and can be anything.
        null
    }

    private fun plain(context: Context, data: Intent): Answer? {
        @Suppress("DEPRECATION")
        val intent = data.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT)
        val label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME).orEmpty().trim().take(80)
        return if (intent == null || !allowed(context, intent)) null else Answer(label, intent.toUri(Intent.URI_INTENT_SCHEME), icon(context, data))
    }

    @SuppressLint("DiscouragedApi") // The other app names its picture; there is no number to go by.
    @Suppress("DEPRECATION")
    private fun icon(context: Context, data: Intent): Bitmap? {
        data.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON)?.let { return it }
        val named = data.getParcelableExtra<Intent.ShortcutIconResource>(Intent.EXTRA_SHORTCUT_ICON_RESOURCE) ?: return null
        val resources = context.packageManager.getResourcesForApplication(named.packageName)
        return draw(resources.getDrawable(resources.getIdentifier(named.resourceName, null, null)) ?: return null)
    }

    private fun draw(drawable: Drawable): Bitmap {
        val side = 192
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, side, side)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    fun open(activity: Activity, shortcut: Profile.Shortcut): Boolean = try {
        if (shortcut.intent.startsWith(PINNED)) {
            Build.VERSION.SDK_INT >= 26 && Pinned.open(activity, shortcut.intent.substring(PINNED.length))
        } else {
            openPlain(activity, shortcut)
        }
    } catch (_: Exception) {
        false
    }

    private fun openPlain(activity: Activity, shortcut: Profile.Shortcut): Boolean {
        val intent = Intent.parseUri(shortcut.intent, Intent.URI_INTENT_SCHEME)
        if (!allowed(activity, intent)) return false
        activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Tells Android which shortcuts are still in use. It forgets the others, and knows none after a backup was restored. */
    fun keep(context: Context, shortcuts: Collection<Profile.Shortcut>) {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            Pinned.keep(context, shortcuts.map { it.intent }.filter { it.startsWith(PINNED) }.map { it.substring(PINNED.length) })
        } catch (_: RuntimeException) {
            // Only the home app may do this, and only while the user is signed in.
        }
    }

    private const val PINNED = "pinned:"

    /**
     * Since Android 8 an app may keep the shortcut to itself and only hand out its number. Android lets the home app,
     * and no other, open it. In a class of its own: these types do not exist on older Android.
     */
    @TargetApi(26)
    private object Pinned {
        fun read(context: Context, data: Intent): Answer? {
            val apps = context.getSystemService(LauncherApps::class.java) ?: return null
            val request = apps.getPinItemRequest(data)?.takeIf { it.isValid && it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT } ?: return null
            val info = request.shortcutInfo ?: return null
            val icon = apps.getShortcutIconDrawable(info, 0)?.let { draw(it) }
            if (!request.accept()) return null
            return Answer(info.shortLabel?.toString().orEmpty().take(80), PINNED + info.`package` + "/" + info.id, icon)
        }

        fun keep(context: Context, names: List<String>) {
            val apps = context.getSystemService(LauncherApps::class.java) ?: return
            if (!apps.hasShortcutHostPermission()) return
            val me = Process.myUserHandle()
            val wanted = names.groupBy({ it.substringBefore('/') }, { it.substringAfter('/') })
            val known = apps.getShortcuts(LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), me).orEmpty()
            for (app in wanted.keys + known.map { it.`package` }) apps.pinShortcuts(app, wanted[app].orEmpty(), me)
        }

        fun open(activity: Activity, name: String): Boolean {
            val apps = activity.getSystemService(LauncherApps::class.java) ?: return false
            apps.startShortcut(name.substringBefore('/'), name.substringAfter('/'), null, null, Process.myUserHandle())
            return true
        }
    }

    /**
     * The launcher opens this in its own name, so another app, or a backup file, must not be able to reach through
     * it what it could not open itself: nothing of the launcher's own, nothing that is not open to everyone, and no
     * files handed on along the way.
     */
    @SuppressLint("InlinedApi") // Older versions do not know these flags and cannot set them.
    private fun allowed(context: Context, intent: Intent): Boolean {
        val grants = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        if (intent.flags and grants != 0 || intent.selector != null) return false
        val target = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?: context.packageManager.resolveActivity(intent, 0)?.activityInfo ?: return false
        return target.exported && target.packageName != context.packageName && target.permission == null
    }
}
