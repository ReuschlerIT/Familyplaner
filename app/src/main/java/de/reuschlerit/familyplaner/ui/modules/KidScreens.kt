package de.reuschlerit.familyplaner.ui.modules

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.map.MapViewModel
import de.reuschlerit.familyplaner.sos.KidSosButton
import de.reuschlerit.familyplaner.sos.SosAlarm
import de.reuschlerit.familyplaner.sos.SosCall
import de.reuschlerit.familyplaner.sos.SosCallPopup
import de.reuschlerit.familyplaner.sos.AlarmPinDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

/** Große Kachel mit Überschrift und Vorlese-Knopf. */
@Composable
private fun KidTile(title: String, speakText: String, vm: ModulesViewModel, color: Color, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = color, shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF263238), modifier = Modifier.weight(1f))
                SpeakButton(speakText, vm, 48.dp)
            }
            content()
        }
    }
}

/**
 * Startseite im Kinder-Modus (Abschnitt 3.x 💡): große Bildkacheln, Vorlesen, großer SOS-Knopf.
 * Einstellungen sind gesperrt (nur Eltern können den Modus abschalten).
 */
@Composable
fun KidHomeScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel(), mapVm: MapViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val rides by vm.rides.collectAsStateWithLifecycle()
    val timetables by vm.timetables.collectAsStateWithLifecycle()
    val changes by vm.timetableChanges.collectAsStateWithLifecycle()
    val myId = me?.member?.id
    var locations by remember { mutableStateOf<List<MemberLocation>>(emptyList()) }
    var reward by remember { mutableStateOf(false) }
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Für den Notruf per langem SOS-Druck: Anruf-Erlaubnis einmal vorab erfragen, nicht erst im Ernstfall.
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (!SosCall.hasCallPermission(context)) callPermission.launch(android.Manifest.permission.CALL_PHONE) }
    LaunchedEffect(Unit) { if (vm.canSee(Module.MAP)) while (true) { locations = vm.latestLocations(); delay(60_000) } }

    val today = LocalDate.now()
    val myTasks = tasks.filter { it.data.assigneeId == myId && (it.data.doneAt == null || it.data.doneAt!!.toLocalDateTime().toLocalDate() == today) }
        .sortedBy { it.data.doneAt != null }
    val myRides = rides.filter { !it.data.weekly && !it.data.cancelled && myId in it.data.childIds && it.data.at.toLocalDateTime().toLocalDate() == today }.sortedBy { it.data.at }
    val lessons = timetables.firstOrNull { it.data.memberId == myId }?.data?.let { Timetables.lessonsOn(it, changes.map { c -> c.data }, today) }.orEmpty()
    val parents = members.filter { it.role == Role.PARENT }
    // Von den Eltern festgelegte Reihenfolge und Auswahl der Karten (SOS bleibt immer)
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val layout = layouts.firstOrNull { it.data.memberId == myId }?.data

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(me?.member, 64.dp)
                    Text("Hallo ${me?.member?.name ?: ""}!", fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    SpeakButton("Hallo ${me?.member?.name ?: ""}! Heute ist ${today.format(dayFmt)}.", vm, 52.dp)
                }
            }
            item { de.reuschlerit.familyplaner.ui.components.PushMissingBanner() }
            item { de.reuschlerit.familyplaner.update.AppUpdateCard(vm.updater) }
            HomeLayouts.kidCards(layout).forEach { card ->
                when (card) {
                    "level" -> {
                    item { de.reuschlerit.familyplaner.level.LevelHomeCard(nav) }
                    }
                    "stickers" -> {
                    item {
                        Button(onClick = { nav.navigate("stickers") }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                            Text("📒  Mein Stickeralbum", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    }
                    "meal" -> {
                    if (vm.canSee(Module.MEALS)) item { TodayMealCard(vm, onClick = { nav.navigate("meals") }, big = true) }
                    }
                    "countdown" -> {
                    item { de.reuschlerit.familyplaner.ui.phase3.CountdownHomeCard(nav, big = true) }
                    }
                    "tasks" -> {
                    if (vm.canSee(Module.TASKS)) item {
                        val open = myTasks.count { it.data.doneAt == null }
                        KidTile("Meine Aufgaben", if (open == 0) "Alles erledigt. Super!" else "Du hast noch $open Aufgaben: " + myTasks.filter { it.data.doneAt == null }.joinToString(", ") { it.data.title },
                            vm, Color(0xFFFFF3E0)) {
                            if (myTasks.isEmpty()) Text("Heute nichts zu tun 🎉", fontSize = 20.sp)
                            myTasks.forEach { t -> KidTaskRow(t) { vm.toggleTask(t); if (t.data.doneAt == null) { reward = true; vm.speak("Super gemacht!") } } }
                        }
                    }
                    }
                    "rides" -> {
                    if (vm.canSee(Module.RIDES) && myRides.isNotEmpty()) item {
                        val text = myRides.joinToString(". ") { r ->
                            val who = vm.member(r.data.driverId)?.name ?: "Noch niemand"
                            "$who ${if (r.data.direction == RideDirection.BACK) "holt dich" else "fährt dich"} um ${r.data.at.toLocalDateTime().format(timeFmt)} Uhr" +
                                if (r.data.direction == RideDirection.BACK) " ab" else " zu ${r.data.destination}"
                        }
                        KidTile("Wer holt mich ab?", text, vm, Color(0xFFE3F2FD), onClick = { nav.navigate("rides") }) {
                            myRides.forEach { r ->
                                val driver = vm.member(r.data.driverId)
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                    if (driver != null) MemberAvatar(driver, 56.dp) else Text("❓", fontSize = 40.sp)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(r.data.at.toLocalDateTime().format(timeFmt) + " Uhr", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                        Text((driver?.name ?: "Noch offen") + " · " + r.data.destination, fontSize = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                    }
                    "where" -> {
                    if (vm.canSee(Module.MAP) && parents.isNotEmpty()) item {
                        val lines = parents.map { p ->
                            val loc = locations.firstOrNull { it.memberId == p.id }
                            val st = de.reuschlerit.familyplaner.shared.WhereIs.effective(p.id, statuses.map { it.data }, locations)
                            p to when {
                                st != null -> "${st.text} ${st.emoji}"
                                loc == null -> "weiß ich gerade nicht"
                                else -> "ist unterwegs"
                            }
                        }
                        KidTile("Wo ist …?", lines.joinToString(". ") { (p, t) -> "${p.name} $t" }, vm, Color(0xFFE8F5E9), onClick = { nav.navigate("map") }) {
                            lines.forEach { (p, t) ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                    MemberAvatar(p, 52.dp)
                                    Text("${p.name} $t", fontSize = 20.sp, modifier = Modifier.padding(start = 12.dp))
                                }
                            }
                        }
                    }
                    }
                    "school" -> {
                    if (vm.canSee(Module.TIMETABLE) && lessons.isNotEmpty() && LocalTime.now().hour < 15) item {
                        KidTile("Schule heute", "Heute hast du: " + lessons.filter { it.change?.cancelled != true }.joinToString(", ") { it.change?.substitute ?: it.lesson.subject }, vm, Color(0xFFEDE7F6),
                            onClick = { nav.navigate("timetable") }) {
                            lessons.forEach { LessonRow(it, big = true); Spacer(Modifier.height(4.dp)) }
                        }
                    }
                    }
                    "buttons" -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (vm.canSee(Module.CHAT)) BigButton("💬", "Chat", 0xFF6D4BD8, Modifier.weight(1f)) { nav.navigate("chat") }
                            if (vm.canSee(Module.WISHLIST)) BigButton("🎁", "Wünsche", 0xFF9333EA, Modifier.weight(1f)) { nav.navigate("wishlist") }
                            if (vm.canSee(Module.ALLOWANCE)) BigButton("🐷", "Geld", 0xFF16A34A, Modifier.weight(1f)) { nav.navigate("allowance") }
                        }
                    }
                    }
                    "shopping" -> {
                    if (vm.canSee(Module.SHOPPING)) item {
                        // Kindgerechte Einkaufsliste mit Bildern (Kinder können dort nur abhaken)
                        BigButton("🛒", "Einkaufsliste", 0xFFE07A2F, Modifier.fillMaxWidth()) {
                            // Gibt es nur eine Liste, gleich diese öffnen
                            nav.navigate(vm.shopLists.value.singleOrNull()?.let { "shopping/${it.id}" } ?: "shopping")
                        }
                    }
                    }
                    "calls" -> if (vm.canSee(Module.CALLS)) item {
                        BigButton("📞", "Anrufen", 0xFF16A34A, Modifier.fillMaxWidth()) { nav.navigate("calls") }
                    }
                }
            }
            item { SosPanel(vm, mapVm, Modifier.fillMaxWidth()) }
            item { Spacer(Modifier.height(30.dp)) }
        }
        if (reward) RewardOverlay { reward = false }
    }
}

/**
 * SOS-Knopf samt Hinweisen, Anruf-Auswahl und PIN-Abfrage – auf der Kinder-Startseite und im SOS-Widget.
 * Kurz drücken: Eltern benachrichtigen. 1 Sekunde halten: lauter Alarm + Anruf-Auswahl.
 */
@Composable
fun SosPanel(vm: ModulesViewModel, mapVm: MapViewModel, modifier: Modifier = Modifier, buttonSize: androidx.compose.ui.unit.Dp = 170.dp, compact: Boolean = false) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val emergency by vm.emergency.collectAsStateWithLifecycle()
    val alarmPin by vm.alarmPin.collectAsStateWithLifecycle()
    val finding by SosAlarm.finding.collectAsStateWithLifecycle()
    val alarmOn by SosAlarm.active.collectAsStateWithLifecycle()
    var sosMessage by remember { mutableStateOf<String?>(null) }
    var callPopup by remember { mutableStateOf(false) }
    var pinDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val myId = me?.member?.id
    val parents = members.filter { it.role == Role.PARENT }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        KidSosButton(
            Modifier.size(buttonSize),
            onTap = { sosMessage = "SOS wird gesendet …"; mapVm.sendSos { sosMessage = it } },
            onHold = {
                sosMessage = "Alarm! SOS wird gesendet …"
                SosAlarm.start(context)
                mapVm.sendSos { sosMessage = it }
                callPopup = true
            },
            onStopRequest = {
                val p = alarmPin.firstOrNull()?.data
                // Nach mehr als 5 Sekunden SOS-Alarm nur mit PIN beenden (Suchton immer ohne)
                if (p != null && !SosAlarm.finding.value && System.currentTimeMillis() - SosAlarm.startedAt > 5_000) pinDialog = true
                else SosAlarm.stop(context)
            },
        )
        if (alarmOn && !finding) TextButton(onClick = { callPopup = true }) { Text("📞 Jemanden anrufen", fontSize = 18.sp) }
        // compact (Kinder-Startseite, 0.14.9): nur der rote Knopf, Hinweise nur während eines Alarms
        if (!compact || alarmOn) Text(
            if (alarmOn) "Alarm läuft – zum Beenden kurz drücken" + (if (alarmPin.isNotEmpty() && !finding) " (nach 5 Sekunden mit PIN)" else "")
            else "Kurz drücken: Eltern benachrichtigen\n1 Sekunde halten: lauter Alarm",
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
            color = if (alarmOn) Color(0xFFC62828) else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (alarmOn) FontWeight.Bold else null,
        )
        sosMessage?.let { Text(it, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
            color = if (compact) Color.White else Color.Unspecified) }
    }
    if (callPopup) SosCallPopup(parents, emergency.firstOrNull { it.data.memberId == myId }?.data?.contacts.orEmpty()) { callPopup = false }
    val pinData = alarmPin.firstOrNull()?.data
    if (pinDialog && pinData != null) AlarmPinDialog(pinData, onUnlocked = { pinDialog = false; SosAlarm.stop(context) }, onDismiss = { pinDialog = false })
}


@Composable
private fun BigButton(emoji: String, label: String, color: Long, modifier: Modifier, onClick: () -> Unit) {
    // 0.19.3: moderne Kacheln mit Farbverlauf (abschaltbar unter „Kacheln anordnen“)
    if (de.reuschlerit.familyplaner.ui.theme.LocalDesign.current.modernTiles) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.Transparent, shadowElevation = de.reuschlerit.familyplaner.ui.home.tileShadow(), modifier = modifier.height(120.dp).clickable(onClick = onClick)) {
            Column(Modifier.fillMaxSize().background(de.reuschlerit.familyplaner.ui.home.modernBrush(Color(color))),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(60.dp).background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .08f))), CircleShape),
                    contentAlignment = Alignment.Center) { Text(emoji, fontSize = 34.sp) }
                Text(label, fontSize = 18.sp, fontWeight = FontWeight.Black, color = de.reuschlerit.familyplaner.ui.home.tileOn(Color(color)), modifier = Modifier.padding(top = 4.dp))
            }
        }
        return
    }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.height(110.dp).clickable(onClick = onClick)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(emoji, fontSize = 40.sp)
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun KidTaskRow(t: Item<TaskData>, onToggle: () -> Unit) {
    val done = t.data.doneAt != null
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.7f)).clickable(onClick = onToggle).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(t.data.icon ?: TaskIcons.guess(t.data.title), fontSize = 40.sp)
        Text(t.data.title, fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp).weight(1f), textDecoration = if (done) TextDecoration.LineThrough else null, color = Color(0xFF263238))
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).background(if (done) Color(0xFF43A047) else Color(0xFFCFD8DC)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Check, if (done) "Erledigt" else "Abhaken", tint = Color.White, modifier = Modifier.size(36.dp)) }
    }
}

/** Belohnungs-Animation nach dem Abhaken. */
@Composable
private fun RewardOverlay(onDone: () -> Unit) {
    val scale = remember { Animatable(0.2f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1.2f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        delay(900)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(onClick = onDone), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.scale(scale.value)) {
            Text("🌟🎉🌟", fontSize = 72.sp)
            Text("Super gemacht!", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

// ====================== Karten für die normale Startseite ======================

/** Zusätzliche Karten auf „Heute“: Essen, Fahrdienst, Geburtstage, Stundenplan. */
@Composable
fun HomeModuleCards(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val rides by vm.rides.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val people by vm.birthdayPeople.collectAsStateWithLifecycle()
    val meals by vm.meals.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val now = System.currentTimeMillis()
    val cards = mutableListOf<@Composable () -> Unit>()

    if (vm.canSee(Module.MEALS) && meals.any { it.data.date == today.toString() }) cards += { TodayMealCard(vm, onClick = { nav.navigate("meals") }) }

    if (vm.canSee(Module.RIDES)) {
        val soon = rides.filter { !it.data.weekly && !it.data.cancelled && it.data.at > now - 1_800_000 && it.data.at.toLocalDateTime().toLocalDate() <= today.plusDays(1) }.sortedBy { it.data.at }
        if (soon.isNotEmpty()) cards += {
            FpCard(onClick = { nav.navigate("rides") }) {
                Text("🚗 Fahrdienst", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                soon.take(3).forEach { r ->
                    val label = if (r.data.at.toLocalDateTime().toLocalDate() == today) "Heute" else "Morgen"
                    Text("$label " + r.data.at.toLocalDateTime().format(timeFmt) + " · " + r.data.destination, Modifier.padding(top = 6.dp), fontWeight = FontWeight.Medium)
                    val driver = vm.member(r.data.driverId)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (driver != null) Text("${driver.name} fährt", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        else {
                            Text("⚠️ Noch niemand eingetragen", color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                            if (vm.canDrive()) TextButton(onClick = { vm.claimRide(r, true) }) { Text("Ich fahre") }
                        }
                    }
                }
            }
        }
    }

    if (vm.canSee(Module.BIRTHDAYS)) {
        val upcoming = birthdayEntries(members, people, today).filter { Birthdays.daysUntil(it.info, today) <= 7 }
        if (upcoming.isNotEmpty()) cards += {
            FpCard(onClick = { nav.navigate("birthdays") }) {
                Text("🎂 Geburtstage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                upcoming.forEach { e -> Text(Birthdays.describe(e.name, e.info, today), Modifier.padding(top = 4.dp)) }
            }
        }
    }
    if (cards.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { cards.forEach { it() } }
}

/** Inhalt der Kachel „Fahrdienst“: Fahrten heute und morgen. */
@Composable
fun RidesTileContent(vm: ModulesViewModel = hiltViewModel()) {
    val rides by vm.rides.collectAsStateWithLifecycle()
    vm.members.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val now = System.currentTimeMillis()
    val soon = rides.filter { !it.data.weekly && !it.data.cancelled && it.data.at > now - 1_800_000 && it.data.at.toLocalDateTime().toLocalDate() <= today.plusDays(1) }.sortedBy { it.data.at }
    if (soon.isEmpty()) { Text("Heute und morgen keine Fahrten.", color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    soon.take(3).forEach { r ->
        val label = if (r.data.at.toLocalDateTime().toLocalDate() == today) "Heute" else "Morgen"
        Text("$label " + r.data.at.toLocalDateTime().format(timeFmt) + " · " + r.data.destination, Modifier.padding(top = 4.dp), fontWeight = FontWeight.Medium)
        val driver = vm.member(r.data.driverId)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (driver != null) Text("${driver.name} fährt", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            else {
                Text("⚠️ Noch niemand eingetragen", color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                if (vm.canDrive()) TextButton(onClick = { vm.claimRide(r, true) }) { Text("Ich fahre") }
            }
        }
    }
}

/** Inhalt der Kachel „Geburtstage“: die nächsten drei. */
@Composable
fun BirthdaysTileContent(vm: ModulesViewModel = hiltViewModel()) {
    val members by vm.members.collectAsStateWithLifecycle()
    val people by vm.birthdayPeople.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val upcoming = birthdayEntries(members, people, today).sortedBy { Birthdays.daysUntil(it.info, today) }.take(3)
    if (upcoming.isEmpty()) { Text("Noch keine Geburtstage eingetragen.", color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    upcoming.forEach { e -> Text(Birthdays.describe(e.name, e.info, today), Modifier.padding(top = 4.dp)) }
}

/** Inhalt der Kachel „Essensplan“. */
@Composable
fun MealsTileContent(vm: ModulesViewModel = hiltViewModel()) = TodayMealCard(vm, onClick = {}, bare = true)

/** Fahrten eines Tages im Kalender (Verknüpfung Fahrdienst ↔ Kalender). */
@Composable
fun DayRides(day: LocalDate, nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    if (!vm.canSee(Module.RIDES)) return
    val rides by vm.rides.collectAsStateWithLifecycle()
    val list = rides.filter { !it.data.weekly && it.data.at.toLocalDateTime().toLocalDate() == day }.sortedBy { it.data.at }
    if (list.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
        Text("Fahrdienst", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        list.forEach { r -> RideCard(vm, r, onEdit = { nav.navigate("ride/${r.id}") }) }
    }
}
