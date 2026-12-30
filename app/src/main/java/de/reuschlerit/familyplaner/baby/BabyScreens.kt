package de.reuschlerit.familyplaner.baby

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.shared.BabyBluetooth
import de.reuschlerit.familyplaner.shared.BabyPairing
import de.reuschlerit.familyplaner.shared.BabyState
import de.reuschlerit.familyplaner.ui.components.QrCode
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val Night = Color(0xFF0B1026)
private val Dusk = Color(0xFF26235A)
private val Panel = Color(0xFF1A1E42)
private val Moon = Color(0xFFFFE3A3)
private val Mint = Color(0xFF5EE0B0)
private val Amber = Color(0xFFFFC25C)
private val Rose = Color(0xFFFF7D8E)
private val Soft = Color(0xFFB9BEE6)

/** Freigabe oder Einstellung, die fehlt oder schon erledigt ist. */
data class BabyCheck(val title: String, val text: String, val ok: Boolean, val fix: () -> Unit)

/** Nachtfarben, unabhängig vom Design der App: Am Kinderbett soll nichts hell leuchten. */
@Composable
fun BabyTheme(content: @Composable () -> Unit) = FamilyplanerTheme {
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, onPrimary = Night, secondary = Moon, background = Night, surface = Panel, onSurface = Color.White, onSurfaceVariant = Soft,
        surfaceContainerHigh = Panel, outlineVariant = Color(0x33FFFFFF), error = Rose), typography = MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}

/** Bildschirm am Babygerät, solange es zuhört: ganz schwarz, Tippen zeigt kurz die Bedienung. */
@Composable
fun BabyDark(onTouch: () -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black)
    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Bedienung zeigen", onClick = onTouch))

@Composable
private fun Page(title: String, onClose: () -> Unit, menu: List<Pair<String, () -> Unit>> = emptyList(), back: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Night, Dusk, Night)))) {
        Canvas(Modifier.fillMaxSize()) {
            for (i in 0 until 46) drawCircle(Color.White.copy(alpha = .12f + (i * 37 % 10) / 28f), 1f + i % 3, Offset(size.width * ((i * 73) % 100) / 100f, size.height * ((i * 41) % 97) / 97f))
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(if (back) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close, if (back) "Zur Übersicht" else "Schließen", tint = Color.White) }
                Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (menu.isNotEmpty()) Box {
                    var open by remember { mutableStateOf(false) }
                    IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, "Weitere Aktionen", tint = Color.White) }
                    DropdownMenu(open, { open = false }) { menu.forEach { (t, a) -> DropdownMenuItem({ Text(t) }, { open = false; a() }) } }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
            }
        }
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel.copy(alpha = .88f)).border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)

// ====================== Auswahl und Kopplung ======================

@Composable
fun BabyChooser(onBaby: () -> Unit, onParent: () -> Unit, onClose: () -> Unit) = Page("Babyfon", onClose) {
    Text("🌙", fontSize = 72.sp)
    Text("Wo ist dieses Gerät?", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Choice("🐻", "Beim Baby", "Zeigt einen QR-Code, hört zu und bleibt dunkel und stumm", Moon, onBaby)
    Choice("🛋️", "Bei den Eltern", "Scannt den QR-Code am Babygerät, spielt den Ton und zeigt das Bild", Mint, onParent)
    Text("Das Babygerät braucht kein Konto: Dort auf dem Einrichtungsbildschirm „Als Babyfon einrichten“ wählen.", color = Soft, fontSize = 14.sp, textAlign = TextAlign.Center)
}

@Composable
private fun Choice(emoji: String, title: String, text: String, color: Color, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Panel).border(1.5.dp, color.copy(alpha = .5f), RoundedCornerShape(26.dp)).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 44.sp)
        Spacer(Modifier.width(16.dp))
        Column { Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = color); Text(text, color = Soft) }
    }

@Composable
fun ReplaceDialog(name: String, wasBaby: Boolean, onYes: () -> Unit, onNo: () -> Unit) = AlertDialog(onDismissRequest = onNo, title = { Text("Mit „$name“ koppeln?") },
    text = { Text(if (wasBaby) "Dieses Gerät ist bisher das Babygerät. Es wird dann zum Elterngerät." else "Dieses Handy ist das Elterngerät. Schon gekoppelte Räume bleiben.") },
    confirmButton = { TextButton(onClick = onYes) { Text("Koppeln") } }, dismissButton = { TextButton(onClick = onNo) { Text("Abbrechen") } })

/** 0.33.0: Name des Raums, am Elterngerät oder am Babygerät */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Wie heißt dieses Babyfon?") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name oder Raum") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kinderzimmer", "Babyzimmer", "Schlafzimmer", "Reisebett").forEach { s -> SuggestionChip(onClick = { name = s }, label = { Text(s) }) }
            }
        }
    }, confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Speichern") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } })
}

@Composable
fun QuietDialog(onOpen: () -> Unit, onStart: () -> Unit, onDismiss: () -> Unit) = AlertDialog(onDismissRequest = onDismiss, title = { Text("Gerät stumm schalten?") },
    text = { Text("Damit im Kinderzimmer nichts klingelt, braucht Familyplaner den Zugriff auf „Bitte nicht stören“. In der Liste Familyplaner einschalten, zurückkommen und den Regler noch einmal auf Start schieben.\n\nNach dem Beenden wird alles wieder so eingestellt, wie es war.") },
    confirmButton = { TextButton(onClick = onOpen) { Text("Einstellung öffnen") } }, dismissButton = { TextButton(onClick = onStart) { Text("Ohne starten") } })

@Composable
private fun UnpairDialog(baby: Boolean, onYes: () -> Unit, onNo: () -> Unit) = AlertDialog(onDismissRequest = onNo, title = { Text("Kopplung lösen?") },
    text = { Text(if (baby) "Alle Elterngeräte verlieren die Verbindung und müssen einen neuen QR-Code scannen." else "Dieses Handy vergisst das Babygerät. Zum Koppeln den QR-Code neu scannen.") },
    confirmButton = { TextButton(onClick = onYes) { Text("Kopplung lösen", color = Rose) } }, dismissButton = { TextButton(onClick = onNo) { Text("Abbrechen") } })

// ====================== Schieberegler ======================

enum class SlideStep(val label: String, val icon: ImageVector) { START("Start", Icons.Default.PlayArrow), PAUSE("Pause", Icons.Default.Pause), STOP("Beenden", Icons.Default.Stop) }

/** Start – Pause – Beenden. Bewusst zum Ziehen, damit ein versehentliches Antippen nichts beendet. */
@Composable
fun BabySlider(current: SlideStep, onChange: (SlideStep) -> Unit) {
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(0) }
    // Stellung 0 (Start) bis 2 (Beenden), unabhängig von der Breite: So ist der Knopf schon im ersten Bild und nach dem Drehen richtig
    val x = remember { Animatable(current.ordinal.toFloat()) }
    val now by rememberUpdatedState(current)
    var released by remember { mutableIntStateOf(0) }
    LaunchedEffect(current, released) { x.animateTo(current.ordinal.toFloat(), spring(dampingRatio = .75f, stiffness = 500f)) }
    val under = SlideStep.entries[x.value.roundToInt().coerceIn(0, 2)]
    val color by animateColorAsState(when (under) { SlideStep.START -> Mint; SlideStep.PAUSE -> Amber; SlideStep.STOP -> Rose }, label = "Regler")
    fun choose(s: SlideStep) { if (s != now && !(now == SlideStep.STOP && s == SlideStep.PAUSE)) onChange(s); released++ }
    Box(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(42.dp)).background(Color(0xFF10142F)).border(1.5.dp, color.copy(alpha = .55f), RoundedCornerShape(42.dp)).padding(6.dp)
        .onSizeChanged { width = it.width }
        .semantics {
            contentDescription = "Schieberegler Babyfon"; stateDescription = current.label
            customActions = SlideStep.entries.map { s -> CustomAccessibilityAction(s.label) { choose(s); true } }
        }
        .draggable(rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d / (width / 3f).coerceAtLeast(1f)).coerceIn(0f, 2f)) } }, Orientation.Horizontal,
            onDragStopped = { choose(SlideStep.entries[x.value.roundToInt().coerceIn(0, 2)]) })) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            SlideStep.entries.forEach { s -> Text(if (s == under) "" else s.label, Modifier.weight(1f), color = Soft, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
        }
        Row(Modifier.offset { IntOffset((x.value * width / 3f).roundToInt(), 0) }.fillMaxHeight().fillMaxWidth(1f / 3).clip(RoundedCornerShape(36.dp)).background(color),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(under.icon, null, tint = Night)
            Spacer(Modifier.width(4.dp))
            Text(under.label, color = Night, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

// ====================== Babygerät ======================

@Composable
fun BabyDeviceScreen(s: BabyStation.State, pairing: BabyPairing, checks: List<BabyCheck>, onSlide: (SlideStep) -> Unit, onRename: (String) -> Unit, onUnpair: () -> Unit, onClose: () -> Unit) {
    var rename by remember { mutableStateOf(false) }
    if (rename) NameDialog(s.name, { rename = false; onRename(it) }, { rename = false })
    var showCode by remember { mutableStateOf(false) }
    var unpair by remember { mutableStateOf(false) }
    val running = s.state == BabyState.RUNNING || s.state == BabyState.PAUSED
    if (unpair) UnpairDialog(true, { unpair = false; onUnpair() }, { unpair = false })
    if (!s.paired || showCode) {
        Page("Babyfon koppeln", { if (showCode) showCode = false else onClose() }, if (showCode) emptyList() else listOf("Doch nicht das Babygerät" to onUnpair)) {
            Text("🐻", fontSize = 48.sp)
            TextButton(onClick = { rename = true }) { Text(s.name, fontSize = 17.sp); Spacer(Modifier.width(6.dp)); Icon(Icons.Default.Edit, "Umbenennen", Modifier.size(18.dp)) }
            Text("Mit dem Handy der Eltern scannen", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Box(Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White).padding(16.dp)) { QrCode(if (s.guest) s.link ?: pairing.copy(direct = true).toUri() else pairing.toUri(), 250.dp) }
            Text("Dort Familyplaner → Babyfon → „Bei den Eltern“ öffnen. Der Code enthält den Schlüssel für Ton und Bild: bitte nicht weitergeben.", color = Soft, textAlign = TextAlign.Center)
            if (s.guest) Text("Beide Geräte bitte ins selbe WLAN bringen. Ohne WLAN geht es über Bluetooth, dann nah beieinander.", color = Soft, textAlign = TextAlign.Center)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = if (s.guest) s.wifi || s.bluetooth == BabyBluetooth.ON else s.serverOk
                if (ready) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(if (ready) "Warte auf das Elterngerät …" else if (s.guest) "Bitte das WLAN oder Bluetooth einschalten." else "Server nicht erreichbar. Zum ersten Koppeln brauchen beide Geräte Internet.", color = if (ready) Color.White else Amber, textAlign = TextAlign.Center)
            }
            if (showCode && s.listeners.isNotEmpty()) { Listeners(s); Button(onClick = { showCode = false }) { Text("Fertig") } }
        }
        return
    }
    Page(s.name.ifBlank { "Babygerät" }, onClose, listOf("Umbenennen" to { rename = true }, "Weiteres Elterngerät koppeln" to { showCode = true }, "Kopplung lösen" to { unpair = true })) {
        Text(when (s.state) { BabyState.RUNNING -> "🌙"; BabyState.PAUSED -> "⏸️"; else -> "🐻" }, fontSize = 64.sp)
        Text(when (s.state) { BabyState.RUNNING -> "Babyfon hört zu"; BabyState.PAUSED -> "Pause"; else -> "Bereit" }, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(when {
            s.state == BabyState.RUNNING && !s.quiet -> "Achtung: Dieses Gerät ist nicht stumm geschaltet."
            s.state == BabyState.RUNNING -> "Stumm geschaltet. Der Bildschirm wird gleich dunkel; tippen zeigt den Regler wieder."
            s.state == BabyState.PAUSED -> "Mikrofon und Kamera sind aus. Das Gerät bleibt stumm."
            else -> "Regler auf Start schieben, wenn das Baby schläft."
        }, color = if (s.state == BabyState.RUNNING && !s.quiet) Amber else Soft, textAlign = TextAlign.Center)
        BabySlider(when (s.state) { BabyState.RUNNING -> SlideStep.START; BabyState.PAUSED -> SlideStep.PAUSE; else -> SlideStep.STOP }, onSlide)
        if (s.state == BabyState.RUNNING) Meter(s.level, s.noise)
        if (!s.micOk && s.state == BabyState.RUNNING) Text("Das Mikrofon liefert keinen Ton. Benutzt es gerade eine andere App?", color = Rose, textAlign = TextAlign.Center)
        Listeners(s)
        if (!running && checks.any { !it.ok }) Checks("Vorbereitung", checks)
        Text("Bitte am Ladegerät lassen und mindestens einen Meter vom Bett entfernt aufstellen.", color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Listeners(s: BabyStation.State) = Panel {
    Text("Elterngeräte", fontWeight = FontWeight.Bold)
    if (s.listeners.isEmpty()) Text(if (s.serverOk) "Gerade ist keins verbunden." else "Gerade ist keins verbunden. Der Server ist nicht erreichbar.", color = Soft)
    s.listeners.forEach { l ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (l.watching) "👀" else if (l.listening) "👂" else "📱", fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Column { Text(l.name, fontWeight = FontWeight.SemiBold); Text((if (l.watching) "sieht zu" else if (l.listening) "hört zu" else "verbunden") + " · " + l.route.label, color = Soft, fontSize = 13.sp) }
        }
    }
    if (s.merged) Text("🔗 Verschmolzen: WLAN ohne Internet" + when (s.bluetooth) { BabyBluetooth.ON -> " und Bluetooth"; BabyBluetooth.OFF -> ". Bluetooth ist ausgeschaltet"; BabyBluetooth.PERMISSION -> ". Für Bluetooth fehlt die Freigabe"; else -> ". Bluetooth geht auf diesem Gerät nicht (ab Android 10)" } + ".",
        color = if (s.bluetooth == BabyBluetooth.ON) Mint else Amber, fontSize = 13.sp)
}

@Composable
private fun Checks(title: String, checks: List<BabyCheck>) = Panel {
    Text(title, fontWeight = FontWeight.Bold)
    checks.forEach { c ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (c.ok) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, if (c.ok) "erledigt" else "offen", tint = if (c.ok) Mint else Amber)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { Text(c.title, fontWeight = FontWeight.SemiBold); Text(c.text, color = Soft, fontSize = 13.sp) }
            if (!c.ok) TextButton(onClick = c.fix) { Text("Erlauben") }
        }
    }
}

@Composable
private fun Meter(level: Int, noise: Boolean) {
    val c by animateColorAsState(if (noise) Rose else Mint, label = "Pegel")
    LinearProgressIndicator(progress = { ((level - 20) / 60f).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), color = c, trackColor = Color(0x22FFFFFF), drawStopIndicator = {})
}

// ====================== Elterngerät ======================

@Composable
fun ParentDeviceScreen(rooms: BabyRooms, l: BabyListener, others: List<BabyListener>, hints: List<BabyCheck>, onSlide: (SlideStep) -> Unit, onScan: () -> Unit, onMerge: () -> Unit, onRename: () -> Unit,
                       onUnpair: () -> Unit, onShow: (Int) -> Unit, onClose: () -> Unit) {
    val s by l.state.collectAsStateWithLifecycle()
    val picture by l.picture.collectAsStateWithLifecycle()
    var unpair by remember { mutableStateOf(false) }
    if (unpair) UnpairDialog(false, { unpair = false; onUnpair() }, { unpair = false })
    val run = s.run
    val baby = s.status?.state?.takeIf { s.route != null }
    Page(s.babyName.ifBlank { "Babyfon" }, onClose, listOf("Weiteres Babyfon koppeln" to onScan, "Umbenennen" to onRename, "Kopplung lösen" to { unpair = true }), back = others.isNotEmpty()) {
        others.forEach { o -> key(o.id) { OtherRoom(o) { onShow(o.id) } } }
        if (s.lost) Panel(Modifier.background(Rose.copy(alpha = .35f), RoundedCornerShape(24.dp))) {
            Text("⚠️ Keine Verbindung", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Bitte nach dem Baby sehen. Die App versucht es weiter" + if (s.merged) " über Server, WLAN und Bluetooth." else ".")
        }
        if (s.firstContact && s.route == null) Panel {
            Text("Gerät wird gesucht", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Beim ersten Mal müssen beide Geräte im selben WLAN sein (kein Gäste-WLAN) oder mit Bluetooth nah beieinanderliegen. Das Babyfon am anderen Gerät bitte geöffnet lassen.", color = Soft)
        }
        View(s, baby, picture, l)
        BabySlider(when (run) { BabyListener.Run.RUNNING -> SlideStep.START; BabyListener.Run.PAUSED -> SlideStep.PAUSE; else -> SlideStep.STOP }, onSlide)
        s.error?.let { Text(it, color = Amber, textAlign = TextAlign.Center) }
        if (others.isEmpty()) OutlinedButton(onClick = onScan, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Weiteres Babyfon koppeln") }
        MergePanel(s, onMerge, l)
        SignalPanel(rooms)
        Panel {
            Toggle("Kamera automatisch", "Bei einem Geräusch gleich das Bild zeigen", s.autoCamera, l::autoCamera)
            Toggle("Ton durchgehend", if (s.always) "Alles ist zu hören, auch leises Atmen (etwa 30 MB pro Stunde)" else "Nur bei Geräuschen ist etwas zu hören", s.always, l::always)
            Column {
                Text("Empfindlichkeit", fontWeight = FontWeight.SemiBold)
                Text(listOf("Nur lautes Weinen", "Weinen", "Weinen und Quengeln", "Auch leises Brabbeln", "Jedes Geräusch")[s.sensitivity - 1], color = Soft, fontSize = 13.sp)
                Slider(s.sensitivity.toFloat(), { v -> v.roundToInt().let { if (it != s.sensitivity) l.sensitivity(it) } }, valueRange = 1f..5f, steps = 3)
            }
        }
        if (s.history.isNotEmpty()) Panel {
            Text("Letzte Geräusche", fontWeight = FontWeight.Bold)
            val f = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
            s.history.take(8).forEach { n ->
                Row { Text(f.format(Date(n.from)) + " Uhr", Modifier.weight(1f)); Text(n.to?.let { t -> ((t - n.from) / 1000).let { if (it < 60) "$it Sek." else "${it / 60} Min." } } ?: "gerade", color = if (n.to == null) Rose else Soft) }
            }
        }
        if (hints.isNotEmpty()) Checks("Noch besser", hints)
        Text("Ein Babyfon in der App ersetzt nicht die Aufsicht. Vor der ersten Nacht bitte einmal ausprobieren.", color = Soft, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

/** 0.33.0: Meldet sich ein anderer Raum, während man gerade diesen ansieht? */
@Composable
private fun OtherRoom(l: BabyListener, onShow: () -> Unit) {
    val s by l.state.collectAsStateWithLifecycle()
    if (!s.noise && !s.lost) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Rose.copy(alpha = .3f)).clickable(onClick = onShow).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (s.noise) "👶" else "⚠️", fontSize = 26.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(s.babyName, fontWeight = FontWeight.Bold); Text(if (s.noise) "Geräusch! Antippen zum Nachsehen" else "Keine Verbindung", fontSize = 14.sp) }
        Icon(Icons.Default.ChevronRight, null)
    }
}

/** 0.33.0: Alle Räume auf einen Blick, mit einem Regler für alle. */
@Composable
fun BabyOverview(all: BabyRooms, rooms: List<BabyListener>, hints: List<BabyCheck>, onSlide: (SlideStep) -> Unit, onScan: () -> Unit, onShow: (Int) -> Unit, onClose: () -> Unit) =
    Page("Babyfon", onClose, listOf("Weiteres Babyfon koppeln" to onScan)) {
        val states = rooms.map { r -> key(r.id) { r.state.collectAsStateWithLifecycle().value } }
        Text("Alle Räume", color = Soft, fontWeight = FontWeight.SemiBold)
        BabySlider(when { states.any { it.run == BabyListener.Run.RUNNING } -> SlideStep.START; states.any { it.run == BabyListener.Run.PAUSED } -> SlideStep.PAUSE; else -> SlideStep.STOP }, onSlide)
        rooms.forEachIndexed { i, r ->
            key(r.id) {
                val picture by r.picture.collectAsStateWithLifecycle()
                View(states[i], states[i].status?.state?.takeIf { states[i].route != null }, picture, r) { onShow(r.id) }
            }
        }
        OutlinedButton(onClick = onScan, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Weiteres Babyfon koppeln") }
        SignalPanel(all)
        if (hints.isNotEmpty()) Checks("Noch besser", hints)
    }

/** 0.33.0: Zeichen am Elterngerät, einzeln schaltbar */
@Composable
private fun SignalPanel(rooms: BabyRooms) {
    val g by rooms.signal.collectAsStateWithLifecycle()
    Panel {
        Text("Bei einem Geräusch", fontWeight = FontWeight.Bold)
        Toggle("Vibrieren", "Zweimal kurz, auch wenn das Handy stumm ist", g.vibrate, rooms::vibrate)
        Toggle("Piepton", "Kurzer Ton in der Lautstärke des Weckers", g.beep, rooms::beep)
        if (rooms.all.collectAsStateWithLifecycle().value.size > 1) Text("Gilt für alle Räume.", color = Soft, fontSize = 13.sp)
    }
}

@Composable
private fun Toggle(title: String, text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); Text(text, color = Soft, fontSize = 13.sp) }
    Switch(on, onChange, Modifier.semantics { contentDescription = title })
}

/** [onOpen]: Karte in der Übersicht, kompakt und antippbar */
@Composable
private fun View(s: BabyListener.State, baby: BabyState?, picture: Bitmap?, l: BabyListener, onOpen: (() -> Unit)? = null) =
    Panel(if (onOpen == null) Modifier else Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Raum öffnen", onClick = onOpen)) {
    val listening = s.run == BabyListener.Run.RUNNING
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.babyName, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(when {
                s.lost -> "Keine Verbindung! Bitte nach dem Baby sehen."
                s.route == null -> "Suche das Babygerät …"
                baby == BabyState.RUNNING -> "Verbunden über ${s.route.label}"
                baby == BabyState.PAUSED -> "Am Babygerät pausiert"
                else -> "Verbunden, am Babygerät noch nicht gestartet"
            }, color = if (s.lost) Rose else if (baby == BabyState.RUNNING) Mint else Amber, fontSize = 13.sp)
        }
        s.status?.battery?.takeIf { s.route != null }?.let { Text((if (s.status.charging) "🔌 " else if (it <= 15) "🪫 " else "🔋 ") + "$it %", color = if (it <= 15 && !s.status.charging) Rose else Soft) }
        if (onOpen != null) Icon(Icons.Default.ChevronRight, null, tint = Soft)
    }
    val shape = RoundedCornerShape(20.dp)
    // Hochkant-Bilder nicht riesig werden lassen, Querformat in voller Breite
    val ratio = picture?.let { (it.width.toFloat() / it.height).coerceAtLeast(1f) } ?: (16f / 10)
    Box(Modifier.fillMaxWidth().then(if (onOpen != null && !(s.watching && picture != null)) Modifier.heightIn(min = 64.dp) else Modifier.aspectRatio(ratio)).clip(shape).background(Color(0xFF070A1C)).then(if (s.noise) Modifier.border(3.dp, Rose, shape) else Modifier), contentAlignment = Alignment.Center) {
        if (s.watching && picture != null) {
            Image(picture.asImageBitmap(), "Bild vom Babygerät", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Text("LIVE", Modifier.align(Alignment.TopStart).padding(10.dp).clip(CircleShape).background(Rose).padding(horizontal = 10.dp, vertical = 3.dp), color = Night, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        } else {
            val inner: @Composable () -> Unit = {
            if (s.watching && s.status?.cameraError == null) CircularProgressIndicator() else Text(if (s.noise) "👶" else if (listening && baby == BabyState.RUNNING) "😴" else "🌙", fontSize = if (onOpen == null) 56.sp else 30.sp)
            Text(when {
                s.watching && s.status?.cameraError != null -> s.status.cameraError.orEmpty()
                s.watching -> "Kamera startet …"
                !listening -> if (s.run == BabyListener.Run.PAUSED) "Pause: kein Ton, keine Meldungen" else "Zum Zuhören auf Start schieben"
                s.route == null -> "Warte auf die Verbindung …"
                baby != BabyState.RUNNING -> "Am Babygerät auf Start schieben"
                s.noise -> "Geräusch!"
                else -> "Alles ruhig"
            }, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            if (onOpen == null) Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { inner() }
            else Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { inner() }
        }
    }
    if (listening && baby == BabyState.RUNNING) {
        Bars(s.levels, s.noise)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Round(if (s.watching) Icons.Default.VideocamOff else Icons.Default.Videocam, if (s.watching) "Kamera aus" else "Kamera an", s.watching, Modifier.weight(1f)) { l.camera(!s.watching) }
            if (s.watching) {
                Round(Icons.Default.Cameraswitch, if (s.front) "Vorne" else "Hinten", false, Modifier.weight(1f)) { l.front() }
                if (!s.front) Round(Icons.Default.FlashlightOn, if (s.light) "Licht aus" else "Licht an", s.light, Modifier.weight(1f)) { l.light() }
            }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(if (on) Mint.copy(alpha = .22f) else Color(0x14FFFFFF)).clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (on) Mint else Color.White); Text(label, fontSize = 13.sp, maxLines = 1)
    }

/** Lautstärke der letzten halben Minute */
@Composable
private fun Bars(levels: List<Int>, noise: Boolean) = Canvas(Modifier.fillMaxWidth().height(44.dp)) {
    val n = 90; val w = size.width / n
    levels.forEachIndexed { i, v ->
        val h = (((v - 20) / 55f).coerceIn(.05f, 1f)) * size.height
        val x = size.width - (levels.size - i) * w
        drawRoundRect(if (v >= 50 && noise) Rose else Mint.copy(alpha = .75f), Offset(x, (size.height - h) / 2), Size(w * .6f, h), CornerRadius(w))
    }
}

@Composable
private fun MergePanel(s: BabyListener.State, onMerge: () -> Unit, l: BabyListener) = Panel {
    if (!s.merged) {
        Text("🔗 Auch ohne Internet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Geräte verschmelzen: Fällt das Internet aus, verbinden sie sich von selbst direkt über WLAN oder Bluetooth.", color = Soft)
        Button(onClick = onMerge, Modifier.fillMaxWidth(), enabled = s.route != null) { Text(if (s.route != null) "Jetzt verschmelzen" else "Erst verbinden") }
        return@Panel
    }
    Text("🔗 Verschmolzen", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    val other = s.status?.bluetooth
    Way("WLAN ohne Internet", s.wifiTested, s.testing, "Noch nicht getestet. Beide Geräte müssen im selben WLAN sein, auch ein Hotspot geht.")
    Way("Bluetooth", s.bluetoothTested, s.testing, when {
        s.bluetooth == BabyBluetooth.UNSUPPORTED -> "Geht auf diesem Handy nicht (ab Android 10)."
        s.bluetooth == BabyBluetooth.PERMISSION -> "Freigabe „Geräte in der Nähe“ fehlt an diesem Handy."
        s.bluetooth == BabyBluetooth.OFF -> "Bluetooth ist an diesem Handy ausgeschaltet."
        other == BabyBluetooth.UNSUPPORTED -> "Geht am Babygerät nicht (ab Android 10)."
        other == BabyBluetooth.PERMISSION -> "Am Babygerät die Bluetooth-Freigabe erlauben."
        other == BabyBluetooth.OFF -> "Am Babygerät ist Bluetooth ausgeschaltet."
        else -> "Noch nicht getestet. Geräte näher zusammenbringen (etwa 10 Meter)."
    })
    TextButton(onClick = { if (s.bluetooth == BabyBluetooth.ON || s.bluetooth == BabyBluetooth.UNSUPPORTED) l.test() else onMerge() }, enabled = !s.testing) { Text(if (s.testing) "Teste beide Wege …" else "Verbindung testen") }
}

@Composable
private fun Way(title: String, ok: Boolean, testing: Boolean, problem: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (ok) Icon(Icons.Default.CheckCircle, null, tint = Mint) else if (testing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Default.ErrorOutline, null, tint = Amber)
    Spacer(Modifier.width(10.dp))
    Column { Text(title, fontWeight = FontWeight.SemiBold); Text(if (ok) "Getestet und bereit" else if (testing) "Wird getestet …" else problem, color = Soft, fontSize = 13.sp) }
}
