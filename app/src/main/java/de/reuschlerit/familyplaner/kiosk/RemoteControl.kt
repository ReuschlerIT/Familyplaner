package de.reuschlerit.familyplaner.kiosk

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.DeviceCommands
import de.reuschlerit.familyplaner.update.AppUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 0.16.2: Fernbefehle der Eltern am Infoscreen ausführen.
 *
 * App aus dem Hintergrund nach vorn holen erlaubt Android nur, wenn der Familyplaner Geräteeigentümer ist oder
 * „Über anderen Apps einblenden“ darf. Sonst erscheint eine Vollbild-Meldung (bei ausgeschaltetem Bildschirm
 * öffnet sie die App direkt, sonst genügt ein Tippen).
 */
object RemoteControl {
    const val EXTRA = "fp_remote"
    private const val CHANNEL = "remote_control"
    private const val NOTIFICATION_ID = 4920
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Darf die App sich selbst aus dem Hintergrund öffnen? */
    fun canStartFromBackground(c: Context) = Build.VERSION.SDK_INT < 29 || Kiosk.isDeviceOwner(c) || Settings.canDrawOverlays(c)

    fun run(c: Context, action: String, updater: AppUpdater) {
        when (action) {
            // 0.19.7: weckt auch den Bildschirm und beendet „Display aus“
            DeviceCommands.START -> { ScreenPower.command(c, off = false); bringToFront(c, DeviceCommands.START) }
            DeviceCommands.SCREEN_ON -> ScreenPower.command(c, off = false)
            DeviceCommands.SCREEN_OFF -> ScreenPower.command(c, off = true)
            // 0.19.10: Fixierung lösen bzw. wieder fixieren (geht nur, wenn der Infoscreen vorne ist)
            DeviceCommands.UNLOCK -> KioskUnlock.set(true)
            DeviceCommands.LOCK -> { KioskUnlock.set(false); if (!ScreenPower.visible) bringToFront(c, null) }
            DeviceCommands.UPDATE -> scope.launch {
                // Neueste Version holen; auf verwalteten Geräten installiert check() selbst still
                val owner = Kiosk.isDeviceOwner(c)
                runCatching { updater.check(autoDownload = owner) }
                if (owner) return@launch
                runCatching { updater.download() }
                // Den Installationsdialog öffnet die App im Vordergrund (Bildschirm-Anheften wird dafür kurz gelöst)
                // (0.19.8: nur nötig, wenn Android keine stille Installation erlaubt)
                val ready = updater.state.value as? AppUpdater.State.Ready ?: return@launch
                if (!updater.installsItself(ready.info)) bringToFront(c, DeviceCommands.UPDATE)
            }
        }
    }

    /**
     * 0.19.9: Auf Bilderrahmen mit Frameo startet nach dem Einschalten zuerst Frameo (muss so sein). Danach legt sich
     * der Infoscreen darüber; ein zweiter Versuch, falls sich Frameo noch einmal nach vorn geholt hat.
     */
    fun openAfterBoot(c: Context) {
        val app = c.applicationContext
        scope.launch {
            for (wait in longArrayOf(20_000, 30_000)) {
                kotlinx.coroutines.delay(wait)
                if (!ScreenPower.visible) bringToFront(app, null)
            }
        }
    }

    internal fun bringToFront(c: Context, extra: String?) {
        val i = Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (extra != null) putExtra(EXTRA, extra) }
        if (canStartFromBackground(c)) runCatching { c.startActivity(i); return }
        // Ohne Erlaubnis: Vollbild-Meldung
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Fernsteuerung Infoscreen", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
        })
        val pi = PendingIntent.getActivity(c, NOTIFICATION_ID, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (extra == DeviceCommands.UPDATE) "Update bereit – antippen zum Installieren" else "Familyplaner antippen zum Starten")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    /** In der Activity: Update-Installation nach Fernbefehl starten. */
    fun handle(a: android.app.Activity, intent: Intent?, updater: AppUpdater) {
        val extra = intent?.getStringExtra(EXTRA) ?: return
        intent.removeExtra(EXTRA)
        a.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (extra == DeviceCommands.START) {
            // Bildschirm beim Öffnen einschalten; danach wieder zurücknehmen, sonst ließe er sich nicht ausschalten
            if (Build.VERSION.SDK_INT >= 27) {
                a.setTurnScreenOn(true)
                a.window.decorView.postDelayed({ a.setTurnScreenOn(false) }, 5_000)
            }
        }
        if (extra == DeviceCommands.UPDATE) {
            // Angeheftete App: Android ließe den Installationsdialog nicht nach vorn
            if (Build.VERSION.SDK_INT >= 23 && a.getSystemService(android.app.ActivityManager::class.java).lockTaskModeState != android.app.ActivityManager.LOCK_TASK_MODE_NONE)
                runCatching { a.stopLockTask() }
            updater.install()
        }
    }
}
