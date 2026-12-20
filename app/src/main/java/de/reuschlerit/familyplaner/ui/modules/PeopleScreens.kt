package de.reuschlerit.familyplaner.ui.modules

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter

private fun openUrl(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(if (url.startsWith("http")) url else "https://$url"))) }
}

// ====================== Wunschzettel ======================

@Composable
fun WishlistScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val members by vm.members.collectAsStateWithLifecycle()
    val wishes by vm.wishes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var forId by rememberSaveable { mutableStateOf<String?>(null) }
    val target = forId ?: vm.myId
    var editing by remember { mutableStateOf<Item<WishData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    val mine = target == vm.myId
    val canAdd = mine || vm.isParent

    SubScaffold("Wunschzettel", nav, fab = {
        if (canAdd) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Wunsch hinzufügen") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                members.forEach { m ->
                    FilterChip(selected = m.id == target, onClick = { forId = m.id }, label = { Text(if (m.id == vm.myId) "Meine Wünsche" else m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) })
                }
            }
            val list = wishes.filter { it.data.forMemberId == target }.sortedWith(compareByDescending<Item<WishData>> { it.data.priority }.thenBy { it.data.title.lowercase() })
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mine) item {
                    Text("Was du hier einträgst, sehen alle. Wer etwas für dich besorgt, bleibt für dich geheim. 🤫", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (list.isEmpty()) item { EmptyHint(if (mine) "Noch keine Wünsche – unten rechts auf + tippen." else "Noch keine Wünsche eingetragen.") }
                items(list, key = { it.id }) { w ->
                    val d = w.data
                    FpCard(onClick = if (mine || vm.isParent) ({ editing = w }) else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (d.mediaId != null) ServerImage(d.mediaId!!, thumb = true, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
                            else Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { Text("🎁", fontSize = 34.sp) }
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text((if (d.priority > 0) "⭐ " else "") + d.title, fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (!mine && d.purchased) TextDecoration.LineThrough else null)
                                Text(listOfNotNull(d.priceCents?.let { "ca. " + Money.format(it) }, d.note).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                d.url?.let { url -> Text(Uri.parse(url).host?.removePrefix("www.") ?: url, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { openUrl(context, url) }) }
                            }
                        }
                        if (!mine) {
                            val by = vm.member(d.reservedBy)
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                when {
                                    d.reservedBy == null -> OutlinedButton(onClick = { vm.reserve(w, true) }) { Text("Ich besorge das") }
                                    d.reservedBy == vm.myId -> {
                                        FilterChip(selected = d.purchased, onClick = { vm.setPurchased(w, !d.purchased) }, label = { Text(if (d.purchased) "Gekauft ✓" else "Gekauft?") })
                                        TextButton(onClick = { vm.reserve(w, false) }) { Text("Freigeben") }
                                    }
                                    else -> Text("🔒 ${by?.name ?: "Jemand"} besorgt das" + if (d.purchased) " (gekauft)" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
    if (creating || editing != null) WishDialog(vm, editing, onDismiss = { creating = false; editing = null }) { data ->
        val base = editing?.data
        vm.save(RecordTypes.WISH, WishData.serializer(), data.copy(forMemberId = base?.forMemberId ?: target!!, reservedBy = base?.reservedBy, purchased = base?.purchased ?: false), editing?.id)
        creating = false; editing = null
    }
}

@Composable
private fun WishDialog(vm: ModulesViewModel, item: Item<WishData>?, onDismiss: () -> Unit, onSave: (WishData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(item?.data?.title ?: "") }
    var url by remember { mutableStateOf(item?.data?.url ?: "") }
    var price by remember { mutableStateOf(item?.data?.priceCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var note by remember { mutableStateOf(item?.data?.note ?: "") }
    var prio by remember { mutableStateOf((item?.data?.priority ?: 0) > 0) }
    var mediaId by remember { mutableStateOf(item?.data?.mediaId) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            withContext(Dispatchers.IO) { loadBitmap(context, uri, 1600)?.toJpeg() }?.let { vm.uploadImage(it).onSuccess { id -> mediaId = id } }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Neuer Wunsch" else "Wunsch bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(100) }, label = { Text("Was wünschst du dir?") }, singleLine = true)
                OutlinedTextField(url, { url = it.take(500) }, label = { Text("Link (optional)") }, singleLine = true)
                OutlinedTextField(price, { price = it.take(10) }, label = { Text("Preis ca. in € (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("Größe, Farbe … (optional)") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("⭐ Wünsche ich mir sehr", Modifier.weight(1f)); Switch(prio, { prio = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    mediaId?.let { ServerImage(it, thumb = true, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))) }
                    TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (mediaId == null) "Foto hinzufügen" else "Foto ändern") }
                    if (mediaId != null) TextButton(onClick = { mediaId = null }) { Text("Entfernen") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !busy, onClick = {
                onSave(WishData("", title.trim(), url.trim().ifBlank { null }, Money.parse(price)?.takeIf { it > 0 }, mediaId, note.trim().ifBlank { null }, if (prio) 1 else 0))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (item != null) TextButton(onClick = { vm.delete(item.id); onDismiss() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

// ====================== Geburtstage ======================

/** Eine Person mit Geburtstag: Familienmitglied (aus dem Profil) oder Verwandte/Freunde. */
data class BirthdayEntry(val id: String, val name: String, val info: BirthdayInfo, val member: MemberDto?, val person: Item<BirthdayPersonData>?)

fun birthdayEntries(members: List<MemberDto>, people: List<Item<BirthdayPersonData>>, today: LocalDate): List<BirthdayEntry> =
    (members.mapNotNull { m -> Birthdays.parse(m.birthday)?.let { BirthdayEntry(m.id, m.name, it, m, null) } } +
        people.mapNotNull { p -> Birthdays.parse(p.data.date)?.let { BirthdayEntry(p.id, p.data.name, it, null, p) } })
        .sortedBy { Birthdays.daysUntil(it.info, today) }

@Composable
fun BirthdaysScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val members by vm.members.collectAsStateWithLifecycle()
    val people by vm.birthdayPeople.collectAsStateWithLifecycle()
    val ideas by vm.giftIdeas.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val entries = birthdayEntries(members, people, today)
    var editing by remember { mutableStateOf<Item<BirthdayPersonData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var ideasFor by remember { mutableStateOf<BirthdayEntry?>(null) }
    var myBirthday by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val canWrite = vm.canWrite(Module.BIRTHDAYS)
    val me = members.firstOrNull { it.id == vm.myId }

    SubScaffold("Geburtstage", nav, fab = {
        if (canWrite) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.PersonAdd, "Person hinzufügen") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (me != null && me.birthday == null) item {
                FpCard(onClick = { myBirthday = true }) { Text("🎂 Trag deinen Geburtstag ein, damit die Familie ihn nicht vergisst.") }
            }
            if (entries.isEmpty()) item { EmptyHint("Noch keine Geburtstage. Familienmitglieder tragen ihren im Profil ein; Oma, Opa & Co. hier mit +.") }
            items(entries, key = { it.id }) { e ->
                val days = Birthdays.daysUntil(e.info, today)
                val age = Birthdays.ageAtNext(e.info, today)
                val next = Birthdays.next(e.info, today)
                val openIdeas = ideas.count { it.data.personId == e.id && !it.data.done }
                FpCard(onClick = {
                    when {
                        e.person != null && canWrite -> editing = e.person
                        e.member?.id == vm.myId -> myBirthday = true
                        vm.isParent && e.member != null -> myBirthday = true
                    }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (e.member != null) MemberAvatar(e.member, 44.dp)
                        else if (e.person?.data?.mediaId != null) ServerImage(e.person.data.mediaId!!, thumb = true, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)))
                        else Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Text("🎂", fontSize = 26.sp) }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(e.name + (e.person?.data?.relation?.let { " · $it" } ?: ""), fontWeight = FontWeight.SemiBold)
                            Text(
                                next.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", DE)) + (age?.let { " · wird $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            when (days) { 0L -> "Heute 🎉"; 1L -> "Morgen"; else -> "in $days T." },
                            fontWeight = if (days <= 7) FontWeight.Bold else null,
                            color = if (days <= 7) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (e.id != vm.myId && canWrite) AssistChip(onClick = { ideasFor = e }, label = { Text("💡 Geschenkideen" + if (openIdeas > 0) " ($openIdeas)" else "") })
                        if (days <= 1 && e.member != null && e.member.id != vm.myId && vm.canSee(Module.CHAT)) AssistChip(
                            onClick = { vm.openChatWith(e.member.id) { chat -> nav.navigate("chat/$chat") } },
                            label = { Text("Gratulieren") }, leadingIcon = { Icon(Icons.Default.Celebration, null) },
                        )
                        e.person?.data?.phone?.let { phone ->
                            if (days <= 1) AssistChip(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) } },
                                label = { Text("Anrufen") }, leadingIcon = { Icon(Icons.Default.Call, null) })
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (creating || editing != null) BirthdayPersonDialog(editing, onDismiss = { creating = false; editing = null }, onDelete = editing?.let { e -> { vm.delete(e.id); editing = null } }) { data ->
        vm.save(RecordTypes.BIRTHDAY_PERSON, BirthdayPersonData.serializer(), data, editing?.id)
        creating = false; editing = null
    }
    ideasFor?.let { e -> GiftIdeasDialog(vm, e, onDismiss = { ideasFor = null }) }
    if (myBirthday) {
        val target = entries.firstOrNull { it.member != null && (it.member.id == vm.myId || vm.isParent) }?.member ?: me
        if (target != null) MemberBirthdayDialog(vm, target, onDismiss = { myBirthday = false })
    }
}

/** Datumsfeld: „24.12.1956“ oder ohne Jahr „24.12.“. */
@Composable
fun BirthdayField(text: String, onChange: (String) -> Unit) {
    val valid = text.isBlank() || Birthdays.parse(text) != null
    OutlinedTextField(text, { onChange(it.take(12)) }, label = { Text("Geburtstag (TT.MM.JJJJ, Jahr optional)") }, singleLine = true, isError = !valid,
        supportingText = { if (!valid) Text("z. B. 24.12.1956 oder 24.12.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

fun birthdayText(date: String?): String = Birthdays.parse(date)?.let { i -> "%02d.%02d.".format(i.day, i.month) + (i.year?.toString() ?: "") } ?: ""

@Composable
private fun MemberBirthdayDialog(vm: ModulesViewModel, member: MemberDto, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(birthdayText(member.birthday)) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Geburtstag von ${member.name}") },
        text = { Column { BirthdayField(text) { text = it }; ErrorText(error) } },
        confirmButton = {
            TextButton(enabled = text.isBlank() || Birthdays.parse(text) != null, onClick = {
                vm.updateMember(member.id, UpdateMemberRequest(birthday = text.trim())) { err -> if (err == null) onDismiss() else error = err }
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun BirthdayPersonDialog(item: Item<BirthdayPersonData>?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (BirthdayPersonData) -> Unit) {
    var name by remember { mutableStateOf(item?.data?.name ?: "") }
    var date by remember { mutableStateOf(birthdayText(item?.data?.date)) }
    var relation by remember { mutableStateOf(item?.data?.relation ?: "") }
    var phone by remember { mutableStateOf(item?.data?.phone ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Person hinzufügen" else "Person bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") }, singleLine = true)
                BirthdayField(date) { date = it }
                OutlinedTextField(relation, { relation = it.take(40) }, label = { Text("Beziehung (z. B. Oma, Patenonkel)") }, singleLine = true)
                OutlinedTextField(phone, { phone = it.take(30) }, label = { Text("Telefon (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            }
        },
        confirmButton = {
            val info = Birthdays.parse(date)
            TextButton(enabled = name.isNotBlank() && info != null, onClick = {
                onSave(BirthdayPersonData(name.trim(), Birthdays.store(info!!), relation.trim().ifBlank { null }, item?.data?.mediaId, phone.trim().ifBlank { null }))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
private fun GiftIdeasDialog(vm: ModulesViewModel, e: BirthdayEntry, onDismiss: () -> Unit) {
    val ideas by vm.giftIdeas.collectAsStateWithLifecycle()
    val wishes by vm.wishes.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    val list = ideas.filter { it.data.personId == e.id }
    val theirWishes = wishes.filter { it.data.forMemberId == e.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Geschenkideen für ${e.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${e.name} sieht diese Liste nicht.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                list.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i.data.done, { vm.save(RecordTypes.GIFT_IDEA, GiftIdeaData.serializer(), i.data.copy(done = it), i.id) })
                        Text(i.data.text, Modifier.weight(1f), textDecoration = if (i.data.done) TextDecoration.LineThrough else null)
                        IconButton(onClick = { vm.delete(i.id) }) { Icon(Icons.Default.Close, "Löschen", Modifier.size(18.dp)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(200) }, placeholder = { Text("Neue Idee") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(enabled = text.isNotBlank(), onClick = {
                        vm.save(RecordTypes.GIFT_IDEA, GiftIdeaData.serializer(), GiftIdeaData(e.id, text.trim())); text = ""
                    }) { Icon(Icons.Default.Add, "Hinzufügen") }
                }
                if (theirWishes.isNotEmpty()) {
                    Text("Vom Wunschzettel:", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    theirWishes.forEach { w -> Text("🎁 " + w.data.title + when { w.data.reservedBy == null -> ""; w.data.reservedBy == vm.myId -> " (du)"; else -> " (vergeben)" }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
    )
}

// ====================== Fahrdienst ======================

private val rideDay = DateTimeFormatter.ofPattern("EEEE, d. MMM", DE)

@Composable
fun RidesScreen(nav: NavHostController, highlight: String? = null, vm: ModulesViewModel = hiltViewModel()) {
    val rides by vm.rides.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Item<RideData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val now = System.currentTimeMillis()
    val canWrite = vm.canWrite(Module.RIDES)

    SubScaffold("Fahrdienst", nav, fab = {
        if (canWrite) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Fahrt hinzufügen") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Nächste Fahrten") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Jede Woche") })
            }
            val list = if (tab == 0) rides.filter { !it.data.weekly && (it.data.returnAt ?: it.data.at) > now - 3_600_000 }.sortedBy { it.data.at }
            else rides.filter { it.data.weekly }.sortedBy { it.data.at.toLocalDateTime().let { d -> d.dayOfWeek.value * 1440 + d.hour * 60 + d.minute } }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list.isEmpty()) item { EmptyHint(if (tab == 0) "Keine Fahrten geplant." else "Keine wöchentlichen Fahrten. Z. B. „Dienstag 16 Uhr Fußball“ mit + anlegen.") }
                var lastDay: LocalDate? = null
                list.forEach { r ->
                    val day = r.data.at.toLocalDateTime().toLocalDate()
                    if (tab == 0 && day != lastDay) {
                        lastDay = day
                        item(key = "d$day") { Text(day.format(rideDay), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp)) }
                    }
                    item(key = r.id) { RideCard(vm, r, highlighted = r.id == highlight, onEdit = if (canWrite && (vm.isParent || r.ownerId == vm.myId)) ({ editing = r }) else null, onMap = {
                        val uri = if (r.data.lat != null && r.data.lon != null) "geo:${r.data.lat},${r.data.lon}?q=${r.data.lat},${r.data.lon}(${Uri.encode(r.data.destination)})"
                        else "geo:0,0?q=" + Uri.encode(r.data.destination)
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
                    }) }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
    if (creating || editing != null) RideDialog(vm, editing, weeklyDefault = tab == 1, onDismiss = { creating = false; editing = null }) { data ->
        vm.save(RecordTypes.RIDE, RideData.serializer(), data, editing?.id)
        creating = false; editing = null
    }
}

@Composable
fun RideCard(vm: ModulesViewModel, r: Item<RideData>, highlighted: Boolean = false, onEdit: (() -> Unit)? = null, onMap: (() -> Unit)? = null) {
    val d = r.data
    val driver = vm.member(d.driverId)
    val kids = d.childIds.mapNotNull { vm.member(it)?.name }.joinToString(", ")
    val t = d.at.toLocalDateTime()
    FpCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (d.direction == RideDirection.BACK) "🏠" else "🚗", fontSize = 28.sp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(
                    (if (d.weekly) t.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, DE) + " " else "") + t.format(timeFmt) + " · " + d.destination,
                    fontWeight = FontWeight.SemiBold, textDecoration = if (d.cancelled) TextDecoration.LineThrough else null,
                    color = if (highlighted) MaterialTheme.colorScheme.primary else Color.Unspecified,
                )
                Text(listOfNotNull(d.direction.label, kids.ifBlank { null }, d.returnAt?.let { "zurück " + it.toLocalDateTime().format(timeFmt) }, d.note).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            onMap?.let { IconButton(onClick = it) { Icon(Icons.Default.Map, "Auf der Karte") } }
        }
        if (d.cancelled) Text("Fällt aus", color = MaterialTheme.colorScheme.error)
        else if (!d.weekly || d.driverId != null || vm.canDrive()) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (driver != null) {
                MemberAvatar(driver, 26.dp)
                Text("${driver.name} fährt", Modifier.padding(start = 8.dp).weight(1f), fontWeight = FontWeight.Medium)
                if (driver.id == vm.myId) TextButton(onClick = { vm.claimRide(r, false) }) { Text("Doch nicht") }
            } else {
                Text("⚠️ Noch niemand eingetragen", Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                if (vm.canDrive()) Button(onClick = { vm.claimRide(r, true) }) { Text("Ich fahre") }
            }
        }
    }
}

@Composable
private fun RideDialog(vm: ModulesViewModel, item: Item<RideData>?, weeklyDefault: Boolean, onDismiss: () -> Unit, onSave: (RideData) -> Unit) {
    val members by vm.members.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val d = item?.data
    val start = d?.at?.toLocalDateTime() ?: LocalDate.now().atTime(16, 0)
    var destination by remember { mutableStateOf(d?.destination ?: "") }
    var lat by remember { mutableStateOf(d?.lat) }
    var lon by remember { mutableStateOf(d?.lon) }
    var kids by remember { mutableStateOf(d?.childIds?.toSet() ?: members.filter { it.role == Role.CHILD }.take(1).map { it.id }.toSet()) }
    var date by remember { mutableStateOf(start.toLocalDate()) }
    var time by remember { mutableStateOf(start.toLocalTime().format(timeFmt)) }
    var back by remember { mutableStateOf(d?.returnAt?.toLocalDateTime()?.toLocalTime()?.format(timeFmt) ?: "") }
    var direction by remember { mutableStateOf(d?.direction ?: RideDirection.THERE) }
    var weekly by remember { mutableStateOf(d?.weekly ?: weeklyDefault) }
    var note by remember { mutableStateOf(d?.note ?: "") }
    var driver by remember { mutableStateOf(d?.driverId) }
    var cancelled by remember { mutableStateOf(d?.cancelled ?: false) }
    var places by remember { mutableStateOf<List<AddressResult>>(emptyList()) }
    fun parseTime(s: String): LocalTime? = runCatching { LocalTime.parse(s.trim().replace('.', ':').let { if (it.length == 4) "0$it" else it }) }.getOrNull()
    val canPickDriver = vm.isParent

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Neue Fahrt" else "Fahrt bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(destination, { destination = it.take(100); lat = null; lon = null }, label = { Text("Wohin? (z. B. Fußball, Musikschule)") }, singleLine = true,
                    trailingIcon = {
                        IconButton(enabled = destination.length >= 3, onClick = { scope.launch { places = runCatching { vm.api.searchPlaces(destination, null, null) }.getOrDefault(emptyList()) } }) {
                            Icon(if (lat != null) Icons.Default.Place else Icons.Default.Search, "Adresse suchen", tint = if (lat != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                        }
                    })
                places.take(4).forEach { p ->
                    Text(p.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().clickable { lat = p.lat; lon = p.lon; places = emptyList() }.padding(6.dp))
                }
                Text("Wer fährt mit?", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    members.filter { it.role == Role.CHILD }.forEach { m ->
                        FilterChip(selected = m.id in kids, onClick = { kids = if (m.id in kids) kids - m.id else kids + m.id }, label = { Text(m.name) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RideDirection.entries.forEach { dir -> FilterChip(selected = direction == dir, onClick = { direction = dir }, label = { Text(dir.label, fontSize = 12.sp) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Jede Woche", Modifier.weight(1f)); Switch(weekly, { weekly = it }) }
                if (weekly) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEachIndexed { i, n ->
                        FilterChip(selected = date.dayOfWeek.value == i + 1, onClick = { date = date.plusDays((i + 1 - date.dayOfWeek.value).toLong()) }, label = { Text(n, fontSize = 11.sp) })
                    }
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { date = date.minusDays(1) }) { Icon(Icons.Default.ChevronLeft, "Tag zurück") }
                    Text(date.format(DateTimeFormatter.ofPattern("EE, d. MMM", DE)), Modifier.weight(1f))
                    IconButton(onClick = { date = date.plusDays(1) }) { Icon(Icons.Default.ChevronRight, "Tag vor") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(time, { time = it.take(5) }, label = { Text(if (direction == RideDirection.BACK) "Abholen um" else "Abfahrt") }, singleLine = true, isError = parseTime(time) == null, modifier = Modifier.weight(1f))
                    if (direction == RideDirection.BOTH) OutlinedTextField(back, { back = it.take(5) }, label = { Text("Abholen um") }, singleLine = true, isError = parseTime(back) == null, modifier = Modifier.weight(1f))
                }
                if (canPickDriver) {
                    Text("Fahrer/in", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = driver == null, onClick = { driver = null }, label = { Text("offen") })
                        members.filter { it.role != Role.CHILD }.forEach { m -> FilterChip(selected = driver == m.id, onClick = { driver = m.id }, label = { Text(m.name) }) }
                    }
                }
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("Notiz (optional)") }, singleLine = true)
                if (item != null && !d!!.weekly) Row(verticalAlignment = Alignment.CenterVertically) { Text("Fällt aus", Modifier.weight(1f)); Switch(cancelled, { cancelled = it }) }
            }
        },
        confirmButton = {
            val t = parseTime(time)
            val b = if (direction == RideDirection.BOTH) parseTime(back) else null
            TextButton(enabled = destination.isNotBlank() && kids.isNotEmpty() && t != null && (direction != RideDirection.BOTH || b != null), onClick = {
                onSave(RideData(
                    kids.toList(), destination.trim(), lat, lon, date.atTime(t!!).toMillis(), direction, b?.let { date.atTime(it).toMillis() },
                    if (canPickDriver) driver else d?.driverId, note.trim().ifBlank { null }, weekly, d?.templateId, cancelled,
                ))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (item != null) TextButton(onClick = { vm.delete(item.id); onDismiss() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

// ====================== Wetter für Urlaubsorte ======================

@Composable
fun WeatherPlacesScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val places by vm.weatherPlaces.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    SubScaffold("Wetter am Urlaubsort", nav, fab = {
        if (vm.canWrite(Module.WEATHER)) FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, "Ort hinzufügen") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (places.isEmpty()) item { EmptyHint("Noch kein Urlaubsort. Mit + z. B. „Usedom“ hinzufügen, um die Vorhersage zu sehen.") }
            items(places, key = { it.id }) { p -> PlaceWeather(vm, p) }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (adding) PlaceSearchDialog(vm, onDismiss = { adding = false }) { gp ->
        vm.save(RecordTypes.WEATHER_PLACE, WeatherPlaceData.serializer(), WeatherPlaceData(gp.name, gp.latitude, gp.longitude)); adding = false
    }
}

@Composable
private fun PlaceWeather(vm: ModulesViewModel, p: Item<WeatherPlaceData>) {
    var w by remember { mutableStateOf<WeatherResponse?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(p.id) { vm.weatherAt(p.data).onSuccess { w = it }.onFailure { error = it.message } }
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📍 " + p.data.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (vm.canWrite(Module.WEATHER)) IconButton(onClick = { vm.delete(p.id) }) { Icon(Icons.Default.Delete, "Ort entfernen") }
        }
        val ww = w
        when {
            ww != null -> {
                Text("${weatherEmoji(ww.currentCode)} %.0f° · %s".format(ww.currentTemp, ww.description), style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ww.days.forEach { d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(LocalDate.parse(d.date).format(DateTimeFormatter.ofPattern("EE", DE)), style = MaterialTheme.typography.labelMedium)
                            Text(weatherEmoji(d.code), fontSize = 22.sp)
                            Text("%.0f°/%.0f°".format(d.maxTemp, d.minTemp), style = MaterialTheme.typography.labelSmall)
                            if (d.rainProbability >= 30) Text("💧${d.rainProbability}%", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text(ww.tip, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
            error != null -> ErrorText(error)
            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PlaceSearchDialog(vm: ModulesViewModel, onDismiss: () -> Unit, onPick: (GeoPlace) -> Unit) {
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GeoPlace>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ort hinzufügen") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Ort") },
                    trailingIcon = { IconButton(onClick = { scope.launch { results = vm.searchPlace(q) } }) { Icon(Icons.Default.Search, "Suchen") } })
                results.forEach { r ->
                    ListItem(headlineContent = { Text(r.name) }, supportingContent = { Text(listOfNotNull(r.region, r.country).joinToString(", ")) }, modifier = Modifier.clickable { onPick(r) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
