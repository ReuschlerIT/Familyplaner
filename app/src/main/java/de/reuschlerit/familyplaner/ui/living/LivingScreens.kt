package de.reuschlerit.familyplaner.ui.living

import android.net.Uri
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.extras.recognize
import de.reuschlerit.familyplaner.ui.phase3.DateButton
import de.reuschlerit.familyplaner.ui.phase3.TimeButton
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

private val DE = Locale.GERMANY
private val dateFmt = DateTimeFormatter.ofPattern("d. MMM yyyy", DE)
private val hm = DateTimeFormatter.ofPattern("HH:mm", DE)

@HiltViewModel
class LivingViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
    val api: ApiClient,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private fun <T> flow(type: String, ser: KSerializer<T>) = sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pantry = flow(RecordTypes.PANTRY_ITEM, PantryItemData.serializer())
    val stops = flow(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer())
    val dayPlans = flow(RecordTypes.DAY_PLAN, DayPlanData.serializer())
    val scenes = flow(RecordTypes.SMART_SCENE, SmartSceneData.serializer())
    val automations = flow(RecordTypes.SMART_AUTOMATION, SmartAutomationData.serializer())
    val devices = flow(RecordTypes.SMART_DEVICE, SmartDeviceData.serializer())
    val zones = flow(RecordTypes.ZONE, ZoneData.serializer())
    val shopping = flow(RecordTypes.SHOPPING_ITEM, ShoppingItemData.serializer())

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT
    fun canWrite(m: Module) = (me.value?.permissions?.get(m) ?: PermissionLevel.NONE) == PermissionLevel.WRITE
    val people: List<MemberDto> get() = members.value.filter { it.role != Role.DEVICE }
    val children: List<MemberDto> get() = members.value.filter { it.role == Role.CHILD }
    fun member(id: String?) = members.value.firstOrNull { it.id == id }

    fun <T> save(type: String, ser: KSerializer<T>, data: T, id: String? = null, msg: String? = null) = viewModelScope.launch {
        if (id == null) sync.save(type, ser, data) else sync.save(type, ser, data, id)
        msg?.let { Feedback.show(it) }
    }
    fun delete(id: String, msg: String = "Gelöscht") = viewModelScope.launch { sync.delete(id); Feedback.show(msg) }

    fun runScene(id: String, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        runCatching { api.runScene(id) }
            .onSuccess { r -> onDone(true); Feedback.show(if (r.failed == 0) "Szene gestartet ✓" else "Szene gestartet, ${r.failed} Geräte nicht erreicht") }
            .onFailure { onDone(false); Feedback.show(it.message ?: "Szene fehlgeschlagen") }
    }

    suspend fun lookup(code: String): ProductInfo? = runCatching { api.productLookup(code) }.getOrNull()

    private val _health = MutableStateFlow<ServerHealth?>(null)
    val health: StateFlow<ServerHealth?> = _health.asStateFlow()
    private val _healthError = MutableStateFlow<String?>(null)
    val healthError: StateFlow<String?> = _healthError.asStateFlow()
    /** 0.30.2: Der Server sucht gerade nach einer neuen Version. */
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    fun loadHealth() = viewModelScope.launch {
        if (_checking.value) return@launch
        val r = runCatching { api.serverHealth() }
        // Ein inzwischen gestartetes „Aktualisieren“ geht vor
        if (!_checking.value) showHealth(r)
    }

    /** „Aktualisieren“: erst nach der Suche nach einer neuen Version steht fest, ob der Server aktuell ist (0.30.2). */
    fun checkHealth() {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            try {
                val r = runCatching { api.serverHealth(check = true) }
                showHealth(r)
                Feedback.show(r.fold({ versionText(it) ?: "Server-Zustand aktualisiert ✓" }, { it.message ?: "Server nicht erreichbar" }))
            } finally { _checking.value = false }
        }
    }

    private fun showHealth(r: Result<ServerHealth>) {
        r.onSuccess { _health.value = it; _healthError.value = null; it.update?.let { u -> _update.value = u; if (u.running || u.requested) watchUpdate() } }
            .onFailure { _healthError.value = it.message }
    }

    // 0.19.0: Server-Update aus der App
    private val _update = MutableStateFlow<ServerUpdateState?>(null)
    val update: StateFlow<ServerUpdateState?> = _update.asStateFlow()
    private val _updateError = MutableStateFlow<String?>(null)
    val updateError: StateFlow<String?> = _updateError.asStateFlow()
    private var updateWatch: kotlinx.coroutines.Job? = null

    fun startServerUpdate(media: Boolean) = viewModelScope.launch {
        _updateError.value = null
        runCatching { api.requestServerUpdate(media) }
            .onSuccess { s -> _update.value = s ?: ServerUpdateState(requested = true, media = media); watchUpdate() }
            .onFailure { _updateError.value = it.message }
    }

    /** Fragt alle 5 s nach dem Stand. Während der Server neu startet, ist er kurz nicht erreichbar – das ist normal. */
    private fun watchUpdate() {
        if (updateWatch?.isActive == true) return
        updateWatch = viewModelScope.launch {
            val until = System.currentTimeMillis() + 90 * 60_000L
            var seenRunning = false
            while (System.currentTimeMillis() < until) {
                kotlinx.coroutines.delay(5_000)
                val s = runCatching { api.serverUpdateState() }.getOrNull() ?: continue
                _update.value = s
                if (s.running) seenRunning = true
                if (!s.running && !s.requested && (seenRunning || s.finishedAt != null)) { loadHealth(); break }
            }
        }
    }
}

// =====================================================================================
// Vorrat
// =====================================================================================

@Composable
fun PantryScreen(nav: NavHostController, vm: LivingViewModel = hiltViewModel()) {
    val items by vm.pantry.collectAsStateWithLifecycle()
    vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canWrite = vm.canWrite(Module.PANTRY)
    var edit by remember { mutableStateOf<Pair<String?, PantryItemData>?>(null) }
    var placeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val today = LocalDate.now()

    fun scan() {
        val opts = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build()
        GmsBarcodeScanning.getClient(context, opts).startScan()
            .addOnSuccessListener { b ->
                val code = b.rawValue?.filter { it.isDigit() }.orEmpty()
                if (!Pantry.validBarcode(code)) { Feedback.show("Barcode nicht lesbar."); return@addOnSuccessListener }
                Haptics.tap(context)
                val existing = items.firstOrNull { it.data.barcode == code }
                if (existing != null) { edit = existing.id to existing.data.copy(quantity = existing.data.quantity + 1); return@addOnSuccessListener }
                scope.launch {
                    val info = vm.lookup(code)
                    edit = null to PantryItemData(info?.name ?: "", barcode = code, brand = info?.brand, unit = info?.quantity, category = info?.category)
                    if (info?.found != true) Feedback.show("Produkt unbekannt – bitte Namen eintragen.")
                }
            }
            .addOnFailureListener { Feedback.show("Scanner nicht verfügbar (Google-Play-Dienste nötig): ${it.message ?: ""}") }
    }

    SubScaffold("Vorrat", nav, actions = {
        if (canWrite) IconButton(onClick = { scan() }) { Icon(Icons.Default.QrCodeScanner, "Barcode scannen") }
    }, fab = { if (canWrite) FloatingActionButton(onClick = { edit = null to PantryItemData("") }) { Icon(Icons.Default.Add, "Hinzufügen") } }) { pad ->
        val places = items.mapNotNull { it.data.place }.distinct().sorted()
        val shown = items.filter { placeFilter == null || it.data.place == placeFilter }
        val soon = Pantry.expiring(shown.map { it.data }, today, 3).toSet()
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (places.size > 1) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(placeFilter == null, { placeFilter = null }, label = { Text("Alles") })
                    places.forEach { p -> FilterChip(placeFilter == p, { placeFilter = p }, label = { Text(p) }) }
                }
            }
            if (items.isEmpty()) item {
                FpCard {
                    Text("Was ist zu Hause?", fontWeight = FontWeight.SemiBold)
                    Text("Mit dem Barcode-Scanner oben rechts Lebensmittel erfassen. Mit Mindesthaltbarkeit erinnert die App, bevor etwas abläuft. " +
                        "Ist etwas leer (oder unter dem Mindestbestand), steht es automatisch auf der Einkaufsliste; abgehakt im Laden kommt es wieder in den Vorrat.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            val bySoon = shown.filter { it.data in soon }.sortedBy { it.data.expiresOn }
            if (bySoon.isNotEmpty()) {
                item { SectionTitle("⏰ Bald aufbrauchen") }
                items(bySoon, key = { "s" + it.id }) { PantryRow(vm, it, canWrite, today) { edit = it.id to it.data } }
            }
            shown.filter { it.data !in soon }.groupBy { it.data.place ?: "Ohne Ort" }.toSortedMap().forEach { (place, list) ->
                item(key = "p-$place") { SectionTitle(place) }
                items(list.sortedBy { it.data.name.lowercase() }, key = { it.id }) { PantryRow(vm, it, canWrite, today) { edit = it.id to it.data } }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    edit?.let { (id, data) ->
        PantryDialog(data, isNew = id == null, onDelete = id?.let { { vm.delete(it); edit = null } }, onDismiss = { edit = null }) { d ->
            vm.save(RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), d, id, "Gespeichert ✓")
            edit = null
        }
    }
}

@Composable
private fun PantryRow(vm: LivingViewModel, item: Item<PantryItemData>, canWrite: Boolean, today: LocalDate, onClick: () -> Unit) {
    val p = item.data
    val left = Pantry.daysLeft(p, today)
    FpCard(onClick = if (canWrite) onClick else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val info = listOfNotNull(
                    p.brand, p.unit,
                    left?.let { d -> when { d < 0 -> "abgelaufen"; d == 0L -> "läuft heute ab"; d == 1L -> "läuft morgen ab"; d <= 30 -> "noch $d Tage"; else -> "bis " + LocalDate.parse(p.expiresOn).format(dateFmt) } },
                    if (p.onShoppingList) "🛒 auf der Liste" else null,
                )
                if (info.isNotEmpty()) Text(info.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = if (left != null && left <= 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (canWrite) IconButton(onClick = { vm.save(RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), p.copy(quantity = (p.quantity - 1).coerceAtLeast(0)), item.id) }) {
                Icon(Icons.Default.Remove, "Eins weniger")
            }
            Text("${p.quantity}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = if (Pantry.isLow(p)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (canWrite) IconButton(onClick = { vm.save(RecordTypes.PANTRY_ITEM, PantryItemData.serializer(), p.copy(quantity = p.quantity + 1), item.id) }) {
                Icon(Icons.Default.Add, "Eins mehr")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PantryDialog(p: PantryItemData, isNew: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (PantryItemData) -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var brand by remember { mutableStateOf(p.brand ?: "") }
    var qty by remember { mutableIntStateOf(p.quantity) }
    var unit by remember { mutableStateOf(p.unit ?: "") }
    var place by remember { mutableStateOf(p.place) }
    var expires by remember { mutableStateOf(p.expiresOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
    var min by remember { mutableIntStateOf(p.minQuantity) }
    var auto by remember { mutableStateOf(p.autoShopping) }
    var store by remember { mutableStateOf(p.store ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "In den Vorrat" else p.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Was? (z. B. Milch, Nudeln)") }, singleLine = true)
                OutlinedTextField(brand, { brand = it.take(60) }, label = { Text("Marke (optional)") }, singleLine = true)
                p.barcode?.let { Text("Barcode $it", style = MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Anzahl", Modifier.weight(1f))
                    IconButton(onClick = { qty = (qty - 1).coerceAtLeast(0) }) { Icon(Icons.Default.Remove, "weniger") }
                    Text("$qty", fontWeight = FontWeight.Bold)
                    IconButton(onClick = { qty += 1 }) { Icon(Icons.Default.Add, "mehr") }
                }
                OutlinedTextField(unit, { unit = it.take(20) }, label = { Text("Packung (z. B. 1 l, 500 g)") }, singleLine = true)
                Text("Wo?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Pantry.PLACES.forEach { pl -> FilterChip(place == pl, { place = if (place == pl) null else pl }, label = { Text(pl) }) }
                }
                Text("Mindestens haltbar bis", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateButton(expires ?: LocalDate.now().plusDays(7)) { expires = it }
                    if (expires != null) TextButton(onClick = { expires = null }) { Text("ohne") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auf die Einkaufsliste, wenn nur noch")
                        Text("0 = wenn leer", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { min = (min - 1).coerceAtLeast(0) }) { Icon(Icons.Default.Remove, "weniger") }
                    Text("$min", fontWeight = FontWeight.Bold)
                    IconButton(onClick = { min += 1 }) { Icon(Icons.Default.Add, "mehr") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Automatisch auf die Einkaufsliste", Modifier.weight(1f))
                    Switch(auto, { auto = it })
                }
                OutlinedTextField(store, { store = it.take(40) }, label = { Text("Laden (optional, z. B. Drogerie)") }, singleLine = true)
                onDelete?.let { TextButton(onClick = it) { Text("Aus dem Vorrat löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(p.copy(name = name.trim(), brand = brand.trim().ifEmpty { null }, quantity = qty, unit = unit.trim().ifEmpty { null }, place = place,
                    expiresOn = expires?.toString(), minQuantity = min, autoShopping = auto, store = store.trim().ifEmpty { null },
                    category = p.category ?: ShoppingCategories.guess(name)))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Abfahrten
// =====================================================================================

@Composable
fun DeparturesScreen(nav: NavHostController, vm: LivingViewModel = hiltViewModel()) {
    val stops by vm.stops.collectAsStateWithLifecycle()
    vm.me.collectAsStateWithLifecycle()
    val canWrite = vm.canWrite(Module.DEPARTURES)
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = LocalDateTime.now() } }
    var editStop by remember { mutableStateOf<Pair<String?, StopTimetableData>?>(null) }
    var editLine by remember { mutableStateOf<Triple<String, StopTimetableData, Int>?>(null) }

    SubScaffold("Abfahrten", nav, fab = {
        if (canWrite) FloatingActionButton(onClick = { editStop = null to StopTimetableData("") }) { Icon(Icons.Default.Add, "Haltestelle") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val next = Departures.next(stops.map { it.data }, now, emptySet(), 12)
            if (stops.isEmpty()) item {
                FpCard {
                    Text("Bus & Bahn vor der Haustür", fontWeight = FontWeight.SemiBold)
                    Text("Haltestelle anlegen, Linie hinzufügen und den Fahrplanaushang abfotografieren – die Abfahrtszeiten werden erkannt. " +
                        "Danach zeigt die App (und der Infoscreen) die nächsten Abfahrten mit Fußweg.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (next.isNotEmpty()) item { SectionTitle("Nächste Abfahrten") }
            items(next, key = { it.stop + it.line + it.direction + it.at }) { d ->
                val mins = Departures.inMinutes(d, now)
                FpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.emoji, fontSize = 26.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("${d.line} → ${d.direction}", fontWeight = FontWeight.SemiBold)
                            Text(d.stop + if (d.at.toLocalDate() != now.toLocalDate()) " · morgen" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(d.at.format(hm), fontWeight = FontWeight.Bold)
                            if (mins <= 60) Text("in $mins Min.", style = MaterialTheme.typography.bodySmall,
                                color = if (mins <= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (stops.isNotEmpty() && next.isEmpty()) item { EmptyHint("Heute keine Abfahrten mehr.") }
            if (stops.isNotEmpty()) item { SectionTitle("Haltestellen") }
            items(stops, key = { it.id }) { s ->
                FpCard(onClick = if (canWrite) ({ editStop = s.id to s.data }) else null) {
                    Text("🚏 ${s.data.stop}", fontWeight = FontWeight.SemiBold)
                    if (s.data.walkMinutes > 0) Text("${s.data.walkMinutes} Min. Fußweg", style = MaterialTheme.typography.bodySmall)
                    s.data.lines.forEachIndexed { i, l ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = canWrite) { editLine = Triple(s.id, s.data, i) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("${l.emoji} ${l.line} → ${l.direction}", Modifier.weight(1f))
                            Text((listOf(l.times[DayType.WEEKDAY].orEmpty().size) + (if (l.friday.isNotEmpty()) listOf(l.friday.size) else emptyList()) +
                                listOf(l.times[DayType.SATURDAY].orEmpty().size, l.times[DayType.SUNDAY].orEmpty().size)).joinToString(" / "), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (canWrite) TextButton(onClick = { editLine = Triple(s.id, s.data, -1) }) { Icon(Icons.Default.Add, null); Text(" Linie hinzufügen") }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    editStop?.let { (id, s) ->
        var name by remember(id) { mutableStateOf(s.stop) }
        var walk by remember(id) { mutableIntStateOf(s.walkMinutes) }
        AlertDialog(
            onDismissRequest = { editStop = null },
            title = { Text(if (id == null) "Neue Haltestelle" else "Haltestelle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name (z. B. Rathaus)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Fußweg: $walk Min.", Modifier.weight(1f))
                        IconButton(onClick = { walk = (walk - 1).coerceAtLeast(0) }) { Icon(Icons.Default.Remove, "weniger") }
                        IconButton(onClick = { walk = (walk + 1).coerceAtMost(60) }) { Icon(Icons.Default.Add, "mehr") }
                    }
                    if (id != null) TextButton(onClick = { vm.delete(id); editStop = null }) { Text("Haltestelle löschen", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.save(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer(), s.copy(stop = name.trim(), walkMinutes = walk), id, "Gespeichert ✓")
                    editStop = null
                }) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { editStop = null }) { Text("Abbrechen") } },
        )
    }
    editLine?.let { (id, s, index) ->
        LineDialog(s.lines.getOrNull(index) ?: TransitLine("", ""), isNew = index < 0,
            onDelete = if (index >= 0) ({
                vm.save(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer(), s.copy(lines = s.lines.filterIndexed { i, _ -> i != index }), id, "Linie gelöscht")
                editLine = null
            }) else null,
            onDismiss = { editLine = null }) { l ->
            val lines = if (index < 0) s.lines + l else s.lines.mapIndexed { i, o -> if (i == index) l else o }
            vm.save(RecordTypes.STOP_TIMETABLE, StopTimetableData.serializer(), s.copy(lines = lines), id, "Gespeichert ✓")
            editLine = null
        }
    }
}

@Composable
private fun LineDialog(l: TransitLine, isNew: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (TransitLine) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var line by remember { mutableStateOf(l.line) }
    var direction by remember { mutableStateOf(l.direction) }
    var emoji by remember { mutableStateOf(l.emoji) }
    val texts = remember { mutableStateMapOf<DayType, String>().apply { DayType.entries.forEach { put(it, l.times[it].orEmpty().joinToString(" ")) } } }
    var friday by remember { mutableStateOf(l.friday.joinToString(" ")) }
    // Ziel des Fotos: null = ganzer Aushang (alle Spalten), sonst nur dieses Feld ("FRIDAY" = Freitag)
    var ocrFor by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val camFile = remember { File(context.cacheDir, "scans").apply { mkdirs() }.let { File(it, "fahrplan.jpg") } }
    val camUri = remember { FileProvider.getUriForFile(context, context.packageName + ".files", camFile) }
    fun process(uri: Uri) {
        val target = ocrFor
        busy = true
        scope.launch {
            runCatching { de.reuschlerit.familyplaner.ui.extras.recognizeWords(context, uri) }
                .onSuccess { (t, words) ->
                    // 0.16.5: Ganzer Aushang mit Spalten (Mo–Do / Fr / Sa / So) → alle Felder auf einmal
                    val scan = Departures.parseTable(words)
                    if (scan != null && (scan.columns >= 2 || target == null)) {
                        texts[DayType.WEEKDAY] = scan.weekday.joinToString(" ")
                        friday = scan.friday.joinToString(" ")
                        if (scan.saturday.isNotEmpty() || target == null) texts[DayType.SATURDAY] = scan.saturday.joinToString(" ")
                        if (scan.sunday.isNotEmpty() || target == null) texts[DayType.SUNDAY] = scan.sunday.joinToString(" ")
                        if (line.isBlank()) scan.line?.let { line = it.take(12) }
                        if (direction.isBlank()) scan.direction?.let { direction = it }
                        Feedback.show(buildList {
                            add("${if (scan.splitFriday) "Mo–Do" else "Mo–Fr"} ${scan.weekday.size}")
                            if (scan.splitFriday) add("Fr ${scan.friday.size}")
                            add("Sa ${scan.saturday.size}"); add("So ${scan.sunday.size}")
                        }.joinToString(" · ", "Tabelle erkannt: ", " – bitte prüfen"))
                        return@onSuccess
                    }
                    val times = Departures.parseTimes(t)
                    when {
                        times.isEmpty() -> Feedback.show("Keine Uhrzeiten erkannt. Bitte den ganzen Aushang gerade und scharf fotografieren.")
                        target == "FRIDAY" -> { friday = times.joinToString(" "); Feedback.show("${times.size} Abfahrten erkannt – bitte prüfen") }
                        else -> {
                            texts[target?.let { DayType.valueOf(it) } ?: DayType.WEEKDAY] = times.joinToString(" ")
                            Feedback.show("${times.size} Abfahrten erkannt (keine Spalten gefunden) – bitte prüfen")
                        }
                    }
                }
                .onFailure { Feedback.show("Texterkennung fehlgeschlagen: ${it.message}") }
            busy = false
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) process(camUri) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { process(it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Linie hinzufügen" else "Linie ${l.line}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(line, { line = it.take(12) }, label = { Text("Linie") }, singleLine = true, modifier = Modifier.width(100.dp))
                    OutlinedTextField(direction, { direction = it.take(60) }, label = { Text("Richtung") }, singleLine = true)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("🚌", "🚆", "🚊", "🚇", "⛴️").forEach { e -> FilterChip(emoji == e, { emoji = e }, label = { Text(e) }) }
                }
                Text("Abfahrtszeiten (z. B. 6:05 6:25 6:45). Am einfachsten den ganzen Aushang abfotografieren: Die Spalten Montag – Donnerstag/Freitag, Samstag und Sonntag/Feiertag werden automatisch zugeordnet.",
                    style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { ocrFor = null; takePhoto.launch(camUri) }) { Text("📷 Ganzer Aushang") }
                    OutlinedButton(onClick = { ocrFor = null; pick.launch("image/*") }) { Text("🖼️ Aus Galerie") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                val split = friday.isNotBlank()
                DayType.entries.forEach { t ->
                    OutlinedTextField(texts[t].orEmpty(), { texts[t] = it }, label = { Text(if (t == DayType.WEEKDAY && split) "Montag – Donnerstag" else t.label) }, minLines = 2, maxLines = 5,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AssistChip(onClick = { ocrFor = t.name; takePhoto.launch(camUri) }, label = { Text("📷 Nur diese Spalte") })
                        AssistChip(onClick = { ocrFor = t.name; pick.launch("image/*") }, label = { Text("🖼️ Galerie") })
                        if (t != DayType.WEEKDAY) AssistChip(onClick = { texts[t] = texts[DayType.WEEKDAY].orEmpty() }, label = { Text(if (split) "wie Mo–Do" else "wie Mo–Fr") })
                    }
                    if (t == DayType.WEEKDAY) {
                        OutlinedTextField(friday, { friday = it }, label = { Text("Freitag (nur wenn abweichend)") }, minLines = 1, maxLines = 5,
                            placeholder = { Text("leer = wie Montag – Freitag") }, modifier = Modifier.fillMaxWidth())
                    }
                }
                onDelete?.let { TextButton(onClick = it) { Text("Linie löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = line.isNotBlank() && direction.isNotBlank(), onClick = {
                onSave(TransitLine(line.trim(), direction.trim(), emoji, DayType.entries.associateWith { Departures.parseTimes(texts[it].orEmpty()) },
                    friday = Departures.parseTimes(friday)))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Tagesablauf für Kinder
// =====================================================================================

private val TEMPLATES = mapOf(
    "🌅 Morgens" to listOf("🪥" to "Zähne putzen", "👕" to "Anziehen", "🥣" to "Frühstücken", "🎒" to "Schultasche packen", "👟" to "Schuhe & Jacke"),
    "🌙 Abends" to listOf("🧸" to "Aufräumen", "🛁" to "Waschen", "🪥" to "Zähne putzen", "🩲" to "Schlafanzug", "📖" to "Vorlesen"),
    "📚 Nach der Schule" to listOf("🍎" to "Snack", "📝" to "Hausaufgaben", "🎒" to "Tasche für morgen", "🎨" to "Spielen"),
)

@Composable
fun DayPlanScreen(nav: NavHostController, vm: LivingViewModel = hiltViewModel()) {
    val plans by vm.dayPlans.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var edit by remember { mutableStateOf<Pair<String?, DayPlanData>?>(null) }
    val today = LocalDate.now()
    val now = LocalDateTime.now()
    val mine = if (vm.isParent) plans else plans.filter { it.data.memberId == vm.myId }
    SubScaffold("Tagesablauf", nav, fab = {
        if (vm.isParent) FloatingActionButton(onClick = { edit = null to DayPlanData(vm.children.firstOrNull()?.id ?: "", "") }) { Icon(Icons.Default.Add, "Neuer Ablauf") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mine.isEmpty()) item {
                FpCard {
                    Text("Bildplan zum Abhaken", fontWeight = FontWeight.SemiBold)
                    Text(if (vm.isParent) "Für jedes Kind einen Ablauf anlegen, z. B. „Morgens“: Zähne putzen, anziehen, Schultasche packen. Die Kinder haken selbst ab – in ihrer App oder am Infoscreen."
                        else "Noch kein Ablauf für dich.", style = MaterialTheme.typography.bodySmall)
                }
            }
            val todays = mine.filter { DayPlans.today(it.data, today) }.sortedWith(compareBy({ !DayPlans.current(it.data, now) }, { it.data.title }))
            if (todays.isNotEmpty()) item { SectionTitle("Heute") }
            items(todays, key = { "t" + it.id }) { p ->
                val done = DayPlans.doneOn(p.data, today)
                val complete = DayPlans.complete(p.data, today)
                FpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.data.emoji} ${p.data.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (vm.isParent) Text(vm.member(p.data.memberId)?.name ?: "", style = MaterialTheme.typography.bodySmall)
                    }
                    if (complete) Text("🎉 Alles geschafft!", color = Color(0xFF2E7D32), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    p.data.steps.forEach { s ->
                        val ok = s.id in done
                        val canTick = vm.isParent || p.data.memberId == vm.myId
                        Surface(
                            onClick = {
                                if (!canTick) return@Surface
                                Haptics.tap(context)
                                vm.save(RecordTypes.DAY_PLAN, DayPlanData.serializer(), DayPlans.toggle(p.data, today, s.id), p.id)
                            },
                            enabled = canTick,
                            shape = RoundedCornerShape(14.dp),
                            color = if (ok) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        ) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(s.emoji, fontSize = 30.sp)
                                Text(s.text, Modifier.padding(start = 12.dp).weight(1f), style = MaterialTheme.typography.titleMedium,
                                    color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                                    tint = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline, modifier = Modifier.size(30.dp))
                            }
                        }
                    }
                }
            }
            if (vm.isParent && plans.isNotEmpty()) {
                item { SectionTitle("Alle Abläufe") }
                items(plans.sortedBy { (vm.member(it.data.memberId)?.name ?: "") + it.data.title }, key = { it.id }) { p ->
                    FpCard(onClick = { edit = p.id to p.data }) {
                        Text("${p.data.emoji} ${p.data.title} · ${vm.member(p.data.memberId)?.name ?: "?"}", fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(
                            "${p.data.steps.size} Schritte",
                            p.data.days.sorted().joinToString("") { listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")[it - 1] + " " }.trim(),
                            if (p.data.from != null && p.data.to != null) "${p.data.from}–${p.data.to}" else null,
                        ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    edit?.let { (id, p) ->
        DayPlanDialog(vm, p, isNew = id == null, onDelete = id?.let { { vm.delete(it); edit = null } }, onDismiss = { edit = null }) { d ->
            vm.save(RecordTypes.DAY_PLAN, DayPlanData.serializer(), d, id, "Gespeichert ✓")
            edit = null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPlanDialog(vm: LivingViewModel, p: DayPlanData, isNew: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (DayPlanData) -> Unit) {
    var member by remember { mutableStateOf(p.memberId) }
    var title by remember { mutableStateOf(p.title) }
    var emoji by remember { mutableStateOf(p.emoji) }
    var days by remember { mutableStateOf(p.days.toSet()) }
    var from by remember { mutableStateOf(p.from?.let { runCatching { LocalTime.parse(it) }.getOrNull() }) }
    var to by remember { mutableStateOf(p.to?.let { runCatching { LocalTime.parse(it) }.getOrNull() }) }
    val steps = remember { mutableStateListOf<DayPlanStep>().apply { addAll(p.steps) } }
    var newEmoji by remember { mutableStateOf("✅") }
    var newText by remember { mutableStateOf("") }
    val kids = vm.people.filter { it.role != Role.PARENT }.ifEmpty { vm.people }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Neuer Tagesablauf" else p.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Für", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { kids.forEach { m -> FilterChip(member == m.id, { member = m.id }, label = { Text(m.name) }) } }
                if (isNew && steps.isEmpty()) {
                    Text("Vorlage", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TEMPLATES.forEach { (name, list) ->
                            AssistChip(onClick = {
                                title = name.substringAfter(' '); emoji = name.substringBefore(' ')
                                steps.clear(); list.forEach { (e, t) -> steps += DayPlanStep(UUID.randomUUID().toString().take(8), t, e) }
                                if (name.contains("Abends")) days = (1..7).toSet()
                            }, label = { Text(name) })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Bild") }, singleLine = true, modifier = Modifier.width(80.dp))
                    OutlinedTextField(title, { title = it.take(40) }, label = { Text("Name (z. B. Morgens)") }, singleLine = true)
                }
                Text("An welchen Tagen?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEachIndexed { i, d ->
                        FilterChip((i + 1) in days, { days = if ((i + 1) in days) days - (i + 1) else days + (i + 1) }, label = { Text(d) })
                    }
                }
                Text("Zeitraum (optional – am Infoscreen nur dann groß)", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton(from ?: LocalTime.of(6, 30)) { from = it; if (to == null) to = it.plusHours(1) }
                    Text("bis")
                    TimeButton(to ?: LocalTime.of(7, 30)) { to = it; if (from == null) from = it.minusHours(1) }
                    if (from != null) TextButton(onClick = { from = null; to = null }) { Text("ganztags") }
                }
                Text("Schritte", style = MaterialTheme.typography.labelLarge)
                steps.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.emoji, fontSize = 22.sp)
                        Text(s.text, Modifier.padding(start = 8.dp).weight(1f))
                        IconButton(onClick = { if (i > 0) { val x = steps.removeAt(i); steps.add(i - 1, x) } }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, "nach oben") }
                        IconButton(onClick = { steps.removeAt(i) }) { Icon(Icons.Default.Close, "entfernen") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(newEmoji, { newEmoji = it.take(4) }, singleLine = true, modifier = Modifier.width(64.dp))
                    OutlinedTextField(newText, { newText = it.take(60) }, placeholder = { Text("Neuer Schritt") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(enabled = newText.isNotBlank(), onClick = {
                        steps += DayPlanStep(UUID.randomUUID().toString().take(8), newText.trim(), newEmoji.ifBlank { "✅" }); newText = ""
                    }) { Icon(Icons.Default.Add, "Schritt hinzufügen") }
                }
                onDelete?.let { TextButton(onClick = it) { Text("Ablauf löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && member.isNotBlank() && steps.isNotEmpty() && days.isNotEmpty(), onClick = {
                onSave(p.copy(memberId = member, title = title.trim(), emoji = emoji.ifBlank { "🌅" }, steps = steps.toList(), days = days.sorted(),
                    from = from?.format(hm), to = to?.format(hm)))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Smart-Home: Szenen und Automatik
// =====================================================================================

/** Szenen-Leiste für den Smart-Home-Bildschirm: ein Tipp startet die Szene. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneBar(vm: LivingViewModel = hiltViewModel()) {
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val runnable = scenes.filter { vm.isParent || (it.data.kidsMayRun && vm.canWrite(Module.SMART_HOME)) }
    if (runnable.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Szenen", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            runnable.forEach { s ->
                FilledTonalButton(onClick = {
                    Haptics.tap(context)
                    vm.runScene(s.id) { ok -> if (ok) Haptics.success(context) else Haptics.error(context) }
                }) { Text("${s.data.emoji} ${s.data.name}") }
            }
        }
    }
}

@Composable
fun SmartRulesScreen(nav: NavHostController, vm: LivingViewModel = hiltViewModel()) {
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    val automations by vm.automations.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val zones by vm.zones.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    var scene by remember { mutableStateOf<Pair<String?, SmartSceneData>?>(null) }
    var auto by remember { mutableStateOf<Pair<String?, SmartAutomationData>?>(null) }
    val names = devices.associate { it.data.entityId to it.data.name }
    SubScaffold("Szenen & Automatik", nav) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Szenen", Modifier.weight(1f))
                    TextButton(onClick = { scene = null to SmartSceneData("") }) { Icon(Icons.Default.Add, null); Text(" Szene") }
                }
            }
            if (scenes.isEmpty()) item { Text("Eine Szene schaltet mehrere Geräte auf einen Tipp, z. B. „Gute Nacht“: alle Lichter aus.", style = MaterialTheme.typography.bodySmall) }
            items(scenes, key = { it.id }) { s ->
                FpCard(onClick = { scene = s.id to s.data }) {
                    Text("${s.data.emoji} ${s.data.name}", fontWeight = FontWeight.SemiBold)
                    Text(s.data.actions.joinToString(", ") { SmartScenes.label(it, names) } + if (s.data.kidsMayRun) " · Kinder dürfen starten" else "",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Automatik nach Ort", Modifier.weight(1f))
                    TextButton(enabled = zones.isNotEmpty(), onClick = { auto = null to SmartAutomationData("", zoneId = zones.first().id) }) { Icon(Icons.Default.Add, null); Text(" Automatik") }
                }
            }
            if (zones.isEmpty()) item { Text("Zuerst unter Karte eine Zone „Zuhause“ anlegen.", style = MaterialTheme.typography.bodySmall) }
            else if (automations.isEmpty()) item {
                Text("Zum Beispiel: Wenn die erste Person nach Hause kommt und es dunkel ist → Flurlicht an. Wenn die letzte geht → alle Lichter aus. " +
                    "Funktioniert mit allen, die ihren Standort teilen.", style = MaterialTheme.typography.bodySmall)
            }
            items(automations, key = { it.id }) { a ->
                val zone = zones.firstOrNull { it.id == a.data.zoneId }?.data?.name ?: "?"
                FpCard(onClick = { auto = a.id to a.data }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.data.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Switch(a.data.active, { vm.save(RecordTypes.SMART_AUTOMATION, SmartAutomationData.serializer(), a.data.copy(active = it), a.id) })
                    }
                    val who = a.data.memberId?.let { vm.member(it)?.name }
                    Text(listOfNotNull(
                        a.data.trigger.label.replace("Bestimmte Person", who ?: "Person") + " ($zone)",
                        if (a.data.fromMinute != null && a.data.toMinute != null) "%02d:%02d–%02d:%02d".format(a.data.fromMinute!! / 60, a.data.fromMinute!! % 60, a.data.toMinute!! / 60, a.data.toMinute!! % 60) else null,
                        if (a.data.onlyDark) "nur bei Dunkelheit" else null,
                        a.data.sceneId?.let { id -> scenes.firstOrNull { it.id == id }?.data?.let { "→ ${it.emoji} ${it.name}" } },
                        a.data.actions.takeIf { it.isNotEmpty() }?.joinToString(", ") { SmartScenes.label(it, names) },
                    ).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    scene?.let { (id, s) ->
        SceneDialog(s, devices.map { it.data }, isNew = id == null, onDelete = id?.let { { vm.delete(it); scene = null } }, onDismiss = { scene = null }) { d ->
            vm.save(RecordTypes.SMART_SCENE, SmartSceneData.serializer(), d, id, "Gespeichert ✓"); scene = null
        }
    }
    auto?.let { (id, a) ->
        AutomationDialog(vm, a, scenes, zones, devices.map { it.data }, isNew = id == null, onDelete = id?.let { { vm.delete(it); auto = null } }, onDismiss = { auto = null }) { d ->
            vm.save(RecordTypes.SMART_AUTOMATION, SmartAutomationData.serializer(), d, id, "Gespeichert ✓"); auto = null
        }
    }
}

/** Geräte-Auswahl mit an/aus je Gerät; „Alle Lichter“ usw. als Sammel-Einträge. */
@Composable
private fun ActionPicker(devices: List<SmartDeviceData>, actions: MutableList<SmartAction>) {
    val options = listOf("light.*" to "💡 Alle Lichter", "switch.*" to "🔌 Alle Schalter", "media_player.*" to "📺 Alle Lautsprecher/TVs", "cover.*" to "🪟 Alle Rollläden") +
        devices.map { it.entityId to "${it.emoji} ${it.name}" }
    options.forEach { (entity, label) ->
        val cur = actions.firstOrNull { it.entityId == entity }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            listOf("on" to "an", "off" to "aus").forEach { (a, l) ->
                FilterChip(cur?.action == a, {
                    actions.removeAll { it.entityId == entity }
                    if (cur?.action != a) actions += SmartAction(entity, a)
                }, label = { Text(l) }, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun SceneDialog(s: SmartSceneData, devices: List<SmartDeviceData>, isNew: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (SmartSceneData) -> Unit) {
    var name by remember { mutableStateOf(s.name) }
    var emoji by remember { mutableStateOf(s.emoji) }
    var kids by remember { mutableStateOf(s.kidsMayRun) }
    val actions = remember { mutableStateListOf<SmartAction>().apply { addAll(s.actions) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Neue Szene" else s.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { emoji = it.take(4) }, label = { Text("Bild") }, singleLine = true, modifier = Modifier.width(80.dp))
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name (z. B. Gute Nacht)") }, singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kinder (mit Schreibrecht) und Infoscreen dürfen starten", Modifier.weight(1f))
                    Switch(kids, { kids = it })
                }
                Text("Was soll passieren?", style = MaterialTheme.typography.labelLarge)
                ActionPicker(devices, actions)
                onDelete?.let { TextButton(onClick = it) { Text("Szene löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && actions.isNotEmpty(), onClick = { onSave(SmartSceneData(name.trim(), emoji.ifBlank { "✨" }, actions.toList(), kids)) }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationDialog(
    vm: LivingViewModel, a: SmartAutomationData, scenes: List<Item<SmartSceneData>>, zones: List<Item<ZoneData>>, devices: List<SmartDeviceData>,
    isNew: Boolean, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (SmartAutomationData) -> Unit,
) {
    var name by remember { mutableStateOf(a.name) }
    var trigger by remember { mutableStateOf(a.trigger) }
    var zone by remember { mutableStateOf(a.zoneId) }
    var member by remember { mutableStateOf(a.memberId) }
    var scene by remember { mutableStateOf(a.sceneId) }
    var from by remember { mutableStateOf(a.fromMinute?.let { LocalTime.of(it / 60, it % 60) }) }
    var to by remember { mutableStateOf(a.toMinute?.let { LocalTime.of(it / 60, it % 60) }) }
    var dark by remember { mutableStateOf(a.onlyDark) }
    var notify by remember { mutableStateOf(a.notify) }
    val actions = remember { mutableStateListOf<SmartAction>().apply { addAll(a.actions) } }
    val needsMember = trigger == SmartTrigger.MEMBER_ARRIVES || trigger == SmartTrigger.MEMBER_LEAVES
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Neue Automatik" else a.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name (z. B. Licht beim Heimkommen)") }, singleLine = true)
                Text("Wann?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { SmartTrigger.entries.forEach { t -> FilterChip(trigger == t, { trigger = t }, label = { Text(t.label) }) } }
                if (needsMember) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.people.forEach { m -> FilterChip(member == m.id, { member = m.id }, label = { Text(m.name) }) }
                }
                Text("Wo?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { zones.forEach { z -> FilterChip(zone == z.id, { zone = z.id }, label = { Text(z.data.name) }) } }
                Text("Nur zu dieser Zeit (optional)", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton(from ?: LocalTime.of(17, 0)) { from = it; if (to == null) to = LocalTime.of(23, 0) }
                    Text("bis")
                    TimeButton(to ?: LocalTime.of(23, 0)) { to = it; if (from == null) from = LocalTime.of(17, 0) }
                    if (from != null) TextButton(onClick = { from = null; to = null }) { Text("immer") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Nur wenn es dunkel ist", Modifier.weight(1f)); Switch(dark, { dark = it }) }
                Text("Szene starten", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(scene == null, { scene = null }, label = { Text("keine") })
                    scenes.forEach { s -> FilterChip(scene == s.id, { scene = s.id }, label = { Text("${s.data.emoji} ${s.data.name}") }) }
                }
                Text("… und/oder Geräte schalten", style = MaterialTheme.typography.labelLarge)
                ActionPicker(devices, actions)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Eltern benachrichtigen, wenn geschaltet", Modifier.weight(1f)); Switch(notify, { notify = it }) }
                onDelete?.let { TextButton(onClick = it) { Text("Automatik löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (scene != null || actions.isNotEmpty()) && (!needsMember || member != null), onClick = {
                onSave(a.copy(name = name.trim(), trigger = trigger, zoneId = zone, memberId = if (needsMember) member else null, sceneId = scene, actions = actions.toList(),
                    fromMinute = from?.let { it.hour * 60 + it.minute }, toMinute = to?.let { it.hour * 60 + it.minute }, onlyDark = dark, notify = notify))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// =====================================================================================
// Server-Zustand
// =====================================================================================

/** Ergebnis der Versionsprüfung in einem Satz; null = Server älter als 0.30.2, der prüft nicht auf Wunsch. */
private fun versionText(s: ServerHealth): String? = when (s.versionCheck) {
    null -> null
    VersionCheck.OFF -> "Die Suche nach neuen Versionen ist auf dem Server abgeschaltet."
    VersionCheck.FAILED -> "Suche nach einer neuen Version fehlgeschlagen."
    VersionCheck.OK -> if (s.updateAvailable) "Neue Version ${s.latestVersion} verfügbar" else "Server ist aktuell ✓"
}

@Composable
fun ServerHealthScreen(nav: NavHostController, vm: LivingViewModel = hiltViewModel()) {
    val h by vm.health.collectAsStateWithLifecycle()
    val error by vm.healthError.collectAsStateWithLifecycle()
    val upd by vm.update.collectAsStateWithLifecycle()
    val updError by vm.updateError.collectAsStateWithLifecycle()
    val checking by vm.checking.collectAsStateWithLifecycle()
    var askUpdate by remember { mutableStateOf(false) }
    // 0.19.0: Auslastung alle 15 s auffrischen, solange die Seite offen ist
    LaunchedEffect(Unit) { while (true) { vm.loadHealth(); delay(15_000) } }
    val dt = DateTimeFormatter.ofPattern("d.M.yyyy HH:mm", DE)
    fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dt)
    fun gb(b: Long) = "%.1f GB".format(DE, b / 1_000_000_000.0)
    SubScaffold("Server-Zustand", nav, actions = {
        IconButton(onClick = { vm.checkHealth() }, enabled = !checking) {
            if (checking) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, "Aktualisieren")
        }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            error?.let { Text("⚠ $it", color = MaterialTheme.colorScheme.error) }
            val s = h ?: run { if (error == null) LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
            if (checking) FpCard {
                Text("Suche nach einer neuen Version …", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            } else if (error == null && (s.warnings.isEmpty() || s.versionCheck != null)) FpCard {
                if (s.warnings.isEmpty()) Text("✅ Alles in Ordnung", fontWeight = FontWeight.SemiBold)
                versionText(s)?.let { t ->
                    val ok = s.versionCheck == VersionCheck.OK
                    Text((if (ok) if (s.updateAvailable) "🆕 " else "✅ " else "ℹ️ ") + t.removeSuffix(" ✓"), fontWeight = if (ok) FontWeight.SemiBold else null)
                    s.latestCheckedAt?.let { Text("Zuletzt geprüft: ${at(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            // Die neue Version steht schon in der Karte darüber
            s.warnings.filterNot { s.versionCheck != null && it.startsWith("Neue Version ") }.forEach { w -> FpCard { Text("⚠ $w", color = MaterialTheme.colorScheme.error) } }
            FpCard {
                HealthRow("Server-Version", s.version + if (s.updateAvailable) " (neu: ${s.latestVersion})" else "")
                HealthRow("App auf dem Server", s.appVersionOnServer ?: "keine bereitgestellt")
                HealthRow("Läuft seit", at(s.startedAt))
                HealthRow("Datenbank", s.database)
            }
            // 0.19.0: Auslastung
            if (s.cpuPercent != null || s.memTotalBytes != null) FpCard {
                Text("Auslastung", fontWeight = FontWeight.SemiBold)
                s.cpuPercent?.let { cpu ->
                    HealthRow("Prozessor (CPU)", "%.0f %%".format(DE, cpu) + (s.cpuCores?.let { " · $it Kerne" } ?: ""))
                    LoadBar(cpu.toFloat() / 100f)
                }
                if (s.memUsedBytes != null && s.memTotalBytes != null) {
                    HealthRow("Arbeitsspeicher (RAM)", "${gb(s.memUsedBytes!!)} von ${gb(s.memTotalBytes!!)}")
                    LoadBar(s.memUsedBytes!!.toFloat() / s.memTotalBytes!!)
                }
                s.processMemBytes?.let { HealthRow("davon Familyplaner", "%.0f MB".format(DE, it / 1_000_000.0)) }
                s.load1?.let { HealthRow("Systemlast (1 Min.)", "%.2f".format(DE, it)) }
            }
            FpCard {
                HealthRow("Letzte Sicherung", s.lastBackupAt?.let { at(it) } ?: "keine gefunden")
                s.backupDir?.let { HealthRow("Ziel", it) }
                if (s.diskFreeBytes != null && s.diskTotalBytes != null) {
                    HealthRow("Speicher frei", "${gb(s.diskFreeBytes!!)} von ${gb(s.diskTotalBytes!!)}")
                    LinearProgressIndicator(progress = { 1f - s.diskFreeBytes!!.toFloat() / s.diskTotalBytes!! }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
            FpCard { HealthRow("Home Assistant", s.homeAssistant) }
            // 0.19.0: Server aus der App aktualisieren (wie „sudo familyplaner-update“ am Server)
            FpCard {
                Text("Server-Update", fontWeight = FontWeight.SemiBold)
                val u = upd ?: s.update
                if (u == null) {
                    Text("Noch nicht eingerichtet: einmal am Server „sudo familyplaner-update“ ausführen – danach geht das Update auch hier.", style = MaterialTheme.typography.bodySmall)
                } else {
                    val busy = u.running || u.requested
                    when {
                        busy -> {
                            Text(if (u.running) "Update läuft … " + (if (u.media == false) "(Sicherung ohne Fotos und Videos)" else "(Sicherung mit Fotos und Videos)") else "Update wird gestartet …")
                            Text("Der Server startet am Ende neu und ist dann kurz nicht erreichbar.", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                        }
                        u.ok == true -> Text("✅ Letztes Update erfolgreich" + (u.finishedAt?.let { " (${at(it)})" } ?: ""))
                        u.ok == false -> Text("⚠ Letztes Update fehlgeschlagen" + (u.finishedAt?.let { " (${at(it)})" } ?: ""), color = MaterialTheme.colorScheme.error)
                    }
                    if (u.log.isNotEmpty() && (busy || u.ok == false)) {
                        Text(u.log.takeLast(8).joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    updError?.let { Text("⚠ $it", color = MaterialTheme.colorScheme.error) }
                    Button(onClick = { askUpdate = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Text(if (s.updateAvailable) "Auf ${s.latestVersion} aktualisieren" else "Server aktualisieren")
                    }
                }
            }
            Text("Befehle für Sicherung und Update stehen in Serverbefehle.md.", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (askUpdate) AlertDialog(
        onDismissRequest = { askUpdate = false },
        title = { Text("Server aktualisieren?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Der Server holt den neuesten Stand, legt vorher eine Sicherung an, baut neu und startet neu. Das dauert einige Minuten; währenddessen ist die App kurz ohne Verbindung.")
                Text("Fotos und Videos (Medien) mitsichern?", fontWeight = FontWeight.SemiBold)
                Button(onClick = { askUpdate = false; vm.startServerUpdate(true) }, modifier = Modifier.fillMaxWidth()) { Text("Ja, mit Fotos und Videos") }
                OutlinedButton(onClick = { askUpdate = false; vm.startServerUpdate(false) }, modifier = Modifier.fillMaxWidth()) { Text("Nein, ohne Medien (schneller)") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { askUpdate = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun LoadBar(f: Float) {
    val v = f.coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { v }, modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
        color = if (v > .9f) MaterialTheme.colorScheme.error else if (v > .7f) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun HealthRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}
