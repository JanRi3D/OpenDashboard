package me.ri3d.opendashboard.obd

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

/** The way to an adapter. */
class Link(val input: InputStream, val output: OutputStream, private val socket: Closeable) : Closeable {
    override fun close() = try {
        socket.close()
    } catch (_: IOException) {
        // Gone already.
    }
}

/** Which adapter the user chose. */
class Choice(val bluetooth: String?, val name: String, val host: String, val port: Int) {
    companion object {
        /** What most Wi-Fi adapters use. Not a standard, so both can be changed. */
        const val HOST = "192.168.0.10"
        const val PORT = 35_000

        private fun store(context: Context) = context.getSharedPreferences("adapter", Context.MODE_PRIVATE)

        fun load(context: Context): Choice? {
            val s = store(context)
            val device = s.getString("bluetooth", null)
            val host = s.getString("host", null)
            if (device == null && host == null) return null
            return Choice(device, s.getString("name", null) ?: "", host ?: "", s.getInt("port", PORT))
        }

        fun save(context: Context, choice: Choice) {
            val e = store(context).edit().clear().putString("name", choice.name)
            if (choice.bluetooth != null) e.putString("bluetooth", choice.bluetooth) else e.putString("host", choice.host).putInt("port", choice.port)
            e.apply()
        }
    }
}

object Links {
    /** The service every adapter that behaves like a serial cable announces. */
    private val SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @Suppress("DEPRECATION")
    fun bluetooth(context: Context): BluetoothAdapter? = if (Build.VERSION.SDK_INT >= 18) Manager.adapter(context) else BluetoothAdapter.getDefaultAdapter()

    @TargetApi(18)
    private object Manager {
        fun adapter(context: Context): BluetoothAdapter? = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    /** Before Android 12 the permission is given when the app is installed. */
    fun mayUseBluetooth(context: Context): Boolean = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Devices the user has paired in Android's settings. */
    @SuppressLint("MissingPermission")
    fun paired(context: Context): List<BluetoothDevice> = try {
        if (mayUseBluetooth(context)) bluetooth(context)?.bondedDevices?.sortedBy { it.name ?: it.address } ?: emptyList() else emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }

    /** Can take many seconds. [keep] gets the socket before that, so that it can be closed from outside. */
    fun open(context: Context, choice: Choice, keep: (Closeable) -> Unit): Link =
        if (choice.bluetooth != null) bluetooth(context, choice.bluetooth, keep) else network(context, choice.host, choice.port, keep)

    @SuppressLint("MissingPermission")
    private fun bluetooth(context: Context, address: String, keep: (Closeable) -> Unit): Link {
        val device = (bluetooth(context) ?: throw IOException("No Bluetooth")).getRemoteDevice(address)
        // Some copies of the adapter only accept a connection without encryption.
        var failure: IOException? = null
        for (secure in listOf(true, false)) {
            val socket = if (secure) device.createRfcommSocketToServiceRecord(SERIAL) else device.createInsecureRfcommSocketToServiceRecord(SERIAL)
            keep(socket)
            try {
                socket.connect()
                return Link(socket.inputStream, socket.outputStream, socket)
            } catch (e: IOException) {
                failure = e
                try {
                    socket.close()
                } catch (_: IOException) {
                    // It never was open.
                }
            }
        }
        throw failure!!
    }

    private fun network(context: Context, host: String, port: Int, keep: (Closeable) -> Unit): Link {
        var failure: IOException? = null
        // The adapter's Wi-Fi leads nowhere else, so Android may send everything over the mobile network unless told.
        val ways: List<() -> Socket> = (if (Build.VERSION.SDK_INT >= 21) Wifi.sockets(context) else emptyList()) + { Socket() }
        for (way in ways) {
            val socket = way()
            keep(Closeable { socket.close() })
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, port), 5_000)
                return Link(socket.getInputStream(), socket.getOutputStream(), Closeable { socket.close() })
            } catch (e: IOException) {
                failure = e
                socket.close()
            }
        }
        throw failure!!
    }

    @TargetApi(21)
    private object Wifi {
        @Suppress("DEPRECATION")
        fun sockets(context: Context): List<() -> Socket> {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return emptyList()
            return manager.allNetworks.filter { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }.map { n -> { n.socketFactory.createSocket() } }
        }
    }
}
