package de.reuschlerit.familyplaner.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.push.UnifiedPush
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
private fun StatusRow(ok: Boolean?, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            when (ok) { true -> "✅"; false -> "⚠️"; null -> "ℹ️" },
            style = MaterialTheme.typography.titleMedium,
        )
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

// ====================== Standort teilen ======================

@SuppressLint("BatteryLife")
@Composable
fun LocationSettingsScreen(vm: FamilyViewModel, nav: NavHostController, mapVm: MapViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val settings by mapVm.settings.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) } // nach Rückkehr aus den Systemeinstellungen neu prüfen
    var explain by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val zones by mapVm.zones.collectAsStateWithLifecycle()
    // jede Minute neu laden: „gerade verborgen“ ändert sich mit Zeit und Ort
    LaunchedEffect(Unit) { while (true) { mapVm.loadSettings(); kotlinx.coroutines.delay(60_000) } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++; mapVm.restartSharing() }

    val fine = remember(tick) { mapVm.sharing.hasForegroundPermission() }
    val background = remember(tick) { mapVm.sharing.hasBackgroundPermission() }
    val battery = remember(tick) { mapVm.sharing.isIgnoringBatteryOptimizations() }
    val mine = settings.firstOrNull { it.memberId == vm.myId }

    val fgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++; mapVm.restartSharing() }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++; mapVm.restartSharing() }

    SubScaffold("Standort teilen", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FpCard {
                    Text("Dieses Handy", style = MaterialTheme.typography.titleMedium)
                    StatusRow(
                        mine?.let { it.sharing && (it.pausedUntil ?: 0) < System.currentTimeMillis() },
                        "Freigabe",
                        when {
                            mine == null -> "Wird geladen …"
                            !mine.sharing -> if (vm.isParent) "Ausgeschaltet" else "Von deinen Eltern ausgeschaltet"
                            (mine.pausedUntil ?: 0) > System.currentTimeMillis() -> "Pausiert bis " + mine.pausedUntil!!.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM, HH:mm", DE))
                            else -> "Dein Standort wird mit der Familie geteilt."
                        },
                    )
                    StatusRow(fine, "Standort-Berechtigung", if (fine) "Erteilt" else "Nötig, damit die Familie dich auf der Karte sieht", if (fine) null else "Erlauben") {
                        explain = "fine"
                    }
                    if (Build.VERSION.SDK_INT >= 29) StatusRow(
                        background, "„Immer erlauben“",
                        if (background) "Erteilt – Teilen läuft auch nach einem Neustart weiter" else "Für Sicherheitszonen und den Start nach einem Neustart nötig",
                        if (background || !fine) null else "Einstellen",
                    ) { explain = "background" }
                    StatusRow(
                        battery, "Akku-Optimierung", if (battery) "Ausgenommen – Android beendet die App nicht" else "Android kann das Teilen im Hintergrund stoppen",
                        if (battery) null else "Ausnehmen",
                    ) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))) }
                    }
                    ManufacturerHint()
                }
            }
            if (vm.isParent && mine != null) item {
                FpCard {
                    Text("Mein Standort", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Standort teilen", Modifier.weight(1f))
                        Switch(mine.sharing, { mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(sharing = it)) { e -> message = e } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Kinder dürfen meinen Standort sehen")
                            Text("Jedes Elternteil entscheidet das selbst.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(mine.visibleToChildren, { mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(visibleToChildren = it)) { e -> message = e } })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Auf Infoscreens zeigen")
                            Text("Tablets der Familie mit der Karte oder „Wer ist wo“ zeigen deinen Standort.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(mine.visibleOnInfoscreen, { mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(visibleOnInfoscreen = it)) { e -> message = e } })
                    }
                    Text("Pausieren", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AssistChip(onClick = { mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(pausedUntil = System.currentTimeMillis() + 3_600_000)) }, label = { Text("1 Std.") })
                        AssistChip(onClick = {
                            mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(pausedUntil = LocalDate.now().plusDays(1).atTime(7, 0).toMillis()))
                        }, label = { Text("bis morgen") })
                        if ((mine.pausedUntil ?: 0) > System.currentTimeMillis()) AssistChip(onClick = { mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(clearPause = true)) }, label = { Text("Fortsetzen") })
                    }
                }
            }
            // 0.23.0: nur sinnvoll, wenn Kinder den Standort überhaupt sehen dürfen
            if (vm.isParent && mine != null && mine.visibleToChildren) item {
                LocationHideCard(mine, zones, members.filter { it.role != Role.PARENT && it.role != Role.DEVICE }, { nav.navigate("zones") }) { h ->
                    message = null
                    mapVm.updateSettings(vm.myId!!, UpdateLocationSettings(hide = h)) { e -> message = e }
                }
            }
            if (vm.isParent) {
                val children = members.filter { it.role != Role.PARENT }
                if (children.isNotEmpty()) item { SectionTitle("Kinder") }
                items(children, key = { it.id }) { child ->
                    val s = settings.firstOrNull { it.memberId == child.id }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        MemberAvatar(child, 36.dp)
                        Text(child.name, Modifier.padding(start = 10.dp).weight(1f))
                        Switch(s?.sharing ?: true, { mapVm.updateSettings(child.id, UpdateLocationSettings(sharing = it)) { e -> message = e } })
                    }
                }
            } else item {
                Text(
                    "Deine Eltern legen fest, ob dein Standort geteilt wird. Du kannst deinen eigenen Verlauf unter Karte → Verlauf ansehen.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            me?.family?.let { fam ->
                if (fam.latitude != null && fam.longitude != null) item {
                    var progress by remember { mutableStateOf<String?>(null) }
                    FpCard {
                        Text("Offline-Karte", style = MaterialTheme.typography.titleMedium)
                        Text("Speichert die Karte rund um ${fam.placeName ?: "den Wohnort"} (ca. 8 × 8 km) auf diesem Handy.", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { mapVm.downloadOffline(fam.latitude!!, fam.longitude!!) { progress = it } }) { Text("Wohnort offline speichern") }
                        progress?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
            message?.let { item { ErrorText(it) } }
        }
    }

    // Erklär-Bildschirm vor jeder Berechtigung (Abschnitt 10)
    explain?.let { which ->
        AlertDialog(
            onDismissRequest = { explain = null },
            icon = { Icon(Icons.Default.LocationOn, null) },
            title = { Text(if (which == "fine") "Standort freigeben" else "Standort „Immer“ erlauben") },
            text = {
                Text(
                    if (which == "fine") "Damit deine Familie dich auf der Karte sieht und Sicherheitszonen funktionieren, braucht der Familyplaner deinen Standort. Er geht nur an euren eigenen Familien-Server – an niemanden sonst. Solange geteilt wird, zeigt Android dauerhaft einen Hinweis an."
                    else "Damit das Teilen auch nach einem Neustart des Handys weiterläuft und Zonen zuverlässig gemeldet werden, wähle auf der nächsten Seite „Immer zulassen“.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = null
                    if (which == "fine") fgLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    else if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }) { Text("Weiter") }
            },
            dismissButton = { TextButton(onClick = { explain = null }) { Text("Später") } },
        )
    }
}

/** Hinweise für Hersteller, die Hintergrund-Apps besonders hart beenden (11.1). */
@Composable
fun ManufacturerHint() {
    val maker = Build.MANUFACTURER.lowercase()
    val steps = when {
        "samsung" in maker -> "Samsung: Einstellungen → Akku → Hintergrundnutzungslimits → „Nie in Standby versetzte Apps“ → Familyplaner und ntfy hinzufügen."
        "xiaomi" in maker || "redmi" in maker || "poco" in maker -> "Xiaomi: App-Info → Akkusparmodus → „Keine Einschränkungen“; außerdem „Autostart“ für Familyplaner und ntfy einschalten."
        "huawei" in maker || "honor" in maker -> "Huawei/Honor: Einstellungen → Akku → App-Start → Familyplaner → „Manuell verwalten“, alle drei Schalter an (auch für ntfy)."
        "oneplus" in maker || "oppo" in maker || "realme" in maker -> "OnePlus/Oppo: App-Info → Akku → „Hintergrundaktivität zulassen“ bzw. „Nicht optimieren“ (auch für ntfy)."
        else -> null
    } ?: return
    Text("Tipp für dein Handy: $steps", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
}

// ====================== Benachrichtigungen: Einstellungen ======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String?, mapVm: MapViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val target = memberId ?: vm.myId ?: return
    val member = vm.member(target)
    val role = member?.role ?: Role.CHILD
    val editingChild = target != vm.myId
    var prefs by remember { mutableStateOf<NotificationPrefs?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var pickQuiet by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(target) { mapVm.prefs(target).onSuccess { prefs = it }.onFailure { message = it.message } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val locked = prefs?.lockedByParent == true && !vm.isParent

    fun save(p: NotificationPrefs) {
        prefs = p
        scope.launch { mapVm.savePrefs(target, p).onSuccess { prefs = it; message = null }.onFailure { message = it.message } }
    }

    SubScaffold(if (editingChild) "Benachrichtigungen: ${member?.name ?: ""}" else "Benachrichtigungen", nav) { pad ->
        val p = prefs
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!editingChild) item {
                val push = remember(tick) { mapVm.pushStatus() }
                val canPost = remember(tick) { Notifications.canPost(context) }
                val battery = remember(tick) { mapVm.sharing.isIgnoringBatteryOptimizations() }
                FpCard {
                    Text("Selbsttest", style = MaterialTheme.typography.titleMedium)
                    StatusRow(canPost, "Benachrichtigungen erlaubt", if (canPost) "Ja" else "In den Android-Einstellungen ausgeschaltet", if (canPost) null else "Öffnen") {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                    StatusRow(
                        push.ok, "Push über ntfy",
                        when {
                            push.ok -> "Verbunden – Benachrichtigungen kommen auch bei geschlossener App sofort"
                            push.distributors.isEmpty() -> "ntfy-App nicht installiert (nicht nötig, wenn die Dauerverbindung an ist)."
                            else -> "ntfy gefunden, Anmeldung läuft …"
                        },
                        when { push.ok -> null; push.distributors.isEmpty() -> "ntfy holen"; else -> "Erneut" },
                    ) {
                        if (push.distributors.isEmpty()) {
                            val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${UnifiedPush.NTFY_PACKAGE}"))
                            runCatching { context.startActivity(market) }.onFailure {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/${UnifiedPush.NTFY_PACKAGE}/")))
                            }
                        } else { mapVm.registerPush(); tick++ }
                    }
                    @SuppressLint("BatteryLife")
                    val batteryAction = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))) }
                        Unit
                    }
                    // Eigene Dauerverbindung: Anrufe und Meldungen kommen auch ohne ntfy bei geschlossener App sofort an
                    var live by remember { mutableStateOf(de.reuschlerit.familyplaner.push.LiveService.enabled(context)) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Dauerverbindung für Anrufe")
                            Text(
                                if (live) "An – Anrufe klingeln auch bei gesperrtem Handy und geschlossener App. Android zeigt dafür eine stille Benachrichtigung „Bereit für Anrufe“."
                                else "Aus – Anrufe kommen bei geschlossener App nur über ntfy an.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(live, { v -> live = v; de.reuschlerit.familyplaner.push.LiveService.setEnabled(context, v) })
                    }
                    StatusRow(battery, "Akku-Optimierung", if (battery) "Ausgenommen" else "Nötig für die Dauerverbindung – sonst trennt Android sie im Ruhezustand", if (battery) null else "Ausnehmen", batteryAction)
                    // App-Anrufe: Anrufbildschirm statt nur Benachrichtigung
                    val fullScreen = remember(tick) { de.reuschlerit.familyplaner.call.CallNotifier.canFullScreen(context) }
                    val overlay = remember(tick) { Settings.canDrawOverlays(context) }
                    StatusRow(fullScreen || overlay, "Anrufbildschirm bei gesperrtem Handy",
                        if (fullScreen) "Erlaubt" else if (overlay) "Erlaubt über „Über anderen Apps einblenden“"
                        else "Aus – Anrufe erscheinen nur als Benachrichtigung", if (fullScreen || overlay) null else "Erlauben") {
                        runCatching { context.startActivity(de.reuschlerit.familyplaner.call.CallNotifier.fullScreenSettings(context)) }
                    }
                    StatusRow(overlay, "Anrufbildschirm bei entsperrtem Handy", if (overlay) "Erlaubt" else "„Über anderen Apps einblenden“ erlauben, sonst nur Banner", if (overlay) null else "Erlauben") {
                        runCatching { context.startActivity(de.reuschlerit.familyplaner.call.CallNotifier.overlaySettings(context)) }
                    }
                    ManufacturerHint()
                    Button(onClick = { mapVm.sendTest { message = it } }, modifier = Modifier.padding(top = 6.dp)) { Text("Test-Benachrichtigung senden") }
                }
            }
            if (p == null) {
                item { message?.let { ErrorText(it) } ?: LinearProgressIndicator(Modifier.fillMaxWidth()) }
                return@LazyColumn
            }
            if (locked) item { Text("🔒 Deine Eltern haben diese Einstellungen festgelegt.", color = MaterialTheme.colorScheme.secondary) }
            if (vm.isParent && editingChild) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Für ${member?.name ?: "das Kind"} sperren", Modifier.weight(1f))
                    Switch(p.lockedByParent, { save(p.copy(lockedByParent = it)) })
                }
            }
            item {
                FpCard {
                    Text("Alle pausieren (außer SOS)", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AssistChip(enabled = !locked, onClick = { save(p.copy(pausedUntil = System.currentTimeMillis() + 3_600_000)) }, label = { Text("1 Std.") })
                        AssistChip(enabled = !locked, onClick = { save(p.copy(pausedUntil = LocalDate.now().plusDays(1).atTime(7, 0).toMillis())) }, label = { Text("bis morgen") })
                        if ((p.pausedUntil ?: 0) > System.currentTimeMillis()) AssistChip(enabled = !locked, onClick = { save(p.copy(pausedUntil = null)) }, label = { Text("Fortsetzen") })
                    }
                    p.pausedUntil?.takeIf { it > System.currentTimeMillis() }?.let {
                        Text("Pausiert bis " + it.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM, HH:mm", DE)), color = MaterialTheme.colorScheme.secondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Ruhezeit")
                            Text("Lautlos, außer SOS und Sicherheitszonen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(p.quietFrom != null, { on -> save(if (on) p.copy(quietFrom = 21 * 60, quietTo = 7 * 60) else p.copy(quietFrom = null, quietTo = null)) }, enabled = !locked)
                    }
                    if (p.quietFrom != null && p.quietTo != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !locked, onClick = { pickQuiet = "from" }) { Text("von %02d:%02d".format(p.quietFrom!! / 60, p.quietFrom!! % 60)) }
                        OutlinedButton(enabled = !locked, onClick = { pickQuiet = "to" }) { Text("bis %02d:%02d".format(p.quietTo!! / 60, p.quietTo!! % 60)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Inhalt auf dem Sperrbildschirm zeigen", Modifier.weight(1f))
                        Switch(p.showPreview, { save(p.copy(showPreview = it)) }, enabled = !locked)
                    }
                }
            }
            NotificationKind.entries.filter { it != NotificationKind.TEST && (!it.parentsOnly || role == Role.PARENT) }.groupBy { it.area }.forEach { (area, kinds) ->
                item(key = "area-$area") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Text(area, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        // Hauptschalter je Bereich
                        val switchable = kinds.filter { !it.mandatory }
                        if (switchable.isNotEmpty()) {
                            val allOn = switchable.all { p.enabled(it, role) }
                            TextButton(enabled = !locked, onClick = { save(p.copy(overrides = p.overrides + switchable.associateWith { !allOn })) }) {
                                Text(if (allOn) "Alle aus" else "Alle an")
                            }
                        }
                    }
                }
                items(kinds, key = { it.name }) { k ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(k.label + if (k.mandatory) " (nicht abschaltbar)" else "", Modifier.weight(1f))
                        Switch(p.enabled(k, role), { save(p.copy(overrides = p.overrides + (k to it))) }, enabled = !k.mandatory && !locked)
                    }
                }
            }
            if (p.mutedChats.any { it.value > System.currentTimeMillis() }) item {
                SectionTitle("Stummgeschaltete Chats")
                Text("${p.mutedChats.count { it.value > System.currentTimeMillis() }} Chat(s) – im Chat oben über ⋮ änderbar.", style = MaterialTheme.typography.bodySmall)
            }
            if (!editingChild) item {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) { Text("Töne und Vibration (Android-Einstellungen)") }
            }
            message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        }
    }
    pickQuiet?.let { which ->
        val p = prefs ?: return@let
        val init = (if (which == "from") p.quietFrom else p.quietTo) ?: 0

        val state = rememberTimePickerState(init / 60, init % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickQuiet = null },
            confirmButton = {
                TextButton(onClick = {
                    val v = state.hour * 60 + state.minute
                    save(if (which == "from") p.copy(quietFrom = v) else p.copy(quietTo = v))
                    pickQuiet = null
                }) { Text("OK") }
            },
            text = { TimePicker(state) },
        )
    }
}

// ====================== Benachrichtigungszentrale (11.4) ======================

private fun iconFor(kind: NotificationKind): ImageVector = when (kind) {
    NotificationKind.CHAT_DIRECT, NotificationKind.CHAT_GROUP, NotificationKind.CHAT_REPLY, NotificationKind.CHAT_REACTION, NotificationKind.CHAT_POLL -> Icons.Default.Forum
    NotificationKind.EVENT_CHANGED -> Icons.Default.Event
    NotificationKind.TASK_NEW, NotificationKind.TASK_DONE -> Icons.Default.TaskAlt
    NotificationKind.SHOPPING_NEW -> Icons.Default.ShoppingCart
    NotificationKind.PIN_NEW -> Icons.Default.PushPin
    NotificationKind.ZONE, NotificationKind.NOT_ARRIVED -> Icons.Default.Shield
    NotificationKind.BATTERY_LOW -> Icons.Default.BatteryAlert
    NotificationKind.SOS -> Icons.Default.Warning
    NotificationKind.FIND_PHONE -> Icons.Default.PhonelinkRing
    NotificationKind.CALL -> Icons.Default.Call
    NotificationKind.MISSED_CALL -> Icons.Default.PhoneMissed
    NotificationKind.SUBSCRIPTION -> Icons.Default.Autorenew
    NotificationKind.WASTE -> Icons.Default.DeleteOutline
    NotificationKind.POLL -> Icons.Default.HowToVote
    NotificationKind.TIME_CAPSULE -> Icons.Default.AutoStories
    NotificationKind.SHOP_NEARBY -> Icons.Default.Store
    NotificationKind.PANTRY -> Icons.Default.Kitchen
    NotificationKind.TICKET -> Icons.Default.ConfirmationNumber
    NotificationKind.GUARD_REQUEST, NotificationKind.GUARD_ALERT, NotificationKind.GUARD_ANSWER -> Icons.Default.AdminPanelSettings
    NotificationKind.SMART_AUTOMATION -> Icons.Default.AutoMode
    NotificationKind.JOIN_REQUEST -> Icons.Default.PersonAdd
    NotificationKind.TEST -> Icons.Default.Notifications
    NotificationKind.APP_UPDATE -> Icons.Default.SystemUpdate
    NotificationKind.RIDE_TAKEN, NotificationKind.RIDE_OPEN, NotificationKind.RIDE_REMINDER -> Icons.Default.DirectionsCar
    NotificationKind.BIRTHDAY -> Icons.Default.Cake
    NotificationKind.MEAL_WISH -> Icons.Default.Restaurant
    NotificationKind.ALLOWANCE -> Icons.Default.Savings
    NotificationKind.MED_REMINDER, NotificationKind.MED_MISSED -> Icons.Default.Medication
    NotificationKind.APPOINTMENT -> Icons.Default.MedicalServices
    NotificationKind.STANDING_ORDER, NotificationKind.BUDGET -> Icons.Default.AccountBalanceWallet
    NotificationKind.GALLERY -> Icons.Default.PhotoLibrary
    NotificationKind.CARE_GAP -> Icons.Default.BeachAccess
    NotificationKind.GAME_TURN, NotificationKind.GAME_OVER -> Icons.Default.SportsEsports
    NotificationKind.LEVEL_UP -> Icons.Default.EmojiEvents
}

@Composable
fun NotificationCenterScreen(vm: FamilyViewModel, nav: NavHostController, mapVm: MapViewModel = hiltViewModel()) {
    var list by remember { mutableStateOf(mapVm.cachedNotifications()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    // 0.16.4: gespeicherte Liste sofort zeigen; Fehler nur, wenn auch nichts gespeichert ist
    LaunchedEffect(reload) { mapVm.notifications().onSuccess { list = it; error = null }.onFailure { if (list == null) error = it.message } }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Verlauf leeren?") },
        text = { Text("Alle deine Benachrichtigungen werden gelöscht – auf allen deinen Geräten. Die anderen Familienmitglieder behalten ihre.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; mapVm.clearNotifications { err -> error = err; reload++ } }) { Text("Leeren") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Abbrechen") } },
    )

    SubScaffold("Benachrichtigungen", nav, actions = {
        if ((list?.unread ?: 0) > 0) TextButton(onClick = { mapVm.markAllRead { reload++ } }) { Text("Alle gelesen") }
        if (!list?.items.isNullOrEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.DeleteSweep, "Verlauf leeren") }
        IconButton(onClick = { nav.navigate("notification-settings") }) { Icon(Icons.Default.Settings, "Einstellungen") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            error?.let { item { ErrorText(it) } }
            val items = list?.items ?: emptyList()
            if (list != null && items.isEmpty()) item { EmptyHint("Keine Benachrichtigungen der letzten 30 Tage") }
            items(items, key = { it.id }) { n ->
                val actor = vm.member(n.actorId)
                ListItem(
                    modifier = Modifier.clickable {
                        mapVm.markRead(n.deepLink)
                        runCatching { nav.navigate(Uri.parse(n.deepLink)) }
                        reload++
                    },
                    leadingContent = {
                        if (actor != null) MemberAvatar(actor, 40.dp)
                        else Icon(iconFor(n.kind), null, tint = if (n.kind == NotificationKind.SOS) Color(0xFFC62828) else MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(n.title, fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold) },
                    supportingContent = { Text(n.text, maxLines = 2) },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(agoText(n.createdAt), style = MaterialTheme.typography.labelSmall)
                            if (!n.read) Badge(containerColor = MaterialTheme.colorScheme.primary)
                        }
                    },
                )
            }
        }
    }
}
