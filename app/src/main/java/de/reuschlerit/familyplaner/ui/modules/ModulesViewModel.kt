package de.reuschlerit.familyplaner.ui.modules

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.*
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Vorlese-Funktion (Android-Sprachausgabe) für den Kinder-Modus und den Essensplan.
 * 0.16.6: Startet die Sprach-Engine neu, wenn sie nicht bereit ist oder ausgefallen ist (vorher blieb sie nach einem
 * Fehlstart für immer stumm), liest den ersten Text nach dem Start nach und meldet, wenn der Ton aus ist.
 */
@Singleton
class Speaker @Inject constructor(@ApplicationContext private val context: Context) {
    @Volatile private var ready = false
    private var tts: TextToSpeech? = null
    private var startedAt = 0L
    @Volatile private var pending: String? = null

    init { start() }

    private fun start() {
        startedAt = System.currentTimeMillis()
        ready = false
        runCatching { tts?.shutdown() }
        tts = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) { configure(); pending?.let { pending = null; say(it) } }
                else {
                    android.util.Log.w("FPSpeaker", "Sprachausgabe nicht verfügbar (Status $status)")
                    if (pending != null) { pending = null; hint("Sprachausgabe nicht verfügbar – bitte in den Android-Einstellungen eine Sprachausgabe einrichten.") }
                }
            }
        }.onFailure { android.util.Log.w("FPSpeaker", "Start fehlgeschlagen", it) }.getOrNull()
    }

    private fun configure() {
        val t = tts ?: return
        if (t.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) t.setLanguage(Locale.GERMAN)
        t.setAudioAttributes(android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
    }

    private fun say(text: String) {
        val t = tts
        val r = t?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "fp-" + text.hashCode()) ?: TextToSpeech.ERROR
        if (r == TextToSpeech.ERROR) { pending = text; start() }   // Engine weg (z. B. aktualisiert) – neu verbinden
    }

    private fun hint(text: String) = de.reuschlerit.familyplaner.ui.components.Feedback.show(text)

    fun speak(text: String) {
        if (text.isBlank()) return
        val am = context.getSystemService(android.media.AudioManager::class.java)
        if (am != null && am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0) hint("🔇 Der Ton ist aus – bitte lauter stellen.")
        if (ready) { say(text); return }
        pending = text
        // Noch nicht bereit: nach 3 s ohne Erfolg neu starten
        if (System.currentTimeMillis() - startedAt > 3000) start()
    }

    val available: Boolean get() = ready
}

/**
 * Zustand und Aktionen der Phase-2-Module: Essensplan, Stundenplan, Taschengeld, Wunschzettel,
 * Geburtstage, Fahrdienst, Wetter für Urlaubsorte. Alles offline-first über das SyncRepository.
 */
@HiltViewModel
class ModulesViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
    val api: ApiClient,
    val speaker: Speaker,
    /** App-Update über den eigenen Server (Karte auch im Kinder-Modus). */
    val updater: de.reuschlerit.familyplaner.update.AppUpdater,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val homeLayouts = sync.observe(RecordTypes.HOME_LAYOUT, HomeLayoutData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun <T> flow(type: String, ser: KSerializer<T>) = sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recipes = flow(RecordTypes.RECIPE, RecipeData.serializer())
    val meals = flow(RecordTypes.MEAL, MealData.serializer())
    val mealWishes = flow(RecordTypes.MEAL_WISH, MealWishData.serializer())
    val timetables = flow(RecordTypes.TIMETABLE, TimetableData.serializer())
    val timetableChanges = flow(RecordTypes.TIMETABLE_CHANGE, TimetableChangeData.serializer())
    val accounts = flow(RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer())
    val transactions = flow(RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer())
    val goals = flow(RecordTypes.SAVINGS_GOAL, SavingsGoalData.serializer())
    val wishes = flow(RecordTypes.WISH, WishData.serializer())
    val giftIdeas = flow(RecordTypes.GIFT_IDEA, GiftIdeaData.serializer())
    val rides = flow(RecordTypes.RIDE, RideData.serializer())
    val birthdayPeople = flow(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer())
    val weatherPlaces = flow(RecordTypes.WEATHER_PLACE, WeatherPlaceData.serializer())
    val emergency = flow(RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer())
    val tasks = flow(RecordTypes.TASK, TaskData.serializer())
    val routines = flow(RecordTypes.ROUTINE, RoutineData.serializer())
    val statuses = flow(RecordTypes.MEMBER_STATUS, MemberStatusData.serializer())
    val alarmPin = flow(RecordTypes.ALARM_PIN, AlarmPinData.serializer())

    /** Routinen dieses Geräts neu planen (nach Änderungen im Routinen-Bildschirm). */
    fun rescheduleRoutines() = viewModelScope.launch { sync.rescheduleRoutines() }

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT
    fun level(module: Module): PermissionLevel = me.value?.permissions?.get(module) ?: PermissionLevel.NONE
    fun canWrite(module: Module) = level(module) == PermissionLevel.WRITE
    fun canSee(module: Module) = level(module) != PermissionLevel.NONE
    fun member(id: String?): MemberDto? = members.value.firstOrNull { it.id == id }
    fun children(): List<MemberDto> = members.value.filter { it.role == Role.CHILD }

    fun <T> save(type: String, ser: KSerializer<T>, data: T, id: String? = null, onDone: (String) -> Unit = {}) = viewModelScope.launch {
        onDone(if (id == null) sync.save(type, ser, data) else sync.save(type, ser, data, id))
        de.reuschlerit.familyplaner.ui.components.Feedback.show("Gespeichert ✓")
    }

    fun delete(id: String) = viewModelScope.launch { sync.delete(id); de.reuschlerit.familyplaner.ui.components.Feedback.show("Gelöscht") }

    suspend fun uploadImage(jpeg: ByteArray): Result<String> = runCatching { api.uploadMedia(jpeg, "image/jpeg").id }

    fun speak(text: String) = speaker.speak(text)

    // ====================== Essensplan ======================

    fun mealsOn(date: LocalDate): List<Item<MealData>> = meals.value.filter { it.data.date == date.toString() }.sortedBy { it.data.slot.ordinal }

    fun setMeal(existingId: String?, data: MealData) = save(RecordTypes.MEAL, MealData.serializer(), data, existingId)

    fun rateMeal(item: Item<MealData>, value: Int) {
        val me = myId ?: return
        val current = item.data.ratings[me]
        val r = if (current == value) item.data.ratings - me else item.data.ratings + (me to value)
        save(RecordTypes.MEAL, MealData.serializer(), item.data.copy(ratings = r), item.id)
    }

    /** Woche kopieren (z. B. Lieblingswoche als Vorlage). Vorhandene Einträge der Zielwoche bleiben. */
    fun copyWeek(fromMonday: LocalDate, toMonday: LocalDate) = viewModelScope.launch {
        val existing = meals.value.map { it.data.date to it.data.slot }.toSet()
        for (i in 0..6L) {
            val from = fromMonday.plusDays(i).toString()
            val to = toMonday.plusDays(i).toString()
            meals.value.filter { it.data.date == from }.forEach { m ->
                if ((to to m.data.slot) !in existing) sync.save(RecordTypes.MEAL, MealData.serializer(), m.data.copy(date = to, ratings = emptyMap()))
            }
        }
    }

    /** Einkaufslisten zur Auswahl bei den Rezept-Zutaten (0.28.0). */
    val shopLists = sync.observeShopLists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addToShopping(ingredients: List<Ingredient>, listId: String?) = viewModelScope.launch {
        ingredients.filter { it.name.isNotBlank() }.forEach { i ->
            val qty = listOfNotNull(i.amount?.let { Meals.formatAmount(it) }, i.unit).joinToString(" ").ifBlank { null }
            sync.save(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer(), ShoppingItemData(i.name, ShoppingCategories.guess(i.name), qty,
                listId = listId ?: ShoppingListData.defaultId(sync.familyId.orEmpty())))
        }
    }

    /** Allergie-Warnungen: Mitgliedsname → betroffene Zutaten (aus den Notfall-Infos). */
    fun allergyWarnings(ingredients: List<Ingredient>): List<Pair<String, List<String>>> =
        emergency.value.mapNotNull { info ->
            val hits = Meals.allergyHits(ingredients, listOfNotNull(info.data.allergies, info.data.conditions).joinToString(", "))
            if (hits.isEmpty()) null else (member(info.data.memberId)?.name ?: "?") to hits
        }

    suspend fun importRecipe(text: String): Result<RecipeImportResponse> = runCatching { api.importRecipe(text) }
    suspend fun searchImages(q: String): Result<List<ImageResult>> = runCatching { api.searchImages(q) }
    suspend fun importImage(id: String): Result<ImageImportResponse> = runCatching { api.importImage(id) }
    suspend fun suggestRecipes(q: String, source: String): Result<RecipeSuggestions> = runCatching { api.suggestRecipes(q, source) }
    fun previewUrl(id: String) = api.imagePreviewUrl(id)

    fun wishMeal(title: String, recipeId: String? = null) {
        val me = myId ?: return
        save(RecordTypes.MEAL_WISH, MealWishData.serializer(), MealWishData(me, title.trim(), recipeId, Meals.emojiFor(title)))
    }

    // ====================== Taschengeld ======================

    fun balance(memberId: String): Long = transactions.value.filter { it.data.memberId == memberId }.sumOf { it.data.amountCents }

    fun book(memberId: String, cents: Long, text: String, kind: AllowanceTxKind = AllowanceTxKind.MANUAL) =
        save(RecordTypes.ALLOWANCE_TX, AllowanceTxData.serializer(), AllowanceTxData(memberId, cents, text.trim().ifBlank { "Buchung" }, System.currentTimeMillis(), kind))

    fun saveAccount(acc: AllowanceAccountData) =
        save(RecordTypes.ALLOWANCE_ACCOUNT, AllowanceAccountData.serializer(), acc, AllowanceAccountData.idFor(acc.memberId))

    // ====================== Wunschzettel ======================

    fun reserve(item: Item<WishData>, reserve: Boolean) {
        val me = myId ?: return
        save(RecordTypes.WISH, WishData.serializer(), item.data.copy(reservedBy = if (reserve) me else null, purchased = false), item.id)
    }

    fun setPurchased(item: Item<WishData>, purchased: Boolean) = save(RecordTypes.WISH, WishData.serializer(), item.data.copy(purchased = purchased), item.id)

    // ====================== Fahrdienst ======================

    fun claimRide(item: Item<RideData>, claim: Boolean) {
        val me = myId ?: return
        save(RecordTypes.RIDE, RideData.serializer(), item.data.copy(driverId = if (claim) me else null), item.id)
    }

    fun canDrive(): Boolean = canWrite(Module.RIDES) && me.value?.member?.role != Role.CHILD

    // ====================== Geburtstage / Profil ======================

    fun updateMember(memberId: String, req: UpdateMemberRequest, onDone: (String?) -> Unit = {}) = viewModelScope.launch {
        val err = runCatching { api.updateMember(memberId, req); account.refresh() }.exceptionOrNull()
        onDone(err?.message)
    }

    private val chats = flow(RecordTypes.CHAT, ChatData.serializer())

    /** Direktchat öffnen bzw. anlegen („Gratulieren“). */
    fun openChatWith(partnerId: String, onReady: (String) -> Unit) = viewModelScope.launch {
        val me = myId ?: return@launch
        val existing = chats.value.firstOrNull { it.data.direct && it.data.memberIds.toSet() == setOf(me, partnerId) }
        onReady(existing?.id ?: sync.save(RecordTypes.CHAT, ChatData.serializer(), ChatData(memberIds = listOf(me, partnerId), direct = true)))
    }

    // ====================== Wetter ======================

    suspend fun weatherAt(p: WeatherPlaceData): Result<WeatherResponse> = runCatching { api.weatherAt(p.lat, p.lon, p.name) }
    suspend fun searchPlace(q: String): List<GeoPlace> = runCatching { api.geocode(q) }.getOrDefault(emptyList())

    // ====================== Kinder-Modus ======================

    suspend fun latestLocations(): List<MemberLocation> = runCatching { api.latestLocations() }.getOrDefault(emptyList())

    fun toggleTask(item: Item<TaskData>, proofMediaId: String? = null) = viewModelScope.launch {
        val done = item.data.doneAt == null
        sync.save(
            RecordTypes.TASK, TaskData.serializer(),
            item.data.copy(doneAt = if (done) System.currentTimeMillis() else null, doneBy = if (done) myId else null, proofMediaId = if (done) proofMediaId ?: item.data.proofMediaId else null),
            item.id,
        )
        de.reuschlerit.familyplaner.ui.components.Feedback.show(if (done) "Super, erledigt! ✓" else "Wieder offen")
    }
}
