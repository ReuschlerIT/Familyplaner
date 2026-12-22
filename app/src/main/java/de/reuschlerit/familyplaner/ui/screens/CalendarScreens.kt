package de.reuschlerit.familyplaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import de.reuschlerit.familyplaner.ui.theme.parseColor
import de.reuschlerit.familyplaner.data.Item
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

// ====================== Kalender: Monat, Woche, Tag, Liste (Woche beginnt Montag) ======================

private enum class CalView(val label: String) { MONTH("Monat"), WEEK("Woche"), DAY("Tag"), LIST("Liste") }

private val weekdayShort = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
private fun LocalDate.weekStart(): LocalDate = minusDays((dayOfWeek.value - 1).toLong())
private fun LocalDate.isoWeek(): Int = get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear())

/** Termin-Vorkommen pro Tag im Bereich (mehrtägige Termine an jedem Tag). */
private fun List<Item<EventData>>.byDay(from: LocalDate, toExclusive: LocalDate): Map<LocalDate, List<Item<EventData>>> {
    val map = HashMap<LocalDate, MutableList<Item<EventData>>>()
    expand(from.minusDays(31), toExclusive).forEach { ev ->
        val s = ev.data.start.toLocalDateTime().toLocalDate()
        val e = (if (ev.data.end > ev.data.start) ev.data.end - 1 else ev.data.end).toLocalDateTime().toLocalDate()
        var d = if (s.isBefore(from)) from else s
        while (!d.isAfter(e) && d.isBefore(toExclusive)) { map.getOrPut(d) { mutableListOf() }.add(ev); d = d.plusDays(1) }
    }
    return map.mapValues { (_, l) -> l.distinctBy { it.id + it.data.start }.sortedWith(compareBy({ !it.data.allDay }, { it.data.start })) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(vm: FamilyViewModel, nav: NavHostController) {
    val events by vm.events.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
    val view = CalView.entries.firstOrNull { it.name == design.calendarView } ?: CalView.MONTH
    val today = LocalDate.now()
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(selectedEpochDay)
    val select: (LocalDate) -> Unit = { selectedEpochDay = it.toEpochDay() }
    val fallback = MaterialTheme.colorScheme.primary
    val colorOf: (Item<EventData>) -> Color = { ev ->
        val m = ev.data.memberIds.firstNotNullOfOrNull { id -> members.firstOrNull { it.id == id } } ?: members.firstOrNull { it.id == ev.ownerId }
        m?.let { parseColor(it.color, fallback) } ?: fallback
    }
    val open: (Item<EventData>) -> Unit = { nav.navigate("event/${it.id}") }
    fun shift(dir: Int) = select(when (view) {
        CalView.MONTH -> selected.plusMonths(dir.toLong())
        CalView.WEEK, CalView.LIST -> selected.plusWeeks(dir.toLong())
        CalView.DAY -> selected.plusDays(dir.toLong())
    })

    SubScaffold(
        "Kalender", nav,
        actions = {
            TextButton(onClick = { select(today) }) { Text("Heute") }
            if (vm.canWrite(Module.CALENDAR)) IconButton(onClick = { nav.navigate("calendar-import") }) { Icon(Icons.Default.Download, "Kalender importieren") }
        },
        fab = {
            if (vm.canWrite(Module.CALENDAR)) FloatingActionButton(onClick = { nav.navigate("event/new") }) { Icon(Icons.Default.Add, "Neuer Termin") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                CalView.entries.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = view == v,
                        onClick = { de.reuschlerit.familyplaner.ui.theme.DesignStore.update { it.copy(calendarView = v.name) } },
                        shape = SegmentedButtonDefaults.itemShape(i, CalView.entries.size),
                        icon = {},
                    ) { Text(v.label, maxLines = 1) }
                }
            }
            // Zeitraum mit Pfeilen
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val label = when (view) {
                    CalView.MONTH -> selected.format(DateTimeFormatter.ofPattern("MMMM yyyy", DE))
                    CalView.WEEK -> {
                        val ws = selected.weekStart()
                        "KW ${ws.isoWeek()} · ${ws.format(DateTimeFormatter.ofPattern("d. MMM", DE))} – ${ws.plusDays(6).format(DateTimeFormatter.ofPattern("d. MMM yyyy", DE))}"
                    }
                    CalView.DAY -> selected.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", DE))
                    CalView.LIST -> "Ab " + selected.format(DateTimeFormatter.ofPattern("EE, d. MMMM", DE))
                }
                Text(label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                IconButton(onClick = { shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Zurück") }
                IconButton(onClick = { shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Weiter") }
            }
            // Wischen nach links/rechts blättert
            var drag by remember { mutableFloatStateOf(0f) }
            Box(Modifier.fillMaxSize().pointerInput(view) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag > 120f) shift(-1) else if (drag < -120f) shift(1) },
                ) { _, d -> drag += d }
            }) {
                when (view) {
                    CalView.MONTH -> MonthView(vm, nav, events, selected, today, colorOf, select, open)
                    CalView.WEEK -> WeekView(events, selected, today, colorOf, { select(it); de.reuschlerit.familyplaner.ui.theme.DesignStore.update { s -> s.copy(calendarView = CalView.DAY.name) } }, open)
                    CalView.DAY -> DayView(nav, events, selected, today, colorOf, open)
                    CalView.LIST -> AgendaView(events, selected, today, colorOf, open)
                }
            }
        }
    }
}

@Composable
private fun MonthView(
    vm: FamilyViewModel, nav: NavHostController, events: List<Item<EventData>>, selected: LocalDate, today: LocalDate,
    colorOf: (Item<EventData>) -> Color, onSelect: (LocalDate) -> Unit, open: (Item<EventData>) -> Unit,
) {
    val month = java.time.YearMonth.from(selected)
    val first = month.atDay(1)
    val start = first.weekStart()
    val weeks = ((first.dayOfWeek.value - 1) + month.lengthOfMonth() + 6) / 7
    val byDay = remember(events, month) { events.byDay(start, start.plusDays(weeks * 7L)) }
    val dayEvents = byDay[selected].orEmpty()
    val weekend = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
    // 0.17.0: Tag antippen öffnet ein Fenster mit den Terminen des Tages (ansehen, bearbeiten, neu eintragen)
    var popupDay by remember { mutableStateOf<LocalDate?>(null) }
    popupDay?.let { d ->
        DayPopup(vm, nav, d, byDay[d].orEmpty(), today, colorOf, onDismiss = { popupDay = null })
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = 6.dp)) {
                Row(Modifier.padding(vertical = 4.dp)) {
                    Spacer(Modifier.width(24.dp))
                    weekdayShort.forEachIndexed { i, d ->
                        Text(d, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                            color = if (i >= 5) weekend else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                    }
                }
                repeat(weeks) { w ->
                    val ws = start.plusDays(w * 7L)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row {
                        Text("${ws.isoWeek()}", Modifier.width(24.dp).padding(top = 8.dp), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        for (i in 0..6) {
                            val day = ws.plusDays(i.toLong())
                            val inMonth = day.month == month.month
                            val isSel = day == selected
                            val isToday = day == today
                            Column(
                                Modifier.weight(1f).heightIn(min = 72.dp).padding(1.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { onSelect(day); popupDay = day }.padding(vertical = 4.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent), contentAlignment = Alignment.Center) {
                                    Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isToday -> MaterialTheme.colorScheme.onPrimary
                                            !inMonth -> MaterialTheme.colorScheme.outline
                                            i >= 5 -> weekend
                                            else -> MaterialTheme.colorScheme.onSurface
                                        })
                                }
                                val evs = byDay[day].orEmpty()
                                evs.take(3).forEach { ev ->
                                    Text(ev.data.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                                        fontSize = 9.sp, lineHeight = 11.sp, color = Color.White, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).clip(RoundedCornerShape(4.dp))
                                            .background(colorOf(ev).copy(alpha = if (inMonth) 0.9f else 0.45f)).padding(horizontal = 3.dp, vertical = 1.dp))
                                }
                                if (evs.size > 3) Text("+${evs.size - 3}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        item { SectionTitle(selected.format(dayFmt) + if (selected == today) " · Heute" else "", Modifier.padding(horizontal = 16.dp)) }
        if (dayEvents.isEmpty()) item { Text("Keine Termine", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)) }
        items(dayEvents, key = { "d" + it.id + it.data.start }) { ev ->
            Box(Modifier.padding(horizontal = 16.dp)) { EventCard(ev, colorOf(ev)) { open(ev) } }
        }
        item { Box(Modifier.padding(horizontal = 16.dp)) { de.reuschlerit.familyplaner.ui.modules.DayRides(selected, nav) } }
        item { Box(Modifier.padding(horizontal = 16.dp)) { de.reuschlerit.familyplaner.ui.phase3.DayExtras(selected, nav) } }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

/** 0.17.0: Fenster für einen Tag – Termine ansehen (Zeit, Ort, Notiz), antippen zum Bearbeiten, neuen Termin für diesen Tag anlegen. */
@Composable
private fun DayPopup(
    vm: FamilyViewModel, nav: NavHostController, day: LocalDate, events: List<Item<EventData>>, today: LocalDate,
    colorOf: (Item<EventData>) -> Color, onDismiss: () -> Unit,
) {
    val canWrite = vm.canWrite(Module.CALENDAR)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(day.format(dayFmt) + if (day == today) " · Heute" else "") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (events.isEmpty()) Text("Keine Termine an diesem Tag.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                events.forEach { ev ->
                    val color = colorOf(ev)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp).height(IntrinsicSize.Min).clip(MaterialTheme.shapes.small)
                            .background(color.copy(alpha = 0.13f)).clickable { onDismiss(); nav.navigate("event/${ev.id}") },
                    ) {
                        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(ev.data.title, style = MaterialTheme.typography.titleSmall)
                            Text(listOfNotNull(ev.data.timeLabel(), ev.data.location).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ev.data.notes?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        Icon(if (canWrite) Icons.Default.Edit else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (canWrite) "Bearbeiten" else "Ansehen",
                            Modifier.align(Alignment.CenterVertically).padding(end = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            if (canWrite) Button(onClick = {
                onDismiss()
                nav.navigate("event/new?start=${day.atTime(9, 0).toMillis()}")
            }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Neuer Termin") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/** Termin als farbige Karte mit Leiste links. */
@Composable
private fun EventCard(ev: Item<EventData>, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).height(IntrinsicSize.Min).clip(MaterialTheme.shapes.small)
            .background(color.copy(alpha = 0.13f)).clickable(onClick = onClick),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(ev.data.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(listOfNotNull(ev.data.timeLabel(), ev.data.location).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WeekView(
    events: List<Item<EventData>>, selected: LocalDate, today: LocalDate,
    colorOf: (Item<EventData>) -> Color, onDay: (LocalDate) -> Unit, open: (Item<EventData>) -> Unit,
) {
    val ws = selected.weekStart()
    val byDay = remember(events, ws) { events.byDay(ws, ws.plusDays(7)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 96.dp)) {
        items((0..6).map { ws.plusDays(it.toLong()) }, key = { it.toEpochDay() }) { day ->
            val isToday = day == today
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(
                    Modifier.width(52.dp).clip(MaterialTheme.shapes.medium)
                        .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { onDay(day) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val fg = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    Text(weekdayShort[day.dayOfWeek.value - 1], style = MaterialTheme.typography.labelMedium, color = fg)
                    Text("${day.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = fg)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    val evs = byDay[day].orEmpty()
                    if (evs.isEmpty()) Text("Frei", color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 14.dp))
                    evs.forEach { ev -> EventCard(ev, colorOf(ev)) { open(ev) } }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Spalten für überlappende Termine: (Termin, Spalte, Spaltenzahl der Gruppe). */
private fun layoutColumns(items: List<Pair<Item<EventData>, IntRange>>): List<Triple<Item<EventData>, IntRange, Pair<Int, Int>>> {
    val result = mutableListOf<Triple<Item<EventData>, IntRange, Pair<Int, Int>>>()
    val cluster = mutableListOf<Triple<Item<EventData>, IntRange, Int>>()
    val colEnds = mutableListOf<Int>()
    var clusterEnd = -1
    fun flush() {
        val n = colEnds.size
        cluster.forEach { result += Triple(it.first, it.second, it.third to n) }
        cluster.clear(); colEnds.clear(); clusterEnd = -1
    }
    for ((ev, r) in items.sortedBy { it.second.first }) {
        if (cluster.isNotEmpty() && r.first >= clusterEnd) flush()
        var col = colEnds.indexOfFirst { it <= r.first }
        if (col == -1) { colEnds += r.last; col = colEnds.lastIndex } else colEnds[col] = r.last
        cluster += Triple(ev, r, col)
        clusterEnd = maxOf(clusterEnd, r.last)
    }
    flush()
    return result
}

@Composable
private fun DayView(
    nav: NavHostController, events: List<Item<EventData>>, day: LocalDate, today: LocalDate,
    colorOf: (Item<EventData>) -> Color, open: (Item<EventData>) -> Unit,
) {
    val evs = remember(events, day) { events.onDay(day) }
    val allDay = evs.filter { it.data.allDay }
    val dayStart = day.atStartOfDay().toMillis()
    val timed = evs.filter { !it.data.allDay }.map { ev ->
        val s = ((ev.data.start - dayStart) / 60_000).toInt().coerceIn(0, 1410)
        val e = ((ev.data.end - dayStart) / 60_000).toInt().coerceIn(s + 30, 1440)
        ev to (s..e)
    }
    val placed = remember(timed) { layoutColumns(timed) }
    val hourH = 60.dp
    val scroll = rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var gridTop by remember { mutableIntStateOf(0) }
    LaunchedEffect(day, gridTop) {
        val firstHour = (timed.minOfOrNull { it.second.first } ?: (7 * 60)).coerceAtMost(7 * 60) / 60
        scroll.scrollTo(gridTop + with(density) { (hourH * firstHour).roundToPx() })
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 12.dp)) {
        if (allDay.isNotEmpty()) {
            SectionTitle("Ganztägig")
            allDay.forEach { EventCard(it, colorOf(it)) { open(it) } }
        }
        de.reuschlerit.familyplaner.ui.modules.DayRides(day, nav)
        de.reuschlerit.familyplaner.ui.phase3.DayExtras(day, nav)
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(hourH * 24).onGloballyPositioned { gridTop = it.positionInParent().y.toInt() }) {
            val labelW = 46.dp
            val avail = maxWidth - labelW - 4.dp
            for (h in 0..23) {
                Row(Modifier.offset(y = hourH * h).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text("%02d:00".format(h), Modifier.width(labelW).offset(y = (-7).dp), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            placed.forEach { (ev, r, colInfo) ->
                val (col, cols) = colInfo
                val c = colorOf(ev)
                Column(
                    Modifier.offset(x = labelW + avail / cols * col, y = hourH * (r.first / 60f))
                        .width(avail / cols - 3.dp).height(hourH * ((r.last - r.first) / 60f) - 2.dp)
                        .clip(MaterialTheme.shapes.small).background(c.copy(alpha = 0.9f)).clickable { open(ev) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(ev.data.title, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(ev.data.timeLabel(), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            if (day == today) {
                val now = LocalTime.now()
                val y = hourH * ((now.hour * 60 + now.minute) / 60f)
                Box(Modifier.offset(x = labelW - 4.dp, y = y - 4.dp).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.error))
                Box(Modifier.offset(x = labelW, y = y - 1.dp).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.error))
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun AgendaView(
    events: List<Item<EventData>>, from: LocalDate, today: LocalDate,
    colorOf: (Item<EventData>) -> Color, open: (Item<EventData>) -> Unit,
) {
    val byDay = remember(events, from) { events.byDay(from, from.plusDays(90)) }
    val days = byDay.keys.sorted()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
        if (days.isEmpty()) item { EmptyHint("Keine Termine in den nächsten 90 Tagen.") }
        days.forEach { d ->
            item(key = "h$d") {
                val rel = when (d) { today -> " · Heute"; today.plusDays(1) -> " · Morgen"; else -> "" }
                SectionTitle(d.format(dayFmt) + rel)
            }
            items(byDay[d].orEmpty(), key = { "a$d" + it.id + it.data.start }) { ev -> EventCard(ev, colorOf(ev)) { open(ev) } }
        }
    }
}

// ====================== Termin anlegen / bearbeiten ======================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EventEditScreen(vm: FamilyViewModel, nav: NavHostController, id: String?, prefillTitle: String? = null, prefillStart: Long? = null, prefillAllDay: Boolean = false) {
    val existing by remember(id) { if (id != null) vm.observeEvent(id) else kotlinx.coroutines.flow.flowOf(null) }.collectAsState(initial = null)
    val members by vm.members.collectAsStateWithLifecycle()
    val loaded = id == null || existing != null

    if (!loaded) {
        SubScaffold("Termin", nav) { pad -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("Termin nicht gefunden oder nicht sichtbar.") } }
        return
    }
    val editable = vm.canEditEvent(existing)
    val init = existing?.data
    val now = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0).plusHours(1)

    val defaultStart = prefillStart ?: now.toMillis()
    var title by rememberSaveable(id, init) { mutableStateOf(init?.title ?: prefillTitle ?: "") }
    var start by rememberSaveable(id, init) { mutableLongStateOf(init?.start ?: defaultStart) }
    var end by rememberSaveable(id, init) { mutableLongStateOf(init?.end ?: (defaultStart + 3_600_000L)) }
    var allDay by rememberSaveable(id, init) { mutableStateOf(init?.allDay ?: prefillAllDay) }
    var recurrence by remember(id, init) { mutableStateOf(Recurrences.parse(init?.recurrence)) }
    var until by remember(id, init) { mutableStateOf(init?.recurrenceUntil) }
    var reminder by remember(id, init) { mutableStateOf(init?.reminderMinutes) }
    var location by rememberSaveable(id, init) { mutableStateOf(init?.location ?: "") }
    var notes by rememberSaveable(id, init) { mutableStateOf(init?.notes ?: "") }
    var who by remember(id, init) { mutableStateOf(init?.memberIds?.toSet() ?: setOfNotNull(vm.myId)) }
    var visibility by remember(id, init) { mutableStateOf(init?.childVisibility ?: ChildVisibility.FULL) }
    var overrides by remember(id, init) { mutableStateOf(init?.childVisibilityOverrides ?: emptyMap()) }
    var pick by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val children = members.filter { it.role != Role.PARENT }

    SubScaffold(
        if (id == null) "Neuer Termin" else if (editable) "Termin bearbeiten" else "Termin", nav,
        actions = {
            if (editable && id != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
            if (editable) TextButton(
                enabled = title.isNotBlank() && end >= start,
                onClick = {
                    val data = (init ?: EventData(title, start, end)).copy(
                        title = title.trim(), start = start, end = end, allDay = allDay,
                        recurrence = recurrence?.name, recurrenceUntil = if (recurrence != null) until else null,
                        reminderMinutes = reminder,
                        location = location.ifBlank { null }, notes = notes.ifBlank { null },
                        memberIds = who.toList(),
                        childVisibility = visibility,
                        childVisibilityOverrides = overrides,
                        visibilityManuallySet = vm.isParent && (visibility != ChildVisibility.FULL || overrides.isNotEmpty()),
                    )
                    vm.saveEvent(id, data)
                    nav.popBackStack()
                },
            ) { Text("Speichern") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (init?.busyOnly == true) {
                FpCard {
                    Text(init.title, style = MaterialTheme.typography.titleLarge)
                    Text(init.timeLabel() + " · " + start.toLocalDateTime().format(dayFmt), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Details zu diesem Termin sind für dich nicht sichtbar.", modifier = Modifier.padding(top = 8.dp))
                }
                return@Column
            }
            OutlinedTextField(title, { title = it }, label = { Text("Titel") }, singleLine = true, enabled = editable, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ganztägig", Modifier.weight(1f))
                Switch(allDay, { allDay = it }, enabled = editable)
            }
            DateTimeRow("Beginn", start, allDay, editable, onDate = { pick = "startDate" }, onTime = { pick = "startTime" })
            DateTimeRow("Ende", end, allDay, editable, onDate = { pick = "endDate" }, onTime = { pick = "endTime" })
            // Wiederholung & Erinnerung (Abschnitt 3.1)
            Text("Wiederholen", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<Recurrence?>(null) + Recurrence.entries).forEach { r ->
                    FilterChip(selected = recurrence == r, enabled = editable, onClick = { recurrence = r }, label = { Text(r.label()) })
                }
            }
            if (recurrence != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Endet", Modifier.weight(1f))
                OutlinedButton(onClick = { pick = "until" }, enabled = editable) {
                    Text(until?.toLocalDateTime()?.format(DateTimeFormatter.ofPattern("d. MMM yyyy", DE)) ?: "nie")
                }
                if (until != null && editable) IconButton(onClick = { until = null }) { Icon(Icons.Default.Close, "Kein Ende") }
            }
            Text("Erinnerung", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf<Int?>(null, 0, 10, 30, 60, 120, 1440).forEach { m ->
                    val l = when (m) { null -> "Keine"; 0 -> "Zur Startzeit"; 60 -> "1 Std."; 120 -> "2 Std."; 1440 -> "1 Tag"; else -> "$m Min." }
                    FilterChip(selected = reminder == m, enabled = editable, onClick = { reminder = m }, label = { Text(l) })
                }
            }
            if (init?.sourceId?.startsWith("device:") == true) Text(
                "📱 Aus dem Handy-Kalender importiert. Änderungen dort werden beim nächsten Abgleich übernommen.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(location, { location = it }, label = { Text("Ort") }, singleLine = true, enabled = editable, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text("Notiz") }, minLines = 2, enabled = editable, modifier = Modifier.fillMaxWidth())

            SectionTitle("Wer ist dabei?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                members.forEach { m ->
                    val sel = m.id in who
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable(enabled = editable) { who = if (sel) who - m.id else who + m.id }.padding(4.dp),
                    ) {
                        Box { MemberAvatar(m, 44.dp); if (sel) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp).align(Alignment.BottomEnd)) }
                        Text(m.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Sichtbarkeit für Kinder – nur Eltern (Worklist 3.8)
            if (vm.isParent && children.isNotEmpty()) {
                SectionTitle("Was sehen die Kinder?")
                VisibilitySelector(visibility, editable) { visibility = it }
                Text(
                    when (visibility) {
                        ChildVisibility.FULL -> "Kinder sehen den Termin mit allen Details."
                        ChildVisibility.BUSY_ONLY -> "Kinder sehen nur „Termin von ${vm.member(existing?.ownerId ?: vm.myId)?.name ?: "…"}“ mit Uhrzeit."
                        ChildVisibility.HIDDEN -> "Kinder sehen diesen Termin gar nicht."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Abweichend für einzelne Kinder:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                children.forEach { child ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        MemberAvatar(child, 32.dp)
                        Text(child.name, Modifier.padding(start = 8.dp).weight(1f))
                        var open by remember { mutableStateOf(false) }
                        Box {
                            AssistChip(onClick = { open = true }, enabled = editable, label = { Text(overrides[child.id]?.label() ?: "wie oben") })
                            DropdownMenu(open, { open = false }) {
                                DropdownMenuItem(text = { Text("wie oben") }, onClick = { overrides = overrides - child.id; open = false })
                                ChildVisibility.entries.forEach { v ->
                                    DropdownMenuItem(text = { Text(v.label()) }, onClick = { overrides = overrides + (child.id to v); open = false })
                                }
                            }
                        }
                    }
                }
            }
            existing?.let { ex ->
                vm.member(ex.ownerId)?.let { Text("Erstellt von ${it.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }

    // Auswahl-Dialoge
    when (pick) {
        "startDate", "endDate" -> {
            val isStart = pick == "startDate"
            val base = if (isStart) start else end
            val state = rememberDatePickerState(initialSelectedDateMillis = base.toLocalDateTime().toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { pick = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { ms ->
                            val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            val t = base.toLocalDateTime().toLocalTime()
                            val newMs = LocalDateTime.of(d, t).toMillis()
                            if (isStart) { val dur = end - start; start = newMs; end = newMs + dur } else end = newMs
                        }
                        pick = null
                    }) { Text("OK") }
                },
            ) { DatePicker(state) }
        }
        "until" -> {
            val state = rememberDatePickerState(initialSelectedDateMillis = ((until ?: start).toLocalDateTime().toLocalDate()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { pick = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { ms -> until = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().atTime(23, 59).toMillis() }
                        pick = null
                    }) { Text("OK") }
                },
            ) { DatePicker(state) }
        }
        "startTime", "endTime" -> {
            val isStart = pick == "startTime"
            val base = (if (isStart) start else end).toLocalDateTime()
            val state = rememberTimePickerState(base.hour, base.minute, is24Hour = true)
            AlertDialog(
                onDismissRequest = { pick = null },
                confirmButton = {
                    TextButton(onClick = {
                        val newMs = base.withHour(state.hour).withMinute(state.minute).toMillis()
                        if (isStart) { val dur = end - start; start = newMs; end = newMs + dur } else end = newMs
                        pick = null
                    }) { Text("OK") }
                },
                text = { TimePicker(state) },
            )
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Termin löschen?") },
        confirmButton = { TextButton(onClick = { id?.let { vm.delete(it) }; confirmDelete = false; nav.popBackStack() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}

fun ChildVisibility.label() = when (this) {
    ChildVisibility.FULL -> "Vollständig"
    ChildVisibility.BUSY_ONLY -> "Nur „Termin von …“"
    ChildVisibility.HIDDEN -> "Unsichtbar"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisibilitySelector(value: ChildVisibility, enabled: Boolean, onChange: (ChildVisibility) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        ChildVisibility.entries.forEachIndexed { i, v ->
            SegmentedButton(
                selected = value == v,
                onClick = { onChange(v) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, ChildVisibility.entries.size),
                label = { Text(when (v) { ChildVisibility.FULL -> "Alles"; ChildVisibility.BUSY_ONLY -> "Nur „Termin“"; ChildVisibility.HIDDEN -> "Nichts" }, textAlign = TextAlign.Center) },
            )
        }
    }
}

@Composable
private fun DateTimeRow(label: String, millis: Long, allDay: Boolean, enabled: Boolean, onDate: () -> Unit, onTime: () -> Unit) {
    val dt = millis.toLocalDateTime()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(64.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onDate, enabled = enabled, modifier = Modifier.weight(1f)) {
            Text(dt.format(DateTimeFormatter.ofPattern("EE, d. MMM yyyy", DE)))
        }
        if (!allDay) {
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onTime, enabled = enabled) { Text(dt.format(timeFmt)) }
        }
    }
}

// ====================== Kalender-Import (Abschnitt 3.8) ======================

@Composable
fun CalendarImportScreen(vm: FamilyViewModel, nav: NavHostController) {
    val importer = vm.calendarImporter
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(importer.hasPermission()) }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted = it }
    val calendars = remember(granted) { importer.calendars() }
    var selection by remember { mutableStateOf(importer.selection()) }
    var ongoing by remember { mutableStateOf(importer.ongoing) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    SubScaffold("Kalender importieren", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Übernimm Termine aus dem Samsung Kalender oder anderen Kalendern auf diesem Handy (Google, Outlook …). Doppelte Termine entstehen nicht.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!granted) item {
                Button(onClick = { permission.launch(android.Manifest.permission.READ_CALENDAR) }) { Text("Zugriff auf Kalender erlauben") }
            } else {
                if (calendars.isEmpty()) item { EmptyHint("Keine Kalender auf diesem Handy gefunden") }
                items(calendars, key = { it.id }) { cal ->
                    val vis = selection[cal.id]
                    FpCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).clip(RoundedCornerShape(50)).background(Color(cal.color)))
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(cal.name, fontWeight = FontWeight.SemiBold)
                                Text(cal.account, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(vis != null, { on -> selection = if (on) selection + (cal.id to ChildVisibility.FULL) else selection - cal.id })
                        }
                        if (vis != null && vm.isParent) {
                            Text("Was sehen die Kinder von diesen Terminen?", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                            VisibilitySelector(vis, true) { selection = selection + (cal.id to it) }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Laufend abgleichen")
                            Text("Neue und geänderte Termine werden automatisch übernommen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(ongoing, { ongoing = it })
                    }
                    Button(
                        enabled = !busy && selection.isNotEmpty(),
                        onClick = {
                            importer.saveSelection(selection)
                            importer.ongoing = ongoing
                            busy = true
                            scope.launch {
                                val n = runCatching { importer.importSelected() }
                                busy = false
                                message = n.fold({ "$it Termine übernommen ✓" }, { "Import fehlgeschlagen: ${it.message}" })
                                vm.refresh()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text(if (busy) "Importiere …" else "Jetzt importieren") }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
                    Text("Importierte Termine bekommen alle Elternteile zugeordnet; Eltern sehen und bearbeiten sie gemeinsam.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    var confirmClear by remember { mutableStateOf(false) }
                    OutlinedButton(
                        enabled = !busy, onClick = { confirmClear = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Importierten Kalender löschen") }
                    if (confirmClear) AlertDialog(
                        onDismissRequest = { confirmClear = false },
                        title = { Text("Importierten Kalender löschen?") },
                        text = {
                            Text(
                                (if (vm.isParent) "Alle importierten Termine der Familie" else "Alle von dir importierten Termine") +
                                    " werden gelöscht, auch auf den anderen Handys. Selbst angelegte Termine bleiben. Danach kannst du neu importieren.",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmClear = false; busy = true
                                scope.launch {
                                    val n = runCatching { importer.clearImported(vm.isParent) }
                                    busy = false
                                    message = n.fold({ "$it importierte Termine gelöscht ✓" }, { "Löschen fehlgeschlagen: ${it.message}" })
                                    vm.refresh()
                                }
                            }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                        },
                        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Abbrechen") } },
                    )
                    if (importer.lastImport > 0) Text(
                        "Zuletzt: " + importer.lastImport.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM, HH:mm", DE)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
