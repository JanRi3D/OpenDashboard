package me.ri3d.dashboard

import android.content.SharedPreferences
import java.lang.reflect.Proxy

/** Settings that live as long as a test. Android's own cannot be used without Android. */
fun memory(values: MutableMap<String, Any?> = HashMap()): SharedPreferences {
    lateinit var editor: SharedPreferences.Editor
    editor = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
        when {
            method.name.startsWith("put") -> editor.also { values[args[0] as String] = args[1] }
            method.name == "remove" -> editor.also { values -= args[0] as String }
            method.name == "commit" -> true
            else -> null
        }
    } as SharedPreferences.Editor
    return Proxy.newProxyInstance(SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
        when {
            method.name == "edit" -> editor
            method.name == "getAll" -> values
            method.name == "contains" -> args[0] in values
            method.name.startsWith("get") -> values[args[0] as String] ?: args[1]
            else -> null
        }
    } as SharedPreferences
}
