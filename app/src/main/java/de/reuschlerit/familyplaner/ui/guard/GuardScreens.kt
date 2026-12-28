@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.reuschlerit.familyplaner.ui.guard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import dagger.hilt.android.lifecycle.HiltViewModel
import de.reuschlerit.familyplaner.data.AccountRepository
import de.reuschlerit.familyplaner.data.ApiClient
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.data.SyncRepository
import de.reuschlerit.familyplaner.guard.GuardEngine
import de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.phase3.TimeButton
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import de.reuschlerit.familyplaner.ui.screens.label
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

// =====================================================================================
// Kindergeräte (0.13.0)
// =====================================================================================

@HiltViewModel
class GuardViewModel @Inject constructor(
    private val sync: SyncRepository,
    private val account: AccountRepository,
    val api: ApiClient,
) : ViewModel() {
    val me: StateFlow<MeResponse?> = account.me
    val members: StateFlow<List<MemberDto>> = account.members.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private fun <T> flow(type: String, ser: KSerializer<T>) = sync.observe(type, ser).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val rules = flow(RecordTypes.GUARD_RULES, DeviceRulesData.serializer())
    val statuses = flow(RecordTypes.GUARD_STATUS, DeviceStatusData.serializer())
    val requests = flow(RecordTypes.GUARD_REQUEST, GuardRequestData.serializer())
    val commands = flow(RecordTypes.GUARD_COMMAND, GuardCommandData.serializer())
    val settings = flow(RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer())

    val myId: String? get() = me.value?.member?.id
    val isParent: Boolean get() = me.value?.member?.role == Role.PARENT
    val children: List<MemberDto> get() = members.value.filter { it.role == Role.CHILD }
    fun member(id: String?) = members.value.firstOrNull { it.id == id }

    fun rulesOf(memberId: String, deviceId: String? = null) = rules.value.firstOrNull { it.data.memberId == memberId && it.data.deviceId == deviceId }?.data
    fun statusOf(memberId: String, deviceId: String? = null) = statuses.value.firstOrNull { it.data.memberId == memberId && it.data.deviceId == deviceId }?.data

    fun saveRules(r: DeviceRulesData, msg: String? = null) = viewModelScope.launch {
        sync.save(RecordTypes.GUARD_RULES, DeviceRulesData.serializer(), r, DeviceRulesData.idFor(r.memberId, r.deviceId))
        msg?.let { Feedback.show(it) }
    }

    /** 0.15.1: Geräte-Regeln entfernen – das Gerät folgt wieder den Regeln des Kontos. */
    fun removeDeviceRules(r: DeviceRulesData) = viewModelScope.launch {
        if (r.deviceId == null) return@launch
        sync.delete(DeviceRulesData.idFor(r.memberId, r.deviceId))
        Feedback.show("${r.deviceName ?: "Gerät"} folgt wieder den Regeln für alle Geräte")
    }

    /** Gerät, an das Befehle gehen (Bildschirm mit Geräte-Regeln offen); null = alle Geräte ohne eigene Regeln. */
    var commandDevice: String? = null

    fun command(memberId: String, kind: GuardCommandKind, value: Int? = null, text: String? = null) = viewModelScope.launch {
        sync.save(RecordTypes.GUARD_COMMAND, GuardCommandData.serializer(), GuardCommandData(memberId, kind, value, text, createdBy = myId,
            createdAt = System.currentTimeMillis(), deviceId = commandDevice))
        Feedback.show("„${kind.label}“ gesendet")
    }

    /** Angemeldete Geräte (für die Auswahl „Eigene Regeln“). */
    private val _devices = kotlinx.coroutines.flow.MutableStateFlow<List<DeviceDto>>(emptyList())
    val devices: StateFlow<List<DeviceDto>> = _devices
    fun loadDevices() = viewModelScope.launch { runCatching { api.devices() }.onSuccess { _devices.value = it } }

    fun decide(item: Item<GuardRequestData>, approve: Boolean, minutes: Int?, answer: String? = null) = viewModelScope.launch {
        sync.save(RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(),
            item.data.copy(status = if (approve) GuardRequestStatus.APPROVED else GuardRequestStatus.DENIED, approvedMinutes = minutes, answer = answer), item.id)
        Feedback.show(if (approve) "Freigegeben ✓" else "Abgelehnt")
    }

    fun setPin(pin: String?, minutes: Int) = viewModelScope.launch {
        val s = settings.value.firstOrNull()?.data ?: GuardSettingsData()
        sync.save(RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer(),
            s.copy(pin = pin, pinSet = pin != null || s.pinSet, pinUnlockMinutes = minutes), GuardSettingsData.ID)
        Feedback.show(if (pin != null) "Eltern-PIN gespeichert ✓" else "Gespeichert ✓")
    }

    fun removePin() = viewModelScope.launch {
        sync.save(RecordTypes.GUARD_SETTINGS, GuardSettingsData.serializer(), GuardSettingsData(pinSet = false), GuardSettingsData.ID)
        Feedback.show("Eltern-PIN entfernt")
    }

    fun startLive(memberId: String, source: LiveSource, onStarted: (String) -> Unit) = viewModelScope.launch {
        runCatching { api.guardLiveStart(LiveStartRequest(memberId, source)) }
            .onSuccess { onStarted(it.id) }.onFailure { Feedback.show(it.message ?: "Live-Ansicht nicht möglich") }
    }

    /** Alte erledigte Befehle und Anfragen aufräumen (Eltern). */
    fun cleanup() = viewModelScope.launch {
        if (!isParent) return@launch
        val now = System.currentTimeMillis()
        commands.value.filter { (it.data.doneAt ?: it.data.createdAt) < now - 2 * 86_400_000L && it.data.createdAt > 0 }.forEach { sync.delete(it.id) }
        requests.value.filter { it.data.status != GuardRequestStatus.PENDING && (it.data.decidedAt ?: 0) < now - 7 * 86_400_000L }.forEach { sync.delete(it.id) }
    }

    fun request(kind: GuardRequestKind, minutes: Int, message: String?) = viewModelScope.launch {
        val mid = myId ?: return@launch
        sync.save(RecordTypes.GUARD_REQUEST, GuardRequestData.serializer(), GuardRequestData(mid, kind, minutes = minutes, message = message?.ifBlank { null },
            createdAt = System.currentTimeMillis(), deviceId = GuardEngine.deviceId.takeIf { GuardEngine.deviceRules }))
        Feedback.show("Anfrage gesendet ✓")
    }
}

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when { ms <= 0 -> "nie"; m < 1 -> "gerade eben"; m < 60 -> "vor $m Min."; m < 1440 -> "vor ${m / 60} Std."; else -> "vor ${m / 1440} Tagen" }
}

/** Einstieg: Eltern sehen alle Kinder, Kinder ihr eigenes Handy. */
@Composable
fun GuardScreen(nav: NavHostController, vm: GuardViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(me) { vm.cleanup() }
    if (me != null && !vm.isParent) { ChildGuardScreen(nav, vm); return }
    var pinDialog by remember { mutableStateOf(false) }
    val pinSet = settings.firstOrNull()?.data?.pinSet == true
    SubScaffold("Kindergeräte", nav) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val kids = members.filter { it.role == Role.CHILD }
            if (kids.isEmpty()) item { EmptyHint("Noch keine Kinder in der Familie. Kinder über „Mitglied einladen“ hinzufügen.") }
            items(kids, key = { it.id }) { kid ->
                val r = rules.firstOrNull { it.data.memberId == kid.id && it.data.deviceId == null }?.data
                val st = statuses.firstOrNull { it.data.memberId == kid.id && it.data.deviceId == null }?.data
                val own = rules.count { it.data.memberId == kid.id && it.data.deviceId != null }
                val pending = requests.count { it.data.memberId == kid.id && it.data.status == GuardRequestStatus.PENDING }
                FpCard(onClick = { nav.navigate("guard/${kid.id}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(kid, 48.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(kid.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(summary(r, st), style = MaterialTheme.typography.bodySmall)
                            if (own > 0) Text("📱 $own ${if (own == 1) "Gerät" else "Geräte"} mit eigenen Regeln", style = MaterialTheme.typography.bodySmall)
                            if (st != null && r?.enabled == true && !st.protection.enforcing)
                                Text("⚠️ Schutz auf dem Handy nicht vollständig eingerichtet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (pending > 0) Badge { Text("$pending") }
                        if (r?.locked == true) Icon(Icons.Default.Lock, "Gesperrt", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                FpCard(onClick = { pinDialog = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Key, null)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text("Eltern-PIN", fontWeight = FontWeight.SemiBold)
                            Text(if (pinSet) "Festgelegt – damit gebt ihr am Kindgerät persönlich frei" else "Noch nicht festgelegt – nötig für die Freigabe direkt am Kindgerät",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Text("So geht's: Kind antippen → Kinderschutz einschalten. Danach auf dem Handy des Kindes den Familyplaner öffnen → Kindergeräte → Einrichtung.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
            }
        }
    }
    if (pinDialog) PinSettingsDialog(settings.firstOrNull()?.data, onDismiss = { pinDialog = false }, onRemove = { vm.removePin(); pinDialog = false }) { pin, minutes ->
        vm.setPin(pin, minutes); pinDialog = false
    }
}

private fun summary(r: DeviceRulesData?, st: DeviceStatusData?): String {
    if (r == null) return "Kinderschutz aus – antippen zum Einrichten"
    if (!r.enabled) return "Kinderschutz pausiert"
    val today = LocalDate.now()
    val used = if (st?.date == today.toString()) st.usedMinutes else 0
    val limit = Guard.limitFor(r, today)
    return listOfNotNull(
        if (limit != null) "${Guard.minutesText(used)} von ${Guard.minutesText(limit + Guard.extraMinutes(r, today))}" else "Heute ${Guard.minutesText(used)}",
        st?.battery?.let { "🔋 $it %" },
        st?.at?.let { "Stand ${ago(it)}" },
    ).joinToString(" · ")
}

@Composable
private fun PinSettingsDialog(s: GuardSettingsData?, onDismiss: () -> Unit, onRemove: () -> Unit, onSave: (String?, Int) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf(s?.pinUnlockMinutes ?: 30) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Eltern-PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mit dieser PIN gebt ihr am Handy eines Kindes persönlich frei (4–8 Ziffern). Sie wird nur verschlüsselt (als Hash) auf eurem Server gespeichert. " +
                    "Nach 5 falschen Versuchen ist 15 Minuten Pause, und ihr bekommt Bescheid.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text(if (s?.pinSet == true) "Neue PIN (leer = behalten)" else "PIN") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(8) }, label = { Text("PIN wiederholen") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (pin.isNotEmpty() && pin2.isNotEmpty() && pin != pin2) Text("Die PINs stimmen nicht überein.", color = MaterialTheme.colorScheme.error)
                Text("Freigabe per PIN gilt standardmäßig", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Guard.PIN_MINUTES.forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                }
                if (s?.pinSet == true) TextButton(onClick = onRemove) { Text("PIN entfernen", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val ok = (pin.isEmpty() && s?.pinSet == true) || (Guard.validPin(pin) && pin == pin2)
            TextButton(enabled = ok, onClick = { onSave(pin.ifEmpty { null }, minutes) }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ---------------- Ein Kind verwalten ----------------

private enum class GuardTab(val label: String) { OVERVIEW("Übersicht"), TIMES("Zeiten"), APPS("Apps"), DEVICE("Gerät"), MORE("Mehr") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardChildScreen(nav: NavHostController, memberId: String, vm: GuardViewModel = hiltViewModel()) {
    vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val rulesList by vm.rules.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    val commands by vm.commands.collectAsStateWithLifecycle()
    val kid = members.firstOrNull { it.id == memberId }
    // 0.15.1: Regeln für alle Geräte (null) oder eigene Regeln eines Geräts
    var device by rememberSaveable { mutableStateOf<String?>(null) }
    val devices by vm.devices.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadDevices() }
    val accountRules = rulesList.firstOrNull { it.data.memberId == memberId && it.data.deviceId == null }?.data
    val ownRules = rulesList.filter { it.data.memberId == memberId && it.data.deviceId != null }.map { it.data }
    val rules = if (device == null) accountRules else ownRules.firstOrNull { it.deviceId == device }
    val st = statuses.firstOrNull { it.data.memberId == memberId && it.data.deviceId == device }?.data
    SideEffect { vm.commandDevice = device }
    var tab by rememberSaveable { mutableStateOf(GuardTab.OVERVIEW) }
    var capsOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    val kidDevices = devices.filter { it.memberId == memberId }
    fun devName(id: String?) = ownRules.firstOrNull { it.deviceId == id }?.deviceName ?: kidDevices.firstOrNull { it.id == id }?.name ?: "Gerät"

    SubScaffold(kid?.name?.let { "Geräte von $it" } ?: "Kindergerät", nav) { pad ->
        if (!vm.isParent) { Box(Modifier.padding(pad).padding(24.dp)) { Text("Nur für Eltern.") }; return@SubScaffold }
        if (accountRules == null && ownRules.isEmpty()) {
            Column(Modifier.padding(pad).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Kinderschutz für ${kid?.name ?: "dieses Kind"}", style = MaterialTheme.typography.titleLarge)
                Text("Legt Bildschirmzeit, Sperrzeiten und App-Freigaben fest und steuert das Handy (Ton, Sperren, Nachricht, Live-Ansicht). " +
                    "Danach auf dem Kindgerät einmal die Einrichtung durchgehen.")
                Button(onClick = {
                    vm.saveRules(DeviceRulesData(memberId, dailyMinutes = 120, blockedTimes = listOf(Guard.PRESETS[0])), "Kinderschutz eingeschaltet ✓")
                }) { Text("Kinderschutz einschalten") }
                Text("Vorschlag: 2 Stunden pro Tag, Schlafenszeit 20–7 Uhr. Alles lässt sich danach ändern.", style = MaterialTheme.typography.bodySmall)
            }
            return@SubScaffold
        }
        Column(Modifier.padding(pad)) {
            // Geräte-Auswahl: alle Geräte (Konto) oder ein Gerät mit eigenen Regeln
            if (ownRules.isNotEmpty() || kidDevices.size > 1) FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(device == null, { device = null }, label = { Text("Alle Geräte") })
                ownRules.forEach { r -> FilterChip(device == r.deviceId, { device = r.deviceId }, label = { Text("📱 ${r.deviceName ?: devName(r.deviceId)}") }) }
                if (kidDevices.any { d -> ownRules.none { it.deviceId == d.id } }) AssistChip({ addOpen = true }, label = { Text("+ Eigene Regeln für ein Gerät") })
            }
            if (device != null && rules != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Nur für dieses Gerät. Bereiche: ${if (rules.modules.isEmpty()) "wie Konto" else "${rules.modules.size} begrenzt"}",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton({ capsOpen = true }) { Text("Bereiche") }
                TextButton({ vm.removeDeviceRules(rules); device = null }) { Text("Entfernen") }
            }
            if (rules == null) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (device == null) "Für die Geräte ohne eigene Regeln ist der Kinderschutz aus." else "Keine Regeln für dieses Gerät.")
                    Button(onClick = {
                        vm.saveRules(DeviceRulesData(memberId, dailyMinutes = 120, blockedTimes = listOf(Guard.PRESETS[0])), "Kinderschutz eingeschaltet ✓")
                    }) { Text("Kinderschutz einschalten") }
                }
                return@Column
            }
            ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                GuardTab.entries.forEach { t ->
                    val badge = if (t == GuardTab.OVERVIEW) requests.count { it.data.memberId == memberId && it.data.deviceId == device && it.data.status == GuardRequestStatus.PENDING } else 0
                    Tab(tab == t, { tab = t }, text = { Text(if (badge > 0) "${t.label} ($badge)" else t.label) })
                }
            }
            when (tab) {
                GuardTab.OVERVIEW -> OverviewTab(vm, rules, st, requests.filter { it.data.memberId == memberId && it.data.deviceId == device })
                GuardTab.TIMES -> TimesTab(vm, rules)
                GuardTab.APPS -> AppsTab(vm, rules, st)
                GuardTab.DEVICE -> DeviceTab(nav, vm, memberId, rules, st, commands.filter { it.data.memberId == memberId && it.data.deviceId == device }.sortedByDescending { it.data.createdAt })
                GuardTab.MORE -> MoreTab(vm, rules, st)
            }
        }
    }

    // Neues Gerät mit eigenen Regeln: startet als Kopie der Regeln für alle Geräte
    if (addOpen) AlertDialog(
        onDismissRequest = { addOpen = false },
        title = { Text("Eigene Regeln für …") },
        text = {
            Column {
                Text("Das Gerät folgt dann nur noch seinen eigenen Regeln (Zeiten, Apps, Startseite, Sperren). Start: Kopie der Regeln für alle Geräte.",
                    style = MaterialTheme.typography.bodySmall)
                kidDevices.filter { d -> ownRules.none { it.deviceId == d.id } }.forEach { d ->
                    TextButton(onClick = {
                        val base = accountRules ?: DeviceRulesData(memberId)
                        vm.saveRules(base.copy(deviceId = d.id, deviceName = d.name, grants = emptyList(), modules = emptyMap(), locked = false, screenLocked = false),
                            "Eigene Regeln für ${d.name} angelegt ✓")
                        device = d.id; addOpen = false
                    }) { Text("📱 ${d.name}") }
                }
            }
        },
        confirmButton = { TextButton({ addOpen = false }) { Text("Abbrechen") } },
    )

    // Bereiche auf diesem Gerät begrenzen (nie mehr als das Konto)
    if (capsOpen && rules != null) {
        var caps by remember { mutableStateOf(rules.modules) }
        AlertDialog(
            onDismissRequest = { capsOpen = false },
            title = { Text("Bereiche auf ${rules.deviceName ?: "diesem Gerät"}") },
            text = {
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    item { Text("Begrenzt die Rechte des Kontos nur auf diesem Gerät. Mehr als im Konto erlaubt geht nicht.", style = MaterialTheme.typography.bodySmall) }
                    items(Module.entries.filter { it !in Permissions.PARENT_ONLY }.sortedBy { it.label().lowercase() }) { m ->
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text(m.label(), style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(null to "Wie Konto", PermissionLevel.READ to "Nur lesen", PermissionLevel.NONE to "Aus").forEach { (lvl, label) ->
                                    FilterChip(caps[m] == lvl, { caps = if (lvl == null) caps - m else caps + (m to lvl) }, label = { Text(label) })
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ vm.saveRules(rules.copy(modules = caps), "Bereiche gespeichert ✓"); capsOpen = false }) { Text("Speichern") } },
            dismissButton = { TextButton({ capsOpen = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun OverviewTab(vm: GuardViewModel, r: DeviceRulesData, st: DeviceStatusData?, requests: List<Item<GuardRequestData>>) {
    val today = LocalDate.now()
    val used = if (st?.date == today.toString()) st.usedMinutes else 0
    val limit = Guard.limitFor(r, today)
    val extra = Guard.extraMinutes(r, today)
    val now = LocalDateTime.now()
    val window = Guard.activeWindow(r, now)
    val unlocked = Guard.unlockedUntil(r, System.currentTimeMillis())
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FpCard {
                Text("Heute", style = MaterialTheme.typography.labelLarge)
                Text(Guard.minutesText(used) + (limit?.let { " von ${Guard.minutesText(it + extra)}" } ?: ""), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (limit != null) LinearProgressIndicator(progress = { (used.toFloat() / (limit + extra).coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                val state = when {
                    r.screenLocked -> "🔒 Bildschirm gesperrt – nur mit Eltern-PIN"
                    !r.enabled -> "Kinderschutz pausiert"
                    unlocked != null -> "🔓 Frei bis ${Instant.ofEpochMilli(unlocked).atZone(ZoneId.systemDefault()).format(timeFmt)}"
                    r.locked -> "🔒 Gesperrt"
                    window != null -> "🌙 ${window.label ?: "Sperrzeit"} bis ${window.to}"
                    limit != null && used >= limit + extra -> "⏳ Zeit aufgebraucht"
                    else -> "✅ Freigegeben"
                }
                Text(state, fontWeight = FontWeight.SemiBold)
                st?.let { Text("Gerät: ${it.deviceName ?: "?"} · Stand ${ago(it.at)}" + (it.battery?.let { b -> " · 🔋 $b %" } ?: ""), style = MaterialTheme.typography.bodySmall) }
                if (st == null) Text("Das Kindgerät hat sich noch nicht gemeldet. Dort den Familyplaner öffnen → Kindergeräte → Einrichtung.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // 0.14.5: „Jetzt sperren“ = Bildschirm sperren (wie Gerät → Bildschirm → Sperren): Eltern-PIN, Tasten aus
                if (r.locked || r.screenLocked) Button(onClick = { vm.saveRules(r.copy(locked = false, screenLocked = false), "Entsperrt ✓") }) { Icon(Icons.Default.LockOpen, null); Spacer(Modifier.width(6.dp)); Text("Entsperren") }
                else Button(onClick = {
                    vm.saveRules(r.copy(screenLocked = true), "Gesperrt 🔒 – entsperren nur mit Eltern-PIN")
                    vm.command(r.memberId, GuardCommandKind.LOCK_SCREEN)
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.Lock, null); Spacer(Modifier.width(6.dp)); Text("Jetzt sperren")
                }
                listOf(15, 30, 60).forEach { m ->
                    OutlinedButton(onClick = {
                        vm.saveRules(r.copy(grants = r.grants + Grant(GrantKind.EXTRA_MINUTES, date = today.toString(), minutes = m, by = vm.myId, at = System.currentTimeMillis())),
                            "+${Guard.minutesText(m)} für heute ✓")
                    }) { Text("+$m Min.") }
                }
            }
            // 0.14.7: PIN-/Anfrage-Freigabe sofort beenden – danach gelten wieder alle Regeln, bis erneut freigegeben wird
            val appUnlocks = r.grants.count { it.kind == GrantKind.APP_UNTIL && (it.until ?: 0) > System.currentTimeMillis() }
            if (unlocked != null || appUnlocks > 0) Button(
                onClick = { vm.saveRules(Guard.endUnlocks(r), "Kinderschutz wieder aktiv 🔒"); vm.command(r.memberId, GuardCommandKind.REFRESH) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Default.Lock, null); Spacer(Modifier.width(6.dp))
                Text(if (unlocked != null) "Kinderschutz wieder aktivieren (Freigabe beenden)" else "PIN-Freigaben beenden ($appUnlocks)")
            }
        }
        val pending = requests.filter { it.data.status == GuardRequestStatus.PENDING }.sortedByDescending { it.data.createdAt }
        if (pending.isNotEmpty()) item { Text("Anfragen", style = MaterialTheme.typography.titleMedium) }
        items(pending, key = { it.id }) { q -> RequestCard(vm, q) }
        if (st != null && st.apps.isNotEmpty()) {
            item { Text("Heute genutzt", style = MaterialTheme.typography.titleMedium) }
            items(st.apps.take(15), key = { "u" + it.pkg }) { a ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label ?: a.pkg, Modifier.weight(1f))
                    Text(Guard.minutesText(a.minutes), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val done = requests.filter { it.data.status != GuardRequestStatus.PENDING }.sortedByDescending { it.data.decidedAt ?: 0 }.take(5)
        if (done.isNotEmpty()) {
            item { Text("Letzte Entscheidungen", style = MaterialTheme.typography.titleSmall) }
            items(done, key = { it.id }) { q ->
                Text("${if (q.data.status == GuardRequestStatus.APPROVED) "✅" else "❌"} ${q.data.kind.label}${q.data.appLabel?.let { " ($it)" } ?: ""} · ${vm.member(q.data.decidedBy)?.name ?: ""} · ${ago(q.data.decidedAt ?: 0)}",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
private fun RequestCard(vm: GuardViewModel, q: Item<GuardRequestData>) {
    var minutes by remember { mutableStateOf(q.data.minutes) }
    FpCard {
        Text("${q.data.kind.label}${q.data.appLabel?.let { ": $it" } ?: ""}", fontWeight = FontWeight.SemiBold)
        Text("Wünscht sich ${Guard.minutesText(q.data.minutes)} · ${ago(q.data.createdAt)}", style = MaterialTheme.typography.bodySmall)
        q.data.message?.let { Text("„$it“", style = MaterialTheme.typography.bodyMedium) }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(15, 30, 60, 120).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
            if (q.data.kind == GuardRequestKind.APP) FilterChip(minutes == 0, { minutes = 0 }, label = { Text("Dauerhaft") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.decide(q, true, minutes) }) { Text("Erlauben") }
            OutlinedButton(onClick = { vm.decide(q, false, null) }) { Text("Ablehnen") }
        }
    }
}

@Composable
private fun MinutesPicker(label: String, value: Int?, onChange: (Int?) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(Guard.minutesText(value))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(value != null, { onChange(if (it) 120 else null) })
            Spacer(Modifier.width(8.dp))
            if (value != null) Slider(value.toFloat(), { onChange((it / 15).toInt() * 15) }, valueRange = 0f..480f, steps = 31, modifier = Modifier.weight(1f))
            else Text("unbegrenzt", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TimesTab(vm: GuardViewModel, r: DeviceRulesData) {
    var weekday by remember(r.changedAt) { mutableStateOf(r.perDay[1] ?: r.dailyMinutes) }
    var weekend by remember(r.changedAt) { mutableStateOf(r.perDay[6] ?: r.dailyMinutes) }
    var windows by remember(r.changedAt) { mutableStateOf(r.blockedTimes) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val dirty = weekday != (r.perDay[1] ?: r.dailyMinutes) || weekend != (r.perDay[6] ?: r.dailyMinutes) || windows != r.blockedTimes
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FpCard {
                Text("Bildschirmzeit pro Tag", style = MaterialTheme.typography.titleMedium)
                Text("Zählt alle Apps außer „Immer erlaubt“ (z. B. Telefon) und dem Familyplaner.", style = MaterialTheme.typography.bodySmall)
                MinutesPicker("Montag – Freitag", weekday) { weekday = it }
                MinutesPicker("Samstag & Sonntag", weekend) { weekend = it }
            }
        }
        item { Text("Sperrzeiten", style = MaterialTheme.typography.titleMedium) }
        items(windows.size) { i ->
            val w = windows[i]
            FpCard(onClick = { editing = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(w.label ?: "Sperrzeit", fontWeight = FontWeight.SemiBold)
                        Text("${w.from} – ${w.to} · " + if (w.days.size == 7) "täglich" else w.days.joinToString { Guard.dayName(it) }, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { windows = windows.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Default.Delete, "Entfernen") }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Guard.PRESETS.filter { p -> windows.none { it.label == p.label } }.forEach { p ->
                    AssistChip(onClick = { windows = windows + p }, label = { Text("+ ${p.label} (${p.from}–${p.to})") })
                }
                AssistChip(onClick = { windows = windows + TimeWindow("18:00", "19:00", (1..7).toList(), "Sperrzeit"); editing = windows.size - 1 }, label = { Text("+ Eigene") })
            }
        }
        item {
            Button(enabled = dirty, onClick = {
                val per = buildMap { weekday?.let { v -> (1..5).forEach { put(it, v) } }; weekend?.let { v -> (6..7).forEach { put(it, v) } } }
                vm.saveRules(r.copy(dailyMinutes = null, perDay = per, blockedTimes = windows), "Zeiten gespeichert ✓")
            }, modifier = Modifier.fillMaxWidth()) { Text("Speichern") }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    editing?.let { i ->
        windows.getOrNull(i)?.let { w -> WindowDialog(w, onDismiss = { editing = null }) { nw -> windows = windows.mapIndexed { j, x -> if (j == i) nw else x }; editing = null } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WindowDialog(w: TimeWindow, onDismiss: () -> Unit, onSave: (TimeWindow) -> Unit) {
    var label by remember { mutableStateOf(w.label ?: "") }
    var from by remember { mutableStateOf(LocalTime.parse(w.from)) }
    var to by remember { mutableStateOf(LocalTime.parse(w.to)) }
    var days by remember { mutableStateOf(w.days.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sperrzeit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it.take(40) }, label = { Text("Name (z. B. Schule)") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("von"); TimeButton(from) { from = it }; Text("bis"); TimeButton(to) { to = it }
                }
                if (to <= from) Text("Geht über Mitternacht (endet am nächsten Morgen).", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { d -> FilterChip(d in days, { days = if (d in days) days - d else days + d }, label = { Text(Guard.dayName(d)) }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = days.isNotEmpty() && from != to, onClick = {
                onSave(TimeWindow(from.format(timeFmt), to.format(timeFmt), days.sorted(), label.trim().ifEmpty { null }))
            }) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun AppsTab(vm: GuardViewModel, r: DeviceRulesData, st: DeviceStatusData?) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<InstalledApp?>(null) }
    val usage = if (st?.date == LocalDate.now().toString()) st.apps.associate { it.pkg to it.minutes } else emptyMap()
    // Alle bekannten Apps: installierte plus solche mit Regel
    val known = (st?.installed.orEmpty() + r.apps.filter { a -> st?.installed?.none { it.pkg == a.pkg } != false }.map { InstalledApp(it.pkg, it.label ?: it.pkg) })
        .distinctBy { it.pkg }
    val list = known.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
        .sortedWith(compareBy({ r.apps.firstOrNull { a -> a.pkg == it.pkg }?.mode?.let { m -> if (m == AppMode.ALLOWED) 2 else 0 } ?: 1 }, { -(usage[it.pkg] ?: 0) }, { it.label.lowercase() }))
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Neue Apps erst freigeben", fontWeight = FontWeight.SemiBold)
                    Text("Neu installierte Apps bleiben gesperrt, bis ihr sie erlaubt (das Kind kann anfragen).", style = MaterialTheme.typography.bodySmall)
                }
                Switch(r.newAppsBlocked, { vm.saveRules(r.copy(newAppsBlocked = it)) })
            }
        }
        item { OutlinedTextField(query, { query = it }, placeholder = { Text("App suchen") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        if (known.isEmpty()) item { EmptyHint("Noch keine App-Liste. Sie kommt, sobald sich das Kindgerät gemeldet hat (Gerät → Status aktualisieren).") }
        items(list, key = { it.pkg }) { app ->
            val rule = r.apps.firstOrNull { it.pkg == app.pkg }
            val newApp = rule == null && r.newAppsBlocked
            Surface(onClick = { editing = app }, shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(usage[app.pkg]?.let { "heute ${Guard.minutesText(it)}" },
                            if (st?.installed?.none { it.pkg == app.pkg } == true) "nicht mehr installiert" else null).joinToString(" · ").ifEmpty { app.pkg },
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val (txt, col) = when {
                        newApp -> "Neu – gesperrt" to MaterialTheme.colorScheme.error
                        rule?.pinLocked == true -> "Gesperrt mit PIN" to MaterialTheme.colorScheme.error
                        rule?.mode == AppMode.BLOCKED -> "Gesperrt" to MaterialTheme.colorScheme.error
                        rule?.mode == AppMode.LIMITED -> "${Guard.minutesText(rule.dailyMinutes ?: 0)}/Tag" to Color(0xFFB45309)
                        rule?.mode == AppMode.ALWAYS -> "Immer erlaubt" to Color(0xFF15803D)
                        else -> "Erlaubt" to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(txt, color = col, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    editing?.let { app ->
        AppRuleDialog(app, r.apps.firstOrNull { it.pkg == app.pkg }, onDismiss = { editing = null }) { rule ->
            vm.saveRules(r.copy(apps = r.apps.filter { it.pkg != app.pkg } + rule), "${app.label}: ${if (rule.pinLocked) "Gesperrt mit PIN" else rule.mode.label}")
            editing = null
        }
    }
}

@Composable
private fun AppRuleDialog(app: InstalledApp, rule: AppRule?, onDismiss: () -> Unit, onSave: (AppRule) -> Unit) {
    // Auswahl: die vier Modi plus „Gesperrt mit PIN“ (= BLOCKED + pin), 0.14.3
    var choice by remember { mutableStateOf(if (rule?.pinLocked == true) "PIN" else (rule?.mode ?: AppMode.ALLOWED).name) }
    var minutes by remember { mutableStateOf(rule?.dailyMinutes ?: 30) }
    val options = listOf(
        Triple(AppMode.ALLOWED.name, AppMode.ALLOWED.label, "Zählt zur Bildschirmzeit"),
        Triple(AppMode.LIMITED.name, AppMode.LIMITED.label, "Eigenes Tageslimit (zusätzlich zur Bildschirmzeit)"),
        Triple(AppMode.BLOCKED.name, AppMode.BLOCKED.label, "Lässt sich nicht öffnen"),
        Triple("PIN", "Gesperrt mit PIN", "Öffnet sich erst nach Eingabe der Eltern-PIN am Kindgerät (PIN unter Kindergeräte → Eltern-PIN änderbar)"),
        Triple(AppMode.ALWAYS.name, AppMode.ALWAYS.label, "Auch bei Bildschirmsperre, „Gesperrt“ und Sperrzeit vom Sperrbildschirm aus nutzbar, zählt nicht zur Zeit"),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(app.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (key, label, hint) ->
                    Row(Modifier.fillMaxWidth().clickable { choice = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(choice == key, { choice = key })
                        Column { Text(label); Text(hint, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                if (choice == AppMode.LIMITED.name) {
                    Text("${Guard.minutesText(minutes)} pro Tag")
                    Slider(minutes.toFloat(), { minutes = ((it / 5).toInt() * 5).coerceAtLeast(5) }, valueRange = 5f..240f)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val mode = if (choice == "PIN") AppMode.BLOCKED else AppMode.valueOf(choice)
                onSave(AppRule(app.pkg, app.label, mode, if (mode == AppMode.LIMITED) minutes else null, pin = choice == "PIN"))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun DeviceTab(nav: NavHostController, vm: GuardViewModel, memberId: String, r: DeviceRulesData, st: DeviceStatusData?, commands: List<Item<GuardCommandData>>) {
    var messageOpen by remember { mutableStateOf(false) }
    var volume by remember(st?.volume) { mutableStateOf((st?.volume ?: 50).toFloat()) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FpCard {
                Text("Ton", style = MaterialTheme.typography.titleMedium)
                st?.ringer?.let { Text("Jetzt: " + when (it) { "SILENT" -> "Lautlos"; "VIBRATE" -> "Vibration"; else -> "Ton an" } + (st.volume?.let { v -> " · $v %" } ?: ""), style = MaterialTheme.typography.bodySmall) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { vm.command(memberId, GuardCommandKind.RINGER_NORMAL) }) { Icon(Icons.Default.VolumeUp, null); Spacer(Modifier.width(4.dp)); Text("Ton an") }
                    OutlinedButton(onClick = { vm.command(memberId, GuardCommandKind.RINGER_VIBRATE) }) { Icon(Icons.Default.Vibration, null); Spacer(Modifier.width(4.dp)); Text("Vibration") }
                    OutlinedButton(onClick = { vm.command(memberId, GuardCommandKind.RINGER_SILENT) }) { Icon(Icons.Default.VolumeOff, null); Spacer(Modifier.width(4.dp)); Text("Lautlos") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(volume, { volume = it }, valueRange = 0f..100f, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.command(memberId, GuardCommandKind.VOLUME, volume.toInt()) }) { Text("${volume.toInt()} % setzen") }
                }
            }
        }
        item {
            FpCard {
                Text("Bildschirm", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (r.screenLocked) Button(onClick = { vm.saveRules(r.copy(screenLocked = false), "Bildschirm entsperrt ✓") }) {
                        Icon(Icons.Default.LockOpen, null); Spacer(Modifier.width(4.dp)); Text("Entsperren")
                    } else OutlinedButton(onClick = {
                        vm.saveRules(r.copy(screenLocked = true), "Gesperrt 🔒 – entsperren nur mit Eltern-PIN")
                        vm.command(memberId, GuardCommandKind.LOCK_SCREEN)
                    }) { Icon(Icons.Default.ScreenLockPortrait, null); Spacer(Modifier.width(4.dp)); Text("Sperren") }
                    OutlinedButton(onClick = { messageOpen = true }) { Icon(Icons.Default.Message, null); Spacer(Modifier.width(4.dp)); Text("Nachricht") }
                    OutlinedButton(onClick = { vm.command(memberId, GuardCommandKind.RING) }) { Icon(Icons.Default.NotificationsActive, null); Spacer(Modifier.width(4.dp)); Text("Klingeln") }
                }
            }
        }
        item {
            FpCard {
                Text("Live ansehen", style = MaterialTheme.typography.titleMedium)
                Text("Das Kind sieht eine Anfrage und muss zustimmen. Während der Übertragung zeigt sein Handy einen Hinweis und kann jederzeit beenden (höchstens 10 Minuten).",
                    style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { vm.startLive(memberId, LiveSource.SCREEN) { nav.navigate("guard-live/$it") } }) { Icon(Icons.Default.ScreenShare, null); Spacer(Modifier.width(4.dp)); Text("Bildschirm") }
                    OutlinedButton(onClick = { vm.startLive(memberId, LiveSource.CAMERA_BACK) { nav.navigate("guard-live/$it") } }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(4.dp)); Text("Kamera hinten") }
                    OutlinedButton(onClick = { vm.startLive(memberId, LiveSource.CAMERA_FRONT) { nav.navigate("guard-live/$it") } }) { Icon(Icons.Default.CameraFront, null); Spacer(Modifier.width(4.dp)); Text("Kamera vorne") }
                }
            }
        }
        item {
            OutlinedButton(onClick = { vm.command(memberId, GuardCommandKind.REFRESH) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(4.dp)); Text("Status jetzt aktualisieren") }
        }
        if (commands.isNotEmpty()) item { Text("Zuletzt gesendet", style = MaterialTheme.typography.titleSmall) }
        items(commands.take(10), key = { it.id }) { c ->
            val d = c.data
            Text("${when (d.ok) { true -> "✅"; false -> "⚠️"; null -> "⏳" }} ${d.kind.label} · ${ago(d.createdAt)}" + (d.result?.let { " – $it" } ?: if (d.doneAt == null) " – wartet auf das Gerät" else ""),
                style = MaterialTheme.typography.bodySmall)
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    if (messageOpen) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { messageOpen = false },
            title = { Text("Nachricht auf den Bildschirm") },
            text = { OutlinedTextField(text, { text = it.take(300) }, label = { Text("z. B. Bitte zum Essen kommen!") }) },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { vm.command(memberId, GuardCommandKind.MESSAGE, text = text.trim()); messageOpen = false }) { Text("Senden") } },
            dismissButton = { TextButton(onClick = { messageOpen = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun MoreTab(vm: GuardViewModel, r: DeviceRulesData, st: DeviceStatusData?) {
    var lockMsg by remember(r.changedAt) { mutableStateOf(r.lockMessage ?: "") }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            FpCard {
                Text("Schutz auf dem Kindgerät", style = MaterialTheme.typography.titleMedium)
                val p = st?.protection
                if (p == null) Text("Noch keine Meldung vom Kindgerät.", style = MaterialTheme.typography.bodySmall)
                else {
                    ProtRow("Bedienungshilfe (erkennt geöffnete App)", p.accessibility)
                    ProtRow("Nutzungszugriff (misst Bildschirmzeit)", p.usageAccess)
                    ProtRow("Geräteadministrator (Bildschirm sperren)", p.deviceAdmin)
                    ProtRow("Bitte-nicht-stören-Zugriff (Lautlos)", p.dndAccess)
                    ProtRow("Über anderen Apps einblenden", p.overlay)
                    ProtRow("Geräteeigentümer (harte Sperren, optional)", p.deviceOwner)
                    st.appVersion?.let { Text("App-Version: $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item {
            FpCard {
                Text("Sperrhinweis", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(lockMsg, { lockMsg = it.take(200) }, label = { Text("Text bei „Gesperrt“ (optional)") }, modifier = Modifier.fillMaxWidth())
                TextButton(enabled = lockMsg != (r.lockMessage ?: ""), onClick = { vm.saveRules(r.copy(lockMessage = lockMsg.ifBlank { null }), "Gespeichert ✓") }) { Text("Speichern") }
            }
        }
        // 0.24.0
        item {
            FpCard {
                Text("Tasten nur mit Eltern-PIN", style = MaterialTheme.typography.titleMedium)
                val p = st?.protection
                SwitchRow("Ausschalten nur mit PIN", r.powerPin) { vm.saveRules(r.copy(powerPin = it), if (it) "Ausschalten nur mit PIN 🔒" else "Ausschalten wieder frei") }
                Text(when {
                    p?.deviceOwner == true && r.launcher -> "Das Ausschaltmenü öffnet sich nicht mehr. Android blendet dabei auch Schnelleinstellungen und App-Übersicht aus; Startseite und Benachrichtigungen bleiben."
                    p?.accessibility == true -> "Das Ausschaltmenü wird sofort wieder geschlossen. Ganz sicher ist es erst als Geräteeigentümer mit Familyplaner-Launcher."
                    else -> "Braucht am Kindgerät die Bedienungshilfe oder Geräteeigentümer mit Familyplaner-Launcher."
                }, style = MaterialTheme.typography.bodySmall)
                SwitchRow("Laut-/Leise-Tasten nur mit PIN", r.volumePin) { vm.saveRules(r.copy(volumePin = it), if (it) "Lautstärketasten gesperrt 🔒" else "Lautstärketasten wieder frei") }
                Text((if (p != null && !p.accessibility) "⚠️ Braucht am Kindgerät die Bedienungshilfe. " else "") +
                    "Beim Telefonieren bleiben die Tasten frei. Du kannst die Lautstärke unter „Gerät“ jederzeit einstellen.", style = MaterialTheme.typography.bodySmall)
                Text("PIN am Kindgerät: gesperrte Lautstärketaste gedrückt halten oder unten auf der Kinder-Startseite antippen.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            FpCard {
                Text("Nur als Geräteeigentümer", style = MaterialTheme.typography.titleMedium)
                Text(if (st?.protection?.deviceOwner == true) "Aktiv: Diese Einstellungen wirken auf dem Kindgerät." else
                    "Wirkt erst, wenn das Kindgerät als Geräteeigentümer eingerichtet ist (Zurücksetzen nötig, siehe Anleitung).", style = MaterialTheme.typography.bodySmall)
                SwitchRow("Familyplaner nicht deinstallierbar", r.blockUninstall) { vm.saveRules(r.copy(blockUninstall = it)) }
                SwitchRow("Kein abgesicherter Modus / Zurücksetzen", r.blockReset) { vm.saveRules(r.copy(blockReset = it)) }
                SwitchRow("Keine Apps installieren", r.blockInstall) { vm.saveRules(r.copy(blockInstall = it)) }
                SwitchRow("Kamera ausschalten", r.cameraDisabled) { vm.saveRules(r.copy(cameraDisabled = it)) }
                SwitchRow("Familyplaner-Launcher als Startseite", r.launcher) {
                    vm.saveRules(r.copy(launcher = it), if (it) "Kinder-Startseite wird am Kindgerät eingeschaltet" else "Kinder-Startseite aus – Hersteller-Startseite zurück")
                }
                Text("Aufgeräumte Startseite: Uhrzeit, Inhalt nach Wahl des Kindes, nur freigegebene Apps, Favoritenleiste. Das Kind kann sie nicht wechseln.",
                    style = MaterialTheme.typography.bodySmall)
                if (r.launcher) {
                    SwitchRow("Startseite: Notruf 112 / Polizei 110 anzeigen", r.launcherEmergency) { vm.saveRules(r.copy(launcherEmergency = it)) }
                    SwitchRow("Startseite: SOS-Knopf anzeigen", r.launcherSos) { vm.saveRules(r.copy(launcherSos = it)) }
                    Text("Der Sperrbildschirm zeigt den Notruf immer.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            FpCard {
                SwitchRow("Kinderschutz aktiv", r.enabled) { vm.saveRules(r.copy(enabled = it), if (it) "Kinderschutz an" else "Kinderschutz pausiert") }
                Text("Pausiert: keine Sperren und Limits, Befehle (Ton, Nachricht …) gehen weiter.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

@Composable
private fun ProtRow(label: String, on: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (on) "✅" else "❌"); Spacer(Modifier.width(8.dp)); Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Switch(value, onChange) }
}

// ---------------- Live-Ansicht (Eltern) ----------------

@Composable
fun GuardLiveScreen(nav: NavHostController, sessionId: String, vm: GuardViewModel = hiltViewModel()) {
    var info by remember { mutableStateOf<LiveInfo?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sessionId) {
        var lastSeq = -1L
        while (isActive) {
            val i = runCatching { vm.api.guardLiveInfo(sessionId) }.onFailure { error = it.message }.getOrNull()
            if (i != null) { info = i; error = null }
            if (i?.state == LiveState.ENDED || i?.state == LiveState.DECLINED) break
            if (i?.state == LiveState.ACTIVE && i.frameSeq != lastSeq) {
                runCatching { vm.api.guardLiveFrame(sessionId) }.getOrNull()?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.let { image = it.asImageBitmap() } }
                lastSeq = i.frameSeq
            }
            delay(600)
        }
    }
    // Beim Verlassen beenden
    DisposableEffect(sessionId) {
        onDispose { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { vm.api.guardLiveState(sessionId, LiveStateUpdate(LiveState.ENDED)) } } }
    }
    SubScaffold("Live-Ansicht", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().background(Color.Black), horizontalAlignment = Alignment.CenterHorizontally) {
            val st = info?.state
            Text(when (st) {
                null, LiveState.WAITING -> "Warte auf Zustimmung am Kindgerät …"
                LiveState.ACTIVE -> if (image == null) "Verbunden – erstes Bild kommt …" else "🔴 Live"
                LiveState.DECLINED -> "Abgelehnt" + (info?.message?.let { ": $it" } ?: "")
                LiveState.ENDED -> "Beendet" + (info?.message?.let { ": $it" } ?: "")
            }, color = Color.White, modifier = Modifier.padding(8.dp))
            error?.let { Text(it, color = Color(0xFFFCA5A5)) }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                image?.let { Image(it, "Live-Bild", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                if (image == null && (st == null || st == LiveState.WAITING || st == LiveState.ACTIVE)) CircularProgressIndicator()
            }
            Button(onClick = { nav.popBackStack() }, modifier = Modifier.padding(12.dp)) { Text(if (st == LiveState.ENDED || st == LiveState.DECLINED) "Schließen" else "Beenden") }
        }
    }
}

// ---------------- Kindgerät: „Mein Handy“ ----------------

@Composable
fun ChildGuardScreen(nav: NavHostController, vm: GuardViewModel) {
    val context = LocalContext.current
    val rules by GuardEngine.rules.collectAsStateWithLifecycle()
    val tick by GuardEngine.tick.collectAsStateWithLifecycle()
    val requests by vm.requests.collectAsStateWithLifecycle()
    var prot by remember { mutableStateOf(GuardEngine.protection(context)) }
    var askOpen by remember { mutableStateOf(false) }
    var pinOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) { prot = GuardEngine.protection(context); GuardEngine.refreshProtection() } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    SubScaffold("Mein Handy", nav) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val r = rules
            if (r == null) {
                item { EmptyHint("Für dein Handy haben Mama oder Papa keine Regeln festgelegt.") }
            } else {
                item {
                    key(tick) {
                        val today = LocalDate.now()
                        val used = GuardEngine.usedMinutes(r)
                        val rem = Guard.remaining(r, today, used)
                        val d = GuardEngine.decide(null)
                        FpCard {
                            Text("Heute", style = MaterialTheme.typography.labelLarge)
                            Text(if (rem != null) "Noch ${Guard.minutesText(rem)}" else "Keine Zeitgrenze", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text("Genutzt: ${Guard.minutesText(used)}", style = MaterialTheme.typography.bodySmall)
                            if (!d.allowed) Text(d.reason.label, color = MaterialTheme.colorScheme.error)
                            if (r.blockedTimes.isNotEmpty()) Text("Sperrzeiten: " + r.blockedTimes.joinToString { "${it.label ?: ""} ${it.from}–${it.to}".trim() }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { Button(onClick = { askOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("🙋 Mehr Zeit oder Entsperren anfragen") } }
                item { OutlinedButton(onClick = { pinOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("🔑 Eltern-PIN eingeben (Mama oder Papa)") } }
                val mine = requests.filter { it.data.memberId == vm.myId }.sortedByDescending { it.data.createdAt }.take(5)
                if (mine.isNotEmpty()) item { Text("Meine Anfragen", style = MaterialTheme.typography.titleSmall) }
                items(mine, key = { it.id }) { q ->
                    Text("${when (q.data.status) { GuardRequestStatus.PENDING -> "⏳"; GuardRequestStatus.APPROVED -> "✅"; GuardRequestStatus.DENIED -> "❌" }} ${q.data.kind.label}" +
                        (q.data.appLabel?.let { " ($it)" } ?: "") + " · ${ago(q.data.createdAt)}" + (q.data.answer?.let { " – „$it“" } ?: ""), style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Text("Einrichtung (einmalig, am besten mit Mama oder Papa)", style = MaterialTheme.typography.titleMedium) }
            item { SetupRow("Bedienungshilfe „Familyplaner Kinderschutz“", "Erkennt, welche App offen ist. Liest keine Inhalte.", prot.accessibility) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } }
            item { SetupRow("Nutzungszugriff", "Misst die Bildschirmzeit.", prot.usageAccess) {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}")).let { i ->
                    if (i.resolveActivity(context.packageManager) != null) i else Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS) })
            } }
            item { SetupRow("Geräteadministrator", "Für „Bildschirm sperren“ und Schutz vor Deinstallation.", prot.deviceAdmin) {
                context.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, KioskAdminReceiver::class.java))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Damit Mama und Papa den Bildschirm sperren können."))
            } }
            item { SetupRow("Bitte-nicht-stören-Zugriff", "Damit das Handy lautlos geschaltet werden kann.", prot.dndAccess) {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            } }
            item { SetupRow("Über anderen Apps einblenden", "Sperrbildschirm erscheint sofort.", prot.overlay) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            } }
            item {
                Text("Lässt sich die Bedienungshilfe nicht einschalten („Eingeschränkte Einstellung“)? Dann unter Einstellungen → Apps → Familyplaner → ⋮ (oben rechts) → " +
                    "„Eingeschränkte Einstellungen zulassen“ tippen und es erneut versuchen.", style = MaterialTheme.typography.bodySmall)
            }
            item {
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Text("App-Einstellungen öffnen") }
            }
            if (prot.deviceOwner) item { Text("✅ Als Geräteeigentümer eingerichtet – Sperren wirken auch ohne Bedienungshilfe.", style = MaterialTheme.typography.bodySmall) }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
    if (pinOpen) {
        var pin by remember { mutableStateOf("") }
        var minutes by remember { mutableStateOf(30) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pinOpen = false },
            title = { Text("Eltern-PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Guard.PIN_MINUTES.forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && Guard.validPin(pin), onClick = {
                    busy = true; error = null
                    scope.launch {
                        val r = GuardEngine.pinUnlock(pin, null, minutes)
                        busy = false
                        if (r.ok) { pinOpen = false; Feedback.show("Freigegeben für ${Guard.minutesText(minutes)} ✓") } else { error = r.message ?: "Falsche PIN."; pin = "" }
                    }
                }) { Text("Freigeben") }
            },
            dismissButton = { TextButton(onClick = { pinOpen = false }) { Text("Abbrechen") } },
        )
    }
    if (askOpen) {
        var kind by remember { mutableStateOf(GuardRequestKind.MORE_TIME) }
        var minutes by remember { mutableStateOf(30) }
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askOpen = false },
            title = { Text("Anfrage an Mama oder Papa") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(GuardRequestKind.MORE_TIME, GuardRequestKind.UNLOCK).forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text(k.label) }) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 60).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                    }
                    OutlinedTextField(text, { text = it.take(200) }, label = { Text("Warum? (optional)") })
                }
            },
            confirmButton = { TextButton(onClick = { vm.request(kind, minutes, text); askOpen = false }) { Text("Senden") } },
            dismissButton = { TextButton(onClick = { askOpen = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun SetupRow(title: String, text: String, done: Boolean, onClick: () -> Unit) {
    FpCard(onClick = if (done) null else onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (done) "✅" else "⬜", fontSize = 22.sp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
            if (!done) Text("Einrichten", color = MaterialTheme.colorScheme.primary)
        }
    }
}
