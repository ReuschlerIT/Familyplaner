package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.call.CallActivity
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.components.ServerImage
import de.reuschlerit.familyplaner.ui.map.FamilyMapView
import de.reuschlerit.familyplaner.ui.map.MapLayers
import de.reuschlerit.familyplaner.ui.map.memberMarker
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.screens.expand
import de.reuschlerit.familyplaner.ui.screens.onDay
import de.reuschlerit.familyplaner.ui.screens.weatherEmoji
import de.reuschlerit.familyplaner.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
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

/** Profilbild eines Mitglieds als Bitmap (für die Karten-Marker), einmalig geladen. */
private suspend fun loadAvatarBitmap(context: android.content.Context, vm: FamilyViewModel, member: MemberDto?): android.graphics.Bitmap? {
    val mediaId = member?.avatarMediaId ?: return null
    val url = vm.mediaUrl(mediaId, thumb = true) ?: return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val req = coil.request.ImageRequest.Builder(context).data(url).allowHardware(false).size(192).build()
            (coil.Coil.imageLoader(context).execute(req).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
        }.getOrNull()
    }
}

/**
 * Infoscreen für ein Tablet an der Wand: große Übersicht für die ganze Familie oder für ein einzelnes
 * Familienmitglied (z. B. das Kind im Kinderzimmer).
 * Alles – Karten, Reihenfolge, Design, Hintergrund, Wetter, Nachtruhe – legen die Eltern unter
 * Mehr → Infoscreens fest. Auf dem Tablet gibt es keine Einstellungen; [preview] = Vorschau in der Eltern-App.
 * Seit 0.8.7 darf der Infoscreen zusätzlich Aufgaben abhaken, die Einkaufsliste pflegen, anrufen,
 * eine Karte zeigen und den Stundenplan anzeigen.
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
        if (owner && cfg.allowAppUpdate && update is de.reuschlerit.familyplaner.update.AppUpdater.State.Available) vm.updater.download()
    }
    val scope = rememberCoroutineScope()

    FamilyplanerTheme(override = design) {
        // Bilder (Profilfotos, Essen, Pinnwand, Galerie) brauchen die Server-Adresse der Medien
        CompositionLocalProvider(LocalMediaUrl provides { id, thumb -> vm.mediaUrl(id, thumb) }) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                AppBackground(design, weather) {
                    Column(Modifier.fillMaxSize()) {
                        if (cfg.dateTopCenter) DateHeader(vm, cfg, now)
                        InfoGrid(vm, mvm, layout, cfg, now, preview)
                    }
                }
                val u = update
                if (!preview && cfg.allowAppUpdate && !owner && (u is de.reuschlerit.familyplaner.update.AppUpdater.State.Available || u is de.reuschlerit.familyplaner.update.AppUpdater.State.Ready ||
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
}

/** Fixierte Kopfzeile: Datum oben in der Mitte, links die Uhr, rechts die Überschrift (0.8.7). */
@Composable
private fun DateHeader(vm: FamilyViewModel, cfg: InfoscreenConfig, now: Long) {
    val today = now.local().toLocalDate()
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val title = cfg.title.ifBlank { me?.family?.name ?: "" }
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), tonalElevation = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            // Uhr links (feste Breite, damit das Datum immer mittig steht)
            Box(Modifier.width(220.dp)) {
                if (cfg.showClock) Text(now.local().format(DateTimeFormatter.ofPattern(if (cfg.showSeconds) "HH:mm:ss" else "HH:mm", DE)),
                    fontSize = 44.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(today.format(DateTimeFormatter.ofPattern("EEEE", DE)), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Text(today.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", DE)), fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.width(220.dp), contentAlignment = Alignment.CenterEnd) {
                if (title.isNotBlank()) Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun InfoGrid(vm: FamilyViewModel, mvm: ModulesViewModel, layout: HomeLayoutData?, cfg: InfoscreenConfig, now: Long, preview: Boolean) {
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

    // Für wen ist dieser Screen? (null = ganze Familie; sonst nur dieses Mitglied, z. B. das Kind)
    val audience = cfg.audienceMemberId?.let { id -> members.firstOrNull { it.id == id } }
    fun mine(t: Item<TaskData>) = audience == null || t.data.assigneeId == null || t.data.assigneeId == audience?.id

    val cards = HomeLayouts.infoCards(layout).filter { key ->
        when (key) {
            "today", "week" -> vm.canSee(Module.CALENDAR)
            "tasks" -> vm.canSee(Module.TASKS)
            "meals" -> vm.canSee(Module.MEALS)
            "shopping" -> vm.canSee(Module.SHOPPING)
            "pins" -> vm.canSee(Module.PINBOARD)
            "members" -> vm.canSee(Module.MAP)
            "map" -> cfg.showMap && vm.canSee(Module.MAP)
            "calls" -> cfg.allowCalls && vm.canSee(Module.CALLS)
            "timetable" -> cfg.showTimetable && vm.canSee(Module.TIMETABLE)
            "birthdays" -> vm.canSee(Module.BIRTHDAYS)
            "rides" -> vm.canSee(Module.RIDES)
            "countdowns" -> vm.canSee(Module.COUNTDOWNS)
            "gallery" -> vm.canSee(Module.GALLERY)
            else -> true
        }
    }
    val card = InfoCardStyle(cfg)
    val context = LocalContext.current

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(cfg.cardWidth.dp),
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalItemSpacing = 16.dp,
    ) {
        cards.forEach { key ->
            when (key) {
                "clock" -> if (cfg.dateTopCenter) { /* Datum und Uhr stehen bereits oben in der Mitte */ } else item(span = StaggeredGridItemSpan.FullLine) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (cfg.showClock) Text(now.local().format(DateTimeFormatter.ofPattern(if (cfg.showSeconds) "HH:mm:ss" else "HH:mm", DE)), fontSize = 72.sp, fontWeight = FontWeight.Bold)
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
                    InfoCard(if (audience != null && cfg.highlightMember) "Termine von ${audience.name}" else "Termine heute", card) {
                        val list = events.onDay(today).filter { e -> audience == null || !cfg.highlightMember || e.data.memberIds.isEmpty() || audience.id in e.data.memberIds }
                        if (list.isEmpty()) Muted("Heute stehen keine Termine an.")
                        list.take(max).forEach { e -> EventLine(e.data, vm, showDay = false) }
                    }
                }
                "week" -> item {
                    InfoCard(if (audience != null && cfg.highlightMember) "Nächste 7 Tage – ${audience.name}" else "Nächste 7 Tage", card) {
                        val list = events.expand(today.plusDays(1), today.plusDays(8)).sortedBy { it.data.start }
                            .filter { e -> audience == null || !cfg.highlightMember || e.data.memberIds.isEmpty() || audience.id in e.data.memberIds }
                        if (list.isEmpty()) Muted("Keine Termine in den nächsten Tagen.")
                        list.take(max).forEach { e -> EventLine(e.data, vm, showDay = true) }
                    }
                }
                "tasks" -> item {
                    InfoCard(if (audience != null) "Aufgaben von ${audience.name}" else "Offene Aufgaben", card) {
                        val open = tasks.filter { it.data.doneAt == null && mine(it) }.sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
                        if (open.isEmpty()) Muted("Alles erledigt 🎉")
                        val canToggle = cfg.allowTaskToggle && !preview
                        open.take(max).forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                if (canToggle) {
                                    Icon(Icons.Default.RadioButtonUnchecked, "Erledigt?",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).clickable { vm.toggleTask(t) })
                                } else {
                                    AvatarOf(vm, cfg, t.data.assigneeId?.let { vm.member(it) }, 30.dp)
                                }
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
                            list.forEach { m ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                    if (cfg.mealImages && m.data.imageMediaId != null) {
                                        ServerImage(m.data.imageMediaId!!, thumb = true, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Text("${m.data.emoji ?: "🍽"}  ${m.data.slot.label}: ${m.data.title}", fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                "shopping" -> item {
                    InfoCard("Einkaufsliste", card) {
                        val open = shopping.filter { !it.data.checked }
                        if (open.isEmpty()) Muted("Nichts zu besorgen.")
                        val canEdit = cfg.allowShoppingEdit && !preview
                        open.take(max).forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                if (canEdit) {
                                    Icon(Icons.Default.RadioButtonUnchecked, "Erledigt?",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).clickable { vm.toggleShopping(s) })
                                }
                                Text("• ${s.data.name}${s.data.quantity?.let { " ($it)" } ?: ""}", fontSize = 19.sp,
                                    modifier = Modifier.padding(start = if (canEdit) 8.dp else 0.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (open.size > max) Muted("… und ${open.size - max} weitere")
                        if (canEdit) {
                            var text by remember { mutableStateOf("") }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(text, { text = it }, placeholder = { Text("Etwas nachtragen …") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { vm.addShopping(text); text = "" }),
                                    modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                FilledIconButton(onClick = { vm.addShopping(text); text = "" }) { Icon(Icons.Default.Add, "Hinzufügen") }
                            }
                        }
                    }
                }
                "members" -> item {
                    InfoCard("Wer ist wo", card) {
                        if (members.isEmpty()) Muted("Keine Familienmitglieder.")
                        members.forEach { m ->
                            val st = statuses.firstOrNull { it.data.memberId == m.id && it.data.isCurrent(now) }?.data
                            val highlight = audience != null && m.id == audience.id
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                AvatarOf(vm, cfg, m, 36.dp)
                                Text(m.name + if (highlight) "  ⭐" else "", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 10.dp).weight(1f))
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
                        list.take(max).forEach { p ->
                            Column(Modifier.padding(vertical = 3.dp)) {
                                Text((if (p.data.pinned) "📌 " else "• ") + p.data.text, fontSize = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (cfg.pinImages && p.data.mediaId != null) {
                                    ServerImage(p.data.mediaId!!, thumb = true, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(top = 6.dp).clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.FillWidth)
                                }
                            }
                        }
                    }
                }
                "map" -> item {
                    InfoMapCard(vm, mvm, cfg, card)
                }
                "calls" -> item {
                    InfoCard("Anrufen", card) {
                        val others = members.filter { it.id != vm.myId && it.status == MemberStatus.ACTIVE }
                        if (others.isEmpty()) Muted("Niemanden zum Anrufen.")
                        others.take(max).forEach { m ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                AvatarOf(vm, cfg, m, 36.dp)
                                Text(m.name, fontSize = 20.sp, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                FilledIconButton(onClick = { if (!preview) runCatching { CallActivity.call(context, m.id) } },
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF16A34A))) {
                                    Icon(Icons.Default.Call, "${m.name} anrufen", tint = Color.White)
                                }
                            }
                        }
                        Muted("App-Anruf über WLAN oder mobile Daten, ohne Telefonnummer.")
                    }
                }
                "timetable" -> item {
                    InfoTimetableCard(mvm, cfg, card, today)
                }
                "birthdays" -> item {
                    InfoCard("Geburtstage", card) {
                        val people: List<Pair<String?, String>> = mvm.birthdayPeople.value.map { it.data.date to it.data.name } +
                            members.filter { it.birthday != null }.map { it.birthday to it.name }
                        val upcoming = people.mapNotNull { (date, name) ->
                            val info = Birthdays.parse(date) ?: return@mapNotNull null
                            val d = Birthdays.daysUntil(info, today)
                            if (d > 30) null else Triple(d, name, Birthdays.describe(name, info, today))
                        }.sortedBy { it.first }
                        if (upcoming.isEmpty()) Muted("In den nächsten 30 Tagen niemand.")
                        upcoming.take(max).forEach { Muted(it.third) }
                    }
                }
                "rides" -> item {
                    InfoCard("Fahrdienst", card) {
                        val upcoming = mvm.rides.value.filter { !it.data.cancelled && it.data.at >= now - 3_600_000 }.sortedBy { it.data.at }
                        if (upcoming.isEmpty()) Muted("Keine Fahrten geplant.")
                        upcoming.take(max).forEach { r ->
                            val driver = r.data.driverId?.let { vm.member(it)?.name }
                            Text("${r.data.at.local().format(DateTimeFormatter.ofPattern("EE d.M. HH:mm", DE))}  ${r.data.destination}" +
                                (driver?.let { " · fährt $it" } ?: " · offene Fahrt"), fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                "countdowns" -> item {
                    InfoCard("Countdowns", card) {
                        val upcoming = mvm.countdowns.value.mapNotNull { c ->
                            val d = runCatching { LocalDate.parse(c.data.date) }.getOrNull() ?: return@mapNotNull null
                            if (d < today) null else d to c.data
                        }.sortedBy { it.first }
                        if (upcoming.isEmpty()) Muted("Nichts ansteht.")
                        upcoming.take(max).forEach { (d, c) ->
                            Text("${c.emoji}  ${c.title} – ${Countdowns.label(d, today, false)}", fontSize = 19.sp)
                        }
                    }
                }
                "gallery" -> item {
                    InfoCard("Fotos", card) {
                        val visibleAlbums = mvm.albums.value.filter { Albums.visibleTo(it.data, it.ownerId, vm.myId ?: "", vm.isParent) }.map { it.id }.toSet()
                        val photos = mvm.photos.value.filter { it.data.albumId in visibleAlbums && it.data.kind == PhotoKind.IMAGE }
                            .sortedByDescending { it.data.takenAt ?: it.updatedAt }
                        if (photos.isEmpty()) Muted("Noch keine Fotos.")
                        val shown = photos.take(max)
                        // Zweispaltige Bilder-Anordnung
                        shown.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { p ->
                                    ServerImage(p.data.mediaId, thumb = true, modifier = Modifier.weight(1f).height(120.dp).clip(RoundedCornerShape(10.dp)))
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        if (cards.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
            Muted("Für diesen Infoscreen ist noch nichts ausgewählt. Ein Elternteil richtet ihn unter Mehr → Infoscreens ein.")
        }
    }
}

/** Profilbild nach den Einstellungen (aus oder an), mit Ausweich-Initialen. */
@Composable
private fun AvatarOf(vm: FamilyViewModel, cfg: InfoscreenConfig, member: MemberDto?, size: androidx.compose.ui.unit.Dp) {
    if (cfg.avatars || member?.avatarMediaId == null) MemberAvatar(member, size)
    else MemberAvatar(member.copy(avatarMediaId = null), size)
}

/** Karte mit den Standorten der Familie (0.8.7). */
@Composable
private fun InfoMapCard(vm: FamilyViewModel, mvm: ModulesViewModel, cfg: InfoscreenConfig, card: InfoCardStyle) {
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    var config by remember { mutableStateOf<MapConfig?>(null) }
    var locations by remember { mutableStateOf<List<MemberLocation>>(emptyList()) }
    LaunchedEffect(Unit) {
        config = runCatching { vm.api.mapConfig() }.getOrNull()
        while (true) {
            locations = runCatching { vm.api.latestLocations() }.getOrDefault(locations)
            delay(60_000)
        }
    }
    var map by remember { mutableStateOf<Pair<org.maplibre.android.maps.MapLibreMap, org.maplibre.android.maps.Style>?>(null) }
    var cameraSet by remember { mutableStateOf(false) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val markerPx = with(density) { 44.dp.roundToPx() }
    val avatarContext = androidx.compose.ui.platform.LocalContext.current

    // Profilbilder für die Marker: eine nach der anderen laden (nicht alle gleichzeitig).
    val avatars = remember { mutableStateMapOf<String, android.graphics.Bitmap?>() }
    LaunchedEffect(members.map { it.id to it.avatarMediaId }) {
        members.forEach { m ->
            avatars[m.id] = loadAvatarBitmap(avatarContext, vm, m)
        }
    }
    LaunchedEffect(map, locations, avatars) {
        val (m, style) = map ?: return@LaunchedEffect
        val features = locations.mapNotNull { loc ->
            val mem = members.firstOrNull { it.id == loc.memberId } ?: return@mapNotNull null
            val key = "info-${mem.id}-${mem.avatarMediaId}-${avatars[mem.id] != null}"
            if (style.getImage(key) == null) {
                style.addImage(key, memberMarker(mem.name, mem.color, avatars[mem.id], markerPx))
            }
            org.maplibre.geojson.Feature.fromGeometry(org.maplibre.geojson.Point.fromLngLat(loc.lon, loc.lat)).apply {
                addStringProperty("id", mem.id); addStringProperty("image", key)
            }
        }
        MapLayers.set(style, MapLayers.SRC_MEMBERS, features)
    }
    LaunchedEffect(map, locations) {
        val (m, _) = map ?: return@LaunchedEffect
        if (cameraSet) return@LaunchedEffect
        val points = locations.map { LatLng(it.lat, it.lon) }
        when {
            points.size >= 2 -> MapLayers.bounds(points)?.let {
                m.moveCamera(CameraUpdateFactory.newLatLngBounds(it, 120))
            }
            points.size == 1 -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(points.first(), 13.0))
            me?.family?.latitude != null -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(me!!.family.latitude!!, me!!.family.longitude!!), 12.0))
            else -> { m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(51.1, 10.4), 4.5)); return@LaunchedEffect }
        }
        if (locations.isNotEmpty()) cameraSet = true
    }

    InfoCard("Wer ist wo (Karte)", card) {
        val c = config
        if (c == null) {
            Muted("Karte wird geladen …")
        } else {
            Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp))) {
                FamilyMapView(c.styleLight, Modifier.fillMaxSize()) { m, style -> map = m to style }
            }
            if (locations.isEmpty()) Muted("Noch keine Standorte bekannt.")
        }
    }
}

/** Stundenplan heute (0.8.7): für den Ziel-Kind-Screen dessen Plan, sonst der aller Kinder. */
@Composable
private fun InfoTimetableCard(mvm: ModulesViewModel, cfg: InfoscreenConfig, card: InfoCardStyle, today: LocalDate) {
    val timetables by mvm.timetables.collectAsStateWithLifecycle()
    val changes by mvm.timetableChanges.collectAsStateWithLifecycle()
    val members by mvm.members.collectAsStateWithLifecycle()
    val audience = cfg.audienceMemberId
    val targets = if (audience != null) members.filter { it.id == audience }
    else members.filter { it.role == Role.CHILD }
    InfoCard("Stundenplan heute", card) {
        if (targets.isEmpty()) Muted("Kein Stundenplan vorhanden.")
        targets.forEach { child ->
            val t = timetables.firstOrNull { it.data.memberId == child.id }?.data
            if (t != null) {
                val lessons = Timetables.lessonsOn(t, changes.map { it.data }, today)
                Text(child.name, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                if (lessons.isEmpty()) Muted("Kein Unterricht 🎉")
                lessons.take(maxOf(cfg.maxItems, 8)).forEach { l ->
                    val cancelled = l.change?.cancelled == true
                    Text(
                        "${Timetables.format(l.time?.start ?: 0)}  " + (l.change?.substitute?.takeIf { !cancelled } ?: l.lesson.subject) +
                            (if (cancelled) "  (fällt aus)" else l.change?.room?.let { " · Raum $it" } ?: l.lesson.room?.let { " · Raum $it" } ?: ""),
                        fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (cancelled) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    )
                }
            }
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