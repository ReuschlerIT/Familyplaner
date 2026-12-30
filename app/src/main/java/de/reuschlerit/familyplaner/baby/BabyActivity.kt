package de.reuschlerit.familyplaner.baby

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.call.CallNotifier
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.kiosk.Kiosk
import de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
import de.reuschlerit.familyplaner.shared.BabyBluetooth
import de.reuschlerit.familyplaner.shared.BabyPairing
import de.reuschlerit.familyplaner.shared.BabyState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Eigene Oberfläche des Babyfons: Kopplung, Babygerät (dunkler Bildschirm) und Elterngerät. */
@AndroidEntryPoint
class BabyActivity : ComponentActivity() {
    @Inject lateinit var station: BabyStation
    @Inject lateinit var rooms: BabyRooms
    @Inject lateinit var session: SessionStore

    private var role by mutableStateOf(BabyRole.NONE)
    /** Am Babygerät ist der Bildschirm schwarz. */
    private var dark by mutableStateOf(false)
    /** Zeitpunkt der letzten Berührung; danach bleibt die Bedienung kurz sichtbar. */
    private var touched by mutableLongStateOf(0L)
    private var askQuiet by mutableStateOf(false)
    /** Freigaben neu lesen, wenn man aus den Einstellungen zurückkommt */
    private var refresh by mutableIntStateOf(0)
    private var newPairing by mutableStateOf<BabyPairing?>(null)
    /** 0.33.0: Raum in Großansicht; null = Übersicht (bei nur einem Raum immer dessen Ansicht) */
    private var shown by mutableStateOf<Int?>(null)
    /** Raum, der gerade einen Namen bekommt */
    private var naming by mutableStateOf<Int?>(null)
    private var afterGrant: () -> Unit = {}

    private val startPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { afterPermissions() }
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    private val bluetoothPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bluetoothOn() }
    private val bluetoothEnable = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { bluetoothChanged() }
    private val scanner = registerForActivityResult(ScanContract()) { r -> r.contents?.let { scanned(it, fromLink = false) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val setup = intent?.getBooleanExtra(SETUP, false) == true
        if (session.session.value?.gamesOnly == true || guest && !setup && station.store.role != BabyRole.BABY) { finish(); return }
        setUp(intent)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        role = station.store.role
        if (savedInstanceState == null) handle(intent)
        setContent {
            BabyTheme {
                val baby by station.state.collectAsStateWithLifecycle()
                val all by rooms.all.collectAsStateWithLifecycle()
                val states = all.map { r -> key(r.id) { r.state.collectAsStateWithLifecycle().value } }
                val room = all.firstOrNull { it.id == shown } ?: all.singleOrNull()
                val running = role == BabyRole.BABY && baby.state == BabyState.RUNNING
                LaunchedEffect(running, touched) { dark = false; if (running) { delay(8_000); dark = true } }
                LaunchedEffect(role, running, dark, states.any { it.watching }, states.any { it.run != BabyListener.Run.OFF }) { window(running) }
                androidx.activity.compose.BackHandler(role == BabyRole.PARENT && all.size > 1 && room != null) { shown = null }
                LaunchedEffect(baby.merged) { if (baby.merged && role == BabyRole.BABY && baby.bluetooth != BabyBluetooth.UNSUPPORTED && baby.bluetooth != BabyBluetooth.ON) bluetooth() }
                key(refresh) {
                    when {
                        dark && running -> BabyDark { touched = System.currentTimeMillis() }
                        role == BabyRole.BABY -> BabyDeviceScreen(baby, station.pairing(), checks(), ::slideBaby, onRename = station::rename, onUnpair = { station.forget(); role = BabyRole.NONE; if (guest) finish() }, onClose = ::finish)
                        role == BabyRole.PARENT && room != null -> key(room.id) {
                            ParentDeviceScreen(rooms, room, all - room, parentHints(), { slideParent(listOf(room), it) }, onScan = ::scan, onMerge = { merge(room) }, onRename = { naming = room.id },
                                onUnpair = { rooms.forget(room); shown = null; role = station.store.role }, onShow = { shown = it }, onClose = { if (all.size > 1) shown = null else finish() })
                        }
                        role == BabyRole.PARENT && all.isNotEmpty() -> BabyOverview(rooms, all, parentHints(), { slideParent(all, it) }, onScan = ::scan, onShow = { shown = it }, onClose = ::finish)
                        else -> BabyChooser(onBaby = { station.choose(); role = BabyRole.BABY }, onParent = ::scan, onClose = ::finish)
                    }
                }
                if (askQuiet) QuietDialog(
                    onOpen = { askQuiet = false; open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) },
                    onStart = { askQuiet = false; begin() }, onDismiss = { askQuiet = false },
                )
                newPairing?.let { p -> ReplaceDialog(p.name, role == BabyRole.BABY, onYes = { newPairing = null; pair(p) }, onNo = { newPairing = null }) }
                all.firstOrNull { it.id == naming }?.let { r -> NameDialog(r.state.value.babyName, onSave = { naming = null; r.rename(it) }, onDismiss = { naming = null }) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        rooms.all.value.forEach { BabyNotifier.cancelNoise(this, it.id) }
        touched = System.currentTimeMillis()
        station.visible(true); rooms.visible(true)
    }

    override fun onResume() { super.onResume(); refresh++; bluetoothChanged() }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        station.visible(false); rooms.visible(false)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); setUp(intent); handle(intent) }

    /** 0.32.1: Ohne Anmeldung (Einrichtungsbildschirm) kann dieses Gerät nur das Babygerät sein. */
    private val guest: Boolean get() = session.session.value == null

    private fun setUp(i: Intent?) {
        if (!guest || i?.getBooleanExtra(SETUP, false) != true || station.store.role == BabyRole.BABY) return
        rooms.forgetAll(); station.forget(); station.choose()
        role = BabyRole.BABY
    }

    override fun onUserInteraction() { super.onUserInteraction(); if (!dark) touched = System.currentTimeMillis() }

    private fun handle(i: Intent?) {
        if (i?.getBooleanExtra(WAKE, false) == true) {
            i.removeExtra(WAKE)
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
            else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        i?.getIntExtra(ROOM, 0)?.takeIf { n -> rooms.all.value.any { it.id == n } }?.let { shown = it; i.removeExtra(ROOM) }
        i?.getStringExtra(LINK)?.let { i.removeExtra(LINK); scanned(it, fromLink = true) }
    }

    /** Fenster passend zum Zustand: Babygerät dunkel und nicht wach gehalten, Elterngerät wach, solange die Kamera läuft. */
    private fun window(running: Boolean) {
        val parentRuns = role == BabyRole.PARENT && rooms.active
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(running || station.active || parentRuns); if (!parentRuns) setTurnScreenOn(false) }
        val black = running && dark
        window.attributes = window.attributes.apply { screenBrightness = if (black) 0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (black) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
        val keepOn = role == BabyRole.PARENT && rooms.all.value.any { it.state.value.watching } || role == BabyRole.BABY && !station.store.paired
        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Mit Geräteverwaltung geht der Bildschirm sofort aus, sonst nach der Wartezeit des Handys (bis dahin schwarz)
        if (black && Kiosk.canLock(this)) lifecycleScope.launch { delay(1_500); if (dark && station.active) Kiosk.lockNow(this@BabyActivity) }
    }

    // ---------------- Schieberegler ----------------

    private fun slideBaby(step: SlideStep) = when (step) {
        SlideStep.START -> {
            val want = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 })
                .filter { !granted(it) }
            if (want.isEmpty()) afterPermissions() else startPermissions.launch(want.toTypedArray())
        }
        SlideStep.PAUSE -> station.pause()
        SlideStep.STOP -> station.stop()
    }

    private fun afterPermissions() {
        refresh++
        if (role != BabyRole.BABY) { afterGrant(); return }
        if (!granted(Manifest.permission.RECORD_AUDIO)) Toast.makeText(this, "Ohne Mikrofon hört das Babyfon nichts. Bitte in den Android-Einstellungen erlauben.", Toast.LENGTH_LONG).show()
        else if (!BabyQuiet.allowed(this)) askQuiet = true
        else begin()
    }

    private fun begin() { station.start(); touched = System.currentTimeMillis() }

    private fun slideParent(l: List<BabyListener>, step: SlideStep) = when (step) {
        SlideStep.START -> if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            afterGrant = { l.forEach { it.start() } }
            startPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else l.forEach { it.start() }
        SlideStep.PAUSE -> l.forEach { it.pause() }
        SlideStep.STOP -> l.forEach { it.stop() }
    }

    // ---------------- Kopplung ----------------

    private fun scan() = scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("QR-Code am Babygerät scannen").setBeepEnabled(false).setOrientationLocked(false))

    private fun scanned(text: String, fromLink: Boolean) {
        val p = BabyPairing.parse(text)
        when {
            p == null -> Toast.makeText(this, "Das ist kein QR-Code eines Babyfons.", Toast.LENGTH_LONG).show()
            p.room == station.store.pairing?.room && role == BabyRole.BABY -> Toast.makeText(this, "Diesen Code bitte mit dem anderen Handy scannen.", Toast.LENGTH_LONG).show()
            role == BabyRole.PARENT && rooms.find(p)?.store?.paired == true -> shown = rooms.find(p)?.id
            // Ein fremder Link soll nichts stillschweigend koppeln oder ersetzen
            role == BabyRole.BABY || fromLink -> newPairing = p
            else -> pair(p)
        }
    }

    private fun pair(p: BabyPairing) {
        if (role == BabyRole.BABY) station.forget()
        val r = rooms.pair(p)
        role = BabyRole.PARENT
        if (r == null) { Toast.makeText(this, "Mehr als ${de.reuschlerit.familyplaner.shared.Babyfon.MAX_ROOMS} Babyfone gehen nicht gleichzeitig.", Toast.LENGTH_LONG).show(); return }
        shown = r.id
        naming = r.id
        // Babygerät ohne Anmeldung: Es ist nur direkt zu finden, also gleich verschmelzen
        if (p.direct) merge(r)
    }

    // ---------------- Verschmelzen ----------------

    private fun merge(r: BabyListener) { bluetooth(); r.merge() }

    private fun missing() = if (role == BabyRole.BABY) station.missingBluetooth() else BabyRadio(this, baby = false).missing()

    private fun bluetooth() { if (missing().isNotEmpty()) bluetoothPermission.launch(missing().toTypedArray()) else bluetoothOn() }

    private fun bluetoothOn() {
        val state = if (role == BabyRole.BABY) station.state.value.bluetooth else BabyRadio(this, baby = false).state()
        if (missing().isEmpty() && state != BabyBluetooth.UNSUPPORTED && !isBluetoothOn()) runCatching { bluetoothEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        bluetoothChanged()
    }

    private fun isBluetoothOn() = getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled == true
    private fun bluetoothChanged() { if (role == BabyRole.BABY) station.bluetoothChanged() else if (role == BabyRole.PARENT) rooms.all.value.forEach { it.bluetoothChanged() } }

    // ---------------- Vorbereitung ----------------

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
    private fun open(i: Intent) { runCatching { startActivity(i) }.onFailure { Toast.makeText(this, "Diese Einstellung gibt es auf diesem Gerät nicht.", Toast.LENGTH_LONG).show() } }

    private fun checks(): List<BabyCheck> = buildList {
        add(BabyCheck("Mikrofon", "Hört, ob das Baby weint", granted(Manifest.permission.RECORD_AUDIO)) { permission(Manifest.permission.RECORD_AUDIO) })
        add(BabyCheck("Kamera", "Damit die Eltern nachsehen können", granted(Manifest.permission.CAMERA)) { permission(Manifest.permission.CAMERA) })
        add(BabyCheck("Nicht stören", "Schaltet dieses Gerät stumm, solange das Babyfon läuft", BabyQuiet.allowed(this@BabyActivity)) { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        add(BabyCheck("Bildschirm sofort aus", "Sonst bleibt er schwarz, bis ihn das Handy selbst ausschaltet", Kiosk.canLock(this@BabyActivity)) {
            open(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(this@BabyActivity, KioskAdminReceiver::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Damit das Babyfon den Bildschirm sofort ausschalten kann."))
        })
        battery()?.let { add(it) }
    }

    private fun permission(p: String) {
        // Zweimal abgelehnt: Android fragt nicht mehr, nur noch die Einstellungen helfen
        if (!shouldShowRequestPermissionRationale(p) && asked.contains(p)) open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        else { asked += p; cameraPermission.launch(p) }
    }
    private val asked = mutableSetOf<String>()

    private fun battery(): BabyCheck? {
        val ok = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        return if (ok) null else BabyCheck("Nicht schlafen legen", "Android darf das Babyfon nachts nicht beenden", false) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
    }

    private fun parentHints(): List<BabyCheck> = buildList {
        if (!CallNotifier.canFullScreen(this@BabyActivity)) add(BabyCheck("Bild auf dem Sperrbildschirm", "Öffnet die Kamera auch bei gesperrtem Handy", false) { open(CallNotifier.fullScreenSettings(this@BabyActivity)) })
        if (!Settings.canDrawOverlays(this@BabyActivity)) add(BabyCheck("Bild über anderen Apps", "Öffnet die Kamera, während du etwas anderes machst", false) { open(CallNotifier.overlaySettings(this@BabyActivity)) })
        battery()?.let { add(it) }
    }

    companion object {
        private const val WAKE = "wake"
        private const val LINK = "link"
        private const val ROOM = "room"
        private const val SETUP = "setup"
        /** Vom Einrichtungsbildschirm: dieses Gerät wird ohne Konto zum Babygerät. */
        fun setup(c: Context) = intent(c).putExtra(SETUP, true)
        fun intent(c: Context, wake: Boolean = false, link: String? = null, room: Int = 0) = Intent(c, BabyActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(WAKE, wake).putExtra(ROOM, room).apply { link?.let { putExtra(LINK, it) } }
    }
}
