package me.ri3d.dashboard.page.settings

import android.os.Handler
import android.os.Looper
import me.ri3d.dashboard.HomeActivity
import me.ri3d.dashboard.R
import me.ri3d.dashboard.live.AdayoCar.Snapshot
import me.ri3d.dashboard.live.AdayoCar.Table
import me.ri3d.dashboard.live.fieldName
import me.ri3d.dashboard.look.Box
import me.ri3d.dashboard.look.FILL
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.look.Label
import me.ri3d.dashboard.look.Place
import me.ri3d.dashboard.look.Stack
import me.ri3d.dashboard.look.Weight
import me.ri3d.dashboard.look.area
import me.ri3d.dashboard.look.box
import me.ri3d.dashboard.look.pad
import me.ri3d.dashboard.look.plate
import me.ri3d.dashboard.look.row
import me.ri3d.dashboard.look.size
import me.ri3d.dashboard.look.tap
import me.ri3d.dashboard.look.text
import me.ri3d.dashboard.page.live
import me.ri3d.dashboard.page.scroll

/** The service cache, including fields without a verified conversion for the dashboard. */
class CanReaderPage(home: HomeActivity, private val read: (Table) -> Snapshot) : SettingsPage(home, Section.CAR) {
    override val title get() = s(R.string.can_reader)
    private var table = Table.BODY
    private var current = read(table)
    private var changesOnly = false
    private val changes = mutableSetOf<Int>()
    private val main = Handler(Looper.getMainLooper())

    // Raw fields can change without changing a single dashboard signal. Sample the copy, never the service.
    private val refresh = object : Runnable {
        override fun run() {
            if (home.top === this@CanReaderPage && home.hasWindowFocus() && !live.car.moves) {
                val next = read(table)
                if (!next.available || !current.available || next.session != current.session) changes.clear()
                else for (i in next.values.indices) if (table.isRead(i) && next.changedSince(current, i)) changes += i
                current = next
                live.changed()
            }
            main.postDelayed(this, 500)
        }
    }

    override fun opened() {
        main.postDelayed(refresh, 500)
    }

    override fun closed() = main.removeCallbacks(refresh)

    override fun shape() = listOf(table, current.available, changesOnly, if (changesOnly) changes.size else 0, live.car.moves)

    override fun Stack.actions() {
        if (!live.car.moves) action(s(if (changesOnly) R.string.can_all else R.string.can_changes), Icon.PULSE, changesOnly) {
            changesOnly = !changesOnly
            live.changed()
        }
        action(s(R.string.back), Icon.BACK) { home.back() }
    }

    override fun Box.content() {
        if (live.car.moves) {
            text(s(R.string.only_while_standing), 28, place = Place(left = from, top = 140))
            return
        }
        val width = if (wide) 396 else 246
        scroll(Place(left = from, top = 108, bottom = 0, w = width)) {
            for ((group, label) in GROUPS) row(Place(w = FILL, h = 70, bottom = 6), 12) {
                val active = table == group
                val ink = if (active) kit.colors.ground else kit.colors.text
                plate(kit, if (active) kit.colors.text else kit.colors.ground, 16)
                pad(kit, if (wide) 22 else 14)
                text(s(label), 24, Weight.SEMI, ink, place = size(grow = 1)).shrinks()
                text((0 until group.size).count(group::isRead).toString(), 22, Weight.MEDIUM, if (active) ink else kit.colors.muted).even()
                isSelected = active
                tap(s(label)) {
                    if (table != group) {
                        table = group
                        changes.clear()
                        current = read(group)
                        changesOnly = false
                        live.changed()
                    }
                }
            }
        }
        val left = from + width + if (wide) 56 else 26
        val fields = (0 until table.size).filter { table.isRead(it) && (!changesOnly || it in changes) }
        val count = words.count(R.plurals.can_fields, fields.size)
        text("${table.name} · $count", 23, Weight.SEMI, kit.look.main, place = Place(left = left, top = 110, right = edge)).shrinks()
        text("", 21, Weight.MEDIUM, kit.colors.muted, place = Place(left = left, top = 144, right = edge)).shrinks().live {
            text = s(when {
                !current.available -> R.string.can_unavailable
                !current.received -> R.string.can_defaults
                else -> R.string.can_live
            })
        }
        if (!current.available) return
        scroll(Place(left = left, right = edge, top = 188, bottom = 0)) {
            if (fields.isEmpty()) note(s(R.string.can_unchanged))
            if (table == Table.BODY && !changesOnly) {
                field(null, s(R.string.can_speed)) { current.speed?.let { words.short(it) + " km/h" } ?: "–" }
                field(null, s(R.string.battery_12)) { current.volts.takeIf { it in 6f..18f }?.let { words.decimal(it) + " V" } ?: "–" }
            }
            for (i in fields) field(i, table.fieldName(i, words.locale.language == "de")) { current.text(i) }
            box(size(h = 24))
        }
    }

    private fun Stack.field(number: Int?, name: String, value: () -> String) = box(size(w = FILL, h = 64)) {
        area(kit.colors.edge, Place(left = 0, top = 0, right = 0, h = 1))
        row(Place(left = 0, right = 0, top = 0, bottom = 0), 16) {
            text(number?.toString() ?: "", 21, Weight.MEDIUM, kit.colors.muted, place = size(w = 42)).even()
            text(name, 23, Weight.MEDIUM, line = 27, lines = 2, place = size(grow = 1)).shrinks()
            text("", 26, Weight.SEMI, place = size(w = if (wide) 198 else 142), side = Label.Side.END).even().shrinks().live {
                text = value()
                color = if (number in changes) kit.look.main else kit.colors.text
            }
        }
    }

    private companion object {
        val GROUPS = listOf(
            Table.BODY to R.string.can_body, Table.CLIMATE to R.string.climate, Table.COMFORT to R.string.can_comfort,
            Table.TYRES to R.string.tyres, Table.PARKING to R.string.can_parking, Table.HAS to R.string.can_equipment,
            Table.AVM to R.string.can_cameras,
        )
    }
}
