package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import javax.inject.Inject

/** Daten für die Bereichs-Kacheln am Infoscreen (Müllabfuhr, Familienrat, Countdowns …). */
@HiltViewModel
class InfoAppsViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val api: ApiClient,
) : ViewModel() {
    private fun <T> flow(type: String, ser: KSerializer<T>): StateFlow<List<Item<T>>> =
        sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val countdowns = flow(RecordTypes.COUNTDOWN, CountdownData.serializer())
    val birthdayPeople = flow(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer())
    val trips = flow(RecordTypes.TRIP, TripData.serializer())
    val rides = flow(RecordTypes.RIDE, RideData.serializer())
    val wishes = flow(RecordTypes.WISH, WishData.serializer())
    val pickups = flow(RecordTypes.WASTE_PICKUP, WastePickupData.serializer())
    val wasteSettings = flow(RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer())
    val polls = flow(RecordTypes.POLL, FamilyPollData.serializer())
    val memories = flow(RecordTypes.MEMORY, MemoryData.serializer())
    val sizes = flow(RecordTypes.SIZE_PROFILE, SizeProfileData.serializer())
    val emergency = flow(RecordTypes.EMERGENCY_INFO, EmergencyInfoData.serializer())
    val medications = flow(RecordTypes.MEDICATION, MedicationData.serializer())
    val photos = flow(RecordTypes.PHOTO, PhotoData.serializer())
    val albums = flow(RecordTypes.ALBUM, AlbumData.serializer())

    /** 0.16.0: Eingeschränktes Album für den Bilderrahmen freigeben (Infoscreen zu „sichtbar für“ hinzufügen). */
    fun allowAlbum(item: Item<AlbumData>, memberId: String) = viewModelScope.launch {
        val v = item.data.visibleTo ?: return@launch
        if (memberId !in v) sync.save(RecordTypes.ALBUM, AlbumData.serializer(), item.data.copy(visibleTo = v + memberId), item.id)
    }
    val scenes = flow(RecordTypes.SMART_SCENE, SmartSceneData.serializer())
    val pantry = flow(RecordTypes.PANTRY_ITEM, PantryItemData.serializer())
    val stops = flow(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer())
    val dayPlans = flow(RecordTypes.DAY_PLAN, DayPlanData.serializer())

    /** Abhaken am Tablet: Server lässt nur das Ändern der Häkchen von heute/gestern zu. */
    fun toggleStep(plan: Item<DayPlanData>, stepId: String) = viewModelScope.launch {
        sync.save(RecordTypes.DAY_PLAN, DayPlanData.serializer(), DayPlans.toggle(plan.data, java.time.LocalDate.now(), stepId), plan.id)
    }

    fun runScene(id: String, onDone: (Boolean) -> Unit = {}) = viewModelScope.launch {
        onDone(runCatching { api.runScene(id) }.map { it.failed == 0 }.getOrDefault(false))
        loadSmart()
    }

    // Bewegungsmelder: Zeitpunkt der letzten Bewegung (jetzt, solange der Melder „an“ ist)
    private val _lastMotion = MutableStateFlow<Long?>(null)
    val lastMotion: StateFlow<Long?> = _lastMotion.asStateFlow()
    suspend fun pollMotion() {
        val m = runCatching { api.motion() }.getOrNull() ?: return
        if (!m.configured) return
        val t = if (m.motion) System.currentTimeMillis() else m.lastChangedAt
        if (t != null && (t > (_lastMotion.value ?: 0L))) _lastMotion.value = t
    }
    fun wake() { _lastMotion.value = System.currentTimeMillis() }

    suspend fun motionSensors(): List<SmartEntityDto> = runCatching { api.motionSensors() }.getOrDefault(emptyList())

    private val _smart = MutableStateFlow<SmartHomeStatus?>(null)
    val smart: StateFlow<SmartHomeStatus?> = _smart.asStateFlow()

    suspend fun loadSmart() {
        _smart.value = runCatching { api.smartHome() }.getOrElse { SmartHomeStatus(configured = true, reachable = false, devices = emptyList(), error = it.message ?: "Smart-Home nicht erreichbar.") }
    }

    fun switch(entityId: String, on: Boolean, onDone: (Boolean) -> Unit = {}) = viewModelScope.launch {
        onDone(runCatching { api.smartSwitch(entityId, if (on) "on" else "off") }.isSuccess)
        loadSmart()
    }
}
