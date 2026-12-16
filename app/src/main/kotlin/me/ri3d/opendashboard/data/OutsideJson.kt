package me.ri3d.opendashboard.data

import org.json.JSONException

/**
 * For JSON that somebody else has written. Android's reader calls itself for every level of brackets, so a few
 * thousand of them would end the launcher with an error that nobody expects from a reader; here it becomes one that
 * everybody does.
 */
inline fun <T> outsideJson(read: () -> T): T = try {
    read()
} catch (_: StackOverflowError) {
    throw JSONException("It is nested too deeply")
}
