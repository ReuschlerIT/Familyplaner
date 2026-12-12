package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Serverseitige Abläufe der Phase-2-Module:
 *  - Taschengeld: automatische Gutschrift, Bonus für erledigte Aufgaben
 *  - Fahrdienst: wöchentliche Fahrten anlegen, „Ich fahre“-Meldung, Erinnerungen, „noch niemand eingetragen“
 *  - Geburtstage: Erinnerung 7 Tage vorher und am Tag selbst
 *  - Essenswünsche an die Eltern
 */
class ModulesService(
    private val db: Db,
    private val family: FamilyService,
    private val sync: SyncService,
    private val notifications: NotificationService,
    private val clock: AppClock,
) {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMAN)
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d. MMM", Locale.GERMAN)

    private fun zone(familyId: String): ZoneId = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))

    private fun setFlag(key: String): Boolean = db.tx {
        if (MonitorFlags.selectAll().where { MonitorFlags.key eq key }.count() > 0) false
        else { MonitorFlags.insert { it[MonitorFlags.key] = key; it[createdAt] = clock.now() }; true }
    }

    private inline fun <reified T> decode(s: String?): T? = s?.let { runCatching { FamilyJson.decodeFromString<T>(it) }.getOrNull() }

    // ====================== Reaktionen auf Änderungen ======================

    fun onChange(caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) {
        runCatching {
            when (type) {
                RecordTypes.TASK -> if (!deleted) taskBonus(caller.familyId, id, decode(old), decode(new))
                RecordTypes.RIDE -> if (!deleted) rideTaken(caller, id, decode(old), decode(new))
                RecordTypes.MEAL_WISH -> if (!deleted && old == null) decode<MealWishData>(new)?.let { mealWish(caller, id, it) }
            }
        }.onFailure { org.slf4j.LoggerFactory.getLogger("Modules").warn("Folgeaktion fehlgeschlagen", it) }
    }

    private fun account(familyId: String, memberId: String): AllowanceAccountData? =
        sync.record(familyId, AllowanceAccountData.idFor(memberId), AllowanceAccountData.serializer())

    /** Bonus fürs Erledigen: Punkte × Betrag pro Punkt. Wird beim Zurücknehmen wieder abgezogen. */
    private fun taskBonus(familyId: String, taskId: String, old: TaskData?, new: TaskData?) {
        new ?: return
        val txId = AllowanceTxData.bonusIdFor(taskId)
        val wasDone = old?.doneAt != null
        val isDone = new.doneAt != null
        if (!wasDone && isDone && new.points > 0) {
            val who = new.doneBy ?: new.assigneeId ?: return
            val acc = account(familyId, who) ?: return
            if (acc.centsPerPoint <= 0) return
            val amount = acc.centsPerPoint * new.points
            val tx = AllowanceTxData(who, amount, "Aufgabe: ${new.title}".take(120), clock.now(), AllowanceTxKind.TASK_BONUS, taskId)
            sync.systemUpsert(familyId, RecordTypes.ALLOWANCE_TX, txId, who, FamilyJson.encodeToString(AllowanceTxData.serializer(), tx))
            notifications.emit(
                familyId, listOf(NotificationService.Recipient(who, Role.CHILD)), NotificationKind.ALLOWANCE,
                "Taschengeld: +${Money.format(amount)}", "Bonus für „${new.title}“", "familyplaner://open/allowance",
            )
        } else if (wasDone && !isDone) {
            sync.systemUpsert(familyId, RecordTypes.ALLOWANCE_TX, txId, "", null, deleted = true)
        }
    }

    private fun rideText(r: RideData, names: Map<String, String>, zone: ZoneId): String {
        val kids = r.childIds.mapNotNull { names[it] }.joinToString(" & ").ifEmpty { "Kind" }
        val verb = if (r.direction == RideDirection.BACK) "holt $kids ab" else "fährt $kids"
        val t = Instant.ofEpochMilli(r.at).atZone(zone)
        return "$verb – ${r.destination}, ${t.format(dayFmt)} ${t.format(timeFmt)} Uhr"
    }

    private fun rideTaken(caller: Caller, id: String, old: RideData?, new: RideData?) {
        new ?: return
        if (new.weekly || new.driverId == null || new.driverId == old?.driverId) return
        val names = family.memberNames(caller.familyId)
        val driver = names[new.driverId] ?: "Jemand"
        val readers = notifications.readersOf(caller.familyId, Module.RIDES)
        val recipients = readers.filter { it.memberId in new.childIds || it.role == Role.PARENT }
        notifications.emit(
            caller.familyId, recipients, NotificationKind.RIDE_TAKEN,
            "$driver ${rideText(new, names, zone(caller.familyId)).substringBefore(" – ")}",
            rideText(new, names, zone(caller.familyId)).substringAfter(" – "),
            "familyplaner://open/ride/$id", actorId = caller.memberId,
        )
    }

    private fun mealWish(caller: Caller, id: String, w: MealWishData) {
        val name = family.memberNames(caller.familyId)[w.memberId] ?: "Jemand"
        notifications.emit(
            caller.familyId, notifications.parentsOf(caller.familyId), NotificationKind.MEAL_WISH,
            "$name wünscht sich: ${w.title}", "Im Essensplan unter „Wünsche“", "familyplaner://open/meals/wishes", actorId = caller.memberId,
        )
    }

    // ====================== Hintergrundprüfung (jede Minute) ======================

    fun monitor() {
        val now = clock.now()
        db.tx { Families.selectAll().map { it[Families.id] } }.forEach { familyId ->
            val tz = zone(familyId)
            val local = Instant.ofEpochMilli(now).atZone(tz)
            runCatching { allowance(familyId, local) }
            runCatching { rides(familyId, local) }
            runCatching { birthdays(familyId, local) }
        }
    }

    private fun allowance(familyId: String, local: ZonedDateTime) {
        val today = local.toLocalDate()
        val active = family.activeMembers(familyId).map { it.first }.toSet()
        sync.recordsOfType(familyId, RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer()).forEach { (accId, acc) ->
            if (!acc.active || acc.amountCents <= 0 || acc.memberId !in active) return@forEach
            val last = acc.lastPaidOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today.minusDays(1)
            val due = Allowances.dueDates(acc, last, today)
            if (due.isEmpty()) {
                if (acc.lastPaidOn == null) save(familyId, accId, acc.copy(lastPaidOn = today.minusDays(1).toString()))
                return@forEach
            }
            due.forEach { d ->
                val tx = AllowanceTxData(acc.memberId, acc.amountCents, "Taschengeld", clock.now(), AllowanceTxKind.AUTO)
                sync.systemUpsert(familyId, RecordTypes.ALLOWANCE_TX, AllowanceTxData.autoIdFor(acc.memberId, d.toString()), acc.memberId,
                    FamilyJson.encodeToString(AllowanceTxData.serializer(), tx), notify = false)
            }
            save(familyId, accId, acc.copy(lastPaidOn = today.toString()))
            notifications.emit(
                familyId, listOf(NotificationService.Recipient(acc.memberId, Role.CHILD)), NotificationKind.ALLOWANCE,
                "Taschengeld: +${Money.format(acc.amountCents * due.size)}", "Dein Taschengeld ist da.", "familyplaner://open/allowance",
            )
        }
    }

    private fun save(familyId: String, id: String, acc: AllowanceAccountData) {
        val owner = sync.recordOwner(familyId, id) ?: acc.memberId
        sync.systemUpsert(familyId, RecordTypes.ALLOWANCE_ACCOUNT, id, owner, FamilyJson.encodeToString(AllowanceAccountData.serializer(), acc))
    }

    private fun rides(familyId: String, local: ZonedDateTime) {
        val tz = local.zone
        val now = local.toInstant().toEpochMilli()
        val today = local.toLocalDate()
        val all = sync.recordsOfType(familyId, RecordTypes.RIDE, RideData.serializer())

        // 1. Wöchentliche Vorlagen → einzelne Fahrten für die nächsten 14 Tage
        all.filter { it.second.weekly && !it.second.cancelled }.forEach { (templateId, t) ->
            val start = Instant.ofEpochMilli(t.at).atZone(tz)
            for (i in 0..13) {
                val date = today.plusDays(i.toLong())
                if (date.dayOfWeek != start.dayOfWeek || date.isBefore(start.toLocalDate())) continue
                val instanceId = RideData.instanceIdFor(templateId, date.toString())
                if (sync.recordOwner(familyId, instanceId) != null) continue
                val at = date.atTime(start.toLocalTime()).atZone(tz).toInstant().toEpochMilli()
                val ret = t.returnAt?.let { r ->
                    val rt = Instant.ofEpochMilli(r).atZone(tz)
                    date.atTime(rt.toLocalTime()).atZone(tz).toInstant().toEpochMilli()
                }
                val instance = t.copy(at = at, returnAt = ret, weekly = false, templateId = templateId)
                sync.systemUpsert(familyId, RecordTypes.RIDE, instanceId, sync.recordOwner(familyId, templateId) ?: "",
                    FamilyJson.encodeToString(RideData.serializer(), instance))
            }
        }

        val names by lazy { family.memberNames(familyId) }
        // Neu angelegte Fahrten gleich mitprüfen
        sync.recordsOfType(familyId, RecordTypes.RIDE, RideData.serializer()).filter { !it.second.weekly && !it.second.cancelled }.forEach { (id, r) ->
            val rideDate = Instant.ofEpochMilli(r.at).atZone(tz).toLocalDate()
            // 2. Am Vorabend ab 18 Uhr: noch niemand eingetragen
            if (r.driverId == null && rideDate == today.plusDays(1) && local.hour >= 18 && setFlag("rideopen:$id")) {
                val kids = r.childIds.mapNotNull { names[it] }.joinToString(" & ")
                notifications.emit(
                    familyId, notifications.parentsOf(familyId), NotificationKind.RIDE_OPEN,
                    "Noch niemand fährt: $kids → ${r.destination}",
                    "Morgen ${Instant.ofEpochMilli(r.at).atZone(tz).format(timeFmt)} Uhr – „Ich fahre“ antippen",
                    "familyplaner://open/ride/$id",
                )
            }
            // 3. Erinnerung an den Fahrer 30 Minuten vorher (auch für die Rückfahrt)
            val driver = r.driverId ?: return@forEach
            listOfNotNull(r.at to "", r.returnAt?.let { it to "-back" }).forEach { (time, suffix) ->
                if (time - now in 0..30 * 60_000L && setFlag("ridereminder:$id$suffix")) {
                    val role = family.activeMembers(familyId).firstOrNull { it.first == driver }?.second ?: Role.PARENT
                    notifications.emit(
                        familyId, listOf(NotificationService.Recipient(driver, role)), NotificationKind.RIDE_REMINDER,
                        "Gleich losfahren: ${r.destination}",
                        "${r.childIds.mapNotNull { names[it] }.joinToString(" & ")} · ${Instant.ofEpochMilli(time).atZone(tz).format(timeFmt)} Uhr",
                        "familyplaner://open/ride/$id",
                    )
                }
            }
        }
    }

    private fun birthdays(familyId: String, local: ZonedDateTime) {
        if (local.hour < 8) return
        val today = local.toLocalDate()
        val members = db.tx {
            Members.selectAll().where { (Members.familyId eq familyId) and (Members.status eq MemberStatus.ACTIVE.name) }
                .mapNotNull { row -> row[Members.birthday]?.let { Triple(row[Members.id], row[Members.name], it) } }
        }
        val people = members.map { Triple(it.first, it.second, it.third) to true } +
            sync.recordsOfType(familyId, RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer()).map { (id, p) -> Triple(id, p.name, p.date) to false }
        val readers = notifications.readersOf(familyId, Module.BIRTHDAYS)
        people.forEach { (p, isMember) ->
            val (id, name, date) = p
            val info = Birthdays.parse(date) ?: return@forEach
            val days = Birthdays.daysUntil(info, today)
            if (days != 0L && days != 7L) return@forEach
            if (!setFlag("bday:$id:${Birthdays.next(info, today)}:$days")) return@forEach
            notifications.emit(
                familyId, readers, NotificationKind.BIRTHDAY,
                Birthdays.describe(name, info, today),
                if (days == 0L) (if (isMember) "„Gratulieren“ öffnet den Chat." else "Nicht vergessen zu gratulieren!") else "Schon ein Geschenk? Ideen und Wunschzettel ansehen.",
                "familyplaner://open/birthdays",
                // Die Person selbst bekommt keine Erinnerung an den eigenen Geburtstag.
                actorId = if (isMember) id else null,
            )
        }
    }
}
