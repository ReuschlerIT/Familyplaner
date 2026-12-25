package de.reuschlerit.familyplaner.ui.infoscreen

import de.reuschlerit.familyplaner.shared.InfoGridPacker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.ErrorText
import de.reuschlerit.familyplaner.ui.components.QrCode
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import de.reuschlerit.familyplaner.ui.screens.loadBitmap
import de.reuschlerit.familyplaner.ui.screens.toJpeg
import de.reuschlerit.familyplaner.ui.theme.Accent
import de.reuschlerit.familyplaner.ui.theme.CornerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.withContext

/**
 * Mehr → Infoscreens (nur Eltern): Wand-Tablets als eigene Geräte hinzufügen, verbinden, einrichten und entfernen.
 * Ein Infoscreen ist kein Familienmitglied; er sieht nur, was er anzeigt, und hat selbst keine Einstellungen.
 */
@Composable
fun InfoscreensScreen(vm: FamilyViewModel, nav: NavHostController, pair: String = "") {
    val screens by vm.infoscreens.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var askName by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf<Pair<String, InviteDto>?>(null) }
    var remove by remember { mutableStateOf<MemberDto?>(null) }
    var remote by remember { mutableStateOf<MemberDto?>(null) }

    // 0.20.0: Status alle 5 Sekunden, solange die Seite offen ist (null = Server kennt ihn noch nicht oder nicht erreichbar)
    val status = rememberInfoscreenStatus(vm)
    var pairing by androidx.compose.runtime.saveable.rememberSaveable(pair) { mutableStateOf(pair) }
    val scanner = rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val t = r.contents ?: return@rememberLauncherForActivityResult
        if (PairLink.parse(t) != null) { error = null; pairing = t } else error = "Das ist kein QR-Code eines Infoscreens. Am Infoscreen „Als Infoscreen einrichten“ wählen."
    }

    fun invite(title: String, req: InviteCreateRequest) = scope.launch {
        runCatching { vm.api.createInvite(req) }.onSuccess { link = title to it }.onFailure { error = it.message }
    }

    SubScaffold("Infoscreens", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                ErrorText(error)
                Text(
                    "Ein Infoscreen ist ein Tablet an der Wand, das Termine, Aufgaben, Essensplan, Wetter und mehr für alle anzeigt. " +
                        "Er ist kein Familienmitglied, darf nichts ändern und zeigt keine Einstellungen. Alles legst du hier fest.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { askName = true }, modifier = Modifier.padding(top = 12.dp)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Infoscreen hinzufügen")
                }
                OutlinedButton(onClick = {
                    scanner.launch(com.journeyapps.barcodescanner.ScanOptions().setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                        .setPrompt("QR-Code am Infoscreen scannen").setBeepEnabled(false).setOrientationLocked(false))
                }) { Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(6.dp)); Text("QR-Code vom Infoscreen scannen") }
                Text("Für Rahmen ohne Kamera: dort „Als Infoscreen einrichten“ antippen und den gezeigten Code hier scannen.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (screens.isEmpty()) item { Text("Noch kein Infoscreen eingerichtet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
            items(screens, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().clickable { nav.navigate("infoscreen/${s.id}") }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tv, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(s.name, fontWeight = FontWeight.SemiBold)
                            StatusLine(status, s.id)
                            Text("Antippen zum Einrichten", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { remote = s }) { Icon(Icons.Default.SettingsRemote, "Starten / Aktualisieren") }
                        IconButton(onClick = { invite(s.name, InviteCreateRequest(Role.DEVICE, 60, forMemberId = s.id)) }) { Icon(Icons.Default.QrCode, "Tablet neu verbinden") }
                        IconButton(onClick = { remove = s }) { Icon(Icons.Default.Delete, "Entfernen") }
                    }
                }
            }
        }
    }

    PairLink.parse(pairing)?.let { p ->
        PairDialog(p, screens, onDismiss = { pairing = "" }) { name, existing ->
            val inv = vm.api.createInvite(InviteCreateRequest(Role.DEVICE, 30, prefillName = name, forMemberId = existing))
            val uri = inv.joinUri ?: return@PairDialog "Der Server hat keine Einladung geliefert."
            val err = de.reuschlerit.familyplaner.pairing.PairingClient.send(p, uri)
            if (err == null) vm.refresh() else runCatching { vm.api.revokeInvite(inv.id) }
            err
        }
    }

    // 0.16.2: Infoscreen aus der Ferne starten oder aktualisieren
    remote?.let { s ->
        var result by remember(s.id) { mutableStateOf<String?>(null) }
        fun send(action: String, ok: String) {
            result = "Wird gesendet …"
            scope.launch {
                result = runCatching { vm.api.deviceCommand(s.id, action) }.fold(
                    { if (it.notified > 0) ok else "Nicht gesendet." },
                    { "Fehler: ${it.message}" },
                )
            }
        }
        AlertDialog(
            onDismissRequest = { remote = null },
            icon = { Icon(Icons.Default.SettingsRemote, null) },
            title = { Text("Infoscreen „${s.name}“") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Der Befehl erreicht das Tablet über die Push-Verbindung, auch wenn die App dort geschlossen ist.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { send(DeviceCommands.START, "Gesendet – die App startet am Tablet.") }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("App starten und Display wecken")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { send(DeviceCommands.SCREEN_ON, "Gesendet – das Display geht an.") }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("☀️ Display an") }
                        OutlinedButton(onClick = { send(DeviceCommands.SCREEN_OFF, "Gesendet – das Display geht aus.") }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("🌙 Display aus") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { send(DeviceCommands.UNLOCK, "Gesendet – die Fixierung wird gelöst.") }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("🔓 Entsperren") }
                        OutlinedButton(onClick = { send(DeviceCommands.LOCK, "Gesendet – der Infoscreen wird wieder fixiert.") }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("🔒 Fixieren") }
                    }
                    OutlinedButton(onClick = { send(DeviceCommands.UPDATE, "Gesendet – das Tablet lädt die neueste Version.") }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.SystemUpdate, null); Spacer(Modifier.width(6.dp)); Text("App aktualisieren")
                    }
                    Text("Ohne Geräteverwaltung muss am Tablet einmal „Über anderen Apps einblenden“ erlaubt sein, damit die App von selbst " +
                        "nach vorn kommt, und beim Update dort jemand „Installieren“ tippen. Als verwaltetes Gerät geht beides ohne Tippen. " +
                        "„Display aus“ wirkt dort sofort; ohne Geräteverwaltung wird der Bildschirm zuerst schwarz und Android schaltet ihn nach seiner eigenen Wartezeit aus. " +
                        "Das Tablet braucht dafür Version 0.19.7. " +
                        "„Entsperren“ löst die Fixierung (ab 0.19.10), bis du wieder fixierst oder das Tablet neu startet. " +
                        "Direkt am Tablet: Bildschirm antippen, dann die Home-Taste unten 5 Sekunden halten.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    result?.let { Text(it, fontWeight = FontWeight.Bold) }
                }
            },
            confirmButton = { TextButton(onClick = { remote = null }) { Text("Schließen") } },
        )
    }

    if (askName) {
        var name by remember { mutableStateOf("Infoscreen") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Infoscreen hinzufügen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Name, z. B. „Flur“ oder „Küche“:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(name, { name = it.take(40) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    askName = false
                    invite(name.trim(), InviteCreateRequest(Role.DEVICE, 60, prefillName = name.trim()))
                }) { Text("Code erzeugen") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("Abbrechen") } },
        )
    }

    link?.let { (title, inv) ->
        AlertDialog(
            onDismissRequest = { link = null; vm.refresh() },
            title = { Text("Tablet oder PC verbinden: $title") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auf dem Tablet den Familyplaner installieren und öffnen → „Mit Einladung beitreten“ → QR-Code scannen oder Code eingeben. " +
                        "Ein Name muss dort nicht eingegeben werden. Gilt 60 Minuten und nur einmal.", style = MaterialTheme.typography.bodySmall)
                    Text(inv.code ?: "", fontFamily = FontFamily.Monospace, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    inv.joinUri?.let { QrCode(it, 200.dp) }
                    vm.api.infoscreenWebUrl()?.let { url ->
                        Text("Am PC (Windows, Linux, Mac) im Browser öffnen und denselben Code eingeben:", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp))
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(url, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { link = null; vm.refresh() }) { Text("Fertig") } },
            dismissButton = { TextButton(onClick = { scope.launch { runCatching { vm.api.revokeInvite(inv.id) }; link = null } }) { Text("Widerrufen") } },
        )
    }

    remove?.let { s ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("„${s.name}“ entfernen?") },
            text = { Text("Das Tablet wird sofort abgemeldet und zeigt nichts mehr an. Der Kioskmodus endet, sobald es sich das nächste Mal meldet.") },
            confirmButton = { TextButton(onClick = { remove = null; vm.removeMember(s.id) { e -> error = e } }) { Text("Entfernen") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Abbrechen") } },
        )
    }
}

/** Status aller Infoscreens; null, solange keiner geladen werden konnte. */
@Composable
private fun rememberInfoscreenStatus(vm: FamilyViewModel): Map<String, InfoscreenStatus>? {
    var status by remember { mutableStateOf<Map<String, InfoscreenStatus>?>(null) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                status = runCatching { vm.api.infoscreenStatus() }.getOrNull()?.associateBy { it.memberId }
                kotlinx.coroutines.delay(5_000)
            }
        }
    }
    return status
}

/** Grüner Punkt „Verbunden“ oder roter Punkt „Getrennt“, dazu die Adresse im Heimnetz. */
@Composable
private fun StatusLine(status: Map<String, InfoscreenStatus>?, id: String) {
    val s = status?.get(id)
    val color = when { s == null -> Color.Gray; s.connected -> Color(0xFF2E9E4F); else -> Color(0xFFD93025) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(when { s == null -> "Status unbekannt"; s.connected -> "Verbunden"; else -> "Getrennt" }, style = MaterialTheme.typography.bodyMedium)
    }
    if (s != null) Text("IP: " + (s.ip ?: "noch nicht gemeldet"), style = MaterialTheme.typography.bodySmall)
    if (s != null && !s.connected && s.lastSeen > 0) Text("Zuletzt gesehen: ${seen(s.lastSeen)}", style = MaterialTheme.typography.bodySmall)
}

private fun seen(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
    .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")) + " Uhr"

/** Nach dem Scannen: neuer Infoscreen oder einen vorhandenen neu verbinden. [connect] liefert null bei Erfolg, sonst den Fehler. */
@Composable
private fun PairDialog(link: PairLink, screens: List<MemberDto>, onDismiss: () -> Unit, connect: suspend (name: String?, existing: String?) -> String?) {
    var name by remember { mutableStateOf("Infoscreen") }
    var existing by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Default.Tv, null) },
        title = { Text(if (done) "Verbunden ✓" else "Infoscreen verbinden") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (done) Text("Der Infoscreen ist verbunden und lädt jetzt eure Daten. Fragt er nach dem Anheften, dort „OK“ antippen.")
                else {
                    Text("${link.device.ifBlank { "Gerät" }} · ${link.ips.joinToString(" / ")}", style = MaterialTheme.typography.bodySmall)
                    if (screens.isNotEmpty()) Chips(listOf("" to "Neuer Infoscreen") + screens.map { it.id to it.name }, existing) { existing = it }
                    if (existing.isEmpty()) OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name, z. B. Flur oder Küche") }, singleLine = true, enabled = !busy,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                    else Text("Das Gerät übernimmt die Einstellungen dieses Infoscreens.", style = MaterialTheme.typography.bodySmall)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    ErrorText(error)
                }
            }
        },
        confirmButton = {
            if (done) TextButton(onClick = onDismiss) { Text("Fertig") }
            else TextButton(enabled = !busy && (existing.isNotEmpty() || name.isNotBlank()), onClick = {
                busy = true; error = null
                scope.launch {
                    error = try { connect(name.trim().takeIf { existing.isEmpty() }, existing.ifEmpty { null }) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { e.message ?: "Unbekannter Fehler" }
                    busy = false; done = error == null
                }
            }) { Text("Verbinden") }
        },
        dismissButton = { if (!done) TextButton(enabled = !busy, onClick = onDismiss) { Text("Abbrechen") } },
    )
}

private data class CardRow(val key: String, val title: String, val visible: Boolean)

/** Alle Einstellungen eines Infoscreens: Karten, Design, Hintergrund, Schrift, Wetter, Nachtruhe – mit Vorschau. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InfoscreenSettingsScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String) {
    val screens by vm.infoscreens.collectAsStateWithLifecycle()
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val name = screens.firstOrNull { it.id == memberId }?.name ?: "Infoscreen"
    val saved = layouts.firstOrNull { it.data.memberId == memberId }?.data
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cfg by remember(saved == null) { mutableStateOf(saved?.info ?: InfoscreenConfig()) }
    var rows by remember(saved == null) {
        mutableStateOf(HomeLayouts.INFO_CARDS.let { all ->
            HomeLayouts.infoCardsAll(saved).map { (k, vis) -> CardRow(k, all.first { it.first == k }.second, vis) }
        })
    }
    var editCard by remember { mutableStateOf<String?>(null) }
    val members by vm.members.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    val avm: InfoAppsViewModel = hiltViewModel()
    val wasteSettings by avm.wasteSettings.collectAsStateWithLifecycle()
    val wastePlaces = Waste.places(wasteSettings.firstOrNull()?.data ?: WasteSettingsData())
    var sensors by remember { mutableStateOf<List<SmartEntityDto>?>(null) }
    val albums by avm.albums.collectAsStateWithLifecycle()
    val status = rememberInfoscreenStatus(vm)

    fun draft() = HomeLayoutData(
        memberId = memberId,
        order = rows.map { HomeLayouts.INFO_PREFIX + it.key },
        hidden = rows.filter { !it.visible }.map { HomeLayouts.INFO_PREFIX + it.key },
        locked = true,
        info = cfg.sanitized(),
    )
    fun save() { vm.saveHomeLayout(draft()); info = "Gespeichert ✓ – das Tablet übernimmt es beim nächsten Abgleich (spätestens nach 2 Minuten)." }
    fun upd(change: (InfoscreenConfig) -> InfoscreenConfig) { cfg = change(cfg); info = null }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            uploading = true
            val jpeg = withContext(Dispatchers.IO) { loadBitmap(context, uri, 2400)?.toJpeg(88) }
            if (jpeg != null) runCatching { vm.api.uploadMedia(jpeg, "image/jpeg") }
                .onSuccess { m -> upd { it.copy(bgImageMediaId = m.id, background = "IMAGE") } }
                .onFailure { error = it.message }
            uploading = false
        }
    }

    SubScaffold(name, nav, actions = { TextButton(onClick = { save() }) { Text("Speichern") } }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                ErrorText(error)
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    OutlinedButton(onClick = { preview = true }) { Icon(Icons.Default.Visibility, null); Spacer(Modifier.width(6.dp)); Text("Vorschau") }
                    Button(onClick = { save() }) { Text("Speichern") }
                }
            }

            // 0.20.0: Status mit Adresse, Version und Gerät
            item {
                Section("Status")
                StatusLine(status, memberId)
                status?.get(memberId)?.let { s ->
                    s.version?.let { Text("App-Version: $it", style = MaterialTheme.typography.bodySmall) }
                    s.device?.let { Text("Gerät: $it", style = MaterialTheme.typography.bodySmall) }
                }
            }

            // 0.16.0: Infoscreen oder digitaler Bilderrahmen
            item {
                Section("Anzeige")
                Chips(listOf("INFO" to "📋 Infoscreen", "FRAME" to "🖼️ Bilderrahmen"), cfg.mode) { v -> upd { it.copy(mode = v) } }
                if (cfg.mode == "FRAME") {
                    Text("Zeigt Fotos und Videos aus der Galerie im Vollbild. Uhr, Datum und Familienname bleiben unten stehen. " +
                        "Fotos vom Handy: Galerie → 📁 Ordner vom Handy freigeben.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Labeled("Alben (keins gewählt = alle)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(cfg.frameAlbums.isEmpty(), { upd { it.copy(frameAlbums = emptyList()) } }, label = { Text("Alle") })
                        albums.sortedBy { it.data.title.lowercase() }.forEach { a ->
                            val sel = a.id in cfg.frameAlbums
                            FilterChip(sel, {
                                if (!sel) avm.allowAlbum(a, memberId)   // eingeschränktes Album: Infoscreen darf es sehen
                                upd { it.copy(frameAlbums = if (sel) it.frameAlbums - a.id else it.frameAlbums + a.id) }
                            }, label = { Text((if (a.data.visibleTo != null) "🔒 " else "") + a.data.title) })
                        }
                    }
                    Labeled("Wechsel nach")
                    Chips(listOf(5, 8, 12, 20, 30, 60, 120).map { it.toString() to (if (it < 60) "$it s" else "${it / 60} min") }, cfg.frameSeconds.toString()) { v ->
                        upd { it.copy(frameSeconds = v.toInt()) }
                    }
                    Labeled("Übergang")
                    Chips(PhotoFrames.TRANSITIONS, cfg.frameTransition) { v -> upd { it.copy(frameTransition = v) } }
                    Labeled("Darstellung")
                    Chips(listOf("FILL" to "Bildschirm füllen", "FIT" to "Ganzes Bild"), cfg.frameFit) { v -> upd { it.copy(frameFit = v) } }
                    SwitchRow("Zufällige Reihenfolge", cfg.frameShuffle) { v -> upd { it.copy(frameShuffle = v) } }
                    SwitchRow("Videos zeigen", cfg.frameVideos) { v -> upd { it.copy(frameVideos = v) } }
                    if (cfg.frameVideos) SwitchRow("Videos mit Ton", cfg.frameVideoSound) { v -> upd { it.copy(frameVideoSound = v) } }
                    SwitchRow("Antippen zeigt 1 Minute den Infoscreen", cfg.frameTapInfo) { v -> upd { it.copy(frameTapInfo = v) } }
                }
            }

            // 0.20.0: Uhr im Vollbild, immer oder zu festen Zeiten
            item {
                Section("Vollbild-Uhr")
                Chips(InfoClocks.MODES, cfg.clockMode) { v -> upd { it.copy(clockMode = v) } }
                if (cfg.clockMode == "TIMES") {
                    fun pick(min: Int, set: (Int) -> Unit) = android.app.TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, min / 60, min % 60, true).show()
                    fun hm(min: Int) = "%02d:%02d".format(min / 60, min % 60)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pick(cfg.clockFrom) { m -> if (m != cfg.clockTo) upd { it.copy(clockFrom = m) } } }, Modifier.weight(1f)) { Text("Von ${hm(cfg.clockFrom)}") }
                        OutlinedButton(onClick = { pick(cfg.clockTo) { m -> if (m != cfg.clockFrom) upd { it.copy(clockTo = m) } } }, Modifier.weight(1f)) { Text("Bis ${hm(cfg.clockTo)}") }
                    }
                }
                if (cfg.clockMode != "OFF") {
                    val fg = cfg.clockColor(); val bg = Color(cfg.clockBg)
                    val sample = remember { java.time.LocalDateTime.of(2026, 1, 1, 10, 8, 36) }
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(bg)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))) {
                        ClockFace(cfg.clockStyle, sample, fg, bg, cfg.clockSeconds, cfg.clockDate, Modifier.fillMaxSize(), if (cfg.clockWeather) "SUNCLOUD" else null)
                    }
                    Labeled("Stil")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InfoClocks.STYLES.forEach { (key, label) ->
                            val sel = key == cfg.clockStyle
                            Column(Modifier.width(100.dp).clickable { upd { it.copy(clockStyle = key) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(10.dp)).background(bg)
                                    .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))) {
                                    ClockFace(key, sample, fg, bg, seconds = false, date = false, Modifier.fillMaxSize().padding(4.dp))
                                }
                                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                    Labeled("Hintergrundfarbe"); Palette(cfg.clockBg) { v -> upd { it.copy(clockBg = v) } }
                    SwitchRow("Eigene Farbe für Ziffern und Zeiger", cfg.clockFg != null) { v -> upd { it.copy(clockFg = if (v) 0xFFFFCC80 else null) } }
                    cfg.clockFg?.let { c -> Palette(c) { v -> upd { it.copy(clockFg = v) } } }
                    SwitchRow("Datum anzeigen", cfg.clockDate) { v -> upd { it.copy(clockDate = v) } }
                    SwitchRow("Sekunden anzeigen", cfg.clockSeconds) { v -> upd { it.copy(clockSeconds = v) } }
                    SwitchRow("Wetter als Icon anzeigen", cfg.clockWeather) { v -> upd { it.copy(clockWeather = v) } }
                    if (cfg.clockWeather) Text("Das Bild oben ist ein Beispiel. Der Infoscreen zeigt das aktuelle Wetter am Wohnort der Familie.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Antippen zeigt am Tablet für eine Minute den Infoscreen. „Display aus“ hat Vorrang vor der Uhr.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item {
                Section("Für wen?")
                Chips(listOf("" to "Ganze Familie") + members.map { it.id to it.name }, cfg.forMemberId ?: "") { v ->
                    upd { it.copy(forMemberId = v.ifBlank { null }) }
                }
                Text(
                    if (cfg.forMemberId == null) "Zeigt Termine, Aufgaben, Stundenpläne und Standorte aller."
                    else "Zeigt nur Termine, Aufgaben, Stundenplan, Status und Standort dieser Person (z. B. Tablet im Kinderzimmer). Essensplan, Einkaufsliste und Pinnwand bleiben für alle.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                Section("Kacheln")
                Text("Tippe auf eine Kachel, um sie ein- oder auszublenden, ihre Größe und Position zu ändern und weitere Einstellungen vorzunehmen.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Labeled("Spalten: ${cfg.columns}")
                Slider(cfg.columns.toFloat(), { v -> upd { it.copy(columns = v.toInt()) } }, valueRange = 1f..6f, steps = 4)
                Labeled("Höhe einer Zeile: ${cfg.rowHeight}")
                Slider(cfg.rowHeight.toFloat(), { v -> upd { it.copy(rowHeight = (v / 10).toInt() * 10) } }, valueRange = 80f..600f)
                Labeled("Höchstens ${cfg.maxItems} Einträge je Kachel")
                Slider(cfg.maxItems.toFloat(), { v -> upd { it.copy(maxItems = v.toInt()) } }, valueRange = 3f..30f, steps = 26)
                TileGrid(rows, cfg) { editCard = it }
            }

            item {
                Section("Design")
                Chips(listOf("LIGHT" to "Hell", "DARK" to "Dunkel", "NIGHT" to "Nachts dunkel", "SKY" to "Wetter-Blau"), cfg.theme) { v -> upd { it.copy(theme = v) } }
                Labeled("Akzentfarbe")
                Chips(Accent.entries.map { it.name to it.label }, cfg.accent) { v -> upd { it.copy(accent = v) } }
                Labeled("Ecken")
                Chips(CornerStyle.entries.map { it.name to it.label }, cfg.corners) { v -> upd { it.copy(corners = v) } }
                Labeled("Schriftgröße: ${(cfg.textScale * 100).toInt()} %")
                Slider(cfg.textScale, { v -> upd { it.copy(textScale = (v * 20).toInt() / 20f) } }, valueRange = 0.7f..2.2f)
                Labeled("Deckkraft der Karten: ${(cfg.cardAlpha * 100).toInt()} %")
                Slider(cfg.cardAlpha, { v -> upd { it.copy(cardAlpha = (v * 20).toInt() / 20f) } }, valueRange = 0.3f..1f)
                SwitchRow("Eigene Kartenfarbe", cfg.cardColor != null) { v -> upd { it.copy(cardColor = if (v) 0xFFFFFFFF else null) } }
                cfg.cardColor?.let { c -> Palette(c) { v -> upd { it.copy(cardColor = v) } } }
            }

            item {
                Section("Hintergrund")
                Chips(listOf("NONE" to "Standard", "COLOR" to "Farbe", "GRADIENT" to "Verlauf", "IMAGE" to "Foto", "WEATHER" to "Wetterhimmel"), cfg.background) { v ->
                    if (v == "IMAGE" && cfg.bgImageMediaId == null) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    else upd { it.copy(background = v) }
                }
                when (cfg.background) {
                    "COLOR" -> { Labeled("Farbe"); Palette(cfg.bgColor) { v -> upd { it.copy(bgColor = v) } } }
                    "GRADIENT" -> {
                        Labeled("Oben"); Palette(cfg.bgColor) { v -> upd { it.copy(bgColor = v) } }
                        Labeled("Unten"); Palette(cfg.bgColor2) { v -> upd { it.copy(bgColor2 = v) } }
                    }
                    "IMAGE" -> {
                        if (uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Default.Image, null); Spacer(Modifier.width(6.dp)); Text(if (cfg.bgImageMediaId == null) "Foto wählen" else "Anderes Foto wählen")
                        }
                    }
                    "WEATHER" -> {
                        Chips(listOf("REAL" to "Realistisch", "CLASSIC" to "Gezeichnet"), cfg.weatherStyle) { v -> upd { it.copy(weatherStyle = v) } }
                        SwitchRow("Bewegter Himmel (Regen, Wolken …)", cfg.animateWeather) { v -> upd { it.copy(animateWeather = v) } }
                    }
                }
                if (cfg.background == "IMAGE" || cfg.background == "WEATHER") {
                    Labeled("Abdeckung für gute Lesbarkeit: ${(cfg.bgDim * 100).toInt()} %")
                    Slider(cfg.bgDim, { v -> upd { it.copy(bgDim = (v * 20).toInt() / 20f) } }, valueRange = 0f..0.9f)
                }
            }

            item {
                Section("Wetter")
                Labeled(if (cfg.forecastDays == 0) "Nur aktuelles Wetter" else "Vorhersage: ${cfg.forecastDays} Tage")
                Slider(cfg.forecastDays.toFloat(), { v -> upd { it.copy(forecastDays = v.toInt()) } }, valueRange = 0f..7f, steps = 6)
                Text("Den Ort fürs Wetter legst du unter Mehr → Familie & Wohnort fest.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            item {
                Section("Nachtruhe")
                val on = cfg.nightFrom >= 0 && cfg.nightTo >= 0
                SwitchRow("Nachts abdunkeln", on) { v -> upd { if (v) it.copy(nightFrom = 22, nightTo = 6) else it.copy(nightFrom = -1, nightTo = -1) } }
                if (on) {
                    Labeled("Von ${cfg.nightFrom} Uhr")
                    Slider(cfg.nightFrom.toFloat(), { v -> upd { it.copy(nightFrom = v.toInt()) } }, valueRange = 0f..23f, steps = 22)
                    Labeled("Bis ${cfg.nightTo} Uhr")
                    Slider(cfg.nightTo.toFloat(), { v -> upd { it.copy(nightTo = v.toInt()) } }, valueRange = 0f..23f, steps = 22)
                    Labeled("Abdunkeln: ${(cfg.nightDim * 100).toInt()} %")
                    Slider(cfg.nightDim, { v -> upd { it.copy(nightDim = (v * 20).toInt() / 20f) } }, valueRange = 0f..0.95f)
                }
            }

            item {
                Section("Nachtmodus: Display aus")
                val offOn = cfg.hasScreenOffTimes
                SwitchRow("Display zu festen Zeiten ausschalten", offOn) { v -> upd { if (v) it.copy(screenOffFrom = 22 * 60, screenOffTo = 6 * 60) else it.copy(screenOffFrom = -1, screenOffTo = -1) } }
                if (offOn) {
                    val ctx = LocalContext.current
                    fun pick(min: Int, set: (Int) -> Unit) = android.app.TimePickerDialog(ctx, { _, h, m -> set(h * 60 + m) }, min / 60, min % 60, true).show()
                    fun hm(min: Int) = "%02d:%02d".format(min / 60, min % 60)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pick(cfg.screenOffFrom) { m -> if (m != cfg.screenOffTo) upd { it.copy(screenOffFrom = m) } } }, Modifier.weight(1f)) { Text("Aus um ${hm(cfg.screenOffFrom)}") }
                        OutlinedButton(onClick = { pick(cfg.screenOffTo) { m -> if (m != cfg.screenOffFrom) upd { it.copy(screenOffTo = m) } } }, Modifier.weight(1f)) { Text("An um ${hm(cfg.screenOffTo)}") }
                    }
                    Text("In dieser Zeit weckt Antippen oder die Einschalttaste das Display für 2 Minuten; ein Bewegungsmelder weckt es nicht. " +
                        "Mit „Display an“ (Fernbedienung in der Liste der Infoscreens) bleibt es bis zur nächsten Schaltzeit an.",
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item {
                Section("Bewegungsmelder")
                Text("Mit einem Bewegungsmelder aus Home Assistant wacht der Bildschirm auf, wenn jemand vorbeigeht, und wird nach einer Weile ohne Bewegung dunkel.",
                    style = MaterialTheme.typography.bodySmall)
                SwitchRow("Bewegungsmelder benutzen", cfg.motionEntity != null) { v ->
                    if (v) scope.launch {
                        val list = avm.motionSensors(); sensors = list
                        if (list.isEmpty()) error = "Keine Bewegungsmelder in Home Assistant gefunden (oder Home Assistant nicht eingerichtet)."
                        else upd { it.copy(motionEntity = list.first().entityId) }
                    } else upd { it.copy(motionEntity = null) }
                }
                if (cfg.motionEntity != null) {
                    LaunchedEffect(Unit) { if (sensors == null) sensors = avm.motionSensors() }
                    Labeled("Melder")
                    Chips((sensors ?: emptyList()).map { it.entityId to it.name }.ifEmpty { listOf(cfg.motionEntity!! to cfg.motionEntity!!) }, cfg.motionEntity!!) { id -> upd { it.copy(motionEntity = id) } }
                    Labeled("Dunkel nach ${cfg.motionMinutes} Min. ohne Bewegung")
                    Slider(cfg.motionMinutes.toFloat(), { v -> upd { it.copy(motionMinutes = v.toInt()) } }, valueRange = 1f..30f, steps = 28)
                    Chips(listOf("NIGHT" to "Nur während der Nachtruhe", "ALWAYS" to "Den ganzen Tag"), cfg.motionMode) { m -> upd { it.copy(motionMode = m) } }
                }
            }

            item {
                Section("Kioskmodus")
                Text(
                    "Das Tablet zeigt nur den Infoscreen, ohne Einstellungen. Beim ersten Start fragt Android, ob die App angeheftet werden darf: „OK“ tippen. " +
                        "Damit sich der Infoscreen gar nicht verlassen lässt, kann das Tablet einmalig als verwaltetes Gerät eingerichtet werden (siehe Anleitung, Abschnitt Infoscreen).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Speichern") }
            }
        }
    }

    editCard?.let { key ->
        val idx = rows.indexOfFirst { it.key == key }
        if (idx >= 0) CardDialog(
            row = rows[idx], cfg = cfg, first = idx == 0, last = idx == rows.lastIndex, wastePlaces = wastePlaces,
            onVisible = { v -> rows = rows.toMutableList().also { it[idx] = it[idx].copy(visible = v) }; info = null },
            onMove = { d -> val j = idx + d; if (j in rows.indices) rows = rows.toMutableList().also { val x = it[idx]; it[idx] = it[j]; it[j] = x }; info = null },
            onConfig = { change -> upd(change) },
            onDismiss = { editCard = null },
        )
    }

    if (preview) {
        Dialog(onDismissRequest = { preview = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize()) {
                InfoScreen(vm, draft(), preview = true)
                FilledTonalButton(onClick = { preview = false }, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)) {
                    Icon(Icons.Default.Close, null); Spacer(Modifier.width(6.dp)); Text("Vorschau schließen")
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))

@Composable
private fun Labeled(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f)); Switch(checked, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, label) -> FilterChip(selected = k == selected, onClick = { onSelect(k) }, label = { Text(label) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Palette(selected: Long, onPick: (Long) -> Unit) {
    val colors = listOf(
        0xFFFFFFFF, 0xFFDCEBFF, 0xFFE3F2FD, 0xFFE0F7FA, 0xFFE8F5E9, 0xFFF1F8E9, 0xFFFFFDE7, 0xFFFFF3E0, 0xFFFCE4EC,
        0xFFF3E5F5, 0xFFEDE7F6, 0xFFEFEBE9, 0xFFECEFF1, 0xFF90CAF9, 0xFFA5D6A7, 0xFFFFCC80, 0xFFF48FB1,
        0xFFCE93D8, 0xFF80CBC4, 0xFF1E3A5F, 0xFF263238, 0xFF3E2723, 0xFF1B5E20, 0xFF4A148C, 0xFF000000,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        colors.forEach { c ->
            val sel = c == selected
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                    .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable { onPick(c) },
                contentAlignment = Alignment.Center,
            ) { if (sel) Icon(Icons.Default.Check, "Ausgewählt", tint = if (Color(c).luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** Verkleinertes Raster der Kacheln, wie auf dem Tablet angeordnet. Antippen öffnet die Einstellungen der Kachel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TileGrid(rows: List<CardRow>, cfg: InfoscreenConfig, onTap: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val cols = cfg.columns.coerceIn(1, 6)
        val gap = 6.dp
        val colW = (maxWidth - 1.dp - gap * (cols - 1)) / cols
        val unitH = 44.dp
        // Wie am Tablet: sichtbare Kacheln rasten ins Raster ein (Uhr oben über die volle Breite),
        // ausgeblendete stehen darunter. Kacheln mit automatischer Höhe zeigt die Vorschau eine Zeile hoch.
        val clock = rows.filter { it.key == "clock" }
        val shown = rows.filter { it.visible && it.key != "clock" }
        val hidden = rows.filter { !it.visible && it.key != "clock" }
        val sizes = shown.map { cfg.card(it.key).let { o -> o.width.coerceIn(1, cols) to o.height.coerceAtLeast(1) } }
        val cells = InfoGridPacker.pack(cols, sizes)
        val gridRows = InfoGridPacker.rows(cells, sizes)
        @Composable
        fun tile(r: CardRow, w: Int, h: Int, modifier: Modifier) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (r.visible) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = modifier.clickable { onTap(r.key) },
                ) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.Center) {
                        Text(r.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                            color = if (r.visible) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            when {
                                !r.visible -> "ausgeblendet"
                                r.key == "clock" -> "oben, fest"
                                else -> "$w × ${if (cfg.card(r.key).height == 0) "auto" else h}"
                            },
                            fontSize = 11.sp,
                        )
                    }
                }
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            clock.forEach { tile(it, cols, 1, Modifier.fillMaxWidth().height(unitH)) }
            Box(Modifier.fillMaxWidth().height(if (gridRows == 0) 0.dp else unitH * gridRows + gap * (gridRows - 1))) {
                shown.forEachIndexed { i, r ->
                    val (w, h) = sizes[i]
                    tile(r, w, h, Modifier.offset(x = (colW + gap) * cells[i].col, y = (unitH + gap) * cells[i].row)
                        .width(colW * w + gap * (w - 1)).height(unitH * h + gap * (h - 1)))
                }
            }
            if (hidden.isNotEmpty()) {
                Text("Ausgeblendet", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                    hidden.forEach { tile(it, 1, 1, Modifier.width(colW).height(unitH)) }
                }
            }
        }
    }
}

/** Einstellungen einer Kachel: sichtbar, Position, Größe und was die Kachel kann. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardDialog(
    row: CardRow, cfg: InfoscreenConfig, first: Boolean, last: Boolean, wastePlaces: List<WastePlace>,
    onVisible: (Boolean) -> Unit, onMove: (Int) -> Unit, onConfig: ((InfoscreenConfig) -> InfoscreenConfig) -> Unit, onDismiss: () -> Unit,
) {
    val o = cfg.card(row.key)
    fun setCard(change: (InfoCardOptions) -> InfoCardOptions) = onConfig { c -> c.copy(cards = c.cards + (row.key to change(c.card(row.key)))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.title) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SwitchRow("Anzeigen", row.visible, onVisible)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !first, onClick = { onMove(-1) }) { Text("◀ Nach vorne") }
                    OutlinedButton(enabled = !last, onClick = { onMove(1) }) { Text("Nach hinten ▶") }
                }
                if (row.key == "clock") {
                    Text("Die Uhr steht immer fest oben und scrollt nicht mit.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { onConfig { it.copy(dateCentered = !it.dateCentered) } }) {
                        Text(if (cfg.dateCentered) "Datum wieder neben die Uhr" else "Datum oben mittig setzen")
                    }
                    SwitchRow("Uhr mit Sekunden", cfg.showSeconds) { v -> onConfig { it.copy(showSeconds = v) } }
                    SwitchRow("Eigene Farbe für Uhr und Datum", cfg.headerColor != null) { v -> onConfig { it.copy(headerColor = if (v) 0xFFFFFFFF else null) } }
                    cfg.headerColor?.let { c -> Palette(c) { v -> onConfig { it.copy(headerColor = v) } } }
                    OutlinedTextField(cfg.title, { t -> onConfig { it.copy(title = t.take(60)) } }, label = { Text("Überschrift rechts (leer = automatisch)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    Labeled("Breite: ${o.width.coerceAtMost(cfg.columns)} von ${cfg.columns} Spalten")
                    Slider(o.width.coerceIn(1, cfg.columns).toFloat(), { v -> setCard { it.copy(width = v.toInt()) } },
                        valueRange = 1f..cfg.columns.coerceAtLeast(2).toFloat(), steps = (cfg.columns - 2).coerceAtLeast(0), enabled = cfg.columns > 1)
                    Labeled(if (o.height == 0) "Höhe: automatisch (so hoch wie der Inhalt)" else "Höhe: ${o.height} Zeile(n)")
                    Slider(o.height.toFloat(), { v -> setCard { it.copy(height = v.toInt()) } }, valueRange = 0f..6f, steps = 5)
                }
                when (row.key) {
                    "meals" -> SwitchRow("Bilder der Gerichte zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                    "pins" -> SwitchRow("Bilder der Zettel zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                    "tasks" -> {
                        SwitchRow("Profilbilder zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                        SwitchRow("Abhaken am Infoscreen erlauben", o.interact) { v -> setCard { it.copy(interact = v) } }
                        Text("Punkte bekommt, wem die Aufgabe zugewiesen ist.", style = MaterialTheme.typography.bodySmall)
                    }
                    "shopping" -> SwitchRow("Ergänzen und abhaken am Infoscreen erlauben", o.interact) { v -> setCard { it.copy(interact = v) } }
                    "members", "today", "week", "timetable", "calls" -> SwitchRow("Profilbilder zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                    "map" -> {
                        SwitchRow("Profilbilder zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                        SwitchRow("Einfache Karte (für alte Tablets)", cfg.mapMode == "SIMPLE") { v -> onConfig { it.copy(mapMode = if (v) "SIMPLE" else "AUTO") } }
                        Text("Alte Tablets ohne OpenGL ES 3 (z. B. Galaxy Tab A SM-T560) bekommen die einfache Karte automatisch.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    "calls" -> {}
                    InfoApps.key(Module.SMART_HOME) -> {
                        SwitchRow("Schalten am Infoscreen erlauben", o.interact) { v -> setCard { it.copy(interact = v) } }
                        Text("Geschaltet werden nur Geräte, bei denen unter Smart-Home „Kinder dürfen schalten“ an ist.", style = MaterialTheme.typography.bodySmall)
                    }
                    InfoApps.key(Module.MEMORIES), InfoApps.key(Module.GALLERY) -> SwitchRow("Bilder zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                    "dayplan" -> {
                        SwitchRow("Profilbilder zeigen", o.images) { v -> setCard { it.copy(images = v) } }
                        SwitchRow("Abhaken am Infoscreen erlauben", o.interact) { v -> setCard { it.copy(interact = v) } }
                        Text("Die Abläufe legen Eltern unter Tagesablauf an. Ist der Infoscreen einer Person zugeordnet, zeigt er nur deren Abläufe.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    InfoApps.key(Module.WASTE) -> if (wastePlaces.size > 1) {
                        Labeled("Wohnort")
                        Chips(listOf("" to "Alle") + wastePlaces.map { it.id.ifEmpty { "main" } to it.name }, o.place?.ifEmpty { "main" } ?: "") { v ->
                            setCard { it.copy(place = when (v) { "" -> null; "main" -> Waste.MAIN; else -> v }) }
                        }
                    }
                }
                InfoApps.moduleOf(row.key)?.let {
                    Text("Am Tablet öffnet ein Tipp auf die Kachel den Bereich (nur ansehen). Chat, Periodenkalender, Haushaltsbuch, Abos, Karten & Codes und Spiele gibt es am Infoscreen nie.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (row.key == "calls") Text("Am Infoscreen tippt man auf eine Person und ruft sie über die App an, auch im angehefteten Zustand.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
    )
}
