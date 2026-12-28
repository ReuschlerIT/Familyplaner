package de.reuschlerit.familyplaner.guard

import android.accessibilityservice.AccessibilityService
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * Kinderschutz auf dem Kindgerät (0.13.0). Läuft im App-Prozess; die Bedienungshilfe [GuardAccessibilityService]
 * meldet die App im Vordergrund und hält den Prozess am Leben.
 *
 * - Regeln kommen über den normalen Abgleich (Datensatz [DeviceRulesData] des Kindes).
 * - Nutzung misst Android selbst (Nutzungszugriff); gezählt wird alles außer „Immer erlaubt“, Startbildschirm und Familyplaner.
 * - Befehle der Eltern ([GuardCommandData]) werden ausgeführt und mit Ergebnis zurückgemeldet.
 * - Ist der Familyplaner Geräteeigentümer, werden gesperrte Apps zusätzlich von Android selbst angehalten.
 */
object GuardEngine {
    const val CHANNEL = "guard"
    private const val ID_WARN = 4901
    const val ID_ALERT = 4902
    private const val PREFS = "guard"

    private lateinit var app: Context
    lateinit var sync: SyncRepository; private set
    lateinit var api: ApiClient; private set
    private lateinit var store: SessionStore
    private lateinit var account: de.reuschlerit.familyplaner.data.AccountRepository
    private lateinit var scope: CoroutineScope

    private val _rules = MutableStateFlow<DeviceRulesData?>(null)
    val rules: StateFlow<DeviceRulesData?> = _rules.asStateFlow()
    @Volatile var memberId: String? = null; private set
    /** 0.15.1: Eigene Gerät-ID; [deviceRules] = dieses Gerät hat eigene Regeln (statt der des Kontos). */
    @Volatile var deviceId: String? = null; private set
    @Volatile var deviceRules: Boolean = false; private set
    @Volatile var foreground: String? = null; private set
    @Volatile var service: AccessibilityService? = null

    /** Ändert sich, wenn neu bewertet wurde (Sperrbildschirm prüft damit, ob er noch nötig ist). */
    private val _tick = MutableStateFlow(0L)
    val tick: StateFlow<Long> = _tick.asStateFlow()

    private val handled = mutableSetOf<String>()
    private var lastBlock: Pair<String, Long>? = null
    private var lastStatusAt = 0L
    private var lastStatus: DeviceStatusData? = null
    private var started = false

    fun start(context: Context, sync: SyncRepository, api: ApiClient, store: SessionStore, account: de.reuschlerit.familyplaner.data.AccountRepository, scope: CoroutineScope) {
        if (started) return
        started = true
        app = context.applicationContext
        this.sync = sync; this.api = api; this.store = store; this.account = account; this.scope = scope
        channels(app)
        runCatching {
            val f = android.content.IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON) }
            androidx.core.content.ContextCompat.registerReceiver(app, screenReceiver, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        scope.launch {
            store.session.map { it?.memberId to it?.deviceId }.distinctUntilChanged().collectLatest { (mid, did) ->
                memberId = mid
                deviceId = did
                _rules.value = null
                if (mid == null) { clearOwnerPolicies(); KeyLock.applyVolume(); return@collectLatest }
                launch {
                    // Eigene Geräte-Regeln (0.15.1) haben Vorrang vor denen des Kontos
                    val own = if (did == null) kotlinx.coroutines.flow.flowOf(null)
                        else sync.observeOne(DeviceRulesData.idFor(mid, did), DeviceRulesData.serializer())
                    kotlinx.coroutines.flow.combine(sync.observeOne(DeviceRulesData.idFor(mid), DeviceRulesData.serializer()), own) { acc, dev ->
                        dev?.data?.takeIf { it.memberId == mid && it.deviceId == did } ?: acc?.data?.takeIf { it.memberId == mid && it.deviceId == null }
                    }.collect { data ->
                        val item = data
                        val prev = _rules.value
                        val wasOwn = deviceRules
                        deviceRules = data?.deviceId != null
                        _rules.value = data
                        // Bereichs-Grenzen geändert → Rechte neu laden (der Server liefert sie schon begrenzt)
                        if (prev != null && (prev.modules != data?.modules || wasOwn != deviceRules)) scope.launch { runCatching { account.refresh() } }
                        if (wasOwn != deviceRules) lastStatus = null
                        _rules.value?.takeIf { it != prev }?.let { android.util.Log.i("FPGuard", "Regeln erhalten: aktiv ${it.enabled}, gesperrt ${it.locked}, Bildschirm ${it.screenLocked}, Apps ${it.apps.size}") }
                        applyOwnerPolicies()
                        KeyLock.applyVolume()
                        evaluate()
                        if (item != null && lastStatus == null) reportStatus(force = true)
                    }
                }
                launch {
                    sync.observe(RecordTypes.GUARD_COMMAND, GuardCommandData.serializer()).collect { list ->
                        list.filter { it.data.memberId == mid && it.data.doneAt == null && it.id !in handled && Guard.commandFor(it.data, did, deviceRules) }
                            .sortedBy { it.data.createdAt }.forEach { handled += it.id; android.util.Log.i("FPGuard", "Befehl ${it.data.kind}"); execute(it) }
                    }
                }
                launch {
                    while (true) {
                        delay(30_000)
                        KeyLock.applyVolume()
                        if (_rules.value?.enabled == true) { applyOwnerPolicies(); evaluate(); warnSoon() }
                        else if (_rules.value?.screenLocked == true) evaluate()
                        if (_rules.value != null && System.currentTimeMillis() - lastStatusAt > 10 * 60_000L) reportStatus()
                    }
                }
            }
        }
    }

    private fun channels(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Kinderschutz", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Hinweise zur Bildschirmzeit, Nachrichten der Eltern, Live-Ansicht"
            })
    }

    // ---------------- Bewerten ----------------

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun zone(): ZoneId = ZoneId.systemDefault()

    // 0.14.5: Die Einstellungen-App bringt eine Ersatz-Startseite (FallbackHome) mit und galt deshalb als Launcher –
    // ihre App-Regel (z. B. „Immer erlaubt“) wurde ignoriert und sie bei „Gesperrt“ mit angehalten.
    private val homes: Set<String> by lazy {
        app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.filter { it != "com.android.settings" && it != "com.android.tv.settings" }.toSet()
    }

    /** Pakete, die nie gesperrt werden: Familyplaner, Systemoberfläche, Tastaturen, Berechtigungsdialoge, Telefon (Notruf). */
    private fun exempt(pkg: String): Boolean {
        if (pkg == app.packageName || pkg == "android" || pkg == "com.android.systemui") return true
        if (pkg.endsWith(".permissioncontroller") || pkg == "com.android.emergency" || pkg.contains("emergency")) return true
        // Push-Zustellung (ntfy/UnifiedPush) – sonst kommen Anrufe und Meldungen der Eltern nicht an
        if (pkg == "io.heckel.ntfy") return true
        // Bildauswahl des Systems (Hintergrundbild der Kinder-Startseite, Profilbild …)
        if (pkg.contains("providers.media") || pkg.contains("photopicker") || pkg == "com.android.documentsui" || pkg == "com.google.android.documentsui") return true
        val imes = runCatching { app.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName } }.getOrDefault(emptyList())
        if (pkg in imes) return true
        // 0.16.6: Sprachausgabe (Vorlesen im Kinder-Modus) nie anhalten
        if (pkg in ttsEngines()) return true
        return pkg == dialer()
    }

    private fun ttsEngines(): Set<String> = runCatching {
        app.packageManager.queryIntentServices(Intent("android.intent.action.TTS_SERVICE"), 0).map { it.serviceInfo.packageName }.toSet()
    }.getOrDefault(emptySet()) + setOf("com.google.android.tts", "com.samsung.SMT", "com.svox.pico")

    /** Pakete, die während der harten Sperre starten dürfen: Telefon, Notruf, „Immer erlaubt“-Apps. */
    fun lockTaskAllowed(): List<String> = (listOfNotNull(app.packageName, dialer(), "com.android.phone", "com.android.server.telecom", "com.android.emergency") +
        (_rules.value?.apps?.filter { it.mode == AppMode.ALWAYS }?.map { it.pkg } ?: emptyList())).distinct()

    private fun dialer(): String? = runCatching { app.getSystemService(TelecomManager::class.java).defaultDialerPackage }.getOrNull()

    fun isLauncher(pkg: String) = pkg in homes

    private var usageCache: Pair<Long, Map<String, Long>>? = null

    /** Nutzung heute je App in Millisekunden (aus den Android-Nutzungsdaten). */
    fun usageToday(): Map<String, Long> {
        val now = System.currentTimeMillis()
        usageCache?.let { if (now - it.first < 20_000) return it.second }
        if (!hasUsageAccess(app)) return emptyMap()
        val start = LocalDate.now(zone()).atStartOfDay(zone()).toInstant().toEpochMilli()
        val usm = app.getSystemService(UsageStatsManager::class.java)
        val events = runCatching { usm.queryEvents(start, now) }.getOrNull() ?: return emptyMap()
        val e = UsageEvents.Event()
        val total = HashMap<String, Long>()
        var cur: Pair<String, Long>? = null
        fun close(at: Long) { cur?.let { (p, s) -> total[p] = (total[p] ?: 0) + (at - s).coerceAtLeast(0) }; cur = null }
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> { if (cur?.first != e.packageName) { close(e.timeStamp); cur = e.packageName to e.timeStamp } }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> if (cur?.first == e.packageName) close(e.timeStamp)
                15 /* SCREEN_INTERACTIVE */ -> {}
                16 /* SCREEN_NON_INTERACTIVE */, 17 /* KEYGUARD_SHOWN */, 26 /* DEVICE_SHUTDOWN */ -> close(e.timeStamp)
            }
        }
        close(now)
        usageCache = now to total
        return total
    }

    private fun counted(pkg: String, r: DeviceRulesData): Boolean =
        !exempt(pkg) && !isLauncher(pkg) && r.apps.none { it.pkg == pkg && it.mode == AppMode.ALWAYS }

    fun usedMinutes(r: DeviceRulesData, usage: Map<String, Long> = usageToday()): Int =
        (usage.filterKeys { counted(it, r) }.values.sum() / 60_000L).toInt()

    /** Darf [pkg] jetzt laufen? (null = nur Gerät prüfen) */
    fun decide(pkg: String?): Guard.Decision {
        val r = _rules.value ?: return Guard.Decision(true)
        if (pkg != null && exempt(pkg)) return Guard.Decision(true)
        val usage = usageToday()
        // Startseite zählt als „Gerät“ – außer die Eltern haben für sie eine eigene Regel festgelegt
        val effective = if (pkg != null && isLauncher(pkg) && r.apps.none { it.pkg == pkg }) null else pkg
        return Guard.decide(r, effective, LocalDateTime.now(zone()), System.currentTimeMillis(), usedMinutes(r, usage),
            effective?.let { ((usage[it] ?: 0) / 60_000L).toInt() } ?: 0)
    }

    /** 0.24.0: Pakete, die im Alltag laufen dürfen, während nur das Ausschalten gesperrt ist – alles, was es gibt (Sperren regeln die App-Regeln). */
    fun allPackages(): List<String> {
        val pm = app.packageManager
        val known = listOf("android", "com.android.systemui", "com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.samsung.android.incallui",
            "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.emergency", "com.android.settings",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.documentsui", "com.google.android.documentsui", "com.android.providers.media.module", "com.google.android.providers.media.module", "com.android.providers.media",
            "com.google.android.photopicker", "com.android.photopicker", "com.android.intentresolver", "com.google.android.gms", "com.android.vending", "com.google.android.gsf",
            "com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver", "com.android.cellbroadcastreceiver.module", "com.google.android.cellbroadcastreceiver.module",
            "com.android.certinstaller", "com.android.credentialmanager", "com.android.captiveportallogin", "com.google.android.captiveportallogin", "com.android.bluetooth",
            "com.google.android.bluetooth", "com.android.nfc", "com.android.stk", "com.android.mms", "com.android.deskclock", "com.google.android.deskclock",
            "com.sec.android.app.clockpackage", "com.android.camera", "com.android.camera2", "com.google.android.tts", "com.android.vpndialogs", "com.android.printspooler")
        @Suppress("DEPRECATION")
        val installed = runCatching { pm.getInstalledPackages(0).map { it.packageName } }.getOrDefault(emptyList())
        return ((listOfNotNull(app.packageName, dialer()) + known + installed + launchable().map { it.pkg } +
            runCatching { app.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName } }.getOrDefault(emptyList()))
            // Der Hersteller-Launcher nur bei Gestensteuerung (navigation_mode 2): er führt dort das Wischen zur Startseite aus.
            // Sonst weglassen, damit sich seine App-Übersicht nicht über die offene App legen kann.
            .filter { it == app.packageName || it !in homes } +
            (if (Settings.Secure.getInt(app.contentResolver, "navigation_mode", 0) == 2) homes else emptySet())).distinct().sorted()
    }

    /** Von der Bedienungshilfe: neue App im Vordergrund. */
    fun onForeground(pkg: String) {
        // Bildschirmsperre ohne Geräteeigentümer (Variante 1): Benachrichtigungsleiste/Schnelleinstellungen sofort
        // wieder schließen (nicht auf dem Android-Sperrbildschirm, damit das Entsperren mit Code möglich bleibt).
        if (pkg == "com.android.systemui" && _rules.value != null && decide(null).let { !it.allowed && Guard.hardLock(it.reason) } && !isDeviceOwner() && Build.VERSION.SDK_INT >= 31
            && !app.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
            service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            return
        }
        if (pkg == app.packageName && GuardBlockActivity.visible) return
        foreground = pkg
        if (pkg != app.packageName && isLauncher(pkg)) KeyLock.onOtherLauncher(app, pkg)
        check(pkg)
    }

    private fun evaluate() {
        _tick.value = System.currentTimeMillis()
        val fg = foreground
        // Bildschirmsperre, „Gesperrt“ und Sperrzeit (0.14.5): über jeder App sofort sperren, auch ohne bekannte
        // Vordergrund-App (z. B. direkt nach dem Entsperren) – nur ein laufendes Telefonat bleibt frei.
        val dev = if (_rules.value != null) decide(null) else null
        // Frei bleiben: „Immer erlaubt“-Apps, Telefon/Notruf, Tastatur, Systemdialoge (nicht der Familyplaner selbst)
        val fgFree = fg != null && fg != app.packageName && !isLauncher(fg) && decide(fg).allowed
        if (dev != null && !dev.allowed && Guard.hardLock(dev.reason) && !fgFree) {
            if (!GuardBlockActivity.visible) {
                val now = System.currentTimeMillis()
                if (lastBlock?.let { now - it.second < 3_000 } != true) { lastBlock = "" to now; GuardBlockActivity.show(app, null, null, dev.reason) }
            }
            return
        }
        fg?.let { check(it) }
    }

    /** Kinder-Startseite vorn, obwohl das Gerät gesperrt ist (z. B. echte Home-Taste): Sperrbildschirm zurückholen (0.24.0). */
    fun recheckLock() {
        val r = _rules.value ?: return
        if ((r.enabled || r.screenLocked) && !GuardBlockActivity.visible && decide(null).let { !it.allowed && Guard.hardLock(it.reason) }) evaluate()
    }

    /** Bildschirm an bzw. entsperrt: Sperren sofort prüfen (wichtig für „Bildschirm sperren“). */
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (_rules.value?.let { it.enabled || it.screenLocked } == true) evaluate()
            // 0.23.0: Kinder-Startseite aktiv und Akku fast leer → „Bitte aufladen!“ groß über allem
            if (prefs().getBoolean("launcher", false)) BatteryWarnActivity.onScreen(app, i.action)
        }
    }

    private fun check(pkg: String) {
        if (_rules.value?.let { it.enabled || it.screenLocked } != true) return
        val d = decide(pkg)
        if (d.allowed) return
        val now = System.currentTimeMillis()
        lastBlock?.let { (p, t) -> if (p == pkg && now - t < 3_000) return }
        lastBlock = pkg to now
        if (!isLauncher(pkg)) service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        // Gerätesperre (Sperrzeit, „Gesperrt“, Bildschirmsperre): für das ganze Gerät, nicht nur für diese App
        if (Guard.hardLock(d.reason)) GuardBlockActivity.show(app, null, null, d.reason)
        else GuardBlockActivity.show(app, if (isLauncher(pkg)) null else pkg, label(pkg), d.reason)
    }

    fun label(pkg: String?): String? = pkg?.let { p ->
        runCatching { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(p, 0)).toString() }.getOrNull()
    }

    /** 5 Minuten vor Ende der Bildschirmzeit einmal Bescheid geben. */
    private fun warnSoon() {
        val r = _rules.value ?: return
        val today = LocalDate.now(zone())
        val rem = Guard.remaining(r, today, usedMinutes(r)) ?: return
        val key = "warned:$today:${Guard.limitFor(r, today)}:${Guard.extraMinutes(r, today)}"
        if (rem in 1..5 && !prefs().getBoolean(key, false)) {
            prefs().edit().putBoolean(key, true).apply()
            notify(ID_WARN, "⏳ Noch $rem Minuten Bildschirmzeit", "Danach ist für heute Schluss. Du kannst um mehr Zeit bitten.")
        }
    }

    fun notify(id: Int, title: String, text: String, intent: PendingIntent? = null) {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).apply { intent?.let { setContentIntent(it) } }.build()
        runCatching { app.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    // ---------------- Geräteeigentümer ----------------

    private fun dpm() = app.getSystemService(DevicePolicyManager::class.java)
    private fun admin() = ComponentName(app, KioskAdminReceiver::class.java)
    fun isDeviceOwner(c: Context = app) = runCatching { c.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(c.packageName) }.getOrDefault(false)

    fun launchable(): List<InstalledApp> =
        app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(app.packageManager).toString()) }
            .filter { it.pkg != app.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }

    private val ownerRestrictions = listOf(UserManager.DISALLOW_SAFE_BOOT, UserManager.DISALLOW_FACTORY_RESET, UserManager.DISALLOW_INSTALL_APPS,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)

    /** Eigenes App-Update läuft: so lange „Keine Apps installieren“ nicht wieder setzen (siehe AppUpdater). */
    @Volatile var selfUpdateUntil = 0L


    /** Als Geräteeigentümer: gesperrte Apps anhalten, Deinstallation/Zurücksetzen verhindern. */
    private fun applyOwnerPolicies() {
        if (!isDeviceOwner()) return
        runCatching { applyOwnerPoliciesNow() }.onFailure { android.util.Log.w("FPGuard", "Richtlinien fehlgeschlagen", it) }
    }

    private fun applyOwnerPoliciesNow() {
        val r = _rules.value
        if (r == null || !r.enabled) { clearOwnerPolicies(); return }
        // 0.14.4: Jeder Schritt einzeln abgesichert und die Liste sofort gemerkt. Vorher brach setCameraDisabled
        // (fehlende Richtlinie „disable-camera“) alles ab, die Liste wurde nie gespeichert und angehaltene Apps
        // (z. B. Einstellungen) blieben trotz Freigabe oder Eltern-PIN dauerhaft gesperrt.
        val d = dpm(); val a = admin()
        val apps = runCatching { launchable().map { it.pkg } }.getOrDefault(emptyList())
        val blocked = apps.filter { p -> !exempt(p) && !decide(p).allowed }.toSet()
        val before = prefs().getStringSet("suspended", emptySet()) ?: emptySet()
        // Auch Apps freigeben, die angehalten sind, ohne in der Liste zu stehen (Altlast aus 0.13.0–0.14.3)
        val stale = apps.filter { it !in blocked && runCatching { d.isPackageSuspended(a, it) }.getOrDefault(false) }
        val release = ((before - blocked) + stale).toTypedArray()
        prefs().edit().putStringSet("suspended", blocked).putBoolean("ownerApplied", true).apply()
        if (release.isNotEmpty()) runCatching { d.setPackagesSuspended(a, release, false) }
            .onSuccess { android.util.Log.i("FPGuard", "freigegeben ${release.toList()}, nicht möglich ${it?.toList()}") }
            .onFailure { android.util.Log.w("FPGuard", "Freigabe fehlgeschlagen", it) }
        if (blocked.isNotEmpty()) runCatching { d.setPackagesSuspended(a, blocked.toTypedArray(), true) }
            .onFailure { android.util.Log.w("FPGuard", "Sperren fehlgeschlagen", it) }
        if (release.isNotEmpty() || blocked != before) android.util.Log.i("FPGuard", "Apps ${apps.size}, gesperrt $blocked, Altlast $stale")
        runCatching { d.setUninstallBlocked(a, app.packageName, r.blockUninstall) }
        fun restrict(key: String, on: Boolean) = runCatching { if (on) d.addUserRestriction(a, key) else d.clearUserRestriction(a, key) }
        restrict(UserManager.DISALLOW_SAFE_BOOT, r.blockReset)
        restrict(UserManager.DISALLOW_FACTORY_RESET, r.blockReset)
        val selfUpdate = System.currentTimeMillis() < selfUpdateUntil
        restrict(UserManager.DISALLOW_INSTALL_APPS, r.blockInstall && !selfUpdate)
        restrict(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, r.blockInstall && !selfUpdate)
        runCatching { d.setCameraDisabled(a, r.cameraDisabled) }
        applyLauncher(r.launcher)
        KeyLock.applyPower(app)
    }

    // ---------------- Kinder-Startseite (0.14.7) ----------------

    private fun kidHome() = ComponentName(app.packageName, "de.reuschlerit.familyplaner.guard.KidHome")

    /** Familyplaner-Launcher als feste Startseite setzen bzw. wieder entfernen (nur als Geräteeigentümer). */
    private fun applyLauncher(on: Boolean) {
        val was = prefs().getBoolean("launcher", false)
        if (on == was) return
        if (on && de.reuschlerit.familyplaner.kiosk.Kiosk.mustKeepHome(app)) return // 0.19.9: Bilderrahmen braucht seinen eigenen Startbildschirm
        runCatching {
            val d = dpm(); val a = admin(); val pm = app.packageManager
            if (on) {
                pm.setComponentEnabledSetting(kidHome(), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                d.addPersistentPreferredActivity(a, IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT)
                }, kidHome())
                // gleich anzeigen
                runCatching { app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } else {
                // Infoscreen-Kiosk nicht stören (nutzt ebenfalls eine bevorzugte Startseite)
                if (!app.getSharedPreferences("kiosk", Context.MODE_PRIVATE).getBoolean("kioskOwner", false)) d.clearPackagePersistentPreferredActivities(a, app.packageName)
                pm.setComponentEnabledSetting(kidHome(), PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
            }
            prefs().edit().putBoolean("launcher", on).apply()
            android.util.Log.i("FPGuard", "Kinder-Startseite ${if (on) "an" else "aus"}")
        }.onFailure { android.util.Log.w("FPGuard", "Kinder-Startseite fehlgeschlagen", it) }
    }

    /** Nur zurücknehmen, was der Kinderschutz selbst gesetzt hat (z. B. nicht den Infoscreen-Kiosk). */
    private fun clearOwnerPolicies() {
        if (!::app.isInitialized || !isDeviceOwner()) return
        val d = dpm(); val a = admin()
        val before = prefs().getStringSet("suspended", emptySet()) ?: emptySet()
        // Von dieser App angehaltene Pakete immer freigeben – auch ohne gemerkte Liste (siehe applyOwnerPolicies)
        val stale = runCatching { launchable().map { it.pkg } }.getOrDefault(emptyList())
            .filter { runCatching { d.isPackageSuspended(a, it) }.getOrDefault(false) }
        val release = (before + stale).toTypedArray()
        if (release.isNotEmpty()) runCatching { d.setPackagesSuspended(a, release, false) }
        if (!prefs().getBoolean("ownerApplied", false)) return
        runCatching { d.setUninstallBlocked(a, app.packageName, false) }
        ownerRestrictions.forEach { runCatching { d.clearUserRestriction(a, it) } }
        runCatching { d.setCameraDisabled(a, false) }
        KeyLock.applyPower(app)
        applyLauncher(false)
        prefs().edit().remove("suspended").putBoolean("ownerApplied", false).apply()
    }

    // ---------------- Freigaben vom Kindgerät aus ----------------

    suspend fun pinUnlock(pin: String, pkg: String?, minutes: Int?): GuardUnlockResult = withContext(Dispatchers.IO) {
        val r = runCatching { api.guardUnlock(GuardUnlockRequest(pin, minutes, pkg)) }
            .getOrElse { GuardUnlockResult(false, message = it.message ?: "Keine Verbindung zum Server.") }
        if (r.ok) sync.sync()
        r
    }

    suspend fun request(kind: GuardRequestKind, minutes: Int, pkg: String?, message: String?) {
        val mid = memberId ?: return
        sync.save(RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(),
            GuardRequestData(mid, kind, pkg, label(pkg), minutes, message?.trim()?.ifEmpty { null }, createdAt = System.currentTimeMillis(),
                deviceId = deviceId.takeIf { deviceRules }))
    }

    // ---------------- Status melden ----------------

    fun hasUsageAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun accessibilityOn(c: Context): Boolean {
        val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(c, GuardAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun protection(c: Context): GuardProtection {
        val nm = c.getSystemService(NotificationManager::class.java)
        return GuardProtection(
            accessibility = accessibilityOn(c),
            usageAccess = hasUsageAccess(c),
            deviceAdmin = runCatching { c.getSystemService(DevicePolicyManager::class.java).isAdminActive(ComponentName(c, KioskAdminReceiver::class.java)) }.getOrDefault(false),
            deviceOwner = isDeviceOwner(c),
            dndAccess = nm.isNotificationPolicyAccessGranted,
            overlay = Settings.canDrawOverlays(c),
            notifications = NotificationManagerCompat.from(c).areNotificationsEnabled(),
        )
    }

    fun reportSoon() { if (::scope.isInitialized) scope.launch { reportStatus(force = true) } }

    suspend fun reportStatus(force: Boolean = false) = withContext(Dispatchers.Default) {
        val mid = memberId ?: return@withContext
        val r = _rules.value ?: return@withContext
        val usage = usageToday()
        val installed = launchable()
        val labels = installed.associate { it.pkg to it.label }
        val am = app.getSystemService(AudioManager::class.java)
        val bm = app.getSystemService(BatteryManager::class.java)
        val st = DeviceStatusData(
            memberId = mid,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            date = LocalDate.now(zone()).toString(),
            usedMinutes = usedMinutes(r, usage),
            apps = usage.filter { it.value >= 60_000 && !exempt(it.key) && !isLauncher(it.key) }
                .map { AppUsage(it.key, labels[it.key] ?: label(it.key), (it.value / 60_000L).toInt()) }.sortedByDescending { it.minutes },
            installed = installed,
            battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 },
            charging = bm?.isCharging == true,
            ringer = when (am.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "SILENT"; AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"; else -> "NORMAL" },
            volume = runCatching { am.getStreamVolume(AudioManager.STREAM_RING) * 100 / am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1) }.getOrNull(),
            protection = protection(app),
            current = foreground?.takeIf { !exempt(it) },
            appVersion = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull(),
            deviceId = deviceId.takeIf { deviceRules },
        )
        // Nur senden, wenn sich etwas Wichtiges geändert hat oder 10 Minuten um sind (jede Änderung weckt die Familiengeräte)
        val prev = lastStatus
        val now = System.currentTimeMillis()
        val changed = prev == null || prev.protection != st.protection || prev.usedMinutes != st.usedMinutes || prev.installed.size != st.installed.size ||
            prev.ringer != st.ringer || prev.date != st.date
        if (!force && !changed && now - lastStatusAt < 10 * 60_000L) return@withContext
        if (!force && now - lastStatusAt < 2 * 60_000L && prev?.protection == st.protection) return@withContext
        lastStatus = st
        lastStatusAt = now
        sync.save(RecordTypes.GUARD_STATUS, DeviceStatusData.serializer(), st, DeviceStatusData.idFor(mid, st.deviceId))
    }

    // ---------------- Befehle ----------------

    private fun execute(item: Item<GuardCommandData>) = scope.launch {
        val c = item.data
        val live = c.kind in setOf(GuardCommandKind.LIVE_SCREEN, GuardCommandKind.LIVE_CAMERA_BACK, GuardCommandKind.LIVE_CAMERA_FRONT)
        val age = System.currentTimeMillis() - c.createdAt
        val (ok, result) = if (c.createdAt > 0 && age > (if (live) 2 else 15) * 60_000L) false to "Zu spät angekommen – nicht ausgeführt."
        else runCatching { withContext(Dispatchers.Main) { run(c) } }.getOrElse { false to (it.message ?: "Fehler") }
        sync.save(RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), c.copy(ok = ok, result = result, doneAt = System.currentTimeMillis()), item.id)
    }

    private suspend fun run(c: GuardCommandData): Pair<Boolean, String> {
        val am = app.getSystemService(AudioManager::class.java)
        val nm = app.getSystemService(NotificationManager::class.java)
        val from = c.createdBy?.let { id -> runCatching { account.members.first().firstOrNull { it.id == id }?.name }.getOrNull() } ?: "Mama oder Papa"
        return when (c.kind) {
            GuardCommandKind.RINGER_NORMAL -> {
                if (nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                runCatching { am.ringerMode = AudioManager.RINGER_MODE_NORMAL }
                if (am.getStreamVolume(AudioManager.STREAM_RING) == 0) runCatching { am.setStreamVolume(AudioManager.STREAM_RING, am.getStreamMaxVolume(AudioManager.STREAM_RING) / 2, 0) }
                (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) to (if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) "Ton ist an." else "Ton konnte nicht eingeschaltet werden (Bitte-nicht-stören-Zugriff fehlt).")
            }
            GuardCommandKind.RINGER_VIBRATE -> {
                runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
                (am.ringerMode == AudioManager.RINGER_MODE_VIBRATE) to "Vibration ist an."
            }
            GuardCommandKind.RINGER_SILENT -> {
                if (nm.isNotificationPolicyAccessGranted) { runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }; (am.ringerMode == AudioManager.RINGER_MODE_SILENT) to "Lautlos." }
                else { runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }; false to "Lautlos braucht den Bitte-nicht-stören-Zugriff – Vibration eingeschaltet." }
            }
            GuardCommandKind.VOLUME -> {
                val p = (c.value ?: 50).coerceIn(0, 100)
                listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_MUSIC).forEach { s ->
                    runCatching { am.setStreamVolume(s, am.getStreamMaxVolume(s) * p / 100, 0) }
                }
                true to "Lautstärke $p %."
            }
            GuardCommandKind.RING -> { GuardRing.start(app, from); true to "Klingelt 30 Sekunden." }
            GuardCommandKind.LOCK_SCREEN -> {
                val d = dpm()
                // Die Sperre selbst steht in den Regeln (screenLocked); lockNow schaltet nur zusätzlich den Bildschirm aus.
                val off = d.isAdminActive(admin()) && runCatching { d.lockNow() }.isSuccess
                evaluate()
                true to (if (off) "Bildschirm gesperrt – entsperren nur mit Eltern-PIN." else "Gesperrt – entsperren nur mit Eltern-PIN (Bildschirm bleibt an, Geräteadministrator fehlt).")
            }
            GuardCommandKind.MESSAGE -> {
                val text = c.text?.ifBlank { null } ?: return false to "Keine Nachricht."
                GuardBlockActivity.message(app, from, text)
                true to "Nachricht angezeigt."
            }
            GuardCommandKind.LIVE_SCREEN, GuardCommandKind.LIVE_CAMERA_BACK, GuardCommandKind.LIVE_CAMERA_FRONT -> {
                val sid = c.sessionId ?: return false to "Keine Sitzung."
                val source = when (c.kind) { GuardCommandKind.LIVE_SCREEN -> LiveSource.SCREEN; GuardCommandKind.LIVE_CAMERA_BACK -> LiveSource.CAMERA_BACK; else -> LiveSource.CAMERA_FRONT }
                GuardLiveActivity.ask(app, sid, source, from)
                true to "Anfrage am Kindgerät angezeigt."
            }
            GuardCommandKind.REFRESH -> { usageCache = null; reportStatus(force = true); true to "Status aktualisiert." }
        }
    }

    /** Wird nach dem Einrichten (Rückkehr aus den Einstellungen) aufgerufen. */
    fun refreshProtection() { usageCache = null; reportSoon() }

    fun newId(): String = UUID.randomUUID().toString()
}
