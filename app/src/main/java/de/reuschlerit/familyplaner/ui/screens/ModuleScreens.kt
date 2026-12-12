package de.reuschlerit.familyplaner.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter

// ====================== Pinnwand ======================

@Composable
fun PinboardScreen(vm: FamilyViewModel, nav: NavHostController) {
    val pins by vm.pins.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var fullImage by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val visible = pins.filter { it.data.expiresAt == null || it.data.expiresAt!! > now }
        .sortedWith(compareByDescending<Item<PinPostData>> { it.data.pinned }.thenByDescending { it.updatedAt })

    SubScaffold("Pinnwand", nav, fab = {
        if (vm.canWrite(Module.PINBOARD)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neuer Eintrag") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (visible.isEmpty()) item { EmptyHint("Noch keine Einträge") }
            items(visible, key = { it.id }) { p -> PinCard(vm, p) { fullImage = it } }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    if (creating) NewPinDialog(vm) { creating = false }
    fullImage?.let { id ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { fullImage = null }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ServerImage(id, thumb = false, modifier = Modifier.fillMaxWidth().clickable { fullImage = null }, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                de.reuschlerit.familyplaner.ui.phase3.AddToAlbumButton(id)
            }
        }
    }
}

@Composable
fun PinCard(vm: FamilyViewModel, p: Item<PinPostData>, onImage: (String) -> Unit) {
    val author = vm.member(p.ownerId)
    var menu by remember { mutableStateOf(false) }
    FpCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(author, 32.dp)
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Text(author?.name ?: "", fontWeight = FontWeight.SemiBold)
                Text(p.updatedAt.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM, HH:mm", DE)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (p.data.pinned) Icon(Icons.Default.PushPin, "Angeheftet", tint = MaterialTheme.colorScheme.secondary)
            if (vm.canEditPin(p)) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mehr") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(if (p.data.pinned) "Lösen" else "Oben anheften") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null) },
                        onClick = { menu = false; vm.savePin(p, p.data.copy(pinned = !p.data.pinned)) })
                    DropdownMenuItem(text = { Text("Löschen") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; vm.delete(p.id) })
                }
            }
        }
        if (p.data.text.isNotBlank()) Text(p.data.text, Modifier.padding(top = 8.dp))
        p.data.mediaId?.let { id ->
            ServerImage(id, thumb = true, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(200.dp).clip(RoundedCornerShape(8.dp)).clickable { onImage(id) })
        }
        p.data.expiresAt?.let {
            Text("bis " + it.toLocalDateTime().format(DateTimeFormatter.ofPattern("d. MMM", DE)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("👍", "❤️", "😂", "🎉").forEach { e ->
                val n = p.data.reactions.values.count { it == e }
                val mine = p.data.reactions[vm.myId] == e
                FilterChip(
                    selected = mine,
                    onClick = { vm.reactPin(p, e) },
                    enabled = vm.canWrite(Module.PINBOARD),
                    label = { Text(if (n > 0) "$e $n" else e) },
                )
            }
        }
    }
}

@Composable
private fun NewPinDialog(vm: FamilyViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var image by remember { mutableStateOf<ByteArray?>(null) }
    var days by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { image = withContext(Dispatchers.IO) { loadBitmap(context, uri)?.toJpeg() } }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Neuer Eintrag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, label = { Text("Text") }, minLines = 3)
                TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.Image, null); Spacer(Modifier.width(6.dp)); Text(if (image != null) "Foto ausgewählt ✓" else "Foto hinzufügen")
                }
                Text("Automatisch entfernen nach:")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "nie", 1 to "1 Tag", 7 to "1 Woche", 30 to "1 Monat").forEach { (d, l) ->
                        FilterChip(selected = days == d, onClick = { days = d }, label = { Text(l) })
                    }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && (text.isNotBlank() || image != null), onClick = {
                busy = true
                val expires = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else null
                vm.addPin(text, image, expires) { err ->
                    busy = false
                    if (err != null) error = err else onDone()
                }
            }) { Text("Anheften") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Abbrechen") } },
    )
}

// ====================== Notfall-Infos ======================

@Composable
fun EmergencyScreen(vm: FamilyViewModel, nav: NavHostController) {
    val infos by vm.emergency.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<String?>(null) }
    val byMember = infos.associateBy { it.data.memberId }

    SubScaffold("Notfall-Infos", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                FpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalHospital, null, tint = Color(0xFFC62828))
                        Text("Notruf 112", Modifier.padding(start = 8.dp).weight(1f), fontWeight = FontWeight.Bold)
                        Button(onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))) { Text("Anrufen") }
                    }
                    Text("Ärztlicher Bereitschaftsdienst: 116 117 · Giftnotruf je Bundesland", style = MaterialTheme.typography.bodySmall)
                    Text("Diese Infos sind auch ohne Internet verfügbar.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(members, key = { it.id }) { m ->
                val info = byMember[m.id]?.data
                FpCard(onClick = if (vm.canEditEmergency(m.id)) ({ editing = m.id }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(m, 40.dp)
                        Text(m.name, Modifier.padding(start = 10.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (vm.canEditEmergency(m.id)) Icon(Icons.Default.Edit, "Bearbeiten", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (info == null) Text("Noch keine Angaben", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    else Column(Modifier.padding(top = 6.dp)) {
                        InfoLine("Blutgruppe", info.bloodType)
                        InfoLine("Allergien", info.allergies, important = true)
                        InfoLine("Medikamente", info.medications)
                        InfoLine("Erkrankungen", info.conditions)
                        InfoLine("Krankenkasse", info.insurance)
                        InfoLine("Hinweise", info.notes)
                        (info.doctors + info.contacts).forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone.filter { it.isDigit() || it == '+' })))
                            }.padding(vertical = 4.dp)) {
                                Icon(Icons.Default.Phone, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("${c.name}${c.relation?.let { " ($it)" } ?: ""}: ${c.phone}", Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { id ->
        EmergencyEditDialog(byMember[id]?.data ?: EmergencyInfoData(id), vm.member(id)?.name ?: "", onDismiss = { editing = null }) {
            vm.saveEmergency(it); editing = null
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String?, important: Boolean = false) {
    if (value.isNullOrBlank()) return
    Row(Modifier.padding(vertical = 2.dp)) {
        Text("$label: ", fontWeight = FontWeight.SemiBold, color = if (important) Color(0xFFC62828) else MaterialTheme.colorScheme.onSurface)
        Text(value)
    }
}

@Composable
private fun EmergencyEditDialog(initial: EmergencyInfoData, name: String, onDismiss: () -> Unit, onSave: (EmergencyInfoData) -> Unit) {
    var blood by remember { mutableStateOf(initial.bloodType ?: "") }
    var allergies by remember { mutableStateOf(initial.allergies ?: "") }
    var meds by remember { mutableStateOf(initial.medications ?: "") }
    var conditions by remember { mutableStateOf(initial.conditions ?: "") }
    var insurance by remember { mutableStateOf(initial.insurance ?: "") }
    var notes by remember { mutableStateOf(initial.notes ?: "") }
    val contacts = remember { mutableStateListOf<EmergencyContact>().apply { addAll(initial.doctors + initial.contacts) } }
    var cName by remember { mutableStateOf("") }
    var cPhone by remember { mutableStateOf("") }
    var cRel by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notfall-Infos: $name") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(blood, { blood = it }, label = { Text("Blutgruppe") }, singleLine = true)
                OutlinedTextField(allergies, { allergies = it }, label = { Text("Allergien") })
                OutlinedTextField(meds, { meds = it }, label = { Text("Medikamente") })
                OutlinedTextField(conditions, { conditions = it }, label = { Text("Erkrankungen") })
                OutlinedTextField(insurance, { insurance = it }, label = { Text("Krankenkasse / Versichertennr.") })
                OutlinedTextField(notes, { notes = it }, label = { Text("Hinweise") })
                SectionTitle("Ärzte & Notfallkontakte")
                contacts.forEachIndexed { i, c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.name}${c.relation?.let { " ($it)" } ?: ""}: ${c.phone}", Modifier.weight(1f))
                        IconButton(onClick = { contacts.removeAt(i) }) { Icon(Icons.Default.Close, "Entfernen") }
                    }
                }
                OutlinedTextField(cName, { cName = it }, label = { Text("Name (z. B. Kinderarzt Dr. Müller)") }, singleLine = true)
                OutlinedTextField(cRel, { cRel = it }, label = { Text("Beziehung (optional)") }, singleLine = true)
                OutlinedTextField(cPhone, { cPhone = it }, label = { Text("Telefon") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                TextButton(enabled = cName.isNotBlank() && cPhone.isNotBlank(), onClick = {
                    contacts.add(EmergencyContact(cName.trim(), cPhone.trim(), cRel.trim().ifBlank { null })); cName = ""; cPhone = ""; cRel = ""
                }) { Text("+ Kontakt hinzufügen") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        bloodType = blood.ifBlank { null }, allergies = allergies.ifBlank { null }, medications = meds.ifBlank { null },
                        conditions = conditions.ifBlank { null }, insurance = insurance.ifBlank { null }, notes = notes.ifBlank { null },
                        doctors = emptyList(), contacts = contacts.toList(),
                    ),
                )
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
