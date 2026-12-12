package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Serverseitige Abläufe der Phase-3-Module (Etappe 5b):
 *  - Haushaltsbuch: Daueraufträge buchen, Warnung bei 90 % des Monatsbudgets
 *  - Medikamente: Erinnerung zur Einnahme, Meldung an die Eltern, wenn ein Kind nicht abgehakt hat
 *  - Arzttermine: Erinnerung am Vorabend und 2 Stunden vorher
 *  - Ferienplaner: 4 Wochen vor den Ferien Hinweis auf Tage ohne Betreuung
 *  - Galerie: Hinweis auf neue Fotos (gebündelt)
 */
class Phase3Service(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val holidays: HolidayService,
    private val clock: AppClock,
) {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMAN)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d. MMM", Locale.GERMAN)

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    private fun setFlag(key: String): Boolean = db.tx {
        if (MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0) false
        else { MonitorFlags.insert { it[MonitorFlags.key] = key.take(150); it[createdAt] = clock.now() }; true }
    }

    private fun hasFlag(key: String): Boolean = db.tx { MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0 }

    private inline fun <reified T> decode(s: String?): T? = s?.let { runCatching { FamilyJson.decodeFromString<T>(it) }.getOrNull() }

    private fun names(familyId: String) = family.memberNames(familyId)

    private fun roleOf(familyId: String, memberId: String): Role? = family.activeMembers(familyId).firstOrNull { it.first == memberId }?.second

    // ====================== Reaktionen auf Änderungen ======================

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        runCatching {
            when (type) {
                RecordTypes.BOOK_ENTRY -> if (!deleted) decode<BookEntryData>(new)?.let { if (!it.income) checkBudget(caller.familyId, it.date.take(7), zone(caller.familyId)) }
                RecordTypes.PHOTO -> if (!deleted && old == null) decode<PhotoData>(new)?.let { newPhoto(caller, it) }
            }
        }.onFailure { org.slf4j.LoggerFactory.getLogger("Phase3").warn("Folgeaktion fehlgeschlagen", it) }
    }

    /** Warnung, wenn ein Monatsbudget zu 90 % (bzw. ganz) ausgeschöpft ist – je Budget und Monat nur einmal pro Stufe. */
    private fun checkBudget(familyId: String, month: String, zone: ZoneId) {
        val currentMonth = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate().toString().take(7)
        if (month != currentMonth) return
        val entries = sync.recordsOfType(familyId, RecordTypes.BOOK_ENTRY, BookEntryData.serializer()).map { it.second }
        val summary = Household.summary(entries, month)
        sync.recordsOfType(familyId, RecordTypes.BUDGET, BudgetData.serializer()).forEach { (_, b) ->
            if (b.monthlyCents <= 0) return@forEach
            val spent = if (b.category == null) summary.expenseCents else summary.byCategory.firstOrNull { it.category.equals(b.category, true) }?.cents ?: 0
            val level = when { spent >= b.monthlyCents -> 100; spent * 10 >= b.monthlyCents * 9 -> 90; else -> return@forEach }
            if (!setFlag("budget:$familyId:$month:${b.category ?: "*"}:$level")) return@forEach
            val label = b.category ?: "Gesamtbudget"
            notifications.emit(
                familyId, notifications.parentsOf(familyId), NotificationKind.BUDGET,
                if (level >= 100) "Budget „$label“ aufgebraucht" else "Budget „$label“ zu 90 % ausgeschöpft",
                "${Money.format(spent)} von ${Money.format(b.monthlyCents)} in diesem Monat",
                "familyplaner://open/household",
            )
        }
    }

    private fun newPhoto(caller: Caller, p: PhotoData) {
        val album = sync.record(caller.familyId, p.albumId, AlbumData.serializer()) ?: return
        val owner = sync.recordOwner(caller.familyId, p.albumId) ?: return
        // Höchstens eine Meldung pro Album und Person in 30 Minuten (mehrere Fotos auf einmal).
        val bucket = clock.now() / 1_800_000
        if (!setFlag("gal:${p.albumId}:${caller.memberId}:$bucket")) return
        val who = names(caller.familyId)[caller.memberId] ?: "Jemand"
        val recipients = notifications.readersOf(caller.familyId, Module.GALLERY).filter { r -> Albums.visibleTo(album, owner, r.memberId, r.role == Role.PARENT) }
        notifications.emit(
            caller.familyId, recipients, NotificationKind.GALLERY,
            "Neue Fotos: ${album.title}", "$who hat Fotos hinzugefügt", "familyplaner://open/gallery/${p.albumId}",
            actorId = caller.memberId, groupKey = "album:${p.albumId}",
        )
    }

    // ====================== Hintergrundprüfung (jede Minute) ======================

    fun monitor() {
        val now = clock.now()
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            val local = Instant.ofEpochMilli(now).atZone(zone(familyId))
            runCatching { standingOrders(familyId, local) }.onFailure { log(it) }
            runCatching { medications(familyId, local) }.onFailure { log(it) }
            runCatching { appointments(familyId, local) }.onFailure { log(it) }
            runCatching { careGaps(familyId, local) }.onFailure { log(it) }
        }
    }

    private fun log(t: Throwable) = org.slf4j.LoggerFactory.getLogger("Phase3").warn("Prüfung fehlgeschlagen", t)

    private fun standingOrders(familyId: String, local: ZonedDateTime) {
        val today = local.toLocalDate()
        var booked = false
        sync.recordsOfType(familyId, RecordTypes.STANDING_ORDER, StandingOrderData.serializer()).forEach { (orderId, o) ->
            val due = Household.dueDates(o, today)
            if (due.isEmpty()) return@forEach
            val owner = sync.recordOwner(familyId, orderId) ?: return@forEach
            due.forEach { d ->
                val entry = BookEntryData(o.amountCents, o.income, o.category, d.toString(), o.text, standingId = orderId)
                sync.systemUpsert(familyId, RecordTypes.BOOK_ENTRY, BookEntryData.standingIdFor(orderId, d.toString()), owner,
                    FamilyJson.encodeToString(BookEntryData.serializer(), entry), notify = false)
            }
            sync.systemUpsert(familyId, RecordTypes.STANDING_ORDER, orderId, owner,
                FamilyJson.encodeToString(StandingOrderData.serializer(), o.copy(lastBookedOn = due.last().toString())))
            booked = true
            notifications.emit(
                familyId, notifications.parentsOf(familyId), NotificationKind.STANDING_ORDER,
                "Dauerauftrag gebucht: ${o.text}", (if (o.income) "+" else "−") + Money.format(o.amountCents) + if (due.size > 1) " (${due.size}×)" else "",
                "familyplaner://open/household",
            )
        }
        if (booked) checkBudget(familyId, today.toString().take(7), local.zone)
    }

    private fun medications(familyId: String, local: ZonedDateTime) {
        val today = local.toLocalDate()
        val nowMinute = local.hour * 60 + local.minute
        val names = names(familyId)
        sync.recordsOfType(familyId, RecordTypes.MEDICATION, MedicationData.serializer()).forEach { (medId, m) ->
            if (!Medications.activeOn(m, today)) return@forEach
            val role = roleOf(familyId, m.memberId) ?: return@forEach
            m.times.forEach { t ->
                val lt = runCatching { LocalTime.parse(t) }.getOrNull() ?: return@forEach
                val minute = lt.hour * 60 + lt.minute
                val slot = "med:$medId:$today:$t"
                val taken = sync.recordExists(MedIntakeData.idFor(medId, today.toString(), t))
                // Erinnerung zur Uhrzeit (bis 30 Minuten danach, falls der Server kurz weg war)
                if (nowMinute in minute until minute + 30 && !taken && setFlag(slot)) {
                    notifications.emit(
                        familyId, listOf(NotificationService.Recipient(m.memberId, role)), NotificationKind.MED_REMINDER,
                        "💊 ${m.name} nehmen", listOf(m.dose, "$t Uhr").filter { it.isNotBlank() }.joinToString(" · "),
                        "familyplaner://open/medication", groupKey = slot,
                    )
                }
                // Kind hat 30 Minuten nach der Erinnerung nicht abgehakt → Eltern informieren (einmal)
                if (role == Role.CHILD && nowMinute >= minute + 30 && nowMinute < minute + 180 && !taken && hasFlag(slot) && setFlag("$slot:missed")) {
                    notifications.emit(
                        familyId, notifications.parentsOf(familyId), NotificationKind.MED_MISSED,
                        "${names[m.memberId] ?: "Kind"}: ${m.name} noch nicht genommen", "Fällig um $t Uhr",
                        "familyplaner://open/medication",
                    )
                }
            }
        }
    }

    private fun appointments(familyId: String, local: ZonedDateTime) {
        val now = clock.now()
        val names = names(familyId)
        val tomorrow = local.toLocalDate().plusDays(1)
        sync.recordsOfType(familyId, RecordTypes.APPOINTMENT, AppointmentData.serializer()).forEach { (id, a) ->
            if (a.done || a.at < now) return@forEach
            val at = Instant.ofEpochMilli(a.at).atZone(local.zone)
            val role = roleOf(familyId, a.memberId) ?: return@forEach
            val recipients = (listOf(NotificationService.Recipient(a.memberId, role)) + notifications.parentsOf(familyId)).distinctBy { it.memberId }
            val who = names[a.memberId] ?: ""
            val text = listOfNotNull(who.ifBlank { null }, a.doctor, a.location).joinToString(" · ")
            if (at.toLocalDate() == tomorrow && local.hour >= 18 && setFlag("appt:$id:eve")) {
                notifications.emit(familyId, recipients, NotificationKind.APPOINTMENT,
                    "${a.kind.emoji} Morgen ${at.format(timeFmt)}: ${a.title}", text, "familyplaner://open/medication")
            }
            if (a.at - now <= 2 * 3_600_000L && setFlag("appt:$id:2h")) {
                notifications.emit(familyId, recipients, NotificationKind.APPOINTMENT,
                    "${a.kind.emoji} Um ${at.format(timeFmt)}: ${a.title}", text, "familyplaner://open/medication")
            }
        }
    }

    /** Einmal am Tag ab 9 Uhr: Ferien in 28 Tagen (oder früher) ohne Betreuung an Werktagen? */
    private fun careGaps(familyId: String, local: ZonedDateTime) {
        if (local.hour < 9) return
        val today = local.toLocalDate()
        if (!setFlag("caregap-check:$familyId:$today")) return
        val members = family.activeMembers(familyId)
        if (members.none { it.second == Role.CHILD }) return
        val parents = members.filter { it.second == Role.PARENT }.map { it.first }.toSet()
        val info = family.familyInfo(familyId)
        val list = holidays.holidays(info.bundesland, today, today.plusDays(120)).holidays
        val publicHolidays = list.filter { it.type == HolidayType.PUBLIC }
        val plans = sync.recordsOfType(familyId, RecordTypes.CARE_PLAN, CarePlanData.serializer()).map { it.second }
        list.filter { it.type == HolidayType.SCHOOL }.forEach { h ->
            val start = LocalDate.parse(h.start)
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, start)
            if (days !in 1..28) return@forEach
            val gaps = Holidays.uncoveredDays(h, plans, publicHolidays, parents)
            if (gaps.isEmpty() || !setFlag("caregap:$familyId:${h.start}")) return@forEach
            notifications.emit(
                familyId, notifications.parentsOf(familyId), NotificationKind.CARE_GAP,
                "${h.name}: ${gaps.size} Tag(e) ohne Betreuung",
                "Ab ${start.format(dayFmt)} – z. B. ${gaps.take(3).joinToString { it.format(dayFmt) }}",
                "familyplaner://open/holidays",
            )
        }
    }
}
