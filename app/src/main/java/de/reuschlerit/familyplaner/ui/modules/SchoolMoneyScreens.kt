package de.reuschlerit.familyplaner.ui.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Auswahl eines Kindes (Eltern sehen alle Kinder, Kinder nur sich selbst). */
@Composable
fun ChildPicker(vm: ModulesViewModel, selected: String?, onSelect: (String) -> Unit, includeParents: Boolean = false) {
    val members by vm.members.collectAsStateWithLifecycle()
    val list = members.filter { (includeParents || it.role == Role.CHILD) && (vm.isParent || it.id == vm.myId) }
    if (list.size <= 1) return
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(list, key = { it.id }) { m ->
            FilterChip(selected = m.id == selected, onClick = { onSelect(m.id) }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) })
        }
    }
}

private val subjectColors = listOf(0xFFE3F2FD, 0xFFFCE4EC, 0xFFE8F5E9, 0xFFFFF3E0, 0xFFEDE7F6, 0xFFE0F7FA, 0xFFFFFDE7, 0xFFF3E5F5, 0xFFE8EAF6, 0xFFFBE9E7)
fun subjectColor(subject: String) = Color(subjectColors[Math.floorMod(subject.lowercase().hashCode(), subjectColors.size)])

private val commonSubjects = listOf("Deutsch", "Mathe", "Englisch", "Sachkunde", "Sport", "Musik", "Kunst", "Religion", "Ethik", "Biologie", "Geschichte", "Erdkunde", "Physik", "Chemie", "Informatik", "Französisch", "Latein")

// ====================== Stundenplan ======================

@Composable
fun TimetableScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val timetables by vm.timetables.collectAsStateWithLifecycle()
    val changes by vm.timetableChanges.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var memberId by rememberSaveable { mutableStateOf<String?>(null) }
    val defaultMember = if (vm.isParent) members.firstOrNull { it.role == Role.CHILD }?.id else vm.myId
    val target = memberId ?: defaultMember
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().let { if (it.dayOfWeek.value > 5) it.plusDays((8 - it.dayOfWeek.value).toLong()) else it }.toString()) }
    val date = LocalDate.parse(dateText)
    var week by rememberSaveable { mutableStateOf(false) }
    var changing by remember { mutableStateOf<LessonView?>(null) }
    val t = timetables.firstOrNull { it.data.memberId == target }?.data
    val canEdit = target != null && (vm.isParent || (vm.canWrite(Module.TIMETABLE) && target == vm.myId))

    SubScaffold("Stundenplan", nav, actions = {
        IconButton(onClick = { week = !week }) { Icon(if (week) Icons.Default.ViewDay else Icons.Default.CalendarViewWeek, if (week) "Tagesansicht" else "Wochenansicht") }
        if (canEdit) IconButton(onClick = { nav.navigate("timetable-edit/$target") }) { Icon(Icons.Default.Edit, "Bearbeiten") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ChildPicker(vm, target, { memberId = it })
            if (target == null) { EmptyHint("Noch keine Kinder in der Familie."); return@Column }
            if (t == null) {
                EmptyHint(if (canEdit) "Noch kein Stundenplan – oben rechts auf ✏️ tippen." else "Noch kein Stundenplan eingetragen.")
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
                IconButton(onClick = { dateText = (if (week) date.minusWeeks(1) else prevSchoolDay(date)).toString() }) { Icon(Icons.Default.ChevronLeft, "Zurück") }
                Text(
                    (if (week) "Woche ab " + Meals.mondayOf(date).format(DateTimeFormatter.ofPattern("d. MMM", DE)) else date.format(DateTimeFormatter.ofPattern("EEEE, d. MMM", DE))) +
                        (Timetables.weekType(t, date)?.let { " · $it-Woche" } ?: ""),
                    Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { dateText = (if (week) date.plusWeeks(1) else nextSchoolDay(date)).toString() }) { Icon(Icons.Default.ChevronRight, "Weiter") }
            }
            if (week) WeekGrid(t, changes.map { it.data }, Meals.mondayOf(date))
            else {
                val lessons = Timetables.lessonsOn(t, changes.map { it.data }, date)
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (lessons.isEmpty()) item { EmptyHint("Kein Unterricht 🎉") }
                    items(lessons, key = { "${it.period}-${it.lesson.subject}" }) { l -> LessonRow(l, onClick = if (canEdit) ({ changing = l }) else null) }
                    if (canEdit && lessons.isNotEmpty()) item {
                        Text("Tipp: Stunde antippen, um Ausfall oder Vertretung einzutragen.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    changing?.let { l ->
        ChangeDialog(l, onDismiss = { changing = null }, onSave = { c ->
            val existing = changes.firstOrNull { it.data.memberId == target && it.data.date == date.toString() && it.data.period == l.period }
            if (c == null) existing?.let { vm.delete(it.id) }
            else vm.save(RecordTypes.TIMETABLE_CHANGE, TimetableChangeData.serializer(), c.copy(memberId = target!!, date = date.toString(), period = l.period), existing?.id)
            changing = null
        })
    }
}

private fun nextSchoolDay(d: LocalDate): LocalDate { var n = d.plusDays(1); while (n.dayOfWeek.value > 5) n = n.plusDays(1); return n }
private fun prevSchoolDay(d: LocalDate): LocalDate { var n = d.minusDays(1); while (n.dayOfWeek.value > 5) n = n.minusDays(1); return n }

@Composable
fun LessonRow(l: LessonView, big: Boolean = false, onClick: (() -> Unit)? = null) {
    val cancelled = l.change?.cancelled == true
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (cancelled) MaterialTheme.colorScheme.errorContainer else subjectColor(l.lesson.subject))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(if (big) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(56.dp)) {
            Text("${l.period + 1}.", fontWeight = FontWeight.Bold, color = Color(0xFF37474F))
            l.time?.let { Text(Timetables.format(it.start), style = MaterialTheme.typography.labelSmall, color = Color(0xFF546E7A)) }
        }
        Column(Modifier.weight(1f)) {
            Text(l.change?.substitute?.takeIf { !cancelled } ?: l.lesson.subject, fontWeight = FontWeight.SemiBold, fontSize = if (big) 22.sp else 16.sp,
                textDecoration = if (cancelled) TextDecoration.LineThrough else null, color = Color(0xFF263238))
            val meta = listOfNotNull(
                if (cancelled) "fällt aus" else l.change?.substitute?.let { "Vertretung statt ${l.lesson.subject}" },
                (l.change?.room ?: l.lesson.room)?.let { "Raum $it" }, l.lesson.teacher, l.change?.note,
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = if (cancelled) MaterialTheme.colorScheme.error else Color(0xFF455A64))
        }
    }
}

@Composable
private fun WeekGrid(t: TimetableData, changes: List<TimetableChangeData>, monday: LocalDate) {
    val days = (0..4).map { monday.plusDays(it.toLong()) }
    val byDay = days.map { d -> Timetables.lessonsOn(t, changes, d).associateBy { it.period } }
    val maxPeriod = (byDay.flatMap { it.keys }.maxOrNull() ?: -1)
    Column(Modifier.padding(8.dp).verticalScroll(rememberScrollState())) {
        Row {
            Spacer(Modifier.width(28.dp))
            days.forEach { Text(it.format(DateTimeFormatter.ofPattern("EE", DE)), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold) }
        }
        for (p in 0..maxPeriod) {
            Row(Modifier.padding(vertical = 2.dp).height(IntrinsicSize.Min)) {
                Text("${p + 1}", Modifier.width(28.dp).align(Alignment.CenterVertically), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                byDay.forEach { m ->
                    val l = m[p]
                    Box(
                        Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(6.dp))
                            .background(when { l == null -> Color.Transparent; l.change?.cancelled == true -> MaterialTheme.colorScheme.errorContainer; else -> subjectColor(l.lesson.subject) })
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (l != null) Text(
                            l.change?.substitute?.takeIf { l.change?.cancelled != true } ?: l.lesson.subject, style = MaterialTheme.typography.labelSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = Color(0xFF263238),
                            textDecoration = if (l.change?.cancelled == true) TextDecoration.LineThrough else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeDialog(l: LessonView, onDismiss: () -> Unit, onSave: (TimetableChangeData?) -> Unit) {
    var cancelled by remember { mutableStateOf(l.change?.cancelled ?: true) }
    var substitute by remember { mutableStateOf(l.change?.substitute ?: "") }
    var room by remember { mutableStateOf(l.change?.room ?: "") }
    var note by remember { mutableStateOf(l.change?.note ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${l.period + 1}. Stunde · ${l.lesson.subject}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = cancelled, onClick = { cancelled = true }, label = { Text("Fällt aus") })
                    FilterChip(selected = !cancelled, onClick = { cancelled = false }, label = { Text("Vertretung") })
                }
                if (!cancelled) {
                    OutlinedTextField(substitute, { substitute = it }, label = { Text("Fach / Lehrkraft") }, singleLine = true)
                    OutlinedTextField(room, { room = it }, label = { Text("Raum") }, singleLine = true)
                }
                OutlinedTextField(note, { note = it }, label = { Text("Hinweis (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(TimetableChangeData("", "", l.period, cancelled, substitute.trim().ifBlank { null }.takeIf { !cancelled }, room.trim().ifBlank { null }.takeIf { !cancelled }, note.trim().ifBlank { null }))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (l.change != null) TextButton(onClick = { onSave(null) }) { Text("Normal stattfinden") }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
fun TimetableEditScreen(nav: NavHostController, memberId: String, vm: ModulesViewModel = hiltViewModel()) {
    val timetables by vm.timetables.collectAsStateWithLifecycle()
    val stored = timetables.firstOrNull { it.data.memberId == memberId }?.data
    var t by remember(stored != null) { mutableStateOf(stored ?: TimetableData(memberId)) }
    var editWeek by remember { mutableStateOf<String?>(if (t.abWeeks) "A" else null) }
    var cell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var periodEdit by remember { mutableStateOf<Int?>(null) }
    val days = listOf("Mo", "Di", "Mi", "Do", "Fr")

    SubScaffold("Stundenplan: ${vm.member(memberId)?.name ?: ""}", nav, actions = {
        TextButton(onClick = { vm.save(RecordTypes.TIMETABLE, TimetableData.serializer(), t, TimetableData.idFor(memberId)) { nav.popBackStack() } }) { Text("Speichern") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A/B-Wochen", Modifier.weight(1f))
                Switch(t.abWeeks, { on -> t = t.copy(abWeeks = on, weekAStart = t.weekAStart ?: Meals.mondayOf(LocalDate.now()).toString()); editWeek = if (on) "A" else null })
            }
            if (t.abWeeks) {
                Text("Diese Woche ist eine ${Timetables.weekType(t, LocalDate.now())}-Woche.", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val thisMonday = Meals.mondayOf(LocalDate.now())
                        t = t.copy(weekAStart = (if (Timetables.weekType(t, LocalDate.now()) == "A") thisMonday.plusWeeks(1) else thisMonday).toString())
                    }) { Text("A/B tauschen") }
                    FilterChip(selected = editWeek == "A", onClick = { editWeek = "A" }, label = { Text("A-Woche bearbeiten") })
                    FilterChip(selected = editWeek == "B", onClick = { editWeek = "B" }, label = { Text("B-Woche") })
                }
            }
            Text("Antippen zum Eintragen. Stunde links antippen, um die Uhrzeit zu ändern.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                Spacer(Modifier.width(64.dp))
                days.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold) }
            }
            t.periods.forEachIndexed { p, time ->
                Row(Modifier.height(52.dp)) {
                    Column(Modifier.width(64.dp).fillMaxHeight().clickable { periodEdit = p }, verticalArrangement = Arrangement.Center) {
                        Text("${p + 1}.", fontWeight = FontWeight.Bold)
                        Text(Timetables.format(time.start), style = MaterialTheme.typography.labelSmall)
                    }
                    (1..5).forEach { d ->
                        val l = t.lessons.firstOrNull { it.day == d && it.period == p && (it.week == null || it.week == editWeek) }
                        Box(
                            Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(6.dp))
                                .background(l?.let { subjectColor(it.subject) } ?: MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { cell = d to p },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(l?.subject ?: "", style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = Color(0xFF263238))
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val last = t.periods.lastOrNull() ?: PeriodTime(7 * 60 + 15, 8 * 60)
                    t = t.copy(periods = t.periods + PeriodTime(last.end + 5, last.end + 50))
                }) { Text("+ Stunde") }
                if (t.periods.size > 1) OutlinedButton(onClick = {
                    val p = t.periods.size - 1
                    t = t.copy(periods = t.periods.dropLast(1), lessons = t.lessons.filter { it.period != p })
                }) { Text("− letzte Stunde") }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    cell?.let { (d, p) ->
        val existing = t.lessons.firstOrNull { it.day == d && it.period == p && (it.week == null || it.week == editWeek) }
        LessonDialog(existing, onDismiss = { cell = null }) { lesson ->
            val others = t.lessons.filterNot { it.day == d && it.period == p && (it.week == null || it.week == editWeek) }
            // Gleiches Fach in A- und B-Woche → als „jede Woche“ speichern
            val partner = if (editWeek != null) others.firstOrNull { it.day == d && it.period == p } else null
            t = t.copy(lessons = when {
                lesson == null -> others + listOfNotNull(existing?.takeIf { it.week == null && editWeek != null }?.copy(week = if (editWeek == "A") "B" else "A"))
                partner != null && partner.subject == lesson.subject && partner.room == lesson.room -> others - partner + lesson.copy(day = d, period = p, week = null)
                else -> others + listOfNotNull(existing?.takeIf { it.week == null && editWeek != null }?.copy(week = if (editWeek == "A") "B" else "A")) + lesson.copy(day = d, period = p, week = editWeek)
            })
            cell = null
        }
    }
    periodEdit?.let { p ->
        PeriodDialog(t.periods[p], onDismiss = { periodEdit = null }) { pt -> t = t.copy(periods = t.periods.toMutableList().also { it[p] = pt }); periodEdit = null }
    }
}

@Composable
private fun LessonDialog(existing: Lesson?, onDismiss: () -> Unit, onSave: (Lesson?) -> Unit) {
    var subject by remember { mutableStateOf(existing?.subject ?: "") }
    var room by remember { mutableStateOf(existing?.room ?: "") }
    var teacher by remember { mutableStateOf(existing?.teacher ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stunde eintragen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(subject, { subject = it.take(40) }, label = { Text("Fach") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    commonSubjects.forEach { s -> SuggestionChip(onClick = { subject = s }, label = { Text(s) }) }
                }
                OutlinedTextField(room, { room = it.take(20) }, label = { Text("Raum (optional)") }, singleLine = true)
                OutlinedTextField(teacher, { teacher = it.take(40) }, label = { Text("Lehrkraft (optional)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = subject.isNotBlank(), onClick = { onSave(Lesson(0, 0, subject.trim(), room.trim().ifBlank { null }, teacher.trim().ifBlank { null })) }) { Text("OK") } },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onSave(null) }) { Text("Leeren", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
private fun PeriodDialog(p: PeriodTime, onDismiss: () -> Unit, onSave: (PeriodTime) -> Unit) {
    fun parse(s: String): Int? = Regex("^(\\d{1,2})[:.](\\d{2})$").find(s.trim())?.let { m -> m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt() }?.takeIf { it in 0..1439 }
    var start by remember { mutableStateOf(Timetables.format(p.start)) }
    var end by remember { mutableStateOf(Timetables.format(p.end)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Uhrzeit der Stunde") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(start, { start = it }, label = { Text("Beginn") }, singleLine = true, modifier = Modifier.weight(1f), isError = parse(start) == null)
                OutlinedTextField(end, { end = it }, label = { Text("Ende") }, singleLine = true, modifier = Modifier.weight(1f), isError = parse(end) == null)
            }
        },
        confirmButton = {
            val s = parse(start); val e = parse(end)
            TextButton(enabled = s != null && e != null && e > s, onClick = { onSave(PeriodTime(s!!, e!!)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ====================== Taschengeld ======================

@Composable
fun AllowanceScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val members by vm.members.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val wishes by vm.wishes.collectAsStateWithLifecycle()
    var memberId by rememberSaveable { mutableStateOf<String?>(null) }
    val target = memberId ?: if (vm.isParent) members.firstOrNull { it.role == Role.CHILD }?.id else vm.myId
    var booking by remember { mutableStateOf<Boolean?>(null) } // true = Gutschrift, false = Abzug
    var settings by remember { mutableStateOf(false) }
    var newGoal by remember { mutableStateOf(false) }

    SubScaffold("Taschengeld", nav, actions = {
        if (vm.isParent && target != null) IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Einstellungen") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ChildPicker(vm, target, { memberId = it })
            if (target == null) { EmptyHint("Noch keine Kinder in der Familie."); return@Column }
            val acc = accounts.firstOrNull { it.data.memberId == target }?.data
            val list = txs.filter { it.data.memberId == target }.sortedByDescending { it.data.at }
            val balance = list.sumOf { it.data.amountCents }
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            MemberAvatar(vm.member(target), 56.dp)
                            Text("Kontostand", style = MaterialTheme.typography.labelLarge)
                            Text(Money.format(balance), fontSize = 40.sp, fontWeight = FontWeight.Bold)
                            acc?.takeIf { it.active && it.amountCents > 0 }?.let { a ->
                                val day = if (a.interval == AllowanceInterval.WEEKLY) java.time.DayOfWeek.of(a.payDay.coerceIn(1, 7)).getDisplayName(java.time.format.TextStyle.FULL, DE)
                                else "am ${a.payDay}."
                                Text("${Money.format(a.amountCents)} ${if (a.interval == AllowanceInterval.WEEKLY) "jede Woche ($day)" else "jeden Monat ($day)"}", style = MaterialTheme.typography.bodySmall)
                            }
                            acc?.takeIf { it.centsPerPoint > 0 }?.let { Text("⭐ Bonus: ${Money.format(it.centsPerPoint)} pro Aufgaben-Punkt", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
                if (vm.isParent) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { booking = true }, modifier = Modifier.weight(1f)) { Text("+ Gutschrift") }
                        OutlinedButton(onClick = { booking = false }, modifier = Modifier.weight(1f)) { Text("− Auszahlung / Abzug") }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Sparziele", Modifier.weight(1f))
                        if (vm.isParent || target == vm.myId) TextButton(onClick = { newGoal = true }) { Text("+ Ziel") }
                    }
                }
                val myGoals = goals.filter { it.data.memberId == target }
                if (myGoals.isEmpty()) item { Text("Noch kein Sparziel.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(myGoals, key = { it.id }) { g ->
                    val progress = (balance.toFloat() / g.data.targetCents.coerceAtLeast(1)).coerceIn(0f, 1f)
                    FpCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🎯 " + g.data.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(Money.format(g.data.targetCents))
                            if (vm.isParent || target == vm.myId) IconButton(onClick = { vm.delete(g.id) }) { Icon(Icons.Default.Close, "Ziel löschen") }
                        }
                        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)))
                        Text(
                            if (progress >= 1f) "Geschafft! 🎉" else "Noch ${Money.format(g.data.targetCents - balance)} sparen",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                item { SectionTitle("Buchungen") }
                if (list.isEmpty()) item { Text("Noch keine Buchungen.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(list, key = { it.id }) { tx ->
                    ListItem(
                        leadingContent = {
                            Text(when (tx.data.kind) { AllowanceTxKind.AUTO -> "📅"; AllowanceTxKind.TASK_BONUS -> "⭐"; AllowanceTxKind.PAYOUT -> "💶"; AllowanceTxKind.MANUAL -> if (tx.data.amountCents >= 0) "➕" else "➖" }, fontSize = 22.sp)
                        },
                        headlineContent = { Text(tx.data.text) },
                        supportingContent = { Text(tx.data.at.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM yyyy", DE))) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Money.format(tx.data.amountCents), fontWeight = FontWeight.SemiBold, color = if (tx.data.amountCents >= 0) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error)
                                if (vm.isParent && tx.data.kind != AllowanceTxKind.TASK_BONUS) IconButton(onClick = { vm.delete(tx.id) }) { Icon(Icons.Default.Delete, "Buchung löschen", Modifier.size(18.dp)) }
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
    booking?.let { plus ->
        BookingDialog(plus, onDismiss = { booking = null }) { cents, text, payout ->
            vm.book(target!!, if (plus) cents else -cents, text, if (payout) AllowanceTxKind.PAYOUT else AllowanceTxKind.MANUAL)
            booking = null
        }
    }
    if (settings && target != null) AccountDialog(accounts.firstOrNull { it.data.memberId == target }?.data ?: AllowanceAccountData(target), onDismiss = { settings = false }) {
        vm.saveAccount(it); settings = false
    }
    if (newGoal && target != null) GoalDialog(wishes.filter { it.data.forMemberId == target }, onDismiss = { newGoal = false }) { title, cents, wishId ->
        vm.save(RecordTypes.SAVINGS_GOAL, SavingsGoalData.serializer(), SavingsGoalData(target, title, cents, wishId)); newGoal = false
    }
}

@Composable
private fun BookingDialog(plus: Boolean, onDismiss: () -> Unit, onSave: (Long, String, Boolean) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var payout by remember { mutableStateOf(!plus) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (plus) "Gutschrift" else "Auszahlung / Abzug") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it.take(10) }, label = { Text("Betrag in €") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(text, { text = it.take(120) }, label = { Text(if (plus) "Wofür? (z. B. Geburtstag von Oma)" else "Wofür? (z. B. Kino)") }, singleLine = true)
                if (!plus) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = payout, onClick = { payout = true }, label = { Text("Bar ausgezahlt") })
                    FilterChip(selected = !payout, onClick = { payout = false }, label = { Text("Abzug") })
                }
            }
        },
        confirmButton = {
            val cents = Money.parse(amount)?.let { Math.abs(it) }
            TextButton(enabled = cents != null && cents > 0, onClick = { onSave(cents!!, text.ifBlank { if (plus) "Gutschrift" else if (payout) "Auszahlung" else "Abzug" }, payout && !plus) }) { Text("Buchen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun AccountDialog(initial: AllowanceAccountData, onDismiss: () -> Unit, onSave: (AllowanceAccountData) -> Unit) {
    var active by remember { mutableStateOf(initial.active) }
    var amount by remember { mutableStateOf(if (initial.amountCents > 0) Money.format(initial.amountCents).removeSuffix(" €") else "") }
    var interval by remember { mutableStateOf(initial.interval) }
    var payDay by remember { mutableIntStateOf(initial.payDay) }
    var bonus by remember { mutableStateOf(if (initial.centsPerPoint > 0) Money.format(initial.centsPerPoint).removeSuffix(" €") else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Taschengeld einstellen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Automatisch gutschreiben", Modifier.weight(1f))
                    Switch(active, { active = it })
                }
                OutlinedTextField(amount, { amount = it.take(8) }, label = { Text("Betrag in €") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = interval == AllowanceInterval.WEEKLY, onClick = { interval = AllowanceInterval.WEEKLY; payDay = 6 }, label = { Text("wöchentlich") })
                    FilterChip(selected = interval == AllowanceInterval.MONTHLY, onClick = { interval = AllowanceInterval.MONTHLY; payDay = 1 }, label = { Text("monatlich") })
                }
                if (interval == AllowanceInterval.WEEKLY) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEachIndexed { i, d ->
                        FilterChip(selected = payDay == i + 1, onClick = { payDay = i + 1 }, label = { Text(d, fontSize = 11.sp) })
                    }
                } else OutlinedTextField(payDay.toString(), { payDay = it.filter(Char::isDigit).toIntOrNull()?.coerceIn(1, 28) ?: 1 }, label = { Text("Tag im Monat (1–28)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(bonus, { bonus = it.take(6) }, label = { Text("Bonus pro Aufgaben-Punkt in € (0 = aus)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(initial.copy(active = active, amountCents = Money.parse(amount)?.coerceAtLeast(0) ?: 0, interval = interval, payDay = payDay, centsPerPoint = Money.parse(bonus)?.coerceAtLeast(0) ?: 0))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun GoalDialog(wishes: List<Item<WishData>>, onDismiss: () -> Unit, onSave: (String, Long, String?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var wishId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neues Sparziel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wishes.isNotEmpty()) {
                    Text("Vom Wunschzettel:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        wishes.forEach { w ->
                            FilterChip(selected = wishId == w.id, onClick = {
                                wishId = w.id; title = w.data.title
                                w.data.priceCents?.let { amount = Money.format(it).removeSuffix(" €") }
                            }, label = { Text(w.data.title, maxLines = 1) })
                        }
                    }
                }
                OutlinedTextField(title, { title = it.take(60) }, label = { Text("Wofür sparst du?") }, singleLine = true)
                OutlinedTextField(amount, { amount = it.take(10) }, label = { Text("Betrag in €") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            val cents = Money.parse(amount)
            TextButton(enabled = title.isNotBlank() && cents != null && cents > 0, onClick = { onSave(title.trim(), cents!!, wishId) }) { Text("Anlegen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
