@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.reuschlerit.familyplaner.cycle

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.EmptyHint
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.phase3.AppLock
import de.reuschlerit.familyplaner.ui.phase3.SecureScreen
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

// Farben wie in gängigen Periodenkalendern: Rosa = Periode, Gelb = fruchtbar, Orange = Eisprung
private val Pink = Color(0xFFE91E63)
private val PinkSoft = Color(0xFFFCE4EC)
private val PinkMid = Color(0xFFF8BBD0)
private val Yellow = Color(0xFFFFF59D)
private val YellowSoft = Color(0xFFFFFDE7)
private val Orange = Color(0xFFFF8A65)
private val Purple = Color(0xFF5E35B1)

private val dm = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMAN)
private val dmy = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN)
private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.GERMAN)

@Composable
fun CycleScreen(nav: NavHostController, vm: CycleViewModel = hiltViewModel()) {
    val v by vm.view.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editDay by remember { mutableStateOf<LocalDate?>(null) }
    var unlocked by remember { mutableStateOf(AppLock.unlocked) }
    var lockError by remember { mutableStateOf<String?>(null) }
    val locked = v.own && v.settings.lock && !unlocked
    if (v.settings.lock && v.own) SecureScreen()
    LaunchedEffect(locked) { if (locked) AppLock.unlock(context, "Periodenkalender öffnen") { ok, err -> unlocked = ok; lockError = err } }

    val title = if (v.own) "Periodenkalender" else "Zyklus von ${vm.memberName(v.ownerId)}"
    SubScaffold(title, nav, actions = {
        if (v.sharedWithMe.isNotEmpty()) OwnerSwitcher(vm, v)
        if (v.own) IconButton(onClick = { nav.navigate("cycle-settings") }) { Icon(Icons.Default.Settings, "Einstellungen") }
    }) { pad ->
        if (me != null && !vm.canUse() && v.own) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { EmptyHint("Der Periodenkalender ist für dich nicht freigeschaltet. Eltern können ihn unter Mitglieder → Rechte erlauben.") }
            return@SubScaffold
        }
        if (locked) {
            Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = Pink)
                Text("Geschützt", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
                lockError?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                Button(onClick = { AppLock.unlock(context, "Periodenkalender öffnen") { ok, err -> unlocked = ok; lockError = err } }, Modifier.padding(top = 12.dp)) { Text("Entsperren") }
            }
            return@SubScaffold
        }
        Column(Modifier.padding(pad).fillMaxSize()) {
            TabRow(tab, containerColor = MaterialTheme.colorScheme.background) {
                listOf("Heute", "Kalender", "Analyse").forEachIndexed { i, t -> Tab(tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            when (tab) {
                0 -> TodayTab(vm, v, onLog = { editDay = it }, onCalendar = { tab = 1 })
                1 -> CalendarTab(vm, v, onLog = { editDay = it })
                else -> AnalysisTab(v)
            }
        }
    }
    editDay?.let { d -> DayLogDialog(d, v.days[d.toString()] ?: CycleDayData(d.toString()), onDismiss = { editDay = null }) { vm.saveDay(it); editDay = null } }
}

@Composable
private fun OwnerSwitcher(vm: CycleViewModel, v: CycleViewModel.View) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.People, "Kalender wechseln") }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Mein Kalender") }, onClick = { vm.owner.value = null; open = false }, leadingIcon = { if (v.own) Icon(Icons.Default.Check, null) })
            v.sharedWithMe.forEach { id ->
                DropdownMenuItem(text = { Text(vm.memberName(id)) }, onClick = { vm.owner.value = id; open = false },
                    leadingIcon = { if (v.ownerId == id) Icon(Icons.Default.Check, null) else MemberAvatar(vm.member(id), 24.dp) })
            }
        }
    }
}

// ============================================================ Heute

@Composable
private fun TodayTab(vm: CycleViewModel, v: CycleViewModel.View, onLog: (LocalDate) -> Unit, onCalendar: () -> Unit) {
    val today = LocalDate.now()
    val t = Cycles.today(v.periods, v.settings, today)
    val stats = Cycles.stats(v.periods, v.settings)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Großer Kopfbereich
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFF3E5F5), Color(0xFFFCE4EC), Color(0xFFFFEBEE)))).padding(22.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                t.chance?.let { Text(it.text.uppercase(Locale.GERMAN), fontSize = 12.sp, letterSpacing = 1.sp, color = Color(0xFF4A148C), textAlign = TextAlign.Center) }
                val until = t.daysUntilPeriod
                val (head, big) = when {
                    t.lastStart == null -> "Willkommen" to "Trag deine letzte Periode ein"
                    t.inPeriodDay != null -> "Periode" to "Tag ${t.inPeriodDay}"
                    until == null -> "Periode" to "–"
                    until > 1 -> "Periode in" to "$until Tagen"
                    until == 1 -> "Periode" to "morgen"
                    until == 0 -> "Periode" to "heute erwartet"
                    else -> "Periode überfällig seit" to "${-until} ${if (until == -1) "Tag" else "Tagen"}"
                }
                Text(head, fontSize = 22.sp, fontWeight = FontWeight.Medium, color = Color(0xFF311B92), modifier = Modifier.padding(top = 8.dp))
                Text(big, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black, color = Color(0xFF1A1A2E), textAlign = TextAlign.Center)
                t.next?.let { Text("${it.periodStart.format(dm)} – nächste Periode", fontSize = 17.sp, color = Color(0xFF37474F)) }
                if (v.own) {
                    Spacer(Modifier.height(14.dp))
                    if (t.inPeriodDay != null) OutlinedButton(onClick = { vm.endPeriod(today) }, border = BorderStroke(2.dp, Pink)) { Text("Periode endet heute", color = Pink, fontSize = 17.sp) }
                    else Button(onClick = { vm.startPeriod(today) }, colors = ButtonDefaults.buttonColors(containerColor = Pink), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                        Text("Periode hat begonnen", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    if (t.lastStart == null) TextButton(onClick = onCalendar) { Text("Frühere Tage im Kalender eintragen") }
                }
            }
        }

        if (t.lastStart != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniCard("Zyklustag", Color(0xFFEDE7F6)) { CycleRing(t.cycleDay ?: 0, maxOf(stats.avgCycle, t.cycleDay ?: 0)) }
                t.next?.let { n -> MiniCard("Nächste Periode", PinkSoft) { BigDate(n.periodStart, "💧") } }
                if (v.settings.showFertility) {
                    val preds = Cycles.predictions(v.periods, v.settings, today, 2)
                    preds.firstOrNull { !it.fertileEnd.isBefore(today) }?.let { p ->
                        MiniCard("Fruchtbare Tage", YellowSoft) { BigDate(p.fertileStart, "🌱", "bis ${p.fertileEnd.format(dm)}") }
                        MiniCard("Eisprung", Color(0xFFFFF3E0)) { BigDate(p.ovulation, "🟠") }
                    }
                }
            }
            CycleBarCard(v, t, stats)
        }

        if (v.own) {
            val log = v.days[today.toString()]
            FpCard(onClick = { onLog(today) }) {
                Text("Wie fühlst du dich heute?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (log == null || log.isEmpty) Text("Blutung, Symptome, Stimmung, Temperatur oder Notizen eintragen.", style = MaterialTheme.typography.bodyMedium)
                else Text(logSummary(log), style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton(onClick = { onLog(today) }, Modifier.padding(top = 8.dp)) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(6.dp)); Text("Tagebuch") }
            }
        }
        Text("Die Vorhersage ist eine Schätzung aus deinen bisherigen Zyklen – keine Verhütungsmethode.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun MiniCard(title: String, color: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = RoundedCornerShape(22.dp), modifier = Modifier.size(width = 150.dp, height = 150.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF311B92), maxLines = 2, fontSize = 15.sp, lineHeight = 17.sp)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, content = content) }
        }
    }
}

@Composable
private fun BigDate(d: LocalDate, emoji: String, sub: String? = null) {
    Text(emoji, fontSize = 26.sp)
    Text(d.format(dm), fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color(0xFF1A1A2E))
    Text(sub ?: relDays(d), fontSize = 13.sp, color = Color(0xFF455A64))
}

private fun relDays(d: LocalDate): String {
    val n = ChronoUnit.DAYS.between(LocalDate.now(), d).toInt()
    return when { n == 0 -> "heute"; n == 1 -> "morgen"; n > 1 -> "in $n Tagen"; n == -1 -> "gestern"; else -> "vor ${-n} Tagen" }
}

@Composable
private fun CycleRing(day: Int, length: Int) {
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            drawArc(Color(0x22000000), -90f, 360f, false, style = Stroke(stroke))
            val frac = if (length > 0) day.toFloat() / length else 0f
            drawArc(Brush.sweepGradient(listOf(Pink, Color(0xFFFFC107), Pink)), -90f, 360f * frac.coerceIn(0f, 1f), false, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text("$day", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color(0xFF311B92))
    }
}

/** Balken des laufenden Zyklus: Periode, fruchtbare Tage, Eisprung, Heute. */
@Composable
private fun CycleBarCard(v: CycleViewModel.View, t: CycleToday, stats: CycleStats) {
    val start = t.lastStart ?: return
    val current = Cycles.predictions(v.periods, v.settings, t.date, 1).first()
    val length = maxOf(stats.avgCycle, t.cycleDay ?: 0)
    val periodDays = v.periods.firstOrNull { it.start == start.toString() }?.days ?: stats.avgPeriod
    FpCard {
        Text("Heute – Zyklustag ${t.cycleDay}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        t.chance?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(start.format(dm), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp))
        Canvas(Modifier.fillMaxWidth().height(34.dp).padding(vertical = 6.dp)) {
            val w = size.width; val h = size.height
            fun x(day: Int) = w * day / length
            drawRoundRect(Color(0xFFEDE7E7), size = Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
            drawRoundRect(Color(0xFFFF6F91), size = Size(x(periodDays), h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
            if (v.settings.showFertility) {
                val fs = ChronoUnit.DAYS.between(start, current.fertileStart).toInt()
                val ov = ChronoUnit.DAYS.between(start, current.ovulation).toInt()
                drawRoundRect(Color(0xFFFFD54F), topLeft = Offset(x(fs), 0f), size = Size(x(7), h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
                drawCircle(Color(0xFFFF7043), radius = h * 0.42f, center = Offset(x(ov) + x(1) / 2, h / 2))
                drawCircle(Color.White, radius = h * 0.18f, center = Offset(x(ov) + x(1) / 2, h / 2))
            }
            val tx = x((t.cycleDay ?: 1) - 1) + x(1) / 2
            drawLine(Purple, Offset(tx, -6f), Offset(tx, h + 6f), strokeWidth = 4f)
        }
        // „Heute“ steht unter der Markierung
        val frac = (((t.cycleDay ?: 1) - 0.5f) / length).coerceIn(0.05f, 0.95f)
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(frac))
            Text("Heute", style = MaterialTheme.typography.labelSmall, color = Purple, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1 - frac))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Tag 1", style = MaterialTheme.typography.labelSmall)
            Text("Tag $length", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun logSummary(d: CycleDayData): String = buildList {
    Cycles.FLOWS.firstOrNull { it.first == d.flow }?.let { add("Blutung: ${it.second}") }
    addAll(d.symptoms.mapNotNull { s -> Cycles.SYMPTOMS.firstOrNull { it.first == s }?.second })
    addAll(d.moods.mapNotNull { s -> Cycles.MOODS.firstOrNull { it.first == s }?.second })
    d.temperature?.let { add("%.2f °C".format(Locale.GERMAN, it)) }
    d.weight?.let { add("%.1f kg".format(Locale.GERMAN, it)) }
    if (d.intimate) add("❤️ Intim" + when (d.protectedSex) { true -> " (verhütet)"; false -> " (ungeschützt)"; null -> "" })
    if (d.ovulationTest == 2) add("Eisprungtest positiv") else if (d.ovulationTest == 1) add("Eisprungtest negativ")
    if (d.pregnancyTest == 2) add("Schwangerschaftstest positiv") else if (d.pregnancyTest == 1) add("Schwangerschaftstest negativ")
    if (d.pillTaken) add("💊 Pille")
    if (d.waterGlasses > 0) add("💧 ${d.waterGlasses} Gläser")
    d.sleepHours?.let { add("😴 ${it.toString().removeSuffix(".0")} h Schlaf") }
    d.note?.let { add("📝 $it") }
}.joinToString(" · ")

// ============================================================ Kalender

@Composable
private fun CalendarTab(vm: CycleViewModel, v: CycleViewModel.View, onLog: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selected by remember { mutableStateOf(today) }
    var actionDay by remember { mutableStateOf<LocalDate?>(null) }
    var noteDay by remember { mutableStateOf<LocalDate?>(null) }
    var editPeriod by remember { mutableStateOf<CyclePeriodData?>(null) }
    val first = month.atDay(1)
    val gridStart = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val kinds = remember(v.periods, v.settings, month) { Cycles.dayKinds(v.periods, v.settings, today, gridStart, gridStart.plusDays(41)) }
    val starts = remember(v.periods) { v.periods.mapNotNull { Cycles.parse(it.start) }.sorted() }
    fun cycleDay(d: LocalDate): Int? {
        val s = starts.lastOrNull { !it.isAfter(d) } ?: return null
        val next = Cycles.predictions(v.periods, v.settings, today, 40).drop(1).map { it.periodStart }
        // In der Zukunft ab der jeweils vorhergesagten Periode zählen
        val base = (listOf(s) + next.filter { !it.isAfter(d) && it.isAfter(s) }).max()
        return ChronoUnit.DAYS.between(base, d).toInt() + 1
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Vorheriger Monat") }
            Text(month.format(monthFmt).replaceFirstChar { it.uppercase() }, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Nächster Monat") }
        }
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.SHORT, Locale.GERMAN), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
        }
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (dow in 0 until 7) {
                    val d = gridStart.plusDays((week * 7 + dow).toLong())
                    val inMonth = d.month == month.month
                    val kind = kinds[d] ?: CycleDayKind.NONE
                    val bg = when (kind) {
                        CycleDayKind.PERIOD -> PinkMid
                        CycleDayKind.PREDICTED_PERIOD -> PinkSoft
                        CycleDayKind.FERTILE, CycleDayKind.OVULATION -> Yellow.copy(alpha = 0.55f)
                        CycleDayKind.NONE -> Color.Transparent
                    }
                    val border = when {
                        d == selected -> BorderStroke(3.dp, Purple)
                        d == today -> BorderStroke(2.dp, Purple.copy(alpha = 0.6f))
                        kind == CycleDayKind.PREDICTED_PERIOD -> BorderStroke(1.dp, Pink.copy(alpha = 0.5f))
                        else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    }
                    Box(
                        Modifier.weight(1f).height(62.dp).padding(1.dp).clip(RoundedCornerShape(8.dp)).background(bg).border(border, RoundedCornerShape(8.dp))
                            .clickable { selected = d; if (v.own) actionDay = d },
                    ) {
                        if (inMonth || kind != CycleDayKind.NONE) {
                            cycleDay(d)?.let { Text("$it", Modifier.align(Alignment.TopEnd).padding(3.dp), fontSize = 10.sp, color = if (kind == CycleDayKind.PERIOD) Pink else Color.Gray) }
                            if (kind == CycleDayKind.OVULATION) Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(9.dp).clip(CircleShape).background(Orange))
                            if (kind == CycleDayKind.FERTILE) Text("🌱", Modifier.align(Alignment.TopStart).padding(1.dp), fontSize = 9.sp)
                        }
                        Text(
                            "${d.dayOfMonth}", Modifier.align(Alignment.BottomStart).padding(start = 5.dp, bottom = 3.dp),
                            fontSize = 19.sp, fontWeight = if (d == today) FontWeight.Black else FontWeight.Medium,
                            color = when {
                                !inMonth -> Color.Gray.copy(alpha = 0.5f)
                                kind == CycleDayKind.PERIOD || kind == CycleDayKind.PREDICTED_PERIOD -> Color(0xFFC2185B)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (v.days[d.toString()]?.isEmpty == false) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(6.dp).clip(CircleShape).background(Purple))
                    }
                }
            }
        }
        // Legende
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            Legend(PinkMid, "Periode"); Legend(PinkSoft, "Erwartet")
            if (v.settings.showFertility) { Legend(Yellow, "Fruchtbar"); Legend(Orange, "Eisprung", round = true) }
        }

        // Ausgewählter Tag
        val kind = kinds[selected] ?: CycleDayKind.NONE
        val isPeriod = vm.isPeriodDay(selected)
        FpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(selected.format(dmy), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    cycleDay(selected)?.let { Text("Zyklustag $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (v.own) FilledTonalButton(onClick = { onLog(selected) }) { Icon(Icons.Default.Edit, null); Spacer(Modifier.width(4.dp)); Text("Bearbeiten") }
            }
            Text(
                when (kind) {
                    CycleDayKind.PERIOD -> "🩸 Periode"
                    CycleDayKind.PREDICTED_PERIOD -> "Periode erwartet"
                    CycleDayKind.OVULATION -> "🟠 Voraussichtlicher Eisprung – hohe Wahrscheinlichkeit, schwanger zu werden"
                    CycleDayKind.FERTILE -> "🌱 Fruchtbare Tage – hohe Wahrscheinlichkeit, schwanger zu werden"
                    CycleDayKind.NONE -> if (v.settings.showFertility) "Geringe Wahrscheinlichkeit, schwanger zu werden" else ""
                }, Modifier.padding(top = 6.dp),
            )
            v.days[selected.toString()]?.takeIf { !it.isEmpty }?.let { Text(logSummary(it), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium) }
            if (v.own && !selected.isAfter(today)) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Periodentag", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Switch(isPeriod, onCheckedChange = { vm.togglePeriodDay(selected) }, colors = SwitchDefaults.colors(checkedTrackColor = Pink))
            }
        }
        Spacer(Modifier.height(40.dp))
    }

    actionDay?.let { d ->
        DayActionsSheet(
            date = d, isPeriod = vm.isPeriodDay(d), period = vm.periodNear(d), hasNote = !v.days[d.toString()]?.note.isNullOrBlank(),
            onDismiss = { actionDay = null },
            onStart = { vm.startPeriodOn(d); actionDay = null },
            onEndHere = { vm.endPeriod(d); actionDay = null },
            onNote = { noteDay = d; actionDay = null },
            onEditPeriod = { p -> editPeriod = p; actionDay = null },
            onLog = { onLog(d); actionDay = null },
        )
    }
    noteDay?.let { d ->
        NoteDialog(d, v.days[d.toString()]?.note.orEmpty(), onDismiss = { noteDay = null }) { vm.saveNote(d, it); noteDay = null }
    }
    editPeriod?.let { p ->
        EditPeriodDialog(p, onDismiss = { editPeriod = null },
            onDelete = { vm.deletePeriod(p.start); editPeriod = null },
        ) { start, days -> vm.editPeriod(p.start, start, days); editPeriod = null }
    }
}

@Composable
private fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String?, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = sub?.let { { Text(it) } },
        leadingContent = {
            Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = if (enabled) 0.15f else 0.06f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (enabled) color else Color.Gray)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick),
    )
}

/** Menü beim Antippen eines Kalendertags. */
@Composable
private fun DayActionsSheet(
    date: LocalDate, isPeriod: Boolean, period: CyclePeriodData?, hasNote: Boolean,
    onDismiss: () -> Unit, onStart: () -> Unit, onEndHere: () -> Unit, onNote: () -> Unit,
    onEditPeriod: (CyclePeriodData) -> Unit, onLog: () -> Unit,
) {
    val future = date.isAfter(LocalDate.now())
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(date.format(dmy), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (!isPeriod) SheetAction(Icons.Default.WaterDrop, "Beginn der Periode", if (future) "Erst an diesem Tag möglich" else "Die Periode hat an diesem Tag begonnen", Pink, enabled = !future, onClick = onStart)
            else SheetAction(Icons.Default.Stop, "Periode endet an diesem Tag", "Die Periode auf diesen Tag kürzen", Pink, onClick = onEndHere)
            SheetAction(Icons.Default.EditNote, if (hasNote) "Notiz bearbeiten" else "Notiz hinzufügen", null, Purple, onClick = onNote)
            if (period != null) SheetAction(Icons.Default.Edit, "Periode bearbeiten",
                "Beginn ${Cycles.parse(period.start)?.format(dm)} · ${period.days} Tage", Orange) { onEditPeriod(period) }
            SheetAction(Icons.Default.Favorite, "Tagebuch", "Blutung, Symptome, Stimmung, Temperatur …", Color(0xFF00897B), onClick = onLog)
        }
    }
}

@Composable
private fun NoteDialog(date: LocalDate, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notiz · ${date.format(dm)}") },
        text = { OutlinedTextField(text, { text = it.take(1000) }, Modifier.fillMaxWidth().heightIn(min = 120.dp), placeholder = { Text("z. B. Bauchschmerzen, Arzttermin …") }) },
        confirmButton = { Button(onClick = { onSave(text) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun EditPeriodDialog(p: CyclePeriodData, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (LocalDate, Int) -> Unit) {
    val original = Cycles.parse(p.start) ?: LocalDate.now()
    var start by remember { mutableStateOf(original) }
    var days by remember { mutableIntStateOf(p.days) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Periode bearbeiten") },
        text = {
            Column {
                Text("Beginn", fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { start = start.minusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Einen Tag früher") }
                    Text(start.format(dmy), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { start = start.plusDays(1) }, enabled = start.isBefore(LocalDate.now())) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Einen Tag später") }
                }
                Stepper("Dauer (Tage)", days, 1..15) { days = it }
                Text("Ende: ${start.plusDays(days - 1L).format(dmy)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error), modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Periode löschen")
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(start, days) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Periode löschen?") },
        text = { Text("Die Periode ab ${original.format(dmy)} wird entfernt. Die Vorhersage wird neu berechnet.") },
        confirmButton = { Button(onClick = { confirmDelete = false; onDelete() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Löschen") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun Legend(color: Color, label: String, round: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(if (round) CircleShape else RoundedCornerShape(3.dp)).background(color))
        Text(label, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall)
    }
}

// ============================================================ Analyse

@Composable
private fun AnalysisTab(v: CycleViewModel.View) {
    val today = LocalDate.now()
    val stats = Cycles.stats(v.periods, v.settings)
    val history = Cycles.history(v.periods, v.settings, today)
    var all by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FpCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Zyklusanalyse", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Badge(containerColor = Purple) { Text("${history.size}", Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = Color.White) }
            }
            Text(if (stats.basedOn > 0) "Basierend auf den letzten ${stats.basedOn} Zyklen" else "Noch zu wenige Daten – Standardwerte aus den Einstellungen",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox("${stats.avgCycle} Tage", "Mittlerer Zyklus", Color(0xFFE3E8FD), "🔄", Modifier.weight(1f))
                StatBox("${stats.avgPeriod} Tage", "Mittlere Dauer", PinkSoft, "💧", Modifier.weight(1f))
            }
            if (stats.shortest != null) Text("Kürzester ${stats.shortest} · längster ${stats.longest} Tage", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
            if (stats.irregular) Text("⚠️ Deine Zyklen schwanken stark – die Vorhersage ist dann ungenauer. Bei Fragen hilft die Frauenärztin/der Frauenarzt.",
                Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Color(0xFFB45309))
        }

        if (history.isEmpty()) EmptyHint("Noch keine Zyklen. Trag deine Periode ein oder importiere sie in den Einstellungen.")
        else FpCard {
            var lastYear = -1
            (if (all) history else history.take(6)).forEach { c ->
                if (c.start.year != lastYear) {
                    lastYear = c.start.year
                    Text("${c.start.year}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                }
                HorizontalDivider()
                Column(Modifier.padding(vertical = 10.dp)) {
                    Row {
                        Text("${c.start.format(dm)} – ${c.end?.format(dm) ?: "Jetzt"}", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Text("${c.length} Tage", fontWeight = FontWeight.Medium)
                    }
                    Text("${c.periodDays} Tage Periode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DotStrip(c, v.settings.showFertility)
                }
            }
            if (history.size > 6) TextButton(onClick = { all = !all }, Modifier.align(Alignment.CenterHorizontally)) { Text(if (all) "Weniger" else "Mehr", color = Purple, fontWeight = FontWeight.Bold) }
        }

        val temps = v.days.values.mapNotNull { d -> d.temperature?.let { Cycles.parse(d.date)!! to it } }.sortedBy { it.first }
        if (temps.isNotEmpty()) FpCard {
            Text("Temperatur", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val last = temps.last()
            Text("%.2f °C".format(Locale.GERMAN, last.second), fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(last.first.format(dmy), style = MaterialTheme.typography.bodySmall)
            if (temps.size >= 2) TempChart(temps.takeLast(60))
        }

        val symptomCounts = v.days.values.flatMap { it.symptoms }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6)
        if (symptomCounts.isNotEmpty()) FpCard {
            Text("Häufige Symptome", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            symptomCounts.forEach { (k, n) ->
                Row(Modifier.padding(top = 6.dp)) {
                    Text(Cycles.SYMPTOMS.firstOrNull { it.first == k }?.second ?: k, Modifier.weight(1f))
                    Text("${n}×", fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun StatBox(value: String, label: String, color: Color, emoji: String, modifier: Modifier) {
    Surface(color = color, shape = RoundedCornerShape(20.dp), modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(emoji, fontSize = 24.sp, modifier = Modifier.align(Alignment.End))
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(label)
        }
    }
}

/** Punktreihe wie im Original: rosa = Periode, gelb = fruchtbar, orange = Eisprung, grau = sonst. */
@Composable
private fun DotStrip(c: CycleEntry, fertility: Boolean) {
    val fs = c.ovulation?.let { ChronoUnit.DAYS.between(c.start, it).toInt() }
    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (i in 0 until c.length.coerceAtMost(60)) {
            val color = when {
                i < c.periodDays -> Color(0xFFFF4F81)
                fertility && fs != null && i == fs -> Color(0xFFFFA000)
                fertility && fs != null && i in (fs - 5)..(fs + 1) -> Color(0xFFFFD54F)
                else -> Color(0xFFE0E0E0)
            }
            Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun TempChart(points: List<Pair<LocalDate, Double>>) {
    val min = points.minOf { it.second } - 0.1
    val max = points.maxOf { it.second } + 0.1
    val first = points.first().first
    val span = ChronoUnit.DAYS.between(first, points.last().first).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 10.dp)) {
        val path = Path()
        points.forEachIndexed { i, (d, t) ->
            val x = size.width * ChronoUnit.DAYS.between(first, d) / span
            val y = size.height * (1 - ((t - min) / (max - min))).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(Pink, 4.dp.toPx(), Offset(x, y))
        }
        drawPath(path, Pink, style = Stroke(2.dp.toPx()))
    }
}

// ============================================================ Tagebuch


@Composable
private fun DayLogDialog(date: LocalDate, initial: CycleDayData, onDismiss: () -> Unit, onSave: (CycleDayData) -> Unit) {
    var d by remember { mutableStateOf(initial) }
    var temp by remember { mutableStateOf(initial.temperature?.let { "%.2f".format(Locale.GERMAN, it) } ?: "") }
    var weight by remember { mutableStateOf(initial.weight?.let { "%.1f".format(Locale.GERMAN, it) } ?: "") }
    var sleep by remember { mutableStateOf(initial.sleepHours?.toString()?.removeSuffix(".0")?.replace('.', ',') ?: "") }
    var note by remember { mutableStateOf(initial.note ?: "") }
    fun num(s: String) = s.replace(',', '.').trim().toDoubleOrNull()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                TopAppBar(
                    title = { Text(date.format(dmy)) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Schließen") } },
                    actions = {
                        TextButton(onClick = {
                            onSave(d.copy(temperature = num(temp), weight = num(weight), sleepHours = num(sleep), note = note.trim().ifEmpty { null }))
                        }) { Text("Speichern", fontWeight = FontWeight.Bold) }
                    },
                )
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Section("🩸 Blutung") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(d.flow == 0, onClick = { d = d.copy(flow = 0) }, label = { Text("Keine") })
                            Cycles.FLOWS.forEach { (k, l) -> FilterChip(d.flow == k, onClick = { d = d.copy(flow = k) }, label = { Text(l) }) }
                        }
                    }
                    Section("Symptome") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Cycles.SYMPTOMS.forEach { (k, l) ->
                                FilterChip(k in d.symptoms, onClick = { d = d.copy(symptoms = if (k in d.symptoms) d.symptoms - k else d.symptoms + k) }, label = { Text(l) })
                            }
                        }
                    }
                    Section("Stimmung") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Cycles.MOODS.forEach { (k, l) -> FilterChip(k in d.moods, onClick = { d = d.copy(moods = if (k in d.moods) d.moods - k else d.moods + k) }, label = { Text(l) }) }
                        }
                    }
                    Section("❤️ Intimität") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sex gehabt", Modifier.weight(1f)); Switch(d.intimate, onCheckedChange = { d = d.copy(intimate = it, protectedSex = if (it) d.protectedSex else null) })
                        }
                        if (d.intimate) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(d.protectedSex == true, onClick = { d = d.copy(protectedSex = true) }, label = { Text("Verhütet") })
                            FilterChip(d.protectedSex == false, onClick = { d = d.copy(protectedSex = false) }, label = { Text("Ungeschützt") })
                        }
                    }
                    Section("Tests") {
                        TriChoice("Eisprungtest", d.ovulationTest) { d = d.copy(ovulationTest = it) }
                        TriChoice("Schwangerschaftstest", d.pregnancyTest) { d = d.copy(pregnancyTest = it) }
                    }
                    Section("Ausfluss (Zervixschleim)") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "–", 1 to "Trocken", 2 to "Klebrig", 3 to "Cremig", 4 to "Wässrig", 5 to "Spinnbar").forEach { (k, l) ->
                                FilterChip(d.discharge == k, onClick = { d = d.copy(discharge = k) }, label = { Text(l) })
                            }
                        }
                    }
                    Section("Körper") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(temp, { temp = it }, Modifier.weight(1f), label = { Text("Temperatur °C") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            OutlinedTextField(weight, { weight = it }, Modifier.weight(1f), label = { Text("Gewicht kg") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(sleep, { sleep = it }, Modifier.weight(1f), label = { Text("Schlaf (Std.)") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("💧 Wasser: ${d.waterGlasses} Gläser", style = MaterialTheme.typography.bodySmall)
                                Row {
                                    IconButton(onClick = { d = d.copy(waterGlasses = (d.waterGlasses - 1).coerceAtLeast(0)) }) { Icon(Icons.Default.Remove, "Weniger") }
                                    IconButton(onClick = { d = d.copy(waterGlasses = (d.waterGlasses + 1).coerceAtMost(30)) }) { Icon(Icons.Default.Add, "Mehr") }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("💊 Pille genommen", Modifier.weight(1f)); Switch(d.pillTaken, onCheckedChange = { d = d.copy(pillTaken = it) })
                        }
                    }
                    Section("📝 Notiz") { OutlinedTextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(), minLines = 3) }
                    if (!initial.isEmpty) TextButton(onClick = { onSave(CycleDayData(date.toString())) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Delete, null); Text("Eintrag löschen")
                    }
                    Spacer(Modifier.height(60.dp))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun TriChoice(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        listOf(0 to "–", 1 to "negativ", 2 to "positiv").forEach { (k, l) ->
            FilterChip(value == k, onClick = { onChange(k) }, label = { Text(l) }, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

// ============================================================ Einstellungen


@Composable
fun CycleSettingsScreen(nav: NavHostController, vm: CycleViewModel = hiltViewModel()) {
    val v by vm.view.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val s = v.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<CycleViewModel.ImportPreview?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pill by remember(s.pillTime) { mutableStateOf(s.pillTime ?: "") }
    fun save(n: CycleSettingsData) = vm.saveSettings(n)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { vm.readImport(uri).onSuccess { preview = it }.onFailure { message = "Import nicht möglich: ${it.message}" } }
    }
    if (s.lock) SecureScreen()

    SubScaffold("Zyklus-Einstellungen", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Section("Zyklus") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Durchschnitt automatisch")
                        Text("aus den letzten 6 Zyklen", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(s.autoAverage, onCheckedChange = { save(s.copy(autoAverage = it)) })
                }
                Stepper("Zykluslänge (ohne Daten)", s.cycleLength, Cycles.PLAUSIBLE) { save(s.copy(cycleLength = it)) }
                Stepper("Periodenlänge (ohne Daten)", s.periodLength, 1..15) { save(s.copy(periodLength = it)) }
                Stepper("Lutealphase (Eisprung → Periode)", s.lutealLength, 8..20) { save(s.copy(lutealLength = it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fruchtbare Tage & Eisprung anzeigen", Modifier.weight(1f)); Switch(s.showFertility, onCheckedChange = { save(s.copy(showFertility = it)) })
                }
            }
            Section("Erinnerungen") {
                Text("Vor der nächsten Periode")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "Aus", 0 to "Am Tag", 1 to "1 Tag", 2 to "2 Tage", 3 to "3 Tage", 5 to "5 Tage").forEach { (k, l) ->
                        FilterChip(s.remindPeriodDaysBefore == k, onClick = { save(s.copy(remindPeriodDaysBefore = k)) }, label = { Text(l) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Beginn der fruchtbaren Tage", Modifier.weight(1f)); Switch(s.remindFertile, onCheckedChange = { save(s.copy(remindFertile = it)) }, enabled = s.showFertility)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(pill, { pill = it.take(5) }, Modifier.weight(1f), label = { Text("Pille täglich um (HH:MM)") }, singleLine = true, placeholder = { Text("aus") })
                    TextButton(onClick = {
                        val t = pill.trim()
                        if (t.isEmpty()) save(s.copy(pillTime = null))
                        else if (Medications.validTime(t)) save(s.copy(pillTime = t)) else message = "Bitte die Uhrzeit als HH:MM eingeben, z. B. 08:00."
                    }) { Text("Übernehmen") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Unauffällige Benachrichtigungen")
                        Text("„Erinnerung aus deinem Kalender“ statt Klartext", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(s.discreetNotifications, onCheckedChange = { save(s.copy(discreetNotifications = it)) })
                }
            }
            Section("🔒 Datenschutz") {
                Text("Deine Zyklusdaten sieht nur du – auch Eltern nicht. Auf dem Server werden sie verschlüsselt gespeichert.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mit Fingerabdruck/PIN schützen")
                        Text("keine Screenshots, keine Vorschau", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(s.lock, onCheckedChange = { on ->
                        if (on && !AppLock.available(context)) message = "Bitte zuerst eine Bildschirmsperre am Handy einrichten." else save(s.copy(lock = on))
                    })
                }
                HorizontalDivider()
                Text("Partner-Modus: teilen mit", fontWeight = FontWeight.Medium)
                Text("Ausgewählte sehen deine Perioden und die Vorhersage (nur lesen).", style = MaterialTheme.typography.bodySmall)
                members.filter { it.id != vm.myId && it.status == MemberStatus.ACTIVE }.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable {
                        save(s.copy(sharedWith = if (m.id in s.sharedWith) s.sharedWith - m.id else s.sharedWith + m.id))
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(m.id in s.sharedWith, onCheckedChange = null)
                        MemberAvatar(m, 28.dp); Text(m.name, Modifier.padding(start = 8.dp))
                    }
                }
                if (s.sharedWith.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auch Tagebuch teilen (Symptome, Notizen …)", Modifier.weight(1f)); Switch(s.shareDetails, onCheckedChange = { save(s.copy(shareDetails = it)) })
                }
            }
            Section("Daten") {
                Text("Import aus anderen Apps: Sicherung der App „Periodenkalender“ (.pc), Kalenderdatei (.ics), CSV/Text mit Daten oder JSON-Export. Vorhandene Einträge bleiben erhalten.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FileOpen, null); Spacer(Modifier.width(6.dp)); Text("Importieren") }
                OutlinedButton(onClick = { runCatching { context.startActivity(vm.exportIntent()) }.onFailure { message = "Export fehlgeschlagen: ${it.message}" } }) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Als CSV exportieren")
                }
                TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.DeleteForever, null); Text("Alle Zyklusdaten löschen")
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Import") },
            text = {
                Column {
                    Text(p.result.format, fontWeight = FontWeight.Medium)
                    Text("${p.result.periods.size} Perioden gefunden" + (if (p.result.periods.isNotEmpty()) " (${p.result.periods.first().start.toDate()} bis ${p.result.periods.last().start.toDate()})" else "") + ".")
                    if (p.skipped > 0) Text("${p.skipped} davon sind schon eingetragen und werden übersprungen.")
                    if (p.result.days.isNotEmpty()) Text("${p.newDays.size} Tagebuch-Einträge (Temperatur, Notizen …) werden übernommen.")
                    Text("\nNeu übernommen: ${p.newPeriods.size} Perioden.", fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = { Button(onClick = { vm.applyImport(p); message = "${p.newPeriods.size} Perioden importiert."; preview = null }, enabled = p.newPeriods.isNotEmpty() || p.newDays.isNotEmpty()) { Text("Übernehmen") } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Abbrechen") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Alle Zyklusdaten löschen?") },
        text = { Text("Perioden, Tagebuch und Einstellungen werden auf allen Geräten und auf dem Server gelöscht. Das lässt sich nicht rückgängig machen. Tipp: vorher als CSV exportieren.") },
        confirmButton = { Button(onClick = { vm.deleteAll(); confirmDelete = false; nav.popBackStack() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Löschen") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }, text = { Text(m) }) }
}

private fun String.toDate(): String = Cycles.parse(this)?.format(dmy) ?: this

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton(onClick = { if (value > range.first) onChange(value - 1) }) { Icon(Icons.Default.Remove, "Weniger") }
        Text("$value", fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(min = 28.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { if (value < range.last) onChange(value + 1) }) { Icon(Icons.Default.Add, "Mehr") }
    }
}
