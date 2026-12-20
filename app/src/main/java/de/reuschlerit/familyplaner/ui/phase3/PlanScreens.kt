package de.reuschlerit.familyplaner.ui.phase3

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dFmt = DateTimeFormatter.ofPattern("EE, d. MMM", DE)
private val dyFmt = DateTimeFormatter.ofPattern("d. MMM yyyy", DE)
private fun String.day(): LocalDate? = runCatching { LocalDate.parse(this) }.getOrNull()

/** Datum wählen (Android-Dialog). */
@Composable
fun DateButton(date: LocalDate, label: String? = null, modifier: Modifier = Modifier, onPick: (LocalDate) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(modifier = modifier, onClick = {
        android.app.DatePickerDialog(context, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) { Text((label?.let { "$it: " } ?: "") + date.format(dyFmt)) }
}

@Composable
fun TimeButton(time: LocalTime, modifier: Modifier = Modifier, onPick: (LocalTime) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(modifier = modifier, onClick = {
        android.app.TimePickerDialog(context, { _, h, m -> onPick(LocalTime.of(h, m)) }, time.hour, time.minute, true).show()
    }) { Text(time.format(DateTimeFormatter.ofPattern("HH:mm"))) }
}

@Composable
private fun MemberChips(members: List<MemberDto>, selected: Set<String>, single: Boolean = false, onChange: (Set<String>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        members.forEach { m ->
            FilterChip(selected = m.id in selected, onClick = {
                onChange(if (single) setOf(m.id) else if (m.id in selected) selected - m.id else selected + m.id)
            }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) })
        }
    }
}

// ====================== Ferienplaner ======================

@Composable
fun HolidaysScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    val list by vm.holidays.collectAsStateWithLifecycle()
    val error by vm.holidayError.collectAsStateWithLifecycle()
    val plans by vm.carePlans.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadHolidays() }
    val today = LocalDate.now()
    var planFor by remember { mutableStateOf<Pair<HolidayDto?, Item<CarePlanData>?>?>(null) }
    var pickState by remember { mutableStateOf(false) }
    val sub = list?.subdivision ?: Holidays.subdivision(me?.family?.bundesland)
    val parentIds = members.filter { it.role == Role.PARENT }.map { it.id }.toSet()
    val upcoming = list?.holidays.orEmpty().filter { (it.end.day() ?: today) >= today }.sortedBy { it.start }

    SubScaffold("Ferien & Feiertage", nav, actions = {
        if (vm.isParent) TextButton(onClick = { pickState = true }) { Text(Holidays.stateName(sub)) }
    }, fab = {
        if (vm.canWrite(Module.HOLIDAYS)) FloatingActionButton(onClick = { planFor = null to null }) { Icon(Icons.Default.Add, "Betreuung eintragen") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("${Holidays.stateName(sub)} · " + when (list?.source) { "offline" -> "Feiertage offline berechnet (Ferien gerade nicht abrufbar)"; null -> "wird geladen …"; else -> "Quelle: OpenHolidays" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (list == null) ErrorText(error)
            }
            if (upcoming.isEmpty() && list != null) item { EmptyHint("Keine kommenden Ferien gefunden.") }
            items(upcoming, key = { it.type.name + it.start + it.name }) { h ->
                val start = h.start.day()!!; val end = h.end.day()!!
                val school = h.type == HolidayType.SCHOOL
                FpCard(onClick = if (school && vm.canWrite(Module.HOLIDAYS)) ({ planFor = h to null }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (school) "🏖️" else "🎌", fontSize = 24.sp)
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(h.name, fontWeight = FontWeight.SemiBold)
                            Text(if (start == end) start.format(dFmt) else "${start.format(dFmt)} – ${end.format(dFmt)}", style = MaterialTheme.typography.bodySmall)
                        }
                        val d = Countdowns.daysUntil(start, today)
                        Text(if (d <= 0) "jetzt" else "in $d T.", style = MaterialTheme.typography.labelMedium)
                    }
                    if (school) {
                        val inRange = plans.filter { p -> val f = p.data.from.day(); val t = p.data.to.day(); f != null && t != null && f <= end && t >= start }
                        inRange.sortedBy { it.data.from }.forEach { p ->
                            val who = p.data.personName ?: vm.member(p.data.memberId)?.name ?: "?"
                            Text("• ${p.data.from.day()?.format(DateTimeFormatter.ofPattern("d.M."))}–${p.data.to.day()?.format(DateTimeFormatter.ofPattern("d.M."))}: $who ${p.data.kind.label}" +
                                (p.data.note?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth().clickable(enabled = vm.canWrite(Module.HOLIDAYS)) { planFor = h to p }.padding(vertical = 2.dp))
                        }
                        val gaps = Holidays.uncoveredDays(h, plans.map { it.data }, list?.holidays.orEmpty().filter { it.type == HolidayType.PUBLIC }, parentIds)
                        if (gaps.isEmpty()) Text("✅ Alle Tage abgedeckt", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2E7D32))
                        else Text("⚠️ ${gaps.size} Tag(e) ohne Betreuung: " + gaps.take(6).joinToString { it.format(DateTimeFormatter.ofPattern("d.M.")) } + if (gaps.size > 6) " …" else "",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    planFor?.let { (h, item) ->
        CarePlanDialog(members, item?.data, h, onDismiss = { planFor = null }, onDelete = item?.let { i -> { vm.delete(i.id); planFor = null } }) { data ->
            vm.save(RecordTypes.CARE_PLAN, CarePlanData.serializer(), data, item?.id); planFor = null
        }
    }
    if (pickState) AlertDialog(
        onDismissRequest = { pickState = false },
        title = { Text("Bundesland") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(Holidays.states) { (code, name) ->
                    Text(name, Modifier.fillMaxWidth().clickable { pickState = false; vm.setState(code) {} }.padding(12.dp),
                        fontWeight = if (code == sub) FontWeight.Bold else null)
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickState = false }) { Text("Schließen") } },
    )
}

@Composable
private fun CarePlanDialog(members: List<MemberDto>, d: CarePlanData?, holiday: HolidayDto?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (CarePlanData) -> Unit) {
    var kind by remember { mutableStateOf(d?.kind ?: CareKind.CARE) }
    var from by remember { mutableStateOf(d?.from?.day() ?: holiday?.start?.day() ?: LocalDate.now()) }
    var to by remember { mutableStateOf(d?.to?.day() ?: holiday?.end?.day() ?: LocalDate.now()) }
    var memberId by remember { mutableStateOf(d?.memberId) }
    var person by remember { mutableStateOf(d?.personName ?: "") }
    var children by remember { mutableStateOf(d?.childIds?.toSet() ?: emptySet()) }
    var note by remember { mutableStateOf(d?.note ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(holiday?.name ?: "Betreuung / frei") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kind == CareKind.CARE, { kind = CareKind.CARE }, label = { Text("betreut") })
                    FilterChip(kind == CareKind.OFF, { kind = CareKind.OFF }, label = { Text("hat frei / Urlaub") })
                }
                Text("Wer?", style = MaterialTheme.typography.labelMedium)
                MemberChips(members.filter { it.role != Role.CHILD }, setOfNotNull(memberId), single = true) { memberId = it.firstOrNull(); person = "" }
                OutlinedTextField(person, { person = it.take(60); if (it.isNotBlank()) memberId = null }, label = { Text("… oder jemand anderes (z. B. Oma)") }, singleLine = true)
                DateButton(from, "Von") { from = it; if (to < it) to = it }
                DateButton(to, "Bis") { to = if (it < from) from else it }
                if (kind == CareKind.CARE) {
                    Text("Welche Kinder? (keins gewählt = alle)", style = MaterialTheme.typography.labelMedium)
                    MemberChips(members.filter { it.role == Role.CHILD }, children) { children = it }
                }
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("Notiz") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = memberId != null || person.isNotBlank(), onClick = {
                onSave(CarePlanData(from.toString(), to.toString(), kind, memberId, person.trim().ifBlank { null }, if (kind == CareKind.CARE) children.toList() else emptyList(), note.trim().ifBlank { null }))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

// ====================== Urlaubsplaner ======================

@Composable
fun TripsScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val (past, coming) = trips.partition { (it.data.to.day() ?: today) < today }
    SubScaffold("Urlaub", nav, fab = { if (vm.canWrite(Module.TRIPS)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neue Reise") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (trips.isEmpty()) item { EmptyHint("Noch keine Reise geplant.") }
            items(coming.sortedBy { it.data.from } + past.sortedByDescending { it.data.from }, key = { it.id }) { t ->
                val from = t.data.from.day()!!
                FpCard(onClick = { nav.navigate("trip/${t.id}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🧳", fontSize = 28.sp)
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(t.data.title, fontWeight = FontWeight.SemiBold)
                            Text("${t.data.destination} · ${from.format(dFmt)} – ${t.data.to.day()?.format(dFmt)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (t in coming) Text(Countdowns.label(from, today, vm.isChild), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    if (creating) TripDialog(vm, null, onDismiss = { creating = false }) { data -> vm.save(RecordTypes.TRIP, TripData.serializer(), data) { nav.navigate("trip/$it") }; creating = false }
}

@Composable
private fun TripDialog(vm: Phase3ViewModel, d: TripData?, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (TripData) -> Unit) {
    val members by vm.members.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(d?.title ?: "") }
    var dest by remember { mutableStateOf(d?.destination ?: "") }
    var lat by remember { mutableStateOf(d?.lat) }
    var lon by remember { mutableStateOf(d?.lon) }
    var places by remember { mutableStateOf<List<GeoPlace>>(emptyList()) }
    var from by remember { mutableStateOf(d?.from?.day() ?: LocalDate.now().plusDays(14)) }
    var to by remember { mutableStateOf(d?.to?.day() ?: LocalDate.now().plusDays(21)) }
    var who by remember { mutableStateOf(d?.memberIds?.toSet() ?: members.map { it.id }.toSet()) }
    var budget by remember { mutableStateOf(d?.budgetCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var notes by remember { mutableStateOf(d?.notes ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neue Reise" else "Reise bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(80) }, label = { Text("Titel (z. B. Sommerurlaub)") }, singleLine = true)
                OutlinedTextField(dest, { dest = it.take(100); lat = null; lon = null }, label = { Text("Wohin?") }, singleLine = true,
                    trailingIcon = { IconButton(onClick = { scope.launch { places = runCatching { vm.api.geocode(dest) }.getOrDefault(emptyList()) } }) { Icon(Icons.Default.Search, "Ort suchen") } })
                if (lat != null) Text("📍 Ort gefunden – Wetter wird angezeigt", style = MaterialTheme.typography.labelSmall)
                places.take(5).forEach { p ->
                    Text(listOfNotNull(p.name, p.region, p.country).joinToString(", "), style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().clickable { lat = p.latitude; lon = p.longitude; dest = p.name; places = emptyList() }.padding(6.dp))
                }
                DateButton(from, "Von") { from = it; if (to < it) to = it }
                DateButton(to, "Bis") { to = if (it < from) from else it }
                Text("Wer fährt mit?", style = MaterialTheme.typography.labelMedium)
                MemberChips(members, who) { who = it }
                OutlinedTextField(budget, { budget = it.take(10) }, label = { Text("Budget in € (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text("Notizen (Unterkunft, Anreise …)") })
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && dest.isNotBlank(), onClick = {
                onSave((d ?: TripData(title, dest, from = from.toString(), to = to.toString())).copy(title = title.trim(), destination = dest.trim(), lat = lat, lon = lon,
                    from = from.toString(), to = to.toString(), memberIds = who.toList(), budgetCents = Money.parse(budget)?.takeIf { it > 0 }, notes = notes.trim().ifBlank { null }))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
fun TripScreen(nav: NavHostController, tripId: String, vm: Phase3ViewModel = hiltViewModel()) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val trip = trips.firstOrNull { it.id == tripId }
    val packs by vm.packItems.collectAsStateWithLifecycle()
    val expenses by vm.tripExpenses.collectAsStateWithLifecycle()
    val docs by vm.tripDocs.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    if (trip == null) { SubScaffold("Reise", nav) { pad -> Box(Modifier.padding(pad)) { EmptyHint("Reise nicht gefunden.") } }; return }
    val t = trip.data
    val canWrite = vm.canWrite(Module.TRIPS)
    SubScaffold(t.title, nav, actions = { if (canWrite) IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, "Bearbeiten") } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Packliste") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Infos") })
                Tab(tab == 2, { tab = 2 }, text = { Text("Budget") })
                Tab(tab == 3, { tab = 3 }, text = { Text("Dokumente") })
            }
            when (tab) {
                0 -> PackTab(vm, trip, packs.filter { it.data.tripId == tripId }, members)
                1 -> TripInfo(vm, trip)
                2 -> TripBudget(vm, trip, expenses.filter { it.data.tripId == tripId }, canWrite)
                else -> TripDocs(vm, trip, docs.filter { it.data.tripId == tripId }, canWrite)
            }
        }
    }
    if (editing) TripDialog(vm, t, onDismiss = { editing = false }, onDelete = { vm.delete(tripId); editing = false; nav.popBackStack() }) { data ->
        vm.save(RecordTypes.TRIP, TripData.serializer(), data, tripId); editing = false
    }
}

@Composable
private fun PackTab(vm: Phase3ViewModel, trip: Item<TripData>, items: List<Item<PackItemData>>, members: List<MemberDto>) {
    val travellers = members.filter { trip.data.memberIds.isEmpty() || it.id in trip.data.memberIds }
    var person by rememberSaveable { mutableStateOf(vm.myId) }
    var text by remember { mutableStateOf("") }
    val canEdit = vm.canWrite(Module.TRIPS) || person == vm.myId
    val mine = items.filter { it.data.memberId == person }.sortedWith(compareBy({ it.data.packed }, { it.data.text.lowercase() }))
    val summer = (trip.data.from.day()?.monthValue ?: 7) in 4..9
    val isChild = members.firstOrNull { it.id == person }?.role == Role.CHILD
    val big = vm.isChild
    fun add(t: String, emoji: String? = null) {
        if (t.isBlank()) return
        vm.save(RecordTypes.PACK_ITEM, PackItemData.serializer(), PackItemData(trip.id, person, t.trim(), emoji = emoji ?: Packing.emojiFor(t)))
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                travellers.forEach { m ->
                    val list = items.filter { it.data.memberId == m.id }
                    FilterChip(person == m.id, { person = m.id }, label = { Text("${m.name} ${list.count { it.data.packed }}/${list.size}") }, leadingIcon = { MemberAvatar(m, 20.dp) })
                }
                FilterChip(person == null, { person = null }, label = { Text("Gemeinsam") })
            }
        }
        if (canEdit) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it.take(80) }, placeholder = { Text("Hinzufügen …") }, singleLine = true, modifier = Modifier.weight(1f))
                IconButton(onClick = { add(text); text = "" }) { Icon(Icons.Default.Add, "Hinzufügen") }
            }
        }
        if (mine.isEmpty() && canEdit) item {
            Text("Vorschläge:", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Packing.suggestions(isChild, summer).forEach { (s, e) -> AssistChip(onClick = { add(s, e) }, label = { Text("$e $s") }) }
            }
            TextButton(onClick = { Packing.suggestions(isChild, summer).forEach { (s, e) -> add(s, e) } }) { Text("Alle Vorschläge übernehmen") }
        }
        items(mine, key = { it.id }) { p ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = canEdit) {
                vm.save(RecordTypes.PACK_ITEM, PackItemData.serializer(), p.data.copy(packed = !p.data.packed), p.id)
            }.padding(vertical = if (big) 10.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(p.data.packed, null)
                Text(p.data.emoji ?: "", fontSize = if (big) 30.sp else 20.sp)
                Text(p.data.text, Modifier.padding(start = 8.dp).weight(1f), fontSize = if (big) 22.sp else 16.sp,
                    color = if (p.data.packed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (canEdit) IconButton(onClick = { vm.delete(p.id) }) { Icon(Icons.Default.Close, "Entfernen") }
            }
        }
    }
}

@Composable
private fun TripInfo(vm: Phase3ViewModel, trip: Item<TripData>) {
    val t = trip.data
    var weather by remember { mutableStateOf<WeatherResponse?>(null) }
    LaunchedEffect(t.lat, t.lon) {
        if (t.lat != null && t.lon != null && vm.canSee(Module.WEATHER)) weather = runCatching { vm.api.weatherAt(t.lat!!, t.lon!!, t.destination) }.getOrNull()
    }
    val from = t.from.day()!!
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("📍 ${t.destination}", style = MaterialTheme.typography.titleMedium)
        Text("${from.format(dyFmt)} – ${t.to.day()?.format(dyFmt)}")
        Text(Countdowns.label(from, LocalDate.now(), vm.isChild), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text("Mit: " + t.memberIds.mapNotNull { vm.member(it)?.name }.joinToString().ifBlank { "alle" })
        weather?.let { w ->
            FpCard {
                Text("Wetter in ${w.placeName}", fontWeight = FontWeight.SemiBold)
                Text("${weatherEmoji(w.currentCode)} ${w.currentTemp.toInt()}° · ${w.description}")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    w.days.take(7).forEach { d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EE", DE)), style = MaterialTheme.typography.labelSmall)
                            Text(weatherEmoji(d.code), fontSize = 22.sp)
                            Text("${d.maxTemp.toInt()}°/${d.minTemp.toInt()}°", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        t.notes?.let { FpCard { Text(it) } }
    }
}

@Composable
private fun TripBudget(vm: Phase3ViewModel, trip: Item<TripData>, expenses: List<Item<TripExpenseData>>, canWrite: Boolean) {
    var text by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    val spent = expenses.sumOf { it.data.amountCents }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            FpCard {
                Text("Ausgegeben: ${Money.format(spent)}" + (trip.data.budgetCents?.let { " von ${Money.format(it)}" } ?: ""), fontWeight = FontWeight.SemiBold)
                trip.data.budgetCents?.let { b ->
                    val p = (spent.toFloat() / b).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(top = 6.dp), color = if (p >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text("Noch übrig: ${Money.format(b - spent)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (canWrite) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it.take(80) }, placeholder = { Text("Wofür?") }, singleLine = true, modifier = Modifier.weight(1.4f))
                OutlinedTextField(amount, { amount = it.take(10) }, placeholder = { Text("€") }, singleLine = true, modifier = Modifier.weight(0.8f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                IconButton(onClick = {
                    val c = Money.parse(amount)?.let { Math.abs(it) }
                    if (c != null && c > 0 && text.isNotBlank()) {
                        vm.save(RecordTypes.TRIP_EXPENSE, TripExpenseData.serializer(), TripExpenseData(trip.id, c, text.trim(), LocalDate.now().toString(), vm.myId)); text = ""; amount = ""
                    }
                }) { Icon(Icons.Default.Add, "Ausgabe hinzufügen") }
            }
        }
        items(expenses.sortedByDescending { it.data.date }, key = { it.id }) { e ->
            ListItem(headlineContent = { Text(e.data.text) }, supportingContent = { Text(listOfNotNull(e.data.date.day()?.format(dFmt), vm.member(e.data.paidBy)?.name).joinToString(" · ")) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Money.format(e.data.amountCents))
                        if (canWrite) IconButton(onClick = { vm.delete(e.id) }) { Icon(Icons.Default.Close, "Löschen") }
                    }
                })
        }
    }
}

@Composable
private fun TripDocs(vm: Phase3ViewModel, trip: Item<TripData>, docs: List<Item<TripDocData>>, canWrite: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            vm.uploadDocument(uri).onSuccess { (id, name) ->
                vm.save(RecordTypes.TRIP_DOC, TripDocData.serializer(), TripDocData(trip.id, name, id, context.contentResolver.getType(uri) ?: "application/pdf"))
            }.onFailure { error = it.message }
            busy = false
        }
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Buchungen, Tickets, Versicherung – als PDF oder Foto.", style = MaterialTheme.typography.bodySmall) }
        if (canWrite) item { OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf", "image/*")) }, enabled = !busy) { Icon(Icons.Default.UploadFile, null); Text(" Dokument hinzufügen") } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item { ErrorText(error) }
        items(docs, key = { it.id }) { d ->
            ListItem(modifier = Modifier.clickable { vm.openDocument(context, d.data.mediaId, d.data.title) { error = it } },
                leadingContent = { Icon(if (d.data.mime.startsWith("image")) Icons.Default.Image else Icons.Default.PictureAsPdf, null) },
                headlineContent = { Text(d.data.title) },
                trailingContent = { if (canWrite) IconButton(onClick = { vm.delete(d.id) }) { Icon(Icons.Default.Delete, "Löschen") } })
        }
    }
}

// ====================== Medikamente & Arzttermine ======================

@Composable
fun MedicationScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    val meds by vm.medications.collectAsStateWithLifecycle()
    val intakes by vm.intakes.collectAsStateWithLifecycle()
    val appts by vm.appointments.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editMed by remember { mutableStateOf<Pair<Boolean, Item<MedicationData>?>>(false to null) }
    var editAppt by remember { mutableStateOf<Pair<Boolean, Item<AppointmentData>?>>(false to null) }
    var prefill by remember { mutableStateOf<AppointmentData?>(null) }
    val canWrite = vm.canWrite(Module.MEDICATION)
    val today = LocalDate.now()
    val now = LocalTime.now()
    SubScaffold("Medikamente & Termine", nav, fab = {
        if (canWrite) FloatingActionButton(onClick = { if (tab == 2) editAppt = true to null else editMed = true to null }) { Icon(Icons.Default.Add, "Neu") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Heute") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Medikamente") })
                Tab(tab == 2, { tab = 2 }, text = { Text("Termine") })
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    0 -> {
                        val active = meds.filter { Medications.activeOn(it.data, today) }
                        if (active.isEmpty()) item { EmptyHint("Heute keine Medikamente. 🎉") }
                        items(active.sortedBy { vm.member(it.data.memberId)?.name }, key = { it.id }) { m ->
                            FpCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    MemberAvatar(vm.member(m.data.memberId), 32.dp)
                                    Column(Modifier.padding(start = 8.dp)) {
                                        Text("💊 ${m.data.name}", fontWeight = FontWeight.SemiBold)
                                        Text(listOfNotNull(vm.member(m.data.memberId)?.name, m.data.dose.ifBlank { null }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                m.data.times.sorted().forEach { time ->
                                    val taken = intakes.firstOrNull { it.id == MedIntakeData.idFor(m.id, today.toString(), time) }
                                    val t = LocalTime.parse(time)
                                    val mayTick = m.data.memberId == vm.myId || vm.isParent
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = mayTick) { vm.takeMedication(m.id, m.data, today, time, taken == null) }
                                        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(taken != null, null, enabled = mayTick)
                                        Text(time, fontWeight = FontWeight.Medium, modifier = Modifier.width(56.dp))
                                        Text(when {
                                            taken != null -> "✅ genommen" + (vm.member(taken.data.takenBy)?.let { if (it.id != m.data.memberId) " (abgehakt von ${it.name})" else "" } ?: "") +
                                                " um " + Instant.ofEpochMilli(taken.data.takenAt).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                                            now.isAfter(t.plusMinutes(30)) -> "⚠️ noch nicht genommen"
                                            now.isAfter(t) -> "⏰ jetzt fällig"
                                            else -> "später"
                                        }, style = MaterialTheme.typography.bodySmall,
                                            color = if (taken == null && now.isAfter(t.plusMinutes(30))) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                        val soon = appts.filter { !it.data.done && it.data.at in System.currentTimeMillis()..(System.currentTimeMillis() + 7 * 86_400_000L) }
                        if (soon.isNotEmpty()) item { SectionTitle("Termine diese Woche") }
                        items(soon.sortedBy { it.data.at }, key = { "a" + it.id }) { a -> AppointmentRow(vm, a) { if (canWrite) editAppt = true to a } }
                    }
                    1 -> {
                        if (meds.isEmpty()) item { EmptyHint("Keine Medikamente eingetragen.") }
                        items(meds.sortedWith(compareBy({ !it.data.active }, { it.data.name })), key = { it.id }) { m ->
                            ListItem(modifier = Modifier.clickable(enabled = canWrite) { editMed = true to m },
                                leadingContent = { MemberAvatar(vm.member(m.data.memberId), 36.dp) },
                                headlineContent = { Text("${m.data.name} ${m.data.dose}") },
                                supportingContent = {
                                    Text(m.data.times.sorted().joinToString() + " Uhr · " + (m.data.from.day()?.format(DateTimeFormatter.ofPattern("d.M.")) ?: "") +
                                        (m.data.to?.day()?.let { " bis ${it.format(DateTimeFormatter.ofPattern("d.M."))}" } ?: " dauerhaft") + if (!m.data.active) " · pausiert" else "")
                                })
                        }
                    }
                    else -> {
                        val (open, done) = appts.partition { !it.data.done && it.data.at > System.currentTimeMillis() - 3_600_000 }
                        // U-Untersuchungen für Kinder mit Geburtsjahr
                        val dues = members.filter { it.role == Role.CHILD }.flatMap { c ->
                            val b = Birthdays.parse(c.birthday)
                            if (b?.year == null) emptyList() else Medications.upcomingCheckups(LocalDate.of(b.year!!, b.month, b.day), today)
                                .filter { due -> appts.none { a -> a.data.memberId == c.id && a.data.kind == AppointmentKind.CHECKUP && a.data.title.startsWith(due.name) } }
                                .map { c to it }
                        }
                        if (dues.isNotEmpty()) item { SectionTitle("Fällige Vorsorge (U-Untersuchungen)") }
                        items(dues, key = { "u" + it.first.id + it.second.name }) { (c, due) ->
                            FpCard(onClick = if (canWrite) ({
                                prefill = AppointmentData(c.id, AppointmentKind.CHECKUP, due.name, due.from.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                                editAppt = true to null
                            }) else null) {
                                Text("📋 ${due.name} für ${c.name}", fontWeight = FontWeight.SemiBold)
                                Text("Zeitraum: ${due.from.format(dyFmt)} – ${due.to.format(dyFmt)}" + if (canWrite) " · Tippen für Termin" else "", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        item { SectionTitle("Kommende Termine") }
                        if (open.isEmpty()) item { EmptyHint("Keine Termine.") }
                        items(open.sortedBy { it.data.at }, key = { it.id }) { a -> AppointmentRow(vm, a) { if (canWrite) editAppt = true to a } }
                        if (done.isNotEmpty()) item { SectionTitle("Vergangen / erledigt") }
                        items(done.sortedByDescending { it.data.at }.take(30), key = { "d" + it.id }) { a -> AppointmentRow(vm, a) { if (canWrite) editAppt = true to a } }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
    if (editMed.first) MedicationDialog(vm, members, editMed.second?.data, onDismiss = { editMed = false to null },
        onDelete = editMed.second?.let { m -> { vm.delete(m.id); editMed = false to null } }) { d ->
        vm.save(RecordTypes.MEDICATION, MedicationData.serializer(), d, editMed.second?.id); editMed = false to null
    }
    if (editAppt.first) AppointmentDialog(vm, members, editAppt.second?.data ?: prefill, onDismiss = { editAppt = false to null; prefill = null },
        onDelete = editAppt.second?.let { a -> { vm.delete(a.id); editAppt = false to null } }) { d ->
        vm.save(RecordTypes.APPOINTMENT, AppointmentData.serializer(), d, editAppt.second?.id); editAppt = false to null; prefill = null
    }
}

@Composable
private fun AppointmentRow(vm: Phase3ViewModel, a: Item<AppointmentData>, onClick: () -> Unit) {
    val at = Instant.ofEpochMilli(a.data.at).atZone(ZoneId.systemDefault()).toLocalDateTime()
    ListItem(modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Text(a.data.kind.emoji, fontSize = 26.sp) },
        headlineContent = { Text(a.data.title + if (a.data.done) " ✓" else "") },
        supportingContent = {
            Text(listOfNotNull(at.format(DateTimeFormatter.ofPattern("EE, d. MMM, HH:mm", DE)), vm.member(a.data.memberId)?.name, a.data.doctor, a.data.location).joinToString(" · "))
        })
}

@Composable
private fun MedicationDialog(vm: Phase3ViewModel, members: List<MemberDto>, d: MedicationData?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (MedicationData) -> Unit) {
    val allowed = if (vm.isParent) members else members.filter { it.id == vm.myId }
    var memberId by remember { mutableStateOf(d?.memberId ?: allowed.firstOrNull { it.role == Role.CHILD }?.id ?: vm.myId) }
    var name by remember { mutableStateOf(d?.name ?: "") }
    var dose by remember { mutableStateOf(d?.dose ?: "") }
    var times by remember { mutableStateOf(d?.times?.map { LocalTime.parse(it) } ?: listOf(LocalTime.of(8, 0))) }
    var from by remember { mutableStateOf(d?.from?.day() ?: LocalDate.now()) }
    var until by remember { mutableStateOf(d?.to?.day()) }
    var notes by remember { mutableStateOf(d?.notes ?: "") }
    var active by remember { mutableStateOf(d?.active ?: true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neues Medikament" else "Medikament") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MemberChips(allowed, setOfNotNull(memberId), single = true) { memberId = it.firstOrNull() }
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(dose, { dose = it.take(60) }, label = { Text("Dosis (z. B. 5 ml, 1 Tablette)") }, singleLine = true)
                Text("Uhrzeiten", style = MaterialTheme.typography.labelMedium)
                times.forEachIndexed { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TimeButton(t) { n -> times = times.toMutableList().also { it[i] = n } }
                        if (times.size > 1) IconButton(onClick = { times = times.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Default.Close, "Entfernen") }
                    }
                }
                if (times.size < 8) TextButton(onClick = { times = times + LocalTime.of(20, 0) }) { Text("+ Uhrzeit") }
                DateButton(from, "Ab") { from = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Begrenzt", Modifier.weight(1f)); Switch(until != null, { until = if (it) from.plusDays(6) else null })
                }
                until?.let { u -> DateButton(u, "Bis einschließlich") { until = if (it < from) from else it } }
                OutlinedTextField(notes, { notes = it.take(500) }, label = { Text("Hinweise (z. B. zum Essen)") })
                if (d != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktiv (Erinnerungen)", Modifier.weight(1f)); Switch(active, { active = it }) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && memberId != null, onClick = {
                onSave(MedicationData(memberId!!, name.trim(), dose.trim(), times.map { it.format(DateTimeFormatter.ofPattern("HH:mm")) }.distinct().sorted(),
                    from.toString(), until?.toString(), notes.trim().ifBlank { null }, active))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
private fun AppointmentDialog(vm: Phase3ViewModel, members: List<MemberDto>, d: AppointmentData?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (AppointmentData) -> Unit) {
    val allowed = if (vm.isParent) members else members.filter { it.id == vm.myId }
    val start = d?.at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() } ?: LocalDate.now().plusDays(1).atTime(9, 0)
    var memberId by remember { mutableStateOf(d?.memberId ?: vm.myId) }
    var kind by remember { mutableStateOf(d?.kind ?: AppointmentKind.DOCTOR) }
    var title by remember { mutableStateOf(d?.title ?: "") }
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var time by remember { mutableStateOf(start.toLocalTime()) }
    var doctor by remember { mutableStateOf(d?.doctor ?: "") }
    var location by remember { mutableStateOf(d?.location ?: "") }
    var note by remember { mutableStateOf(d?.note ?: "") }
    var done by remember { mutableStateOf(d?.done ?: false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) "Neuer Termin" else "Termin") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MemberChips(allowed, setOfNotNull(memberId), single = true) { memberId = it.firstOrNull() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppointmentKind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text("${k.emoji} ${k.label}") }) }
                }
                OutlinedTextField(title, { title = it.take(100) }, label = { Text("Titel (z. B. U9, Tetanus-Impfung)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { DateButton(date) { date = it }; TimeButton(time) { time = it } }
                OutlinedTextField(doctor, { doctor = it.take(100) }, label = { Text("Arzt / Praxis") }, singleLine = true)
                OutlinedTextField(location, { location = it.take(200) }, label = { Text("Adresse") }, singleLine = true)
                OutlinedTextField(note, { note = it.take(500) }, label = { Text("Notiz (z. B. Impfpass mitnehmen)") })
                if (onDelete != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("Erledigt", Modifier.weight(1f)); Switch(done, { done = it }) }
                Text("Erinnerung am Vorabend und 2 Stunden vorher.", style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && memberId != null, onClick = {
                onSave(AppointmentData(memberId!!, kind, title.trim(), LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    doctor.trim().ifBlank { null }, location.trim().ifBlank { null }, note.trim().ifBlank { null }, done))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

// ====================== Countdowns ======================

@Composable
fun CountdownsScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    vm.countdowns.collectAsStateWithLifecycle(); vm.holidays.collectAsStateWithLifecycle(); vm.trips.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadHolidays() }
    val today = LocalDate.now()
    val all = vm.allCountdowns(today)
    var editing by remember { mutableStateOf<Pair<Boolean, Item<CountdownData>?>>(false to null) }
    val own by vm.countdowns.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SubScaffold("Countdowns", nav, fab = { if (vm.canWrite(Module.COUNTDOWNS)) FloatingActionButton(onClick = { editing = true to null }) { Icon(Icons.Default.Add, "Neuer Countdown") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (all.isEmpty()) item { EmptyHint("Noch nichts, worauf ihr wartet.") }
            items(all, key = { it.id ?: (it.title + it.date) }) { c ->
                FpCard(onClick = c.id?.let { id -> { own.firstOrNull { it.id == id }?.let { if (vm.canWrite(Module.COUNTDOWNS)) editing = true to it } } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, fontSize = 34.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(c.title, fontWeight = FontWeight.SemiBold)
                            Text(c.date.format(dyFmt) + if (c.auto) " · automatisch" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(Countdowns.label(c.date, today, vm.isChild), Modifier.padding(start = 8.dp), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.End)
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (editing.first) CountdownDialog(editing.second?.data, onDismiss = { editing = false to null }, onDelete = editing.second?.let { e -> { vm.delete(e.id); editing = false to null } }) { d ->
        vm.save(RecordTypes.COUNTDOWN, CountdownData.serializer(), d, editing.second?.id); editing = false to null
        de.reuschlerit.familyplaner.widgets.FamilyWidgets.refreshSoon(nav.context, scope)
    }
}

private val countdownEmojis = listOf("🎉", "🎄", "🏖️", "✈️", "🎂", "🎁", "🎢", "⚽", "🎓", "🐣", "🎃", "🦄")

@Composable
private fun CountdownDialog(d: CountdownData?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (CountdownData) -> Unit) {
    var title by remember { mutableStateOf(d?.title ?: "") }
    var date by remember { mutableStateOf(d?.date?.day() ?: LocalDate.now().plusDays(30)) }
    var emoji by remember { mutableStateOf(d?.emoji ?: "🎉") }
    var home by remember { mutableStateOf(d?.showOnHome ?: true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neuer Countdown" else "Countdown") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(60) }, label = { Text("Worauf freut ihr euch?") }, singleLine = true)
                DateButton(date) { date = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    countdownEmojis.forEach { e ->
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { emoji = e },
                            contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Auf der Startseite zeigen", Modifier.weight(1f)); Switch(home, { home = it }) }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { onSave(CountdownData(title.trim(), date.toString(), emoji, d?.mediaId, home)) }) { Text("Speichern") } },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

/** Karte für die Startseite (Erwachsene und Kinder). */
@Composable
fun CountdownHomeCard(nav: NavHostController, big: Boolean = false, bare: Boolean = false, vm: Phase3ViewModel = hiltViewModel()) {
    vm.countdowns.collectAsStateWithLifecycle(); vm.holidays.collectAsStateWithLifecycle(); vm.trips.collectAsStateWithLifecycle(); vm.members.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (vm.holidays.value == null) vm.loadHolidays() }
    if (!vm.canSee(Module.COUNTDOWNS)) return
    val today = LocalDate.now()
    val hidden = vm.countdowns.value.filter { !it.data.showOnHome }.map { it.id }.toSet()
    val next = vm.allCountdowns(today).filter { it.id !in hidden && Countdowns.daysUntil(it.date, today) in 0..120 }.take(if (big) 2 else 3)
    if (next.isEmpty()) {
        if (bare) Text("Gerade nichts in Sicht.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val body: @Composable ColumnScope.() -> Unit = {
        if (!bare) Text("⏳ Countdowns", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        next.forEach { c ->
            if (big) {
                // Kinder: Titel über die ganze Breite, Restzeit darunter – beides vollständig lesbar
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.emoji, fontSize = 34.sp)
                    Column(Modifier.padding(start = 10.dp).weight(1f)) {
                        de.reuschlerit.familyplaner.ui.components.AutoSizeText(c.title, fontSize = 20.sp, minSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        de.reuschlerit.familyplaner.ui.components.AutoSizeText(Countdowns.label(c.date, today, vm.isChild), fontSize = 18.sp, minSize = 13.sp,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.emoji, fontSize = 22.sp)
                de.reuschlerit.familyplaner.ui.components.AutoSizeText(c.title, Modifier.padding(start = 8.dp).weight(1f), fontSize = 15.sp, minSize = 12.sp)
                Text(Countdowns.label(c.date, today, vm.isChild), Modifier.padding(start = 8.dp), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (bare) Column(content = body) else FpCard(onClick = { nav.navigate("countdowns") }, content = body)
}

/** Im Kalender: Ferien/Feiertage, Arzttermine, Reisen und Countdowns des gewählten Tages. */
@Composable
fun DayExtras(day: LocalDate, nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    val list by vm.holidays.collectAsStateWithLifecycle()
    val appts by vm.appointments.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (vm.holidays.value == null) vm.loadHolidays() }
    val hol = if (vm.canSee(Module.HOLIDAYS) || vm.canSee(Module.COUNTDOWNS)) Holidays.on(list?.holidays.orEmpty(), day) else emptyList()
    val zone = ZoneId.systemDefault()
    val dayAppts = appts.filter { Instant.ofEpochMilli(it.data.at).atZone(zone).toLocalDate() == day }.sortedBy { it.data.at }
    val dayTrips = if (vm.canSee(Module.TRIPS)) trips.filter { t -> val f = t.data.from.day(); val e = t.data.to.day(); f != null && e != null && day >= f && day <= e } else emptyList()
    if (hol.isEmpty() && dayAppts.isEmpty() && dayTrips.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        hol.forEach { h ->
            Text((if (h.type == HolidayType.SCHOOL) "🏖️ " else "🎌 ") + h.name, Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.tertiaryContainer).clickable { nav.navigate("holidays") }.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        dayTrips.forEach { t ->
            Text("🧳 ${t.data.title} (${t.data.destination})", Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer).clickable { nav.navigate("trip/${t.id}") }.padding(8.dp))
        }
        dayAppts.forEach { a ->
            Text("${a.data.kind.emoji} " + Instant.ofEpochMilli(a.data.at).atZone(zone).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")) +
                " ${a.data.title} · ${vm.member(a.data.memberId)?.name ?: ""}", Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)).clickable { nav.navigate("medication") }.padding(8.dp))
        }
    }
}
