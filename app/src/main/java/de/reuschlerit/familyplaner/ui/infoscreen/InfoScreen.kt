package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.screens.expand
import de.reuschlerit.familyplaner.ui.screens.onDay
import de.reuschlerit.familyplaner.ui.screens.weatherEmoji
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DE = Locale.GERMANY
private val zone: ZoneId get() = ZoneId.systemDefault()
private fun Long.local(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), zone)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", DE)

/**
 * Infoscreen für ein Tablet an der Wand: große Übersicht für die ganze Familie, Bildschirm bleibt an.
 * Was erscheint, legen die Eltern im „Heute“-Editor dieses Mitglieds fest (Abschnitt Infoscreen);
 * angezeigt wird nur, was die Rechte dieses Mitglieds erlauben. Lange auf die Uhr drücken → normale App für 10 Minuten.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InfoScreen(vm: FamilyViewModel, layout: HomeLayoutData, onLeave: () -> Unit, mvm: ModulesViewModel = hiltViewModel()) {
    // Bildschirm an lassen, solange der Infoscreen sichtbar ist
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    // Regelmäßig abgleichen (alle 2 Minuten) und Wetter erneuern (alle 30 Minuten)
    LaunchedEffect(Unit) { var n = 0; while (true) { vm.refresh(); if (n % 15 == 0) vm.loadWeather(); n++; delay(120_000) } }

    val events by vm.events.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val shopping by vm.shopping.collectAsStateWithLifecycle()
    val pins by vm.pins.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val meals by mvm.meals.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val today = now.local().toLocalDate()
    val visibleMembers = members.filter { it.id != me?.member?.id }

    val cards = HomeLayouts.infoCards(layout).filter { key ->
        when (key) {
            "today", "week" -> vm.canSee(Module.CALENDAR)
            "tasks" -> vm.canSee(Module.TASKS)
            "meals" -> vm.canSee(Module.MEALS)
            "shopping" -> vm.canSee(Module.SHOPPING)
            "pins" -> vm.canSee(Module.PINBOARD)
            else -> true
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(340.dp),
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalItemSpacing = 16.dp,
        ) {
            cards.forEach { key ->
                when (key) {
                    "clock" -> item(span = StaggeredGridItemSpan.FullLine) {
                        Row(
                            Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = onLeave),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(now.local().format(timeFmt), fontSize = 72.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.padding(start = 20.dp).weight(1f)) {
                                Text(today.format(DateTimeFormatter.ofPattern("EEEE", DE)), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                                Text(today.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", DE)), fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            me?.family?.name?.let { Text(it, fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    "weather" -> item {
                        InfoCard("Wetter${weather?.placeName?.let { " · $it" } ?: ""}") {
                            val w = weather
                            if (w == null) Muted("Noch keine Wetterdaten.")
                            else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(weatherEmoji(w.currentCode), fontSize = 48.sp)
                                    Text(" %.0f°".format(w.currentTemp), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                                    Text("  ${w.description}", fontSize = 20.sp, modifier = Modifier.weight(1f))
                                }
                                if (w.tip.isNotBlank()) Text(w.tip, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    w.days.take(4).forEach { d ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(runCatching { LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EE", DE)) }.getOrDefault(""), fontSize = 16.sp)
                                            Text(weatherEmoji(d.code), fontSize = 26.sp)
                                            Text("%.0f° / %.0f°".format(d.maxTemp, d.minTemp), fontSize = 15.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "today" -> item {
                        InfoCard("Termine heute") {
                            val list = events.onDay(today)
                            if (list.isEmpty()) Muted("Heute stehen keine Termine an.")
                            list.take(10).forEach { e -> EventLine(e.data, vm, showDay = false) }
                        }
                    }
                    "week" -> item {
                        InfoCard("Nächste 7 Tage") {
                            val list = events.expand(today.plusDays(1), today.plusDays(8)).sortedBy { it.data.start }
                            if (list.isEmpty()) Muted("Keine Termine in den nächsten Tagen.")
                            list.take(12).forEach { e -> EventLine(e.data, vm, showDay = true) }
                        }
                    }
                    "tasks" -> item {
                        InfoCard("Offene Aufgaben") {
                            val open = tasks.filter { it.data.doneAt == null }.sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
                            if (open.isEmpty()) Muted("Alles erledigt 🎉")
                            open.take(12).forEach { t ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                    MemberAvatar(t.data.assigneeId?.let { vm.member(it) }, 30.dp)
                                    Text(t.data.title, fontSize = 19.sp, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    t.data.dueAt?.let { d ->
                                        val late = d < now
                                        Text(d.local().format(DateTimeFormatter.ofPattern("d.M.", DE)), fontSize = 16.sp,
                                            color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    "meals" -> item {
                        InfoCard("Essensplan") {
                            listOf(today to "Heute", today.plusDays(1) to "Morgen").forEach { (day, label) ->
                                val list = meals.filter { it.data.date == day.toString() }.sortedBy { it.data.slot.ordinal }
                                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                                if (list.isEmpty()) Muted("Noch nichts geplant.")
                                list.forEach { m -> Text("${m.data.emoji ?: "🍽"}  ${m.data.slot.label}: ${m.data.title}", fontSize = 19.sp) }
                            }
                        }
                    }
                    "shopping" -> item {
                        InfoCard("Einkaufsliste") {
                            val open = shopping.filter { !it.data.checked }
                            if (open.isEmpty()) Muted("Nichts zu besorgen.")
                            open.take(16).forEach { s -> Text("• ${s.data.name}${s.data.quantity?.let { " ($it)" } ?: ""}", fontSize = 19.sp) }
                            if (open.size > 16) Muted("… und ${open.size - 16} weitere")
                        }
                    }
                    "members" -> item {
                        InfoCard("Wer ist wo") {
                            if (visibleMembers.isEmpty()) Muted("Keine Familienmitglieder.")
                            visibleMembers.forEach { m ->
                                val st = statuses.firstOrNull { it.data.memberId == m.id && it.data.isCurrent(now) }?.data
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                    MemberAvatar(m, 36.dp)
                                    Text(m.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp).weight(1f))
                                    Text(st?.let { "${it.emoji} ${it.text}" } ?: "–", fontSize = 18.sp)
                                }
                            }
                        }
                    }
                    "pins" -> item {
                        InfoCard("Pinnwand") {
                            val list = pins.filter { it.data.expiresAt == null || it.data.expiresAt!! > now }
                                .sortedWith(compareBy({ !it.data.pinned }, { -it.updatedAt }))
                            if (list.isEmpty()) Muted("Keine Notizen.")
                            list.take(6).forEach { p -> Text((if (p.data.pinned) "📌 " else "• ") + p.data.text, fontSize = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
            if (cards.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                Muted("Für diesen Infoscreen ist noch nichts ausgewählt. Ein Elternteil kann es unter Mehr → Familienmitglieder → Rechte → Startseite „Heute“ einrichten festlegen.")
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun Muted(text: String) = Text(text, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun EventLine(e: EventData, vm: FamilyViewModel, showDay: Boolean) {
    val start = e.start.local()
    val time = when {
        e.allDay -> "ganztags"
        else -> start.format(timeFmt)
    }
    val day = if (showDay) start.format(DateTimeFormatter.ofPattern("EE d.M. ", DE)) else ""
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text("$day$time", fontSize = 17.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.widthIn(min = if (showDay) 130.dp else 80.dp))
        Text(e.title, fontSize = 19.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row { e.memberIds.take(3).forEach { id -> MemberAvatar(vm.member(id), 26.dp, Modifier.padding(start = 2.dp)) } }
    }
}
