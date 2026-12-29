package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.jetbrains.exposed.sql.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Abgleich aller Modul-Datensätze.
 *  - push: Geräte schicken Änderungen; der Server prüft Typ, Rechte und Besitz und vergibt eine fortlaufende Nummer (seq).
 *  - pull: Geräte holen alles mit seq > since. Für Kinder wird dabei gefiltert (Rechte, Termin-Sichtbarkeit).
 * Konflikte: die zuletzt beim Server angekommene Änderung gewinnt.
 */
class SyncService(
    private val db: Db,
    private val family: FamilyService,
    private val clock: AppClock,
) {
    private val seq = AtomicLong(db.tx { Records.select(Records.seq.max()).singleOrNull()?.get(Records.seq.max()) ?: 0L })

    /** Wird nach jeder angenommenen Änderung aufgerufen (WebSocket-Hinweis, Push). */
    var onChanged: (familyId: String, seq: Long, sourceDevice: String) -> Unit = { _, _, _ -> }

    /** Nach jeder angenommenen Änderung (für Benachrichtigungen und Zonen). Alte/neue Daten als JSON. */
    var onRecordChanged: (caller: Caller, type: String, id: String, old: String?, new: String?, deleted: Boolean) -> Unit = { _, _, _, _, _, _ -> }

    /** [trusted]: Spielstand, den der Server selbst ausgerechnet hat (Malen & Raten, 0.25.0). */
    fun push(caller: Caller, req: PushRequest, trusted: Boolean = false): PushResponse {
        if (req.changes.size > 500) throw badRequest("too_many", "Höchstens 500 Änderungen pro Anfrage.")
        val perms = family.permissionsFor(caller)
        val results = req.changes.map { change -> runCatching { applyChange(caller, perms, change, trusted) }.onSuccess { r ->
            r.second?.let { (old, new) -> runCatching { onRecordChanged(caller, change.type, change.id, old, new, change.deleted) } }
        }.map { it.first }.getOrElse { e ->
            PushResult(change.id, accepted = false, error = (e as? ApiException)?.code ?: "invalid")
        } }
        val latest = seq.get()
        if (results.any { it.accepted }) onChanged(caller.familyId, latest, caller.deviceId)
        return PushResponse(results, latest)
    }

    private fun applyChange(caller: Caller, perms: Map<Module, PermissionLevel>, change: PushChange, trusted: Boolean = false): Pair<PushResult, Pair<String?, String?>?> {
        if (!change.id.matches(Regex("[0-9a-fA-F-]{36}"))) throw badRequest("bad_id", "Ungültige ID")
        val spec = RecordTypes.all[change.type] ?: throw badRequest("unknown_type", "Unbekannter Typ")
        if (caller.gamesOnly && spec.module != Module.GAMES) throw forbidden()
        val level = perms[spec.module] ?: PermissionLevel.NONE

        return db.tx {
            val existing = Records.selectAll().where { Records.id eq change.id }.singleOrNull()
            if (existing != null && (existing[Records.familyId] != caller.familyId || existing[Records.type] != change.type)) {
                throw forbidden()
            }
            var data: JsonElement? = if (change.deleted) null else (change.data ?: throw badRequest("missing_data", "Daten fehlen"))
            if (data != null) {
                // Prüfen, dass die Daten zum Typ passen, und normalisiert speichern.
                @Suppress("UNCHECKED_CAST")
                val ser = spec.serializer as kotlinx.serialization.KSerializer<Any>
                val parsed = FamilyJson.decodeFromJsonElement(ser, data)
                data = FamilyJson.encodeToJsonElement(ser, parsed)
            }
            data = authorize(caller, level, spec.type, change.id, existing, data, change.deleted, trusted)

            // Wiederkehrende Aufgabe erledigt → der Server legt die nächste an (auch wenn ein Kind nur abhaken darf).
            var spawn: TaskData? = null
            if (spec.type == RecordTypes.TASK && data != null) {
                val t = FamilyJson.decodeFromJsonElement<TaskData>(data)
                val rule = Recurrences.parse(t.recurrence)
                if (t.doneAt != null && rule != null && !t.nextCreated) {
                    data = FamilyJson.encodeToJsonElement(t.copy(nextCreated = true))
                    spawn = nextTask(t, rule, familyZone(caller.familyId))
                }
            }

            val next = seq.incrementAndGet()
            val now = clock.now()
            if (existing == null) {
                Records.insert {
                    it[id] = change.id
                    it[familyId] = caller.familyId
                    it[type] = change.type
                    it[module] = spec.module.name
                    it[ownerId] = caller.memberId
                    it[Records.data] = DataCipher.seal(change.type, data?.toString())
                    it[deleted] = change.deleted
                    it[Records.seq] = next
                    it[updatedAt] = now
                    it[updatedBy] = caller.memberId
                }
            } else {
                Records.update({ Records.id eq change.id }) {
                    it[Records.data] = if (change.deleted) existing[Records.data] else DataCipher.seal(change.type, data?.toString())
                    it[deleted] = change.deleted
                    it[Records.seq] = next
                    it[updatedAt] = now
                    it[updatedBy] = caller.memberId
                }
            }
            spawn?.let { t ->
                val owner = existing?.get(Records.ownerId) ?: caller.memberId
                val spawnSeq = seq.incrementAndGet()
                Records.insert {
                    it[id] = UUID.randomUUID().toString()
                    it[familyId] = caller.familyId
                    it[type] = RecordTypes.TASK
                    it[module] = Module.TASKS.name
                    it[ownerId] = owner
                    it[Records.data] = FamilyJson.encodeToString(TaskData.serializer(), t)
                    it[deleted] = false
                    it[Records.seq] = spawnSeq
                    it[updatedAt] = now
                    it[updatedBy] = caller.memberId
                }
            }
            val oldJson = existing?.takeIf { !it[Records.deleted] }?.recordData()
            if (spec.type == RecordTypes.CYCLE_SETTINGS) {
                // Freigabe geändert: alle Zyklus-Datensätze neu ausliefern, damit sie bei Entzug von den Geräten verschwinden.
                val before = oldJson?.let { runCatching { FamilyJson.decodeFromString<CycleSettingsData>(it) }.getOrNull() }
                val after = data?.let { FamilyJson.decodeFromJsonElement<CycleSettingsData>(it) }
                if (before?.sharedWith != after?.sharedWith || before?.shareDetails != after?.shareDetails) {
                    Records.selectAll().where {
                        (Records.familyId eq caller.familyId) and (Records.ownerId eq caller.memberId) and
                            (Records.type inList listOf(RecordTypes.CYCLE_PERIOD, RecordTypes.CYCLE_DAY))
                    }.map { it[Records.id] }.forEach { rid ->
                        val s2 = seq.incrementAndGet()
                        Records.update({ Records.id eq rid }) { it[Records.seq] = s2 }
                    }
                }
            }
            PushResult(change.id, accepted = true, seq = next) to (oldJson to data?.toString())
        }
    }

    // ---------- Hilfen für Benachrichtigungen ----------

    fun chatMembersPublic(familyId: String, chatId: String): List<String>? = db.tx { runCatching { chatMembers(familyId, chatId) }.getOrDefault(emptyList()) }

    fun chat(familyId: String, chatId: String): ChatData? = db.tx {
        Records.selectAll().where { (Records.id eq chatId) and (Records.familyId eq familyId) and (Records.type eq RecordTypes.CHAT) }.singleOrNull()
            ?.let { decodeStored<ChatData>(it) }
    }

    fun recordOwner(familyId: String, id: String): String? = db.tx {
        Records.selectAll().where { (Records.id eq id) and (Records.familyId eq familyId) }.singleOrNull()?.get(Records.ownerId)
    }

    /** Ein einzelner, nicht gelöschter Datensatz. */
    fun <T> record(familyId: String, type: String, id: String, serializer: kotlinx.serialization.KSerializer<T>): T? = db.tx {
        Records.selectAll().where { (Records.id eq id) and (Records.familyId eq familyId) and (Records.type eq type) and (Records.deleted eq false) }.singleOrNull()
            ?.recordData()?.let { d -> runCatching { FamilyJson.decodeFromString(serializer, d) }.getOrNull() }
    }

    /** Alle nicht gelöschten Datensätze eines Typs einer Familie (z. B. Zonen). */
    fun <T> recordsOfType(familyId: String, type: String, serializer: kotlinx.serialization.KSerializer<T>): List<Pair<String, T>> = db.tx {
        Records.selectAll().where { (Records.familyId eq familyId) and (Records.type eq type) and (Records.deleted eq false) }
            .mapNotNull { row -> row.recordData()?.let { d -> runCatching { row[Records.id] to FamilyJson.decodeFromString(serializer, d) }.getOrNull() } }
    }

    /** Wie [recordsOfType], zusätzlich mit Besitzer (id, ownerId, Daten). */
    fun <T> recordsWithOwner(familyId: String, type: String, serializer: kotlinx.serialization.KSerializer<T>): List<Triple<String, String, T>> = db.tx {
        Records.selectAll().where { (Records.familyId eq familyId) and (Records.type eq type) and (Records.deleted eq false) }
            .mapNotNull { row -> row.recordData()?.let { d -> runCatching { Triple(row[Records.id], row[Records.ownerId], FamilyJson.decodeFromString(serializer, d)) }.getOrNull() } }
    }

    private fun nextTask(t: TaskData, rule: Recurrence, zone: ZoneId): TaskData {
        val base = t.dueAt ?: t.doneAt!!
        var due = Recurrences.next(base, rule, zone)
        // Liegt der nächste Termin schon in der Vergangenheit (spät erledigt), auf die Zukunft vorrücken.
        var guard = 0
        while (due < clock.now() && guard++ < 1000) due = Recurrences.next(due, rule, zone)
        val assignee = if (t.rotation.isNotEmpty()) {
            val i = t.rotation.indexOf(t.assigneeId)
            t.rotation[(i + 1).mod(t.rotation.size)]
        } else t.assigneeId
        return t.copy(dueAt = due, assigneeId = assignee, doneAt = null, doneBy = null, nextCreated = false)
    }

    private fun familyZone(familyId: String): ZoneId =
        Families.selectAll().where { Families.id eq familyId }.singleOrNull()?.get(Families.timezone)
            ?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.of("Europe/Berlin")

    /**
     * Infoscreen (Rolle DEVICE): ändert nur, was die Eltern bei seinen Karten erlaubt haben (dann hat er Schreibrecht):
     * Aufgaben abhaken (Punkte bekommt, wem die Aufgabe gehört) und Einträge der Einkaufsliste anlegen oder abhaken.
     * Löschen, Bearbeiten und alles andere ist verboten.
     */
    private fun Transaction.authorizeDevice(caller: Caller, level: PermissionLevel, type: String, existing: ResultRow?, data: JsonElement?, deleting: Boolean): JsonElement? {
        requireLevel(level, PermissionLevel.WRITE)
        if (deleting || data == null) throw forbidden()
        when (type) {
            RecordTypes.TASK -> {
                val old = decodeStored<TaskData>(existing) ?: throw forbidden()
                val new = FamilyJson.decodeFromJsonElement<TaskData>(data)
                if (new.copy(doneAt = old.doneAt, doneBy = old.doneBy, nextCreated = old.nextCreated) != old) throw forbidden()
                return FamilyJson.encodeToJsonElement(new.copy(doneBy = if (new.doneAt != null) old.assigneeId else null, nextCreated = old.nextCreated))
            }
            RecordTypes.SHOPPING_ITEM -> {
                val old = decodeStored<ShoppingItemData>(existing)
                val new = keepList(FamilyJson.decodeFromJsonElement<ShoppingItemData>(data), old)
                if (old == null) {
                    if (new.name.isBlank()) throw badRequest("bad_name", "Was soll auf die Liste?")
                    return FamilyJson.encodeToJsonElement(new.copy(name = new.name.trim().take(80), quantity = new.quantity?.take(30), checked = false))
                }
                if (new.copy(checked = old.checked) != old) throw forbidden()
                return FamilyJson.encodeToJsonElement(new)
            }
            RecordTypes.DAY_PLAN -> {
                // Infoscreen: nur abhaken (heute/gestern)
                val old = decodeStored<DayPlanData>(existing) ?: throw forbidden()
                val new = FamilyJson.decodeFromJsonElement<DayPlanData>(data)
                return FamilyJson.encodeToJsonElement(DayPlans.mergeDone(old, new, java.time.Instant.ofEpochMilli(clock.now()).atZone(familyZone(caller.familyId)).toLocalDate()))
            }
            else -> throw forbidden()
        }
    }

    /** Ältere Apps kennen die Listen nicht und schicken keine mit: dann bleibt der Eintrag auf seiner Liste. */
    private fun keepList(new: ShoppingItemData, old: ShoppingItemData?) = new.copy(listId = new.listId?.take(36) ?: old?.listId)

    private fun requireLevel(level: PermissionLevel, needed: PermissionLevel) {
        if (level.ordinal < needed.ordinal) throw forbidden()
    }

    private inline fun <reified T> decodeStored(row: ResultRow?): T? =
        row?.recordData()?.let { FamilyJson.decodeFromString<T>(it) }

    /** Mitglieder eines Chats; null = Familien-Chat (alle). */
    private fun chatMembers(familyId: String, chatId: String): List<String>? {
        if (chatId == familyId) return null
        val row = Records.selectAll().where { (Records.id eq chatId) and (Records.familyId eq familyId) and (Records.type eq RecordTypes.CHAT) }.singleOrNull()
        if (row == null || row[Records.deleted]) throw notFound("Chat nicht gefunden.")
        return decodeStored<ChatData>(row)!!.memberIds
    }

    private fun ensureChatMember(caller: Caller, chatId: String) {
        val members = chatMembers(caller.familyId, chatId)
        if (members != null && caller.memberId !in members) throw forbidden()
    }

    /** Nur der eigene Eintrag in einer Map (Reaktionen, Stimmen) darf sich ändern. */
    private fun <V> mergeOwn(old: Map<String, V>, new: Map<String, V>, me: String): Map<String, V> {
        val mine = new[me]
        return if (mine == null) old - me else old + (me to mine)
    }

    /**
     * Rechte-Regeln (für alle Rollen, Eltern haben überall WRITE):
     *  - Termine: Kinder nur eigene, ohne Sichtbarkeit zu setzen.
     *  - Aufgaben: mit READ nur eigene Aufgaben abhaken. „nextCreated“ verwaltet der Server.
     *  - Chat: nur Mitglieder eines Chats; fremde Nachrichten nur Reaktion/Stimme ändern;
     *    eigene Texte 15 Min. bearbeitbar; „für alle löschen“ durch Absender oder Eltern.
     *  - Pinnwand: Fremde dürfen nur reagieren; Besitzer und Eltern bearbeiten/löschen.
     *  - Notfall-Infos: Eltern alle, sonst nur die eigenen (mit WRITE).
     */
    /** Nicht gelöschte Datensätze eines Typs (innerhalb der laufenden Transaktion). */
    private fun <T> familyRecords(familyId: String, type: String, serializer: kotlinx.serialization.KSerializer<T>): List<Pair<String, T>> =
        Records.selectAll().where { (Records.familyId eq familyId) and (Records.type eq type) and (Records.deleted eq false) }
            .mapNotNull { row -> row.recordData()?.let { d -> runCatching { row[Records.id] to FamilyJson.decodeFromString(serializer, d) }.getOrNull() } }

    private fun Transaction.authorize(
        caller: Caller, level: PermissionLevel, type: String, id: String,
        existing: ResultRow?, data: JsonElement?, deleting: Boolean, trusted: Boolean = false,
    ): JsonElement? {
        requireLevel(level, PermissionLevel.READ)
        if (caller.role == Role.DEVICE) return authorizeDevice(caller, level, type, existing, data, deleting)
        val isOwner = existing == null || existing[Records.ownerId] == caller.memberId
        val now = clock.now()

        when (type) {
            RecordTypes.EVENT -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (caller.isParent) return data
                if (!isOwner) throw forbidden()
                if (data == null) return null
                val ev = FamilyJson.decodeFromJsonElement<EventData>(data)
                return FamilyJson.encodeToJsonElement(
                    ev.copy(childVisibility = ChildVisibility.FULL, childVisibilityOverrides = emptyMap(), visibilityManuallySet = false, busyOnly = false),
                )
            }

            RecordTypes.SHOPPING_ITEM -> {
                val old = decodeStored<ShoppingItemData>(existing)
                val new = data?.let { keepList(FamilyJson.decodeFromJsonElement<ShoppingItemData>(it), old) }
                if (level == PermissionLevel.WRITE) return new?.let { FamilyJson.encodeToJsonElement(it) }
                // READ (z. B. Kinder in der Bilder-Einkaufsliste): nur abhaken, nichts anlegen, ändern oder löschen.
                if (old != null && new != null && new.copy(checked = old.checked) == old) return FamilyJson.encodeToJsonElement(new)
                throw forbidden()
            }

            RecordTypes.SHOPPING_LIST -> {
                requireLevel(level, PermissionLevel.WRITE)
                val l = data?.let { FamilyJson.decodeFromJsonElement<ShoppingListData>(it) } ?: return null
                if (l.name.isBlank()) throw badRequest("bad_name", "Wie soll die Liste heißen?")
                return FamilyJson.encodeToJsonElement(l.copy(name = l.name.trim().take(ShoppingListData.MAX_NAME)))
            }

            // Gemeinsame Vorschläge aus 0.28.0 nimmt der Server nicht mehr an
            RecordTypes.SHOPPING_TERM -> throw badRequest("outdated", "Bitte die App aktualisieren.")

            RecordTypes.SHOPPING_SUGGESTION -> {
                requireLevel(level, PermissionLevel.WRITE)
                val t = data?.let { FamilyJson.decodeFromJsonElement<ShoppingTermData>(it) } ?: return null
                val name = ShoppingTerms.clean(t.name)
                if (name.isEmpty()) throw badRequest("bad_name", "Wie heißt der Artikel?")
                if (t.listId.isBlank() || t.listId.length > 36) throw badRequest("bad_list", "Für welche Liste gilt der Vorschlag?")
                if (id != ShoppingTermData.idFor(caller.familyId, t.listId, name)) throw badRequest("bad_id", "Ungültige ID für den Vorschlag.")
                // Gezählt wird nur hier auf dem Server
                val old = existing?.takeIf { !it[Records.deleted] }?.let { decodeStored<ShoppingTermData>(it) }
                return FamilyJson.encodeToJsonElement(t.copy(name = name, count = old?.count ?: 0, own = t.own && !t.hidden))
            }

            RecordTypes.TASK -> {
                val old = decodeStored<TaskData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<TaskData>(it) }?.copy(nextCreated = old?.nextCreated ?: false)
                if (level == PermissionLevel.WRITE) return new?.let { FamilyJson.encodeToJsonElement(it) }
                // READ: Aufgabe abhaken ist erlaubt, wenn sie dem Kind zugewiesen ist und nur der Erledigt-Status sich ändert.
                if (old != null && new != null && old.assigneeId == caller.memberId && new.copy(doneAt = old.doneAt, doneBy = old.doneBy, proofMediaId = old.proofMediaId) == old) {
                    return FamilyJson.encodeToJsonElement(new.copy(doneBy = if (new.doneAt != null) caller.memberId else null))
                }
                throw forbidden()
            }

            RecordTypes.CHAT -> {
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<ChatData>(existing)
                if (old != null && caller.memberId !in old.memberIds && !caller.isParent) throw forbidden()
                if (data == null) {
                    if (!isOwner && !caller.isParent) throw forbidden()
                    return null
                }
                val chat = FamilyJson.decodeFromJsonElement<ChatData>(data)
                val ids = chat.memberIds.distinct()
                if (caller.memberId !in ids) throw badRequest("not_member", "Du musst selbst Mitglied des Chats sein.")
                val active = Members.selectAll().where { (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.ACTIVE.name) }.map { it[Members.id] }.toSet()
                if (!active.containsAll(ids)) throw badRequest("bad_member", "Unbekanntes Mitglied im Chat.")
                if (chat.direct && ids.size != 2) throw badRequest("bad_direct", "Ein Einzelchat hat genau zwei Mitglieder.")
                if (ids.size < 2) throw badRequest("too_small", "Ein Chat braucht mindestens zwei Mitglieder.")
                return FamilyJson.encodeToJsonElement(chat.copy(memberIds = ids, name = chat.name?.trim()?.take(60)))
            }

            RecordTypes.CHAT_MESSAGE -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (deleting || data == null) throw badRequest("use_delete_for_all", "Nachrichten werden über „für alle löschen“ entfernt.")
                val msg = FamilyJson.decodeFromJsonElement<ChatMessageData>(data)
                ensureChatMember(caller, msg.chatId)
                if (existing == null) {
                    if (msg.text.length > 10_000) throw badRequest("too_long", "Nachricht zu lang.")
                    msg.poll?.let { p ->
                        if (p.question.isBlank() || p.options.size !in 2..12 || p.options.any { it.isBlank() }) throw badRequest("bad_poll", "Eine Umfrage braucht eine Frage und 2 bis 12 Antworten.")
                    }
                    if (msg.text.isBlank() && msg.mediaId == null && msg.poll == null) throw badRequest("empty", "Leere Nachricht.")
                    return FamilyJson.encodeToJsonElement(
                        msg.copy(sentAt = now, editedAt = null, deletedForAll = false, votes = emptyMap(), reactions = emptyMap()),
                    )
                }
                val old = decodeStored<ChatMessageData>(existing)!!
                if (msg.chatId != old.chatId) throw forbidden()
                if (old.deletedForAll) throw badRequest("deleted", "Nachricht wurde gelöscht.")
                if (msg.deletedForAll) {
                    if (!isOwner && !caller.isParent) throw forbidden()
                    return FamilyJson.encodeToJsonElement(
                        old.copy(text = "", mediaId = null, mediaKind = null, mediaName = null, durationMs = null, poll = null,
                            votes = emptyMap(), reactions = emptyMap(), deletedForAll = true),
                    )
                }
                var result = old.copy(reactions = mergeOwn(old.reactions, msg.reactions.mapValues { it.value.take(16) }, caller.memberId))
                val poll = old.poll
                val closesAt = poll?.closesAt
                if (poll != null && (closesAt == null || now < closesAt)) {
                    val mine = msg.votes[caller.memberId]?.distinct()?.filter { it in poll.options.indices }
                        ?.let { if (poll.multiple) it else it.take(1) }?.takeIf { it.isNotEmpty() }
                    result = result.copy(votes = if (mine == null) old.votes - caller.memberId else old.votes + (caller.memberId to mine))
                }
                if (msg.text != old.text) {
                    if (!isOwner) throw forbidden()
                    if (now - old.sentAt > ChatMessageData.EDIT_WINDOW_MS) throw badRequest("edit_window", "Nachrichten lassen sich nur 15 Minuten lang bearbeiten.")
                    result = result.copy(text = msg.text, editedAt = now)
                }
                return FamilyJson.encodeToJsonElement(result)
            }

            RecordTypes.CHAT_READ -> {
                if (data == null) throw forbidden()
                val r = FamilyJson.decodeFromJsonElement<ChatReadData>(data)
                if (r.memberId != caller.memberId || id != ChatReadData.idFor(r.chatId, r.memberId)) throw forbidden()
                ensureChatMember(caller, r.chatId)
                return data
            }

            RecordTypes.PIN_POST -> {
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<PinPostData>(existing)
                if (data == null) {
                    if (!isOwner && !caller.isParent) throw forbidden()
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<PinPostData>(data)
                if (old == null) return FamilyJson.encodeToJsonElement(new.copy(reactions = mergeOwn(emptyMap(), new.reactions, caller.memberId)))
                val reactions = mergeOwn(old.reactions, new.reactions.mapValues { it.value.take(16) }, caller.memberId)
                return FamilyJson.encodeToJsonElement(if (isOwner || caller.isParent) new.copy(reactions = reactions) else old.copy(reactions = reactions))
            }

            RecordTypes.EMERGENCY_INFO -> {
                val info = data?.let { FamilyJson.decodeFromJsonElement<EmergencyInfoData>(it) } ?: decodeStored<EmergencyInfoData>(existing)
                    ?: throw badRequest("missing_data", "Daten fehlen")
                if (id != EmergencyInfoData.idFor(info.memberId)) throw badRequest("bad_id", "Ungültige ID für Notfall-Infos.")
                if (caller.isParent) return data
                requireLevel(level, PermissionLevel.WRITE)
                if (info.memberId != caller.memberId || data == null) throw forbidden()
                return data
            }

            RecordTypes.ZONE -> {
                // Sicherheitszonen legen nur Eltern an (Abschnitt 3.7).
                if (!caller.isParent) throw forbidden("Nur Eltern verwalten Sicherheitszonen.")
                val z = data?.let { FamilyJson.decodeFromJsonElement<ZoneData>(it) } ?: return null
                if (z.lat !in -90.0..90.0 || z.lon !in -180.0..180.0 || z.name.isBlank()) throw badRequest("bad_zone", "Ungültige Zone.")
                return FamilyJson.encodeToJsonElement(z.copy(name = z.name.trim().take(60), radius = z.radius.coerceIn(50, 5000)))
            }

            // ---------- Etappe 5a ----------

            RecordTypes.WEATHER_PLACE -> {
                requireLevel(level, PermissionLevel.WRITE)
                return data
            }

            RecordTypes.RECIPE -> {
                // Familien-Kochbuch: „Mag ich / mag ich nicht“ setzt jede Person selbst (auch mit Leserecht);
                // Notizen vom Kochen und Rezept ändern nur mit Schreibrecht.
                val old = decodeStored<RecipeData>(existing)
                if (data == null) { requireLevel(level, PermissionLevel.WRITE); return null }
                val new = FamilyJson.decodeFromJsonElement<RecipeData>(data)
                val taste = mergeOwn(old?.taste ?: emptyMap(), new.taste.mapValues { it.value.coerceIn(-1, 1) }.filterValues { it != 0 }, caller.memberId)
                if (level == PermissionLevel.WRITE) {
                    val log = new.cookLog.map { it.copy(text = it.text.trim().take(500)) }.filter { it.text.isNotEmpty() }.take(100)
                    return FamilyJson.encodeToJsonElement(new.copy(taste = taste, cookLog = log))
                }
                if (old == null) throw forbidden()
                return FamilyJson.encodeToJsonElement(old.copy(taste = taste))
            }

            // ---------- 0.9.0 ----------

            RecordTypes.SUBSCRIPTION -> {
                requireLevel(level, PermissionLevel.WRITE)
                val s = data?.let { FamilyJson.decodeFromJsonElement<SubscriptionData>(it) } ?: return null
                if (s.name.isBlank() || runCatching { java.time.LocalDate.parse(s.startDate) }.isFailure) throw badRequest("bad_subscription", "Name und Vertragsbeginn angeben.")
                return FamilyJson.encodeToJsonElement(s.copy(name = s.name.trim().take(80), provider = s.provider?.trim()?.take(80), costCents = s.costCents.coerceIn(0, 100_000_000),
                    minTermMonths = s.minTermMonths.coerceIn(0, 120), renewalMonths = s.renewalMonths.coerceIn(0, 120), noticeMonths = s.noticeMonths.coerceIn(0, 24),
                    noticeDays = s.noticeDays.coerceIn(0, 365), remindDaysBefore = s.remindDaysBefore.coerceIn(0, 120), notes = s.notes?.take(2000),
                    customerNumber = s.customerNumber?.take(80)))
            }

            RecordTypes.SIZE_PROFILE -> {
                requireLevel(level, PermissionLevel.WRITE)
                val p = data?.let { FamilyJson.decodeFromJsonElement<SizeProfileData>(it) } ?: return null
                if (p.memberId == null && p.name.isNullOrBlank()) throw badRequest("bad_sizes", "Für wen sind die Größen?")
                if (p.memberId != null && id != SizeProfileData.idFor(p.memberId!!)) throw badRequest("bad_id", "Ungültige ID für die Größen.")
                fun t(v: String?) = v?.trim()?.take(30)?.ifEmpty { null }
                return FamilyJson.encodeToJsonElement(p.copy(name = p.name?.trim()?.take(60), clothing = t(p.clothing), shoes = t(p.shoes), pants = t(p.pants), shirt = t(p.shirt),
                    jacket = t(p.jacket), hat = t(p.hat), gloves = t(p.gloves), heightCm = p.heightCm?.coerceIn(30, 250), notes = p.notes?.take(1000), history = p.history.take(60)))
            }

            RecordTypes.MEMORY -> {
                // Kindermund, Briefe, Sprachnachrichten: anlegen mit Schreibrecht; ändern/löschen nur Verfasser und Eltern.
                requireLevel(level, PermissionLevel.WRITE)
                if (!caller.isParent && !isOwner) throw forbidden("Nur wer es angelegt hat, kann es ändern.")
                val m = data?.let { FamilyJson.decodeFromJsonElement<MemoryData>(it) } ?: return null
                if (runCatching { java.time.LocalDate.parse(m.date) }.isFailure) throw badRequest("bad_date", "Ungültiges Datum.")
                if (m.unlockOn != null && runCatching { java.time.LocalDate.parse(m.unlockOn) }.isFailure) throw badRequest("bad_date", "Ungültiges Datum für die Zeitkapsel.")
                if (m.text.isBlank() && m.mediaId == null) throw badRequest("empty", "Bitte etwas eintragen.")
                // Eine Zeitkapsel für sich selbst ergibt keinen Sinn – und Kinder dürfen keine für andere verschließen.
                if (m.unlockOn != null && !caller.isParent) throw forbidden("Nur Eltern legen Briefe in die Zeitkapsel.")
                val author = (existing?.let { decodeStored<MemoryData>(it)?.authorId }) ?: caller.memberId
                return FamilyJson.encodeToJsonElement(m.copy(text = m.text.trim().take(5000), context = m.context?.trim()?.take(80), authorId = author, locked = false))
            }

            RecordTypes.POLL -> {
                // Familienrat: abstimmen dürfen alle, die ihn sehen (nur die eigene Stimme, solange offen);
                // Frage, Antworten und Ende ändern nur Ersteller und Eltern.
                val old = decodeStored<FamilyPollData>(existing)
                val admin = caller.isParent || (old?.createdBy ?: caller.memberId) == caller.memberId
                if (data == null) { if (!admin) throw forbidden(); requireLevel(level, PermissionLevel.WRITE); return null }
                val new = FamilyJson.decodeFromJsonElement<FamilyPollData>(data)
                if (old == null) {
                    requireLevel(level, PermissionLevel.WRITE)
                    val opts = new.options.map { it.trim().take(80) }.filter { it.isNotEmpty() }.distinct().take(12)
                    if (new.question.isBlank() || opts.size < 2) throw badRequest("bad_poll", "Frage und mindestens zwei Antworten angeben.")
                    val p = new.copy(question = new.question.trim().take(200), options = opts, createdBy = caller.memberId, closed = false)
                    val mine = new.votes[caller.memberId]?.let { FamilyPolls.cleanVote(p, it) }.orEmpty()
                    return FamilyJson.encodeToJsonElement(p.copy(votes = if (mine.isEmpty()) emptyMap() else mapOf(caller.memberId to mine)))
                }
                val open = FamilyPolls.isOpen(old, now)
                val myVote = new.votes[caller.memberId]?.let { FamilyPolls.cleanVote(old, it) }?.takeIf { it.isNotEmpty() }
                val votes = if (open) mergeOwn(old.votes, if (myVote != null) mapOf(caller.memberId to myVote) else emptyMap(), caller.memberId) else old.votes
                if (admin && level == PermissionLevel.WRITE) {
                    val sameOptions = new.options == old.options
                    return FamilyJson.encodeToJsonElement(old.copy(question = new.question.trim().take(200).ifEmpty { old.question },
                        // Antworten ändern verwirft die Stimmen nicht, solange sie gleich bleiben
                        options = if (sameOptions) old.options else new.options.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(12).takeIf { it.size >= 2 } ?: old.options,
                        votes = if (sameOptions) votes else emptyMap(), multiple = new.multiple, hideResultsUntilVoted = new.hideResultsUntilVoted,
                        closesAt = new.closesAt, closed = new.closed, emoji = new.emoji.take(8)))
                }
                if (!open) throw forbidden("Die Abstimmung ist beendet.")
                return FamilyJson.encodeToJsonElement(old.copy(votes = votes))
            }

            RecordTypes.WASTE_SETTINGS -> {
                if (!caller.isParent) throw forbidden("Nur Eltern richten den Müllkalender ein.")
                if (id != WasteSettingsData.ID) throw badRequest("bad_id", "Ungültige ID.")
                val s = data?.let { FamilyJson.decodeFromJsonElement<WasteSettingsData>(it) } ?: return null
                fun cleanUrl(u: String?): String? {
                    val url = u?.trim()?.ifEmpty { null } ?: return null
                    if (!(url.startsWith("https://") || url.startsWith("http://") || url.startsWith("webcal://"))) throw badRequest("bad_url", "Bitte einen Link mit https:// angeben.")
                    return url.take(1000)
                }
                if (s.places.size > 5) throw badRequest("too_many", "Höchstens 6 Wohnorte.")
                val stored = decodeStored<WasteSettingsData>(existing)
                val storedPlaces = stored?.let { Waste.places(it) }.orEmpty().associateBy { it.id }
                // Abrufstand pflegt der Server
                val places = s.places.filter { it.id.isNotBlank() && it.id.length <= 40 }.distinctBy { it.id }.map { p ->
                    val o = storedPlaces[p.id]
                    p.copy(name = p.name.trim().take(40).ifEmpty { "Wohnort" }, icsUrl = cleanUrl(p.icsUrl),
                        lastFetchAt = o?.lastFetchAt, lastError = o?.lastError, count = o?.count ?: 0)
                }
                return FamilyJson.encodeToJsonElement(s.copy(icsUrl = cleanUrl(s.icsUrl), remindHour = s.remindHour.coerceIn(12, 22),
                    homeName = s.homeName.trim().take(40).ifEmpty { "Zuhause" }, places = places,
                    lastFetchAt = stored?.lastFetchAt, lastError = stored?.lastError, count = stored?.count ?: 0))
            }

            RecordTypes.SMART_SCENE -> {
                if (!caller.isParent) throw forbidden("Nur Eltern legen Szenen an.")
                val sc = data?.let { FamilyJson.decodeFromJsonElement<SmartSceneData>(it) } ?: return null
                if (sc.actions.isEmpty() || sc.actions.size > 30 || !sc.actions.all { SmartScenes.validAction(it) }) throw badRequest("bad_scene", "Die Szene braucht mindestens ein gültiges Gerät.")
                return FamilyJson.encodeToJsonElement(sc.copy(name = sc.name.trim().take(40).ifEmpty { "Szene" }, emoji = sc.emoji.take(8)))
            }

            RecordTypes.SMART_AUTOMATION -> {
                if (!caller.isParent) throw forbidden("Nur Eltern legen Automatiken an.")
                val a = data?.let { FamilyJson.decodeFromJsonElement<SmartAutomationData>(it) } ?: return null
                if (a.sceneId == null && a.actions.isEmpty()) throw badRequest("bad_automation", "Szene oder Geräte auswählen.")
                if (!a.actions.all { SmartScenes.validAction(it) } || a.actions.size > 30) throw badRequest("bad_automation", "Unbekanntes Gerät.")
                if ((a.trigger == SmartTrigger.MEMBER_ARRIVES || a.trigger == SmartTrigger.MEMBER_LEAVES) && a.memberId == null) throw badRequest("bad_automation", "Person auswählen.")
                val stored = decodeStored<SmartAutomationData>(existing)
                return FamilyJson.encodeToJsonElement(a.copy(name = a.name.trim().take(60).ifEmpty { "Automatik" },
                    fromMinute = a.fromMinute?.coerceIn(0, 1439), toMinute = a.toMinute?.coerceIn(0, 1439), lastRunAt = stored?.lastRunAt))
            }

            RecordTypes.PANTRY_ITEM -> {
                requireLevel(level, PermissionLevel.WRITE)
                val p = data?.let { FamilyJson.decodeFromJsonElement<PantryItemData>(it) } ?: return null
                if (p.name.isBlank()) throw badRequest("bad_name", "Wie heißt es?")
                if (p.barcode != null && !Pantry.validBarcode(p.barcode!!)) throw badRequest("bad_barcode", "Ungültiger Barcode.")
                val stored = decodeStored<PantryItemData>(existing)
                return FamilyJson.encodeToJsonElement(p.copy(name = p.name.trim().take(80), brand = p.brand?.trim()?.take(60), unit = p.unit?.trim()?.take(20),
                    place = p.place?.trim()?.take(40), store = p.store?.trim()?.take(40)?.ifEmpty { null }, category = p.category?.trim()?.take(40),
                    quantity = p.quantity.coerceIn(0, 999), minQuantity = p.minQuantity.coerceIn(0, 99),
                    expiresOn = p.expiresOn?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess },
                    onShoppingList = stored?.onShoppingList ?: false))
            }

            RecordTypes.DAY_PLAN -> {
                val old = decodeStored<DayPlanData>(existing)
                if (caller.isParent) {
                    val p = data?.let { FamilyJson.decodeFromJsonElement<DayPlanData>(it) } ?: return null
                    if (p.steps.size > 20) throw badRequest("too_many", "Höchstens 20 Schritte.")
                    return FamilyJson.encodeToJsonElement(p.copy(title = p.title.trim().take(40).ifEmpty { "Tagesablauf" }, emoji = p.emoji.take(8),
                        steps = p.steps.map { it.copy(id = it.id.take(20), text = it.text.trim().take(60), emoji = it.emoji.take(8)) }.distinctBy { it.id },
                        days = p.days.filter { it in 1..7 }.distinct(), points = p.points.coerceIn(0, 50)))
                }
                // Kinder haken nur ihren eigenen Plan ab
                if (data == null || old == null || old.memberId != caller.memberId) throw forbidden()
                return FamilyJson.encodeToJsonElement(DayPlans.mergeDone(old, FamilyJson.decodeFromJsonElement<DayPlanData>(data), java.time.Instant.ofEpochMilli(clock.now()).atZone(familyZone(caller.familyId)).toLocalDate()))
            }

            RecordTypes.STOP_TIMETABLE -> {
                requireLevel(level, PermissionLevel.WRITE)
                val s = data?.let { FamilyJson.decodeFromJsonElement<StopTimetableData>(it) } ?: return null
                if (s.stop.isBlank()) throw badRequest("bad_stop", "Name der Haltestelle fehlt.")
                if (s.lines.size > 20) throw badRequest("too_many", "Höchstens 20 Linien je Haltestelle.")
                return FamilyJson.encodeToJsonElement(s.copy(stop = s.stop.trim().take(60), walkMinutes = s.walkMinutes.coerceIn(0, 60), note = s.note?.take(200),
                    lines = s.lines.map { l -> l.copy(line = l.line.trim().take(12), direction = l.direction.trim().take(60), emoji = l.emoji.take(8),
                        times = l.times.mapValues { (_, t) -> Departures.normalize(t).take(300) }, friday = Departures.normalize(l.friday).take(300)) }))
            }

            RecordTypes.WASTE_PICKUP -> {
                // Abholtermine legt der Server aus dem Kalender an; Eltern dürfen einzelne löschen.
                if (!caller.isParent || data != null) throw forbidden("Abholtermine kommen aus dem Kalender der Gemeinde.")
                return null
            }

            RecordTypes.SMART_DEVICE -> {
                if (!caller.isParent) throw forbidden("Nur Eltern geben Smart-Home-Geräte frei.")
                val d = data?.let { FamilyJson.decodeFromJsonElement<SmartDeviceData>(it) } ?: return null
                if (!SmartHome.validEntity(d.entityId)) throw badRequest("bad_entity", "Unbekanntes Gerät.")
                return FamilyJson.encodeToJsonElement(d.copy(name = d.name.trim().take(60).ifEmpty { d.entityId }, room = d.room?.trim()?.take(40), emoji = d.emoji.take(8)))
            }

            RecordTypes.MEAL -> {
                // Bewerten (👍/👎) dürfen alle, die den Essensplan sehen – aber nur die eigene Stimme.
                val old = decodeStored<MealData>(existing)
                if (data == null) {
                    requireLevel(level, PermissionLevel.WRITE)
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<MealData>(data)
                val ratings = mergeOwn(old?.ratings ?: emptyMap(), new.ratings.mapValues { it.value.coerceIn(-1, 1) }.filterValues { it != 0 }, caller.memberId)
                if (level == PermissionLevel.WRITE) return FamilyJson.encodeToJsonElement(new.copy(title = new.title.trim().take(120), ratings = ratings))
                if (old == null) throw forbidden()
                return FamilyJson.encodeToJsonElement(old.copy(ratings = ratings))
            }

            RecordTypes.MEAL_WISH -> {
                val old = decodeStored<MealWishData>(existing)
                if (data == null) {
                    if (!caller.isParent && old?.memberId != caller.memberId) throw forbidden()
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<MealWishData>(data)
                if (caller.isParent) return data
                if (new.memberId != caller.memberId || (old != null && old.memberId != caller.memberId)) throw forbidden()
                return FamilyJson.encodeToJsonElement(new.copy(title = new.title.trim().take(120), fulfilled = old?.fulfilled ?: false))
            }

            RecordTypes.TIMETABLE, RecordTypes.TIMETABLE_CHANGE -> {
                val memberId = (data ?: existing?.recordData()?.let { FamilyJson.parseToJsonElement(it) })
                    ?.let { (it as? kotlinx.serialization.json.JsonObject)?.get("memberId")?.let { m -> (m as kotlinx.serialization.json.JsonPrimitive).content } }
                    ?: throw badRequest("missing_data", "Daten fehlen")
                if (type == RecordTypes.TIMETABLE && id != TimetableData.idFor(memberId)) throw badRequest("bad_id", "Ungültige ID für den Stundenplan.")
                if (caller.isParent) return data
                requireLevel(level, PermissionLevel.WRITE)
                if (memberId != caller.memberId) throw forbidden()
                return data
            }

            RecordTypes.ALLOWANCE_ACCOUNT -> {
                if (!caller.isParent) throw forbidden("Nur Eltern verwalten das Taschengeld.")
                val old = decodeStored<AllowanceAccountData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<AllowanceAccountData>(it) } ?: return null
                if (id != AllowanceAccountData.idFor(new.memberId)) throw badRequest("bad_id", "Ungültige ID für das Taschengeld-Konto.")
                // lastPaidOn verwaltet der Server. Beim ersten Einschalten zählt ab gestern (heutige Gutschrift wird noch gezahlt).
                val yesterday = java.time.Instant.ofEpochMilli(now).atZone(familyZone(caller.familyId)).toLocalDate().minusDays(1).toString()
                val lastPaid = old?.lastPaidOn ?: if (new.active) yesterday else null
                return FamilyJson.encodeToJsonElement(
                    new.copy(amountCents = new.amountCents.coerceIn(0, 100_000), centsPerPoint = new.centsPerPoint.coerceIn(0, 10_000), lastPaidOn = lastPaid),
                )
            }

            RecordTypes.ALLOWANCE_TX -> {
                if (!caller.isParent) throw forbidden("Nur Eltern buchen Taschengeld.")
                val new = data?.let { FamilyJson.decodeFromJsonElement<AllowanceTxData>(it) } ?: return null
                if (existing != null) throw badRequest("immutable", "Buchungen lassen sich nur löschen, nicht ändern.")
                val kind = if (new.kind == AllowanceTxKind.PAYOUT) AllowanceTxKind.PAYOUT else AllowanceTxKind.MANUAL
                if (new.amountCents == 0L || Math.abs(new.amountCents) > 1_000_000) throw badRequest("bad_amount", "Ungültiger Betrag.")
                return FamilyJson.encodeToJsonElement(new.copy(kind = kind, taskId = null, text = new.text.trim().take(120), at = if (new.at > 0) new.at else now))
            }

            RecordTypes.SAVINGS_GOAL -> {
                val old = decodeStored<SavingsGoalData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<SavingsGoalData>(it) }
                if (caller.isParent) return data
                if ((old != null && old.memberId != caller.memberId) || (new != null && new.memberId != caller.memberId)) throw forbidden()
                return data
            }

            RecordTypes.WISH -> {
                val old = decodeStored<WishData>(existing)
                if (data == null) {
                    if (old != null && old.forMemberId != caller.memberId && !isOwner && !caller.isParent) throw forbidden()
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<WishData>(data)
                if (old == null) {
                    if (!caller.isParent) {
                        requireLevel(level, PermissionLevel.WRITE)
                        if (new.forMemberId != caller.memberId) throw forbidden("Wünsche trägt jeder für sich selbst ein.")
                    }
                    return FamilyJson.encodeToJsonElement(new.copy(title = new.title.trim().take(200), reservedBy = null, purchased = false))
                }
                val mine = old.forMemberId == caller.memberId
                var result = if (mine || isOwner || caller.isParent) {
                    new.copy(forMemberId = if (caller.isParent) new.forMemberId else old.forMemberId, reservedBy = old.reservedBy, purchased = old.purchased)
                } else old
                // Reservieren: nur für sich selbst, nie beim eigenen Wunsch (der Beschenkte erfährt davon nichts).
                if (!mine && new.reservedBy != old.reservedBy) {
                    result = when {
                        old.reservedBy == null && new.reservedBy == caller.memberId -> result.copy(reservedBy = caller.memberId, purchased = false)
                        old.reservedBy == caller.memberId && new.reservedBy == null -> result.copy(reservedBy = null, purchased = false)
                        else -> throw badRequest("reserved", "Dieser Wunsch ist schon reserviert.")
                    }
                }
                if (!mine && result.reservedBy == caller.memberId) result = result.copy(purchased = new.purchased)
                return FamilyJson.encodeToJsonElement(result)
            }

            RecordTypes.GIFT_IDEA -> {
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<GiftIdeaData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<GiftIdeaData>(it) }
                if (old?.personId == caller.memberId || new?.personId == caller.memberId) throw forbidden()
                return data
            }

            RecordTypes.RIDE -> {
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<RideData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<RideData>(it) } ?: return null
                if (new.destination.isBlank() || new.childIds.isEmpty()) throw badRequest("bad_ride", "Ziel und Kind angeben.")
                // „Ich fahre“: Nicht-Eltern tragen nur sich selbst ein oder aus.
                if (!caller.isParent && new.driverId != old?.driverId && new.driverId != caller.memberId && old?.driverId != caller.memberId) throw forbidden()
                return FamilyJson.encodeToJsonElement(new.copy(destination = new.destination.trim().take(100), childIds = new.childIds.distinct()))
            }

            RecordTypes.BIRTHDAY_PERSON -> {
                requireLevel(level, PermissionLevel.WRITE)
                val new = data?.let { FamilyJson.decodeFromJsonElement<BirthdayPersonData>(it) } ?: return null
                val info = Birthdays.parse(new.date) ?: throw badRequest("bad_date", "Ungültiges Datum.")
                if (new.name.isBlank()) throw badRequest("bad_name", "Name fehlt.")
                return FamilyJson.encodeToJsonElement(new.copy(name = new.name.trim().take(60), date = Birthdays.store(info)))
            }

            // ---------- Etappe 5b ----------

            RecordTypes.BOOK_ENTRY -> {
                requireLevel(level, PermissionLevel.WRITE)
                val e = data?.let { FamilyJson.decodeFromJsonElement<BookEntryData>(it) } ?: return null
                if (e.amountCents <= 0 || e.amountCents > 100_000_000) throw badRequest("bad_amount", "Ungültiger Betrag.")
                if (runCatching { java.time.LocalDate.parse(e.date) }.isFailure) throw badRequest("bad_date", "Ungültiges Datum.")
                return FamilyJson.encodeToJsonElement(e.copy(category = e.category.trim().take(40).ifBlank { "Sonstiges" }, text = e.text.trim().take(200)))
            }

            RecordTypes.STANDING_ORDER -> {
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<StandingOrderData>(existing)
                val o = data?.let { FamilyJson.decodeFromJsonElement<StandingOrderData>(it) } ?: return null
                if (o.amountCents <= 0 || o.amountCents > 100_000_000) throw badRequest("bad_amount", "Ungültiger Betrag.")
                val start = runCatching { java.time.LocalDate.parse(o.startDate) }.getOrNull() ?: throw badRequest("bad_date", "Ungültiges Datum.")
                // Gebuchte Termine verwaltet der Server. Neue Daueraufträge buchen nicht rückwirkend.
                val today = java.time.Instant.ofEpochMilli(now).atZone(familyZone(caller.familyId)).toLocalDate()
                val last = old?.lastBookedOn ?: if (start.isBefore(today)) today.minusDays(1).toString() else null
                return FamilyJson.encodeToJsonElement(o.copy(lastBookedOn = last, text = o.text.trim().take(100), category = o.category.trim().take(40).ifBlank { "Sonstiges" }))
            }

            RecordTypes.BUDGET -> {
                requireLevel(level, PermissionLevel.WRITE)
                val b = data?.let { FamilyJson.decodeFromJsonElement<BudgetData>(it) } ?: decodeStored<BudgetData>(existing) ?: return null
                if (id != BudgetData.idFor(b.category)) throw badRequest("bad_id", "Ungültige ID für das Budget.")
                if (data == null) return null
                return FamilyJson.encodeToJsonElement(b.copy(monthlyCents = b.monthlyCents.coerceIn(0, 100_000_000)))
            }

            RecordTypes.CODE -> {
                // Anlegen braucht Schreibrecht; ändern und löschen darf nur, wer den Eintrag angelegt hat.
                requireLevel(level, PermissionLevel.WRITE)
                // Tickets: auch Eltern, denen das Ticket freigegeben ist, dürfen es ändern (z. B. neuen Monat eintragen)
                val stored = decodeStored<CodeData>(existing)
                val parentMayEdit = stored != null && stored.kind == CodeKind.TICKET && caller.isParent && caller.memberId in stored.sharedWith
                if (!isOwner && !parentMayEdit) throw forbidden("Nur wer den Eintrag angelegt hat, kann ihn ändern.")
                val c = data?.let { FamilyJson.decodeFromJsonElement<CodeData>(it) } ?: return null
                if (c.title.isBlank()) throw badRequest("bad_title", "Titel fehlt.")
                fun day(s: String?) = s?.takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }
                val ticket = c.kind == CodeKind.TICKET
                val members = Members.selectAll().where { Members.familyId eq caller.familyId }.map { it[Members.id] }.toSet()
                // Wer es angelegt hat, bleibt Besitzer; Freigaben nur an Familienmitglieder
                val owner = existing?.get(Records.ownerId) ?: caller.memberId
                return FamilyJson.encodeToJsonElement(c.copy(
                    title = c.title.trim().take(80), value = c.value.take(if (ticket) 8000 else 2000),
                    sharedWith = c.sharedWith.distinct().filter { it in members } - owner,
                    holderId = if (ticket) c.holderId?.takeIf { it in members } else null,
                    ticketType = if (ticket) c.ticketType?.trim()?.take(60) else null,
                    validFrom = if (ticket) day(c.validFrom) else null,
                    validTo = if (ticket) day(c.validTo) else null,
                    mediaId = c.mediaId?.takeIf { Regex("[0-9a-f-]{36}").matches(it) },
                    binary = ticket && c.binary,
                ))
            }

            // ---------------- Kindergeräte (0.13.0) ----------------
            RecordTypes.GUARD_SETTINGS -> {
                if (!caller.isParent) throw forbidden("Nur Eltern.")
                if (id != GuardSettingsData.ID) throw badRequest("bad_id", "Ungültige ID.")
                val s = data?.let { FamilyJson.decodeFromJsonElement<GuardSettingsData>(it) } ?: return null
                val old = decodeStored<GuardSettingsData>(existing)
                var hash = old?.pinHash
                var salt = old?.pinSalt
                val pin = s.pin?.trim()
                when {
                    !pin.isNullOrEmpty() -> {
                        if (!Guard.validPin(pin)) throw badRequest("bad_pin", "Die PIN muss 4 bis 8 Ziffern haben.")
                        salt = Guard.newSalt(); hash = Guard.hashPin(pin, salt)
                    }
                    !s.pinSet -> { hash = null; salt = null }
                }
                return FamilyJson.encodeToJsonElement(GuardSettingsData(pin = null, pinHash = hash, pinSalt = salt, pinSet = hash != null,
                    pinUnlockMinutes = s.pinUnlockMinutes.coerceIn(1, 240)))
            }

            RecordTypes.GUARD_RULES -> {
                if (!caller.isParent) throw forbidden("Regeln legen Mama oder Papa fest.")
                val r = data?.let { FamilyJson.decodeFromJsonElement<DeviceRulesData>(it) } ?: decodeStored<DeviceRulesData>(existing) ?: return null
                if (id != DeviceRulesData.idFor(r.memberId, r.deviceId)) throw badRequest("bad_id", "Ungültige ID für die Regeln.")
                // Geräte-Regeln nur für ein angemeldetes Gerät dieses Kindes
                if (r.deviceId != null && data != null && Devices.selectAll().where { (Devices.id eq r.deviceId!!) and (Devices.memberId eq r.memberId) and (Devices.revoked eq false) }.empty())
                    throw badRequest("bad_device", "Dieses Gerät gehört nicht (mehr) zu diesem Kind.")
                val target = Members.selectAll().where { (Members.id eq r.memberId) and (Members.familyId eq caller.familyId) }.singleOrNull()
                    ?: throw badRequest("bad_member", "Unbekanntes Mitglied.")
                if (target[Members.role] != Role.CHILD.name) throw badRequest("not_child", "Regeln gibt es nur für Kinder.")
                if (data == null) return null
                val zone = familyZone(caller.familyId)
                val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                fun min(v: Int?) = v?.coerceIn(0, 24 * 60)
                val cleaned = Guard.prune(r, today, now).copy(
                    dailyMinutes = min(r.dailyMinutes),
                    perDay = r.perDay.filterKeys { it in 1..7 }.mapValues { it.value.coerceIn(0, 24 * 60) },
                    blockedTimes = r.blockedTimes.filter { Guard.validWindow(it) }.map { it.copy(label = it.label?.trim()?.take(40), days = it.days.distinct().sorted()) }.take(20),
                    lockMessage = r.lockMessage?.trim()?.take(200)?.ifEmpty { null },
                    apps = r.apps.filter { it.pkg.matches(Regex("[A-Za-z0-9_.]{1,200}")) }.distinctBy { it.pkg }
                        .map { it.copy(label = it.label?.take(80), dailyMinutes = min(it.dailyMinutes)) }.take(600),
                    changedAt = now,
                    deviceName = r.deviceName?.trim()?.take(60),
                    modules = if (r.deviceId == null) emptyMap() else r.modules.filterValues { it != PermissionLevel.WRITE },
                )
                return FamilyJson.encodeToJsonElement(cleaned)
            }

            RecordTypes.GUARD_STATUS -> {
                val st = data?.let { FamilyJson.decodeFromJsonElement<DeviceStatusData>(it) } ?: decodeStored<DeviceStatusData>(existing) ?: return null
                if (st.memberId != caller.memberId && !caller.isParent) throw forbidden()
                if (id != DeviceStatusData.idFor(st.memberId, st.deviceId)) throw badRequest("bad_id", "Ungültige ID für den Gerätestatus.")
                if (data == null) return null
                if (st.memberId != caller.memberId) throw forbidden("Den Status meldet nur das Kindgerät selbst.")
                if (st.deviceId != null && st.deviceId != caller.deviceId) throw forbidden("Den Status meldet nur das Gerät selbst.")
                return FamilyJson.encodeToJsonElement(st.copy(
                    at = now, deviceName = st.deviceName?.take(60), usedMinutes = st.usedMinutes.coerceIn(0, 24 * 60),
                    apps = st.apps.sortedByDescending { it.minutes }.take(300).map { it.copy(label = it.label?.take(80), minutes = it.minutes.coerceIn(0, 24 * 60)) },
                    installed = st.installed.take(600).map { it.copy(label = it.label.take(80)) },
                    battery = st.battery?.coerceIn(0, 100), volume = st.volume?.coerceIn(0, 100),
                ))
            }

            RecordTypes.GUARD_REQUEST -> {
                val old = decodeStored<GuardRequestData>(existing)
                if (data == null) {
                    // Löschen: Eltern oder das Kind selbst
                    if (!caller.isParent && old?.memberId != caller.memberId) throw forbidden()
                    return null
                }
                val q = FamilyJson.decodeFromJsonElement<GuardRequestData>(data)
                if (old == null) {
                    if (q.memberId != caller.memberId) throw forbidden("Anfragen stellt das Kind selbst.")
                    return FamilyJson.encodeToJsonElement(q.copy(status = GuardRequestStatus.PENDING, approvedMinutes = null, answer = null, decidedBy = null,
                        decidedAt = null, createdAt = now, minutes = q.minutes.coerceIn(5, 240), message = q.message?.trim()?.take(200)?.ifEmpty { null },
                        appLabel = q.appLabel?.take(80), pkg = q.pkg?.takeIf { it.matches(Regex("[A-Za-z0-9_.]{1,200}")) },
                        deviceId = q.deviceId?.takeIf { it == caller.deviceId }))
                }
                if (!caller.isParent) throw forbidden("Über Anfragen entscheiden Mama oder Papa.")
                if (old.status != GuardRequestStatus.PENDING) throw badRequest("decided", "Darüber wurde schon entschieden.")
                if (q.status == GuardRequestStatus.PENDING) return FamilyJson.encodeToJsonElement(old)
                return FamilyJson.encodeToJsonElement(old.copy(status = q.status, approvedMinutes = q.approvedMinutes?.coerceIn(0, 24 * 60),
                    answer = q.answer?.trim()?.take(200)?.ifEmpty { null }, decidedBy = caller.memberId, decidedAt = now))
            }

            RecordTypes.GUARD_COMMAND -> {
                val old = decodeStored<GuardCommandData>(existing)
                if (data == null) { if (!caller.isParent) throw forbidden(); return null }
                val c = FamilyJson.decodeFromJsonElement<GuardCommandData>(data)
                if (old == null) {
                    if (!caller.isParent) throw forbidden("Befehle senden nur Eltern.")
                    val target = Members.selectAll().where { (Members.id eq c.memberId) and (Members.familyId eq caller.familyId) }.singleOrNull()
                    if (target == null || target[Members.role] != Role.CHILD.name) throw badRequest("not_child", "Nur für Kindgeräte.")
                    // Live-Ansicht startet nur über /guard/live (mit Sitzung)
                    if (c.kind in setOf(GuardCommandKind.LIVE_SCREEN, GuardCommandKind.LIVE_CAMERA_BACK, GuardCommandKind.LIVE_CAMERA_FRONT))
                        throw badRequest("use_live", "Live-Ansicht bitte über die Live-Funktion starten.")
                    return FamilyJson.encodeToJsonElement(c.copy(createdBy = caller.memberId, createdAt = now, doneAt = null, ok = null, result = null,
                        text = c.text?.trim()?.take(300), value = c.value?.coerceIn(0, 100), sessionId = null, deviceId = c.deviceId?.take(36)))
                }
                // Das Kindgerät meldet nur das Ergebnis zurück
                if (caller.memberId != old.memberId) throw forbidden()
                return FamilyJson.encodeToJsonElement(old.copy(doneAt = now, ok = c.ok, result = c.result?.take(200)))
            }

            RecordTypes.XP_ENTRY -> throw forbidden("Punkte vergibt nur der Server.")

            RecordTypes.HOME_LAYOUT -> {
                // „Heute“-Ansicht eines Kindes: nur Eltern legen sie fest.
                if (!caller.isParent) throw forbidden("Die Startseite legen Mama oder Papa fest.")
                val l = data?.let { FamilyJson.decodeFromJsonElement<HomeLayoutData>(it) } ?: return null
                if (id != HomeLayoutData.idFor(l.memberId)) throw badRequest("bad_id", "Ungültige ID für die Startseite.")
                fun clean(x: List<String>) = x.map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct().take(100)
                val cleaned = l.copy(order = clean(l.order), hidden = clean(l.hidden), hiddenWidgets = clean(l.hiddenWidgets), info = l.info.sanitized())
                // Infoscreen: Rechte folgen den Karten, die die Eltern ausgewählt haben
                val target = Members.selectAll().where { (Members.id eq l.memberId) and (Members.familyId eq caller.familyId) }.singleOrNull()
                if (target != null && target[Members.role] == Role.DEVICE.name) family.setPermissionsTx(l.memberId, HomeLayouts.devicePermissions(cleaned))
                return FamilyJson.encodeToJsonElement(cleaned)
            }

            RecordTypes.GAME -> {
                // Familienspiele: jeder mit Schreibrecht startet ein Spiel; ziehen darf nur, wer an der Reihe ist.
                // Ersteller und Eltern dürfen zusätzlich überspringen, Spieler ändern, beenden und löschen.
                requireLevel(level, PermissionLevel.WRITE)
                val admin = caller.isParent || isOwner
                val old = decodeStored<GameData>(existing)
                if (data == null) {
                    if (!admin) throw forbidden("Nur wer das Spiel gestartet hat oder Eltern können es löschen.")
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<GameData>(data)
                if (old != null && caller.memberId !in old.players && !caller.isParent) throw forbidden("Du spielst hier nicht mit.")
                if (old == null || old.players != new.players) {
                    val active = Members.selectAll().where { (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.ACTIVE.name) }.map { it[Members.id] }.toSet()
                    if (new.players.any { it !in active && it != Board.CPU }) throw badRequest("bad_players", "Mitspieler gehören nicht zur Familie.")
                }
                val problem = if (trusted && old != null) (if (new.moves != old.moves + 1) "stale" else null) else Games.validate(old, new, caller.memberId, admin)
                problem?.let { code ->
                    throw when (code) {
                        "stale" -> badRequest("game_stale", "Das Spiel wurde inzwischen weitergespielt. Bitte neu laden.")
                        "not_your_turn" -> forbidden("Du bist gerade nicht an der Reihe.")
                        "not_player", "not_admin", "finished" -> forbidden("Das ist in diesem Spiel nicht erlaubt.")
                        else -> badRequest(code, "Ungültiger Spielstand.")
                    }
                }
                if (old == null && new.pairs?.gallery == true) requireSharedPhotos(caller, new.pairs!!.motifs, new.players)
                if (old == null && new.kind == GameKind.PHOTO) requireSharedPhotos(caller, new.party!!.photos, new.players)
                val createdBy = old?.createdBy ?: caller.memberId
                return FamilyJson.encodeToJsonElement(new.copy(createdBy = createdBy, title = new.title.trim().take(60)))
            }

            RecordTypes.PET -> {
                // 3D-Tierwelt: jede Art nur einmal je Familie, ein eigenes Tier je Person, pflegen nur die Besitzenden
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<PetData>(existing)
                if (data == null) {
                    if (old != null && caller.memberId !in old.owners && !caller.isParent) throw forbidden("Nur die Besitzenden oder Eltern können ein Tier entfernen.")
                    // 0.22.0: Abschied erst nach echter Zeit – eine verstellte Geräteuhr entfernt kein Tier
                    if (old != null && !caller.isParent && !PetWorld.farewellDue(old, System.currentTimeMillis())) throw forbidden("Für den Abschied ist es noch zu früh.")
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<PetData>(data)
                val nowMs = System.currentTimeMillis()
                val pets = familyRecords(caller.familyId, RecordTypes.PET, PetData.serializer()).filter { it.first != id }
                if (old == null) {
                    if (!new.isHybrid) {
                        PetWorld.checkCreate(new, caller.memberId, pets.map { it.second })?.let { code ->
                            throw when (code) {
                                "species_taken" -> badRequest("species_taken", "Diese Tierart hat schon jemand in der Familie. Bitte eine andere wählen.")
                                "already_has_pet" -> badRequest("already_has_pet", "Du hast schon ein Tier.")
                                "not_owner" -> forbidden()
                                else -> badRequest(code, "Ungültiges Tier.")
                            }
                        }
                    } else {
                        val a = pets.firstOrNull { it.first == new.parents.getOrNull(0) }?.second
                        val b = pets.firstOrNull { it.first == new.parents.getOrNull(1) }?.second
                        val pa = new.parents.getOrNull(0).orEmpty(); val pb = new.parents.getOrNull(1).orEmpty()
                        val hearts = familyRecords(caller.familyId, RecordTypes.PET_RELATION, PetRelationData.serializer())
                            .firstOrNull { it.first == PetWorld.relId(pa, pb) }?.second?.hearts ?: 0
                        val requested = familyRecords(caller.familyId, RecordTypes.PET_REQUEST, PetRequestData.serializer())
                            .any { it.second.fromPet == pa && it.second.toPet == pb }
                        PetWorld.checkHybrid(new, caller.memberId, a, b, hearts, requested, nowMs)?.let { throw badRequest(it, "Hybrid-Baby ist so nicht möglich.") }
                    }
                    return FamilyJson.encodeToJsonElement(new.copy(name = new.name.trim().take(20), bornAt = nowMs, careAt = nowMs, treatsSpent = 0, goodbye = emptyList(),
                        hunger = 90, clean = 95, joy = 85, energy = 90))
                }
                val tasksDone = familyRecords(caller.familyId, RecordTypes.TASK, TaskData.serializer()).count { it.second.doneBy == caller.memberId && it.second.doneAt != null }
                val questsDone = familyRecords(caller.familyId, RecordTypes.PET_QUEST, PetQuestData.serializer()).count { it.second.done }
                PetWorld.checkUpdate(old, new, caller.memberId, PetWorld.treatsEarned(tasksDone, questsDone), 0, nowMs)?.let { code ->
                    throw if (code == "not_owner") forbidden("Nur die Besitzenden dürfen ihr Tier pflegen.") else badRequest(code, "Ungültige Änderung am Tier.")
                }
                return FamilyJson.encodeToJsonElement(new.copy(name = new.name.trim().take(20), goodbye = PetWorld.mergeGoodbye(old, new, caller.memberId, nowMs)))
            }

            RecordTypes.PET_RELATION -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (data == null) { if (!caller.isParent) throw forbidden(); return null }
                val new = FamilyJson.decodeFromJsonElement<PetRelationData>(data)
                val pets = familyRecords(caller.familyId, RecordTypes.PET, PetData.serializer())
                PetWorld.checkRelation(id, decodeStored<PetRelationData>(existing), new,
                    pets.filter { caller.memberId in it.second.owners }.map { it.first }.toSet(), pets.map { it.first }.toSet())?.let { code ->
                    throw if (code == "not_owner") forbidden("Nur mit dem eigenen Tier.") else badRequest(code, "Ungültige Freundschaft.")
                }
                return data
            }

            RecordTypes.PET_REQUEST -> {
                requireLevel(level, PermissionLevel.WRITE)
                val pets = familyRecords(caller.familyId, RecordTypes.PET, PetData.serializer()).toMap()
                val old = decodeStored<PetRequestData>(existing)
                if (data == null) {
                    if (old != null && !caller.isParent && caller.memberId !in (pets[old.fromPet]?.owners.orEmpty() + pets[old.toPet]?.owners.orEmpty())) throw forbidden()
                    return null
                }
                if (old != null) throw forbidden("Anfragen lassen sich nicht ändern.")
                val r = FamilyJson.decodeFromJsonElement<PetRequestData>(data)
                val from = pets[r.fromPet]; val to = pets[r.toPet]
                if (from == null || to == null || r.fromPet == r.toPet) throw badRequest("bad_pets", "Tier nicht gefunden.")
                if (caller.memberId !in from.owners) throw forbidden("Anfragen nur für das eigene Tier.")
                return FamilyJson.encodeToJsonElement(r.copy(by = caller.memberId))
            }

            RecordTypes.PET_PHOTO -> {
                // 0.18.1: Erinnerungsfotos – alle mit Schreibrecht; löschen dürfen Fotografierende, Besitzende und Eltern
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<PetPhotoData>(existing)
                val pets = familyRecords(caller.familyId, RecordTypes.PET, PetData.serializer()).toMap()
                if (data == null) {
                    if (old != null && !caller.isParent && old.by != caller.memberId && caller.memberId !in pets[old.pet]?.owners.orEmpty()) throw forbidden()
                    return null
                }
                val new = FamilyJson.decodeFromJsonElement<PetPhotoData>(data)
                val count = if (old == null) familyRecords(caller.familyId, RecordTypes.PET_PHOTO, PetPhotoData.serializer()).size else 0
                PetQuests.checkPhoto(old, new, caller.memberId, pets.keys, count)?.let { code ->
                    throw when (code) {
                        "bad_change" -> forbidden("Nur die Beschriftung des eigenen Fotos lässt sich ändern.")
                        "too_many" -> badRequest(code, "Das Album ist voll. Bitte alte Fotos löschen.")
                        else -> badRequest(code, "Ungültiges Foto.")
                    }
                }
                return FamilyJson.encodeToJsonElement(new.copy(caption = new.caption.trim(), by = old?.by ?: caller.memberId, takenAt = old?.takenAt ?: System.currentTimeMillis()))
            }

            RecordTypes.ARCADE_SCORE -> {
                // 0.19.0: Bestwerte der Arcade-Spiele – jede Person nur den eigenen, Bestwert sinkt nie
                requireLevel(level, PermissionLevel.WRITE)
                val old = decodeStored<ArcadeScoreData>(existing)
                if (data == null) { if (!caller.isParent && old?.memberId != caller.memberId) throw forbidden(); return null }
                val new = FamilyJson.decodeFromJsonElement<ArcadeScoreData>(data)
                Arcade.check(id, old, new, caller.memberId)?.let { throw badRequest(it, "Ungültiger Spielstand.") }
                return FamilyJson.encodeToJsonElement(new.copy(lastAt = System.currentTimeMillis()))
            }

            RecordTypes.PET_QUEST -> {
                // 0.18.1: Wochen-Quest – jede Person zählt nur den eigenen Beitrag hoch
                requireLevel(level, PermissionLevel.WRITE)
                if (data == null) { if (!caller.isParent) throw forbidden(); return null }
                val (merged, code) = PetQuests.merge(id, caller.familyId, decodeStored<PetQuestData>(existing),
                    FamilyJson.decodeFromJsonElement<PetQuestData>(data), caller.memberId, System.currentTimeMillis())
                if (code != null) throw badRequest(code, "Ungültiger Quest-Stand.")
                return FamilyJson.encodeToJsonElement(merged!!)
            }

            RecordTypes.CARE_PLAN, RecordTypes.TRIP, RecordTypes.TRIP_EXPENSE, RecordTypes.TRIP_DOC, RecordTypes.COUNTDOWN -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (data == null) return null
                when (type) {
                    RecordTypes.CARE_PLAN -> FamilyJson.decodeFromJsonElement<CarePlanData>(data).let { if (it.to < it.from || (it.memberId == null && it.personName.isNullOrBlank())) throw badRequest("bad_plan", "Zeitraum und Person angeben.") }
                    RecordTypes.TRIP -> FamilyJson.decodeFromJsonElement<TripData>(data).let { if (it.to < it.from || it.title.isBlank()) throw badRequest("bad_trip", "Titel und Zeitraum angeben.") }
                    RecordTypes.TRIP_EXPENSE -> FamilyJson.decodeFromJsonElement<TripExpenseData>(data).let { if (it.amountCents <= 0) throw badRequest("bad_amount", "Ungültiger Betrag.") }
                    RecordTypes.COUNTDOWN -> FamilyJson.decodeFromJsonElement<CountdownData>(data).let { if (runCatching { java.time.LocalDate.parse(it.date) }.isFailure || it.title.isBlank()) throw badRequest("bad_countdown", "Titel und Datum angeben.") }
                }
                return data
            }

            RecordTypes.ROUTINE -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (data == null) return null
                val r = FamilyJson.decodeFromJsonElement<RoutineData>(data)
                if (!Routines.valid(r)) throw badRequest("bad_routine", "Titel, Uhrzeit und mindestens einen Wochentag angeben.")
                return FamilyJson.encodeToJsonElement(r.copy(title = r.title.trim().take(80), emoji = r.emoji.take(8), note = r.note?.trim()?.take(300),
                    days = r.days.distinct().sorted(), memberIds = r.memberIds.distinct()))
            }

            RecordTypes.ALARM_PIN -> {
                // Nur Eltern legen die Alarm-PIN fest (eine je Familie).
                if (!caller.isParent) throw forbidden("Nur Eltern legen die Alarm-PIN fest.")
                if (id != AlarmPinData.ID) throw badRequest("bad_id", "Ungültige ID für die Alarm-PIN.")
                if (data == null) return null
                val pin = FamilyJson.decodeFromJsonElement<AlarmPinData>(data)
                if (pin.hash.length !in 20..100 || pin.salt.length !in 16..64 || pin.iterations !in 10_000..1_000_000) throw badRequest("bad_pin", "Ungültige PIN-Daten.")
                return data
            }

            RecordTypes.MEMBER_STATUS -> {
                // Jeder setzt nur den eigenen Status (Eltern dürfen auch löschen); Sehen genügt dafür.
                if (level == PermissionLevel.NONE) throw forbidden()
                val st = data?.let { FamilyJson.decodeFromJsonElement<MemberStatusData>(it) } ?: decodeStored<MemberStatusData>(existing)
                    ?: return null
                if (id != MemberStatusData.idFor(st.memberId)) throw badRequest("bad_id", "Ungültige ID für den Status.")
                if (st.memberId != caller.memberId && !(caller.isParent && data == null)) throw forbidden()
                if (data == null) return null
                if (st.text.isBlank()) throw badRequest("empty", "Status ist leer.")
                return FamilyJson.encodeToJsonElement(st.copy(text = st.text.trim().take(80), emoji = st.emoji.take(8)))
            }

            RecordTypes.PACK_ITEM -> {
                // Kinder packen ihren eigenen Koffer: eigene Einträge auch mit Leserecht.
                val old = decodeStored<PackItemData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<PackItemData>(it) }
                val own = (old == null || old.memberId == caller.memberId) && (new == null || new.memberId == caller.memberId)
                if (!own) requireLevel(level, PermissionLevel.WRITE)
                return new?.let { FamilyJson.encodeToJsonElement(it.copy(text = it.text.trim().take(80))) }
            }

            RecordTypes.MEDICATION -> {
                requireLevel(level, PermissionLevel.WRITE)
                val m = data?.let { FamilyJson.decodeFromJsonElement<MedicationData>(it) } ?: return null
                if (m.name.isBlank() || m.times.isEmpty() || m.times.any { !Medications.validTime(it) }) throw badRequest("bad_medication", "Name und Uhrzeiten (HH:MM) angeben.")
                if (!caller.isParent && m.memberId != caller.memberId) throw forbidden()
                return FamilyJson.encodeToJsonElement(m.copy(name = m.name.trim().take(80), times = m.times.distinct().sorted()))
            }

            RecordTypes.APPOINTMENT -> {
                requireLevel(level, PermissionLevel.WRITE)
                val a = data?.let { FamilyJson.decodeFromJsonElement<AppointmentData>(it) } ?: return null
                if (a.title.isBlank()) throw badRequest("bad_title", "Titel fehlt.")
                if (!caller.isParent && a.memberId != caller.memberId) throw forbidden()
                return data
            }

            RecordTypes.MED_INTAKE -> {
                // „Genommen“ abhaken: für sich selbst (auch Kinder mit Leserecht) oder als Elternteil für alle.
                val i = data?.let { FamilyJson.decodeFromJsonElement<MedIntakeData>(it) } ?: decodeStored<MedIntakeData>(existing) ?: return null
                if (id != MedIntakeData.idFor(i.medicationId, i.date, i.time)) throw badRequest("bad_id", "Ungültige ID.")
                if (!caller.isParent && i.memberId != caller.memberId) throw forbidden()
                val med = Records.selectAll().where { (Records.id eq i.medicationId) and (Records.familyId eq caller.familyId) }.singleOrNull()
                    ?.recordData()?.let { FamilyJson.decodeFromString<MedicationData>(it) } ?: throw badRequest("bad_medication", "Medikament unbekannt.")
                if (med.memberId != i.memberId) throw badRequest("bad_member", "Falsche Person.")
                return data?.let { FamilyJson.encodeToJsonElement(i.copy(takenBy = caller.memberId, takenAt = now)) }
            }

            RecordTypes.ALBUM -> {
                requireLevel(level, PermissionLevel.WRITE)
                if (!isOwner && !caller.isParent) throw forbidden()
                val a = data?.let { FamilyJson.decodeFromJsonElement<AlbumData>(it) } ?: return null
                if (a.title.isBlank()) throw badRequest("bad_title", "Titel fehlt.")
                return FamilyJson.encodeToJsonElement(a.copy(title = a.title.trim().take(80), visibleTo = a.visibleTo?.distinct()))
            }

            RecordTypes.PHOTO -> {
                val old = decodeStored<PhotoData>(existing)
                val new = data?.let { FamilyJson.decodeFromJsonElement<PhotoData>(it) }
                val albumId = new?.albumId ?: old?.albumId ?: return null
                requireAlbumAccess(caller, albumId)
                if (old != null && new != null && new.albumId != old.albumId) requireAlbumAccess(caller, old.albumId)
                // Reaktionen: jede Person nur die eigene, schon mit Leserecht.
                if (old != null && new != null && (level != PermissionLevel.WRITE || (!isOwner && !caller.isParent))) {
                    return FamilyJson.encodeToJsonElement(old.copy(reactions = mergeOwn(old.reactions, new.reactions, caller.memberId)))
                }
                requireLevel(level, PermissionLevel.WRITE)
                if (existing != null && !isOwner && !caller.isParent) throw forbidden()
                if (new == null) return null
                val media = MediaTable.selectAll().where { (MediaTable.id eq new.mediaId) and (MediaTable.familyId eq caller.familyId) }.singleOrNull()
                    ?: throw badRequest("bad_media", "Datei unbekannt.")
                val kind = if (media[MediaTable.mime].startsWith("video/")) PhotoKind.VIDEO else if (media[MediaTable.mime].startsWith("image/")) PhotoKind.IMAGE else throw badRequest("bad_media", "Nur Fotos und Videos.")
                val reactions = if (old == null) new.reactions.filterKeys { it == caller.memberId } else mergeOwn(old.reactions, new.reactions, caller.memberId)
                return FamilyJson.encodeToJsonElement(new.copy(kind = kind, caption = new.caption?.trim()?.take(300), reactions = reactions))
            }

            RecordTypes.PHOTO_COMMENT -> {
                val c = data?.let { FamilyJson.decodeFromJsonElement<PhotoCommentData>(it) } ?: decodeStored<PhotoCommentData>(existing) ?: return null
                requireAlbumAccess(caller, c.albumId)
                if (existing != null && !isOwner && !caller.isParent) throw forbidden()
                val photo = Records.selectAll().where { (Records.id eq c.photoId) and (Records.familyId eq caller.familyId) }.singleOrNull()
                    ?.recordData()?.let { FamilyJson.decodeFromString<PhotoData>(it) }
                if (photo == null || photo.albumId != c.albumId) throw badRequest("bad_photo", "Foto unbekannt.")
                if (data == null) return null
                if (c.text.isBlank()) throw badRequest("empty", "Leerer Kommentar.")
                return FamilyJson.encodeToJsonElement(c.copy(text = c.text.trim().take(500), at = if (existing == null) now else decodeStored<PhotoCommentData>(existing)!!.at))
            }

            RecordTypes.CYCLE_PERIOD, RecordTypes.CYCLE_DAY, RecordTypes.CYCLE_SETTINGS -> {
                // Periodenkalender: nur die Besitzerin schreibt – auch Eltern nicht. Feste IDs verhindern Doppelte.
                requireLevel(level, PermissionLevel.WRITE)
                if (!isOwner) throw forbidden()
                if (data == null) return null
                return when (type) {
                    RecordTypes.CYCLE_PERIOD -> {
                        val p = FamilyJson.decodeFromJsonElement<CyclePeriodData>(data)
                        val start = Cycles.parse(p.start) ?: throw badRequest("bad_date", "Ungültiges Datum.")
                        if (id != CyclePeriodData.idFor(caller.memberId, start.toString())) throw badRequest("bad_id", "Ungültige ID.")
                        FamilyJson.encodeToJsonElement(p.copy(start = start.toString(), days = p.days.coerceIn(1, 15), source = p.source?.take(20)))
                    }
                    RecordTypes.CYCLE_DAY -> {
                        val d = FamilyJson.decodeFromJsonElement<CycleDayData>(data)
                        val date = Cycles.parse(d.date) ?: throw badRequest("bad_date", "Ungültiges Datum.")
                        if (id != CycleDayData.idFor(caller.memberId, date.toString())) throw badRequest("bad_id", "Ungültige ID.")
                        FamilyJson.encodeToJsonElement(d.copy(
                            date = date.toString(), flow = d.flow.coerceIn(0, 4),
                            symptoms = d.symptoms.map { it.take(30) }.distinct().take(30), moods = d.moods.map { it.take(30) }.distinct().take(20),
                            temperature = d.temperature?.takeIf { it in 30.0..45.0 }, weight = d.weight?.takeIf { it in 1.0..400.0 },
                            note = d.note?.trim()?.take(1000)?.takeIf { it.isNotEmpty() },
                        ))
                    }
                    else -> {
                        if (id != CycleSettingsData.idFor(caller.memberId)) throw badRequest("bad_id", "Ungültige ID.")
                        val st = FamilyJson.decodeFromJsonElement<CycleSettingsData>(data)
                        val family = Members.selectAll().where { Members.familyId eq caller.familyId }.map { it[Members.id] }.toSet()
                        FamilyJson.encodeToJsonElement(st.copy(
                            cycleLength = st.cycleLength.coerceIn(Cycles.PLAUSIBLE), periodLength = st.periodLength.coerceIn(1, 15),
                            lutealLength = st.lutealLength.coerceIn(8, 20),
                            sharedWith = st.sharedWith.filter { it in family && it != caller.memberId }.distinct(),
                        ))
                    }
                }
            }

            else -> {
                requireLevel(level, PermissionLevel.WRITE)
                return data
            }
        }
    }

    /** Freigaben des Periodenkalenders je Besitzerin (Partner-Modus). */
    private fun cycleShares(familyId: String): Map<String, CycleSettingsData> = db.tx {
        Records.selectAll().where { (Records.familyId eq familyId) and (Records.type eq RecordTypes.CYCLE_SETTINGS) and (Records.deleted eq false) }
            .mapNotNull { r -> r.recordData()?.let { d -> runCatching { r[Records.ownerId] to FamilyJson.decodeFromString<CycleSettingsData>(d) }.getOrNull() } }.toMap()
    }

    /** Darf [memberId] den Zyklus-Datensatz sehen? Besitzerin immer, sonst nur mit Freigabe (Tagebuch nur mit „Details teilen“). */
    private fun cycleVisible(type: String, ownerId: String, memberId: String, shares: Map<String, CycleSettingsData>): Boolean {
        if (ownerId == memberId) return true
        val s = shares[ownerId] ?: return false
        return memberId in s.sharedWith && (type != RecordTypes.CYCLE_DAY || s.shareDetails)
    }

    /** 0.25.0: Familien-Paare mit eigenen Fotos: nur Bilder aus Alben, die alle Mitspielenden sehen dürfen. */
    private fun Transaction.requireSharedPhotos(caller: Caller, mediaIds: List<String>, players: List<String>) {
        requireLevel(family.permissionsFor(caller)[Module.GALLERY] ?: PermissionLevel.NONE, PermissionLevel.READ)
        val roles = Members.selectAll().where { Members.familyId eq caller.familyId }.associate { it[Members.id] to it[Members.role] }
        val shared = Records.selectAll().where { (Records.familyId eq caller.familyId) and (Records.type eq RecordTypes.ALBUM) and (Records.deleted eq false) }.filter { row ->
            val a = row.recordData()?.let { d -> runCatching { FamilyJson.decodeFromString<AlbumData>(d) }.getOrNull() }
            a != null && players.all { Albums.visibleTo(a, row[Records.ownerId], it, roles[it] == Role.PARENT.name) }
        }.map { it[Records.id] }.toSet()
        val ok = familyRecords(caller.familyId, RecordTypes.PHOTO, PhotoData.serializer()).filter { (_, p) -> p.kind == PhotoKind.IMAGE && p.albumId in shared }.map { it.second.mediaId }.toSet()
        if (!ok.containsAll(mediaIds)) throw badRequest("bad_photos", "Diese Fotos dürfen nicht alle Mitspielenden sehen.")
    }

    /** Album sichtbar für den Aufrufer? (Eltern sehen alle Alben.) */
    private fun Transaction.requireAlbumAccess(caller: Caller, albumId: String) {
        val row = Records.selectAll().where { (Records.id eq albumId) and (Records.familyId eq caller.familyId) and (Records.type eq RecordTypes.ALBUM) and (Records.deleted eq false) }
            .singleOrNull() ?: throw badRequest("bad_album", "Album unbekannt.")
        val album = row.recordData()?.let { FamilyJson.decodeFromString<AlbumData>(it) } ?: throw notFound()
        if (!Albums.visibleTo(album, row[Records.ownerId], caller.memberId, caller.isParent)) throw forbidden()
    }

    /**
     * Änderung durch den Server selbst (Taschengeld-Gutschrift, Fahrten aus Vorlagen …).
     * Liefert die neue seq; [onChanged] wird aufgerufen, damit Geräte abgleichen.
     */
    fun systemUpsert(familyId: String, type: String, id: String, ownerId: String, json: String?, deleted: Boolean = false, notify: Boolean = true): Long {
        val spec = RecordTypes.all[type] ?: error("unknown type")
        val next = db.tx {
            val existing = Records.selectAll().where { Records.id eq id }.singleOrNull()
            if (existing != null && existing[Records.familyId] != familyId) error("foreign record")
            val n = seq.incrementAndGet()
            if (existing == null) {
                if (deleted) return@tx -1L
                Records.insert {
                    it[Records.id] = id
                    it[Records.familyId] = familyId
                    it[Records.type] = type
                    it[module] = spec.module.name
                    it[Records.ownerId] = ownerId
                    it[data] = DataCipher.seal(type, json)
                    it[Records.deleted] = false
                    it[Records.seq] = n
                    it[updatedAt] = clock.now()
                    it[updatedBy] = ownerId
                }
            } else {
                if (deleted && existing[Records.deleted]) return@tx -1L
                Records.update({ Records.id eq id }) {
                    if (!deleted) it[data] = DataCipher.seal(type, json)
                    it[Records.deleted] = deleted
                    it[Records.seq] = n
                    it[updatedAt] = clock.now()
                }
            }
            n
        }
        if (next > 0 && notify) onChanged(familyId, next, "")
        return next
    }

    /**
     * Löscht alle Datensätze eines Mitglieds endgültig (Inhalt weg, Gelöscht-Markierung bleibt,
     * damit die Handys sie beim Abgleich entfernen). Gehört ein Datensatz dem Mitglied oder
     * steht es als „memberId“ darin, wird er gelöscht – außer Typen aus [keep] (Chat, Medien).
     */
    fun purgeMember(familyId: String, memberId: String, keep: Set<String>): Int {
        var last = 0L
        val count = db.tx {
            var n = 0
            Records.selectAll().where { Records.familyId eq familyId }.toList().forEach { row ->
                if (row[Records.type] in keep) return@forEach
                val json = runCatching { row.recordData() }.getOrNull()
                val owned = row[Records.ownerId] == memberId || json?.let {
                    runCatching {
                        (FamilyJson.parseToJsonElement(it) as? kotlinx.serialization.json.JsonObject)
                            ?.get("memberId")?.let { v -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content } == memberId
                    }.getOrDefault(false)
                } == true
                if (!owned) return@forEach
                val id = row[Records.id]
                if (!row[Records.deleted]) {
                    val s = seq.incrementAndGet()
                    Records.update({ Records.id eq id }) {
                        it[data] = null; it[deleted] = true; it[Records.seq] = s; it[updatedAt] = clock.now()
                    }
                    last = s; n++
                } else if (row[Records.data] != null) {
                    Records.update({ Records.id eq id }) { it[data] = null }
                    n++
                }
            }
            n
        }
        if (last > 0) onChanged(familyId, last, "")
        return count
    }

    /**
     * Einträge ehemaliger Mitglieder zählen (0.13.1): je Mitglieds-ID die Anzahl je Typ.
     * Berücksichtigt entfernte Mitglieder ([removed]) und IDs, die in keinem Mitglied mehr vorkommen
     * (vor 0.13.1 endgültig gelöscht; erkannt über Eigentümer und „memberId“).
     */
    fun formerScan(familyId: String, allMembers: Set<String>, removed: Set<String>): Map<String, Map<String, Int>> {
        val uuid = Regex("[0-9a-fA-F-]{36}")
        val out = HashMap<String, HashMap<String, Int>>()
        db.tx {
            Records.selectAll().where { (Records.familyId eq familyId) and (Records.deleted eq false) }.forEach { row ->
                val type = row[Records.type]
                if (type in MemberTransfer.NEVER) return@forEach
                val json = runCatching { row.recordData()?.let { FamilyJson.parseToJsonElement(it) } }.getOrNull()
                val ids = HashSet<String>()
                removed.forEach { if (MemberTransfer.references(row[Records.ownerId], json, it)) ids += it }
                val owner = row[Records.ownerId]
                if (owner.matches(uuid) && owner !in allMembers) ids += owner
                ((json as? kotlinx.serialization.json.JsonObject)?.get("memberId") as? kotlinx.serialization.json.JsonPrimitive)?.content
                    ?.takeIf { it.matches(uuid) && it !in allMembers }?.let { ids += it }
                ids.forEach { id -> out.getOrPut(id) { HashMap() }.merge(type, 1, Int::plus) }
            }
        }
        return out
    }

    /**
     * Einträge von [old] auf [new] übertragen (0.13.1): Eigentümer und jede Nennung der ID werden ersetzt.
     * Einträge mit fester Mitglieds-ID (Stundenplan …) bekommen die ID des neuen Mitglieds; hat das schon
     * einen solchen Eintrag, wird er nur mit [replace] überschrieben, sonst bleibt der alte liegen.
     */
    fun transferMember(familyId: String, old: String, new: String, types: Set<String>, replace: Boolean): MemberTransferResult {
        var moved = 0; var replaced = 0; var skipped = 0; var last = 0L
        db.tx {
            Records.selectAll().where { (Records.familyId eq familyId) and (Records.deleted eq false) and (Records.type inList types.toList()) }.toList().forEach { row ->
                val type = row[Records.type]
                if (type in MemberTransfer.NEVER) return@forEach
                val raw = runCatching { row.recordData() }.getOrNull()
                val json = raw?.let { runCatching { FamilyJson.parseToJsonElement(it) }.getOrNull() }
                if (!MemberTransfer.references(row[Records.ownerId], json, old)) return@forEach
                val newJson = json?.let { MemberTransfer.rewrite(it, old, new) }
                val newData = newJson?.toString() ?: raw
                val owner = row[Records.ownerId].let { if (it == old) new else it }
                val id = row[Records.id]
                val newId = MemberTransfer.rekey(type, id, newJson as? kotlinx.serialization.json.JsonObject, old, new)
                val now = clock.now()
                if (newId == null || newId == id) {
                    val s = seq.incrementAndGet()
                    Records.update({ Records.id eq id }) {
                        it[data] = DataCipher.seal(type, newData); it[ownerId] = owner; it[Records.seq] = s; it[updatedAt] = now
                    }
                    last = s; moved++
                    return@forEach
                }
                val target = Records.selectAll().where { Records.id eq newId }.singleOrNull()
                if (target != null && target[Records.familyId] != familyId) { skipped++; return@forEach }
                if (target != null && !target[Records.deleted] && !replace) { skipped++; return@forEach }
                val s1 = seq.incrementAndGet()
                if (target == null) {
                    Records.insert {
                        it[Records.id] = newId; it[Records.familyId] = familyId; it[Records.type] = type; it[module] = row[Records.module]
                        it[ownerId] = owner; it[data] = DataCipher.seal(type, newData); it[deleted] = false; it[Records.seq] = s1
                        it[updatedAt] = now; it[updatedBy] = row[Records.updatedBy]
                    }
                    moved++
                } else {
                    if (!target[Records.deleted]) replaced++ else moved++
                    Records.update({ Records.id eq newId }) {
                        it[ownerId] = owner; it[data] = DataCipher.seal(type, newData); it[deleted] = false; it[Records.seq] = s1; it[updatedAt] = now
                    }
                }
                val s2 = seq.incrementAndGet()
                Records.update({ Records.id eq id }) { it[data] = null; it[deleted] = true; it[Records.seq] = s2; it[updatedAt] = now }
                last = s2
            }
        }
        if (last > 0) onChanged(familyId, last, "")
        return MemberTransferResult(moved, replaced, skipped)
    }

    /** Einmalig beim Start: ältere, noch unverschlüsselte sensible Datensätze verschlüsseln. */
    fun sealExisting(): Int = db.tx {
        var n = 0
        Records.selectAll().where { Records.type inList RecordTypes.ENCRYPTED.toList() }.forEach { row ->
            val raw = row[Records.data]
            if (raw != null && !DataCipher.isEncrypted(raw)) {
                Records.update({ Records.id eq row[Records.id] }) { it[data] = DataCipher.encrypt(raw) }
                n++
            }
        }
        n
    }

    fun recordExists(id: String): Boolean = db.tx { Records.selectAll().where { (Records.id eq id) and (Records.deleted eq false) }.count() > 0 }

    /** Datensatz erneut ausliefern (z. B. Zeitkapsel freigeschaltet), ohne ihn zu ändern. */
    fun touch(familyId: String, id: String): Long {
        val n = db.tx {
            if (Records.selectAll().where { (Records.id eq id) and (Records.familyId eq familyId) }.count() == 0L) return@tx -1L
            val s = seq.incrementAndGet()
            Records.update({ Records.id eq id }) { it[Records.seq] = s }
            s
        }
        if (n > 0) onChanged(familyId, n, "")
        return n
    }

    fun <T> record(familyId: String, id: String, serializer: kotlinx.serialization.KSerializer<T>): T? = db.tx {
        Records.selectAll().where { (Records.id eq id) and (Records.familyId eq familyId) and (Records.deleted eq false) }.singleOrNull()
            ?.recordData()?.let { runCatching { FamilyJson.decodeFromString(serializer, it) }.getOrNull() }
    }

    fun pull(caller: Caller, since: Long, limit: Int): PullResponse {
        val max = limit.coerceIn(1, 1000)
        val rows = db.tx {
            Records.selectAll().where { (Records.familyId eq caller.familyId) and (Records.seq greater since) }
                .orderBy(Records.seq)
                .limit(max + 1)
                .toList()
        }
        val hasMore = rows.size > max
        val page = rows.take(max)
        val perms = family.permissionsFor(caller)
        val names by lazy { family.memberNames(caller.familyId) }
        // Mitglieder aller Gruppen-/Einzelchats (auch gelöschter), um private Chats zu filtern.
        val chats by lazy {
            db.tx {
                Records.selectAll().where { (Records.familyId eq caller.familyId) and (Records.type eq RecordTypes.CHAT) }
                    .associate { r -> r[Records.id] to (r.recordData()?.let { FamilyJson.decodeFromString<ChatData>(it).memberIds } ?: emptyList()) }
            }
        }
        val albums by lazy {
            db.tx {
                Records.selectAll().where { (Records.familyId eq caller.familyId) and (Records.type eq RecordTypes.ALBUM) and (Records.deleted eq false) }
                    .mapNotNull { r -> r.recordData()?.let { r[Records.id] to (r[Records.ownerId] to FamilyJson.decodeFromString<AlbumData>(it)) } }.toMap()
            }
        }
        val shares by lazy { cycleShares(caller.familyId) }
        val records = page.mapNotNull { row -> filterFor(caller, perms, row, { names[it] }, { chats[it] }, { albums[it] }, { shares }) }
        // Der Zeiger rückt auch über herausgefilterte Datensätze hinweg vor.
        val latest = page.lastOrNull()?.get(Records.seq) ?: since.coerceAtLeast(0)
        return PullResponse(records, latest, hasMore)
    }

    /** Filter für Kinder und Gäste. Liefert null, wenn das Gerät den Datensatz gar nicht kennen darf. */
    private fun filterFor(
        caller: Caller, perms: Map<Module, PermissionLevel>, row: ResultRow,
        nameOf: (String) -> String?, chatMembersOf: (String) -> List<String>?,
        albumOf: (String) -> Pair<String, AlbumData>? = { null },
        cycleShares: () -> Map<String, CycleSettingsData> = { emptyMap() },
    ): RecordDto? {
        // 0.19.7: Spiele-Tablet – alles außer den Spielen verlässt den Server nicht
        if (caller.gamesOnly && RecordTypes.all[row[Records.type]]?.module != Module.GAMES) return null
        val base = RecordDto(
            id = row[Records.id],
            type = row[Records.type],
            ownerId = row[Records.ownerId],
            data = row.recordData()?.let { FamilyJson.parseToJsonElement(it) },
            deleted = row[Records.deleted],
            seq = row[Records.seq],
            updatedAt = row[Records.updatedAt],
            updatedBy = row[Records.updatedBy],
        )
        if (base.deleted) return base.copy(data = null)

        // Periodenkalender: privat – auch Eltern sehen fremde Daten nur mit Freigabe (Partner-Modus).
        if (base.type in RecordTypes.CYCLE) {
            if (!cycleVisible(base.type, base.ownerId, caller.memberId, cycleShares())) return base.copy(data = null, deleted = true)
            if (base.type == RecordTypes.CYCLE_SETTINGS && base.ownerId != caller.memberId && base.data != null) {
                // Freigegebene sehen nur, was sie für die Vorhersage brauchen.
                val st = FamilyJson.decodeFromJsonElement<CycleSettingsData>(base.data!!)
                return base.copy(data = FamilyJson.encodeToJsonElement(CycleSettingsData(
                    cycleLength = st.cycleLength, periodLength = st.periodLength, lutealLength = st.lutealLength,
                    autoAverage = st.autoAverage, showFertility = st.showFertility, remindPeriodDaysBefore = null,
                    sharedWith = st.sharedWith, shareDetails = st.shareDetails,
                )))
            }
        }

        // Private Chats sehen nur ihre Mitglieder – auch Eltern nicht. Nicht-Mitglieder bekommen einen Löschhinweis.
        val chatId = when (base.type) {
            RecordTypes.CHAT -> base.id
            RecordTypes.CHAT_MESSAGE -> base.data?.let { FamilyJson.decodeFromJsonElement<ChatMessageData>(it).chatId }
            RecordTypes.CHAT_READ -> base.data?.let { FamilyJson.decodeFromJsonElement<ChatReadData>(it).chatId }
            else -> null
        }
        if (chatId != null && chatId != caller.familyId) {
            val members = chatMembersOf(chatId) ?: emptyList()
            if (caller.memberId !in members) return base.copy(data = null, deleted = true)
        }
        // Wunschzettel: Wer reserviert hat, bleibt für den Beschenkten unsichtbar – auch für Eltern.
        if (base.type == RecordTypes.WISH && base.data != null) {
            val w = FamilyJson.decodeFromJsonElement<WishData>(base.data!!)
            if (w.forMemberId == caller.memberId && (w.reservedBy != null || w.purchased)) {
                return base.copy(data = FamilyJson.encodeToJsonElement(w.copy(reservedBy = null, purchased = false)))
            }
        }
        // Geschenkideen sieht die beschenkte Person nie.
        if (base.type == RecordTypes.GIFT_IDEA && base.data != null) {
            if (FamilyJson.decodeFromJsonElement<GiftIdeaData>(base.data!!).personId == caller.memberId) return base.copy(data = null, deleted = true)
        }
        // Kindergeräte: PIN-Hash verlässt den Server nie; Einstellungen sehen nur Eltern.
        if (base.type == RecordTypes.GUARD_SETTINGS && base.data != null) {
            if (!caller.isParent) return null
            val s = FamilyJson.decodeFromJsonElement<GuardSettingsData>(base.data!!)
            return base.copy(data = FamilyJson.encodeToJsonElement(s.copy(pin = null, pinHash = null, pinSalt = null)))
        }
        if (base.type in GUARD_PERSONAL && base.data != null && !caller.isParent) {
            val owner = (base.data as? kotlinx.serialization.json.JsonObject)?.get("memberId")?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
            if (owner != caller.memberId) return null
        }
        // Karten & Codes: nur Ersteller und freigegebene Mitglieder – auch Eltern sehen fremde Einträge nicht.
        if (base.type == RecordTypes.CODE && base.data != null) {
            if (!Codes.visibleTo(FamilyJson.decodeFromJsonElement<CodeData>(base.data!!), base.ownerId, caller.memberId)) return base.copy(data = null, deleted = true)
        }
        // Galerie: ausgeblendete Alben samt Fotos und Kommentaren als gelöscht senden.
        val albumId = when (base.type) {
            RecordTypes.ALBUM -> base.id
            RecordTypes.PHOTO -> base.data?.let { FamilyJson.decodeFromJsonElement<PhotoData>(it).albumId }
            RecordTypes.PHOTO_COMMENT -> base.data?.let { FamilyJson.decodeFromJsonElement<PhotoCommentData>(it).albumId }
            else -> null
        }
        if (albumId != null && !caller.isParent) {
            val (owner, album) = albumOf(albumId) ?: return base.copy(data = null, deleted = true)
            if (!Albums.visibleTo(album, owner, caller.memberId, false)) return base.copy(data = null, deleted = true)
        }
        if (caller.isParent) return base

        // Zeitkapsel: Briefe und Sprachnachrichten sieht nur das Kind, für das sie sind – und erst ab dem Freischalt-Tag
        // (vorher höchstens den verschlossenen Umschlag). Kindermund und Fotos sehen alle mit Leserecht.
        if (base.type == RecordTypes.MEMORY && base.data != null) {
            val m = FamilyJson.decodeFromJsonElement<MemoryData>(base.data!!)
            val personal = m.kind == MemoryKind.LETTER || m.kind == MemoryKind.VOICE
            if (personal && m.forMemberId != caller.memberId && m.authorId != caller.memberId) return base.copy(data = null, deleted = true)
            val today = java.time.Instant.ofEpochMilli(clock.now()).atZone(db.tx { familyZone(caller.familyId) }).toLocalDate()
            if (m.authorId != caller.memberId && TimeCapsule.isLocked(m, today)) {
                return if (m.teaser && m.forMemberId == caller.memberId) base.copy(data = FamilyJson.encodeToJsonElement(TimeCapsule.teaserOf(m)))
                else base.copy(data = null, deleted = true)
            }
        }

        // Gesundheitsdaten: Kinder sehen nur ihre eigenen.
        if (base.type in setOf(RecordTypes.MEDICATION, RecordTypes.MED_INTAKE, RecordTypes.APPOINTMENT) && base.data != null) {
            val owner = (base.data as? kotlinx.serialization.json.JsonObject)?.get("memberId")?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
            if (owner != caller.memberId) return null
        }

        // Taschengeld: Kinder sehen nur ihr eigenes Konto.
        if (base.type in setOf(RecordTypes.ALLOWANCE_ACCOUNT, RecordTypes.ALLOWANCE_TX, RecordTypes.SAVINGS_GOAL) && base.data != null) {
            val owner = (base.data as? kotlinx.serialization.json.JsonObject)?.get("memberId")?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
            if (owner != caller.memberId) return null
        }

        // Bereich aus dem Typ (0.15.0: Tagesablauf usw. haben eigene Bereiche; gespeicherte Zeilen tragen noch den alten)
        val module = RecordTypes.all[base.type]?.module ?: runCatching { Module.valueOf(row[Records.module]) }.getOrNull() ?: return null
        if ((perms[module] ?: PermissionLevel.NONE) == PermissionLevel.NONE) return null

        val payload = base.data
        if (base.type == RecordTypes.EVENT && payload != null) {
            val ev = FamilyJson.decodeFromJsonElement<EventData>(payload)
            val visibility = ev.childVisibilityOverrides[caller.memberId] ?: ev.childVisibility
            return when (visibility) {
                ChildVisibility.FULL -> base.copy(data = FamilyJson.encodeToJsonElement(ev.copy(childVisibilityOverrides = emptyMap())))
                // Ausgeblendet: als gelöscht senden, damit ein früher sichtbarer Termin vom Kindergerät verschwindet.
                ChildVisibility.HIDDEN -> base.copy(data = null, deleted = true)
                ChildVisibility.BUSY_ONLY -> {
                    val owner = nameOf(base.ownerId) ?: "Familie"
                    val reduced = EventData(
                        title = "Termin von $owner",
                        start = ev.start,
                        end = ev.end,
                        allDay = ev.allDay,
                        memberIds = ev.memberIds,
                        recurrence = ev.recurrence,
                        recurrenceUntil = ev.recurrenceUntil,
                        childVisibility = ChildVisibility.BUSY_ONLY,
                        busyOnly = true,
                    )
                    base.copy(data = FamilyJson.encodeToJsonElement(reduced))
                }
            }
        }
        return base
    }

    fun latestSeq(): Long = seq.get()

    private val GUARD_PERSONAL = setOf(RecordTypes.GUARD_RULES, RecordTypes.GUARD_STATUS, RecordTypes.GUARD_REQUEST, RecordTypes.GUARD_COMMAND)
}
