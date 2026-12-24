package me.ri3d.dashboard.page.settings

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.keep.Log
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.column
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.put
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.page.Field
import me.ri3d.dashboard.page.button
import me.ri3d.dashboard.page.part

/** Which adapter to read: one that is paired with this device, or one with a Wi-Fi of its own. */
class AdaptersPage(home: HomeActivity) : SettingsPage(home, Section.CAR) {
    override val title get() = s(R.string.find_the_adapter)
    private var address = prefs.obd.removePrefix("ip:").takeIf { prefs.obd.startsWith("ip:") } ?: USUAL
    private var allowed = Build.VERSION.SDK_INT < 31

    override fun Stack.actions() {
        action(s(R.string.back_to_all_sources), Icon.BACK) { home.back() }
    }

    override fun opened() {
        if (Build.VERSION.SDK_INT >= 31) home.permit(Manifest.permission.BLUETOOTH_CONNECT) {
            allowed = it
            live.changed()
        }
    }

    /** Names and addresses of all paired devices, those that sound like an adapter first. */
    @SuppressLint("MissingPermission")
    private fun paired(): List<Pair<String, String>>? {
        if (!allowed) return null
        return try {
            @Suppress("DEPRECATION")
            val bluetooth = BluetoothAdapter.getDefaultAdapter()?.takeIf { it.isEnabled } ?: return null
            bluetooth.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address }.sortedBy { (name, _) -> if (HINTS.any { it in name.lowercase() }) 0 else 1 }
        } catch (e: RuntimeException) {
            Log.write("OBD", "Cannot list the paired devices", e)
            null
        }
    }

    override fun Box.content() = columns(
        Column(1f) {
            head(s(R.string.paired_with_this_device))
            part(size(w = FILL), ::paired) {
                column(size(w = FILL)) {
                    val found = paired()
                    if (found == null) note(s(if (allowed) R.string.bluetooth_is_off else R.string.android_does_not_allow_it), top = 6, bottom = 14)
                    else if (found.isEmpty()) note(s(R.string.nothing_is_paired), top = 6, bottom = 14)
                    for ((name, place) in found.orEmpty()) option(name, place, { prefs.obd == "bt:$place" }) { use("bt:$place", name) }
                }
            }
            more(s(R.string.pair_another), s(R.string.in_androids_settings)) { home.start(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        },
        Column(1f) {
            head(s(R.string.through_wifi))
            box(size(w = FILL, h = 72)) {
                plate(kit, kit.colors.ground, 18, kit.colors.edge)
                put(Field(kit, 25, USUAL, address, 60) { address = it.trim() }, Place(left = 26, right = 26, top = 0, bottom = 0))
            }
            button(s(R.string.use_this_address), 25, Place(top = 12, w = FILL, h = 72), 18, kit.colors.text, kit.colors.ground) {
                val (host, port) = parts(address.ifEmpty { USUAL }) ?: return@button home.hint(R.string.not_an_address)
                use("ip:$host:$port", s(R.string.wifi_adapter))
            }
            note(s(R.string.about_the_address), top = 18, bottom = 18)
            more(s(R.string.wifi_settings), s(R.string.in_androids_settings)) { home.start(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        },
        Column(1f) {
            head(s(R.string.good_to_know))
            note(s(R.string.about_adapters), 23, 32, 6, kit.colors.text)
            note(s(R.string.about_pairing_code), 23, 32, 18, kit.colors.text)
        },
    )

    private fun use(adapter: String, name: String) {
        prefs.obd = adapter
        prefs.obdName = name
        home.app.sources.look()
        home.swap(AdapterPage(home))
    }

    companion object {
        /** Almost all adapters with Wi-Fi answer here. */
        const val USUAL = "192.168.0.10:35000"
        private val HINTS = listOf("obd", "elm", "vlink", "v-link", "vgate", "icar", "konnwei", "carista", "veepeak", "obdlink")

        fun parts(address: String): Pair<String, Int>? {
            val host = address.substringBefore(':').trim()
            val port = if (':' in address) address.substringAfter(':').trim().toIntOrNull() else 35000
            if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' } || port == null || port !in 1..65535) return null
            return host to port
        }
    }
}
