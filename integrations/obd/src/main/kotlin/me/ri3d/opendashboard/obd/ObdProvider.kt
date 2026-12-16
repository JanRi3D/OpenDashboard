package me.ri3d.opendashboard.obd

import me.ri3d.opendashboard.provider.Provider

/** Car data from an OBD-II adapter. */
class ObdProvider : Provider() {
    private val words = object : Obd.Watcher {
        override fun onState(state: Int, text: String) = state(state, text.takeIf { it.isNotEmpty() })
    }

    private val sink = object : Sink {
        override fun value(key: String, value: Any) = if (value is Boolean) set(key, value) else set(key, value as Double)

        override fun missing(key: String, reason: Int) = this@ObdProvider.missing(key, reason)

        override fun faults(codes: List<String>?) = setWarnings(
            if (codes == null) emptyList() else listOf(Warning(getString(R.string.engine_fault) + if (codes.isEmpty()) "" else codes.take(6).joinToString(prefix = ": "), critical = false)),
        )
    }

    override fun onCreate() {
        super.onCreate()
        Obd.get(this).sink = sink
    }

    override fun onWanted(wanted: Map<String, Int>) {
        val obd = Obd.get(this)
        obd.resources = resources
        obd.want(wanted)
        // Watching keeps the connection, so only while somebody looks.
        if (wanted.isEmpty()) obd.leave(words) else obd.watch(words)
    }

    override fun onDestroy() {
        super.onDestroy()
        val obd = Obd.get(this)
        obd.leave(words)
        if (obd.sink === sink) obd.sink = null
    }
}
