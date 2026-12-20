package de.reuschlerit.familyplaner.ui.extras

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.*
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.phase3.DateButton
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private val dateFmt = DateTimeFormatter.ofPattern("d. MMM yyyy", DE)
private val dayFmt = DateTimeFormatter.ofPattern("EE, d. MMM", DE)
private fun String.day(): LocalDate? = runCatching { LocalDate.parse(this) }.getOrNull()

@HiltViewModel
class ExtrasViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
    val api: ApiClient,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private fun <T> flow(type: String, ser: KSerializer<T>) = sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val subscriptions = flow(RecordTypes.SUBSCRIPTION, SubscriptionData.serializer())
    val sizes = flow(RecordTypes.SIZE_PROFILE, SizeProfileData.serializer())
    val memories = flow(RecordTypes.MEMORY, MemoryData.serializer())
    val polls = flow(RecordTypes.POLL, FamilyPollData.serializer())
    val wasteSettings = flow(RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer())
    val pickups = flow(RecordTypes.WASTE_PICKUP, WastePickupData.serializer())
    val smartDevices = flow(RecordTypes.SMART_DEVICE, SmartDeviceData.serializer())

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT
    fun level(m: Module) = me.value?.permissions?.get(m) ?: PermissionLevel.NONE
    fun canWrite(m: Module) = level(m) == PermissionLevel.WRITE
    fun canSee(m: Module) = level(m) != PermissionLevel.NONE
    fun member(id: String?) = members.value.firstOrNull { it.id == id }
    val people: List<MemberDto> get() = members.value.filter { it.role != Role.DEVICE }

    fun <T> save(type: String, ser: KSerializer<T>, data: T, id: String? = null, msg: String? = null) = viewModelScope.launch {
        if (id == null) sync.save(type, ser, data) else sync.save(type, ser, data, id)
        msg?.let { Feedback.show(it) }
    }
    fun delete(id: String, msg: String = "Gelöscht") = viewModelScope.launch { sync.delete(id); Feedback.show(msg) }
    fun refresh() = viewModelScope.launch { runCatching { sync.sync() } }

    suspend fun upload(bytes: ByteArray, mime: String): Result<String> = runCatching { api.uploadMedia(bytes, mime).id }

    // Smart-Home
    private val _smart = MutableStateFlow<SmartHomeStatus?>(null)
    val smart: StateFlow<SmartHomeStatus?> = _smart.asStateFlow()
    private val _smartError = MutableStateFlow<String?>(null)
    val smartError: StateFlow<String?> = _smartError.asStateFlow()
    fun loadSmart() = viewModelScope.launch {
        runCatching { api.smartHome() }.onSuccess { _smart.value = it; _smartError.value = null }.onFailure { _smartError.value = it.message }
    }
    fun switch(entityId: String, action: String, onDone: (Boolean) -> Unit = {}) = viewModelScope.launch {
        runCatching { api.smartSwitch(entityId, action) }
            .also { onDone(it.isSuccess) }
            .onSuccess { r -> _smart.value = _smart.value?.let { s -> s.copy(devices = s.devices.map { if (it.entityId == entityId) it.copy(state = r.state, power = r.power ?: it.power) else it }) } }
            .onFailure { Feedback.show(it.message ?: "Schalten fehlgeschlagen") }
    }

    fun wasteRefresh(place: String? = null) = viewModelScope.launch {
        runCatching { api.wasteRefresh(place) }.onSuccess { Feedback.show("${it.count} Abholtermine geladen ✓"); refresh() }.onFailure { Feedback.show(it.message ?: "Fehler") }
    }
    fun wasteImport(text: String, place: String? = null) = viewModelScope.launch {
        runCatching { api.wasteImport(text, place) }.onSuccess { Feedback.show("${it.count} Abholtermine übernommen ✓"); refresh() }.onFailure { Feedback.show(it.message ?: "Fehler") }
    }
}

// =====================================================================================
// Abos & Verträge
// =====================================================================================

@Composable
fun SubscriptionsScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel()) {
    val list by vm.subscriptions.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<Boolean, Item<SubscriptionData>?>>(false to null) }
    val today = LocalDate.now()
    val sorted = list.sortedWith(compareBy({ it.data.cancelledTo != null }, { Subscriptions.nextTerm(it.data, today)?.cancelBy ?: LocalDate.MAX }))
    de.reuschlerit.familyplaner.ui.phase3.SecureScreen()
    SubScaffold("Abos & Verträge", nav, fab = { FloatingActionButton(onClick = { editing = true to null }) { Icon(Icons.Default.Add, "Neuer Vertrag") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val monthly = list.filter { it.data.cancelledTo == null }.sumOf { Subscriptions.monthlyCents(it.data) }
                FpCard {
                    Text("Laufende Kosten", style = MaterialTheme.typography.labelLarge)
                    Text("${Money.format(monthly)} im Monat · ${Money.format(monthly * 12)} im Jahr", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("Der Familyplaner erinnert rechtzeitig vor jeder Kündigungsfrist.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (list.isEmpty()) item { EmptyHint("Noch keine Abos oder Verträge. Streaming, Musikschule, Sportverein, Handy … mit ＋ eintragen.") }
            items(sorted, key = { it.id }) { s ->
                val term = Subscriptions.nextTerm(s.data, today)
                val left = term?.let { ChronoUnit.DAYS.between(today, it.cancelBy) }
                FpCard(onClick = { editing = true to s }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.data.emoji, fontSize = 30.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(s.data.name, fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(s.data.provider, "${Money.format(s.data.costCents)} ${s.data.interval.label}").joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            when {
                                s.data.cancelledTo != null -> Text("Gekündigt zum ${s.data.cancelledTo!!.day()?.format(dateFmt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                term != null -> Text("Kündigen bis ${term.cancelBy.format(dateFmt)} (sonst bis ${term.termEnd.format(dateFmt)})", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (left != null) {
                            val urgent = left <= s.data.remindDaysBefore
                            Text(if (left == 0L) "Heute!" else "$left Tage", fontWeight = FontWeight.Bold,
                                color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (editing.first) SubscriptionDialog(vm, editing.second?.data, onDismiss = { editing = false to null },
        onDelete = editing.second?.let { e -> { vm.delete(e.id); editing = false to null } }) { d ->
        vm.save(RecordTypes.SUBSCRIPTION, SubscriptionData.serializer(), d, editing.second?.id, "Gespeichert ✓"); editing = false to null
    }
}

@Composable
private fun NumberField(label: String, value: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(if (value == 0) "" else value.toString()) }
    OutlinedTextField(text, { text = it.filter(Char::isDigit).take(3); onChange(text.toIntOrNull() ?: 0) }, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}

@Composable
private fun SubscriptionDialog(vm: ExtrasViewModel, d: SubscriptionData?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (SubscriptionData) -> Unit) {
    var name by remember { mutableStateOf(d?.name ?: "") }
    var provider by remember { mutableStateOf(d?.provider ?: "") }
    var category by remember { mutableStateOf(d?.category ?: "Streaming") }
    var cost by remember { mutableStateOf(d?.costCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var interval by remember { mutableStateOf(d?.interval ?: BillingInterval.MONTHLY) }
    var start by remember { mutableStateOf(d?.startDate?.day() ?: LocalDate.now()) }
    var minTerm by remember { mutableIntStateOf(d?.minTermMonths ?: 0) }
    var renewal by remember { mutableIntStateOf(d?.renewalMonths ?: 0) }
    var noticeMonths by remember { mutableIntStateOf(d?.noticeMonths ?: 0) }
    var noticeDays by remember { mutableIntStateOf(d?.noticeDays ?: 14) }
    var remind by remember { mutableIntStateOf(d?.remindDaysBefore ?: 14) }
    var cancelled by remember { mutableStateOf(d?.cancelledTo != null) }
    var cancelledTo by remember { mutableStateOf(d?.cancelledTo?.day() ?: LocalDate.now().plusMonths(1)) }
    var customer by remember { mutableStateOf(d?.customerNumber ?: "") }
    var notes by remember { mutableStateOf(d?.notes ?: "") }
    var who by remember { mutableStateOf(d?.memberIds?.toSet() ?: emptySet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neuer Vertrag" else "Vertrag") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Name, z. B. Musikschule") }, singleLine = true)
                OutlinedTextField(provider, { provider = it.take(80) }, label = { Text("Anbieter (optional)") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Subscriptions.CATEGORIES.forEach { (c, e) -> FilterChip(category == c, { category = c }, label = { Text("$e $c") }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cost, { cost = it.take(10) }, label = { Text("Betrag €") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BillingInterval.entries.forEach { i -> FilterChip(interval == i, { interval = i }, label = { Text(i.label) }) }
                }
                DateButton(start, "Beginn") { start = it }
                Text("Laufzeit und Kündigung", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Mindestlaufzeit (Mon.)", minTerm, Modifier.weight(1f)) { minTerm = it }
                    NumberField("Verlängert um (Mon.)", renewal, Modifier.weight(1f)) { renewal = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Frist Monate", noticeMonths, Modifier.weight(1f)) { noticeMonths = it }
                    NumberField("Frist Tage", noticeDays, Modifier.weight(1f)) { noticeDays = it }
                }
                Text("0 Monate Laufzeit und Verlängerung = monatlich kündbar.", style = MaterialTheme.typography.bodySmall)
                NumberField("Erinnern … Tage vorher", remind) { remind = it }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Schon gekündigt", Modifier.weight(1f)); Switch(cancelled, { cancelled = it }) }
                if (cancelled) DateButton(cancelledTo, "Gekündigt zum") { cancelledTo = it }
                Text("Für wen?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.people.forEach { m -> FilterChip(m.id in who, { who = if (m.id in who) who - m.id else who + m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) }) }
                }
                OutlinedTextField(customer, { customer = it.take(80) }, label = { Text("Kunden-/Vertragsnummer") }, singleLine = true)
                OutlinedTextField(notes, { notes = it.take(2000) }, label = { Text("Notizen (z. B. wie kündigen)") })
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(SubscriptionData(name.trim(), provider.trim().ifEmpty { null }, Subscriptions.emojiFor(category), Money.parse(cost) ?: 0, interval, start.toString(),
                    minTerm, renewal, noticeMonths, noticeDays, if (cancelled) cancelledTo.toString() else null, remind, who.toList(),
                    customer.trim().ifEmpty { null }, notes.trim().ifEmpty { null }, category))
            }) { Text("Speichern") }
        },
        dismissButton = { Row { onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }; TextButton(onClick = onDismiss) { Text("Abbrechen") } } },
    )
}

// =====================================================================================
// Kleidergrößen
// =====================================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SizesScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel()) {
    val list by vm.sizes.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Triple<String?, String, SizeProfileData?>?>(null) }
    val kids = members.filter { it.role == Role.CHILD }
    val canWrite = vm.canWrite(Module.SIZES)
    SubScaffold("Kleidergrößen", nav, fab = { if (canWrite) FloatingActionButton(onClick = { editing = Triple(null, "", null) }) { Icon(Icons.Default.PersonAdd, "Weitere Person") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Aktuelle Größen – praktisch beim Einkaufen und für Verwandte vor dem Geburtstag.", style = MaterialTheme.typography.bodySmall) }
            val rows = kids.map { k -> Triple(k.id, k.name, list.firstOrNull { it.data.memberId == k.id }) } +
                list.filter { it.data.memberId == null }.map { Triple(it.id, it.data.name ?: "?", it) }
            if (rows.isEmpty()) item { EmptyHint("Noch keine Kinder in der Familie. Mit ＋ eine Person ohne eigenes Konto eintragen.") }
            items(rows, key = { it.first ?: it.second }) { (id, name, item) ->
                val p = item?.data
                FpCard(onClick = { if (canWrite) editing = Triple(if (item?.data?.memberId == null) item?.id else id, name, p) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(vm.member(id), 40.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(name, fontWeight = FontWeight.SemiBold)
                            Text(p?.updatedOn?.day()?.let { "Stand ${it.format(dateFmt)}" } ?: "Noch nichts eingetragen", style = MaterialTheme.typography.bodySmall)
                        }
                        if (p != null) IconButton(onClick = {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Sizes.shareText(name, p)), "Größen teilen"))
                        }) { Icon(Icons.Default.Share, "Teilen") }
                    }
                    if (p != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                            p.heightCm?.let { SizeChip("📏", "$it cm") }
                            Sizes.FIELDS.forEach { (f, label) -> Sizes.value(p, f)?.takeIf { it.isNotBlank() }?.let { SizeChip(label, it) } }
                        }
                        p.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                        p.history.firstOrNull()?.let { h ->
                            val label = Sizes.FIELDS.firstOrNull { it.first == h.field }?.second ?: "Größe"
                            Text("Zuletzt: $label ${h.from ?: "–"} → ${h.to ?: "–"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    editing?.let { (id, name, p) ->
        val memberId = vm.members.value.firstOrNull { it.id == id && it.role != Role.DEVICE }?.id
        SizeDialog(name, p, memberId == null, onDismiss = { editing = null },
            onDelete = if (memberId == null && id != null) ({ vm.delete(id); editing = null }) else null) { newName, data ->
            val merged = Sizes.update(p, data.copy(memberId = memberId, name = if (memberId == null) newName else null), LocalDate.now())
            vm.save(RecordTypes.SIZE_PROFILE, SizeProfileData.serializer(), merged, memberId?.let { SizeProfileData.idFor(it) } ?: id, "Größen gespeichert ✓")
            editing = null
        }
    }
}

@Composable
private fun SizeChip(label: String, value: String) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text("$label: $value", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 14.sp)
    }
}

@Composable
private fun SizeDialog(name: String, p: SizeProfileData?, askName: Boolean, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (String, SizeProfileData) -> Unit) {
    var n by remember { mutableStateOf(name) }
    val values = remember { mutableStateMapOf<String, String>().apply { Sizes.FIELDS.forEach { (f, _) -> put(f, p?.let { Sizes.value(it, f) } ?: "") } } }
    var height by remember { mutableStateOf(p?.heightCm?.toString() ?: "") }
    var notes by remember { mutableStateOf(p?.notes ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (askName) "Größen" else "Größen von $name") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (askName) OutlinedTextField(n, { n = it.take(60) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(height, { height = it.filter(Char::isDigit).take(3) }, label = { Text("Körpergröße (cm)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Sizes.FIELDS.forEach { (f, label) -> OutlinedTextField(values[f] ?: "", { values[f] = it.take(30) }, label = { Text(label) }, singleLine = true) }
                OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text("Notizen (Lieblingsfarbe, mag keine Rollkragen …)") })
            }
        },
        confirmButton = {
            TextButton(enabled = !askName || n.isNotBlank(), onClick = {
                fun v(f: String) = values[f]?.trim()?.ifEmpty { null }
                onSave(n.trim(), (p ?: SizeProfileData()).copy(clothing = v("clothing"), shoes = v("shoes"), pants = v("pants"), shirt = v("shirt"), jacket = v("jacket"),
                    hat = v("hat"), gloves = v("gloves"), heightCm = height.toIntOrNull(), notes = notes.trim().ifEmpty { null }))
            }) { Text("Speichern") }
        },
        dismissButton = { Row { onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }; TextButton(onClick = onDismiss) { Text("Abbrechen") } } },
    )
}

// =====================================================================================
// Zeitkapsel & Kindermund
// =====================================================================================

@Composable
fun MemoriesScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel(), fvm: FamilyViewModel = hiltViewModel()) {
    val list by vm.memories.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Pair<Boolean, Item<MemoryData>?>>(false to null) }
    val today = LocalDate.now()
    val quotes = list.filter { it.data.kind == MemoryKind.QUOTE || it.data.kind == MemoryKind.PHOTO }.sortedByDescending { it.data.date }
    val capsule = list.filter { it.data.kind == MemoryKind.LETTER || it.data.kind == MemoryKind.VOICE }.sortedBy { it.data.unlockOn ?: it.data.date }
    SubScaffold("Zeitkapsel & Kindermund", nav, fab = {
        if (vm.canWrite(Module.MEMORIES)) FloatingActionButton(onClick = { editing = true to null }) { Icon(Icons.Default.Add, "Neu") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("💬 Kindermund") })
                Tab(tab == 1, { tab = 1 }, text = { Text("💌 Zeitkapsel") })
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shown = if (tab == 0) quotes else capsule
                if (shown.isEmpty()) item {
                    EmptyHint(if (tab == 0) "Lustige Sprüche der Kinder sammeln – damit sie nicht vergessen werden." else
                        "Briefe oder Sprachnachrichten an ein Kind, die sich erst z. B. am 18. Geburtstag öffnen.")
                }
                items(shown, key = { it.id }) { m ->
                    val d = m.data
                    val locked = d.locked || TimeCapsule.isLocked(d, today)
                    FpCard(onClick = { if (!d.locked && (vm.isParent || m.data.authorId == vm.myId)) editing = true to m }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (locked) "🔒" else d.kind.emoji, fontSize = 26.sp)
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                val who = vm.member(d.forMemberId)?.name
                                Text(listOfNotNull(who, d.context).joinToString(" · ").ifEmpty { d.kind.label }, fontWeight = FontWeight.SemiBold)
                                Text(d.date.day()?.format(dateFmt) ?: "", style = MaterialTheme.typography.bodySmall)
                            }
                            vm.member(d.authorId)?.let { MemberAvatar(it, 24.dp) }
                        }
                        when {
                            d.locked -> Text("Verschlossen bis ${d.unlockOn?.day()?.format(dateFmt)} – dann darfst du es öffnen. 💌",
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                            else -> {
                                if (d.text.isNotBlank()) Text(if (d.kind == MemoryKind.QUOTE) "„${d.text}“" else d.text,
                                    fontStyle = if (d.kind == MemoryKind.QUOTE) FontStyle.Italic else FontStyle.Normal,
                                    fontSize = if (d.kind == MemoryKind.QUOTE) 18.sp else 15.sp, modifier = Modifier.padding(top = 8.dp))
                                d.mediaId?.let { id ->
                                    if (d.kind == MemoryKind.VOICE) Box(Modifier.padding(top = 8.dp)) { VoicePlayer(fvm, id, d.durationMs, MaterialTheme.colorScheme.primary) }
                                    else ServerImage(id, thumb = false, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)))
                                }
                                if (locked) Text("🔒 Für ${vm.member(d.forMemberId)?.name ?: "das Kind"} verschlossen bis ${d.unlockOn?.day()?.format(dateFmt)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
    if (editing.first) MemoryDialog(vm, editing.second?.data, initialKind = if (tab == 0) MemoryKind.QUOTE else MemoryKind.LETTER, onDismiss = { editing = false to null },
        onDelete = editing.second?.let { e -> { vm.delete(e.id); editing = false to null } }) { d ->
        vm.save(RecordTypes.MEMORY, MemoryData.serializer(), d, editing.second?.id, if (d.unlockOn != null) "In die Zeitkapsel gelegt 💌" else "Gespeichert ✓")
        editing = false to null
    }
}

@Composable
private fun MemoryDialog(vm: ExtrasViewModel, d: MemoryData?, initialKind: MemoryKind, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (MemoryData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(d?.kind ?: initialKind) }
    var text by remember { mutableStateOf(d?.text ?: "") }
    var forId by remember { mutableStateOf(d?.forMemberId ?: vm.people.firstOrNull { it.role == Role.CHILD }?.id) }
    var ctx by remember { mutableStateOf(d?.context ?: "") }
    var date by remember { mutableStateOf(d?.date?.day() ?: LocalDate.now()) }
    var lock by remember { mutableStateOf(d?.unlockOn != null || (d == null && initialKind != MemoryKind.QUOTE)) }
    val eighteen = TimeCapsule.eighteenth(vm.member(forId)?.birthday)
    var unlock by remember { mutableStateOf(d?.unlockOn?.day() ?: eighteen ?: LocalDate.now().plusYears(10)) }
    var teaser by remember { mutableStateOf(d?.teaser ?: true) }
    var mediaId by remember { mutableStateOf(d?.mediaId) }
    var duration by remember { mutableStateOf(d?.durationMs) }
    var recording by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val recorder = remember { VoiceRecorder(context) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) recording = recorder.start() }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull()
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (bytes != null) vm.upload(bytes, mime).onSuccess { mediaId = it }.onFailure { Feedback.show(it.message ?: "Hochladen fehlgeschlagen") }
            busy = false
        }
    }
    DisposableEffect(Unit) { onDispose { recorder.stop(cancel = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neues Erinnerungsstück" else kind.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MemoryKind.entries.forEach { k ->
                        if (k == MemoryKind.LETTER || k == MemoryKind.VOICE) { if (!vm.isParent) return@forEach }
                        FilterChip(kind == k, { kind = k; mediaId = null; if (k == MemoryKind.QUOTE || k == MemoryKind.PHOTO) lock = false }, label = { Text("${k.emoji} ${k.label}") })
                    }
                }
                Text(if (kind == MemoryKind.QUOTE) "Wer hat's gesagt?" else "Für wen?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.people.forEach { m -> FilterChip(forId == m.id, { forId = m.id; TimeCapsule.eighteenth(m.birthday)?.let { if (d?.unlockOn == null) unlock = it } },
                        label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) }) }
                }
                when (kind) {
                    MemoryKind.QUOTE -> {
                        OutlinedTextField(text, { text = it.take(1000) }, label = { Text("Was wurde gesagt?") })
                        OutlinedTextField(ctx, { ctx = it.take(80) }, label = { Text("Alter oder Anlass (z. B. „mit 4“)") }, singleLine = true)
                    }
                    MemoryKind.LETTER -> OutlinedTextField(text, { text = it.take(5000) }, label = { Text("Dein Brief") }, minLines = 5)
                    MemoryKind.VOICE -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!recording) FilledTonalButton(enabled = !busy, onClick = {
                                if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                                    recording = recorder.start() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                            }) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(6.dp)); Text(if (mediaId == null) "Aufnehmen" else "Neu aufnehmen") }
                            else Button(onClick = {
                                recording = false
                                val r = recorder.stop(cancel = false) ?: return@Button
                                busy = true
                                scope.launch {
                                    vm.upload(r.first.readBytes(), "audio/mp4").onSuccess { mediaId = it; duration = r.second }.onFailure { Feedback.show(it.message ?: "Hochladen fehlgeschlagen") }
                                    r.first.delete(); busy = false
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Icon(Icons.Default.Stop, null); Text(" Stopp") }
                            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                            if (mediaId != null && !recording && !busy) Text("✓ ${formatDuration(duration ?: 0)} aufgenommen")
                        }
                        OutlinedTextField(text, { text = it.take(500) }, label = { Text("Kurze Notiz (optional)") })
                    }
                    MemoryKind.PHOTO -> {
                        FilledTonalButton(enabled = !busy, onClick = { pickPhoto.launch("image/*") }) { Icon(Icons.Default.Image, null); Spacer(Modifier.width(6.dp)); Text(if (mediaId == null) "Foto wählen" else "Anderes Foto") }
                        mediaId?.let { ServerImage(it, thumb = true, modifier = Modifier.size(120.dp).clip(RoundedCornerShape(10.dp))) }
                        OutlinedTextField(text, { text = it.take(1000) }, label = { Text("Was war los?") })
                    }
                }
                DateButton(date, "Datum") { date = it }
                if (vm.isParent && (kind == MemoryKind.LETTER || kind == MemoryKind.VOICE)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("In die Zeitkapsel (erst später lesbar)", Modifier.weight(1f)); Switch(lock, { lock = it }) }
                    if (lock) {
                        DateButton(unlock, "Öffnet am") { unlock = it }
                        if (eighteen != null) TextButton(onClick = { unlock = eighteen }) { Text("18. Geburtstag: ${eighteen.format(dateFmt)}") }
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("Verschlossenen Umschlag vorher zeigen", Modifier.weight(1f)); Switch(teaser, { teaser = it }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && !recording && (text.isNotBlank() || mediaId != null), onClick = {
                onSave(MemoryData(kind, text.trim(), forId, ctx.trim().ifEmpty { null }, date.toString(), mediaId, duration,
                    if (lock && (kind == MemoryKind.LETTER || kind == MemoryKind.VOICE)) unlock.toString() else null, teaser, d?.authorId))
            }) { Text("Speichern") }
        },
        dismissButton = { Row { onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }; TextButton(onClick = onDismiss) { Text("Abbrechen") } } },
    )
}

// =====================================================================================
// Familienrat
// =====================================================================================

@Composable
fun PollsScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel()) {
    val list by vm.polls.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val sorted = list.sortedWith(compareBy({ !FamilyPolls.isOpen(it.data, now) }, { -it.updatedAt }))
    SubScaffold("Familienrat", nav, fab = { if (vm.canWrite(Module.POLLS)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neue Abstimmung") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { EmptyHint("Gemeinsam entscheiden: „Was machen wir am Sonntag?“ oder „Wohin geht der Sommerurlaub?“") }
            items(sorted, key = { it.id }) { item -> PollCard(vm, item, now) }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (creating) PollDialog(onDismiss = { creating = false }) { p ->
        vm.save(RecordTypes.POLL, FamilyPollData.serializer(), p, msg = "Abstimmung gestartet 🗳️"); creating = false
    }
}

@Composable
private fun PollCard(vm: ExtrasViewModel, item: Item<FamilyPollData>, now: Long) {
    val p = item.data
    val me = vm.myId ?: return
    val mine = p.votes[me].orEmpty()
    val open = FamilyPolls.isOpen(p, now)
    val showResults = !p.hideResultsUntilVoted || mine.isNotEmpty() || !open
    val counts = FamilyPolls.counts(p)
    val total = p.votes.size.coerceAtLeast(1)
    val winners = if (!open) FamilyPolls.winners(p).toSet() else emptySet()
    val admin = vm.isParent || p.createdBy == me
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.emoji, fontSize = 26.sp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(p.question, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(vm.member(p.createdBy)?.name?.let { "von $it" }, if (open) p.closesAt?.let { "läuft bis " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EE, d. MMM HH:mm", DE)) } else "beendet",
                    "${p.votes.size} Stimmen", if (p.multiple) "mehrere Antworten" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
        p.options.forEachIndexed { i, o ->
            val selected = i in mine
            val share = counts[i].toFloat() / total
            Surface(shape = RoundedCornerShape(12.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable(enabled = open) {
                    val v = if (p.multiple) (if (selected) mine - i else mine + i) else (if (selected) emptyList() else listOf(i))
                    vm.save(RecordTypes.POLL, FamilyPollData.serializer(), p.copy(votes = p.votes + (me to v)), item.id)
                }) {
                Box {
                    if (showResults) Box(Modifier.matchParentSize().fillMaxWidth(share).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)))
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (i in winners) "🏆 " else if (selected) "✓ " else "") + o, Modifier.weight(1f), fontWeight = if (i in winners) FontWeight.Bold else FontWeight.Normal)
                        if (showResults) {
                            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                p.votes.filterValues { i in it }.keys.take(5).forEach { id -> MemberAvatar(vm.member(id), 22.dp) }
                            }
                            Text(" ${counts[i]}", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (!showResults) Text("Ergebnis siehst du nach deiner Stimme.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        if (admin) Row(Modifier.padding(top = 6.dp)) {
            if (open) TextButton(onClick = { vm.save(RecordTypes.POLL, FamilyPollData.serializer(), p.copy(closed = true), item.id, "Abstimmung beendet") }) { Text("Beenden") }
            TextButton(onClick = { vm.delete(item.id) }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun PollDialog(onDismiss: () -> Unit, onCreate: (FamilyPollData) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "", "") }
    var multiple by remember { mutableStateOf(false) }
    var hide by remember { mutableStateOf(true) }
    var days by remember { mutableIntStateOf(2) }
    var emoji by remember { mutableStateOf("🗳️") }
    val valid = options.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Familienrat: neue Abstimmung") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("🗳️", "🎬", "🏖️", "🍕", "🎲", "🚗", "🎁").forEach { e ->
                        Box(Modifier.size(36.dp).clip(CircleShape).background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { emoji = e },
                            contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                    }
                }
                OutlinedTextField(question, { question = it.take(200) }, label = { Text("Frage, z. B. Was machen wir am Sonntag?") })
                options.forEachIndexed { i, o -> OutlinedTextField(o, { options[i] = it.take(80) }, label = { Text("Antwort ${i + 1}") }, singleLine = true) }
                if (options.size < 12) TextButton(onClick = { options += "" }) { Text("＋ Antwort") }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Mehrere Antworten erlaubt", Modifier.weight(1f)); Switch(multiple, { multiple = it }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Ergebnis erst nach eigener Stimme", Modifier.weight(1f)); Switch(hide, { hide = it }) }
                Text("Endet automatisch nach", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0 to "offen", 1 to "1 Tag", 2 to "2 Tagen", 7 to "1 Woche").forEach { (d, l) -> FilterChip(days == d, { days = d }, label = { Text(l) }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = question.isNotBlank() && valid.size >= 2, onClick = {
                onCreate(FamilyPollData(question.trim(), valid, multiple = multiple, hideResultsUntilVoted = hide,
                    closesAt = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else null, emoji = emoji))
            }) { Text("Starten") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Müllabfuhr
// =====================================================================================

@Composable
fun WasteScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel()) {
    val settingsList by vm.wasteSettings.collectAsStateWithLifecycle()
    val pickups by vm.pickups.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    val settings = settingsList.firstOrNull()?.data ?: WasteSettingsData()
    val places = Waste.places(settings)
    val context = LocalContext.current
    // null = alle Wohnorte
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val current = selected?.let { id -> places.firstOrNull { it.id == id } }
    var setup by remember { mutableStateOf<WastePlace?>(null) }
    val today = LocalDate.now()
    val upcoming = pickups.map { it.data }.filter { it.date.day()?.isBefore(today) == false }
        .filter { selected == null || (it.placeId ?: Waste.MAIN) == selected }.sortedBy { it.date }
    val noLink = places.all { it.icsUrl == null }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .onSuccess { vm.wasteImport(it, selected ?: Waste.MAIN) }.onFailure { Feedback.show("Datei konnte nicht gelesen werden.") }
    }
    SubScaffold("Müllabfuhr", nav, actions = {
        if (vm.isParent) {
            IconButton(onClick = { vm.wasteRefresh(selected) }) { Icon(Icons.Default.Refresh, "Neu laden") }
            IconButton(onClick = { setup = current ?: places.first() }) { Icon(Icons.Default.Settings, "Einrichten") }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (places.size > 1 || vm.isParent) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (places.size > 1) FilterChip(selected == null, { selected = null }, label = { Text("Alle") })
                    if (places.size > 1) places.forEach { p -> FilterChip(selected == p.id, { selected = p.id }, label = { Text("🏠 ${p.name}") }) }
                    if (vm.isParent) AssistChip(onClick = { setup = WastePlace(java.util.UUID.randomUUID().toString().take(8), "") },
                        label = { Text("Wohnort hinzufügen") }, leadingIcon = { Icon(Icons.Default.Add, null) })
                }
            }
            if (noLink && pickups.isEmpty()) item {
                FpCard {
                    Text("Abfuhrtermine automatisch", fontWeight = FontWeight.SemiBold)
                    Text("Fast jeder Abfallbetrieb bietet einen Kalender zum Abonnieren (iCal/ICS) – meist auf der Website unter „Abfuhrkalender“ → „Kalender exportieren“. " +
                        "Den Link hier eintragen; der Server holt die Termine täglich und erinnert am Vorabend, wer die Tonne rausstellt. " +
                        "Wer an mehreren Orten wohnt (z. B. zweiter Haushalt, Großeltern), legt für jeden Wohnort einen eigenen Kalender an.", style = MaterialTheme.typography.bodySmall)
                    if (vm.isParent) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { setup = places.first() }) { Text("Link eintragen") }
                        OutlinedButton(onClick = { importFile.launch("*/*") }) { Text("ICS-Datei") }
                    } else Text("Ein Elternteil richtet den Kalender ein.", style = MaterialTheme.typography.bodySmall)
                }
            }
            places.filter { selected == null || it.id == selected }.forEach { p ->
                p.lastError?.let { e -> item { Text("⚠ ${if (places.size > 1) p.name + ": " else ""}$e", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) } }
            }
            if (!noLink && upcoming.isEmpty()) item { EmptyHint("Noch keine Termine geladen.") }
            items(upcoming.take(80), key = { (it.placeId ?: "") + it.date + it.kind + it.title }) { p ->
                val date = p.date.day()!!
                val days = ChronoUnit.DAYS.between(today, date)
                val who = Waste.responsibleFor(settings, p, date)?.let { vm.member(it) }
                val where = if (selected == null && places.size > 1) Waste.place(settings, p.placeId)?.name else null
                FpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(p.kind.color).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { WasteBin(p.kind, 28.dp) }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(p.title, fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(date.format(dayFmt), where?.let { "🏠 $it" }, who?.let { "${it.name} stellt raus" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(when (days) { 0L -> "Heute"; 1L -> "Morgen"; else -> "in $days T." }, fontWeight = if (days <= 1) FontWeight.Bold else FontWeight.Normal,
                            color = if (days <= 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (vm.isParent && !noLink) item {
                TextButton(onClick = { importFile.launch("*/*") }) { Text("Stattdessen ICS-Datei importieren" + (current?.let { " (${it.name})" } ?: "")) }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    setup?.let { place ->
        WasteSetupDialog(vm, place, settings.remindHour, upcoming.map { it.kind }.distinct(), isNew = places.none { it.id == place.id },
            onDelete = if (place.id != Waste.MAIN && places.any { it.id == place.id }) ({
                vm.save(RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(), Waste.withoutPlace(settings, place.id), WasteSettingsData.ID, "Wohnort entfernt")
                pickups.filter { it.data.placeId == place.id }.forEach { vm.delete(it.id, "Wohnort entfernt") }
                selected = null; setup = null
            }) else null,
            onDismiss = { setup = null }) { p, hour ->
            vm.save(RecordTypes.WASTE_SETTINGS, WasteSettingsData.serializer(), Waste.withPlace(settings, p).copy(remindHour = hour), WasteSettingsData.ID, "Gespeichert ✓")
            setup = null
            val old = places.firstOrNull { it.id == p.id }
            if (p.icsUrl != null && p.icsUrl != old?.icsUrl) vm.viewModelScopeLaunch { kotlinx.coroutines.delay(1500); vm.wasteRefresh(p.id) }
        }
    }
}

private fun ExtrasViewModel.viewModelScopeLaunch(block: suspend () -> Unit) = viewModelScope.launch { block() }

/** Mülltonne in der Farbe der Abfallart (Restmüll grau/schwarz, Bio braun, Papier blau, Gelb, Glas grün …). */
@Composable
fun WasteBin(kind: WasteKind, size: androidx.compose.ui.unit.Dp) {
    Icon(Icons.Default.Delete, contentDescription = kind.label, tint = Color(kind.color), modifier = Modifier.size(size))
}

@Composable
private fun WasteSetupDialog(vm: ExtrasViewModel, s: WastePlace, remindHour: Int, kinds: List<WasteKind>, isNew: Boolean, onDelete: (() -> Unit)?,
                             onDismiss: () -> Unit, onSave: (WastePlace, Int) -> Unit) {
    var name by remember { mutableStateOf(s.name) }
    var url by remember { mutableStateOf(s.icsUrl ?: "") }
    var hour by remember { mutableIntStateOf(remindHour) }
    val responsible = remember { mutableStateMapOf<WasteKind, String>().apply { putAll(s.responsible) } }
    var rotation by remember { mutableStateOf(s.rotation) }
    var muted by remember { mutableStateOf(s.muted.toSet()) }
    var residents by remember { mutableStateOf(s.memberIds.toSet()) }
    val shownKinds = (kinds + s.responsible.keys).distinct().ifEmpty { listOf(WasteKind.REST, WasteKind.BIO, WasteKind.PAPER, WasteKind.YELLOW) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Wohnort hinzufügen" else "Müllabfuhr: ${s.name.ifBlank { "einrichten" }}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name des Wohnorts (z. B. Zuhause, Papa, Oma)") }, singleLine = true)
                OutlinedTextField(url, { url = it.trim().take(1000) }, label = { Text("Link zum Abfuhrkalender (iCal/ICS)") }, singleLine = true,
                    placeholder = { Text("https://…/abfuhrkalender.ics") })
                Text("Wer wohnt hier? (bekommt die Erinnerung; keine Auswahl = alle)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.people.forEach { m -> FilterChip(m.id in residents, { residents = if (m.id in residents) residents - m.id else residents + m.id }, label = { Text(m.name) }) }
                }
                Text("Erinnerung am Vorabend um (gilt für alle Wohnorte)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(16, 17, 18, 19, 20, 21).forEach { h -> FilterChip(hour == h, { hour = h }, label = { Text("$h Uhr") }) }
                }
                Text("Wer stellt raus?", style = MaterialTheme.typography.labelLarge)
                shownKinds.forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WasteBin(k, 22.dp)
                        Text(" ${k.label}" + if (k in muted) " (keine Erinnerung)" else "", fontWeight = FontWeight.SemiBold)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(responsible[k] == null && k !in muted, { responsible.remove(k); muted = muted - k }, label = { Text(if (rotation.isEmpty()) "niemand" else "reihum") })
                        vm.people.forEach { m -> FilterChip(responsible[k] == m.id, { responsible[k] = m.id; muted = muted - k }, label = { Text(m.name) }) }
                        FilterChip(k in muted, { muted = if (k in muted) muted - k else muted + k }, label = { Text("🔕") })
                    }
                }
                Text("Reihum (wöchentlich wechselnd, für alle ohne feste Person)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.people.forEach { m -> FilterChip(m.id in rotation, { rotation = if (m.id in rotation) rotation - m.id else rotation + m.id }, label = { Text(m.name) }) }
                }
                onDelete?.let { del -> TextButton(onClick = del) { Text("Wohnort entfernen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() || s.id == Waste.MAIN, onClick = {
                onSave(s.copy(name = name.trim().ifEmpty { "Zuhause" }, icsUrl = url.ifEmpty { null }, responsible = responsible.toMap(), rotation = rotation,
                    muted = muted.toList(), memberIds = residents.toList()), hour)
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Smart-Home
// =====================================================================================

@Composable
fun SmartHomeScreen(nav: NavHostController, vm: ExtrasViewModel = hiltViewModel()) {
    val status by vm.smart.collectAsStateWithLifecycle()
    val error by vm.smartError.collectAsStateWithLifecycle()
    val released by vm.smartDevices.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Item<SmartDeviceData>?>(null) }
    val ctx = LocalContext.current
    // Vibration: kurz beim Antippen, Doppelklick wenn Home Assistant geschaltet hat, Brummen bei Fehler
    fun switch(entityId: String, action: String) {
        Haptics.tap(ctx)
        vm.switch(entityId, action) { ok -> if (ok) Haptics.success(ctx) else Haptics.error(ctx) }
    }
    LaunchedEffect(released.size) { vm.loadSmart() }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(20_000); vm.loadSmart() } }
    SubScaffold("Smart-Home", nav, actions = {
        if (vm.isParent && status?.configured == true) IconButton(onClick = { nav.navigate("smarthome/rules") }) { Icon(Icons.Default.AutoMode, "Szenen & Automatik") }
        IconButton(onClick = { vm.loadSmart() }) { Icon(Icons.Default.Refresh, "Aktualisieren") }
    }, fab = { if (vm.isParent && status?.configured == true) FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, "Gerät freigeben") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            error?.let { item { Text("⚠ $it", color = MaterialTheme.colorScheme.error) } }
            status?.error?.let { item { FpCard { Text(it); if (status?.configured == false && vm.isParent) Text("Anleitung: Abschnitt „Smart-Home“ in der Anleitung (Home Assistant: Adresse und Langzeit-Token in die .env des Servers).", style = MaterialTheme.typography.bodySmall) } } }
            if (status == null && error == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (status?.configured == true) item { de.reuschlerit.familyplaner.ui.living.SceneBar() }
            val devices = status?.devices.orEmpty()
            if (status?.configured == true && devices.isEmpty()) item {
                EmptyHint(if (vm.isParent) "Noch keine Geräte freigegeben. Mit ＋ Steckdosen, Lichter usw. aus Home Assistant auswählen." else "Noch keine Geräte freigegeben.")
            }
            devices.groupBy { it.room ?: "" }.toSortedMap().forEach { (room, list) ->
                if (room.isNotEmpty()) item { Text(room, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp)) }
                items(list, key = { it.entityId }) { d ->
                    val on = SmartHome.isOn(d.state)
                    val unavailable = d.state == "unavailable" || d.state == "unknown"
                    FpCard(onClick = if (vm.isParent) ({ editing = released.firstOrNull { it.data.entityId == d.entityId } }) else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) Color(0xFFFACC15).copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center) { Text(d.emoji, fontSize = 22.sp) }
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(if (unavailable) "nicht erreichbar" else if (on) "an" else "aus", d.power).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                            when {
                                d.domain == "scene" || d.domain == "script" -> FilledTonalButton(enabled = d.canSwitch, onClick = { switch(d.entityId, "on") }) { Text("Start") }
                                else -> Switch(on, { switch(d.entityId, if (it) "on" else "off") }, enabled = d.canSwitch && !unavailable)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (adding) SmartAddDialog(vm, released.map { it.data.entityId }.toSet(), onDismiss = { adding = false }) { e ->
        vm.save(RecordTypes.SMART_DEVICE, SmartDeviceData.serializer(), SmartDeviceData(e.entityId, e.name, emoji = smartEmoji(e.domain)), msg = "„${e.name}“ freigegeben ✓")
        adding = false
    }
    editing?.let { item ->
        SmartEditDialog(item.data, onDismiss = { editing = null }, onDelete = { vm.delete(item.id, "Freigabe entfernt"); editing = null }) { d ->
            vm.save(RecordTypes.SMART_DEVICE, SmartDeviceData.serializer(), d, item.id, "Gespeichert ✓"); editing = null
        }
    }
}

private fun smartEmoji(domain: String) = when (domain) { "light" -> "💡"; "fan" -> "🌀"; "cover" -> "🪟"; "climate" -> "🌡️"; "media_player" -> "📺"; "scene" -> "🎬"; "script" -> "▶️"; "lock" -> "🔒"; else -> "🔌" }

@Composable
private fun SmartAddDialog(vm: ExtrasViewModel, already: Set<String>, onDismiss: () -> Unit, onPick: (SmartEntityDto) -> Unit) {
    var list by remember { mutableStateOf<List<SmartEntityDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { runCatching { vm.api.smartEntities() }.onSuccess { list = it }.onFailure { error = it.message } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gerät aus Home Assistant") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Suchen") }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (list == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(list.orEmpty().filter { it.entityId !in already && (query.isBlank() || query.lowercase() in (it.name + it.entityId).lowercase()) }, key = { it.entityId }) { e ->
                        ListItem(headlineContent = { Text(e.name) }, supportingContent = { Text("${e.entityId} · ${e.state}") },
                            leadingContent = { Text(smartEmoji(e.domain), fontSize = 22.sp) }, modifier = Modifier.clickable { onPick(e) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@Composable
private fun SmartEditDialog(d: SmartDeviceData, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (SmartDeviceData) -> Unit) {
    var name by remember { mutableStateOf(d.name) }
    var room by remember { mutableStateOf(d.room ?: "") }
    var emoji by remember { mutableStateOf(d.emoji) }
    var kids by remember { mutableStateOf(d.kidsMaySwitch) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(d.entityId) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(room, { room = it.take(40) }, label = { Text("Raum") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("🔌", "💡", "📺", "🎄", "☕", "🌀", "🪟", "🌡️", "🔊", "🎮").forEach { e ->
                        Box(Modifier.size(36.dp).clip(CircleShape).background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { emoji = e },
                            contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Kinder dürfen schalten (mit Schreibrecht für Smart-Home)", Modifier.weight(1f)); Switch(kids, { kids = it }) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(d.copy(name = name.trim(), room = room.trim().ifEmpty { null }, emoji = emoji, kidsMaySwitch = kids)) }) { Text("Speichern") } },
        dismissButton = { Row { TextButton(onClick = onDelete) { Text("Freigabe entfernen", color = MaterialTheme.colorScheme.error) }; TextButton(onClick = onDismiss) { Text("Abbrechen") } } },
    )
}
