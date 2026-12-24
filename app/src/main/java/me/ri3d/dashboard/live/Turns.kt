package me.ri3d.dashboard.live

import android.os.Bundle
import me.ri3d.dashboard.R
import me.ri3d.dashboard.look.Icon
import me.ri3d.dashboard.page.Words

/** Reads what OpenAuto says about the next turn. The numbers are those of Android Auto. */
object Turns {
    const val SAID = "me.ri3d.openauto.NAV"

    /** Null when no way is being shown. */
    fun route(said: Bundle, words: Words): Route? {
        if (said.getString("status").let { it != "active" && it != "rerouting" }) return null
        val (icon, action) = sign(said.getInt("maneuver"), said.getInt("direction"), said.getInt("exit"), words)
        val (distance, unit) = far(said, words)
        return Route(icon, distance, unit, said.getString("road").orEmpty(), if (said.getString("status") == "rerouting") words[R.string.looking_for_a_way] else action)
    }

    fun sign(maneuver: Int, direction: Int, exit: Int, words: Words): Pair<String, String> {
        val left = direction == 1
        fun side(l: Pair<String, Int>, r: Pair<String, Int>) = (if (left) l else r).let { it.first to words[it.second] }
        return when (maneuver) {
            3 -> side(Icon.SLIGHT_LEFT to R.string.slight_left, Icon.SLIGHT_RIGHT to R.string.slight_right)
            4 -> side(Icon.TURN_LEFT to R.string.turn_left, Icon.TURN_RIGHT to R.string.turn_right)
            5 -> side(Icon.SHARP_LEFT to R.string.sharp_left, Icon.SHARP_RIGHT to R.string.sharp_right)
            6 -> side(Icon.U_TURN_LEFT to R.string.u_turn, Icon.U_TURN_RIGHT to R.string.u_turn)
            7, 8 -> side(Icon.FORK_LEFT to R.string.ramp_left, Icon.FORK_RIGHT to R.string.ramp_right)
            9 -> side(Icon.FORK_LEFT to R.string.keep_left, Icon.FORK_RIGHT to R.string.keep_right)
            10 -> Icon.MERGE to words[R.string.merge]
            11, 12, 13 -> Icon.ROUNDABOUT to if (exit > 0) words[R.string.roundabout_exit, exit] else words[R.string.roundabout]
            16, 17 -> Icon.STRAIGHT to words[R.string.take_the_ferry]
            19 -> Icon.DESTINATION to words[R.string.destination]
            else -> Icon.STRAIGHT to words[R.string.go_straight]
        }
    }

    /** The distance as the phone shows it, or as this app would when it says nothing about that. */
    private fun far(said: Bundle, words: Words): Pair<String, String> {
        val shown = said.getInt("distance") / 1000f
        val unit = when (said.getInt("unit")) {
            1 -> R.string.metres
            2, 3 -> R.string.km
            4, 5 -> R.string.mi
            6 -> R.string.ft
            7 -> R.string.yd
            else -> null
        }
        if (unit == null || shown <= 0) return words.ahead(said.getInt("meters"))
        return (if (said.getInt("unit") in 2..5 && shown < 10) words.short(shown) else words.count(shown)) to words[unit]
    }
}
