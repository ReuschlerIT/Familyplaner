package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.MemberStatus
import de.reuschlerit.familyplaner.shared.RecordTypes
import de.reuschlerit.familyplaner.shared.Role
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory

/**
 * Mitglied endgültig löschen („familyplaner-admin remove-member <id>“).
 *
 * Das Verwaltungsprogramm sperrt das Mitglied sofort und legt einen Auftrag an; der laufende
 * Server führt ihn aus (spätestens nach einer Minute oder beim nächsten Start). So vergibt nur
 * der Server die Abgleich-Nummern und die Handys entfernen die gelöschten Daten beim Abgleich.
 *
 * Gelöscht wird: Mitglied (ID, Name, E-Mail, Passwort), Geräte, Rechte, Standorte und Verlauf,
 * Zonen-Ereignisse, Benachrichtigungen und deren Einstellungen sowie alle Datensätze, die dem
 * Mitglied gehören oder ihm zugeordnet sind (Aufgaben-XP, Periodenkalender, Taschengeld …).
 * Erhalten bleiben Chats und Chatnachrichten sowie Medien (Fotos, Videos, Dateien, Alben).
 */
class MemberPurge(private val db: Db, private val sync: SyncService, private val clock: AppClock) {
    private val log = LoggerFactory.getLogger("MemberPurge")

    data class Result(val name: String, val records: Int)

    companion object {
        const val PREFIX = "purge:"
        val KEEP = setOf(RecordTypes.CHAT, RecordTypes.CHAT_MESSAGE, RecordTypes.PHOTO, RecordTypes.ALBUM)
    }

    /**
     * Nur entfernen (Standard ab 0.13.1, wie „Entfernen“ in der App): Mitglied sperren und abmelden,
     * alle Einträge bleiben erhalten und lassen sich in der Eltern-App einem anderen Mitglied zuweisen.
     */
    fun deactivate(memberId: String): String? = db.tx {
        val m = Members.selectAll().where { Members.id eq memberId }.singleOrNull() ?: return@tx "Kein Mitglied mit dieser ID."
        if (m[Members.role] == Role.PARENT.name && m[Members.status] == MemberStatus.ACTIVE.name) {
            val parents = Members.selectAll().where {
                (Members.familyId eq m[Members.familyId]) and (Members.role eq Role.PARENT.name) and (Members.status eq MemberStatus.ACTIVE.name)
            }.count()
            if (parents <= 1) return@tx "Das ist der letzte Elternteil der Familie – er kann nicht entfernt werden."
        }
        Members.update({ Members.id eq memberId }) { it[status] = MemberStatus.REMOVED.name }
        Devices.update({ Devices.memberId eq memberId }) { it[revoked] = true; it[refreshHash] = null; it[pollHash] = null }
        null
    }

    /**
     * Auftrag zum endgültigen Löschen anlegen (Verwaltungsprogramm, „--daten-loeschen“): Mitglied sofort sperren und abmelden.
     * Liefert eine Fehlermeldung oder null.
     */
    fun request(memberId: String): String? = db.tx {
        val m = Members.selectAll().where { Members.id eq memberId }.singleOrNull() ?: return@tx "Kein Mitglied mit dieser ID."
        if (m[Members.role] == Role.PARENT.name && m[Members.status] == MemberStatus.ACTIVE.name) {
            val parents = Members.selectAll().where {
                (Members.familyId eq m[Members.familyId]) and (Members.role eq Role.PARENT.name) and (Members.status eq MemberStatus.ACTIVE.name)
            }.count()
            if (parents <= 1) return@tx "Das ist der letzte Elternteil der Familie – er kann nicht gelöscht werden."
        }
        Members.update({ Members.id eq memberId }) { it[status] = MemberStatus.REMOVED.name }
        Devices.update({ Devices.memberId eq memberId }) { it[revoked] = true; it[refreshHash] = null; it[pollHash] = null }
        MonitorFlags.insertIgnore { it[key] = PREFIX + memberId; it[createdAt] = clock.now() }
        null
    }

    fun exists(memberId: String): Boolean = db.tx { Members.selectAll().where { Members.id eq memberId }.count() > 0 }

    /** Offene Aufträge ausführen (Server: beim Start und jede Minute). */
    fun runPending(): List<Result> {
        val ids = db.tx { MonitorFlags.selectAll().where { MonitorFlags.key like "$PREFIX%" }.map { it[MonitorFlags.key].removePrefix(PREFIX) } }
        return ids.mapNotNull { id ->
            runCatching { purge(id) }.onFailure { log.warn("Löschen von Mitglied {} fehlgeschlagen", id, it) }.getOrNull()
        }
    }

    /** Mitglied und seine Daten löschen. Chats und Medien bleiben erhalten. */
    fun purge(memberId: String): Result? {
        val member = db.tx { Members.selectAll().where { Members.id eq memberId }.singleOrNull() }
        if (member == null) {
            db.tx { MonitorFlags.deleteWhere { key eq PREFIX + memberId } }
            return null
        }
        val familyId = member[Members.familyId]
        val name = member[Members.name]
        val records = sync.purgeMember(familyId, memberId, KEEP)
        db.tx {
            Devices.deleteWhere { Devices.memberId eq memberId }
            PermissionsTable.deleteWhere { PermissionsTable.memberId eq memberId }
            LocationSettingsTable.deleteWhere { LocationSettingsTable.memberId eq memberId }
            Locations.deleteWhere { Locations.memberId eq memberId }
            ZoneState.deleteWhere { ZoneState.memberId eq memberId }
            ZoneEvents.deleteWhere { ZoneEvents.memberId eq memberId }
            NotificationsTable.deleteWhere { recipientId eq memberId }
            NotificationsTable.update({ NotificationsTable.actorId eq memberId }) { it[actorId] = null }
            NotificationPrefsTable.deleteWhere { NotificationPrefsTable.memberId eq memberId }
            Invites.update({ Invites.usedBy eq memberId }) { it[usedBy] = null }
            MonitorFlags.deleteWhere { key like "%$memberId%" }
            Members.deleteWhere { id eq memberId }
        }
        log.info("Mitglied {} endgültig gelöscht ({} Datensätze; Chats und Medien bleiben)", memberId, records)
        return Result(name, records)
    }
}
