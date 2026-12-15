package de.reuschlerit.familyplaner.ui.infoscreen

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
import kotlinx.coroutines.withContext

/**
 * Mehr → Infoscreens (nur Eltern): Wand-Tablets als eigene Geräte hinzufügen, verbinden, einrichten und entfernen.
 * Ein Infoscreen ist kein Familienmitglied; er sieht nur, was er anzeigt, und hat selbst keine Einstellungen.
 */
@Composable
fun InfoscreensScreen(vm: FamilyViewModel, nav: NavHostController) {
    val screens by vm.infoscreens.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var askName by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf<Pair<String, InviteDto>?>(null) }
    var remove by remember { mutableStateOf<MemberDto?>(null) }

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
            }
            if (screens.isEmpty()) item { Text("Noch kein Infoscreen eingerichtet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
            items(screens, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().clickable { nav.navigate("infoscreen/${s.id}") }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tv, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(s.name, fontWeight = FontWeight.SemiBold)
                            Text("Antippen zum Einrichten", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { invite(s.name, InviteCreateRequest(Role.DEVICE, 60, forMemberId = s.id)) }) { Icon(Icons.Default.QrCode, "Tablet neu verbinden") }
                        IconButton(onClick = { remove = s }) { Icon(Icons.Default.Delete, "Entfernen") }
                    }
                }
            }
        }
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
            title = { Text("Tablet verbinden: $title") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auf dem Tablet den Familyplaner installieren und öffnen → „Mit Einladung beitreten“ → QR-Code scannen oder Code eingeben. " +
                        "Ein Name muss dort nicht eingegeben werden. Gilt 60 Minuten und nur einmal.", style = MaterialTheme.typography.bodySmall)
                    Text(inv.code ?: "", fontFamily = FontFamily.Monospace, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    inv.joinUri?.let { QrCode(it, 200.dp) }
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

private data class CardRow(val key: String, val title: String, val visible: Boolean)

/** Alle Einstellungen eines Infoscreens: Karten, Design, Hintergrund, Schrift, Wetter, Nachtruhe – mit Vorschau. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InfoscreenSettingsScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String) {
    val screens by vm.infoscreens.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val name = screens.firstOrNull { it.id == memberId }?.name ?: "Infoscreen"
    val saved = layouts.firstOrNull { it.data.memberId == memberId }?.data
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cfg by remember(saved == null) { mutableStateOf(saved?.info ?: InfoscreenConfig()) }
    var rows by remember(saved == null) {
        mutableStateOf(HomeLayouts.INFO_CARDS.let { all ->
            val hidden = saved?.hidden.orEmpty().toSet()
            HomeLayouts.infoCards(saved?.copy(hidden = emptyList())).map { k -> CardRow(k, all.first { it.first == k }.second, HomeLayouts.INFO_PREFIX + k !in hidden) }
        })
    }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }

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

            item {
                Section("Für wen ist dieser Screen?")
                val audienceOptions: List<Pair<String, String>> = listOf("" to "Ganze Familie (wie bisher)") +
                    members.filter { it.role != Role.DEVICE }.map { it.id to it.name }
                Chips(audienceOptions, cfg.audienceMemberId ?: "", { v -> upd { it.copy(audienceMemberId = v.ifBlank { null }) } })
                Text(
                    "„Ganze Familie“ zeigt alles, wie bisher. Wählst du ein Familienmitglied (z. B. das Kind im Kinderzimmer), " +
                        "zeigt der Screen dessen Aufgaben und Stundenplan und hebt es auf „Wer ist wo“ hervor.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow("Dieses Mitglied besonders hervorheben", cfg.highlightMember) { v -> upd { it.copy(highlightMember = v) } }
            }

            item {
                Section("Bedienung am Tablet")
                SwitchRow("Aufgaben abhaken können", cfg.allowTaskToggle) { v -> upd { it.copy(allowTaskToggle = v) } }
                SwitchRow("Einkaufsliste ergänzen und abhaken", cfg.allowShoppingEdit) { v -> upd { it.copy(allowShoppingEdit = v) } }
                SwitchRow("Anruffunktion anzeigen", cfg.allowCalls) { v -> upd { it.copy(allowCalls = v) } }
                SwitchRow("Karte mit Standort anzeigen", cfg.showMap) { v -> upd { it.copy(showMap = v) } }
                SwitchRow("Stundenplan anzeigen", cfg.showTimetable) { v -> upd { it.copy(showTimetable = v) } }
                SwitchRow("App-Update am Tablet anbieten", cfg.allowAppUpdate) { v -> upd { it.copy(allowAppUpdate = v) } }
                Text(
                    "Für Abhaken, Einkaufsliste und Anrufe braucht das Tablet beim Server die Rechte „Aufgaben“, „Einkaufsliste“ und „Anrufe“. " +
                        "Ab 0.8.7 bekommt jeder Infoscreen diese Rechte automatisch.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                Section("Anzeige")
                SwitchRow("Datum oben in der Mitte (fixiert)", cfg.dateTopCenter) { v -> upd { it.copy(dateTopCenter = v) } }
                SwitchRow("Uhr und Datum zeigen", cfg.showClock) { v -> upd { it.copy(showClock = v) } }
                SwitchRow("Bilder im Essensplan", cfg.mealImages) { v -> upd { it.copy(mealImages = v) } }
                SwitchRow("Profilbilder bei Aufgaben und „Wer ist wo“", cfg.avatars) { v -> upd { it.copy(avatars = v) } }
                SwitchRow("Bilder auf der Pinnwand", cfg.pinImages) { v -> upd { it.copy(pinImages = v) } }
            }

            item { Section("Karten (Reihenfolge mit den Pfeilen)") }
            itemsIndexed(rows, key = { _, r -> r.key }) { i, r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(r.visible, { v -> rows = rows.toMutableList().also { it[i] = r.copy(visible = v) }; info = null })
                    Text(r.title, Modifier.weight(1f))
                    IconButton(enabled = i > 0, onClick = { rows = rows.toMutableList().also { val x = it[i]; it[i] = it[i - 1]; it[i - 1] = x } }) { Icon(Icons.Default.KeyboardArrowUp, "Nach oben") }
                    IconButton(enabled = i < rows.lastIndex, onClick = { rows = rows.toMutableList().also { val x = it[i]; it[i] = it[i + 1]; it[i + 1] = x } }) { Icon(Icons.Default.KeyboardArrowDown, "Nach unten") }
                }
            }
            item {
                Labeled("Höchstens ${cfg.maxItems} Einträge je Karte")
                Slider(cfg.maxItems.toFloat(), { v -> upd { it.copy(maxItems = v.toInt()) } }, valueRange = 3f..30f, steps = 26)
                OutlinedTextField(cfg.title, { t -> upd { it.copy(title = t.take(60)) } }, label = { Text("Überschrift neben der Uhr (leer = Familienname)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchRow("Uhr mit Sekunden", cfg.showSeconds) { v -> upd { it.copy(showSeconds = v) } }
            }

            item {
                Section("Design")
                Chips(listOf("LIGHT" to "Hell", "DARK" to "Dunkel", "NIGHT" to "Nachts dunkel"), cfg.theme) { v -> upd { it.copy(theme = v) } }
                Labeled("Akzentfarbe")
                Chips(Accent.entries.map { it.name to it.label }, cfg.accent) { v -> upd { it.copy(accent = v) } }
                Labeled("Ecken")
                Chips(CornerStyle.entries.map { it.name to it.label }, cfg.corners) { v -> upd { it.copy(corners = v) } }
                Labeled("Schriftgröße: ${(cfg.textScale * 100).toInt()} %")
                Slider(cfg.textScale, { v -> upd { it.copy(textScale = (v * 20).toInt() / 20f) } }, valueRange = 0.7f..2.2f)
                Labeled("Kartenbreite: ${cfg.cardWidth} (kleiner = mehr Spalten)")
                Slider(cfg.cardWidth.toFloat(), { v -> upd { it.copy(cardWidth = (v / 10).toInt() * 10) } }, valueRange = 220f..700f)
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
