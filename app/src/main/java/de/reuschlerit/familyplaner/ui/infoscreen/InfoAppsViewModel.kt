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

    private val _smart = MutableStateFlow<SmartHomeStatus?>(null)
    val smart: StateFlow<SmartHomeStatus?> = _smart.asStateFlow()

    suspend fun loadSmart() {
        _smart.value = runCatching { api.smartHome() }.getOrElse { SmartHomeStatus(configured = true, reachable = false, devices = emptyList(), error = it.message ?: "Smart-Home nicht erreichbar.") }
    }

    fun switch(entityId: String, on: Boolean) = viewModelScope.launch {
        runCatching { api.smartSwitch(entityId, if (on) "on" else "off") }
        loadSmart()
    }
}
