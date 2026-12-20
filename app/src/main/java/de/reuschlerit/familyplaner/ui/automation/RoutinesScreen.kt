package de.reuschlerit.familyplaner.ui.automation

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.automation.RoutineScheduler
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.FpCard
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.screens.SubScaffold

private val TEMPLATES = listOf(
    Triple("🩱", "Schwimmsachen einpacken", "07:00"),
    Triple("🥪", "Frühstück machen", "06:45"),
    Triple("📓", "Hausaufgabenheft vorschreiben", "19:30"),
    Triple("🎒", "Schulranzen packen", "19:00"),
    Triple("🗑️", "Mülltonne rausstellen", "19:00"),
    Triple("💊", "Medikamente nehmen", "08:00"),
    Triple("🦷", "Zähne putzen", "19:45"),
    Triple("🌱", "Pflanzen gießen", "18:00"),
)
private val EMOJIS = listOf("⏰", "🩱", "🥪", "📓", "🎒", "🗑️", "💊", "🦷", "🌱", "🐶", "🧺", "🍽️", "⚽", "🎵", "📚", "🚗")
private val DAY_NAMES = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

/** Routinen: wiederkehrende Erinnerungen („jeden Morgen Schwimmsachen“, „abends Hausaufgabenheft“). */
@Composable
fun RoutinesScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val routines by vm.routines.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var edit by remember { mutableStateOf<Item<RoutineData>?>(null) }
    var create by remember { mutableStateOf<RoutineData?>(null) }
    var exact by remember { mutableStateOf(RoutineScheduler.canExact(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { exact = RoutineScheduler.canExact(context) }
    // Nach jeder Änderung auf diesem Gerät neu planen
    LaunchedEffect(routines) { vm.rescheduleRoutines() }
    val canWrite = vm.canWrite(Module.ROUTINES)
    val myId = me?.member?.id

    SubScaffold("Routinen", nav, fab = {
        if (canWrite) ExtendedFloatingActionButton(onClick = { create = RoutineData("", time = "07:00", memberIds = listOfNotNull(myId)) },
            icon = { Icon(Icons.Default.Add, null) }, text = { Text("Routine") })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Wiederkehrende Erinnerungen zu einer festen Uhrzeit. Jede Person wird auf dem eigenen Handy erinnert – auch Kinder, wenn du sie auswählst.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!exact && Build.VERSION.SDK_INT >= 31) item {
                FpCard {
                    Text("Pünktlich auf die Minute erinnern", fontWeight = FontWeight.SemiBold)
                    Text("Ohne die Erlaubnis „Alarme & Erinnerungen“ kann Android Erinnerungen um einige Minuten verschieben.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                    }) { Text("Erlauben") }
                }
            }
            if (routines.isEmpty()) {
                item { Text("Vorschläge", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp)) }
                items(TEMPLATES) { (emoji, title, time) ->
                    FpCard(onClick = if (canWrite) ({ create = RoutineData(title, emoji, time, memberIds = listOfNotNull(myId)) }) else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(emoji, fontSize = 26.sp)
                            Text(title, Modifier.weight(1f).padding(start = 12.dp))
                            Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            items(routines.sortedBy { it.data.time }, key = { it.id }) { item ->
                val r = item.data
                FpCard(onClick = if (canWrite) ({ edit = item }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.emoji, fontSize = 28.sp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(r.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${r.time} Uhr · ${Routines.daysLabel(r.days)}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                r.memberIds.mapNotNull { id -> members.firstOrNull { it.id == id } }.forEach { MemberAvatar(it, 24.dp) }
                            }
                        }
                        Switch(r.active, enabled = canWrite, onCheckedChange = { v ->
                            vm.save(RecordTypes.ROUTINE, RoutineData.serializer(), r.copy(active = v), item.id)
                        })
                    }
                }
            }
        }
    }

    val dialogData = edit?.data ?: create
    if (dialogData != null) RoutineDialog(
        initial = dialogData, members = members, isNew = edit == null,
        onSave = { r ->
            vm.save(RecordTypes.ROUTINE, RoutineData.serializer(), r, edit?.id)
            edit = null; create = null
        },
        onDelete = edit?.let { e -> { vm.delete(e.id); edit = null } },
        onDismiss = { edit = null; create = null },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoutineDialog(
    initial: RoutineData, members: List<MemberDto>, isNew: Boolean,
    onSave: (RoutineData) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial.title) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var days by remember { mutableStateOf(initial.days.toSet()) }
    var who by remember { mutableStateOf(initial.memberIds.toSet()) }
    var note by remember { mutableStateOf(initial.note.orEmpty()) }
    val t = Routines.parseTime(initial.time)
    val time = rememberTimePickerState(t?.hour ?: 7, t?.minute ?: 0, is24Hour = true)
    var pickTime by remember { mutableStateOf(false) }
    val timeText = "%02d:%02d".format(time.hour, time.minute)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Neue Routine" else "Routine bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Woran erinnern?") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    EMOJIS.forEach { e ->
                        FilterChip(selected = e == emoji, onClick = { emoji = e }, label = { Text(e, fontSize = 18.sp) })
                    }
                }
                OutlinedButton(onClick = { pickTime = true }) { Icon(Icons.Default.Schedule, null); Spacer(Modifier.width(8.dp)); Text("$timeText Uhr") }
                Text("Wochentage", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DAY_NAMES.forEachIndexed { i, n ->
                        val d = i + 1
                        FilterChip(selected = d in days, onClick = { days = if (d in days) days - d else days + d }, label = { Text(n) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip(onClick = { days = (1..5).toSet() }, label = { Text("Mo–Fr") })
                    AssistChip(onClick = { days = (1..7).toSet() }, label = { Text("Täglich") })
                    AssistChip(onClick = { days = setOf(7, 1, 2, 3, 4) }, label = { Text("So–Do") })
                }
                Text("Wer wird erinnert?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    members.filter { it.status == MemberStatus.ACTIVE }.forEach { m ->
                        FilterChip(selected = m.id in who, onClick = { who = if (m.id in who) who - m.id else who + m.id },
                            label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) })
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Notiz (optional)") })
                if (onDelete != null) TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Routine löschen")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && days.isNotEmpty() && who.isNotEmpty(), onClick = {
                onSave(initial.copy(title = title.trim(), emoji = emoji, time = timeText, days = days.sorted(), memberIds = who.toList(),
                    note = note.trim().ifBlank { null }))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
    if (pickTime) AlertDialog(
        onDismissRequest = { pickTime = false },
        text = { TimePicker(time) },
        confirmButton = { TextButton(onClick = { pickTime = false }) { Text("OK") } },
    )
}
