package de.reuschlerit.familyplaner.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.Calls

/** Klingel-Benachrichtigung für eingehende App-Anrufe (mit Annehmen/Ablehnen). */
object CallNotifier {
    const val CHANNEL_INCOMING = "calls_incoming"
    const val CHANNEL_ONGOING = "calls_ongoing"
    const val ID_INCOMING = 4801
    const val ID_ONGOING = 4802

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_INCOMING, "Eingehende App-Anrufe", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Klingelt, wenn dich jemand aus der Familie über die App anruft"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, "Laufende App-Anrufe", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Wird angezeigt, solange ein Gespräch läuft"
            setSound(null, null)
        })
    }

    fun showIncoming(context: Context, callId: String, name: String, avatar: Bitmap?) {
        channels(context)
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
        n.flags = n.flags or Notification.FLAG_INSISTENT
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_INCOMING, n) }
    }

    fun cancelIncoming(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_INCOMING)
    }
}
