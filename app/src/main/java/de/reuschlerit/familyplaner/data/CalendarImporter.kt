package de.reuschlerit.familyplaner.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.shared.ChildVisibility
import de.reuschlerit.familyplaner.shared.EventData
import de.reuschlerit.familyplaner.shared.RecordTypes
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import de.reuschlerit.familyplaner.shared.Role
import javax.inject.Singleton

/**
 * Import aus dem Samsung Kalender bzw. allen Kalendern auf dem Handy (Abschnitt 3.8).
 * Samsung, Google, Outlook und lokale Kalender liegen alle im Android-Kalenderspeicher (READ_CALENDAR).
 * Jeder Termin-Zeitpunkt bekommt eine feste ID → erneuter Import erzeugt keine Doppelten.
 * „Laufend abgleichen“: neue, geänderte und gelöschte Termine werden beim Hintergrund-Abgleich übernommen.
 * Von Eltern einzeln geänderte Sichtbarkeit bleibt erhalten.
 */
@Singleton
class CalendarImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sync: SyncRepository,
    private val store: SessionStore,
    private val account: AccountRepository,
) {
    data class DeviceCalendar(val id: Long, val name: String, val account: String, val color: Int)

    private val prefs = context.getSharedPreferences("calendar_import", Context.MODE_PRIVATE)

    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(): List<DeviceCalendar> {
        if (!hasPermission()) return emptyList()
        val out = mutableListOf<DeviceCalendar>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) out += DeviceCalendar(c.getLong(0), c.getString(1) ?: "Kalender", c.getString(2) ?: "", c.getInt(3))
        }
        return out
    }

    /** Gewählte Kalender mit ihrer Standard-Sichtbarkeit für Kinder. */
    fun selection(): Map<Long, ChildVisibility> =
        prefs.getStringSet("selected", emptySet())!!.mapNotNull { entry ->
            val (id, vis) = entry.split(":").let { it.getOrNull(0)?.toLongOrNull() to it.getOrNull(1) }
            id?.let { it to (runCatching { ChildVisibility.valueOf(vis ?: "") }.getOrNull() ?: ChildVisibility.FULL) }
        }.toMap()

    var ongoing: Boolean
        get() = prefs.getBoolean("ongoing", true)
        set(v) = prefs.edit().putBoolean("ongoing", v).apply()

    fun saveSelection(selection: Map<Long, ChildVisibility>) {
        prefs.edit().putStringSet("selected", selection.map { "${it.key}:${it.value.name}" }.toSet()).apply()
    }

    /** Importiert alle gewählten Kalender (ein Jahr voraus, 30 Tage zurück). Liefert die Anzahl neuer/geänderter Termine. */
    suspend fun importSelected(): Int {
        if (!hasPermission()) return 0
        val me = store.session.value?.memberId ?: return 0
        val selection = selection()
        if (selection.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val from = now - 30L * 86_400_000
        val to = now + 365L * 86_400_000
        var changed = 0
        // Importierte Termine gehören allen Eltern: so sehen und bearbeiten sie alle Elternteile gemeinsam.
        val parents = runCatching { account.members.first().filter { it.role == Role.PARENT }.map { it.id } }.getOrDefault(emptyList())
        val owners = (listOf(me) + parents).distinct()

        val existing = sync.items(RecordTypes.EVENT, EventData.serializer())
            .filter { it.ownerId == me && it.data.sourceId?.startsWith("device:") == true }
        val seen = mutableSetOf<String>()

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(from.toString()).appendPath(to.toString()).build()
        context.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.ALL_DAY,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val calId = c.getLong(1)
                val defaultVisibility = selection[calId] ?: continue
                val external = "${c.getLong(0)}:${c.getLong(2)}"
                val source = "device:$calId"
                val id = UUID.nameUUIDFromBytes("import:$me:$source:$external".toByteArray()).toString()
                seen += id
                val allDay = c.getInt(7) == 1
                // Ganztägige Termine speichert Android in UTC-Mitternacht → in lokale Mitternacht umrechnen.
                val tzShift = if (allDay) -java.util.TimeZone.getDefault().getOffset(c.getLong(2)).toLong() else 0L
                val old = existing.firstOrNull { it.id == id }?.data
                val data = EventData(
                    title = c.getString(4)?.ifBlank { null } ?: "(ohne Titel)",
                    start = c.getLong(2) + tzShift,
                    end = c.getLong(3) + tzShift,
                    allDay = allDay,
                    location = c.getString(5)?.ifBlank { null },
                    notes = c.getString(6)?.ifBlank { null }?.take(2000),
                    memberIds = old?.memberIds?.takeIf { it != listOf(me) } ?: owners,
                    reminderMinutes = old?.reminderMinutes,
                    childVisibility = if (old?.visibilityManuallySet == true) old.childVisibility else defaultVisibility,
                    childVisibilityOverrides = if (old?.visibilityManuallySet == true) old.childVisibilityOverrides else emptyMap(),
                    visibilityManuallySet = old?.visibilityManuallySet ?: false,
                    sourceId = source,
                    externalEventId = external,
                )
                if (old != data) {
                    sync.save(RecordTypes.EVENT, EventData.serializer(), data, id)
                    changed++
                }
            }
        }
        // Im Gerätekalender gelöschte Termine (im betrachteten Zeitraum) entfernen.
        existing.filter { it.id !in seen && it.data.start in from..to && it.data.sourceId?.removePrefix("device:")?.toLongOrNull() in selection.keys }
            .forEach { sync.delete(it.id); changed++ }
        prefs.edit().putLong("last_import", now).apply()
        return changed
    }

    /**
     * Alle importierten Termine löschen (für einen sauberen Neuimport). Eltern löschen die Importe aller,
     * sonst nur die eigenen. Liefert die Anzahl.
     */
    suspend fun clearImported(allMembers: Boolean): Int {
        val me = store.session.value?.memberId ?: return 0
        val list = sync.items(RecordTypes.EVENT, EventData.serializer())
            .filter { it.data.sourceId?.startsWith("device:") == true && (allMembers || it.ownerId == me) }
        list.forEach { sync.delete(it.id) }
        prefs.edit().remove("last_import").apply()
        return list.size
    }

    val lastImport: Long get() = prefs.getLong("last_import", 0)
}
