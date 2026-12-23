package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * Benachrichtigungen (Abschnitt 11): Der Server entscheidet anhand der Einstellungen jedes Mitglieds,
 * wer was bekommt, speichert es für die Benachrichtigungszentrale (30 Tage) und weckt die Handys
 * per UnifiedPush bzw. WebSocket. Der Weckruf selbst enthält keinen Inhalt.
 */
class NotificationService(
    private val db: Db,
    private val family: FamilyService,
    private val clock: AppClock,
    private val push: PushSender,
    private val ws: WsHub,
) {
    data class Recipient(val memberId: String, val role: Role)

    /** Für Tests: zuletzt geweckte Mitglieder. */
    @Volatile
    var lastWoken: Set<String> = emptySet()

    /**
     * Legt Benachrichtigungen an. Der Auslöser selbst bekommt keine (11.3: keine Meldung über eigene Aktionen).
     * [textFor] erlaubt unterschiedliche Texte je Empfänger (z. B. „Termin von Papa“ für Kinder); null = überspringen.
     */
    fun emit(
        familyId: String,
        recipients: Collection<Recipient>,
        kind: NotificationKind,
        title: String,
        text: String,
        deepLink: String,
        actorId: String? = null,
        groupKey: String? = null,
        chatId: String? = null,
        textFor: ((Recipient) -> Pair<String, String>?)? = null,
    ): Int {
        val now = clock.now()
        val zone = runCatching { ZoneId.of(family.familyTimezone(familyId)) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val minute = local.hour * 60 + local.minute
        val woken = mutableSetOf<String>()
        db.tx {
            recipients.distinctBy { it.memberId }.forEach { r ->
                if (r.memberId == actorId && kind != NotificationKind.TEST) return@forEach
                // Infoscreens zeigen keine Benachrichtigungen an
                // – außer Fernbefehlen der Eltern (0.16.2), die der Infoscreen still ausführt
                if (r.role == Role.DEVICE && DeviceCommands.parse(deepLink) == null) return@forEach
                val prefs = prefsOf(r.memberId)
                if (!prefs.enabled(kind, r.role)) return@forEach
                if (!kind.mandatory && (prefs.pausedUntil ?: 0) > now) return@forEach
                if (chatId != null && (prefs.mutedChats[chatId] ?: 0) > now) return@forEach
                // textFor liefert null = dieser Empfänger darf davon nichts erfahren (z. B. unsichtbarer Termin).
                val (t, b) = if (textFor != null) textFor(r) ?: return@forEach else title to text
                NotificationsTable.insert {
                    it[id] = UUID.randomUUID().toString()
                    it[NotificationsTable.familyId] = familyId
                    it[recipientId] = r.memberId
                    it[NotificationsTable.kind] = kind.name
                    it[NotificationsTable.title] = t.take(200)
                    it[body] = b.take(1000)
                    it[NotificationsTable.deepLink] = deepLink.take(300)
                    it[NotificationsTable.actorId] = actorId
                    it[NotificationsTable.groupKey] = groupKey?.take(100)
                    it[silent] = !kind.urgent && prefs.inQuietHours(minute)
                    it[createdAt] = now
                }
                woken += r.memberId
            }
        }
        wake(familyId, woken)
        return woken.size
    }

    /** Alle aktiven Mitglieder, die das Modul mindestens lesen dürfen. */
    fun readersOf(familyId: String, module: Module): List<Recipient> =
        family.activeMembers(familyId).filter { (id, role) ->
            (family.permissionsOf(id, role)[module] ?: PermissionLevel.NONE) != PermissionLevel.NONE
        }.map { Recipient(it.first, it.second) }

    fun parentsOf(familyId: String): List<Recipient> =
        family.activeMembers(familyId).filter { it.second == Role.PARENT }.map { Recipient(it.first, it.second) }

    private fun wake(familyId: String, members: Set<String>) {
        if (members.isEmpty()) return
        lastWoken = members
        val online = ws.notifyMembers(familyId, members)
        val endpoints = family.pushEndpointsOf(members).filterKeys { it !in online }.values
        if (endpoints.isNotEmpty()) push.wake(endpoints, 0, "notify")
    }

    // ---------------- Benachrichtigungszentrale ----------------

    fun list(caller: Caller, since: Long = 0): NotificationList = db.tx {
        val cutoff = clock.now() - RETENTION_MS
        val rows = NotificationsTable.selectAll()
            .where { (NotificationsTable.recipientId eq caller.memberId) and (NotificationsTable.createdAt greater maxOf(since, cutoff)) }
            .orderBy(NotificationsTable.createdAt, SortOrder.DESC)
            .limit(200)
            .map { it.toDto() }
        val unread = NotificationsTable.selectAll()
            .where { (NotificationsTable.recipientId eq caller.memberId) and NotificationsTable.readAt.isNull() and (NotificationsTable.createdAt greater cutoff) }
            .count().toInt()
        NotificationList(rows, unread)
    }

    /** 0.19.7: letzter Befehl „Display aus/an“ an diesen Infoscreen („App starten“ schaltet ebenfalls ein). */
    fun lastScreenCommand(caller: Caller): Pair<Boolean, Long>? = db.tx {
        val links = listOf(DeviceCommands.SCREEN_OFF, DeviceCommands.SCREEN_ON, DeviceCommands.START).map(DeviceCommands::link)
        NotificationsTable.selectAll()
            .where { (NotificationsTable.recipientId eq caller.memberId) and (NotificationsTable.deepLink inList links) }
            .orderBy(NotificationsTable.createdAt, SortOrder.DESC).limit(1)
            .map { (it[NotificationsTable.deepLink] == links[0]) to it[NotificationsTable.createdAt] }.firstOrNull()
    }

    /** Gelesen markieren – gilt dann auch auf den anderen Geräten desselben Mitglieds (11.6). */
    fun markRead(caller: Caller, req: MarkReadRequest) {
        val now = clock.now()
        db.tx {
            NotificationsTable.update({
                var cond: Op<Boolean> = (NotificationsTable.recipientId eq caller.memberId) and NotificationsTable.readAt.isNull()
                if (!req.all) {
                    val byId: Op<Boolean> = if (req.ids.isNotEmpty()) NotificationsTable.id inList req.ids else Op.FALSE
                    val byLink: Op<Boolean> = req.deepLink?.let { NotificationsTable.deepLink eq it } ?: Op.FALSE
                    cond = cond and (byId or byLink)
                }
                cond
            }) { it[readAt] = now }
        }
    }

    /** Verlauf leeren: löscht alle eigenen Benachrichtigungen (nur die des Aufrufers). */
    fun clear(caller: Caller): Int = db.tx {
        NotificationsTable.deleteWhere { NotificationsTable.recipientId eq caller.memberId }
    }

    // ---------------- Einstellungen ----------------

    fun prefsOf(memberId: String): NotificationPrefs = db.tx {
        NotificationPrefsTable.selectAll().where { NotificationPrefsTable.memberId eq memberId }.singleOrNull()
            ?.let { runCatching { FamilyJson.decodeFromString(NotificationPrefs.serializer(), it[NotificationPrefsTable.data]) }.getOrNull() }
            ?: NotificationPrefs()
    }

    fun prefs(caller: Caller, memberId: String): NotificationPrefs {
        checkAccess(caller, memberId)
        return prefsOf(memberId)
    }

    fun setPrefs(caller: Caller, memberId: String, prefs: NotificationPrefs): NotificationPrefs {
        checkAccess(caller, memberId)
        val old = prefsOf(memberId)
        if (!caller.isParent && old.lockedByParent) throw forbidden("Deine Eltern haben diese Einstellungen festgelegt.")
        // Nur Eltern dürfen sperren; nicht abschaltbare Arten bleiben an.
        val clean = prefs.copy(
            lockedByParent = if (caller.isParent && memberId != caller.memberId) prefs.lockedByParent else old.lockedByParent,
            overrides = prefs.overrides.filterKeys { !it.mandatory },
            quietFrom = prefs.quietFrom?.coerceIn(0, 1439),
            quietTo = prefs.quietTo?.coerceIn(0, 1439),
        )
        val json = FamilyJson.encodeToString(NotificationPrefs.serializer(), clean)
        db.tx {
            val n = NotificationPrefsTable.update({ NotificationPrefsTable.memberId eq memberId }) { it[data] = json }
            if (n == 0) NotificationPrefsTable.insert { it[NotificationPrefsTable.memberId] = memberId; it[data] = json }
        }
        return clean
    }

    private fun checkAccess(caller: Caller, memberId: String) {
        if (memberId == caller.memberId) return
        if (!caller.isParent) throw forbidden()
        if (family.activeMembers(caller.familyId).none { it.first == memberId }) throw notFound()
    }

    fun test(caller: Caller): Int = emit(
        caller.familyId, listOf(Recipient(caller.memberId, caller.role)), NotificationKind.TEST,
        "Test-Benachrichtigung", "Benachrichtigungen funktionieren ✓", "familyplaner://open/notifications", actorId = caller.memberId,
    )

    fun cleanup() {
        val cutoff = clock.now() - RETENTION_MS
        db.tx { NotificationsTable.deleteWhere { createdAt less cutoff } }
    }

    private fun ResultRow.toDto() = NotificationDto(
        id = this[NotificationsTable.id],
        // APP_UPDATE geht als TEST hinaus: Apps bis 0.13.3 kennen die Art nicht und könnten sonst die ganze Liste
        // nicht lesen. Sie zeigen die Meldung dann ganz normal an; neuere Apps erkennen sie am Deep-Link.
        kind = runCatching { NotificationKind.valueOf(this[NotificationsTable.kind]) }.getOrDefault(NotificationKind.TEST)
            .let { if (it == NotificationKind.APP_UPDATE) NotificationKind.TEST else it },
        title = this[NotificationsTable.title],
        text = this[NotificationsTable.body],
        deepLink = this[NotificationsTable.deepLink],
        actorId = this[NotificationsTable.actorId],
        createdAt = this[NotificationsTable.createdAt],
        read = this[NotificationsTable.readAt] != null,
        silent = this[NotificationsTable.silent],
        groupKey = this[NotificationsTable.groupKey],
    )

    companion object {
        const val RETENTION_MS = 30L * 86_400_000
    }
}
