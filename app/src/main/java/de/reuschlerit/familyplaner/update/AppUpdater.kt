package de.reuschlerit.familyplaner.update

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.BuildConfig
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.shared.AppUpdateInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.launch

/**
 * App-Update über den eigenen Server: fragt nach einer neueren Version, meldet sie einmal per Benachrichtigung,
 * lädt die APK und startet die Installation.
 *
 * 0.19.8: Das geht von selbst. Im WLAN wird sofort geladen; installiert wird, sobald niemand die App benutzt.
 * Ab Android 12 ohne Rückfrage, wenn dem Familyplaner einmal erlaubt wurde, Apps zu installieren. Ältere Geräte
 * (und solche ohne diese Erlaubnis) laden auch von selbst, dort genügt ein Tipp auf die Meldung: Android verlangt ihn.
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val calls: dagger.Lazy<de.reuschlerit.familyplaner.call.CallManager>,
) {
    sealed interface State {
        data object Idle : State
        data class Available(val info: AppUpdateInfo) : State
        data class Downloading(val info: AppUpdateInfo, val progress: Float) : State
        data class Ready(val info: AppUpdateInfo) : State
        data class Failed(val info: AppUpdateInfo, val message: String) : State
    }

    /** Eigener Bereich: der Download läuft weiter, auch wenn man wegscrollt oder den Bildschirm wechselt. */
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** Download starten (nur einmal gleichzeitig). */
    fun startDownload() {
        if (_state.value is State.Downloading) return
        scope.launch { download() }
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val file get() = File(File(context.cacheDir, "updates").apply { mkdirs() }, "Familyplaner-update.apk")

    /**
     * Im Hintergrund (SyncWorker, alle 15 Minuten): nachsehen und auf verwalteten Geräten gleich hier laden und
     * installieren – innerhalb des Workers, damit Android den Download nicht mittendrin beendet.
     */
    suspend fun checkInBackground() {
        val owner = de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)
        check(autoDownload = false)
        when (_state.value) {
            is State.Available, is State.Failed -> if (owner || onWifi()) download()
            is State.Ready -> if (owner) install() else autoInstall()
            else -> {}
        }
    }

    /** Beim Start und regelmäßig aufrufen. */
    suspend fun check(autoDownload: Boolean = true) {
        val info = runCatching { api.appUpdate() }.getOrNull()
        if (info == null || info.versionCode <= BuildConfig.VERSION_CODE) {
            if (_state.value !is State.Downloading) _state.value = State.Idle
            if (_state.value !is State.Downloading) runCatching { file.delete() }
            return
        }
        if (_state.value is State.Downloading) return
        (_state.value as? State.Ready)?.let { if (it.info.versionCode == info.versionCode) return }
        // Schon geladen, die App wurde aber vor dem Installieren beendet?
        if (prefs.getInt("file_version", 0) == info.versionCode && info.size > 0 && file.length() == info.size) {
            _state.value = State.Ready(info)
            return
        }
        _state.value = State.Available(info)
        // Verwaltete Geräte (Kindgerät Variante 2, Infoscreen): Update sofort laden und still installieren –
        // auch bei „Keine Apps installieren“ (siehe installSilently), ohne dass jemand tippen muss (0.14.2).
        if (autoDownload && de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) { startDownload(); return }
        if (de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) return
        if (onWifi()) { if (autoDownload) startDownload(); return }
        // Nur Mobilfunk: aufs WLAN warten. Kommt zwei Tage lang keins, einmal Bescheid sagen.
        if (prefs.getInt("seen", 0) != info.versionCode) prefs.edit().putInt("seen", info.versionCode).putLong("seen_at", System.currentTimeMillis()).apply()
        else if (System.currentTimeMillis() - prefs.getLong("seen_at", 0) > 2 * 24 * 3600_000L) notifyOnce(info, loaded = false)
    }

    /** WLAN oder LAN: die App ist rund 80 MB groß und soll nicht das Datenvolumen verbrauchen. */
    private fun onWifi(): Boolean = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }.getOrDefault(false)

    /** Ab Android 12 darf eine App sich selbst ohne Rückfrage aktualisieren. */
    fun installsItself(info: AppUpdateInfo) =
        Build.VERSION.SDK_INT >= 31 && canInstall() && prefs.getInt("silent_failed", 0) != info.versionCode

    /**
     * Benutzt gerade jemand die App? Beim Installieren beendet Android sie. Ein Infoscreen ist immer offen,
     * dort zählt das nicht: Er öffnet sich danach selbst wieder.
     */
    private fun inUse(): Boolean {
        if (calls.get().state.value.phase !in setOf(de.reuschlerit.familyplaner.call.CallManager.Phase.IDLE, de.reuschlerit.familyplaner.call.CallManager.Phase.ENDED)) return true
        if (de.reuschlerit.familyplaner.sos.SosAlarm.active.value) return true
        if (de.reuschlerit.familyplaner.baby.BabyService.running) return true // Babyfon darf nachts nicht neu starten
        if (de.reuschlerit.familyplaner.kiosk.ScreenPower.isInfoscreen(context)) return false
        return androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    }

    /** App verlassen oder Display aus: kurz warten, ob jemand zurückkommt, dann installieren. */
    fun installWhenIdle() {
        if (_state.value !is State.Ready || de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) return
        scope.launch { kotlinx.coroutines.delay(20_000); autoInstall() }
    }

    private suspend fun autoInstall() {
        val info = (_state.value as? State.Ready)?.info ?: return
        if (!installsItself(info)) { notifyOnce(info, loaded = true); return }
        val idle = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { !inUse() }
        if (idle && file.exists()) runCatching { commitSession(silent = true) }.onFailure { silentFailed() }
    }

    /** Android wollte doch eine Rückfrage oder hat abgelehnt: für diese Version nur noch per Hand. */
    internal fun silentFailed() {
        val info = (_state.value as? State.Ready)?.info ?: return
        prefs.edit().putInt("silent_failed", info.versionCode).apply()
        notifyOnce(info, loaded = true)
    }

    private fun notifyOnce(info: AppUpdateInfo, loaded: Boolean) {
        val key = if (loaded) "notified_ready" else "notified"
        if (prefs.getInt(key, 0) >= info.versionCode) return
        prefs.edit().putInt(key, info.versionCode).apply()
        notify(info, loaded)
    }

    private val loading = kotlinx.coroutines.sync.Mutex()

    suspend fun download() {
        if (!loading.tryLock()) return
        try { downloadNow() } finally { loading.unlock() }
    }

    /** „Herunterladen und installieren“ angetippt: danach gleich die Installation öffnen. */
    @Volatile private var askedByUser = false
    fun startDownloadAndInstall() { askedByUser = true; startDownload() }

    private suspend fun downloadNow() {
        val info = when (val s = _state.value) {
            is State.Available -> s.info
            is State.Failed -> s.info
            else -> return
        }
        _state.value = State.Downloading(info, 0f)
        runCatching {
            api.downloadAppUpdate(file, info.size) { p -> _state.value = State.Downloading(info, p) }
            if (info.size > 0 && file.length() != info.size) error("Download unvollständig")
        }.onSuccess {
            prefs.edit().putInt("file_version", info.versionCode).apply()
            _state.value = State.Ready(info)
            val asked = askedByUser
            askedByUser = false
            if (asked || de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) install() else autoInstall()
        }.onFailure {
            askedByUser = false
            runCatching { file.delete() }
            _state.value = State.Failed(info, if (it is kotlinx.coroutines.CancellationException) "Download unterbrochen. Bitte nochmal tippen." else it.message ?: "Download fehlgeschlagen")
            if (it is kotlinx.coroutines.CancellationException) throw it
        }
    }

    /** Darf der Familyplaner Apps installieren? (Android 8+: einmalige Erlaubnis in den Einstellungen) */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        if (Build.VERSION.SDK_INT >= 26) runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun install() {
        if (!file.exists()) return
        // Infoscreen als verwaltetes Gerät: ohne Rückfrage installieren (danach startet die App von selbst neu)
        if (de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) { runCatching { installSilently() }; return }
        if (!canInstall()) { openInstallPermission(); return }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    private fun installSilently() {
        // Kindgerät mit „Keine Apps installieren“: Die Sperre gilt auch für das eigene Update. Als Geräteeigentümer
        // heben wir sie nur für diese Installation auf; die neue App (bzw. der Kinderschutz nach spätestens
        // 30 Sekunden) setzt sie gleich wieder (0.14.1).
        de.reuschlerit.familyplaner.guard.GuardEngine.selfUpdateUntil = System.currentTimeMillis() + 3 * 60_000L
        runCatching {
            val dpm = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
            val admin = android.content.ComponentName(context, de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver::class.java)
            dpm.clearUserRestriction(admin, android.os.UserManager.DISALLOW_INSTALL_APPS)
            dpm.clearUserRestriction(admin, android.os.UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        }
        commitSession(silent = false)
    }

    private fun commitSession(silent: Boolean) {
        val installer = context.packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply {
                setAppPackageName(context.packageName)
                if (silent && Build.VERSION.SDK_INT >= 31) setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("Familyplaner", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val done = PendingIntent.getBroadcast(context, 4901, Intent(context, UpdateResultReceiver::class.java).putExtra(UpdateResultReceiver.SILENT, silent), flags)
            s.commit(done.intentSender)
        }
    }

    private fun notify(info: AppUpdateInfo, loaded: Boolean) {
        val hint = if (loaded) "Schon geladen – antippen zum Installieren." else "Antippen, dann unter „Mehr“ herunterladen und installieren."
        val open = PendingIntent.getActivity(
            context, 4900,
            Intent(Intent.ACTION_VIEW, Uri.parse("familyplaner://open/update/${info.versionCode}"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { if (loaded) putExtra(de.reuschlerit.familyplaner.kiosk.RemoteControl.EXTRA, de.reuschlerit.familyplaner.shared.DeviceCommands.UPDATE) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_SYSTEM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Neue Familyplaner-Version ${info.versionName}")
            .setContentText(info.notes.ifBlank { hint })
            .setStyle(NotificationCompat.BigTextStyle().bigText((info.notes + "\n" + hint).trim()))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(4900, n) }
    }
}

/** Ergebnis der Installation. Bei Erfolg läuft hier schon die neue Version. */
@dagger.hilt.android.AndroidEntryPoint
class UpdateResultReceiver : android.content.BroadcastReceiver() {
    @Inject lateinit var updater: AppUpdater

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE)
        if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS || !intent.getBooleanExtra(SILENT, false)) return
        val id = intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_SESSION_ID, -1)
        runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        updater.silentFailed()
    }

    companion object { const val SILENT = "silent" }
}
