package de.reuschlerit.familyplaner.ui.screens

import de.reuschlerit.familyplaner.ui.theme.styleOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.navigateTab
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val DE: Locale = Locale.GERMANY
val zone: ZoneId get() = ZoneId.systemDefault()
fun Long.toLocalDateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), zone)
fun LocalDateTime.toMillis(): Long = atZone(zone).toInstant().toEpochMilli()
val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", DE)
val dayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d. MMMM", DE)

private fun EventData.spans(day: LocalDate, s0: Long, e0: Long): Boolean {
    val s = s0.toLocalDateTime().toLocalDate()
    val e = (if (e0 > s0) e0 - 1 else e0).toLocalDateTime().toLocalDate()
    return !day.isBefore(s) && !day.isAfter(e)
}

/** Alle Vorkommen (auch wiederholter Termine) im Zeitraum, als verschobene Kopien zur Anzeige. */
fun List<Item<EventData>>.expand(from: LocalDate, toExclusive: LocalDate): List<Item<EventData>> {
    val f = from.atStartOfDay().toMillis()
    val t = toExclusive.atStartOfDay().toMillis()
    return flatMap { item ->
        val ev = item.data
        val duration = ev.end - ev.start
        Recurrences.occurrences(ev.start, ev.end, Recurrences.parse(ev.recurrence), ev.recurrenceUntil, f, t, zone)
            .map { st -> if (st == ev.start) item else item.copy(data = ev.copy(start = st, end = st + duration)) }
    }
}

/** Vorkommen an einem Tag (mehrtägige Termine eingeschlossen). */
fun List<Item<EventData>>.onDay(day: LocalDate): List<Item<EventData>> =
    expand(day.minusDays(31), day.plusDays(1)).filter { it.data.spans(day, it.data.start, it.data.end) }
        .sortedWith(compareBy({ !it.data.allDay }, { it.data.start }))

fun EventData.occursOn(day: LocalDate): Boolean = listOf(Item("", "", this, 0, false)).onDay(day).isNotEmpty()

fun Recurrence?.label(): String = when (this) {
    null -> "Keine"
    Recurrence.DAILY -> "Täglich"
    Recurrence.WEEKLY -> "Wöchentlich"
    Recurrence.BIWEEKLY -> "Alle 2 Wochen"
    Recurrence.MONTHLY -> "Monatlich"
    Recurrence.YEARLY -> "Jährlich"
}

fun EventData.timeLabel(): String =
    if (allDay) "Ganztägig" else "${start.toLocalDateTime().format(timeFmt)} – ${end.toLocalDateTime().format(timeFmt)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScaffold(title: String, nav: NavHostController, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, /** false = ohne Kopfzeile (Spiele im Vollbild). */ bar: Boolean = true, content: @Composable (PaddingValues) -> Unit) {
    val bgActive = de.reuschlerit.familyplaner.ui.theme.LocalBackgroundActive.current
    Scaffold(
        containerColor = if (bgActive) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            if (bar) TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (bgActive) MaterialTheme.colorScheme.background.copy(alpha = 0.72f) else MaterialTheme.colorScheme.background,
                    scrolledContainerColor = if (bgActive) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f) else MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    if (nav.previousBackStackEntry != null) IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
                actions = actions,
            )
        },
        floatingActionButton = fab,
        contentWindowInsets = WindowInsets(0),
        content = content,
    )
}

// ====================== Heute ======================

@Composable
fun HomeScreen(vm: FamilyViewModel, nav: NavHostController) {
    val me by vm.me.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val shopping by vm.shopping.collectAsStateWithLifecycle()
    val requests by vm.joinRequests.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val hour = LocalTime.now().hour
    val greeting = when (hour) { in 5..10 -> "Guten Morgen"; in 11..17 -> "Hallo"; else -> "Guten Abend" }

    val todayEvents = events.onDay(today)
    val pinsAll by vm.pins.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val weatherError by vm.weatherError.collectAsStateWithLifecycle()
    val myTasks = tasks.filter { it.data.doneAt == null && (vm.isParent || it.data.assigneeId == vm.myId) }.sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
    val openShopping = shopping.count { !it.data.checked }

    val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
    // Von den Eltern festgelegte „Heute“-Ansicht (nur für Kinder und Gäste)
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val layout = if (vm.isParent) null else layouts.firstOrNull { it.data.memberId == me?.member?.id }?.data
    val ownTiles = layout == null || (!layout.locked && design.tileOrder.isNotEmpty())
    val tileOrder = if (ownTiles) design.tileOrder else layout!!.order
    val hiddenTiles = if (ownTiles) design.hiddenTiles else layout!!.hidden.toSet()
    val hiddenWidgets = layout?.hiddenWidgets.orEmpty()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val unread by vm.unreadNotifications.collectAsStateWithLifecycle()
    val chatUnread = chats.sumOf { it.unread }
    val now = System.currentTimeMillis()
    val pins = pinsAll.filter { it.data.pinned && (it.data.expiresAt ?: Long.MAX_VALUE) > now }
    val nextEvent = remember(events) { events.expand(today, today.plusDays(30)).filter { it.data.end > now }.minByOrNull { it.data.start } }

    // Kurzinfo für kompakte Kacheln
    val subtitles = buildMap {
        put("calendar", (if (todayEvents.isEmpty()) "Heute keine Termine" else "Heute ${todayEvents.size} Termin(e)") +
            (nextEvent?.let { "\nNächster: ${it.data.title}" } ?: ""))
        put("tasks", if (myTasks.isEmpty()) "Alles erledigt 🎉" else "${myTasks.size} offen")
        put("shopping", if (openShopping == 0) "Liste ist leer" else "$openShopping Artikel offen")
        put("chat", if (chatUnread == 0) "Keine neuen Nachrichten" else "$chatUnread ungelesen")
        if (pins.isNotEmpty()) put("pinboard", "${pins.size} angeheftet")
    }
    // Inhalt für Kacheln „mit Inhalt“
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val content: Map<String, @Composable ColumnScope.() -> Unit> = mapOf(
        "calendar" to {
            if (todayEvents.isEmpty()) Text("Heute keine Termine", color = muted)
            todayEvents.take(5).forEach { ev -> EventRow(ev, vm) { nav.navigate("event/${ev.id}") } }
            if (todayEvents.isEmpty() && nextEvent != null) {
                Text("Als Nächstes · " + nextEvent.data.start.toLocalDateTime().format(DateTimeFormatter.ofPattern("EE d. MMM", DE)),
                    style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.padding(top = 8.dp))
                EventRow(nextEvent, vm) { nav.navigate("event/${nextEvent.id}") }
            }
        },
        "tasks" to {
            if (myTasks.isEmpty()) Text("Alles erledigt 🎉", color = muted)
            myTasks.take(4).forEach { TaskRow(it, vm) }
            if (myTasks.size > 4) Text("+ ${myTasks.size - 4} weitere", color = muted, style = MaterialTheme.typography.bodySmall)
        },
        "shopping" to {
            val open = shopping.filter { !it.data.checked }
            if (open.isEmpty()) Text("Die Liste ist leer.", color = muted)
            open.take(6).forEach { Text("• " + listOfNotNull(it.data.quantity, it.data.name).joinToString(" "), Modifier.padding(vertical = 1.dp)) }
            if (open.size > 6) Text("+ ${open.size - 6} weitere", color = muted, style = MaterialTheme.typography.bodySmall)
        },
        "pinboard" to {
            if (pins.isEmpty()) Text("Nichts angeheftet.", color = muted)
            pins.take(2).forEach { Text(it.data.text.ifBlank { "📷 Foto" }, maxLines = 2, modifier = Modifier.padding(vertical = 2.dp)) }
        },
        "chat" to {
            val recent = chats.filter { it.last != null }.sortedByDescending { it.last!!.updatedAt }.take(3)
            if (recent.isEmpty()) Text("Noch keine Nachrichten.", color = muted)
            recent.forEach { c ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.title, fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, modifier = Modifier.widthIn(max = 120.dp))
                    Text("  " + (c.last!!.data.text.ifBlank { "📎 Anhang" }), color = muted, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (c.unread > 0) Badge { Text("${c.unread}") }
                }
            }
        },
        "countdowns" to { de.reuschlerit.familyplaner.ui.phase3.CountdownHomeCard(nav, bare = true) },
        "meals" to { de.reuschlerit.familyplaner.ui.modules.MealsTileContent() },
        "rides" to { de.reuschlerit.familyplaner.ui.modules.RidesTileContent() },
        "birthdays" to { de.reuschlerit.familyplaner.ui.modules.BirthdaysTileContent() },
    )

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            de.reuschlerit.familyplaner.ui.home.HomeHeader(
                greeting = greeting, name = me?.member?.name ?: "", dateText = today.format(dayFmt),
                me = me?.member, members = members, unread = unread,
                onBell = { nav.navigate("notifications") }, onAvatar = { nav.navigate("profile") }, onRefresh = { vm.refresh() }, onSearch = { nav.navigate("search") },
                weatherSlot = weather?.takeIf { design.showWeather && design.weatherPlace == de.reuschlerit.familyplaner.ui.theme.WeatherPlace.HEADER }
                    ?.let { w -> { de.reuschlerit.familyplaner.ui.home.HeaderWeather(w, design, if (vm.canSee(Module.WEATHER)) ({ nav.navigate("weather") }) else null) } },
            )
        }
        item { de.reuschlerit.familyplaner.ui.components.PushMissingBanner() }
        item { de.reuschlerit.familyplaner.update.AppUpdateCard(vm.updater) }
        if ("status" !in hiddenWidgets) item { de.reuschlerit.familyplaner.ui.automation.QuickStatusRow(vm, members, me?.member) }
        // Kinder sehen ihr Level direkt auf der Startseite (Eltern über die Kachel „Level & Sticker“).
        if (me?.member?.role == Role.CHILD && "level" !in hiddenWidgets) item { de.reuschlerit.familyplaner.level.LevelHomeCard(nav) }
        if ("weather" !in hiddenWidgets && design.showWeather && (design.weatherPlace == de.reuschlerit.familyplaner.ui.theme.WeatherPlace.TILE || weather == null)) item {
            de.reuschlerit.familyplaner.ui.home.WeatherSkyCard(
                weather, design,
                onSetPlace = if (weather == null && weatherError != null && vm.isParent) ({ nav.navigate("family") }) else null,
                onOpen = if (vm.canSee(Module.WEATHER)) ({ nav.navigate("weather") }) else null,
            )
        }
        status?.let { item { AssistChip(onClick = { vm.refresh() }, label = { Text(it) }, leadingIcon = { Icon(Icons.Default.CloudOff, null) }) } }
        if (vm.isParent && requests.isNotEmpty()) item {
            FpCard(onClick = { nav.navigate("requests") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PersonAdd, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Text("${requests.size} Beitrittsanfrage(n) warten auf dich", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            val catalog = de.reuschlerit.familyplaner.ui.home.ModuleCatalog
            // Bei einer Eltern-Vorgabe gilt genau deren Reihenfolge (nicht nach Thema gruppiert).
            val grouped = design.groupTiles && ownTiles
            val mods = catalog.arrange(catalog.visible({ vm.canSee(it) }, vm.isParent), tileOrder, grouped)
                .filter { it.key !in hiddenTiles }
            de.reuschlerit.familyplaner.ui.home.ModuleSections(
                mods, { k -> design.styleOf(k) }, subtitles, mapOf("chat" to chatUnread),
                grouped = grouped, iconColumns = design.iconColumns, content = content,
            ) { m -> if (m.tab) nav.navigateTab(m.route) else nav.navigate(m.route) }
            if (layout?.locked != true) TextButton(onClick = { nav.navigate("tiles-edit") }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Icon(Icons.Default.Dashboard, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Kacheln anordnen und Darstellung wählen")
            }
        }
    }
}

// ====================== Wetter (Abschnitt 3.2) ======================

internal fun weatherEmoji(code: Int) = when (code) {
    0 -> "☀️"; 1, 2 -> "🌤️"; 3 -> "☁️"; 45, 48 -> "🌫️"
    in 51..67, in 80..82 -> "🌧️"; in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌡️"
}

@Composable
fun WeatherCard(w: WeatherResponse?, error: String?, canSetPlace: Boolean, onSetPlace: () -> Unit) {
    if (w == null) {
        if (error != null && canSetPlace) FpCard(onClick = onSetPlace) {
            Text("🌤️ Wetter", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Wohnort festlegen, um hier das Wetter und einen Kleidungstipp zu sehen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(weatherEmoji(w.currentCode), style = MaterialTheme.typography.displaySmall)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("${w.currentTemp.roundToInt()}° · ${w.description}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(w.placeName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            w.days.firstOrNull()?.let { Text("${it.minTemp.roundToInt()}° / ${it.maxTemp.roundToInt()}°", style = MaterialTheme.typography.labelLarge) }
        }
        Text("👕 " + w.tip, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            w.days.drop(1).take(6).forEach { d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(runCatching { LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EE", DE)).take(2) }.getOrDefault(""), style = MaterialTheme.typography.labelSmall)
                    Text(weatherEmoji(d.code))
                    Text("${d.maxTemp.roundToInt()}°", style = MaterialTheme.typography.labelSmall)
                    if (d.rainProbability >= 30) Text("${d.rainProbability}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun EventRow(item: Item<EventData>, vm: FamilyViewModel, onClick: (() -> Unit)? = null) {
    val ev = item.data
    val owner = vm.member(item.ownerId)
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val who = ev.memberIds.mapNotNull { vm.member(it) }.ifEmpty { listOfNotNull(owner) }
        Box(Modifier.width(44.dp)) { who.firstOrNull()?.let { MemberAvatar(it, 36.dp) } }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                ev.title,
                fontWeight = FontWeight.Medium,
                color = if (ev.busyOnly) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                listOfNotNull(ev.timeLabel(), ev.location).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (vm.isParent && ev.childVisibility != ChildVisibility.FULL) {
            Icon(
                if (ev.childVisibility == ChildVisibility.HIDDEN) Icons.Default.VisibilityOff else Icons.Default.Lock,
                contentDescription = "Für Kinder eingeschränkt",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        if (ev.recurrence != null) Icon(Icons.Default.Repeat, "Wiederholt sich", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ev.sourceId?.startsWith("device:") == true) Icon(Icons.Default.PhoneAndroid, "Aus dem Handy-Kalender", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (item.pending) Icon(Icons.Default.CloudUpload, "Wird übertragen", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ====================== Aufgaben ======================

@Composable
fun TaskRow(item: Item<TaskData>, vm: FamilyViewModel) {
    val t = item.data
    val assignee = vm.member(t.assigneeId)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = t.doneAt != null, onCheckedChange = { vm.toggleTask(item) }, enabled = vm.canToggleTask(item))
        Column(Modifier.weight(1f)) {
            Text(t.title, textDecoration = if (t.doneAt != null) TextDecoration.LineThrough else null)
            val due = t.dueAt?.toLocalDateTime()?.toLocalDate()?.format(DateTimeFormatter.ofPattern("EE d.M.", DE))
            val meta = listOfNotNull(
                due?.let { "bis $it" },
                Recurrences.parse(t.recurrence)?.let { "🔁 " + it.label() },
                t.rotation.takeIf { it.size > 1 }?.let { "reihum" },
                t.points.takeIf { it > 0 }?.let { "⭐ $it" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        assignee?.let { MemberAvatar(it, 30.dp) }
    }
}

@Composable
fun TasksScreen(vm: FamilyViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var onlyMine by rememberSaveable { mutableStateOf(!vm.isParent) }
    var editing by remember { mutableStateOf<Item<TaskData>?>(null) }
    var creating by remember { mutableStateOf(false) }

    val visible = tasks.filter { !onlyMine || it.data.assigneeId == vm.myId }
    val open = visible.filter { it.data.doneAt == null }.sortedBy { it.data.dueAt ?: Long.MAX_VALUE }
    val done = visible.filter { it.data.doneAt != null }.sortedByDescending { it.data.doneAt }

    SubScaffold(
        "Aufgaben", nav,
        fab = { if (vm.canWrite(Module.TASKS)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neue Aufgabe") } },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = onlyMine, onClick = { onlyMine = true }, label = { Text("Meine") })
                    FilterChip(selected = !onlyMine, onClick = { onlyMine = false }, label = { Text("Alle") })
                }
                // Punkte-Übersicht (Belohnungen)
                val points = members.filter { it.role == Role.CHILD }.map { m ->
                    m to tasks.filter { it.data.assigneeId == m.id && it.data.doneAt != null }.sumOf { it.data.points }
                }
                if (points.isNotEmpty()) Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    points.forEach { (m, p) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            MemberAvatar(m, 40.dp)
                            Text("⭐ $p", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            if (open.isEmpty()) item { EmptyHint("Keine offenen Aufgaben") }
            items(open, key = { it.id }) { t ->
                Box(Modifier.clickable(enabled = vm.canWrite(Module.TASKS)) { editing = t }) { TaskRow(t, vm) }
            }
            if (done.isNotEmpty()) {
                item { SectionTitle("Erledigt") }
                items(done.take(30), key = { it.id }) { t -> TaskRow(t, vm) }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (creating || editing != null) {
        TaskDialog(
            initial = editing,
            members = members,
            onDismiss = { creating = false; editing = null },
            onSave = { data -> vm.saveTask(editing?.id, data); creating = false; editing = null },
            onDelete = editing?.let { e -> { vm.delete(e.id); editing = null } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskDialog(initial: Item<TaskData>?, members: List<MemberDto>, onDismiss: () -> Unit, onSave: (TaskData) -> Unit, onDelete: (() -> Unit)?) {
    var title by remember { mutableStateOf(initial?.data?.title ?: "") }
    var assignee by remember { mutableStateOf(initial?.data?.assigneeId) }
    var points by remember { mutableStateOf(initial?.data?.points?.toString() ?: "0") }
    var due by remember { mutableStateOf(initial?.data?.dueAt) }
    var recurrence by remember { mutableStateOf(Recurrences.parse(initial?.data?.recurrence)) }
    var rotation by remember { mutableStateOf(initial?.data?.rotation ?: emptyList()) }
    var expanded by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var icon by remember { mutableStateOf(initial?.data?.icon) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Neue Aufgabe" else "Aufgabe bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Was ist zu tun?") }, singleLine = true)
                Text("Bild (für Kinder): " + (icon ?: TaskIcons.guess(title)), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TaskIcons.all.forEach { e ->
                        Text(e, fontSize = 24.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (icon == e) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { icon = if (icon == e) null else e }.padding(4.dp))
                    }
                }
                ExposedDropdownMenuBox(expanded, { expanded = it }) {
                    OutlinedTextField(
                        members.firstOrNull { it.id == assignee }?.name ?: "Niemand",
                        {}, readOnly = true, label = { Text("Für") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        DropdownMenuItem(text = { Text("Niemand") }, onClick = { assignee = null; expanded = false })
                        members.forEach { m ->
                            DropdownMenuItem(text = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 28.dp) }, onClick = { assignee = m.id; expanded = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fällig", Modifier.weight(1f))
                    OutlinedButton(onClick = { pickDate = true }) {
                        Text(due?.toLocalDateTime()?.toLocalDate()?.format(DateTimeFormatter.ofPattern("EE, d. MMM", DE)) ?: "ohne Datum")
                    }
                    if (due != null) IconButton(onClick = { due = null }) { Icon(Icons.Default.Close, "Datum entfernen") }
                }
                Text("Wiederholen", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf<Recurrence?>(null) + Recurrence.entries).forEach { r ->
                        FilterChip(selected = recurrence == r, onClick = { recurrence = r }, label = { Text(r.label()) })
                    }
                }
                if (recurrence != null) {
                    Text("Reihum verteilen (Reihenfolge = Antippen)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.forEach { m ->
                            val pos = rotation.indexOf(m.id)
                            FilterChip(
                                selected = pos >= 0,
                                onClick = { rotation = if (pos >= 0) rotation - m.id else rotation + m.id },
                                label = { Text(if (pos >= 0) "${pos + 1}. ${m.name}" else m.name) },
                            )
                        }
                    }
                }
                OutlinedTextField(points, { points = it.filter(Char::isDigit).take(3) }, label = { Text("Punkte") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val rot = if (recurrence != null) rotation else emptyList()
                onSave(
                    (initial?.data ?: TaskData(title)).copy(
                        title = title.trim(),
                        assigneeId = assignee ?: rot.firstOrNull(),
                        points = points.toIntOrNull() ?: 0,
                        dueAt = due ?: if (recurrence != null) LocalDate.now().atTime(18, 0).toMillis() else null,
                        recurrence = recurrence?.name,
                        rotation = rot,
                        icon = icon,
                    ),
                )
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due?.toLocalDateTime()?.toLocalDate() ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { due = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().atTime(18, 0).toMillis() }
                    pickDate = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
}

// ====================== Einkaufsliste ======================

@Composable
fun ShoppingScreen(vm: FamilyViewModel, nav: NavHostController) {
    val items by vm.shopping.collectAsStateWithLifecycle()
    val stores by vm.stores.collectAsStateWithLifecycle()
    var storeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    val canWrite = vm.canWrite(Module.SHOPPING)
    // Laden-Filter: dieser Laden und alles ohne Laden-Angabe
    val open = items.filter { !it.data.checked && (storeFilter == null || it.data.store.isNullOrBlank() || it.data.store.equals(storeFilter, true)) }
        .sortedBy { it.data.name.lowercase() }
    val checked = items.filter { it.data.checked }
    // Ansicht je Gerät: nach Kategorien, einfache Liste oder Bilder (kindgerecht; Kinder dort nur abhaken)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val shopPrefs = remember { ctx.getSharedPreferences("shopping", android.content.Context.MODE_PRIVATE) }
    var mode by remember {
        mutableStateOf(shopPrefs.getString("mode", null) ?: if (!shopPrefs.getBoolean("grouped", true)) "list" else if (vm.isParent) "grouped" else "pictures")
    }
    var modeMenu by remember { mutableStateOf(false) }
    fun setMode(m: String) { mode = m; modeMenu = false; shopPrefs.edit().putString("mode", m).apply() }
    val pictures = mode == "pictures"
    // In der Bilder-Ansicht dürfen Kinder nur abhaken
    val canEdit = canWrite && (!pictures || vm.isParent)

    SubScaffold("Einkaufsliste", nav, actions = {
        if (canEdit && checked.isNotEmpty()) TextButton(onClick = { vm.clearCheckedShopping() }) { Text("Erledigte löschen", maxLines = 1) }
        IconButton(onClick = { modeMenu = true }) {
            Icon(when (mode) { "pictures" -> Icons.Default.GridView; "list" -> Icons.Default.ViewList; else -> Icons.Default.Category }, "Ansicht wählen")
        }
        DropdownMenu(modeMenu, { modeMenu = false }) {
            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Category, null) }, text = { Text("Nach Kategorien") }, onClick = { setMode("grouped") },
                trailingIcon = { if (mode == "grouped") Icon(Icons.Default.Check, null) })
            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Store, null) }, text = { Text("Nach Läden") }, onClick = { setMode("stores") },
                trailingIcon = { if (mode == "stores") Icon(Icons.Default.Check, null) })
            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.ViewList, null) }, text = { Text("Einfache Liste") }, onClick = { setMode("list") },
                trailingIcon = { if (mode == "list") Icon(Icons.Default.Check, null) })
            DropdownMenuItem(leadingIcon = { Icon(Icons.Default.GridView, null) }, text = { Text("Mit Bildern (für Kinder)") }, onClick = { setMode("pictures") },
                trailingIcon = { if (mode == "pictures") Icon(Icons.Default.Check, null) })
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (canEdit) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it }, placeholder = { Text("Artikel hinzufügen (z. B. Milch, Äpfel) …") }, singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.addShopping(text, storeFilter); text = "" }),
                )
                IconButton(onClick = { vm.addShopping(text, storeFilter); text = "" }) { Icon(Icons.Default.Add, "Hinzufügen") }
            }
            if (stores.isNotEmpty() && !pictures) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(storeFilter == null, { storeFilter = null }, label = { Text("Alle Läden") })
                stores.forEach { s -> FilterChip(storeFilter.equals(s, true), { storeFilter = s }, label = { Text("🛒 $s") }) }
            }
            if (pictures) {
                ShoppingPictureGrid(vm, open, checked, canCheck = canWrite || !vm.isParent)
                return@Column
            }
            val groups = open.groupBy { it.data.category ?: "Sonstiges" }
                .toSortedMap(compareBy { ShoppingCategories.all.indexOf(it).let { i -> if (i < 0) 99 else i } })
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp)) {
                if (items.isEmpty()) item { EmptyHint("Die Einkaufsliste ist leer") }
                if (mode == "grouped") groups.forEach { (category, list) ->
                    item(key = "c-$category") { SectionTitle(category) }
                    items(list, key = { it.id }) { item -> ShoppingRow(vm, item, canWrite, stores) }
                } else if (mode == "stores") open.groupBy { it.data.store?.trim()?.ifEmpty { null } ?: "Egal wo" }
                    .toSortedMap(compareBy { if (it == "Egal wo") "~" else it.lowercase() }).forEach { (store, list) ->
                        item(key = "s-$store") { SectionTitle(if (store == "Egal wo") store else "🛒 $store") }
                        // im Laden nach Gängen (Kategorien) sortiert
                        items(list.sortedBy { ShoppingCategories.all.indexOf(it.data.category ?: "Sonstiges").let { i -> if (i < 0) 99 else i } }, key = { it.id }) { item ->
                            ShoppingRow(vm, item, canWrite, stores, showStore = false)
                        }
                    }
                else items(open, key = { it.id }) { item -> ShoppingRow(vm, item, canWrite, stores) }
                if (checked.isNotEmpty()) {
                    item(key = "c-done") { SectionTitle("Im Wagen") }
                    items(checked, key = { it.id }) { item -> ShoppingRow(vm, item, canWrite, stores) }
                }
            }
        }
    }
}

/** Kindgerechte Einkaufsliste: große Kacheln mit Bildchen; antippen = in den Wagen gelegt (und wieder zurück). */
@Composable
private fun ShoppingPictureGrid(vm: FamilyViewModel, open: List<Item<ShoppingItemData>>, checked: List<Item<ShoppingItemData>>, canCheck: Boolean) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (open.isEmpty() && checked.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { EmptyHint("Die Einkaufsliste ist leer 🎉") }
        if (open.isEmpty() && checked.isNotEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Text("Alles im Wagen! 🎉", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
        }
        items(open.size, key = { open[it].id }) { i -> ShoppingPictureTile(vm, open[i], canCheck) }
        if (checked.isNotEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { SectionTitle("Schon im Wagen 🛒") }
        items(checked.size, key = { checked[it].id }) { i -> ShoppingPictureTile(vm, checked[i], canCheck) }
    }
}

@Composable
private fun ShoppingPictureTile(vm: FamilyViewModel, item: Item<ShoppingItemData>, canCheck: Boolean) {
    val done = item.data.checked
    Surface(
        onClick = { if (canCheck) vm.toggleShopping(item) },
        enabled = canCheck,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = if (done) Color(0xFFE8F5E9) else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(2.dp, if (done) Color(0xFF66BB6A) else MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (done) 0.dp else 2.dp,
    ) {
        Box(Modifier.fillMaxWidth().padding(12.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ShoppingEmoji.forItem(item.data.name, item.data.category), fontSize = 56.sp, modifier = Modifier.alpha(if (done) 0.45f else 1f))
                Text(
                    item.data.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                item.data.quantity?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (done) Icon(Icons.Default.CheckCircle, "Im Wagen", tint = Color(0xFF2E7D32), modifier = Modifier.align(Alignment.TopEnd).size(30.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ShoppingRow(vm: FamilyViewModel, item: Item<ShoppingItemData>, canWrite: Boolean, stores: List<String> = emptyList(), showStore: Boolean = true) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(enabled = canWrite, onClick = { vm.toggleShopping(item) }, onLongClick = { menu = true })
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(item.data.checked, { vm.toggleShopping(item) }, enabled = canWrite)
            Text(
                item.data.name,
                textDecoration = if (item.data.checked) TextDecoration.LineThrough else null,
                color = if (item.data.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (showStore) item.data.store?.takeIf { it.isNotBlank() }?.let {
                Text("  · $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            Text("Laden", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            DropdownMenuItem(text = { Text("Egal wo") }, onClick = { vm.setShoppingStore(item, null); menu = false },
                trailingIcon = { if (item.data.store.isNullOrBlank()) Icon(Icons.Default.Check, null) })
            stores.forEach { s ->
                DropdownMenuItem(text = { Text(s) }, onClick = { vm.setShoppingStore(item, s); menu = false },
                    trailingIcon = { if (item.data.store.equals(s, true)) Icon(Icons.Default.Check, null) })
            }
            HorizontalDivider()
            Text("Kategorie ändern", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            ShoppingCategories.all.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { vm.setShoppingCategory(item, c); menu = false })
            }
        }
    }
}
