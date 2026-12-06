package id.distrosaja.pos

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.IOException
import java.util.UUID

/**
 * Bluetooth classic (SPP) thermal printer access.
 *
 * The connection is opened only for the duration of one print job
 * and closed right after — the socket is never held open.
 *
 * Callers must hold the runtime permissions first
 * (BLUETOOTH_SCAN + BLUETOOTH_CONNECT on Android 12+, or
 * ACCESS_FINE_LOCATION on older versions for discovery); without
 * them Android throws SecurityException, which this class lets
 * through so the UI can explain it.
 */
class BluetoothPrinter(private val context: Context) {

    data class Device(val name: String, val address: String)

    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var discoveryReceiver: BroadcastReceiver? = null

    fun isSupported(): Boolean = adapter != null

    fun isEnabled(): Boolean = adapter?.isEnabled == true

    /** Devices already paired with this phone/tablet. */
    fun bondedDevices(): List<Device> {
        val bonded = adapter?.bondedDevices ?: return emptyList()
        return bonded.map { Device(it.name ?: it.address, it.address) }
            .sortedBy { it.name }
    }

    /**
     * Scans for nearby classic Bluetooth devices for ~12 seconds.
     * [onFound] is called for each device discovered, [onFinished]
     * when discovery ends. Call [stopDiscovery] to cancel early.
     */
    fun startDiscovery(onFound: (Device) -> Unit, onFinished: () -> Unit) {
        val adapter = adapter ?: return
        stopDiscovery()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device: BluetoothDevice? =
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        if (device != null) {
                            onFound(Device(device.name ?: device.address, device.address))
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        stopDiscovery()
                        onFinished()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        context.registerReceiver(receiver, filter)
        discoveryReceiver = receiver
        adapter.startDiscovery()
    }

    fun stopDiscovery() {
        try {
            adapter?.cancelDiscovery()
        } catch (_: Exception) {
        }
        val receiver = discoveryReceiver ?: return
        discoveryReceiver = null
        try {
            context.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    /**
     * Connects to [macAddress] over SPP, writes [data], then closes.
     * Throws IOException when the printer cannot be reached.
     */
    @Throws(IOException::class)
    fun print(macAddress: String, data: ByteArray) {
        val adapter = adapter ?: throw IOException("Bluetooth tidak tersedia di perangkat ini")
        if (!adapter.isEnabled) throw IOException("Bluetooth belum dinyalakan")
        val device = adapter.getRemoteDevice(macAddress)
        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        try {
            adapter.cancelDiscovery()
            socket.connect()
            val out = socket.outputStream
            out.write(data)
            out.flush()
            // Give the printer a moment to accept the last bytes.
            Thread.sleep(300)
        } finally {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    companion object {
        /** Standard Serial Port Profile UUID (SPP). */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
