package app.fm1mix

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.ParcelUuid
import java.util.UUID

/**
 * 0.69.0 (beta): looks for Bluetooth MIDI controllers (the BLE MIDI service) near the phone. Android does not hand a paired
 * Bluetooth MIDI controller to the apps by itself: the app has to open it (MidiIn.openBle). Looks for 30 s, then stops.
 */
class BleScan(private val ctx: Context, private val handler: Handler) {
    companion object {
        val SERVICE: UUID = UUID.fromString("03B80E5A-EDE8-4B33-A751-6CE34EC4C700")
        val PERMS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        fun allowed(c: Context) = PERMS.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    /** what was found: address → device */
    val found = LinkedHashMap<String, BluetoothDevice>()
    var running = false
        private set
    var onFound: (() -> Unit)? = null
    private var cb: ScanCallback? = null
    private val stopper = Runnable { stop() }

    /** "" when it started, else what stopped it */
    @SuppressLint("MissingPermission")
    fun start(): String {
        if (running) return ""
        if (!allowed(ctx)) return tr("Autorisation Bluetooth manquante", "Bluetooth permission missing")
        val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ?: return tr("Pas de Bluetooth sur ce téléphone", "No Bluetooth on this phone")
        if (!ad.isEnabled) return tr("Active le Bluetooth du téléphone", "Turn the phone's Bluetooth on")
        val sc = ad.bluetoothLeScanner ?: return tr("Recherche Bluetooth impossible", "Bluetooth scan not possible")
        found.clear()
        val c = object : ScanCallback() {
            override fun onScanResult(type: Int, r: ScanResult) {
                if (found.put(r.device.address, r.device) == null) handler.post { onFound?.invoke() }
            }
            override fun onScanFailed(code: Int) { handler.post { running = false; onFound?.invoke() } }
        }
        return runCatching {
            sc.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), c)
            cb = c; running = true
            handler.removeCallbacks(stopper); handler.postDelayed(stopper, 30_000)
            ""
        }.getOrElse { it.message ?: tr("erreur", "error") }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        handler.removeCallbacks(stopper)
        val c = cb ?: run { running = false; return }
        cb = null
        runCatching {
            val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ad?.bluetoothLeScanner?.stopScan(c)
        }
        running = false
        handler.post { onFound?.invoke() }
    }

    @SuppressLint("MissingPermission")
    fun nameOf(d: BluetoothDevice): String = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d.address
}
