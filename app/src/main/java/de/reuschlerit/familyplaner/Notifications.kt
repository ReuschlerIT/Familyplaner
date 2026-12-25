package de.reuschlerit.familyplaner

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.work.*
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Benachrichtigungen auf dem Gerät (Abschnitt 11). Ein Tipp öffnet die App direkt beim Eintrag (Deep Link).
 * Inhalte kommen vom eigenen Server (Benachrichtigungszentrale); ntfy/UnifiedPush weckt die App nur.
 */
object Notifications {
    const val CHANNEL_CHAT = "chat"
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_FAMILY = "family"
    const val CHANNEL_CALENDAR = "calendar"
    const val CHANNEL_LOCATION = "location_alerts"
    const val CHANNEL_SOS = "sos"
    const val CHANNEL_SYSTEM = "system"
    const val CHANNEL_LOCATION_SERVICE = "location_service"

    const val CHANNEL_UPLOAD = "upload"

    const val EXTRA_NOTIFICATION_LINK = "notification_link"
    const val KEY_REPLY = "reply"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_CHAT, "Chat-Nachrichten", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_REMINDERS, "Termin-Erinnerungen", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_CALENDAR, "Termine", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_FAMILY, "Aufgaben, Pinnwand und Familie", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_LOCATION, "Sicherheitszonen und Standort", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SOS, "SOS – Notfall", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Notruf eines Familienmitglieds. Wird auch bei „Bitte nicht stören“ angezeigt, wenn erlaubt."
                setBypassDnd(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 300, 800, 300, 800)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
            },
        )
        nm.createNotificationChannel(NotificationChannel(CHANNEL_SYSTEM, "System und Tests", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_UPLOAD, "Fotos hochladen", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        de.reuschlerit.familyplaner.cycle.CycleReminders.channel(context)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LOCATION_SERVICE, "Standort teilen (dauerhaft)", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Pflicht-Hinweis von Android, solange der Standort mit der Familie geteilt wird."
                setShowBadge(false)
            },
        )
    }

    fun canPost(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openIntent(context: Context, requestCode: Int, deepLink: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java)
            .putExtra(EXTRA_NOTIFICATION_LINK, deepLink)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun show(context: Context, channel: String, id: Int, title: String, text: String, deepLink: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2E7D6B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent(context, id, deepLink))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    private fun channelFor(kind: NotificationKind) = when (kind) {
        NotificationKind.CHAT_DIRECT, NotificationKind.CHAT_GROUP, NotificationKind.CHAT_REPLY,
        NotificationKind.CHAT_REACTION, NotificationKind.CHAT_POLL -> CHANNEL_CHAT
        NotificationKind.EVENT_CHANGED -> CHANNEL_CALENDAR
        NotificationKind.ZONE, NotificationKind.NOT_ARRIVED, NotificationKind.BATTERY_LOW -> CHANNEL_LOCATION
        NotificationKind.SOS -> CHANNEL_SOS
        NotificationKind.TEST, NotificationKind.APP_UPDATE -> CHANNEL_SYSTEM
        NotificationKind.RIDE_REMINDER, NotificationKind.MED_REMINDER, NotificationKind.APPOINTMENT -> CHANNEL_REMINDERS
        else -> CHANNEL_FAMILY
    }

    private fun isChat(kind: NotificationKind) = channelFor(kind) == CHANNEL_CHAT

    /**
     * Zeigt eine Benachrichtigung vom Server an. Chat-Nachrichten werden pro Chat gebündelt (Nachrichtenstil),
     * mit Profilbild des Absenders, „Antworten“ und „Als gelesen markieren“ (11.5).
     */
    fun showServer(context: Context, n: NotificationDto, actorName: String?, avatar: Bitmap?, showPreview: Boolean) {
        if (!canPost(context)) return
        val id = (n.groupKey ?: n.id).hashCode()
        val channel = channelFor(n.kind)
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(if (n.kind == NotificationKind.SOS) 0xFFC62828.toInt() else 0xFF2E7D6B.toInt())
            .setContentIntent(openIntent(context, id, n.deepLink))
            .setAutoCancel(true)
            .setWhen(n.createdAt)
            .setShowWhen(true)
            .setSilent(n.silent)
            .setLargeIcon(avatar)

        if (isChat(n.kind)) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val existing = nm.activeNotifications.firstOrNull { it.id == id }?.notification
            val me = Person.Builder().setName("Ich").build()
            val style = existing?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
                ?: NotificationCompat.MessagingStyle(me)
            val group = n.title.contains(" in ")
            style.conversationTitle = if (group) n.title.substringAfter(" in ") else null
            style.isGroupConversation = group
            val sender = Person.Builder().setName(actorName ?: n.title.substringBefore(" in "))
                .apply { avatar?.let { setIcon(IconCompat.createWithBitmap(it)) } }
                .setKey(n.actorId).build()
            style.addMessage(n.text, n.createdAt, sender)
            builder.setStyle(style).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            val chatId = n.deepLink.substringAfter("/chat/", "").takeIf { it.isNotEmpty() }
            if (chatId != null) {
                val replyIntent = PendingIntent.getBroadcast(
                    context, id, Intent(context, ChatActionReceiver::class.java).setAction(ChatActionReceiver.ACTION_REPLY)
                        .putExtra("chatId", chatId).putExtra("link", n.deepLink).putExtra("nid", id),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(0, "Antworten", replyIntent)
                        .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Antwort …").build())
                        .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                        .setAllowGeneratedReplies(false)
                        .build(),
                )
                val readIntent = PendingIntent.getBroadcast(
                    context, id + 1, Intent(context, ChatActionReceiver::class.java).setAction(ChatActionReceiver.ACTION_READ)
                        .putExtra("chatId", chatId).putExtra("link", n.deepLink).putExtra("nid", id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.addAction(NotificationCompat.Action.Builder(0, "Als gelesen markieren", readIntent)
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).build())
            }
        } else {
            builder.setContentTitle(n.title).setContentText(n.text).setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
        }

        if (n.kind == NotificationKind.SOS) {
            builder.setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        } else if (!showPreview) {
            // Sperrbildschirm ohne Inhalt (11.3)
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Familyplaner").setContentText("Neue Benachrichtigung").build(),
            )
        }
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    fun cancelForLink(context: Context, deepLink: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.activeNotifications.filter { it.notification.contentIntent != null && it.id == ("chat:" + deepLink.substringAfter("/chat/", "-")).hashCode() }
            .forEach { nm.cancel(it.id) }
    }

    /** Für Hintergrundarbeit, die Android als „dringend“ ausführt (Push-Weckruf). */
    fun syncForegroundInfo(context: Context): ForegroundInfo {
        val n = NotificationCompat.Builder(context, CHANNEL_SYSTEM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Familyplaner gleicht ab …")
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(4711, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(4711, n)
    }

    fun locationServiceNotification(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_LOCATION_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF2E7D6B.toInt())
            .setContentTitle("Standort wird mit der Familie geteilt")
            .setContentText("Antippen für Einstellungen")
            .setContentIntent(openIntent(context, 4712, "familyplaner://open/location-settings"))
            .setOngoing(true)
            .setSilent(true)
            .build()
}

/** „Antworten“ und „Als gelesen markieren“ direkt aus der Chat-Benachrichtigung. */
@AndroidEntryPoint
class ChatActionReceiver : BroadcastReceiver() {
    @Inject lateinit var sync: SyncRepository
    @Inject lateinit var api: ApiClient

    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getStringExtra("chatId") ?: return
        val link = intent.getStringExtra("link") ?: return
        val nid = intent.getIntExtra("nid", 0)
        val pending = goAsync()
        scope.launch {
            try {
                if (intent.action == ACTION_REPLY) {
                    val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifications.KEY_REPLY)?.toString()?.trim()
                    if (!text.isNullOrEmpty()) {
                        sync.save(RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), ChatMessageData(chatId, text, sentAt = System.currentTimeMillis()))
                    }
                }
                sync.markChatRead(chatId, System.currentTimeMillis())
                runCatching { api.markNotificationsRead(MarkReadRequest(deepLink = link)) }
                sync.sync()
                NotificationManagerCompat.from(context).cancel(nid)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "de.reuschlerit.familyplaner.REPLY"
        const val ACTION_READ = "de.reuschlerit.familyplaner.MARK_READ"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/** Plant Erinnerungen für Termine der nächsten 48 Stunden (wird nach jedem Abgleich neu berechnet). */
object ReminderScheduler {
    private const val TAG = "reminder"

    fun reschedule(context: Context, events: List<Pair<String, EventData>>) {
        val wm = WorkManager.getInstance(context)
        wm.cancelAllWorkByTag(TAG)
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        events.forEach { (id, ev) ->
            val minutes = ev.reminderMinutes ?: return@forEach
            val occ = Recurrences.occurrences(ev.start, ev.end, Recurrences.parse(ev.recurrence), ev.recurrenceUntil, now, now + 48 * 3_600_000L, zone)
            occ.forEach { start ->
                val at = start - minutes * 60_000L
                if (at > now) {
                    val time = if (ev.allDay) "ganztägig" else Instant.ofEpochMilli(start).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
                    val req = OneTimeWorkRequestBuilder<ReminderWorker>()
                        .setInitialDelay(at - now, TimeUnit.MILLISECONDS)
                        .setInputData(workDataOf("id" to id, "title" to ev.title, "time" to time, "start" to start))
                        .addTag(TAG)
                        .build()
                    wm.enqueueUniqueWork("rem-$id-$start", ExistingWorkPolicy.REPLACE, req)
                }
            }
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.success()
        Notifications.show(
            applicationContext, Notifications.CHANNEL_REMINDERS,
            (id + inputData.getLong("start", 0)).hashCode(),
            inputData.getString("title") ?: "Termin",
            "Erinnerung: ${inputData.getString("time")}",
            "familyplaner://open/event/$id",
        )
        return Result.success()
    }
}
