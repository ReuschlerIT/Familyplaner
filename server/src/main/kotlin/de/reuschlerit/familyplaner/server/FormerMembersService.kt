package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.selectAll

/**
 * Daten ehemaliger Mitglieder (0.13.1): Beim Entfernen eines Mitglieds bleiben alle Einträge
 * erhalten. Eltern sehen sie hier und können sie einem anderen Mitglied zuweisen
 * (z. B. Stundenplan, Taschengeld, Kinderschutz-Regeln an ein neues Kind) oder endgültig löschen.
 */
class FormerMembersService(private val db: Db, private val family: FamilyService, private val sync: SyncService) {

    private data class Known(val all: Set<String>, val active: Map<String, Role>, val removed: Map<String, ResultRowLite>)
    private data class ResultRowLite(val name: String, val role: Role, val color: String)

    private fun known(familyId: String): Known = db.tx {
        val rows = Members.selectAll().where { Members.familyId eq familyId }.toList()
        Known(
            all = rows.map { it[Members.id] }.toSet(),
            active = rows.filter { it[Members.status] == MemberStatus.ACTIVE.name }.associate { it[Members.id] to Role.valueOf(it[Members.role]) },
            removed = rows.filter { it[Members.status] == MemberStatus.REMOVED.name && it[Members.role] != Role.DEVICE.name }
                .associate { it[Members.id] to ResultRowLite(it[Members.name], Role.valueOf(it[Members.role]), it[Members.color]) },
        )
    }

    fun list(caller: Caller): List<FormerMemberDto> {
        family.requireParent(caller)
        val k = known(caller.familyId)
        val scan = sync.formerScan(caller.familyId, k.all, k.removed.keys)
        return scan.filter { it.value.isNotEmpty() }.map { (id, counts) ->
            val m = k.removed[id]
            FormerMemberDto(id, m?.name, m?.role, m?.color, counts)
        }.sortedWith(compareBy({ it.name == null }, { it.name?.lowercase() }))
    }

    fun transfer(caller: Caller, old: String, req: MemberTransferRequest): MemberTransferResult {
        family.requireParent(caller)
        val k = known(caller.familyId)
        if (old in k.active) throw badRequest("still_active", "Das Mitglied ist noch in der Familie. Nur Daten entfernter Mitglieder lassen sich übertragen.")
        val targetRole = k.active[req.to] ?: throw badRequest("bad_target", "Ziel ist kein aktives Mitglied der Familie.")
        if (targetRole == Role.DEVICE) throw badRequest("bad_target", "Einem Infoscreen-Gerät lassen sich keine Daten zuweisen.")
        val counts = sync.formerScan(caller.familyId, k.all, k.removed.keys)[old] ?: emptyMap()
        if (counts.isEmpty() && !req.permissions) throw notFound()
        val types = (req.types.ifEmpty { MemberTransfer.defaultTypes(counts) }).filter { it in RecordTypes.all && it !in MemberTransfer.NEVER }.toSet()
        val result = if (types.isEmpty()) MemberTransferResult(0, 0, 0) else sync.transferMember(caller.familyId, old, req.to, types, req.replace)
        var perms = false
        if (req.permissions && targetRole == Role.CHILD && k.removed[old]?.role == Role.CHILD) {
            val stored = db.tx { PermissionsTable.selectAll().where { PermissionsTable.memberId eq old }.count() }
            if (stored > 0) {
                val levels = family.permissionsOf(old, Role.CHILD)
                db.tx { family.setPermissionsTx(req.to, levels) }
                perms = true
            }
        }
        return result.copy(permissions = perms)
    }

    /** Restliche Einträge eines ehemaligen Mitglieds endgültig löschen (Chats und Medien bleiben). */
    fun forget(caller: Caller, old: String): Int {
        family.requireParent(caller)
        val k = known(caller.familyId)
        if (old in k.active) throw badRequest("still_active", "Das Mitglied ist noch in der Familie.")
        val n = sync.purgeMember(caller.familyId, old, MemberPurge.KEEP)
        // Das Mitglied selbst bleibt als „entfernt“ stehen (Name für alte Chats); ohne Einträge taucht es hier nicht mehr auf.
        if (old in k.removed) db.tx { PermissionsTable.deleteWhere { PermissionsTable.memberId eq old } }
        return n
    }
}
