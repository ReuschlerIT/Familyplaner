package de.reuschlerit.familyplaner.ui.phase3

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.*
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import javax.inject.Inject

/** Keine Screenshots und keine Vorschau im App-Wechsler (Abschnitt 13: Codes, Haushaltsbuch). */
@Composable
fun SecureScreen() {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Entsperren mit Fingerabdruck oder Handy-PIN; gilt 5 Minuten (nur im Arbeitsspeicher). */
object AppLock {
    @Volatile private var unlockedUntil = 0L
    val unlocked: Boolean get() = System.currentTimeMillis() < unlockedUntil
    fun lock() { unlockedUntil = 0 }

    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    /** Hat das Handy überhaupt eine Sperre? Ohne Sperre gibt es nichts zu prüfen. */
    fun available(context: Context) = BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun unlock(context: Context, title: String, onResult: (ok: Boolean, error: String?) -> Unit) {
        val activity = context as? FragmentActivity ?: return onResult(false, "Entsperren nicht möglich.")
        if (!available(context)) return onResult(false, "Bitte zuerst eine Bildschirmsperre (PIN oder Fingerabdruck) am Handy einrichten.")
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlockedUntil = System.currentTimeMillis() + 5 * 60_000
                onResult(true, null)
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false, errString.toString())
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Fingerabdruck oder Handy-PIN").setAllowedAuthenticators(AUTH).build())
    }
}

@HiltViewModel
class Phase3ViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sync: SyncRepository,
    private val account: AccountRepository,
    val api: ApiClient,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private fun <T> flow(type: String, ser: KSerializer<T>) = sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val entries = flow(RecordTypes.BOOK_ENTRY, BookEntryData.serializer())
    val standing = flow(RecordTypes.STANDING_ORDER, StandingOrderData.serializer())
    val budgets = flow(RecordTypes.BUDGET, BudgetData.serializer())
    val codes = flow(RecordTypes.CODE, CodeData.serializer())
    val carePlans = flow(RecordTypes.CARE_PLAN, CarePlanData.serializer())
    val trips = flow(RecordTypes.TRIP, TripData.serializer())
    val packItems = flow(RecordTypes.PACK_ITEM, PackItemData.serializer())
    val tripExpenses = flow(RecordTypes.TRIP_EXPENSE, TripExpenseData.serializer())
    val tripDocs = flow(RecordTypes.TRIP_DOC, TripDocData.serializer())
    val medications = flow(RecordTypes.MEDICATION, MedicationData.serializer())
    val intakes = flow(RecordTypes.MED_INTAKE, MedIntakeData.serializer())
    val appointments = flow(RecordTypes.APPOINTMENT, AppointmentData.serializer())
    val albums = flow(RecordTypes.ALBUM, AlbumData.serializer())
    val photos = flow(RecordTypes.PHOTO, PhotoData.serializer())
    val comments = flow(RecordTypes.PHOTO_COMMENT, PhotoCommentData.serializer())
    val countdowns = flow(RecordTypes.COUNTDOWN, CountdownData.serializer())
    val birthdayPeople = flow(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer())

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT
    val isChild: Boolean get() = me.value?.member?.role == Role.CHILD
    fun level(module: Module): PermissionLevel = me.value?.permissions?.get(module) ?: PermissionLevel.NONE
    fun canWrite(module: Module) = level(module) == PermissionLevel.WRITE
    fun canSee(module: Module) = level(module) != PermissionLevel.NONE
    fun member(id: String?): MemberDto? = members.value.firstOrNull { it.id == id }

    fun <T> save(type: String, ser: KSerializer<T>, data: T, id: String? = null, onDone: (String) -> Unit = {}) = viewModelScope.launch {
        onDone(if (id == null) sync.save(type, ser, data) else sync.save(type, ser, data, id))
    }

    fun delete(id: String) = viewModelScope.launch { sync.delete(id) }

    suspend fun uploadJpeg(jpeg: ByteArray): Result<String> = runCatching { api.uploadMedia(jpeg, "image/jpeg").id }

    // ====================== Ferien (offline zwischengespeichert) ======================

    private val prefs = context.getSharedPreferences("holidays", Context.MODE_PRIVATE)
    private val _holidays = MutableStateFlow(loadCachedHolidays())
    val holidays: StateFlow<HolidayList?> = _holidays.asStateFlow()
    private val _holidayError = MutableStateFlow<String?>(null)
    val holidayError: StateFlow<String?> = _holidayError.asStateFlow()

    private fun loadCachedHolidays(): HolidayList? = prefs.getString("list", null)?.let { runCatching { FamilyJson.decodeFromString(HolidayList.serializer(), it) }.getOrNull() }

    fun loadHolidays() = viewModelScope.launch {
        if (!canSee(Module.HOLIDAYS) && !canSee(Module.COUNTDOWNS)) return@launch
        val today = LocalDate.now()
        runCatching { api.holidays(today.minusMonths(1).withDayOfMonth(1).toString(), today.plusMonths(18).toString()) }
            .onSuccess { _holidays.value = it; _holidayError.value = null; prefs.edit().putString("list", FamilyJson.encodeToString(HolidayList.serializer(), it)).apply() }
            .onFailure { _holidayError.value = it.message }
    }

    fun setState(subdivision: String, onDone: (String?) -> Unit) = viewModelScope.launch {
        val err = runCatching { api.updateFamily(UpdateFamilyRequest(bundesland = subdivision)); account.refresh() }.exceptionOrNull()
        prefs.edit().remove("list").apply()
        onDone(err?.message)
        if (err == null) loadHolidays()
    }

    // ====================== Medikamente ======================

    fun takeMedication(medId: String, med: MedicationData, date: LocalDate, time: String, taken: Boolean) {
        val id = MedIntakeData.idFor(medId, date.toString(), time)
        if (taken) save(RecordTypes.MED_INTAKE, MedIntakeData.serializer(), MedIntakeData(medId, med.memberId, date.toString(), time, System.currentTimeMillis(), myId), id)
        else delete(id)
    }

    fun intakeOf(medId: String, date: LocalDate, time: String): Item<MedIntakeData>? =
        intakes.value.firstOrNull { it.id == MedIntakeData.idFor(medId, date.toString(), time) }

    // ====================== Galerie ======================

    private fun nameAndSize(uri: Uri): Pair<String?, Long?> = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getLong(1).takeIf { it > 0 } else null
        }
    }.getOrNull() ?: (null to null)

    /**
     * Foto oder Video hochladen und ins Album legen. Fotos werden verkleinert (der Server entfernt GPS-Daten);
     * Videos werden gestreamt, das Vorschaubild erzeugt das Handy (Entscheidung 5b).
     */
    suspend fun addToAlbum(albumId: String, uri: Uri, onProgress: (String) -> Unit): Result<Unit> = runCatching {
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        if (mime.startsWith("video/")) {
            val (_, size) = nameAndSize(uri)
            if (size != null && size > 100L * 1024 * 1024) throw IllegalArgumentException("Das Video ist größer als 100 MB.")
            onProgress("Video wird hochgeladen …")
            var duration: Long? = null
            val thumb = withContext(Dispatchers.IO) {
                runCatching {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(context, uri)
                        duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        r.getFrameAtTime(1_000_000)?.let { bmp -> ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray() }
                    } finally { r.release() }
                }.getOrNull()
            }
            val media = api.uploadStream({ context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Datei nicht lesbar") }, if (mime == "video/mp4" || mime == "video/3gpp" || mime == "video/webm" || mime == "video/quicktime") mime else "video/mp4", size)
            thumb?.let { runCatching { api.setMediaThumb(media.id, it) } }
            sync.save(RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, PhotoKind.VIDEO, takenAt = System.currentTimeMillis(), durationMs = duration))
        } else {
            onProgress("Foto wird hochgeladen …")
            val jpeg = withContext(Dispatchers.IO) { de.reuschlerit.familyplaner.ui.screens.loadBitmap(context, uri, 2048)?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray() } }
                ?: throw IllegalArgumentException("Bild konnte nicht gelesen werden.")
            val media = api.uploadMedia(jpeg, "image/jpeg")
            sync.save(RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, PhotoKind.IMAGE, takenAt = System.currentTimeMillis()))
        }
        Unit
    }

    /** Vorhandenes Bild (Chat, Pinnwand) ins Album übernehmen – ohne erneutes Hochladen. */
    fun copyToAlbum(albumId: String, mediaId: String, caption: String? = null) =
        save(RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, mediaId, PhotoKind.IMAGE, caption = caption, takenAt = System.currentTimeMillis()))

    fun react(item: Item<PhotoData>, emoji: String) {
        val me = myId ?: return
        val r = if (item.data.reactions[me] == emoji) item.data.reactions - me else item.data.reactions + (me to emoji)
        save(RecordTypes.PHOTO, PhotoData.serializer(), item.data.copy(reactions = r), item.id)
    }

    fun visibleAlbums(): List<Item<AlbumData>> = albums.value

    /** Video in den Cache laden und mit dem Video-Player des Handys öffnen. */
    fun playVideo(context: Context, mediaId: String, onError: (String) -> Unit, onBusy: (Boolean) -> Unit) = viewModelScope.launch {
        val dir = java.io.File(context.cacheDir, "files").apply { mkdirs() }
        val file = java.io.File(dir, "$mediaId.mp4")
        onBusy(true)
        val ok = file.exists() && file.length() > 0 || runCatching { withContext(Dispatchers.IO) { api.downloadMediaTo(mediaId, file) } }
            .onFailure { file.delete(); onError(it.message ?: "Video konnte nicht geladen werden.") }.isSuccess
        onBusy(false)
        if (!ok) return@launch
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "video/*")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { onError("Keine App zum Abspielen gefunden.") }
    }

    /** Dokument (PDF/Bild) öffnen. */
    fun openDocument(context: Context, mediaId: String, name: String, onError: (String) -> Unit) = viewModelScope.launch {
        val dir = java.io.File(context.cacheDir, "files").apply { mkdirs() }
        val file = java.io.File(dir, name.replace(Regex("[^\\w.\\-]"), "_"))
        val ok = file.exists() || runCatching { withContext(Dispatchers.IO) { api.downloadMediaTo(mediaId, file) } }.onFailure { file.delete(); onError(it.message ?: "Fehler") }.isSuccess
        if (!ok) return@launch
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        runCatching {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { onError("Keine App zum Öffnen gefunden.") }
    }

    /** Dokument hochladen (PDF oder Bild) – z. B. Buchungsbestätigung. */
    suspend fun uploadDocument(uri: Uri): Result<Pair<String, String>> = runCatching {
        val mime = context.contentResolver.getType(uri) ?: "application/pdf"
        val (name, size) = nameAndSize(uri)
        if (size != null && size > 25L * 1024 * 1024) throw IllegalArgumentException("Die Datei ist größer als 25 MB.")
        val m = if (mime.startsWith("image/")) {
            val jpeg = withContext(Dispatchers.IO) { de.reuschlerit.familyplaner.ui.screens.loadBitmap(context, uri, 2400)?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() } }
                ?: throw IllegalArgumentException("Bild konnte nicht gelesen werden.")
            api.uploadMedia(jpeg, "image/jpeg")
        } else {
            if (mime != "application/pdf") throw IllegalArgumentException("Nur PDF-Dateien und Bilder.")
            api.uploadStream({ context.contentResolver.openInputStream(uri)!! }, mime, size)
        }
        m.id to (name ?: "Dokument")
    }

    // ====================== Countdowns ======================

    fun allCountdowns(today: LocalDate = LocalDate.now()): List<CountdownItem> {
        val auto = Countdowns.auto(
            today,
            holidays.value?.holidays.orEmpty(),
            if (canSee(Module.TRIPS)) trips.value.map { it.data } else emptyList(),
            if (canSee(Module.BIRTHDAYS)) {
                members.value.mapNotNull { m -> Birthdays.parse(m.birthday)?.let { m.name to it } } +
                    birthdayPeople.value.mapNotNull { p -> Birthdays.parse(p.data.date)?.let { p.data.name to it } }
            } else emptyList(),
        )
        val own = countdowns.value.mapNotNull { c ->
            runCatching { LocalDate.parse(c.data.date) }.getOrNull()?.takeIf { !it.isBefore(today) }?.let { CountdownItem(c.data.title, it, c.data.emoji, false, c.id) }
        }
        return (own + auto).sortedBy { it.date }
    }
}
