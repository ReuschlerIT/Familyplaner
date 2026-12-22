package de.reuschlerit.familyplaner.call

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/** Wohin der Gesprächston geht. */
enum class CallRoute(val label: String) { PHONE("Telefon"), SPEAKER("Lautsprecher"), WIRED("Kabel-Headset"), BLUETOOTH("Bluetooth") }

/**
 * Gesprächston lenken (0.19.5): Android schaltet App-Anrufe nicht von selbst auf ein Bluetooth-Headset –
 * nur der Klingelton läuft dort. Die Sprachverbindung (Mikrofon + Hörer) muss die App ausdrücklich wählen.
 */
class CallAudio(context: Context, private val onChange: () -> Unit) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var listening = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = onChange()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = onChange()
    }

    fun start() {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (!listening) { listening = true; am.registerAudioDeviceCallback(callback, main) }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        if (listening) { listening = false; runCatching { am.unregisterAudioDeviceCallback(callback) } }
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { stopSco(); am.isSpeakerphoneOn = false }
        }
        runCatching { am.mode = AudioManager.MODE_NORMAL }
    }

    private fun devices(): List<AudioDeviceInfo> =
        if (Build.VERSION.SDK_INT >= 31) am.availableCommunicationDevices else am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

    /** Verfügbare Ziele, Headsets zuerst. */
    fun available(): List<CallRoute> {
        val d = devices()
        return buildList {
            if (bluetooth(d) != null) add(CallRoute.BLUETOOTH)
            if (d.any { it.type in WIRED_TYPES }) add(CallRoute.WIRED)
            add(CallRoute.PHONE)
            add(CallRoute.SPEAKER)
        }
    }

    /** Ton umschalten; false, wenn Android das Ziel (noch) nicht annimmt. */
    @Suppress("DEPRECATION")
    fun apply(route: CallRoute): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            val d = devices()
            val target = when (route) {
                CallRoute.BLUETOOTH -> bluetooth(d) ?: return false
                CallRoute.WIRED -> d.firstOrNull { it.type in WIRED_TYPES } ?: return false
                CallRoute.SPEAKER -> d.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } ?: return false
                CallRoute.PHONE -> d.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            }
            // Tablets ohne Hörmuschel: Android entscheiden lassen
            if (target == null) { am.clearCommunicationDevice(); return true }
            am.setCommunicationDevice(target)
        } else {
            am.isSpeakerphoneOn = route == CallRoute.SPEAKER
            if (route == CallRoute.BLUETOOTH) {
                if (!am.isBluetoothScoOn) { am.startBluetoothSco(); am.isBluetoothScoOn = true }
            } else stopSco()
            true
        }
    }.onFailure { Log.w(TAG, "Ton-Ausgabe $route fehlgeschlagen", it) }.getOrDefault(false)
        .also { Log.i(TAG, "Ton-Ausgabe: $route, angenommen: $it") }

    @Suppress("DEPRECATION")
    private fun stopSco() {
        if (am.isBluetoothScoOn) { am.isBluetoothScoOn = false; am.stopBluetoothSco() }
    }

    /**
     * Uhren melden sich oft auch als Freisprechgerät. Darum zuerst Geräte, die auch Musik abspielen (Kopfhörer,
     * Auto), und erkennbare Uhren gar nicht – sonst landet das Gespräch am Handgelenk.
     */
    private fun bluetooth(d: List<AudioDeviceInfo>): AudioDeviceInfo? {
        val music = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }.map { it.productName?.toString() }
        return d.filter { it.type in BLUETOOTH_TYPES && !WATCH.containsMatchIn(it.productName ?: "") }
            .maxByOrNull { (if (it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO) 2 else 0) + (if (it.productName?.toString() in music) 1 else 0) }
    }

    private companion object {
        const val TAG = "FpCall"
        // Zahlenwerte: 23 = Hörgerät (API 28), 26 = BLE-Headset (API 31), 22 = USB-Headset
        val BLUETOOTH_TYPES = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 23, 26)
        val WIRED_TYPES = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, 22)
        val WATCH = Regex("watch|amazfit|\\bband\\b|\\bgear s|\\buhr\\b", RegexOption.IGNORE_CASE)
    }
}
