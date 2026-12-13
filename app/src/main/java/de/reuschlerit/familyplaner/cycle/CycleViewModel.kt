package de.reuschlerit.familyplaner.cycle

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@HiltViewModel
class CycleViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sync: SyncRepository,
    private val account: AccountRepository,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val periodsAll = sync.observe(RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val daysAll = sync.observe(RecordTypes.CYCLE_DAY, CycleDayData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val settingsAll = sync.observe(RecordTypes.CYCLE_SETTINGS, CycleSettingsData.serializer()).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Angezeigte Person (null = ich). Andere nur, wenn sie ihren Kalender mit mir teilen. */
    val owner = MutableStateFlow<String?>(null)

    val myId: String? get() = me.value?.member?.id

    data class View(
        val ownerId: String?,
        val own: Boolean,
        val periods: List<CyclePeriodData>,
        val days: Map<String, CycleDayData>,
        val settings: CycleSettingsData,
        val hasSettings: Boolean,
        /** Mitglieder, die ihren Kalender mit mir teilen. */
        val sharedWithMe: List<String>,
    )

    val view: StateFlow<View> = combine(periodsAll, daysAll, settingsAll, owner, me) { p, d, s, o, m ->
        val mine = m?.member?.id
        val id = o ?: mine
        val shared = s.filter { it.ownerId != mine && mine != null && mine in it.data.sharedWith }.map { it.ownerId }.distinct()
        val st = s.firstOrNull { it.ownerId == id }
        View(
            ownerId = id,
            own = id == mine,
            periods = p.filter { it.ownerId == id }.map { it.data },
            days = d.filter { it.ownerId == id }.associate { it.data.date to it.data },
            settings = st?.data ?: CycleSettingsData(),
            hasSettings = st != null,
            sharedWithMe = shared,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, View(null, true, emptyList(), emptyMap(), CycleSettingsData(), false, emptyList()))

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun watchReminders() {
        // Erinnerungen folgen den eigenen Daten
        viewModelScope.launch {
            combine(periodsAll, settingsAll, me) { p, s, m -> Triple(p, s, m?.member?.id) }
                .debounce(1500)
                .collect { (p, s, mine) ->
                    if (mine != null) CycleReminders.reschedule(context, p.filter { it.ownerId == mine }.map { it.data }, s.firstOrNull { it.ownerId == mine }?.data)
                }
        }
    }

    init { watchReminders() }

    fun memberName(id: String?): String = members.value.firstOrNull { it.id == id }?.name ?: "Familie"
    fun member(id: String?): MemberDto? = members.value.firstOrNull { it.id == id }
    fun canUse(): Boolean = me.value?.permissions?.get(Module.CYCLE) == PermissionLevel.WRITE

    // ---------------- Ändern (nur eigene Daten) ----------------

    private fun ownPeriods() = periodsAll.value.filter { it.ownerId == myId }

    private fun replacePeriod(oldStart: String?, new: CyclePeriodData?) {
        val me = myId ?: return
        viewModelScope.launch {
            val deletes = if (oldStart != null && oldStart != new?.start) listOf(CyclePeriodData.idFor(me, oldStart)) else emptyList()
            val saves = new?.let { listOf(CyclePeriodData.idFor(me, it.start) to it) }.orEmpty()
            sync.saveMany(RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), saves, deletes)
        }
    }

    fun isPeriodDay(date: LocalDate): Boolean = view.value.periods.any { p ->
        Cycles.parse(p.start)?.let { s -> !date.isBefore(s) && ChronoUnit.DAYS.between(s, date) < p.days } == true
    }

    /** Tag als Periodentag an- oder abwählen (Kalender). */
    fun togglePeriodDay(date: LocalDate) {
        val periods = ownPeriods().map { it.data }
        val removed = Cycles.removePeriodDay(periods, date)
        if (removed != null) replacePeriod(removed.first, removed.second)
        else {
            val (old, new) = Cycles.addPeriodDay(periods, date, view.value.settings.let { s -> Cycles.stats(periods, s).avgPeriod })
            replacePeriod(old, new)
        }
    }

    /** „Periode hat begonnen“ (heute oder an einem anderen Tag). */
    fun startPeriod(date: LocalDate = LocalDate.now()) {
        if (isPeriodDay(date)) return
        val periods = ownPeriods().map { it.data }
        val (old, new) = Cycles.addPeriodDay(periods, date, Cycles.stats(periods, view.value.settings).avgPeriod)
        replacePeriod(old, new)
    }

    /** „Periode endet heute“: laufende Periode auf heute kürzen bzw. verlängern. */
    fun endPeriod(date: LocalDate = LocalDate.now()) {
        val p = ownPeriods().map { it.data }.mapNotNull { x -> Cycles.parse(x.start)?.let { it to x } }
            .filter { !it.first.isAfter(date) }.maxByOrNull { it.first } ?: return
        val days = ChronoUnit.DAYS.between(p.first, date).toInt() + 1
        if (days in 1..15) replacePeriod(p.second.start, p.second.copy(days = days))
    }

    /** Periode, zu der der Tag gehört – sonst die letzte davor (höchstens 40 Tage zurück). */
    fun periodNear(date: LocalDate): CyclePeriodData? {
        val list = view.value.periods.mapNotNull { p -> Cycles.parse(p.start)?.let { it to p } }
        list.firstOrNull { (s, p) -> !date.isBefore(s) && ChronoUnit.DAYS.between(s, date) < p.days }?.let { return it.second }
        return list.filter { !it.first.isAfter(date) && ChronoUnit.DAYS.between(it.first, date) <= 40 }.maxByOrNull { it.first }?.second
    }

    /** Neue Periode genau ab diesem Tag (verschiebt eine Periode, die kurz danach beginnt). */
    fun startPeriodOn(date: LocalDate) {
        if (isPeriodDay(date)) return
        startPeriod(date)
    }

    /** Beginn und Dauer einer Periode ändern. */
    fun editPeriod(oldStart: String, newStart: LocalDate, days: Int) =
        replacePeriod(oldStart, CyclePeriodData(newStart.toString(), days.coerceIn(1, 15), view.value.periods.firstOrNull { it.start == oldStart }?.source))

    fun deletePeriod(start: String) = replacePeriod(start, null)

    /** Nur die Notiz eines Tages ändern, der Rest des Tagebuchs bleibt. */
    fun saveNote(date: LocalDate, note: String) {
        val old = view.value.days[date.toString()] ?: CycleDayData(date.toString())
        saveDay(old.copy(note = note.trim().ifBlank { null }))
    }

    fun saveDay(day: CycleDayData) {
        val me = myId ?: return
        val id = CycleDayData.idFor(me, day.date)
        viewModelScope.launch {
            if (day.isEmpty) sync.delete(id) else sync.save(RecordTypes.CYCLE_DAY, CycleDayData.serializer(), day, id)
        }
        // Blutung eingetragen → zählt als Periodentag (Schmierblutung nicht)
        LocalDate.parse(day.date).let { d -> if (day.flow in 1..3 && !isPeriodDay(d)) togglePeriodDay(d) }
    }

    fun saveSettings(s: CycleSettingsData) {
        val me = myId ?: return
        viewModelScope.launch { sync.save(RecordTypes.CYCLE_SETTINGS, CycleSettingsData.serializer(), s, CycleSettingsData.idFor(me)) }
    }

    // ---------------- Import / Export ----------------

    data class ImportPreview(val result: Cycles.ImportResult, val newPeriods: List<CyclePeriodData>, val skipped: Int, val newDays: List<CycleDayData>)

    suspend fun readImport(uri: Uri): Result<ImportPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Datei konnte nicht gelesen werden.")
            require(bytes.size < 20_000_000) { "Die Datei ist zu groß." }
            val r = Cycles.import(bytes, name, view.value.settings.periodLength)
            require(r.periods.isNotEmpty() || r.days.isNotEmpty()) { "In der Datei wurden keine Perioden gefunden." }
            // Vorhandene Perioden behalten: importierte, die sich mit einer eigenen überschneiden (±2 Tage), überspringen
            val existing = ownPeriods().mapNotNull { p -> Cycles.parse(p.data.start)?.let { it to it.plusDays(p.data.days.toLong() - 1) } }
            val fresh = r.periods.filter { p ->
                val s = Cycles.parse(p.start) ?: return@filter false
                val e = s.plusDays(p.days.toLong() - 1)
                existing.none { (es, ee) -> !s.isAfter(ee.plusDays(2)) && !e.isBefore(es.minusDays(2)) }
            }
            val ownDays = daysAll.value.filter { it.ownerId == myId }.map { it.data.date }.toSet()
            ImportPreview(r, fresh, r.periods.size - fresh.size, r.days.filter { it.date !in ownDays })
        }
    }

    fun applyImport(p: ImportPreview) {
        val me = myId ?: return
        viewModelScope.launch {
            sync.saveMany(RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), p.newPeriods.map { CyclePeriodData.idFor(me, it.start) to it })
            if (p.newDays.isNotEmpty()) sync.saveMany(RecordTypes.CYCLE_DAY, CycleDayData.serializer(), p.newDays.map { CycleDayData.idFor(me, it.date) to it })
        }
    }

    /** CSV-Datei erzeugen und zum Teilen/Speichern anbieten. */
    fun exportIntent(): Intent {
        val v = view.value
        val dir = File(context.cacheDir, "files").apply { mkdirs() }
        val f = File(dir, "Periodenkalender-${LocalDate.now()}.csv")
        f.writeText("﻿" + Cycles.exportCsv(v.periods, v.days.values.toList()))
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Periodenkalender exportieren",
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Alle eigenen Zyklusdaten löschen (auch auf dem Server). */
    fun deleteAll() {
        val me = myId ?: return
        viewModelScope.launch {
            val ids = periodsAll.value.filter { it.ownerId == me }.map { it.id } + daysAll.value.filter { it.ownerId == me }.map { it.id } +
                settingsAll.value.filter { it.ownerId == me }.map { it.id }
            sync.saveMany(RecordTypes.CYCLE_PERIOD, CyclePeriodData.serializer(), emptyList(), ids)
        }
    }
}
