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
 * lädt die APK und startet die Installation (Android fragt dabei nach – beim ersten Mal auch nach der Erlaubnis,
 * Apps aus dem Familyplaner zu installieren).
 */
@Singleton
class AppUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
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
        if (!owner) return
        when (_state.value) {
            is State.Available, is State.Failed -> download()
            is State.Ready -> install()
            else -> {}
        }
    }

    /** Beim Start und regelmäßig aufrufen. */
    suspend fun check(autoDownload: Boolean = true) {
        val info = runCatching { api.appUpdate() }.getOrNull()
        if (info == null || info.versionCode <= BuildConfig.VERSION_CODE) {
            if (_state.value !is State.Downloading) _state.value = State.Idle
            runCatching { file.delete() }
            return
        }
        if (_state.value is State.Downloading || _state.value is State.Ready) return
        _state.value = State.Available(info)
        // Verwaltete Geräte (Kindgerät Variante 2, Infoscreen): Update sofort laden und still installieren –
        // auch bei „Keine Apps installieren“ (siehe installSilently), ohne dass jemand tippen muss (0.14.2).
        if (autoDownload && de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context)) { startDownload(); return }
        // Verwaltete Geräte installieren selbst – dort keine Benachrichtigung „bitte herunterladen“
        if (!de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context) && prefs.getInt("notified", 0) < info.versionCode) {
            prefs.edit().putInt("notified", info.versionCode).apply()
            notify(info)
        }
    }

    suspend fun download() {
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
            _state.value = State.Ready(info)
            install()
        }.onFailure {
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
        val installer = context.packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(context.packageName) }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("Familyplaner", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val done = PendingIntent.getBroadcast(context, 4901, Intent("de.reuschlerit.familyplaner.UPDATE_DONE").setPackage(context.packageName), flags)
            s.commit(done.intentSender)
        }
    }

    private fun notify(info: AppUpdateInfo) {
        val open = PendingIntent.getActivity(
            context, 4900,
            Intent(Intent.ACTION_VIEW, Uri.parse("familyplaner://open/update/${info.versionCode}"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_SYSTEM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Neue Familyplaner-Version ${info.versionName}")
            .setContentText(info.notes.ifBlank { "Antippen, dann unter „Mehr“ herunterladen und installieren." })
            .setStyle(NotificationCompat.BigTextStyle().bigText((info.notes + "\nAntippen, dann unter „Mehr“ herunterladen und installieren.").trim()))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(4900, n) }
    }
}
