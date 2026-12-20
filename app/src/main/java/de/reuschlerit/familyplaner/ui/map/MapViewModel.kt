package de.reuschlerit.familyplaner.ui.map

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.ApiError
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SessionStore
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.location.LocationSharing
import de.reuschlerit.familyplaner.push.UnifiedPush
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Zustand für Karte, Verlauf, Zonen, SOS, Standort- und Benachrichtigungs-Einstellungen. */
@HiltViewModel
class MapViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val sync: SyncRepository,
    private val store: SessionStore,
    val sharing: LocationSharing,
) : ViewModel() {
    val myId: String? get() = store.session.value?.memberId

    private val _config = MutableStateFlow(MapConfig("https://tiles.openfreemap.org/styles/liberty", "https://tiles.openfreemap.org/styles/dark"))
    val config: StateFlow<MapConfig> = _config.asStateFlow()

    private val _latest = MutableStateFlow<List<MemberLocation>>(emptyList())
    val latest: StateFlow<List<MemberLocation>> = _latest.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    val zones: StateFlow<List<Item<ZoneData>>> = sync.observe(RecordTypes.ZONE, ZoneData.serializer())
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _addresses = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Adressen zu gerundeten Koordinaten (Schlüssel aus [addressKey]). */
    val addresses: StateFlow<Map<String, String>> = _addresses.asStateFlow()

    private val _settings = MutableStateFlow<List<LocationSettingsDto>>(emptyList())
    val settings: StateFlow<List<LocationSettingsDto>> = _settings.asStateFlow()

    /** Profilbilder als Bitmaps für die Karten-Marker. */
    private val _avatars = MutableStateFlow<Map<String, Bitmap?>>(emptyMap())
    val avatars: StateFlow<Map<String, Bitmap?>> = _avatars.asStateFlow()

    init {
        viewModelScope.launch { runCatching { api.mapConfig() }.onSuccess { _config.value = it } }
    }

    fun refreshLatest() = viewModelScope.launch {
        runCatching { api.latestLocations() }
            .onSuccess { _latest.value = it; _error.value = null }
            .onFailure { _error.value = (it as? ApiError)?.message ?: it.message }
    }

    fun loadAvatar(memberId: String, mediaId: String?) {
        if (_avatars.value.containsKey(memberId + (mediaId ?: ""))) return
        _avatars.value = _avatars.value + ((memberId + (mediaId ?: "")) to null)
        if (mediaId == null) return
        viewModelScope.launch {
            val url = api.mediaUrl(mediaId, thumb = true) ?: return@launch
            val req = coil.request.ImageRequest.Builder(context).data(url).allowHardware(false).size(192).build()
            val bmp = runCatching { (coil.Coil.imageLoader(context).execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap }.getOrNull()
            _avatars.value = _avatars.value + ((memberId + mediaId) to bmp)
        }
    }

    fun avatarFor(memberId: String, mediaId: String?): Bitmap? = _avatars.value[memberId + (mediaId ?: "")]

    // ---------- Adressen ----------

    fun addressKey(lat: Double, lon: Double) = "%.4f,%.4f".format(java.util.Locale.ROOT, lat, lon)

    fun resolveAddress(lat: Double, lon: Double) {
        val key = addressKey(lat, lon)
        if (_addresses.value.containsKey(key)) return
        _addresses.value = _addresses.value + (key to "…")
        viewModelScope.launch {
            val label = runCatching { api.reverse(lat, lon)?.label }.getOrNull() ?: "%.5f, %.5f".format(java.util.Locale.ROOT, lat, lon)
            _addresses.value = _addresses.value + (key to label)
        }
    }

    suspend fun search(query: String, near: MemberLocation?): List<AddressResult> =
        runCatching { api.searchPlaces(query, near?.lat, near?.lon) }.getOrDefault(emptyList())

    // ---------- Verlauf ----------

    suspend fun history(memberId: String, from: Long, to: Long): Result<LocationHistory> = runCatching { api.locationHistory(memberId, from, to) }

    // ---------- Zonen ----------

    fun saveZone(id: String?, data: ZoneData, onDone: () -> Unit) = viewModelScope.launch {
        sync.save(RecordTypes.ZONE, ZoneData.serializer(), data, id ?: java.util.UUID.randomUUID().toString())
        onDone()
    }

    fun deleteZone(id: String) = viewModelScope.launch { sync.delete(id) }

    // ---------- SOS ----------

    fun sendSos(onResult: (String) -> Unit) = viewModelScope.launch {
        val loc = runCatching { sharing.currentLocation(6_000) }.getOrNull()
        val (battery, _) = sharing.battery()
        runCatching { api.sos(SosRequest(loc?.latitude, loc?.longitude, loc?.accuracy, battery)) }
            .onSuccess { onResult(if (it.notified > 0) "SOS gesendet – deine Eltern wurden benachrichtigt." else "SOS gesendet.") }
            .onFailure {
                onResult("SOS konnte nicht gesendet werden (${(it as? ApiError)?.message ?: it.message}). Bitte 112 anrufen, wenn es ernst ist.")
            }
    }

    /** „Handy suchen“: Handy eines Mitglieds klingeln lassen. */
    fun findPhone(memberId: String, onResult: (String) -> Unit) = viewModelScope.launch {
        runCatching { api.findPhone(memberId) }
            .onSuccess { onResult(if (it.notified > 0) "Das Handy klingelt gleich (bis zu 3 Minuten oder bis „Ton aus“)." else "Das Handy konnte nicht erreicht werden.") }
            .onFailure { onResult("Klingeln fehlgeschlagen: ${(it as? ApiError)?.message ?: it.message}") }
    }

    // ---------- Standort-Freigabe ----------

    fun loadSettings() = viewModelScope.launch {
        runCatching { api.locationSettings() }.onSuccess { _settings.value = it }
    }

    fun updateSettings(memberId: String, req: UpdateLocationSettings, onError: (String) -> Unit = {}) = viewModelScope.launch {
        runCatching { api.updateLocationSettings(memberId, req) }
            .onSuccess { updated ->
                _settings.value = _settings.value.filter { it.memberId != memberId } + updated
                if (memberId == myId) sharing.refresh()
            }
            .onFailure { onError((it as? ApiError)?.message ?: it.message ?: "Fehler") }
    }

    fun restartSharing() = viewModelScope.launch { sharing.refresh() }

    // ---------- Benachrichtigungen ----------

    suspend fun prefs(memberId: String): Result<NotificationPrefs> = runCatching { api.notificationPrefs(memberId) }

    suspend fun savePrefs(memberId: String, prefs: NotificationPrefs): Result<NotificationPrefs> =
        runCatching { api.setNotificationPrefs(memberId, prefs) }.onSuccess { if (memberId == myId) sync.refreshNotificationPrefs() }

    /** 0.16.4: Liste auf dem Gerät speichern – beim Öffnen sofort da (auch offline), danach vom Server aufgefrischt. */
    private val notifFile get() = java.io.File(context.filesDir, "notifications.json")

    fun cachedNotifications(): NotificationList? = runCatching {
        de.reuschlerit.familyplaner.shared.FamilyJson.decodeFromString(NotificationList.serializer(), notifFile.readText())
    }.getOrNull()

    suspend fun notifications(): Result<NotificationList> = runCatching { api.notifications() }.onSuccess { list ->
        sync.setUnread(list.unread)
        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            notifFile.writeText(de.reuschlerit.familyplaner.shared.FamilyJson.encodeToString(NotificationList.serializer(), list))
        } }
    }

    fun markAllRead(onDone: () -> Unit) = viewModelScope.launch {
        runCatching { api.markNotificationsRead(MarkReadRequest(all = true)) }
        sync.setUnread(0)
        onDone()
    }

    fun clearNotifications(onDone: (String?) -> Unit) = viewModelScope.launch {
        runCatching { api.clearNotifications() }
            .onSuccess {
                sync.setUnread(0)
                runCatching { context.getSystemService(android.app.NotificationManager::class.java).cancelAll() }
                onDone(null)
            }
            .onFailure { onDone((it as? ApiError)?.message ?: it.message) }
    }

    fun markRead(link: String) = viewModelScope.launch { sync.markNotificationRead(link) }

    fun sendTest(onResult: (String) -> Unit) = viewModelScope.launch {
        runCatching { api.testNotification() }
            .onSuccess { onResult("Test gesendet. Kommt gleich eine Benachrichtigung, funktioniert alles.") }
            .onFailure { onResult("Test fehlgeschlagen: ${(it as? ApiError)?.message ?: it.message}") }
    }

    fun pushStatus(): PushStatus = PushStatus(
        distributors = UnifiedPush.distributors(context),
        endpoint = UnifiedPush.endpoint(context),
    )

    fun registerPush(): Boolean = UnifiedPush.register(context)

    /** Offline-Karte für die Umgebung des Wohnorts speichern (💡 Abschnitt 3.7). */
    fun downloadOffline(lat: Double, lon: Double, onProgress: (String) -> Unit) =
        OfflineMaps.download(context, _config.value.styleLight, lat, lon, onProgress)
}

data class PushStatus(val distributors: List<String>, val endpoint: String?) {
    val ok get() = endpoint != null
}
