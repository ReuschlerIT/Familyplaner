package de.reuschlerit.familyplaner.baby

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import de.reuschlerit.familyplaner.shared.BabyBluetooth
import de.reuschlerit.familyplaner.shared.BabyPairing
import de.reuschlerit.familyplaner.shared.BabyPipe
import de.reuschlerit.familyplaner.shared.StreamPipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import kotlin.coroutines.resume

/**
 * Bluetooth als letzter Weg: ganz ohne Router, Internet und ohne Kopplung in den Bluetooth-Einstellungen.
 * Das Babygerät ruft die Kennung aus dem QR-Code aus (BLE), das Elterngerät erkennt sie und öffnet einen Datenkanal (L2CAP).
 * Verschlüsselt wird wie auf allen Wegen mit dem Schlüssel aus dem QR-Code. Datenkanäle gibt es ab Android 10.
 */
@SuppressLint("MissingPermission") // jede Funktion prüft zuerst [state]
class BabyRadio(private val context: Context, private val baby: Boolean) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    @Volatile private var server: BluetoothServerSocket? = null
    private var advertising: AdvertiseCallback? = null

    fun state(): BabyBluetooth = when {
        Build.VERSION.SDK_INT < 29 || adapter == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) -> BabyBluetooth.UNSUPPORTED
        missing().isNotEmpty() -> BabyBluetooth.PERMISSION
        !adapter.isEnabled -> BabyBluetooth.OFF
        baby && adapter.bluetoothLeAdvertiser == null -> BabyBluetooth.UNSUPPORTED
        else -> BabyBluetooth.ON
    }

    fun missing(): List<String> = permissions(baby).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

    // ---------------- Babygerät ----------------

    /** Ruft die Kennung aus und nimmt Verbindungen an (blockiert bis [stop]). false = ging nicht. */
    fun serve(pairing: BabyPairing, onPipe: (BabyPipe) -> Unit): Boolean {
        if (state() != BabyBluetooth.ON || Build.VERSION.SDK_INT < 29) return false
        val s = runCatching { adapter!!.listenUsingInsecureL2capChannel() }.getOrNull() ?: return false
        server = s
        val uuid = ParcelUuid(pairing.beacon)
        val settings = AdvertiseSettings.Builder().setConnectable(true).setTimeout(0)
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).build()
        val data = AdvertiseData.Builder().setIncludeDeviceName(false).addServiceUuid(uuid).build()
        // Die Kanalnummer wechselt bei jedem Start, deshalb steht sie in der Antwort auf die Suche
        val more = AdvertiseData.Builder().setIncludeDeviceName(false).addServiceData(uuid, ByteBuffer.allocate(2).putShort(s.psm.toShort()).array()).build()
        val cb = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) { android.util.Log.w(TAG, "Kennung lässt sich nicht ausrufen: $errorCode") }
        }
        advertising = cb
        runCatching { adapter!!.bluetoothLeAdvertiser.startAdvertising(settings, data, more, cb) }
        try {
            while (true) { val c = s.accept() ?: break; onPipe(pipe(c)) }
        } catch (_: Exception) { /* geschlossen oder Bluetooth ausgeschaltet */ }
        stop()
        return true
    }

    fun stop() {
        advertising?.let { cb -> runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb) } }
        advertising = null
        runCatching { server?.close() }; server = null
    }

    // ---------------- Elterngerät ----------------

    /** Sucht bis zu [timeoutMs] nach dem Babygerät und verbindet sich. */
    suspend fun connect(pairing: BabyPairing, timeoutMs: Long = 10_000): BabyPipe? = turn.withLock { find(pairing, timeoutMs) }

    private suspend fun find(pairing: BabyPairing, timeoutMs: Long): BabyPipe? {
        if (state() != BabyBluetooth.ON || Build.VERSION.SDK_INT < 29) return null
        val uuid = ParcelUuid(pairing.beacon)
        val hit = withTimeoutOrNull(timeoutMs) { search(uuid) } ?: return null
        val psm = hit.scanRecord?.getServiceData(uuid)?.let { ByteBuffer.wrap(it).short.toInt() and 0xFFFF } ?: return null
        val s = runCatching { hit.device.createInsecureL2capChannel(psm) }.getOrNull() ?: return null
        return coroutineScope {
            // connect() blockiert und kennt keine Zeitgrenze: notfalls den Kanal schließen
            val limit = launch { delay(8_000); runCatching { s.close() } }
            val ok = withContext(Dispatchers.IO) { runCatching { s.connect() }.isSuccess }
            limit.cancel()
            if (ok) pipe(s) else { runCatching { s.close() }; null }
        }
    }

    private suspend fun search(uuid: ParcelUuid): ScanResult = suspendCancellableCoroutine { cont ->
        val scanner = adapter?.bluetoothLeScanner
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (result.scanRecord?.getServiceData(uuid) == null) return
                runCatching { scanner?.stopScan(this) }
                if (cont.isActive) cont.resume(result)
            }
            override fun onScanFailed(errorCode: Int) { android.util.Log.w(TAG, "Bluetooth-Suche: $errorCode") }
        }
        cont.invokeOnCancellation { runCatching { scanner?.stopScan(cb) } }
        runCatching {
            scanner?.startScan(listOf(ScanFilter.Builder().setServiceUuid(uuid).build()), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        }.onFailure { android.util.Log.w(TAG, "Bluetooth-Suche: ${it.message}") }
    }

    private fun pipe(s: BluetoothSocket): BabyPipe = StreamPipe(s.inputStream, s.outputStream) { s.close() }

    companion object {
        private const val TAG = "FpBaby"
        /** Mehrere Räume suchen nacheinander: Android erlaubt nur wenige Suchen kurz hintereinander. */
        private val turn = Mutex()
        fun permissions(baby: Boolean): List<String> = when {
            Build.VERSION.SDK_INT >= 31 && baby -> listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
            Build.VERSION.SDK_INT >= 31 -> listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            // Bis Android 11 zählt die Bluetooth-Suche als Standort
            Build.VERSION.SDK_INT >= 29 && !baby -> listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            else -> emptyList()
        }
    }
}
