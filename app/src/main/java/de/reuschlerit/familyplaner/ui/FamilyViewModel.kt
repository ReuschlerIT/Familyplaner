package de.reuschlerit.familyplaner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.*
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Gemeinsamer Zustand der Hauptansicht: eigenes Profil, Rechte, Mitglieder und die Daten der Module.
 * Alle Änderungen gehen über das SyncRepository (offline-first).
 */
@HiltViewModel
class FamilyViewModel @Inject constructor(
    private val account: AccountRepository,
    private val sync: SyncRepository,
    val api: ApiClient,
    val calendarImporter: CalendarImporter,
    val updater: de.reuschlerit.familyplaner.update.AppUpdater,
    val backup: de.reuschlerit.familyplaner.data.BackupManager,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val infoscreens: StateFlow<List<MemberDto>> = account.infoscreens.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val syncStatus: StateFlow<String?> = sync.status

    val events = sync.observe(RecordTypes.EVENT, EventData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val tasks = sync.observe(RecordTypes.TASK, TaskData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val shopping = sync.observe(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val pins = sync.observe(RecordTypes.PIN_POST, PinPostData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val emergency = sync.observe(RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val statuses = sync.observe(RecordTypes.MEMBER_STATUS, MemberStatusData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Eigenen Status setzen (Schnelltipp), z. B. „ist auf dem Heimweg“ für [hours] Stunden. */
    fun setStatus(emoji: String, text: String, hours: Int?) = viewModelScope.launch {
        val me = myId ?: return@launch
        val now = System.currentTimeMillis()
        sync.save(RecordTypes.MEMBER_STATUS, MemberStatusData.serializer(),
            MemberStatusData(me, emoji, text, now, hours?.let { now + it * 3_600_000L }), MemberStatusData.idFor(me))
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Status gesetzt: $emoji $text")
    }

    /** „Heute“-Ansichten der Kinder, festgelegt von den Eltern. */
    val homeLayouts = sync.observe(RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveHomeLayout(l: HomeLayoutData) = viewModelScope.launch {
        sync.save(RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer(), l, HomeLayoutData.idFor(l.memberId))
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Gespeichert ✓")
    }

    fun resetHomeLayout(memberId: String) = viewModelScope.launch { sync.delete(HomeLayoutData.idFor(memberId)) }

    val alarmPin = sync.observe(RecordTypes.ALARM_PIN, AlarmPinData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** SOS-Alarm-PIN festlegen (nur Eltern); gespeichert wird nur ein Hash. */
    fun setAlarmPin(pin: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
        if (!AlarmPins.valid(pin)) return@launch
        sync.save(RecordTypes.ALARM_PIN, AlarmPinData.serializer(), AlarmPins.create(pin), AlarmPinData.ID)
    }

    fun clearStatus() = viewModelScope.launch { myId?.let { sync.delete(MemberStatusData.idFor(it)); de.reuschlerit.familyplaner.ui.components.Feedback.show("Status gelöscht") } }

    private val chatRecords = sync.observe(RecordTypes.CHAT, ChatData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val messages = sync.observe(RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val reads = sync.observe(RecordTypes.CHAT_READ, ChatReadData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _weather = MutableStateFlow<WeatherResponse?>(null)
    val weather: StateFlow<WeatherResponse?> = _weather.asStateFlow()
    private val _weatherError = MutableStateFlow<String?>(null)
    val weatherError: StateFlow<String?> = _weatherError.asStateFlow()

    private val _joinRequests = MutableStateFlow<List<JoinRequestDto>>(emptyList())
    val joinRequests: StateFlow<List<JoinRequestDto>> = _joinRequests.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { updater.check() }
        viewModelScope.launch {
            runCatching { account.refresh() }
            sync.sync()
            loadJoinRequests()
            loadWeather()
        }
    }

    fun loadWeather() = viewModelScope.launch {
        runCatching { api.weather() }
            .onSuccess { _weather.value = it; _weatherError.value = null }
            .onFailure { _weatherError.value = (it as? ApiError)?.takeIf { e -> e.code == "no_location" }?.message ?: if (_weather.value == null) it.message else null }
    }

    fun mediaUrl(id: String, thumb: Boolean) = api.mediaUrl(id, thumb)

    /** 0.19.7: Spiele-Tablet (nur Familienspiele). */
    val gamesOnly: Boolean get() = account.session.value?.gamesOnly == true
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT && !gamesOnly
    val myId: String? get() = me.value?.member?.id

    /** Inhalte für die App-Suche: nur Bereiche, die diese Person sehen darf. */
    suspend fun searchContent(query: String): List<ContentSearch.Hit> {
        val modules = RecordTypes.all.mapValues { it.value.module }
        val records = sync.searchable().filter { (type, _, _) -> modules[type]?.let { canSee(it) } ?: false }
        return ContentSearch.search(records, query)
    }

    fun level(module: Module): PermissionLevel = me.value?.permissions?.get(module) ?: PermissionLevel.NONE
    fun canWrite(module: Module) = level(module) == PermissionLevel.WRITE
    fun canSee(module: Module) = level(module) != PermissionLevel.NONE

    fun member(id: String?): MemberDto? = members.value.firstOrNull { it.id == id }

    // ---------- Kalender ----------
    fun saveEvent(id: String?, data: EventData) = viewModelScope.launch {
        if (id == null) sync.save(RecordTypes.EVENT, EventData.serializer(), data)
        else sync.save(RecordTypes.EVENT, EventData.serializer(), data, id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Termin gespeichert ✓")
    }

    fun observeEvent(id: String) = sync.observeOne(id, EventData.serializer())

    /** Darf ich diesen Termin ändern? Eltern immer; Kinder nur eigene und nur mit Schreibrecht. */
    fun canEditEvent(item: Item<EventData>?): Boolean = when {
        item == null -> canWrite(Module.CALENDAR)
        item.data.busyOnly -> false
        isParent -> true
        else -> canWrite(Module.CALENDAR) && item.ownerId == myId
    }

    // ---------- Aufgaben ----------
    fun saveTask(id: String?, data: TaskData) = viewModelScope.launch {
        if (id == null) sync.save(RecordTypes.TASK, TaskData.serializer(), data)
        else sync.save(RecordTypes.TASK, TaskData.serializer(), data, id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Aufgabe gespeichert ✓")
    }

    fun toggleTask(item: Item<TaskData>) = viewModelScope.launch {
        val done = item.data.doneAt == null
        sync.save(
            RecordTypes.TASK, TaskData.serializer(),
            item.data.copy(doneAt = if (done) System.currentTimeMillis() else null, doneBy = if (done) myId else null),
            item.id,
        )
        de.reuschlerit.familyplaner.ui.components.Feedback.show(if (done) "Erledigt ✓ „${item.data.title}“" else "Wieder offen: „${item.data.title}“")
    }

    fun canToggleTask(item: Item<TaskData>) = canWrite(Module.TASKS) || (canSee(Module.TASKS) && item.data.assigneeId == myId)

    // ---------- Einkaufsliste ----------
    /** Alle Listen, zuletzt geänderte zuerst (0.28.0). null = noch nicht geladen. */
    val shopLists: StateFlow<List<ShopList>?> = sync.observeShopLists().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val mainListId: String get() = ShoppingListData.defaultId(sync.familyId.orEmpty())

    /** Ohne [list] landet der Artikel auf der Hauptliste. */
    fun addShopping(name: String, store: String? = null, list: ShopList? = null) = viewModelScope.launch {
        if (name.isNotBlank()) {
            sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(),
                ShoppingItemData(name.trim(), category = ShoppingCategories.guess(name), store = store, listId = list?.id ?: mainListId))
            de.reuschlerit.familyplaner.ui.components.Feedback.show("„${name.trim()}“ steht auf der Liste" + (if (list != null) " „${list.name}“" else "") + " ✓")
        }
    }

    fun createShopList(name: String, onReady: (String) -> Unit) = viewModelScope.launch {
        onReady(sync.save(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData(name.trim().take(ShoppingListData.MAX_NAME))))
    }

    fun renameShopList(id: String, name: String) = viewModelScope.launch {
        sync.save(RecordTypes.SHOPPING_LIST, ShoppingListData.serializer(), ShoppingListData(name.trim().take(ShoppingListData.MAX_NAME)), id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Gespeichert ✓")
    }

    /** Alle Einträge entfernen; Liste und Vorschläge bleiben. */
    fun clearShopList(list: ShopList) = viewModelScope.launch {
        list.items.forEach { sync.delete(it.id) }
        de.reuschlerit.familyplaner.ui.components.Feedback.show("„${list.name}“ ist jetzt leer")
    }

    /** Liste samt Einträgen löschen (nicht die Hauptliste); der Server entfernt ihre Vorschläge. */
    fun deleteShopList(list: ShopList) = viewModelScope.launch {
        if (list.main) return@launch
        list.items.forEach { sync.delete(it.id) }
        sync.delete(list.id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("„${list.name}“ gelöscht")
    }

    fun moveShopping(item: Item<ShoppingItemData>, to: ShopList) = viewModelScope.launch {
        sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), item.data.copy(listId = to.id), item.id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("„${item.data.name}“ ist jetzt auf „${to.name}“")
    }

    /** Artikel für die Vorschläge aller Listen (siehe listId); gezählt wird auf dem Server. */
    val shopTerms: StateFlow<List<ShoppingTermData>> = sync.observe(RecordTypes.SHOPPING_SUGGESTION, ShoppingTermData.serializer())
        .map { l -> l.map { it.data } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun saveTerm(listId: String, name: String, change: (ShoppingTermData) -> ShoppingTermData) = viewModelScope.launch {
        val clean = ShoppingTerms.clean(name)
        val family = sync.familyId
        if (clean.isEmpty() || family == null) return@launch
        val old = shopTerms.value.firstOrNull { it.listId == listId && ShoppingTerms.key(it.name) == ShoppingTerms.key(clean) }
        sync.save(RecordTypes.SHOPPING_SUGGESTION, ShoppingTermData.serializer(), change(old ?: ShoppingTermData(clean, listId = listId)), ShoppingTermData.idFor(family, listId, clean))
    }

    /** Eigenen Artikel in die Vorschläge aufnehmen (auch einen vorher entfernten). */
    fun addShopTerm(listId: String, name: String) = saveTerm(listId, name) { it.copy(own = true, hidden = false) }

    /** Aus den Vorschlägen nehmen; kommt erst wieder, wenn ihn jemand hinzufügt. */
    fun removeShopTerm(listId: String, name: String) = saveTerm(listId, name) { it.copy(own = false, hidden = true) }

    /** Herz in der Einkaufsliste 2.0 (0.29.0): eigener Vorschlag; ohne Herz bleibt der Artikel, wenn er schon eingegeben wurde. */
    fun setShopFavorite(listId: String, name: String, on: Boolean) {
        if (on) { addShopTerm(listId, name); return }
        val key = ShoppingCatalog.key(name)
        shopTerms.value.filter { it.listId == listId && it.own && ShoppingCatalog.key(it.name) == key }.forEach { t -> saveTerm(listId, t.name) { it.copy(own = false) } }
    }

    /** Angebote der Wunschmärkte (0.29.0), vom eigenen Server gelesen. null = noch nicht geladen; error = Server nicht erreichbar oder älter als 0.29.0. */
    data class OfferState(val markets: Set<String>, val offers: List<OfferDto>, val failed: List<String>, val error: String?, val at: Long)

    val offers = MutableStateFlow<OfferState?>(null)

    fun loadOffers(markets: Set<String>) = viewModelScope.launch {
        val wanted = markets.filter { Markets.find(it)?.readable == true }.toSet()
        if (wanted.isEmpty()) { offers.value = null; return@launch }
        offers.value?.let { if (it.markets == wanted && it.error == null && System.currentTimeMillis() - it.at < 3_600_000) return@launch }
        val res = runCatching { api.shoppingOffers(wanted) }
        res.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        val kept = offers.value?.offers.orEmpty().filter { it.market in wanted }
        offers.value = res.fold({ OfferState(wanted, it.offers, it.failed, null, System.currentTimeMillis()) },
            { OfferState(wanted, kept, emptyList(), it.message ?: "Angebote nicht erreichbar", System.currentTimeMillis()) })
    }

    /** Einkaufsliste 2.0: Artikel mit Menge anlegen oder (mit [item]) Name und Menge ändern. */
    fun saveShopItem(list: ShopList, item: Item<ShoppingItemData>?, name: String, quantity: String?) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        val data = item?.data?.copy(name = name.trim(), quantity = quantity)
            ?: ShoppingItemData(name.trim(), category = ShoppingCatalog.category(name), quantity = quantity, listId = list.id)
        if (item == null) sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), data) else sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), data, item.id)
    }

    fun setShoppingCategory(item: Item<ShoppingItemData>, category: String?) = viewModelScope.launch {
        sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), item.data.copy(category = category), item.id)
    }

    fun setShoppingStore(item: Item<ShoppingItemData>, store: String?) = viewModelScope.launch {
        sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), item.data.copy(store = store), item.id)
    }

    /** Läden: Zonen mit „Laden“-Haken und schon benutzte Laden-Namen. */
    val stores: StateFlow<List<String>> = combine(
        sync.observe(RecordTypes.ZONE, ZoneData.serializer()), sync.observe(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer()),
    ) { z, s -> (Shops.names(z.map { it.data }) + s.mapNotNull { it.data.store?.trim()?.takeIf { n -> n.isNotEmpty() } }).distinctBy { it.lowercase() }.sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleShopping(item: Item<ShoppingItemData>) = viewModelScope.launch {
        sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), item.data.copy(checked = !item.data.checked), item.id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show(if (!item.data.checked) "Abgehakt ✓ „${item.data.name}“" else "Wieder auf der Liste: „${item.data.name}“")
    }

    fun clearCheckedShopping(list: ShopList) = viewModelScope.launch {
        val done = list.items.filter { it.data.checked }
        done.forEach { sync.delete(it.id) }
        de.reuschlerit.familyplaner.ui.components.Feedback.show("${done.size} abgehakte Einträge entfernt")
    }

    fun delete(id: String) = viewModelScope.launch { sync.delete(id); de.reuschlerit.familyplaner.ui.components.Feedback.show("Gelöscht") }

    // ---------- Familie (nur Eltern) ----------
    fun loadJoinRequests() {
        if (!isParent) return
        viewModelScope.launch { runCatching { _joinRequests.value = api.joinRequests() } }
    }

    fun decideJoin(memberId: String, approve: Boolean, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching { if (approve) api.approve(memberId) else api.reject(memberId) }.exceptionOrNull()
        loadJoinRequests()
        runCatching { account.refresh() }
        onDone(err?.message)
    }

    fun updateMe(name: String, color: String, phone: String? = null, onDone: (String?) -> Unit) = viewModelScope.launch {
        val id = myId ?: return@launch
        val err = runCatching { api.updateMember(id, UpdateMemberRequest(name = name, color = color, phone = phone)); account.refresh() }.exceptionOrNull()
        onDone(err?.message)
    }

    // ---------- Benachrichtigungen (Etappe 4) ----------

    val unreadNotifications: StateFlow<Int> = sync.unreadNotifications

    fun markNotificationRead(link: String) = viewModelScope.launch { runCatching { sync.markNotificationRead(link) } }

    fun refreshNotifications() = viewModelScope.launch { runCatching { sync.fetchNotifications() } }

    /** Chat stummschalten: [until] = Zeitpunkt, Long.MAX_VALUE = immer, null = wieder laut. */
    fun muteChat(chatId: String, until: Long?, onDone: (String) -> Unit) = viewModelScope.launch {
        val me = myId ?: return@launch
        runCatching {
            val p = api.notificationPrefs(me)
            api.setNotificationPrefs(me, p.copy(mutedChats = if (until == null) p.mutedChats - chatId else p.mutedChats + (chatId to until)))
        }.onSuccess { onDone(if (until == null) "Chat ist wieder laut." else "Chat stummgeschaltet.") }
            .onFailure { onDone("Nicht möglich: ${it.message}") }
    }

    suspend fun chatMutedUntil(chatId: String): Long? =
        myId?.let { me -> runCatching { api.notificationPrefs(me).mutedChats[chatId] }.getOrNull() }?.takeIf { it > System.currentTimeMillis() }

    fun removeMember(memberId: String, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching { api.removeMember(memberId); account.refresh() }.exceptionOrNull()
        onDone(err?.message)
    }

    // ---------- Daten ehemaliger Mitglieder (0.13.1) ----------
    fun transferMember(old: String, req: MemberTransferRequest, onDone: (MemberTransferResult?, String?) -> Unit) = viewModelScope.launch {
        runCatching { api.transferMember(old, req) }
            .onSuccess { r -> runCatching { account.refresh(); sync.sync() }; onDone(r, null) }
            .onFailure { onDone(null, it.message) }
    }

    fun forgetMember(old: String, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching { api.forgetMember(old); sync.sync() }.exceptionOrNull()
        onDone(err?.message)
    }

    // ---------- Profilbild ----------
    fun uploadAvatar(memberId: String, jpeg: ByteArray?, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching {
            val mediaId = jpeg?.let { api.uploadMedia(it, "image/jpeg").id }
            api.setAvatar(memberId, mediaId)
            account.refresh()
        }.exceptionOrNull()
        onDone(err?.message)
    }

    // ---------- Familien-Einstellungen ----------
    suspend fun searchPlace(q: String): List<GeoPlace> = runCatching { api.geocode(q) }.getOrDefault(emptyList())

    fun updateFamily(req: UpdateFamilyRequest, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching { api.updateFamily(req); account.refresh() }.exceptionOrNull()
        if (err == null) loadWeather()
        onDone(err?.message)
    }

    // ---------- Pinnwand ----------
    fun addPin(text: String, image: ByteArray?, expiresAt: Long? = null, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching {
            val mediaId = image?.let { api.uploadMedia(it, "image/jpeg").id }
            sync.save(RecordTypes.PIN_POST, PinPostData.serializer(), PinPostData(text.trim(), mediaId = mediaId, expiresAt = expiresAt))
        }.exceptionOrNull()
        if (err == null) de.reuschlerit.familyplaner.ui.components.Feedback.show("An die Pinnwand geheftet ✓")
        onDone(err?.message)
    }

    fun savePin(item: Item<PinPostData>, data: PinPostData) = viewModelScope.launch {
        sync.save(RecordTypes.PIN_POST, PinPostData.serializer(), data, item.id)
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Gespeichert ✓")
    }

    fun reactPin(item: Item<PinPostData>, emoji: String?) = viewModelScope.launch {
        val me = myId ?: return@launch
        val r = if (emoji == null || item.data.reactions[me] == emoji) item.data.reactions - me else item.data.reactions + (me to emoji)
        sync.save(RecordTypes.PIN_POST, PinPostData.serializer(), item.data.copy(reactions = r), item.id)
    }

    fun canEditPin(item: Item<PinPostData>) = isParent || (item.ownerId == myId && canWrite(Module.PINBOARD))

    // ---------- Notfall-Infos ----------
    fun saveEmergency(data: EmergencyInfoData) = viewModelScope.launch {
        sync.save(RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer(), data, EmergencyInfoData.idFor(data.memberId))
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Notfall-Infos gespeichert ✓")
    }

    fun canEditEmergency(memberId: String) = isParent || (memberId == myId && canWrite(Module.EMERGENCY))

    // ---------- Chat ----------
    data class ChatSummary(
        val id: String,
        val title: String,
        val isFamily: Boolean,
        val memberIds: List<String>,
        val partner: MemberDto?,
        val last: Item<ChatMessageData>?,
        val unread: Int,
    )

    val familyChatId: String? get() = me.value?.family?.id

    fun messageTime(m: Item<ChatMessageData>) = if (m.data.sentAt > 0) m.data.sentAt else m.updatedAt

    val chats: StateFlow<List<ChatSummary>> = combine(chatRecords, messages, reads, members, me) { chats, msgs, rd, mem, meResp ->
        val meId = meResp?.member?.id ?: return@combine emptyList()
        val fam = meResp.family
        val byChat = msgs.groupBy { it.data.chatId }
        val myReads = rd.filter { it.data.memberId == meId }.associate { it.data.chatId to it.data.readUntil }
        fun summary(id: String, title: String, isFamily: Boolean, ids: List<String>, partner: MemberDto?): ChatSummary {
            val list = byChat[id].orEmpty()
            val last = list.maxByOrNull { messageTime(it) }
            val readUntil = myReads[id] ?: 0L
            val unread = list.count { it.ownerId != meId && messageTime(it) > readUntil && !it.data.deletedForAll }
            return ChatSummary(id, title, isFamily, ids, partner, last, unread)
        }
        val family = summary(fam.id, fam.name, true, mem.map { it.id }, null)
        val others = chats.filter { meId in it.data.memberIds }.map { c ->
            val partner = if (c.data.direct) mem.firstOrNull { it.id != meId && it.id in c.data.memberIds } else null
            val title = c.data.name ?: partner?.name ?: c.data.memberIds.mapNotNull { id -> mem.firstOrNull { it.id == id }?.name }.joinToString(", ")
            summary(c.id, title, false, c.data.memberIds, partner)
        }
        (listOf(family) + others).sortedByDescending { it.last?.let(::messageTime) ?: 0L }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun chatMessages(chatId: String): Flow<List<Item<ChatMessageData>>> =
        messages.map { list -> list.filter { it.data.chatId == chatId }.sortedBy { messageTime(it) } }

    /** Lesestände der anderen Mitglieder in einem Chat (memberId → gelesen bis). */
    fun chatReads(chatId: String): Flow<Map<String, Long>> =
        reads.map { list -> list.filter { it.data.chatId == chatId }.associate { it.data.memberId to it.data.readUntil } }

    fun markRead(chatId: String) = viewModelScope.launch { sync.markChatRead(chatId, System.currentTimeMillis()) }

    fun setOpenChat(chatId: String?) { sync.openChatId = chatId }

    private fun newMessage(chatId: String, base: ChatMessageData) = viewModelScope.launch {
        sync.save(RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), base.copy(chatId = chatId, sentAt = System.currentTimeMillis()))
    }

    fun sendText(chatId: String, text: String, replyTo: String?) {
        if (text.isNotBlank()) newMessage(chatId, ChatMessageData(chatId, text.trim(), replyToId = replyTo))
    }

    fun sendPoll(chatId: String, poll: PollData) = newMessage(chatId, ChatMessageData(chatId, poll = poll))

    fun sendMedia(chatId: String, bytes: ByteArray, mime: String, kind: MediaKind, name: String?, durationMs: Long?, caption: String, onError: (String) -> Unit) =
        viewModelScope.launch {
            runCatching { api.uploadMedia(bytes, mime) }
                .onSuccess { m -> newMessage(chatId, ChatMessageData(chatId, caption.trim(), mediaId = m.id, mediaKind = kind, mediaName = name, durationMs = durationMs)) }
                .onFailure { onError(it.message ?: "Upload fehlgeschlagen") }
        }

    private fun update(item: Item<ChatMessageData>, data: ChatMessageData) = viewModelScope.launch {
        sync.save(RecordTypes.CHAT_MESSAGE, ChatMessageData.serializer(), data, item.id)
    }

    fun react(item: Item<ChatMessageData>, emoji: String) {
        val me = myId ?: return
        val r = if (item.data.reactions[me] == emoji) item.data.reactions - me else item.data.reactions + (me to emoji)
        update(item, item.data.copy(reactions = r))
    }

    fun vote(item: Item<ChatMessageData>, index: Int) {
        val me = myId ?: return
        val poll = item.data.poll ?: return
        val current = item.data.votes[me].orEmpty()
        val next = when {
            index in current -> current - index
            poll.multiple -> current + index
            else -> listOf(index)
        }
        update(item, item.data.copy(votes = if (next.isEmpty()) item.data.votes - me else item.data.votes + (me to next)))
    }

    fun canEditMessage(item: Item<ChatMessageData>) =
        item.ownerId == myId && !item.data.deletedForAll && item.data.mediaKind == null && item.data.poll == null &&
            System.currentTimeMillis() - messageTime(item) < ChatMessageData.EDIT_WINDOW_MS

    fun editMessage(item: Item<ChatMessageData>, text: String) { if (text.isNotBlank()) update(item, item.data.copy(text = text.trim())) }

    fun canDeleteForAll(item: Item<ChatMessageData>) = !item.data.deletedForAll && (item.ownerId == myId || isParent)

    fun deleteForAll(item: Item<ChatMessageData>) = update(item, item.data.copy(deletedForAll = true))

    /** Bestehenden Einzelchat finden oder neu anlegen. */
    fun openDirectChat(partnerId: String, onReady: (String) -> Unit) = viewModelScope.launch {
        val me = myId ?: return@launch
        val existing = chatRecords.value.firstOrNull { it.data.direct && it.data.memberIds.toSet() == setOf(me, partnerId) }
        onReady(existing?.id ?: sync.save(RecordTypes.CHAT, ChatData.serializer(), ChatData(memberIds = listOf(me, partnerId), direct = true)))
    }

    fun createGroup(name: String, memberIds: List<String>, onReady: (String) -> Unit) = viewModelScope.launch {
        val me = myId ?: return@launch
        onReady(sync.save(RecordTypes.CHAT, ChatData.serializer(), ChatData(name.trim().ifBlank { null }, (memberIds + me).distinct())))
    }

    fun downloadMedia(id: String, onResult: (ByteArray?) -> Unit) = viewModelScope.launch {
        onResult(runCatching { api.downloadMedia(id) }.getOrNull())
    }

    fun addShoppingItems(names: List<String>) = viewModelScope.launch {
        val list = names.filter { it.isNotBlank() }
        list.forEach { sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), ShoppingItemData(it.trim(), category = ShoppingCategories.guess(it), listId = mainListId)) }
        if (list.isNotEmpty()) de.reuschlerit.familyplaner.ui.components.Feedback.show("${list.size} Einträge auf die Einkaufsliste gesetzt ✓")
    }

    fun addPinText(text: String) = viewModelScope.launch { sync.save(RecordTypes.PIN_POST, PinPostData.serializer(), PinPostData(text.trim())); de.reuschlerit.familyplaner.ui.components.Feedback.show("An die Pinnwand geheftet ✓") }

    fun logout(onDone: () -> Unit) = viewModelScope.launch {
        account.logout()
        onDone()
    }
}
