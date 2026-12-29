package de.reuschlerit.familyplaner.data

import android.content.Context
import android.os.Build
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.reuschlerit.familyplaner.data.db.AppDatabase
import de.reuschlerit.familyplaner.data.db.MemberEntity
import de.reuschlerit.familyplaner.data.db.RecordEntity
import de.reuschlerit.familyplaner.shared.*
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "familyplaner.db").addMigrations(de.reuschlerit.familyplaner.data.db.MIGRATION_1_2).build()

    @Provides
    @Singleton
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

fun deviceName(): String = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(60)

/** Ein Datensatz mit ausgelesenen Daten. */
data class Item<T>(val id: String, val ownerId: String, val data: T, val updatedAt: Long, val pending: Boolean)

/** Anmeldung, Kopplung, Familie, Mitglieder und Rechte. */
@Singleton
class AccountRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    private val api: ApiClient,
    private val store: SessionStore,
    private val db: AppDatabase,
) {
    val session = store.session
    val pendingJoin = store.pendingJoin

    /** Meldet, dass sich die eigenen Rechte geändert haben (danach vollständig neu abgleichen). */
    val permissionsChanged = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val _me = MutableStateFlow<MeResponse?>(null)
    val me: StateFlow<MeResponse?> = _me.asStateFlow()

    private val allMembers: Flow<List<MemberDto>> = db.members().observeAll().map { list ->
        list.mapNotNull { e ->
            val role = runCatching { Role.valueOf(e.role) }.getOrNull() ?: return@mapNotNull null
            MemberDto(e.id, e.name, role, e.color, e.avatarMediaId, e.birthday, MemberStatus.ACTIVE, e.kidMode, e.phone)
        }
    }

    /** Familienmitglieder (ohne Infoscreens). */
    val members: Flow<List<MemberDto>> = allMembers.map { l -> l.filter { it.role != Role.DEVICE } }

    /** Infoscreen-Geräte der Familie (verwalten nur Eltern). */
    val infoscreens: Flow<List<MemberDto>> = allMembers.map { l -> l.filter { it.role == Role.DEVICE } }

    suspend fun checkServer(url: String): HealthResponse = api.health(ServerUrl.normalize(url))

    suspend fun setupFamily(url: String, code: String, family: String, name: String, email: String, password: String, color: String) {
        val server = ServerUrl.normalize(url)
        val tokens = api.setup(server, SetupRequest(code, family, name, email, password, deviceName(), color))
        startSession(server, tokens)
    }

    suspend fun login(url: String, email: String, password: String) {
        val server = ServerUrl.normalize(url)
        startSession(server, api.login(server, LoginRequest(email, password, deviceName())))
    }

    /** Beitritt mit Einladungs-ID. Liefert true, wenn sofort freigeschaltet, false wenn auf Bestätigung gewartet wird. */
    suspend fun join(url: String, code: String, name: String, color: String): Boolean {
        val server = ServerUrl.normalize(url)
        val res = api.join(server, JoinRequest(InviteCodes.normalize(code), name, color, deviceName()))
        return when (res.status) {
            JoinStatus.APPROVED -> { startSession(server, res.tokens!!); true }
            JoinStatus.PENDING -> { store.savePending(PendingJoin(server, res.pollToken!!, name)); false }
            JoinStatus.REJECTED -> throw ApiError("rejected", "Der Beitritt wurde abgelehnt.")
        }
    }

    /** Fragt, ob ein Elternteil den Beitritt bestätigt hat. */
    suspend fun pollPending(): JoinStatus {
        val p = store.pendingJoin.value ?: return JoinStatus.REJECTED
        val res = api.pollJoin(p.serverUrl, p.pollToken)
        when (res.status) {
            JoinStatus.APPROVED -> startSession(p.serverUrl, res.tokens!!)
            JoinStatus.REJECTED -> store.clearPending()
            JoinStatus.PENDING -> Unit
        }
        return res.status
    }

    fun cancelPending() = store.clearPending()

    private suspend fun startSession(server: String, tokens: TokenResponse) {
        db.records().clear()
        db.members().clear()
        store.lastSeq = 0
        // 0.19.10: altes Profil vergessen, sonst gälte ein früherer Infoscreen beim neuen Beitritt kurz wieder als Infoscreen
        _me.value = null
        store.save(server, tokens)
        refresh()
    }

    /** Lädt eigenes Profil, Rechte und Mitglieder neu. */
    suspend fun refresh() {
        val me = api.me()
        _me.value = me
        // Rechte geändert (z. B. neuer Bereich freigegeben, Infoscreen-Kacheln geändert): Der Abgleichszeiger steht
        // schon hinter älteren Einträgen, die vorher ausgefiltert wurden. Darum einmal alles neu laden.
        val key = me.member.id + ":" + me.member.role + ":" + me.permissions.entries.sortedBy { it.key.name }.joinToString(",") { "${it.key}=${it.value}" }
        val oldKey = store.permissionsKey
        store.permissionsKey = key
        if (oldKey != key && store.lastSeq > 0) {
            db.records().clearSynced()
            store.lastSeq = 0
            permissionsChanged.tryEmit(Unit)
        }
        val list = api.members()
        db.members().replaceAll(list.mapIndexed { i, m -> MemberEntity(m.id, m.name, m.role.name, m.color, m.avatarMediaId, m.birthday, m.kidMode, i, m.phone) })
    }

    suspend fun logout() {
        val s = store.session.value
        if (s != null) runCatching { api.revokeDevice(s.deviceId) }
        store.clear()
        db.records().clear()
        db.members().clear()
        // 0.16.4: dauerhaft gespeicherte Chat-Medien und Benachrichtigungen gehören zur Anmeldung
        runCatching { appContext.filesDir.resolve("chat").deleteRecursively(); appContext.filesDir.resolve("notifications.json").delete() }
        _me.value = null
    }

    fun permission(module: de.reuschlerit.familyplaner.shared.Module): PermissionLevel =
        _me.value?.permissions?.get(module) ?: PermissionLevel.NONE

}

/**
 * Offline-first-Abgleich: Änderungen werden sofort lokal gespeichert (dirty) und im Hintergrund übertragen.
 * Der WebSocket meldet neue Änderungen anderer Geräte; dann wird per /sync/pull nachgeladen.
 */
/** Änderungen je Push-Anfrage (Server-Grenze: 500). */
internal const val PUSH_CHUNK = 400

/** Deep-Link der Server-Meldung „Neue Familyplaner-Version“ (Art kommt als TEST, siehe Server). */
private const val UPDATE_LINK = "familyplaner://open/update/"

@Singleton
class SyncRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val store: SessionStore,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    private val account: AccountRepository,
    private val calls: de.reuschlerit.familyplaner.call.CallManager,
    /** Für die Push-Meldung „Neue Version“ (0.14.0). */
    private val updater: dagger.Lazy<de.reuschlerit.familyplaner.update.AppUpdater>,
) {
    /** App im Vordergrund? Dann keine Benachrichtigungen für neue Chat-Nachrichten. */
    @Volatile var foreground = false
    /** Gerade geöffneter Chat (keine Benachrichtigung für diesen). */
    @Volatile var openChatId: String? = null

    /** 0.19.7: Spiele-Tablet – keine Benachrichtigungen, kein Standort. */
    val gamesOnly: Boolean get() = store.session.value?.gamesOnly == true

    val familyId: String? get() = store.session.value?.familyId

    private val mutex = Mutex()
    private val _status = MutableStateFlow<String?>(null)
    /** null = alles abgeglichen, sonst Hinweis (z. B. offline). */
    val status: StateFlow<String?> = _status.asStateFlow()

    private var liveJob: Job? = null

    fun <T> observe(type: String, serializer: KSerializer<T>): Flow<List<Item<T>>> =
        db.records().observe(type).map { list ->
            list.mapNotNull { e ->
                val data = e.data?.let { runCatching { FamilyJson.decodeFromString(serializer, it) }.getOrNull() } ?: return@mapNotNull null
                Item(e.id, e.ownerId, data, e.updatedAt, e.dirty)
            }
        }

    fun <T> observeOne(id: String, serializer: KSerializer<T>): Flow<Item<T>?> =
        db.records().observeOne(id).map { e ->
            if (e == null || e.deleted || e.data == null) null
            else runCatching { Item(e.id, e.ownerId, FamilyJson.decodeFromString(serializer, e.data), e.updatedAt, e.dirty) }.getOrNull()
        }

    /** Alle lokalen Datensätze als JSON für die Suche (neueste zuerst). */
    suspend fun searchable(): List<Triple<String, String, kotlinx.serialization.json.JsonObject>> =
        db.records().allActive().sortedByDescending { it.updatedAt }.mapNotNull { e ->
            if (e.type in ContentSearch.SKIP) return@mapNotNull null
            val obj = e.data?.let { runCatching { FamilyJson.parseToJsonElement(it) as? kotlinx.serialization.json.JsonObject }.getOrNull() } ?: return@mapNotNull null
            Triple(e.type, e.id, obj)
        }

    /** Aktueller lokaler Stand aller Datensätze eines Typs. */
    suspend fun <T> items(type: String, serializer: KSerializer<T>): List<Item<T>> =
        db.records().byType(type).mapNotNull { e ->
            e.data?.let { runCatching { Item(e.id, e.ownerId, FamilyJson.decodeFromString(serializer, it), e.updatedAt, e.dirty) }.getOrNull() }
        }

    suspend fun <T> save(type: String, serializer: KSerializer<T>, data: T, id: String = UUID.randomUUID().toString()): String {
        val s = store.session.value ?: return id
        val existing = db.records().get(id)
        db.records().upsert(
            RecordEntity(
                id = id,
                type = type,
                ownerId = existing?.ownerId ?: s.memberId,
                data = FamilyJson.encodeToString(serializer, data),
                deleted = false,
                seq = existing?.seq ?: 0,
                updatedAt = System.currentTimeMillis(),
                updatedBy = s.memberId,
                dirty = true,
            ),
        )
        syncSoon()
        return id
    }

    /** Viele Datensätze auf einmal (z. B. Import) – nur ein Abgleich am Ende. */
    /** Datensatz als fertiges JSON speichern (Wiederherstellen einer Sicherung). */
    suspend fun saveRaw(type: String, json: String, id: String, overwrite: Boolean): Boolean {
        val s = store.session.value ?: return false
        val existing = db.records().get(id)
        if (existing != null && !existing.deleted && !overwrite) return false
        if (existing?.data == json) return false
        db.records().upsert(
            RecordEntity(id, type, existing?.ownerId ?: s.memberId, json, false, existing?.seq ?: 0, System.currentTimeMillis(), s.memberId, true),
        )
        return true
    }

    /** Alle vorhandenen Datensätze dieses Geräts (für die Sicherung). */
    suspend fun allRecords(): List<RecordEntity> = db.records().allActive()

    suspend fun <T> saveMany(type: String, serializer: KSerializer<T>, items: List<Pair<String, T>>, deleteIds: List<String> = emptyList()) {
        val s = store.session.value ?: return
        val now = System.currentTimeMillis()
        deleteIds.forEach { id -> db.records().get(id)?.let { e -> db.records().upsert(e.copy(deleted = true, dirty = true, updatedAt = now)) } }
        items.forEach { (id, data) ->
            val existing = db.records().get(id)
            db.records().upsert(RecordEntity(id, type, existing?.ownerId ?: s.memberId, FamilyJson.encodeToString(serializer, data), false,
                existing?.seq ?: 0, now, s.memberId, true))
        }
        syncSoon()
    }

    suspend fun delete(id: String) {
        val e = db.records().get(id) ?: return
        db.records().upsert(e.copy(deleted = true, dirty = true, updatedAt = System.currentTimeMillis()))
        syncSoon()
    }

    fun syncSoon() {
        de.reuschlerit.familyplaner.widgets.FamilyWidgets.refreshSoon(context, scope)
        scope.launch { runCatching { sync() } }
    }

    /** Erst eigene Änderungen senden, dann neue holen. */
    suspend fun sync() = mutex.withLock {
        if (store.session.value == null) return@withLock
        try {
            pushDirty()
            pullAll()
            de.reuschlerit.familyplaner.widgets.FamilyWidgets.refreshSoon(context, scope)
            _status.value = null
            fetchNotifications()
        } catch (e: ApiError) {
            _status.value = if (e.code == "offline") "Offline – Änderungen werden später übertragen" else e.message
        }
    }

    private suspend fun pushDirty() {
        var needFullPull = false
        // In Paketen senden, bis nichts mehr offen ist: Der Server nimmt höchstens 500 Änderungen je Anfrage an
        // (z. B. nach einem großen Kalenderimport). Höchstens 50 Runden je Abgleich.
        val sent = mutableSetOf<String>()
        for (round in 0 until 50) {
        val dirty = db.records().dirty().filter { it.id !in sent }.take(PUSH_CHUNK)
        if (dirty.isEmpty()) break
        sent += dirty.map { it.id }
        val changes = dirty.map { e ->
            PushChange(e.id, e.type, e.data?.takeIf { !e.deleted }?.let { FamilyJson.parseToJsonElement(it) }, e.deleted)
        }
        val res = api.push(PushRequest(changes))
        res.results.forEach { r ->
            val local = dirty.first { it.id == r.id }
            if (r.accepted) {
                if (local.deleted) db.records().delete(r.id) else db.records().markSynced(r.id, r.seq ?: local.seq)
            } else {
                // Vom Server abgelehnt (z. B. fehlende Rechte): lokale Änderung verwerfen, Serverstand neu laden.
                if (local.seq == 0L) db.records().delete(r.id) else { db.records().markSynced(r.id, local.seq); needFullPull = true }
                // 0.19.7: Spielzüge nicht stillschweigend zurücksetzen – sagen, warum
                if (local.type == RecordTypes.GAME) de.reuschlerit.familyplaner.ui.components.Feedback.show("Der Server hat den Spielzug nicht angenommen (${r.error ?: "abgelehnt"}). Es gilt wieder der letzte Stand.")
            }
        }
        }
        if (needFullPull) store.lastSeq = 0
    }

    private suspend fun pullAll() {
        var since = store.lastSeq
        val firstSync = since == 0L
        var changedEvents = false
        var changedRoutines = false
        var changedCycle = false
        do {
            val page = api.pull(since)
            page.records.forEach { r ->
                val isNew = apply(r)
                if (r.type == RecordTypes.EVENT) changedEvents = true
                if (r.type == RecordTypes.ROUTINE) changedRoutines = true
                if (r.type in RecordTypes.CYCLE) changedCycle = true
            }
            since = page.latestSeq
            store.lastSeq = since
        } while (page.hasMore)
        if (changedEvents || firstSync) rescheduleReminders()
        if (changedRoutines || firstSync) rescheduleRoutines()
        if (changedCycle || firstSync) rescheduleCycle()
    }

    /** Übernimmt einen Datensatz. Liefert true, wenn er auf diesem Gerät neu ist. */
    private suspend fun apply(r: RecordDto): Boolean {
        val local = db.records().get(r.id)
        if (local != null && local.dirty) return false // eigene, noch nicht gesendete Änderung hat Vorrang
        if (r.deleted || r.data == null) {
            db.records().delete(r.id)
            return false
        }
        db.records().upsert(RecordEntity(r.id, r.type, r.ownerId, r.data.toString(), false, r.seq, r.updatedAt, r.updatedBy, false))
        return local == null
    }

    // ---------------- Benachrichtigungen vom Server (Abschnitt 11) ----------------

    private val _unread = MutableStateFlow(0)
    /** Ungelesene Einträge der Benachrichtigungszentrale (Glocke). */
    val unreadNotifications: StateFlow<Int> = _unread.asStateFlow()
    private val notifPrefs = context.getSharedPreferences("notifications_shown", Context.MODE_PRIVATE)
    private val notifMutex = Mutex()
    @Volatile private var showPreview = true

    /**
     * Holt neue Benachrichtigungen und zeigt sie an. Beim allerersten Abruf werden ältere nicht nachträglich angezeigt.
     * Im Vordergrund erscheinen nur dringende Meldungen und Chats, die gerade nicht offen sind.
     */
    suspend fun fetchNotifications() = notifMutex.withLock {
        if (store.session.value == null || gamesOnly) return@withLock
        val list = runCatching { api.notifications() }.getOrNull() ?: return@withLock
        _unread.value = list.unread
        val lastShown = notifPrefs.getLong("last_created", -1L)
        val newest = list.items.maxOfOrNull { it.createdAt } ?: 0L
        if (lastShown < 0) {
            notifPrefs.edit().putLong("last_created", newest).apply()
            return@withLock
        }
        val fresh = list.items.filter { !it.read && it.createdAt > lastShown }.sortedBy { it.createdAt }
        if (fresh.isEmpty()) return@withLock
        val members = db.members().all().associateBy { it.id }
        fresh.forEach { n ->
            // 0.16.2: Fernbefehl der Eltern an diesen Infoscreen – still ausführen (nur frische)
            DeviceCommands.parse(n.deepLink)?.let { cmd ->
                runCatching { api.markNotificationsRead(MarkReadRequest(ids = listOf(n.id))) }
                if (System.currentTimeMillis() - n.createdAt < 10 * 60_000L)
                    de.reuschlerit.familyplaner.kiosk.RemoteControl.run(context, cmd, updater.get())
                return@forEach
            }
            // „Handy suchen“: sofort laut klingeln (nur wenn die Anfrage frisch ist)
            if (n.kind == NotificationKind.FIND_PHONE && System.currentTimeMillis() - n.createdAt < 10 * 60_000L) {
                de.reuschlerit.familyplaner.sos.SosAlarm.start(context, find = true)
                runCatching { api.markNotificationsRead(MarkReadRequest(ids = listOf(n.id))) }
                return@forEach
            }
            // Eingehender App-Anruf: klingeln (nur solange er frisch ist)
            if (n.kind == NotificationKind.CALL) {
                val callId = n.deepLink.substringAfter("/call/", "")
                if (callId.isNotEmpty() && System.currentTimeMillis() - n.createdAt < Calls.RING_TIMEOUT_MS) {
                    val actor = n.actorId?.let { members[it] }
                    val avatar = actor?.avatarMediaId?.let { loadAvatar(it) }
                    // Neues Mitglied noch nicht im Gerät? Dann den Namen aus dem Titel („📞 Oma ruft an“) nehmen.
                    val name = actor?.name ?: n.title.removePrefix("📞").removeSuffix("ruft an").trim().ifEmpty { null }
                    calls.incoming(callId, n.actorId, name, avatar)
                    if (foreground) runCatching { context.startActivity(de.reuschlerit.familyplaner.call.CallActivity.showIntent(context, callId)) }
                }
                runCatching { api.markNotificationsRead(MarkReadRequest(ids = listOf(n.id))) }
                return@forEach
            }
            // Neue App-Version: selbst beim Server nachsehen. Nur wenn die eigene Version älter ist, erscheint
            // die Meldung „Neue Familyplaner-Version …“ (einmal je Version) – sonst bleibt es still.
            if (n.kind == NotificationKind.APP_UPDATE || n.deepLink.startsWith(UPDATE_LINK)) {
                runCatching { updater.get().check() }
                runCatching { api.markNotificationsRead(MarkReadRequest(ids = listOf(n.id))) }
                return@forEach
            }
            val chatId = n.deepLink.substringAfter("/chat/", "").takeIf { it.isNotEmpty() }
            val urgent = n.kind == NotificationKind.SOS || n.kind == NotificationKind.ZONE || n.kind == NotificationKind.NOT_ARRIVED
            val visible = !foreground || urgent || (chatId != null && chatId != openChatId)
            if (chatId != null && chatId == openChatId && foreground) {
                runCatching { api.markNotificationsRead(MarkReadRequest(ids = listOf(n.id))) }
                return@forEach
            }
            if (!visible) return@forEach
            val actor = n.actorId?.let { members[it] }
            val avatar = actor?.avatarMediaId?.let { loadAvatar(it) }
            de.reuschlerit.familyplaner.Notifications.showServer(context, n, actor?.name, avatar, showPreview)
        }
        notifPrefs.edit().putLong("last_created", newest).apply()
    }

    private suspend fun loadAvatar(mediaId: String): android.graphics.Bitmap? = runCatching {
        val url = api.mediaUrl(mediaId, thumb = true) ?: return null
        val req = coil.request.ImageRequest.Builder(context).data(url).allowHardware(false)
            .transformations(coil.transform.CircleCropTransformation()).size(192).build()
        (coil.Coil.imageLoader(context).execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
    }.getOrNull()

    suspend fun refreshNotificationPrefs() {
        val me = store.session.value?.memberId ?: return
        runCatching { api.notificationPrefs(me) }.onSuccess { showPreview = it.showPreview }
    }

    /** Eintrag geöffnet → gelesen (auch auf den anderen Geräten). */
    suspend fun markNotificationRead(deepLink: String) {
        runCatching { api.markNotificationsRead(MarkReadRequest(deepLink = deepLink)) }
        runCatching { _unread.value = api.notifications().unread }
    }

    fun setUnread(n: Int) { _unread.value = n }

    /** Routinen, an die dieses Mitglied erinnert werden soll, auf dem Gerät planen. */
    suspend fun rescheduleRoutines() {
        val me = store.session.value?.memberId ?: return
        val mine = db.records().byType(RecordTypes.ROUTINE).mapNotNull { e ->
            e.data?.let { runCatching { e.id to FamilyJson.decodeFromString(RoutineData.serializer(), it) }.getOrNull() }
        }.filter { me in it.second.memberIds }
        de.reuschlerit.familyplaner.automation.RoutineScheduler.reschedule(context, mine)
    }

    /** Erinnerungen des eigenen Periodenkalenders neu planen. */
    suspend fun rescheduleCycle() {
        val me = store.session.value?.memberId ?: return
        val periods = items(RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer()).filter { it.ownerId == me }.map { it.data }
        val settings = items(RecordTypes.CYCLE_SETTINGS, CycleSettingsData.serializer()).firstOrNull { it.ownerId == me }?.data
        de.reuschlerit.familyplaner.cycle.CycleReminders.reschedule(context, periods, settings)
    }

    private suspend fun rescheduleReminders() {
        val events = db.records().byType(RecordTypes.EVENT).mapNotNull { e ->
            e.data?.let { runCatching { e.id to FamilyJson.decodeFromString(EventData.serializer(), it) }.getOrNull() }
        }
        de.reuschlerit.familyplaner.ReminderScheduler.reschedule(context, events)
    }

    /** Lesestand im Chat setzen (für die Häkchen der anderen). */
    suspend fun markChatRead(chatId: String, until: Long) {
        val me = store.session.value?.memberId ?: return
        val id = ChatReadData.idFor(chatId, me)
        val current = db.records().get(id)?.data?.let { runCatching { FamilyJson.decodeFromString(ChatReadData.serializer(), it) }.getOrNull() }
        if (current != null && current.readUntil >= until) return
        save(RecordTypes.CHAT_READ, ChatReadData.serializer(), ChatReadData(chatId, me, until), id)
    }

    /** Dauerverbindung im Hintergrund gewünscht (LiveService läuft)? */
    @Volatile private var keepAlive = false

    /** Vom LiveService: Verbindung auch ohne sichtbare App halten. */
    fun setKeepAlive(on: Boolean) {
        keepAlive = on
        if (on) ensureLive() else if (!foreground) { liveJob?.cancel(); liveJob = null }
    }

    /** Echtzeit-Verbindung, solange die App im Vordergrund ist (oder der LiveService läuft). */
    fun startLive() {
        foreground = true
        ensureLive()
    }

    /** 0.21.0: Zahlen-Rommé – was die Person am Zug gerade auslegt (zuletzt empfangen). */
    private val _rummyLive = MutableStateFlow<RummyLive?>(null)
    val rummyLive: StateFlow<RummyLive?> = _rummyLive.asStateFlow()
    private val rummyOut = kotlinx.coroutines.channels.Channel<RummyLive>(kotlinx.coroutines.channels.Channel.CONFLATED)
    /** Nacheinander senden, damit sich Zwischenstände nicht überholen. Fehler (offline, älterer Server) sind unwichtig. */
    private val rummySender by lazy { scope.launch { for (l in rummyOut) runCatching { api.sendRummyLive(l) } } }
    fun sendRummyLive(live: RummyLive) { rummySender; rummyOut.trySend(live) }
    suspend fun fetchRummyLive(gameId: String) { runCatching { api.rummyLive(gameId) }.getOrNull()?.let { _rummyLive.value = it } }

    /** 0.25.0: Malen & Raten – das entstehende Bild (zuletzt empfangen). Gesendet wird höchstens etwa dreimal je Sekunde. */
    private val _drawLive = MutableStateFlow<DrawLive?>(null)
    val drawLive: StateFlow<DrawLive?> = _drawLive.asStateFlow()
    private val drawOut = kotlinx.coroutines.channels.Channel<DrawLive>(kotlinx.coroutines.channels.Channel.CONFLATED)
    private val drawSender by lazy { scope.launch { for (l in drawOut) { runCatching { api.sendSketch(l) }; delay(300) } } }
    fun sendDrawLive(live: DrawLive) { drawSender; drawOut.trySend(live) }
    suspend fun fetchDrawLive(gameId: String): DrawLive? = runCatching { api.sketch(gameId) }.getOrNull()?.also { _drawLive.value = it }

    /** Aktion beim Malen & Raten: Der Server rechnet, danach den neuen Stand holen. */
    suspend fun drawAct(gameId: String, action: DrawAction) { api.drawAct(gameId, action); sync() }
    suspend fun partyAct(gameId: String, action: PartyAction) { api.partyAct(gameId, action); sync() }

    private fun ensureLive() {
        if (liveJob?.isActive == true) return
        liveJob = scope.launch {
            var backoff = 2_000L
            while (isActive) {
                val s = store.session.value ?: break
                runCatching {
                    sync()
                    val token = api.freshAccessToken()
                    val wsUrl = s.serverUrl.replaceFirst("http", "ws") + ApiInfo.BASE_PATH + "/ws?token=" + token
                    api.http.webSocket(wsUrl) {
                        backoff = 2_000L
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val ev = runCatching { FamilyJson.decodeFromString(WsEvent.serializer(), frame.readText()) }.getOrNull()
                                if (ev?.type == "changed") {
                                    sync()
                                    runCatching { account.refresh() } // z. B. neue Profilbilder
                                } else if (ev?.type == "notify") {
                                    fetchNotifications()
                                } else if (ev?.type == "rummy") _rummyLive.value = ev.rummy
                                else if (ev?.type == "draw") _drawLive.value = ev.draw
                            }
                        }
                    }
                }
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }

    /**
     * 0.19.7: Neu angemeldet, während die App offen ist: Verbindung mit der neuen Anmeldung aufbauen. Vorher lief sie
     * erst nach dem nächsten Öffnen der App (Infoscreen und Spiele-Tablet reagierten nach dem Einrichten nicht).
     */
    fun restartLive() {
        liveJob?.cancel(); liveJob = null
        if (foreground || keepAlive) ensureLive()
    }

    fun stopLive() {
        foreground = false
        if (keepAlive) return
        liveJob?.cancel()
        liveJob = null
    }
}

/** Hilfen zum Umwandeln. */
fun <T> KSerializer<T>.toJson(value: T): JsonElement = FamilyJson.encodeToJsonElement(this, value)
