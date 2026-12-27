package de.reuschlerit.familyplaner.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.phase3.DateButton
import de.reuschlerit.familyplaner.ui.phase3.TimeButton
import de.reuschlerit.familyplaner.ui.screens.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// 0.23.0: Eigenen Standort zeitweise vor Kindern verbergen – nach Ort des Kindes oder nach Rhythmus.

private val dayTime get() = DateTimeFormatter.ofPattern("EE HH:mm", DE)
private val dateTime get() = DateTimeFormatter.ofPattern("EE, d. MMM, HH:mm", DE)
private fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute
private fun timeOf(m: Int): LocalTime = LocalTime.of(m / 60, m % 60)
private fun weeksText(n: Int) = if (n == 1) "Jede Woche" else "Alle $n Wochen"

/** Offener Dialog: Index -1 = neue Regel. */
private sealed interface Edit {
    data class Zone(val index: Int) : Edit
    data class Rhythm(val index: Int) : Edit
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocationHideCard(settings: LocationSettingsDto, zones: List<Item<ZoneData>>, children: List<MemberDto>, onOpenZones: () -> Unit, onSave: (LocationHide) -> Unit) {
    val hide = settings.hide
    var edit by remember { mutableStateOf<Edit?>(null) }
    fun who(ids: List<String>) = if (ids.isEmpty()) "alle Kinder" else children.filter { it.id in ids }.joinToString(", ") { it.name }.ifEmpty { "kein Kind mehr" }

    FpCard {
        Text("Zeitweise vor Kindern verbergen", style = MaterialTheme.typography.titleMedium)
        Text("Trifft eine Regel zu, sehen die Kinder deinen Standort nicht. Eltern sehen ihn weiterhin. Die Kinder bekommen keinen Hinweis auf die Regeln.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!hide.isEmpty) {
            val names = children.filter { it.id in settings.hiddenFor }.joinToString(", ") { it.name }
            Text(if (names.isEmpty()) "👁 Gerade sichtbar für alle Kinder" else "🙈 Gerade verborgen für: $names",
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        }
        hide.zones.forEachIndexed { i, r ->
            val name = zones.firstOrNull { it.id == r.zoneId }?.data?.name
            RuleRow(
                "📍 " + if (name == null) "Zone gelöscht – Regel wirkt nicht" else if (r.whenInside) "Kind ist in „$name“" else "Kind ist nicht in „$name“",
                "Für: " + who(r.children), { edit = Edit.Zone(i) },
            ) { onSave(hide.copy(zones = hide.zones.filterIndexed { k, _ -> k != i })) }
        }
        hide.schedules.forEachIndexed { i, s ->
            val next = s.next(LocalDateTime.now(), 1).firstOrNull()
            val span = next?.let { it.first.format(dayTime) + " bis " + it.second.format(dayTime) }.orEmpty()
            val time = next?.let { (from, to) -> if (from.isAfter(LocalDateTime.now())) "Nächstes Mal ab " + from.format(dateTime) else "Läuft bis " + to.format(dateTime) }.orEmpty()
            RuleRow("🔁 ${weeksText(s.everyWeeks)}: $span", "$time · Für: " + who(s.children), { edit = Edit.Rhythm(i) }) {
                onSave(hide.copy(schedules = hide.schedules.filterIndexed { k, _ -> k != i }))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { edit = Edit.Zone(-1) }, enabled = hide.zones.size < 20) { Text("+ Nach Ort") }
            OutlinedButton(onClick = { edit = Edit.Rhythm(-1) }, enabled = hide.schedules.size < 10) { Text("+ Nach Rhythmus") }
        }
    }

    when (val e = edit) {
        is Edit.Zone -> ZoneRuleDialog(hide.zones.getOrNull(e.index), zones, children, { edit = null }, { edit = null; onOpenZones() }) { r ->
            edit = null
            onSave(hide.copy(zones = if (e.index < 0) hide.zones + r else hide.zones.mapIndexed { k, old -> if (k == e.index) r else old }))
        }
        is Edit.Rhythm -> RhythmDialog(hide.schedules.getOrNull(e.index), children, { edit = null }) { s ->
            edit = null
            onSave(hide.copy(schedules = if (e.index < 0) hide.schedules + s else hide.schedules.mapIndexed { k, old -> if (k == e.index) s else old }))
        }
        null -> {}
    }
}

@Composable
private fun RuleRow(title: String, sub: String, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Close, "Regel löschen") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChildChips(children: List<MemberDto>, selected: List<String>, onChange: (List<String>) -> Unit) {
    Text("Gilt für", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected.isEmpty(), { onChange(emptyList()) }, label = { Text("Alle Kinder") })
        children.forEach { c -> FilterChip(c.id in selected, { onChange(if (c.id in selected) selected - c.id else selected + c.id) }, label = { Text(c.name) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZoneRuleDialog(old: HideZoneRule?, zones: List<Item<ZoneData>>, children: List<MemberDto>, onDismiss: () -> Unit, onOpenZones: () -> Unit, onSave: (HideZoneRule) -> Unit) {
    var zone by remember { mutableStateOf(old?.zoneId?.takeIf { id -> zones.any { it.id == id } }) }
    var inside by remember { mutableStateOf(old?.whenInside ?: true) }
    var who by remember { mutableStateOf(old?.children.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nach Ort des Kindes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (zones.isEmpty()) Text("Lege zuerst eine Sicherheitszone an, zum Beispiel „Bei Oma“ oder „Zuhause“.")
                else {
                    Text("Sicherheitszone", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        zones.sortedBy { it.data.name.lowercase() }.forEach { z -> FilterChip(zone == z.id, { zone = z.id }, label = { Text(z.data.name) }) }
                    }
                    Text("Standort verbergen", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    listOf(true to "sobald das Kind die Zone betritt, bis es sie verlässt", false to "sobald das Kind die Zone verlässt, bis es zurück ist").forEach { (v, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { inside = v }) {
                            RadioButton(inside == v, { inside = v }); Text(label)
                        }
                    }
                    ChildChips(children, who) { who = it }
                    Text("Das Handy des Kindes muss seinen Standort teilen. Der Wechsel wirkt, sobald es sich meldet, das kann einige Minuten dauern.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            if (zones.isEmpty()) TextButton(onClick = onOpenZones) { Text("Zone anlegen") }
            else TextButton(enabled = zone != null, onClick = { zone?.let { onSave(HideZoneRule(it, inside, who)) } }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RhythmDialog(old: HideSchedule?, children: List<MemberDto>, onDismiss: () -> Unit, onSave: (HideSchedule) -> Unit) {
    val first = remember { old?.let { runCatching { LocalDate.parse(it.start) }.getOrNull() } ?: LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)) }
    var from by remember { mutableStateOf(first) }
    var fromTime by remember { mutableStateOf(timeOf(old?.fromMinute ?: (15 * 60))) }
    var to by remember { mutableStateOf(first.plusDays((old?.days ?: 3).toLong())) }
    var toTime by remember { mutableStateOf(timeOf(old?.toMinute ?: (8 * 60))) }
    var weeks by remember { mutableIntStateOf(old?.everyWeeks ?: 2) }
    var who by remember { mutableStateOf(old?.children.orEmpty()) }
    val rule = HideSchedule(from.toString(), minuteOf(fromTime), ChronoUnit.DAYS.between(from, to).toInt(), minuteOf(toTime), weeks, who)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nach Rhythmus") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Erstes Mal von", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DateButton(from) { d -> to = to.plusDays(ChronoUnit.DAYS.between(from, d)); from = d }   // Dauer bleibt gleich
                    TimeButton(fromTime) { fromTime = it }
                }
                Text("bis", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DateButton(to) { to = it }
                    TimeButton(toTime) { toTime = it }
                }
                Text("Wiederholen", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(1, 2, 3, 4) + weeks).distinct().forEach { n -> FilterChip(weeks == n, { weeks = n }, label = { Text(weeksText(n)) }) }
                }
                ChildChips(children, who) { who = it }
                if (rule.valid()) {
                    Text("Nächste Zeiträume", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    rule.next(LocalDateTime.now(), 3).forEach { (a, b) -> Text(a.format(dateTime) + " – " + b.format(dateTime), style = MaterialTheme.typography.bodySmall) }
                } else ErrorText("Das Ende muss nach dem Anfang liegen und vor dem nächsten Mal.")
            }
        },
        confirmButton = { TextButton(enabled = rule.valid(), onClick = { onSave(rule) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
