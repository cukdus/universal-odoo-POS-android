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
     *
     * Two v0.7.1 fixes (photo proof from the owner):
     * - Jobs are written in 1 KB chunks with a small gap and the
     *   socket is kept open until the printer has had time to drain
     *   (see PrintPacing). The old code wrote everything at once
     *   and closed 300 ms later; on a ~8 KB raster receipt the tail
     *   was lost mid-raster-command and the printer consumed the
     *   following text as image data (a page of diagonal 'a's).
     * - Print jobs are serialised with one lock across ALL
     *   instances: payment print, retry print, reprint and test
     *   print run on different background threads, and two jobs on
     *   the same printer at once would interleave their bytes.
     */
    @Throws(IOException::class)
    fun print(macAddress: String, data: ByteArray) {
        synchronized(PRINT_LOCK) {
            val adapter = adapter ?: throw IOException("Bluetooth tidak tersedia di perangkat ini")
            if (!adapter.isEnabled) throw IOException("Bluetooth belum dinyalakan")
            val device = adapter.getRemoteDevice(macAddress)
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            try {
                adapter.cancelDiscovery()
                socket.connect()
                val out = socket.outputStream
                var offset = 0
                while (offset < data.size) {
                    val end = minOf(offset + PrintPacing.CHUNK_SIZE, data.size)
                    out.write(data, offset, end - offset)
                    out.flush()
                    offset = end
                    if (offset < data.size) Thread.sleep(PrintPacing.CHUNK_GAP_MS)
                }
                // Let the printer drain the last bytes before closing.
                Thread.sleep(PrintPacing.drainWaitMs(data.size))
            } finally {
                try {
                    socket.close()
                } catch (_: IOException) {
                }
            }
        }
    }

    companion object {
        /** Standard Serial Port Profile UUID (SPP). */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        /** One lock for all print jobs, across all instances. */
        private val PRINT_LOCK = Any()
    }
}
