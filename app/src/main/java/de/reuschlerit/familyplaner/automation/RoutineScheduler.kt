package de.reuschlerit.familyplaner.automation

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.shared.FamilyJson
import de.reuschlerit.familyplaner.shared.RoutineData
import de.reuschlerit.familyplaner.shared.Routines
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.PairSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Plant die Routinen-Erinnerungen dieses Geräts über den AlarmManager (auch im Ruhezustand).
 * Die eigenen Routinen werden zusätzlich lokal gemerkt, damit sie nach einem Neustart ohne Abgleich
 * wieder geplant werden können. Pünktlich auf die Minute nur, wenn „Alarme & Erinnerungen“ erlaubt ist;
 * sonst kann Android die Erinnerung um einige Minuten verschieben.
 */
object RoutineScheduler {
    const val CHANNEL = "routines"
    private const val PREFS = "routines"
    private val listSer = ListSerializer(PairSerializer(String.serializer(), RoutineData.serializer()))

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Routinen", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Wiederkehrende Erinnerungen, z. B. Schwimmsachen oder Frühstück"
            })
    }

    fun canExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Neu planen: [mine] sind die Routinen, an die dieses Mitglied erinnert werden soll. */
    fun reschedule(context: Context, mine: List<Pair<String, RoutineData>>) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = p.getStringSet("ids", emptySet()).orEmpty()
        old.forEach { cancel(context, it) }
        p.edit().putString("list", FamilyJson.encodeToString(listSer, mine)).putStringSet("ids", mine.map { it.first }.toSet()).apply()
        val now = System.currentTimeMillis()
        mine.forEach { (id, r) -> Routines.next(r, now)?.let { schedule(context, id, r, it) } }
    }

    /** Nach Neustart oder App-Update: gemerkte Routinen wieder planen. */
    fun restore(context: Context) {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return
        runCatching { FamilyJson.decodeFromString(listSer, json) }.getOrNull()?.let { reschedule(context, it) }
    }

    private fun pending(context: Context, id: String, r: RoutineData?, flags: Int): PendingIntent? {
        val intent = Intent(context, RoutineReceiver::class.java).setAction("de.reuschlerit.familyplaner.ROUTINE.$id")
        if (r != null) intent.putExtra("id", id).putExtra("routine", FamilyJson.encodeToString(RoutineData.serializer(), r))
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    internal fun schedule(context: Context, id: String, r: RoutineData, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, id, r, PendingIntent.FLAG_UPDATE_CURRENT)!!
        if (canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun cancel(context: Context, id: String) {
        pending(context, id, null, PendingIntent.FLAG_NO_CREATE)?.let { context.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val r = intent.getStringExtra("routine")?.let { runCatching { FamilyJson.decodeFromString(RoutineData.serializer(), it) }.getOrNull() } ?: return
        RoutineScheduler.ensureChannel(context)
        Notifications.show(
            context, RoutineScheduler.CHANNEL, ("routine$id" + System.currentTimeMillis() / 60_000).hashCode(),
            "${r.emoji} ${r.title}", r.note?.takeIf { it.isNotBlank() } ?: "Erinnerung · ${r.time} Uhr",
            "familyplaner://open/routines",
        )
        // Nächsten Termin planen (eine Minute weiter, damit nicht derselbe erneut auslöst)
        Routines.next(r, System.currentTimeMillis() + 60_000)?.let { RoutineScheduler.schedule(context, id, r, it) }
    }
}
