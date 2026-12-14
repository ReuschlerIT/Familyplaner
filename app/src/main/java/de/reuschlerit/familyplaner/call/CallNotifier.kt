package de.reuschlerit.familyplaner.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.Calls

/** Klingel-Benachrichtigung für eingehende App-Anrufe (mit Annehmen/Ablehnen). */
object CallNotifier {
    /** Neuer Kanal ohne eigenen Ton: es klingelt über [CallRinger] (alter Kanal „calls_incoming“ wird entfernt). */
    const val CHANNEL_INCOMING = "calls_ringing"
    private const val CHANNEL_INCOMING_OLD = "calls_incoming"
    const val CHANNEL_ONGOING = "calls_ongoing"
    const val ID_INCOMING = 4801
    const val ID_ONGOING = 4802

    /** „Bitte nicht stören“ ist an und der Anruf-Kanal darf es nicht übergehen: Anrufe bleiben stumm und unsichtbar. */
    fun blockedByDnd(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter <= NotificationManager.INTERRUPTION_FILTER_ALL) return false
        return nm.getNotificationChannel(CHANNEL_INCOMING)?.canBypassDnd() != true
    }

    /** „Bitte nicht stören“ ist an, Familyplaner-Anrufe sind aber als Ausnahme erlaubt. */
    fun bypassesDnd(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        return nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL &&
            nm.getNotificationChannel(CHANNEL_INCOMING)?.canBypassDnd() == true
    }

    /** Öffnet die Einstellung des Anruf-Kanals; dort lässt sich „Bitte nicht stören ignorieren“ einschalten. */
    fun openDndException(context: Context) {
        channels(context)
        val i = android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL_INCOMING)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(i) }
    }

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        runCatching { nm.deleteNotificationChannel(CHANNEL_INCOMING_OLD) }
        nm.createNotificationChannel(NotificationChannel(CHANNEL_INCOMING, "Eingehende App-Anrufe", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Anrufbildschirm, wenn dich jemand aus der Familie über die App anruft (Klingelton und Vibration wie beim Telefon)"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, "Laufende App-Anrufe", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Wird angezeigt, solange ein Gespräch läuft"
            setSound(null, null)
        })
    }

    private var last: Triple<String, String, Bitmap?>? = null

    fun showIncoming(context: Context, callId: String, name: String, avatar: Bitmap?, openScreen: Boolean = true) {
        channels(context)
        last = Triple(callId, name, avatar)
        val person = Person.Builder().setName(name).setImportant(true).apply { avatar?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build()
        val show = PendingIntent.getActivity(context, 1, CallActivity.showIntent(context, callId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val answer = PendingIntent.getActivity(context, 2, CallActivity.answerIntent(context, callId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val decline = PendingIntent.getBroadcast(context, 3, Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_DECLINE).putExtra("callId", callId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("📞 $name ruft an")
            .setContentText("App-Anruf über WLAN/mobile Daten")
            .setLargeIcon(avatar)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(Calls.RING_TIMEOUT_MS)
            .setContentIntent(show)
            .setFullScreenIntent(show, true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        val n = runCatching { b.setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer)).build() }
            .getOrElse {
                NotificationCompat.Builder(context, CHANNEL_INCOMING).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("📞 $name ruft an").setContentText("App-Anruf").setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL).setFullScreenIntent(show, true).setContentIntent(show)
                    .addAction(0, "Ablehnen", decline).addAction(0, "Annehmen", answer).setTimeoutAfter(Calls.RING_TIMEOUT_MS).build()
            }
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_INCOMING, n) }
        // Anrufbildschirm direkt öffnen, wo Android das erlaubt (App offen oder „Über anderen Apps einblenden“).
        // Sonst übernimmt das die Vollbild-Benachrichtigung (gesperrtes Handy) bzw. die Klingel-Benachrichtigung.
        if (openScreen && canOpenDirectly(context)) runCatching { context.startActivity(CallActivity.showIntent(context, callId)) }
    }

    /** Darf die App den Anrufbildschirm aus dem Hintergrund öffnen? */
    fun canOpenDirectly(context: Context): Boolean {
        val st = android.app.ActivityManager.RunningAppProcessInfo().also { android.app.ActivityManager.getMyMemoryState(it) }
        return st.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND || android.provider.Settings.canDrawOverlays(context)
    }

    /** Vollbild-Anrufe erlaubt? (Android 14+ kann das pro App abschalten.) */
    fun canFullScreen(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun fullScreenSettings(context: Context): Intent =
        if (android.os.Build.VERSION.SDK_INT >= 34) Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:" + context.packageName))
        else Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun overlaySettings(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName))

    /** Anrufbildschirm verlassen, es klingelt aber noch: Benachrichtigung wieder zeigen (ohne den Bildschirm erneut zu öffnen). */
    fun restoreIncoming(context: Context, callId: String) {
        val l = last ?: return
        if (l.first == callId) showIncoming(context, callId, l.second, l.third, openScreen = false)
    }

    /** Nur die Benachrichtigung ausblenden (Anrufbildschirm ist sichtbar). */
    fun hideIncoming(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_INCOMING)
    }

    fun cancelIncoming(context: Context) {
        last = null
        context.getSystemService(NotificationManager::class.java).cancel(ID_INCOMING)
    }
}
