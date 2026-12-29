package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.LifecycleStartEffect
import de.reuschlerit.familyplaner.kiosk.ScreenPower
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.graphics.Shadow
import androidx.compose.runtime.CompositionLocalProvider
import de.reuschlerit.familyplaner.data.namesByItem
import de.reuschlerit.familyplaner.shared.InfoGridPacker
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.Avatar
import de.reuschlerit.familyplaner.ui.components.Haptics
import de.reuschlerit.familyplaner.ui.components.ServerImage
import de.reuschlerit.familyplaner.ui.home.ModuleCatalog
import de.reuschlerit.familyplaner.ui.modules.LessonRow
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
    mode = when (theme) { "DARK" -> ThemeMode.DARK; "SKY" -> ThemeMode.SKY; "NIGHT" -> if (night) ThemeMode.DARK else ThemeMode.LIGHT; else -> ThemeMode.LIGHT },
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

/** Route eines Bereichs für die Karte „Weitere Bereiche“. */
fun infoAppRoute(module: Module): String? = ModuleCatalog.all.firstOrNull { it.module == module }?.route
fun infoAppTitle(module: Module): String = ModuleCatalog.all.firstOrNull { it.module == module }?.title ?: module.name

/**
 * Infoscreen für ein Tablet an der Wand. Alles – Karten, Größen, Reihenfolge, Person, Design, Hintergrund,
 * Wetter, Nachtruhe – legen die Eltern unter Mehr → Infoscreens fest. Auf dem Tablet gibt es keine Einstellungen.
 * [preview] = Vorschau in der Eltern-App, [onOpen] öffnet einen freigegebenen Bereich (Route).
 */
@Composable
fun InfoScreen(vm: FamilyViewModel, layout: HomeLayoutData?, preview: Boolean = false, onOpen: ((String) -> Unit)? = null, mvm: ModulesViewModel = hiltViewModel(),
               avm: InfoAppsViewModel = hiltViewModel()) {
    val cfg = layout?.info ?: InfoscreenConfig()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(cfg.showSeconds) { while (true) { now = System.currentTimeMillis(); delay(if (cfg.showSeconds) 1_000 else 15_000) } }
    // Regelmäßig abgleichen (alle 2 Minuten) und Wetter erneuern (alle 30 Minuten)
    if (!preview) LaunchedEffect(Unit) { var n = 0; while (true) { vm.refresh(); if (n % 15 == 0) vm.loadWeather(); n++; delay(120_000) } }
    else LaunchedEffect(Unit) { if (vm.weather.value == null) vm.loadWeather() }

    // 0.20.0: eigene Adresse melden (Status in der Eltern-App); nur bei Änderung, nach einem Fehler erneut
    if (!preview) LaunchedEffect(Unit) {
        var sent: DeviceStatusReport? = null
        while (true) {
            val r = DeviceStatusReport(withContext(Dispatchers.IO) { de.reuschlerit.familyplaner.pairing.localIps().firstOrNull() }, ApiInfo.VERSION_NAME)
            if (r != sent) runCatching { vm.api.reportStatus(r) }.onSuccess { sent = r }
            delay(30_000)
        }
    }

    val weather by vm.weather.collectAsStateWithLifecycle()
    val night = cfg.isNight(now.local().hour)
    // Bewegungsmelder (Home Assistant): alle 3 Sekunden fragen; der Bildschirm wacht bei Bewegung auf
    val lastMotion by avm.lastMotion.collectAsStateWithLifecycle()
    if (!preview && cfg.motionEntity != null) LaunchedEffect(cfg.motionEntity) { avm.wake(); while (true) { avm.pollMotion(); delay(3_000) } }
    val dark = !preview && cfg.motionEntity != null && cfg.isDark(now.local().hour, lastMotion, System.currentTimeMillis())
    // Nach Ablauf der Wartezeit dunkel werden, auch wenn die Uhr nur alle 15 Sekunden tickt
    if (!preview && cfg.motionEntity != null) LaunchedEffect(lastMotion) { delay(cfg.motionMinutes * 60_000L + 500); now = System.currentTimeMillis() }
    val bgPath = if (cfg.background == "IMAGE") rememberInfoBackground(vm, cfg.bgImageMediaId) else null
    val design = remember(cfg, night, bgPath) { cfg.toDesign(night, bgPath) }

    // App-Updates: verwaltetes Tablet lädt und installiert selbst, sonst ein kleiner Knopf unten
    val update by vm.updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val owner = remember { de.reuschlerit.familyplaner.kiosk.Kiosk.isDeviceOwner(context) }
    if (!preview) LaunchedEffect(update is de.reuschlerit.familyplaner.update.AppUpdater.State.Available) {
        if (owner && update is de.reuschlerit.familyplaner.update.AppUpdater.State.Available) vm.updater.startDownload()
    }
    // 0.19.7: Display aus (Befehl der Eltern oder feste Zeiten)
    val screenOff by ScreenPower.off.collectAsStateWithLifecycle()
    if (!preview) {
        LaunchedEffect(layout != null, cfg.screenOffFrom, cfg.screenOffTo) { if (layout != null) ScreenPower.configure(context, cfg) }
        LifecycleStartEffect(Unit) { ScreenPower.visible = true; onStopOrDispose { ScreenPower.visible = false } }
        DisposableEffect(screenOff) {
            val w = (context as? android.app.Activity)?.window
            fun set(off: Boolean) {
                if (w == null) return
                if (off) w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                w.attributes = w.attributes.apply { screenBrightness = if (off) 0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            }
            set(screenOff)
            onDispose { if (screenOff) set(false) }
        }
        if (screenOff) {
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { ScreenPower.peek(context) } })
            return
        }
    }
    val scope = rememberCoroutineScope()
    // 0.16.0: Bilderrahmen; Antippen zeigt für eine Minute den Infoscreen
    var infoUntil by remember { mutableLongStateOf(0L) }
    if (infoUntil > 0) LaunchedEffect(infoUntil) { delay((infoUntil - System.currentTimeMillis()).coerceAtLeast(0)); infoUntil = 0 }
    val clock = infoUntil == 0L && now.local().let { cfg.isClock(it.hour * 60 + it.minute) }
    val frame = cfg.mode == "FRAME" && infoUntil == 0L

    FamilyplanerTheme(override = design) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (clock) FullscreenClock(cfg, weather, onTap = if (preview) null else ({ infoUntil = System.currentTimeMillis() + 60_000 }))
            else if (frame) PhotoFrame(vm, avm, cfg, now, preview, onTap = if (cfg.frameTapInfo && !preview) ({ infoUntil = System.currentTimeMillis() + 60_000 }) else null)
            else AppBackground(design, weather) {
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    if ("clock" in HomeLayouts.infoCards(layout)) {
                        // Ohne Fläche dahinter: Schriftfarbe aus dem Design (hell auf dunklem Grund) oder die gewählte Farbe
                        val headerFg = cfg.headerColor?.let { Color(it) } ?: MaterialTheme.colorScheme.onBackground
                        CompositionLocalProvider(
                            LocalContentColor provides headerFg,
                            LocalTextStyle provides LocalTextStyle.current.copy(
                                shadow = Shadow(if (headerFg.luminance() > 0.5f) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.45f), blurRadius = 8f),
                            ),
                        ) { InfoHeader(vm, cfg, now) }
                    }
                    InfoGrid(vm, mvm, layout, cfg, now, preview, onOpen, Modifier.weight(1f))
                }
            }
            val u = update
            if (!preview && !owner && (u is de.reuschlerit.familyplaner.update.AppUpdater.State.Available || u is de.reuschlerit.familyplaner.update.AppUpdater.State.Ready ||
                    u is de.reuschlerit.familyplaner.update.AppUpdater.State.Failed)) {
                FilledTonalButton(
                    onClick = {
                        // Anheften kurz aufheben, sonst blockiert Android den Installations-Dialog; nach dem Update heftet sich die App wieder an
                        (context as? android.app.Activity)?.let { a -> runCatching { a.stopLockTask() } }
                        if (u is de.reuschlerit.familyplaner.update.AppUpdater.State.Ready) vm.updater.install() else vm.updater.startDownloadAndInstall()
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) { Text("⬆ Neue Version – installieren", fontSize = 14.sp) }
            }
            (u as? de.reuschlerit.familyplaner.update.AppUpdater.State.Downloading)?.let { d ->
                LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter))
            }
            // Nachtruhe: Bildschirm abdunkeln
            if (cfg.motionEntity == null || preview) {
                if (night && cfg.nightDim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.nightDim)))
            } else if (dark) {
                // Ohne Bewegung: fast schwarz; ein Tipp weckt den Bildschirm ebenfalls
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = maxOf(cfg.nightDim, 0.92f))).clickable { avm.wake() })
            } else if (night && cfg.nightDim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.nightDim / 2)))
        }
    }
}

/** Feste Kopfzeile: Uhr links, Datum daneben oder (auf Wunsch) mittig, Überschrift rechts. Scrollt nicht mit. */
@Composable
internal fun InfoHeader(vm: FamilyViewModel, cfg: InfoscreenConfig, now: Long) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val today = now.local().toLocalDate()
    val time = now.local().format(DateTimeFormatter.ofPattern(if (cfg.showSeconds) "HH:mm:ss" else "HH:mm", DE))
    val person = members.firstOrNull { it.id == cfg.forMemberId }
    val title = cfg.title.ifBlank { person?.let { "Für ${it.name}" } ?: me?.family?.name ?: "" }
    val date: @Composable (Alignment.Horizontal) -> Unit = { align ->
        Column(horizontalAlignment = align) {
            Text(today.format(DateTimeFormatter.ofPattern("EEEE", DE)), fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Text(today.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", DE)), fontSize = 22.sp, color = LocalContentColor.current.copy(alpha = 0.85f))
        }
    }
    val titleText: @Composable () -> Unit = {
        if (title.isNotBlank()) Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 360.dp))
    }
    if (cfg.dateCentered) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(time, fontSize = 72.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterStart))
            Box(Modifier.align(Alignment.Center)) { date(Alignment.CenterHorizontally) }
            Box(Modifier.align(Alignment.CenterEnd)) { titleText() }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, fontSize = 72.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(start = 20.dp).weight(1f)) { date(Alignment.Start) }
            titleText()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoGrid(
    vm: FamilyViewModel, mvm: ModulesViewModel, layout: HomeLayoutData?, cfg: InfoscreenConfig, now: Long,
    preview: Boolean, onOpen: ((String) -> Unit)?, modifier: Modifier,
) {
    val events by vm.events.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val shopping by vm.shopping.collectAsStateWithLifecycle()
    val shopLists by vm.shopLists.collectAsStateWithLifecycle()
    val pins by vm.pins.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val allMembers by vm.members.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val meals by mvm.meals.collectAsStateWithLifecycle()
    val timetables by mvm.timetables.collectAsStateWithLifecycle()
    val changes by mvm.timetableChanges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val avm: InfoAppsViewModel = hiltViewModel()
    // Standorte für „Wer ist wo“ (Zone, wenn kein Status gesetzt ist)
    var locations by remember { mutableStateOf<List<MemberLocation>>(emptyList()) }
    if (!preview || vm.canSee(Module.MAP)) LaunchedEffect(Unit) { while (true) { locations = mvm.latestLocations(); delay(120_000) } }
    val today = now.local().toLocalDate()
    val max = cfg.maxItems
    val pid = cfg.forMemberId?.takeIf { id -> allMembers.any { it.id == id } }
    // Für eine Person: nur ihre Termine (und die ohne Personen), ihre Aufgaben, ihr Status und Standort
    val people = if (pid != null) allMembers.filter { it.id == pid } else allMembers
    fun EventData.forPerson() = pid == null || memberIds.isEmpty() || pid in memberIds

    val cards = HomeLayouts.infoCards(layout).filter { it != "clock" }.filter { key ->
        preview || when (key) {
            "today", "week" -> vm.canSee(Module.CALENDAR)
            "tasks" -> vm.canSee(Module.TASKS)
            "meals" -> vm.canSee(Module.MEALS)
            "shopping" -> vm.canSee(Module.SHOPPING)
            "pins" -> vm.canSee(Module.PINBOARD)
            "members", "map" -> vm.canSee(Module.MAP)
            "timetable" -> vm.canSee(Module.TIMETABLE)
            "calls" -> vm.canSee(Module.CALLS)
            "dayplan" -> vm.canSee(Module.DAY_PLANS)
            else -> InfoApps.moduleOf(key)?.let { vm.canSee(it) } ?: true
        }
    }
    val style = InfoCardStyle(cfg)
    val appCards = cards.mapNotNull { InfoApps.moduleOf(it) }
    val appInput = if (appCards.isEmpty()) null else rememberInfoAppInput(avm, allMembers, pid, Module.SMART_HOME in appCards, cfg.card(InfoApps.key(Module.WASTE)).place)
    val gap = 16.dp

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cols = cfg.columns.coerceIn(1, 6)
        // 1 dp Reserve gegen Rundung, sonst rutscht die letzte Kachel einer Zeile in die nächste
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            // Raster: jede Kachel rastet auf Spalten und Zeilen ein; kleine Kacheln füllen Lücken neben großen.
            // Kacheln mit „automatischer“ Höhe bekommen so viele Zeilen, wie ihr Inhalt braucht.
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                cards.forEach { key ->
                    val o = cfg.card(key)
                    val size = Modifier.fillMaxSize()
                    val fixed = true
                    Box(Modifier.layoutId(key), propagateMinConstraints = true) {
                    when (key) {
                        "weather" -> InfoCard("Wetter${weather?.placeName?.let { " · $it" } ?: ""}", style, size, fixed) {
                            val wd = weather
                            if (wd == null) Muted("Noch keine Wetterdaten.")
                            else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(weatherEmoji(wd.currentCode), fontSize = 48.sp)
                                    Text(" %.0f°".format(wd.currentTemp), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                                    Text("  ${wd.description}", fontSize = 20.sp, modifier = Modifier.weight(1f))
                                }
                                if (wd.tip.isNotBlank()) Muted(wd.tip)
                                if (cfg.forecastDays > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    wd.days.take(cfg.forecastDays).forEach { d ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(runCatching { LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EE", DE)) }.getOrDefault(""), fontSize = 16.sp)
                                            Text(weatherEmoji(d.code), fontSize = 26.sp)
                                            Text("%.0f° / %.0f°".format(d.maxTemp, d.minTemp), fontSize = 15.sp)
                                        }
                                    }
                                }
                            }
                        }
                        "today" -> InfoCard("Termine heute", style, size, fixed) {
                            val list = events.onDay(today).filter { it.data.forPerson() }
                            if (list.isEmpty()) Muted("Heute stehen keine Termine an.")
                            list.take(max).forEach { e -> EventLine(e.data, vm, showDay = false, avatars = o.images) }
                        }
                        "week" -> InfoCard("Nächste 7 Tage", style, size, fixed) {
                            val list = events.expand(today.plusDays(1), today.plusDays(8)).filter { it.data.forPerson() }.sortedBy { it.data.start }
                            if (list.isEmpty()) Muted("Keine Termine in den nächsten Tagen.")
                            list.take(max).forEach { e -> EventLine(e.data, vm, showDay = true, avatars = o.images) }
                        }
                        "tasks" -> InfoCard("Offene Aufgaben", style, size, fixed) {
                            val canCheck = o.interact && (preview || vm.canWrite(Module.TASKS))
                            val open = tasks.filter { it.data.doneAt == null && (pid == null || it.data.assigneeId == pid) }
                                .sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
                            if (open.isEmpty()) Muted("Alles erledigt 🎉")
                            open.take(max).forEach { t ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                    if (canCheck) Checkbox(false, { if (!preview) vm.toggleTask(t) })
                                    PersonAvatar(vm.member(t.data.assigneeId), 30.dp, o.images)
                                    Text(t.data.title, fontSize = 19.sp, modifier = Modifier.padding(start = 10.dp).weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    t.data.dueAt?.let { d ->
                                        Text(d.local().format(DateTimeFormatter.ofPattern("d.M.", DE)), fontSize = 16.sp,
                                            color = if (d < now) MaterialTheme.colorScheme.error else LocalContentColor.current.copy(alpha = 0.7f))
                                    }
                                }
                            }
                        }
                        "meals" -> InfoCard("Essensplan", style, size, fixed) {
                            listOf(today to "Heute", today.plusDays(1) to "Morgen").forEach { (day, label) ->
                                val list = meals.filter { it.data.date == day.toString() }.sortedBy { it.data.slot.ordinal }
                                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                                if (list.isEmpty()) Muted("Noch nichts geplant.")
                                list.forEach { m ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                        val img = m.data.imageMediaId
                                        if (o.images && img != null) ServerImage(img, thumb = true, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                                        else Text(m.data.emoji ?: "🍽", fontSize = 26.sp)
                                        Column(Modifier.padding(start = 10.dp)) {
                                            Text(m.data.slot.label, fontSize = 14.sp, color = LocalContentColor.current.copy(alpha = 0.7f))
                                            Text(m.data.title, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        "shopping" -> InfoCard("Einkaufsliste", style, size, fixed) {
                            val canEdit = o.interact && (preview || vm.canWrite(Module.SHOPPING))
                            var adding by remember { mutableStateOf(false) }
                            val open = shopping.filter { !it.data.checked }
                            val listName = remember(shopLists) { shopLists.orEmpty().namesByItem() }
                            if (open.isEmpty()) Muted("Nichts zu besorgen.")
                            open.take(max).forEach { s ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (canEdit) Checkbox(false, { if (!preview) vm.toggleShopping(s) })
                                    Text((if (canEdit) "" else "• ") + s.data.name + (s.data.quantity?.let { " ($it)" } ?: "") + (listName[s.id]?.let { " · $it" } ?: ""), fontSize = 19.sp)
                                }
                            }
                            if (open.size > max) Muted("… und ${open.size - max} weitere")
                            if (canEdit) FilledTonalButton(onClick = { if (!preview) adding = true }, modifier = Modifier.padding(top = 6.dp)) {
                                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Etwas fehlt")
                            }
                            if (adding) AddShoppingDialog(onDismiss = { adding = false }) { name -> vm.addShopping(name); adding = false }
                        }
                        "members" -> InfoCard(if (pid != null) "Wo bin ich?" else "Wer ist wo", style, size, fixed) {
                            if (people.isEmpty()) Muted("Keine Familienmitglieder.")
                            people.forEach { m ->
                                val st = WhereIs.effective(m.id, statuses.map { it.data }, locations, now)
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                    PersonAvatar(m, 40.dp, o.images)
                                    Text(m.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp).weight(1f))
                                    Text(st?.let { "${it.emoji} ${it.text}" } ?: "–", fontSize = 18.sp)
                                }
                            }
                        }
                        "pins" -> InfoCard("Pinnwand", style, size, fixed) {
                            val list = pins.filter { it.data.expiresAt == null || it.data.expiresAt!! > now }
                                .sortedWith(compareBy({ !it.data.pinned }, { -it.updatedAt }))
                            if (list.isEmpty()) Muted("Keine Notizen.")
                            list.take(max).forEach { p ->
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    if (p.data.text.isNotBlank()) Text((if (p.data.pinned) "📌 " else "• ") + p.data.text, fontSize = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    val img = p.data.mediaId
                                    if (o.images && img != null) ServerImage(img, thumb = false,
                                        modifier = Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(max = 220.dp).aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp)))
                                }
                            }
                        }
                        "timetable" -> InfoCard("Stundenplan heute", style, size, fixed) {
                            val kids = timetables.filter { pid == null || it.data.memberId == pid }
                            var any = false
                            kids.forEach { t ->
                                val lessons = Timetables.lessonsOn(t.data, changes.map { it.data }.filter { it.memberId == t.data.memberId }, today)
                                if (lessons.isEmpty()) return@forEach
                                any = true
                                if (pid == null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                    PersonAvatar(vm.member(t.data.memberId), 28.dp, o.images)
                                    Text(vm.member(t.data.memberId)?.name ?: "", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp))
                                }
                                lessons.forEach { LessonRow(it) }
                            }
                            if (!any) Muted("Heute keine Schule.")
                        }
                        "map" -> InfoCard("Wo ist wer?", style, size, fixed = true, scroll = false) {
                            if (preview && !vm.canSee(Module.MAP)) Muted("Karte") else
                                InfoMap(vm, people, simple = cfg.mapMode == "SIMPLE", showAvatars = o.images, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
                        }
                        "calls" -> InfoCard("Anrufen", style, size, fixed) {
                            val targets = allMembers.filter { it.id != pid }
                            if (targets.isEmpty()) Muted("Niemand zum Anrufen.")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                targets.forEach { m ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.clickable(enabled = !preview) {
                                            (context as? android.app.Activity)?.let { a -> de.reuschlerit.familyplaner.call.CallActivity.callInTask(a, m.id) }
                                        },
                                    ) {
                                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            PersonAvatar(m, 40.dp, o.images)
                                            Text(m.name, fontSize = 19.sp, modifier = Modifier.padding(horizontal = 10.dp))
                                            Icon(Icons.Default.Call, "Anrufen")
                                        }
                                    }
                                }
                            }
                        }
                        "dayplan" -> InfoCard("Tagesablauf", style, size, fixed) {
                            val plans by avm.dayPlans.collectAsStateWithLifecycle()
                            val nowLocal = now.local()
                            val todays = plans.filter { DayPlans.today(it.data, today) && (pid == null || it.data.memberId == pid) }
                                .sortedWith(compareBy({ !DayPlans.current(it.data, nowLocal) }, { it.data.title }))
                            val canCheck = o.interact && (preview || vm.canWrite(Module.DAY_PLANS))
                            if (todays.isEmpty()) Muted("Heute kein Tagesablauf.")
                            todays.take(3).forEach { p ->
                                val done = DayPlans.doneOn(p.data, today)
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                    if (pid == null) PersonAvatar(vm.member(p.data.memberId), 30.dp, o.images)
                                    Text(" ${p.data.emoji} ${p.data.title}", fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    if (DayPlans.complete(p.data, today)) Text("🎉", fontSize = 26.sp)
                                }
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 4.dp)) {
                                    p.data.steps.forEach { s ->
                                        val ok = s.id in done
                                        Surface(
                                            onClick = { if (canCheck && !preview) { Haptics.tap(context); avm.toggleStep(p, s.id) } },
                                            enabled = canCheck, shape = RoundedCornerShape(16.dp),
                                            color = if (ok) Color(0xFF2E7D32).copy(alpha = 0.25f) else LocalContentColor.current.copy(alpha = 0.08f),
                                        ) {
                                            Column(Modifier.padding(10.dp).widthIn(min = 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(if (ok) "✅" else s.emoji, fontSize = 40.sp)
                                                Text(s.text, fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 120.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> InfoApps.moduleOf(key)?.let { mod ->
                            val data = InfoApps.build(mod, appInput ?: InfoAppInput(), today, now, ZoneId.systemDefault(), max)
                            val open = if (!preview && onOpen != null) infoAppRoute(mod) else null
                            InfoCard(data.icon + " " + data.title, style, size.then(if (open != null) Modifier.clickable { onOpen?.invoke(open) } else Modifier), fixed) {
                                InfoAppContent(data, o, open != null, preview) { id, on ->
                                    Haptics.tap(context)
                                    val done: (Boolean) -> Unit = { ok -> if (ok) Haptics.success(context) else Haptics.error(context) }
                                    if (id.startsWith("scene:")) avm.runScene(id.removePrefix("scene:"), done) else avm.switch(id, on, done)
                                }
                            }
                        }
                    }
                    }
                }
                },
            ) { measurables, constraints ->
                val gapPx = gap.roundToPx()
                val rowPx = cfg.rowHeight.dp.roundToPx()
                val totalW = constraints.maxWidth
                val colWpx = (totalW - gapPx * (cols - 1)).toFloat() / cols
                fun widthOf(w: Int) = (colWpx * w + gapPx * (w - 1)).toInt()
                fun xOf(col: Int) = (colWpx * col + gapPx * col).toInt()
                val keys = measurables.map { it.layoutId as String }
                val sizes = measurables.mapIndexed { i, m ->
                    val o = cfg.card(keys[i])
                    val w = o.width.coerceIn(1, cols)
                    val h = when {
                        o.height > 0 -> o.height
                        keys[i] == "map" -> 2
                        else -> {
                            val ih = runCatching { m.maxIntrinsicHeight(widthOf(w)) }.getOrDefault(rowPx)
                            ((ih + gapPx + rowPx + gapPx - 1) / (rowPx + gapPx)).coerceIn(1, 8)
                        }
                    }
                    w to h
                }
                val cells = InfoGridPacker.pack(cols, sizes)
                val rows = InfoGridPacker.rows(cells, sizes)
                val placeables = measurables.mapIndexed { i, m ->
                    val (w, h) = sizes[i]
                    m.measure(Constraints.fixed(widthOf(w), rowPx * h + gapPx * (h - 1)))
                }
                layout(totalW, if (rows == 0) 0 else rows * rowPx + (rows - 1) * gapPx) {
                    placeables.forEachIndexed { i, pl -> pl.place(xOf(cells[i].col), cells[i].row * (rowPx + gapPx)) }
                }
            }
            if (cards.isEmpty()) Muted("Für diesen Infoscreen ist noch nichts ausgewählt. Ein Elternteil richtet ihn unter Mehr → Infoscreens ein.")
        }
    }
}

@Composable
private fun AddShoppingDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Was fehlt?") },
        text = { OutlinedTextField(name, { name = it.take(80) }, singleLine = true, placeholder = { Text("z. B. Milch") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name.trim()) }) { Text("Auf die Liste") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Profilbild (oder nur der Anfangsbuchstabe, wenn Bilder für diese Karte aus sind). */
@Composable
private fun PersonAvatar(m: MemberDto?, size: Dp, images: Boolean) =
    Avatar(m?.name ?: "?", m?.color ?: "#9CA3AF", size, mediaId = if (images) m?.avatarMediaId else null)

/** Kartenfarbe und Deckkraft aus der Vorgabe. */
private class InfoCardStyle(cfg: InfoscreenConfig) {
    val custom: Color? = cfg.cardColor?.let { Color(it) }
    val alpha = cfg.cardAlpha
}

@Composable
private fun InfoCard(title: String, style: InfoCardStyle, modifier: Modifier, fixed: Boolean, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val base = style.custom ?: MaterialTheme.colorScheme.surface
    val fg = if (style.custom != null) (if (style.custom.luminance() > 0.45f) Color(0xFF1B1B1B) else Color.White) else MaterialTheme.colorScheme.onSurface
    Card(modifier, colors = CardDefaults.cardColors(containerColor = base.copy(alpha = style.alpha), contentColor = fg)) {
        Column(
            Modifier.padding(18.dp).then(if (fixed && scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun Muted(text: String) = Text(text, fontSize = 18.sp, color = LocalContentColor.current.copy(alpha = 0.7f))

@Composable
private fun EventLine(e: EventData, vm: FamilyViewModel, showDay: Boolean, avatars: Boolean) {
    val start = e.start.local()
    val time = if (e.allDay) "ganztags" else start.format(timeFmt)
    val day = if (showDay) start.format(DateTimeFormatter.ofPattern("EE d.M. ", DE)) else ""
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text("$day$time", fontSize = 17.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.widthIn(min = if (showDay) 130.dp else 80.dp))
        Text(e.title, fontSize = 19.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            textDecoration = TextDecoration.None)
        Row { e.memberIds.take(3).forEach { id -> Box(Modifier.padding(start = 2.dp)) { PersonAvatar(vm.member(id), 26.dp, avatars) } } }
    }
}

/** Daten der Bereichs-Kacheln sammeln (nur wenn mindestens eine sichtbar ist). Smart-Home alle 30 Sekunden neu. */
@Composable
private fun rememberInfoAppInput(avm: InfoAppsViewModel, members: List<MemberDto>, pid: String?, smartHome: Boolean, wastePlace: String?): InfoAppInput {
    val countdowns by avm.countdowns.collectAsStateWithLifecycle()
    val birthdayPeople by avm.birthdayPeople.collectAsStateWithLifecycle()
    val trips by avm.trips.collectAsStateWithLifecycle()
    val rides by avm.rides.collectAsStateWithLifecycle()
    val wishes by avm.wishes.collectAsStateWithLifecycle()
    val pickups by avm.pickups.collectAsStateWithLifecycle()
    val wasteSettings by avm.wasteSettings.collectAsStateWithLifecycle()
    val polls by avm.polls.collectAsStateWithLifecycle()
    val memories by avm.memories.collectAsStateWithLifecycle()
    val sizes by avm.sizes.collectAsStateWithLifecycle()
    val emergency by avm.emergency.collectAsStateWithLifecycle()
    val medications by avm.medications.collectAsStateWithLifecycle()
    val photos by avm.photos.collectAsStateWithLifecycle()
    val smart by avm.smart.collectAsStateWithLifecycle()
    val scenes by avm.scenes.collectAsStateWithLifecycle()
    val pantry by avm.pantry.collectAsStateWithLifecycle()
    val stops by avm.stops.collectAsStateWithLifecycle()
    if (smartHome) LaunchedEffect(Unit) { while (true) { avm.loadSmart(); delay(30_000) } }
    return InfoAppInput(
        members = members, countdowns = countdowns.map { it.data }, birthdayPeople = birthdayPeople.map { it.data },
        trips = trips.map { it.data }, rides = rides.map { it.data }, wishes = wishes.map { it.data },
        pickups = pickups.map { it.data }, wasteSettings = wasteSettings.firstOrNull()?.data,
        polls = polls.sortedBy { it.updatedAt }.map { it.data }, memories = memories.map { it.data }, sizes = sizes.map { it.data },
        emergency = emergency.map { it.data }, medications = medications.map { it.data },
        photos = photos.sortedByDescending { it.data.takenAt ?: it.updatedAt }.map { it.data },
        smart = if (smartHome) smart else null, forMemberId = pid,
        scenes = scenes.map { it.id to it.data }, pantry = pantry.map { it.data }, stops = stops.map { it.data }, wastePlace = wastePlace,
    )
}

/** Inhalt einer Bereichs-Kachel: Zeilen mit Symbol, Text und Zusatz; Galerie als Bilder; Smart-Home mit Schaltern. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoAppContent(data: InfoAppCard, o: InfoCardOptions, canOpen: Boolean, preview: Boolean, onSwitch: (String, Boolean) -> Unit) {
    if (data.lines.isEmpty()) {
        if (data.empty.isNotBlank()) Muted(data.empty)
        if (canOpen) Muted("Zum Öffnen antippen")
        return
    }
    if (data.module == Module.GALLERY) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.lines.forEach { l -> l.mediaId?.let { ServerImage(it, thumb = true, modifier = Modifier.size(110.dp).clip(RoundedCornerShape(12.dp))) } }
        }
        return
    }
    data.lines.forEach { l ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            when {
                l.color != null -> Icon(Icons.Default.Delete, null, tint = Color(l.color!!), modifier = Modifier.size(32.dp))
                l.mediaId != null && o.images -> ServerImage(l.mediaId!!, thumb = true, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
                else -> Text(l.icon, fontSize = 26.sp)
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                if (l.text.isNotBlank()) Text(l.text, fontSize = 19.sp, fontWeight = if (l.highlight) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                l.detail?.let { Text(it, fontSize = 15.sp, color = LocalContentColor.current.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            val id = l.id
            if (id != null && id.startsWith("scene:")) {
                if (o.interact) FilledTonalButton(onClick = { if (!preview) onSwitch(id, true) }) { Text("Start", fontSize = 16.sp) }
            } else if (id != null && l.on != null) {
                if (l.canSwitch && o.interact) Switch(l.on!!, { v -> if (!preview) onSwitch(id, v) })
                else Text(if (l.on == true) "an" else "aus", fontSize = 16.sp)
            }
        }
    }
}
