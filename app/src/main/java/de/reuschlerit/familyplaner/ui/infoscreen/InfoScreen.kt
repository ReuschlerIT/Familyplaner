package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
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
import de.reuschlerit.familyplaner.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DE = Locale.GERMANY
private fun Long.local(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", DE)

private inline fun <reified E : Enum<E>> enumOr(name: String, def: E): E = enumValues<E>().firstOrNull { it.name == name } ?: def

/** Design-Einstellungen aus der Vorgabe der Eltern (das Tablet selbst hat keine eigenen). */
fun InfoscreenConfig.toDesign(night: Boolean, bgImagePath: String?): DesignSettings = DesignSettings(
    mode = when (theme) { "DARK" -> ThemeMode.DARK; "NIGHT" -> if (night) ThemeMode.DARK else ThemeMode.LIGHT; else -> ThemeMode.LIGHT },
    accent = enumOr(accent, Accent.GREEN),
    corners = enumOr(corners, CornerStyle.ROUND),
    fontScale = textScale,
    background = enumOr<BackgroundMode>(background, BackgroundMode.NONE).let { if (it == BackgroundMode.IMAGE && bgImagePath == null) BackgroundMode.NONE else it },
    bgColor = bgColor,
    bgColor2 = bgColor2,
    bgImage = bgImagePath,
    bgDim = bgDim,
    weatherStyle = enumOr(weatherStyle, WeatherStyle.REAL),
    animateWeather = animateWeather,
)

/** Hintergrundfoto des Infoscreens einmal vom Server laden und im App-Speicher behalten. */
@Composable
private fun rememberInfoBackground(vm: FamilyViewModel, mediaId: String?): String? {
    val context = LocalContext.current
    val path by produceState<String?>(null, mediaId) {
        value = mediaId?.let { id ->
            withContext(Dispatchers.IO) {
                val dir = File(context.filesDir, "infoscreen").apply { mkdirs() }
                val f = File(dir, "bg-$id.jpg")
                if (!f.exists() || f.length() == 0L) {
                    dir.listFiles()?.filter { it.name.startsWith("bg-") && it != f }?.forEach { it.delete() }
                    runCatching { vm.api.downloadMediaTo(id, f) }.onFailure { f.delete() }
                }
                f.takeIf { it.exists() && it.length() > 0 }?.path
            }
        }
    }
    return path
}

/**
 * Infoscreen für ein Tablet an der Wand: große Übersicht für die ganze Familie.
 * Alles – Karten, Reihenfolge, Design, Hintergrund, Wetter, Nachtruhe – legen die Eltern unter
 * Mehr → Infoscreens fest. Auf dem Tablet gibt es keine Einstellungen; [preview] = Vorschau in der Eltern-App.
 */
@Composable
fun InfoScreen(vm: FamilyViewModel, layout: HomeLayoutData?, preview: Boolean = false, mvm: ModulesViewModel = hiltViewModel()) {
    val cfg = layout?.info ?: InfoscreenConfig()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(cfg.showSeconds) { while (true) { now = System.currentTimeMillis(); delay(if (cfg.showSeconds) 1_000 else 15_000) } }
    // Regelmäßig abgleichen (alle 2 Minuten) und Wetter erneuern (alle 30 Minuten)
    if (!preview) LaunchedEffect(Unit) { var n = 0; while (true) { vm.refresh(); if (n % 15 == 0) vm.loadWeather(); n++; delay(120_000) } }
    else LaunchedEffect(Unit) { if (vm.weather.value == null) vm.loadWeather() }

    val weather by vm.weather.collectAsStateWithLifecycle()
    val night = cfg.isNight(now.local().hour)
    val bgPath = if (cfg.background == "IMAGE") rememberInfoBackground(vm, cfg.bgImageMediaId) else null
    val design = remember(cfg, night, bgPath) { cfg.toDesign(night, bgPath) }

    // App-Updates: verwaltetes Tablet lädt und installiert selbst, sonst ein kleiner Knopf unten
    val update by vm.updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val owner = remember { de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context) }
    if (!preview) LaunchedEffect(update is de.reuschlerit.familyplaner.update.AppUpdater.State.Available) {
        if (owner && update is de.reuschlerit.familyplaner.update.AppUpdater.State.Available) vm.updater.download()
    }
    val scope = rememberCoroutineScope()

    FamilyplanerTheme(override = design) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AppBackground(design, weather) { InfoGrid(vm, mvm, layout, cfg, now) }
            val u = update
            if (!preview && !owner && (u is de.reuschlerit.familyplaner.update.AppUpdater.State.Available || u is de.reuschlerit.familyplaner.update.AppUpdater.State.Ready ||
                    u is de.reuschlerit.familyplaner.update.AppUpdater.State.Failed)) {
                FilledTonalButton(
                    onClick = {
                        // Anheften kurz aufheben, sonst blockiert Android den Installations-Dialog; nach dem Update heftet sich die App wieder an
                        (context as? android.app.Activity)?.let { a -> runCatching { a.stopLockTask() } }
                        if (u is de.reuschlerit.familyplaner.update.AppUpdater.State.Ready) vm.updater.install() else scope.launch { vm.updater.download() }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) { Text("⬆ Neue Version – installieren", fontSize = 14.sp) }
            }
            (u as? de.reuschlerit.familyplaner.update.AppUpdater.State.Downloading)?.let { d ->
                LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter))
            }
            // Nachtruhe: Bildschirm abdunkeln
            if (night && cfg.nightDim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.nightDim)))
        }
    }
}

@Composable
private fun InfoGrid(vm: FamilyViewModel, mvm: ModulesViewModel, layout: HomeLayoutData?, cfg: InfoscreenConfig, now: Long) {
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
    val max = cfg.maxItems

    val cards = HomeLayouts.infoCards(layout).filter { key ->
        when (key) {
            "today", "week" -> vm.canSee(Module.CALENDAR)
            "tasks" -> vm.canSee(Module.TASKS)
            "meals" -> vm.canSee(Module.MEALS)
            "shopping" -> vm.canSee(Module.SHOPPING)
            "pins" -> vm.canSee(Module.PINBOARD)
            "members" -> vm.canSee(Module.MAP)
            else -> true
        }
    }
    val card = InfoCardStyle(cfg)

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(cfg.cardWidth.dp),
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalItemSpacing = 16.dp,
    ) {
        cards.forEach { key ->
            when (key) {
                "clock" -> item(span = StaggeredGridItemSpan.FullLine) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(now.local().format(DateTimeFormatter.ofPattern(if (cfg.showSeconds) "HH:mm:ss" else "HH:mm", DE)), fontSize = 72.sp, fontWeight = FontWeight.Bold)
                        Column(Modifier.padding(start = 20.dp).weight(1f)) {
                            Text(today.format(DateTimeFormatter.ofPattern("EEEE", DE)), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                            Text(today.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", DE)), fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val title = cfg.title.ifBlank { me?.family?.name ?: "" }
                        if (title.isNotBlank()) Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 360.dp))
                    }
                }
                "weather" -> item {
                    InfoCard("Wetter${weather?.placeName?.let { " · $it" } ?: ""}", card) {
                        val w = weather
                        if (w == null) Muted("Noch keine Wetterdaten.")
                        else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(weatherEmoji(w.currentCode), fontSize = 48.sp)
                                Text(" %.0f°".format(w.currentTemp), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                                Text("  ${w.description}", fontSize = 20.sp, modifier = Modifier.weight(1f))
                            }
                            if (w.tip.isNotBlank()) Muted(w.tip)
                            if (cfg.forecastDays > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                w.days.take(cfg.forecastDays).forEach { d ->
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
                    InfoCard("Termine heute", card) {
                        val list = events.onDay(today)
                        if (list.isEmpty()) Muted("Heute stehen keine Termine an.")
                        list.take(max).forEach { e -> EventLine(e.data, vm, showDay = false) }
                    }
                }
                "week" -> item {
                    InfoCard("Nächste 7 Tage", card) {
                        val list = events.expand(today.plusDays(1), today.plusDays(8)).sortedBy { it.data.start }
                        if (list.isEmpty()) Muted("Keine Termine in den nächsten Tagen.")
                        list.take(max).forEach { e -> EventLine(e.data, vm, showDay = true) }
                    }
                }
                "tasks" -> item {
                    InfoCard("Offene Aufgaben", card) {
                        val open = tasks.filter { it.data.doneAt == null }.sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
                        if (open.isEmpty()) Muted("Alles erledigt 🎉")
                        open.take(max).forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                MemberAvatar(t.data.assigneeId?.let { vm.member(it) }, 30.dp)
                                Text(t.data.title, fontSize = 19.sp, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                t.data.dueAt?.let { d ->
                                    Text(d.local().format(DateTimeFormatter.ofPattern("d.M.", DE)), fontSize = 16.sp,
                                        color = if (d < now) MaterialTheme.colorScheme.error else LocalContentColor.current.copy(alpha = 0.7f))
                                }
                            }
                        }
                    }
                }
                "meals" -> item {
                    InfoCard("Essensplan", card) {
                        listOf(today to "Heute", today.plusDays(1) to "Morgen").forEach { (day, label) ->
                            val list = meals.filter { it.data.date == day.toString() }.sortedBy { it.data.slot.ordinal }
                            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                            if (list.isEmpty()) Muted("Noch nichts geplant.")
                            list.forEach { m -> Text("${m.data.emoji ?: "🍽"}  ${m.data.slot.label}: ${m.data.title}", fontSize = 19.sp) }
                        }
                    }
                }
                "shopping" -> item {
                    InfoCard("Einkaufsliste", card) {
                        val open = shopping.filter { !it.data.checked }
                        if (open.isEmpty()) Muted("Nichts zu besorgen.")
                        open.take(max).forEach { s -> Text("• ${s.data.name}${s.data.quantity?.let { " ($it)" } ?: ""}", fontSize = 19.sp) }
                        if (open.size > max) Muted("… und ${open.size - max} weitere")
                    }
                }
                "members" -> item {
                    InfoCard("Wer ist wo", card) {
                        if (members.isEmpty()) Muted("Keine Familienmitglieder.")
                        members.forEach { m ->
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
                    InfoCard("Pinnwand", card) {
                        val list = pins.filter { it.data.expiresAt == null || it.data.expiresAt!! > now }
                            .sortedWith(compareBy({ !it.data.pinned }, { -it.updatedAt }))
                        if (list.isEmpty()) Muted("Keine Notizen.")
                        list.take(max).forEach { p -> Text((if (p.data.pinned) "📌 " else "• ") + p.data.text, fontSize = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        if (cards.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
            Muted("Für diesen Infoscreen ist noch nichts ausgewählt. Ein Elternteil richtet ihn unter Mehr → Infoscreens ein.")
        }
    }
}

/** Kartenfarbe und Deckkraft aus der Vorgabe. */
private class InfoCardStyle(cfg: InfoscreenConfig) {
    val custom: Color? = cfg.cardColor?.let { Color(it) }
    val alpha = cfg.cardAlpha
}

@Composable
private fun InfoCard(title: String, style: InfoCardStyle, content: @Composable ColumnScope.() -> Unit) {
    val base = style.custom ?: MaterialTheme.colorScheme.surface
    val fg = if (style.custom != null) (if (style.custom.luminance() > 0.45f) Color(0xFF1B1B1B) else Color.White) else MaterialTheme.colorScheme.onSurface
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = base.copy(alpha = style.alpha), contentColor = fg)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun Muted(text: String) = Text(text, fontSize = 18.sp, color = LocalContentColor.current.copy(alpha = 0.7f))

@Composable
private fun EventLine(e: EventData, vm: FamilyViewModel, showDay: Boolean) {
    val start = e.start.local()
    val time = if (e.allDay) "ganztags" else start.format(timeFmt)
    val day = if (showDay) start.format(DateTimeFormatter.ofPattern("EE d.M. ", DE)) else ""
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text("$day$time", fontSize = 17.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.widthIn(min = if (showDay) 130.dp else 80.dp))
        Text(e.title, fontSize = 19.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row { e.memberIds.take(3).forEach { id -> MemberAvatar(vm.member(id), 26.dp, Modifier.padding(start = 2.dp)) } }
    }
}
