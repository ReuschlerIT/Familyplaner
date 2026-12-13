package de.reuschlerit.familyplaner.cycle

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.*
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.shared.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Erinnerungen des Periodenkalenders (nur auf dem eigenen Gerät, nichts davon geht an den Server):
 * nächste Periode, Beginn der fruchtbaren Tage, tägliche Pille. Auf Wunsch mit unauffälligem Text.
 */
object CycleReminders {
    const val CHANNEL = "cycle"
    private const val TAG = "cycle-reminder"
    private val dateFmt = DateTimeFormatter.ofPattern("d. MMMM", Locale.GERMAN)

    fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Periodenkalender", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Erinnerungen an Periode, fruchtbare Tage und Pille"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
    }

    fun reschedule(context: Context, periods: List<CyclePeriodData>, settings: CycleSettingsData?) {
        val wm = WorkManager.getInstance(context)
        wm.cancelAllWorkByTag(TAG)
        val s = settings ?: CycleSettingsData()
        val today = LocalDate.now()
        val nine = LocalTime.of(9, 0)
        val next = Cycles.predictions(periods, s, today, count = 2).getOrNull(1)
        if (next != null) {
            s.remindPeriodDaysBefore?.let { before ->
                val at = next.periodStart.minusDays(before.toLong())
                val text = if (before == 0) "Deine Periode beginnt voraussichtlich heute."
                    else "Deine Periode beginnt voraussichtlich in $before ${if (before == 1) "Tag" else "Tagen"} (${next.periodStart.format(dateFmt)})."
                enqueue(wm, "cycle-period", at.atTime(nine), "🌸 Periode", text, s.discreetNotifications)
            }
            if (s.remindFertile && s.showFertility) {
                // Fruchtbare Tage des laufenden bzw. nächsten Zyklus, je nachdem was zuerst kommt
                val fertile = Cycles.predictions(periods, s, today, count = 2).map { it.fertileStart }.firstOrNull { !it.isBefore(today) }
                fertile?.let { enqueue(wm, "cycle-fertile", it.atTime(nine), "🌼 Fruchtbare Tage", "Heute beginnen voraussichtlich deine fruchtbaren Tage.", s.discreetNotifications) }
            }
        }
        s.pillTime?.let { t -> runCatching { LocalTime.parse(t) }.getOrNull() }?.let { time ->
            // Zwei Wochen im Voraus; jede Erinnerung plant die nächste nach.
            for (i in 0..13) enqueue(wm, "cycle-pill-$i", today.plusDays(i.toLong()).atTime(time), "💊 Pille", "Zeit für deine Pille.", s.discreetNotifications, pill = true)
        }
    }

    private fun enqueue(wm: WorkManager, name: String, at: LocalDateTime, title: String, text: String, discreet: Boolean, pill: Boolean = false) {
        val delay = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()
        if (delay <= 0) return
        val req = OneTimeWorkRequestBuilder<CycleReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("title" to title, "text" to text, "discreet" to discreet, "pill" to pill, "at" to at.toString()))
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork(name + "-" + at.toLocalDate(), ExistingWorkPolicy.REPLACE, req)
    }

    class CycleReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
        override fun doWork(): Result {
            channel(applicationContext)
            val discreet = inputData.getBoolean("discreet", true)
            val title = if (discreet) "Erinnerung" else inputData.getString("title") ?: "Periodenkalender"
            val text = if (discreet) "Erinnerung aus deinem Kalender – tippe zum Öffnen." else inputData.getString("text") ?: ""
            Notifications.show(applicationContext, CHANNEL, ("cycle" + inputData.getString("at")).hashCode(), title, text, "familyplaner://open/cycle")
            // Pille: dieselbe Uhrzeit in 14 Tagen nachplanen, damit es ohne App-Start weiterläuft.
            if (inputData.getBoolean("pill", false)) inputData.getString("at")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }?.let { at ->
                enqueue(WorkManager.getInstance(applicationContext), "cycle-pill-next", at.plusDays(14), inputData.getString("title") ?: "💊 Pille",
                    inputData.getString("text") ?: "", discreet, pill = true)
            }
            return Result.success()
        }
    }
}
