package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.*
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Familie, Mitglieder, Geräte, Anmeldung, Einladungen und Rechte.
 * Alle Prüfungen passieren hier auf dem Server – die App zeigt nur an, was erlaubt ist.
 */
class FamilyService(
    private val db: Db,
    private val tokens: Tokens,
    private val config: ServerConfig,
    private val clock: AppClock,
) {
    private val log = LoggerFactory.getLogger("FamilyService")

    private fun uuid() = UUID.randomUUID().toString()

    // ---------------- Einrichtung ----------------

    fun isSetupDone(): Boolean = db.tx { Families.selectAll().count() > 0 }

    /**
     * Erzeugt einen neuen Einrichtungs-Code, falls noch keine Familie existiert.
     * Der Klartext wird nur zurückgegeben (und beim Start ins Log geschrieben), gespeichert wird der Hash.
     */
    fun createSetupCode(): String? {
        if (isSetupDone()) return null
        val code = Crypto.setupCode()
        db.tx {
            Settings.deleteWhere { Settings.key eq "setup_code_hash" }
            Settings.insert {
                it[key] = "setup_code_hash"
                it[value] = Crypto.sha256(code)
            }
        }
        return code
    }

    fun setup(req: SetupRequest): TokenResponse = db.tx {
        if (Families.selectAll().count() > 0) throw ApiException(HttpStatusCode.Conflict, "already_setup", "Der Server ist bereits eingerichtet.")
        val stored = Settings.selectAll().where { Settings.key eq "setup_code_hash" }.singleOrNull()?.get(Settings.value)
        val given = Crypto.sha256(req.setupCode.uppercase().filter { it.isLetterOrDigit() })
        if (stored == null || stored != given) throw ApiException(HttpStatusCode.Forbidden, "bad_setup_code", "Der Einrichtungs-Code ist falsch.")
        validateName(req.parentName)
        validatePassword(req.password)
        if (req.familyName.isBlank()) throw badRequest("bad_family_name", "Bitte einen Familiennamen eingeben.")

        val now = clock.now()
        val familyId = uuid()
        Families.insert {
            it[id] = familyId
            it[name] = req.familyName.trim()
            it[timezone] = "Europe/Berlin"
            it[bundesland] = null
            it[requireApproval] = true
            it[createdAt] = now
        }
        val memberId = insertMember(familyId, req.parentName, Role.PARENT, req.color, MemberStatus.ACTIVE, now)
        Members.update({ Members.id eq memberId }) {
            it[email] = req.email.trim().lowercase()
            it[passwordHash] = Crypto.hashPassword(req.password)
        }
        Settings.deleteWhere { Settings.key eq "setup_code_hash" }
        log.info("Familie '{}' eingerichtet", req.familyName)
        newDeviceWithTokens(memberId, familyId, Role.PARENT, req.deviceName, now)
    }

    // ---------------- Anmeldung ----------------

    fun login(req: LoginRequest): TokenResponse = db.tx {
        val row = Members.selectAll().where { Members.email eq req.email.trim().lowercase() }.singleOrNull()
        val hash = row?.get(Members.passwordHash)
        if (row == null || hash == null || !Crypto.verifyPassword(req.password, hash) ||
            row[Members.status] != MemberStatus.ACTIVE.name
        ) {
            throw ApiException(HttpStatusCode.Unauthorized, "bad_login", "E-Mail oder Passwort ist falsch.")
        }
        newDeviceWithTokens(row[Members.id], row[Members.familyId], Role.valueOf(row[Members.role]), req.deviceName, clock.now())
    }

    /**
     * Neues Token-Paar; das alte Erneuerungs-Token wird ungültig (Rotation).
     * Ausnahme: Das unmittelbar vorherige Token wird noch angenommen. Ging die Antwort der letzten Erneuerung
     * unterwegs verloren (Funkloch, App im Hintergrund beendet), hätte das Handy sonst nur noch das alte Token
     * und wäre am nächsten Morgen abgemeldet.
     */
    fun refresh(refreshToken: String): TokenResponse = db.tx {
        val now = clock.now()
        val hash = Crypto.sha256(refreshToken)
        val device = Devices.selectAll().where { Devices.refreshHash eq hash }.singleOrNull()
            ?: Devices.selectAll().where { Devices.prevRefreshHash eq hash }.singleOrNull()
            ?: throw ApiException(HttpStatusCode.Unauthorized, "bad_refresh", "Sitzung abgelaufen. Bitte neu verbinden.")
        // Mit dem aktuellen Token erneuert: dieses wird zum „vorherigen“. Mit dem vorherigen: es bleibt das vorherige.
        val prev = if (device[Devices.refreshHash] == hash) hash else device[Devices.prevRefreshHash]
        if (device[Devices.revoked] || (device[Devices.refreshExpires] ?: 0) < now) {
            throw ApiException(HttpStatusCode.Unauthorized, "bad_refresh", "Sitzung abgelaufen. Bitte neu verbinden.")
        }
        val member = Members.selectAll().where { Members.id eq device[Devices.memberId] }.single()
        if (member[Members.status] != MemberStatus.ACTIVE.name) {
            throw ApiException(HttpStatusCode.Unauthorized, "member_inactive", "Dieses Mitglied ist nicht mehr aktiv.")
        }
        issueTokens(device[Devices.id], member[Members.id], member[Members.familyId], Role.valueOf(member[Members.role]), now, prev)
    }

    /** Prüft bei jeder Anfrage, ob Gerät und Mitglied noch gültig sind. */
    fun checkCaller(caller: Caller) {
        val ok = db.tx {
            val device = Devices.selectAll().where { Devices.id eq caller.deviceId }.singleOrNull()
            val member = Members.selectAll().where { Members.id eq caller.memberId }.singleOrNull()
            val valid = device != null && !device[Devices.revoked] &&
                member != null && member[Members.status] == MemberStatus.ACTIVE.name &&
                member[Members.role] == caller.role.name &&
                device[Devices.gamesOnly] == caller.gamesOnly
            if (valid && clock.now() - device!![Devices.lastSeen] > 60_000) {
                Devices.update({ Devices.id eq caller.deviceId }) { it[lastSeen] = clock.now() }
            }
            valid
        }
        if (!ok) throw ApiException(HttpStatusCode.Unauthorized, "session_invalid", "Sitzung ungültig. Bitte neu verbinden.")
    }

    // ---------------- Einladungen & Beitritt ----------------

    fun createInvite(caller: Caller, req: InviteCreateRequest): InviteDto {
        requireParent(caller)
        val minutes = req.validityMinutes
        if (minutes !in 5..(7 * 24 * 60)) throw badRequest("bad_validity", "Gültigkeit muss zwischen 5 Minuten und 7 Tagen liegen.")
        // „Weiteres Gerät“ / „Erneut einladen“: für aktive und (ab 0.13.3) entfernte Mitglieder der eigenen Familie;
        // die Rolle kommt vom Mitglied, die ID bleibt dieselbe.
        val target = req.forMemberId?.let { mid ->
            db.tx {
                Members.selectAll().where {
                    (Members.id eq mid) and (Members.familyId eq caller.familyId) and
                        (Members.status inList listOf(MemberStatus.ACTIVE.name, MemberStatus.REMOVED.name))
                }.singleOrNull()
            } ?: throw notFound()
        }
        val role = target?.let { Role.valueOf(it[Members.role]) } ?: req.role
        if (req.gamesOnly) {
            if (target == null || target[Members.status] != MemberStatus.ACTIVE.name || role == Role.DEVICE) throw badRequest("bad_member", "Bitte wählen, wer auf dem Tablet spielt.")
            if (permissionsOf(target[Members.id], role)[Module.GAMES] != PermissionLevel.WRITE)
                throw badRequest("no_games", "${target[Members.name]} darf die Familienspiele nicht spielen. Bitte zuerst unter Mitglieder → Rechte freigeben.")
        }
        val prefill = target?.get(Members.name) ?: req.prefillName?.trim()?.takeIf { n -> n.isNotEmpty() }
        val code = Crypto.inviteCode()
        val now = clock.now()
        val id = uuid()
        db.tx {
            Invites.insert {
                it[Invites.id] = id
                it[familyId] = caller.familyId
                it[codeHash] = Crypto.sha256(code)
                it[Invites.role] = role.name
                it[prefillName] = prefill
                it[forMember] = target?.get(Members.id)
                it[replaceDevices] = target != null && req.replaceDevices && !req.gamesOnly
                it[gamesOnly] = req.gamesOnly
                it[expiresAt] = now + minutes * 60_000L
                it[createdBy] = caller.memberId
                it[revoked] = false
                it[createdAt] = now
            }
        }
        return InviteDto(
            id = id,
            role = role,
            prefillName = prefill,
            forMemberId = target?.get(Members.id),
            expiresAt = now + minutes * 60_000L,
            createdBy = caller.memberId,
            code = InviteCodes.format(code),
            joinUri = InviteCodes.joinUri(config.publicUrl, code),
            gamesOnly = req.gamesOnly,
        )
    }

    fun activeInvites(caller: Caller): List<InviteDto> {
        requireParent(caller)
        val now = clock.now()
        return db.tx {
            Invites.selectAll().where {
                (Invites.familyId eq caller.familyId) and Invites.usedAt.isNull() and
                    (Invites.revoked eq false) and (Invites.expiresAt greater now)
            }.map {
                InviteDto(it[Invites.id], Role.valueOf(it[Invites.role]), it[Invites.prefillName], it[Invites.expiresAt], it[Invites.createdBy], forMemberId = it[Invites.forMember], gamesOnly = it[Invites.gamesOnly])
            }
        }
    }

    fun revokeInvite(caller: Caller, inviteId: String) {
        requireParent(caller)
        val n = db.tx {
            Invites.update({ (Invites.id eq inviteId) and (Invites.familyId eq caller.familyId) }) { it[revoked] = true }
        }
        if (n == 0) throw notFound()
    }

    fun join(req: JoinRequest): JoinResponse = db.tx {
        if (!InviteCodes.isWellFormed(req.code)) throw invalidInvite()
        val now = clock.now()
        val invite = Invites.selectAll().where { Invites.codeHash eq Crypto.sha256(InviteCodes.normalize(req.code)) }.singleOrNull()
            ?: throw invalidInvite()
        if (invite[Invites.revoked] || invite[Invites.usedAt] != null) throw invalidInvite()
        if (invite[Invites.expiresAt] < now) {
            throw ApiException(HttpStatusCode.Gone, "invite_expired", "Diese Einladung ist abgelaufen. Bitte eine neue anfordern.")
        }
        // „Weiteres Gerät“ für ein bestehendes Mitglied: kein neues Mitglied, keine Bestätigung nötig
        // (ein angemeldetes Gerät dieses Mitglieds bzw. ein Elternteil hat den Code erzeugt).
        invite[Invites.forMember]?.let { mid ->
            val member = Members.selectAll().where { Members.id eq mid }.singleOrNull()
            if (member == null || member[Members.familyId] != invite[Invites.familyId]) throw invalidInvite()
            when (member[Members.status]) {
                MemberStatus.ACTIVE.name -> Unit
                // 0.13.3: entferntes Mitglied kommt mit derselben ID zurück – alle Einträge sind sofort wieder da
                MemberStatus.REMOVED.name -> if (invite[Invites.gamesOnly]) throw invalidInvite() else Members.update({ Members.id eq mid }) { it[status] = MemberStatus.ACTIVE.name }
                else -> throw invalidInvite()
            }
            if (invite[Invites.replaceDevices]) {
                Devices.update({ Devices.memberId eq mid }) { it[revoked] = true; it[refreshHash] = null; it[pollHash] = null }
            }
            Invites.update({ Invites.id eq invite[Invites.id] }) { it[usedAt] = now; it[usedBy] = mid }
            return@tx JoinResponse(JoinStatus.APPROVED, tokens = newDeviceWithTokens(mid, member[Members.familyId], Role.valueOf(member[Members.role]), req.deviceName, now, invite[Invites.gamesOnly]))
        }
        val familyId = invite[Invites.familyId]
        val family = Families.selectAll().where { Families.id eq familyId }.single()
        val role = Role.valueOf(invite[Invites.role])
        // Infoscreen: Name legt das Elternteil beim Einrichten fest, auf dem Tablet muss niemand etwas eintippen
        val joinName = if (role == Role.DEVICE) invite[Invites.prefillName]?.takeIf { it.isNotBlank() } ?: req.name.ifBlank { "Infoscreen" } else req.name
        validateName(joinName)
        val needsApproval = family[Families.requireApproval]
        // Infoscreens richten Eltern selbst ein – keine zusätzliche Bestätigung nötig
        val status = if (needsApproval && role != Role.DEVICE) MemberStatus.PENDING else MemberStatus.ACTIVE
        val memberId = insertMember(familyId, joinName, role, req.color, status, now)

        // Einladung ist ab jetzt verbraucht – auch wenn die Bestätigung noch aussteht.
        Invites.update({ Invites.id eq invite[Invites.id] }) {
            it[usedAt] = now
            it[usedBy] = memberId
        }
        if (status == MemberStatus.PENDING) {
            val pollToken = Crypto.randomToken()
            Devices.insert {
                it[id] = uuid()
                it[Devices.memberId] = memberId
                it[name] = req.deviceName.take(100)
                it[pollHash] = Crypto.sha256(pollToken)
                it[lastSeen] = now
                it[revoked] = false
                it[createdAt] = now
            }
            onJoinRequest(familyId, memberId, joinName.trim())
            JoinResponse(JoinStatus.PENDING, pollToken = pollToken)
        } else {
            JoinResponse(JoinStatus.APPROVED, tokens = newDeviceWithTokens(memberId, familyId, role, req.deviceName, now))
        }
    }

    /** Die App fragt nach dem Beitritt regelmäßig, ob ein Elternteil zugestimmt hat. */
    fun pollJoin(pollToken: String): JoinResponse = db.tx {
        val device = Devices.selectAll().where { Devices.pollHash eq Crypto.sha256(pollToken) }.singleOrNull()
            ?: return@tx JoinResponse(JoinStatus.REJECTED)
        val member = Members.selectAll().where { Members.id eq device[Devices.memberId] }.single()
        when (MemberStatus.valueOf(member[Members.status])) {
            MemberStatus.PENDING -> JoinResponse(JoinStatus.PENDING, pollToken = pollToken)
            MemberStatus.REMOVED -> {
                Devices.update({ Devices.id eq device[Devices.id] }) { it[pollHash] = null; it[revoked] = true }
                JoinResponse(JoinStatus.REJECTED)
            }
            MemberStatus.ACTIVE -> {
                Devices.update({ Devices.id eq device[Devices.id] }) { it[pollHash] = null }
                JoinResponse(
                    JoinStatus.APPROVED,
                    tokens = issueTokens(device[Devices.id], member[Members.id], member[Members.familyId], Role.valueOf(member[Members.role]), clock.now()),
                )
            }
        }
    }

    fun joinRequests(caller: Caller): List<JoinRequestDto> {
        requireParent(caller)
        return db.tx {
            Members.selectAll().where { (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.PENDING.name) }.map { m ->
                val device = Devices.selectAll().where { Devices.memberId eq m[Members.id] }.firstOrNull()
                JoinRequestDto(m[Members.id], m[Members.name], m[Members.color], Role.valueOf(m[Members.role]), device?.get(Devices.name) ?: "", m[Members.createdAt])
            }
        }
    }

    fun decideJoin(caller: Caller, memberId: String, approve: Boolean) {
        requireParent(caller)
        val n = db.tx {
            Members.update({
                (Members.id eq memberId) and (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.PENDING.name)
            }) { it[status] = if (approve) MemberStatus.ACTIVE.name else MemberStatus.REMOVED.name }
        }
        if (n == 0) throw notFound("Keine offene Anfrage gefunden.")
    }

    // ---------------- Familie & Mitglieder ----------------

    fun me(caller: Caller): MeResponse = db.tx {
        val member = Members.selectAll().where { Members.id eq caller.memberId }.single().toMemberDto()
        val fam = familyDto(caller.familyId).let { if (caller.gamesOnly) it.copy(placeName = null, latitude = null, longitude = null) else it }
        MeResponse(if (caller.gamesOnly) member.forGames() else member, fam, permissionsFor(caller.copy(role = Role.valueOf(member.role.name))), caller.deviceId, caller.gamesOnly)
    }

    fun family(caller: Caller): FamilyDto = db.tx { familyDto(caller.familyId) }
    fun familyInfo(familyId: String): FamilyDto = db.tx { familyDto(familyId) }

    fun updateFamily(caller: Caller, req: UpdateFamilyRequest): FamilyDto {
        requireParent(caller)
        return db.tx {
            Families.update({ Families.id eq caller.familyId }) { row ->
                req.name?.takeIf { it.isNotBlank() }?.let { row[name] = it.trim() }
                req.bundesland?.let { row[bundesland] = it.ifBlank { null }?.let { b -> Holidays.subdivision(b) } }
                req.requireApproval?.let { row[requireApproval] = it }
                val lat = req.latitude
                val lon = req.longitude
                if (lat != null && lon != null) {
                    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) throw badRequest("bad_location", "Ungültige Koordinaten.")
                    row[latitude] = lat
                    row[longitude] = lon
                    row[placeName] = req.placeName?.take(200)
                }
            }
            familyDto(caller.familyId)
        }
    }

    /** Für Eltern: Welche Mitglieder haben ein Gerät mit Push-Adresse? Ohne Push klingeln Anrufe nur bei offener App. */
    fun pushStatus(caller: Caller): PushStatusDto {
        requireParent(caller)
        return db.tx {
            val ids = Members.selectAll().where { (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.ACTIVE.name) }.map { it[Members.id] }
            val withPush = if (ids.isEmpty()) emptySet() else Devices.selectAll()
                .where { (Devices.memberId inList ids) and (Devices.revoked eq false) and Devices.pushEndpoint.isNotNull() }
                .map { it[Devices.memberId] }.toSet()
            PushStatusDto(ids.associateWith { it in withPush })
        }
    }

    /** [includeDevices]: Infoscreens mitliefern (nur an Apps ab 0.8.6, ältere kennen die Rolle nicht). */
    fun members(caller: Caller, includeDevices: Boolean = true): List<MemberDto> = db.tx {
        Members.selectAll().where { (Members.familyId eq caller.familyId) and (Members.status eq MemberStatus.ACTIVE.name) }
            .orderBy(Members.createdAt)
            .map { it.toMemberDto() }
            .filter { (includeDevices && !caller.gamesOnly) || it.role != Role.DEVICE }
            .map { if (caller.gamesOnly) it.forGames() else it }
    }

    /** Für Spiele-Tablets: Name, Farbe und Bild genügen – ohne Telefonnummer und Geburtstag. */
    private fun MemberDto.forGames() = copy(phone = null, birthday = null)

    /** Namen der Mitglieder, z. B. für „Termin von Papa“. */
    fun memberNames(familyId: String): Map<String, String> = db.tx {
        Members.selectAll().where { Members.familyId eq familyId }.associate { it[Members.id] to it[Members.name] }
    }

    fun updateMember(caller: Caller, memberId: String, req: UpdateMemberRequest): MemberDto {
        val self = memberId == caller.memberId
        if (!self && !caller.isParent) throw forbidden()
        if ((req.role != null || req.kidMode != null) && !caller.isParent) throw forbidden("Nur Eltern dürfen Rolle und Kinder-Modus ändern.")
        if (req.role != null && self && req.role != Role.PARENT) throw badRequest("self_demote", "Du kannst dich nicht selbst herabstufen.")
        req.name?.let { validateName(it) }
        req.color?.let { if (!it.matches(Regex("#[0-9A-Fa-f]{6}"))) throw badRequest("bad_color", "Ungültige Farbe.") }
        return db.tx {
            val row = Members.selectAll().where { (Members.id eq memberId) and (Members.familyId eq caller.familyId) }.singleOrNull() ?: throw notFound()
            Members.update({ Members.id eq memberId }) { u ->
                req.name?.let { u[name] = it.trim() }
                req.color?.let { u[color] = it }
                req.birthday?.let { b ->
                    u[birthday] = b.ifBlank { null }?.let { Birthdays.parse(it)?.let(Birthdays::store) ?: throw badRequest("bad_birthday", "Ungültiges Geburtsdatum.") }
                }
                req.kidMode?.let { u[kidMode] = it }
                req.role?.let { u[role] = it.name }
                req.phone?.let { p -> u[phone] = p.filter { c -> c.isDigit() || c in "+ /-()" }.trim().take(40).ifBlank { null } }
            }
            val newRole = req.role
            if (newRole != null && newRole.name != row[Members.role]) {
                setPermissionsTx(memberId, defaultPermissions(newRole))
            }
            Members.selectAll().where { Members.id eq memberId }.single().toMemberDto()
        }
    }

    /** Profilbild setzen: selbst oder als Elternteil für ein anderes Mitglied (Abschnitt 3.5). */
    fun setAvatar(caller: Caller, memberId: String, mediaId: String?, media: MediaService): MemberDto {
        if (memberId != caller.memberId && !caller.isParent) throw forbidden()
        if (mediaId != null) {
            val m = media.info(caller.familyId, mediaId) ?: throw notFound("Bild nicht gefunden.")
            if (!m.mime.startsWith("image/")) throw badRequest("not_image", "Das ist kein Bild.")
        }
        return db.tx {
            val n = Members.update({ (Members.id eq memberId) and (Members.familyId eq caller.familyId) }) { it[avatarMediaId] = mediaId }
            if (n == 0) throw notFound()
            Members.selectAll().where { Members.id eq memberId }.single().toMemberDto()
        }
    }

    fun removeMember(caller: Caller, memberId: String) {
        requireParent(caller)
        if (memberId == caller.memberId) throw badRequest("self_remove", "Du kannst dich nicht selbst entfernen.")
        db.tx {
            val n = Members.update({ (Members.id eq memberId) and (Members.familyId eq caller.familyId) }) { it[status] = MemberStatus.REMOVED.name }
            if (n == 0) throw notFound()
            Devices.update({ Devices.memberId eq memberId }) { it[revoked] = true; it[refreshHash] = null }
        }
    }

    // ---------------- Rechte ----------------

    fun permissions(caller: Caller, memberId: String): PermissionsDto {
        if (memberId != caller.memberId && !caller.isParent) throw forbidden()
        return db.tx {
            val m = Members.selectAll().where { (Members.id eq memberId) and (Members.familyId eq caller.familyId) }.singleOrNull() ?: throw notFound()
            PermissionsDto(memberId, permissionsOf(memberId, Role.valueOf(m[Members.role])))
        }
    }

    fun setPermissions(caller: Caller, memberId: String, levels: Map<Module, PermissionLevel>): PermissionsDto {
        requireParent(caller)
        return db.tx {
            val m = Members.selectAll().where { (Members.id eq memberId) and (Members.familyId eq caller.familyId) }.singleOrNull() ?: throw notFound()
            val role = Role.valueOf(m[Members.role])
            if (role == Role.PARENT) throw badRequest("parent_permissions", "Eltern haben immer alle Rechte.")
            // Ältere Apps schicken die neuen Bereiche nicht mit: dann bleibt deren bisherige Stufe
            val current = permissionsOf(memberId, role)
            val cleaned = Module.entries.associateWith { mod ->
                if (mod in Permissions.PARENT_ONLY) PermissionLevel.NONE
                else levels[mod] ?: if (mod in Permissions.DERIVED) current[mod] ?: PermissionLevel.NONE else PermissionLevel.NONE
            }
            setPermissionsTx(memberId, cleaned)
            PermissionsDto(memberId, permissionsOf(memberId, role))
        }
    }

    fun applyTemplate(caller: Caller, memberId: String, template: PermissionTemplate): PermissionsDto {
        val result = setPermissions(caller, memberId, Permissions.template(template))
        db.tx { Members.update({ Members.id eq memberId }) { it[kidMode] = template == PermissionTemplate.CHILD_UNDER_10 } }
        return result
    }

    /** Rechte eines Mitglieds; Eltern haben immer alles. */
    private val NEW_CHILD_READ = setOf(Module.SIZES, Module.MEMORIES, Module.POLLS, Module.WASTE, Module.PANTRY, Module.DEPARTURES, Module.GUARD)

    /**
     * 0.15.1: Rechte für genau dieses Gerät: die des Kontos, begrenzt durch eigene Geräte-Regeln (Kindgeräte).
     * Für Abgleich und /me; Benachrichtigungen richten sich weiter nach dem Konto.
     */
    fun permissionsFor(caller: Caller): Map<Module, PermissionLevel> {
        val own = accountPermissionsFor(caller)
        return if (caller.gamesOnly) own.mapValues { (m, l) -> if (m == Module.GAMES) l else PermissionLevel.NONE } else own
    }

    private fun accountPermissionsFor(caller: Caller): Map<Module, PermissionLevel> {
        val base = permissionsOf(caller.memberId, caller.role)
        if (caller.role != Role.CHILD) return base
        val caps = db.tx {
            Records.selectAll().where { (Records.id eq DeviceRulesData.idFor(caller.memberId, caller.deviceId)) and (Records.familyId eq caller.familyId) and (Records.deleted eq false) }
                .singleOrNull()?.recordData()
        }?.let { runCatching { FamilyJson.decodeFromString(DeviceRulesData.serializer(), it) }.getOrNull() }
            ?.takeIf { it.memberId == caller.memberId && it.deviceId == caller.deviceId }?.modules.orEmpty()
        return Guard.capped(base, caps)
    }

    fun permissionsOf(memberId: String, role: Role): Map<Module, PermissionLevel> {
        if (role == Role.PARENT) return Permissions.parent()
        val stored = db.tx {
            PermissionsTable.selectAll().where { PermissionsTable.memberId eq memberId }
                .associate { Module.valueOf(it[PermissionsTable.module]) to PermissionLevel.valueOf(it[PermissionsTable.level]) }
        }
        val base = Module.entries.associateWith { mod ->
            if (mod in Permissions.PARENT_ONLY) PermissionLevel.NONE
            // Familienspiele kamen in 0.7.0 dazu: Kinder dürfen mitspielen, solange Eltern nichts anderes festlegen
            else stored[mod] ?: if (mod == Module.GAMES && role == Role.CHILD) PermissionLevel.WRITE
            // 0.9.0: neue Bereiche für bestehende Kinder lesbar, solange Eltern nichts anderes festlegen
            else if (role == Role.CHILD && mod in NEW_CHILD_READ) PermissionLevel.READ else PermissionLevel.NONE
        }
        // 0.15.0: Tagesablauf, Routinen, Scanner, Level ohne eigene Einstellung wie bisher (Aufgaben, Kalender, Startseite)
        return base + Permissions.DERIVED.filterKeys { it !in stored }.mapValues { (_, src) -> base[src] ?: PermissionLevel.NONE }
    }

    // ---------------- Geräte ----------------

    fun devices(caller: Caller): List<DeviceDto> = db.tx {
        val familyMembers = Members.selectAll().where { Members.familyId eq caller.familyId }.map { it[Members.id] }
        Devices.selectAll().where { (Devices.memberId inList familyMembers) and (Devices.revoked eq false) and Devices.pollHash.isNull() }
            .filter { caller.isParent || it[Devices.memberId] == caller.memberId }
            .map { DeviceDto(it[Devices.id], it[Devices.memberId], it[Devices.name], it[Devices.lastSeen], it[Devices.id] == caller.deviceId, it[Devices.gamesOnly]) }
    }

    fun revokeDevice(caller: Caller, deviceId: String) {
        db.tx {
            val d = Devices.selectAll().where { Devices.id eq deviceId }.singleOrNull() ?: throw notFound()
            val owner = Members.selectAll().where { Members.id eq d[Devices.memberId] }.single()
            if (owner[Members.familyId] != caller.familyId) throw notFound()
            if (d[Devices.memberId] != caller.memberId && !caller.isParent) throw forbidden()
            Devices.update({ Devices.id eq deviceId }) { it[revoked] = true; it[refreshHash] = null }
        }
    }

    fun touch(deviceId: String) { db.tx { Devices.update({ Devices.id eq deviceId }) { it[lastSeen] = clock.now() } } }

    /** 0.20.0: Nur Infoscreens melden ihre Adresse – Handys der Familie nicht. */
    fun reportStatus(caller: Caller, report: DeviceStatusReport) {
        if (caller.role != Role.DEVICE) throw forbidden("Nur Infoscreens melden ihren Status.")
        val ip = report.ip?.takeIf { PairLink.isLocal(it) }
        db.tx { Devices.update({ Devices.id eq caller.deviceId }) { it[localIp] = ip; it[appVersion] = report.version?.take(20) } }
    }

    /**
     * 0.20.0: Status aller Infoscreens. Die App hält eine dauerhafte Verbindung ([online]); der Infoscreen im Browser
     * fragt nur regelmäßig nach und gilt als verbunden, solange die letzte Anfrage höchstens drei Minuten her ist.
     */
    fun infoscreenStatus(caller: Caller, online: Set<String>): List<InfoscreenStatus> {
        requireParent(caller)
        val now = clock.now()
        return db.tx {
            val screens = Members.selectAll().where {
                (Members.familyId eq caller.familyId) and (Members.role eq Role.DEVICE.name) and (Members.status eq MemberStatus.ACTIVE.name)
            }.map { it[Members.id] }
            val devices = Devices.selectAll().where { (Devices.memberId inList screens) and (Devices.revoked eq false) }.groupBy { it[Devices.memberId] }
            screens.map { id ->
                fun up(d: ResultRow) = d[Devices.id] in online || (d[Devices.appVersion] == null && now - d[Devices.lastSeen] < 180_000)
                val d = devices[id]?.maxWithOrNull(compareBy({ up(it) }, { it[Devices.lastSeen] }))
                    ?: return@map InfoscreenStatus(id, false, 0)
                InfoscreenStatus(id, up(d), d[Devices.lastSeen], d[Devices.localIp], d[Devices.appVersion], d[Devices.name])
            }
        }
    }

    fun setPushEndpoint(caller: Caller, endpoint: String?) {
        if (endpoint != null && !endpoint.startsWith("https://") && !endpoint.startsWith("http://")) {
            throw badRequest("bad_endpoint", "Ungültige Push-Adresse.")
        }
        db.tx { Devices.update({ Devices.id eq caller.deviceId }) { it[pushEndpoint] = endpoint } }
    }

    /** Push-Adressen (Gerät → Adresse) aller aktiven Geräte der Familie, ohne das auslösende Gerät. */
    fun familyTimezone(familyId: String): String = db.tx {
        Families.selectAll().where { Families.id eq familyId }.single()[Families.timezone]
    }

    /** Wird nach einer neuen Beitrittsanfrage aufgerufen (Benachrichtigung an die Eltern). */
    var onJoinRequest: (familyId: String, memberId: String, name: String) -> Unit = { _, _, _ -> }

    /** Aktive Mitglieder der Familie mit Rolle. */
    fun activeMembers(familyId: String): List<Pair<String, Role>> = db.tx {
        Members.selectAll().where { (Members.familyId eq familyId) and (Members.status eq MemberStatus.ACTIVE.name) }
            .map { it[Members.id] to Role.valueOf(it[Members.role]) }
    }

    /** Push-Adressen der Geräte bestimmter Mitglieder (Gerät → Adresse). */
    fun pushEndpointsOf(memberIds: Collection<String>): Map<String, String> = if (memberIds.isEmpty()) emptyMap() else db.tx {
        Devices.selectAll().where { (Devices.memberId inList memberIds) and (Devices.revoked eq false) and Devices.pushEndpoint.isNotNull() }
            .associate { it[Devices.id] to it[Devices.pushEndpoint]!! }
    }

    fun pushEndpoints(familyId: String, exceptDevice: String?): Map<String, String> = db.tx {
        val members = Members.selectAll().where { (Members.familyId eq familyId) and (Members.status eq MemberStatus.ACTIVE.name) }.map { it[Members.id] }
        Devices.selectAll().where { (Devices.memberId inList members) and (Devices.revoked eq false) and Devices.pushEndpoint.isNotNull() }
            .filter { it[Devices.id] != exceptDevice }
            .associate { it[Devices.id] to it[Devices.pushEndpoint]!! }
    }

    // ---------------- Hilfsfunktionen ----------------

    fun requireParent(caller: Caller) {
        if (!caller.isParent) throw forbidden("Nur Eltern dürfen das.")
    }

    private fun invalidInvite() = ApiException(HttpStatusCode.NotFound, "invite_invalid", "Diese Einladungs-ID ist ungültig oder wurde schon benutzt.")

    private fun validateName(name: String) {
        if (name.isBlank() || name.trim().length > 40) throw badRequest("bad_name", "Bitte einen Namen mit höchstens 40 Zeichen eingeben.")
    }

    private fun validatePassword(pw: String) {
        if (pw.length < 10) throw badRequest("weak_password", "Das Passwort muss mindestens 10 Zeichen lang sein.")
    }

    private fun defaultPermissions(role: Role) = when (role) {
        Role.PARENT -> Permissions.parent()
        Role.CHILD -> Permissions.template(PermissionTemplate.CHILD_UNDER_10)
        Role.GUEST -> Permissions.guest()
        Role.DEVICE -> Permissions.device()
    }

    private fun insertMember(familyId: String, memberName: String, role: Role, memberColor: String, memberStatus: MemberStatus, now: Long): String {
        val memberId = uuid()
        Members.insert {
            it[id] = memberId
            it[Members.familyId] = familyId
            it[name] = memberName.trim()
            it[Members.role] = role.name
            it[color] = if (memberColor.matches(Regex("#[0-9A-Fa-f]{6}"))) memberColor else "#2E7D6B"
            it[status] = memberStatus.name
            // Kinder-Modus ist Standard bei der Vorlage „Kind unter 10“ (Abschnitt 3.2); Eltern schalten ihn bei Bedarf aus.
            it[kidMode] = role == Role.CHILD
            it[createdAt] = now
        }
        setPermissionsTx(memberId, defaultPermissions(role))
        return memberId
    }

    /** Innerhalb einer laufenden Transaktion: Rechte setzen (Haushaltsbuch bleibt für Nicht-Eltern immer zu). */
    internal fun setPermissionsTx(memberId: String, levels: Map<Module, PermissionLevel>) {
        PermissionsTable.deleteWhere { PermissionsTable.memberId eq memberId }
        levels.forEach { (mod, lvl) ->
            PermissionsTable.insert {
                it[PermissionsTable.memberId] = memberId
                it[module] = mod.name
                it[level] = lvl.name
            }
        }
    }

    private fun newDeviceWithTokens(memberId: String, familyId: String, role: Role, deviceName: String, now: Long, games: Boolean = false): TokenResponse {
        val deviceId = uuid()
        Devices.insert {
            it[id] = deviceId
            it[Devices.memberId] = memberId
            it[name] = deviceName.take(100).ifBlank { "Android" }
            it[gamesOnly] = games
            it[lastSeen] = now
            it[revoked] = false
            it[createdAt] = now
        }
        return issueTokens(deviceId, memberId, familyId, role, now)
    }

    private fun issueTokens(deviceId: String, memberId: String, familyId: String, role: Role, now: Long, prevHash: String? = null): TokenResponse {
        val refresh = Crypto.randomToken()
        Devices.update({ Devices.id eq deviceId }) {
            it[refreshHash] = Crypto.sha256(refresh)
            it[prevRefreshHash] = prevHash
            it[refreshExpires] = now + config.refreshTokenDays * 86_400_000L
            it[lastSeen] = now
        }
        val games = Devices.selectAll().where { Devices.id eq deviceId }.single()[Devices.gamesOnly]
        val (access, expires) = tokens.accessToken(Caller(memberId, familyId, deviceId, role, games))
        return TokenResponse(access, refresh, expires, memberId, familyId, deviceId, games)
    }

    private fun familyDto(familyId: String): FamilyDto {
        val f = Families.selectAll().where { Families.id eq familyId }.single()
        return FamilyDto(
            f[Families.id], f[Families.name], f[Families.timezone], f[Families.bundesland], f[Families.requireApproval],
            f[Families.placeName], f[Families.latitude], f[Families.longitude],
        )
    }

    private fun ResultRow.toMemberDto() = MemberDto(
        id = this[Members.id],
        name = this[Members.name],
        role = Role.valueOf(this[Members.role]),
        color = this[Members.color],
        avatarMediaId = this[Members.avatarMediaId],
        birthday = this[Members.birthday],
        status = MemberStatus.valueOf(this[Members.status]),
        kidMode = this[Members.kidMode],
        phone = this[Members.phone],
    )
}
