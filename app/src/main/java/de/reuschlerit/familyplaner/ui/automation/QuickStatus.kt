package de.reuschlerit.familyplaner.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.shared.MemberStatusData
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Schnell-Status auf der Startseite: ein Tipp auf einen Vorschlag („ist auf dem Heimweg“) – die Familie sieht es
 * sofort, Kinder unter „Wo ist …?“. Darunter die aktuellen Status der anderen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickStatusRow(vm: FamilyViewModel, members: List<MemberDto>, me: MemberDto?) {
    if (!vm.canSee(Module.MAP) || me == null) return
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    val current = statuses.map { it.data }.filter { it.isCurrent(now) }
    val mine = current.firstOrNull { it.memberId == me.id }
    val others = current.filter { it.memberId != me.id }.mapNotNull { s -> members.firstOrNull { it.id == s.memberId }?.let { it to s } }
    var sheet by remember { mutableStateOf(false) }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (mine != null) {
                InputChip(
                    selected = true, onClick = { sheet = true },
                    label = {
                        Text("${mine.emoji} ${me.name} ${mine.text}" + (mine.until?.let { " · bis " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(timeFmt) } ?: ""),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingIcon = { Icon(Icons.Default.Close, null, Modifier.size(18.dp)) },
                )
            } else {
                AssistChip(onClick = { sheet = true }, label = { Text("Status setzen") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
            }
            // Ein-Tipp-Vorschläge direkt sichtbar
            if (mine == null) MemberStatusData.PRESETS.take(3).forEach { (e, t, h) ->
                SuggestionChip(onClick = { vm.setStatus(e, t, h) }, label = { Text("$e ${t.removePrefix("ist ")}") })
            }
        }
        others.forEach { (m, s) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(m, 22.dp)
                Text("${s.emoji} ${m.name} ${s.text}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }) {
        var custom by remember { mutableStateOf("") }
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Dein Status", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Die Familie sieht: „${me.name} …“. Der Status verschwindet von selbst.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MemberStatusData.PRESETS.forEach { (e, t, h) ->
                    FilterChip(selected = mine?.text == t, onClick = { vm.setStatus(e, t, h); sheet = false },
                        label = { Text("$e $t", fontSize = 15.sp) })
                }
            }
            OutlinedTextField(custom, { custom = it }, label = { Text("Eigener Text, z. B. „kommt um 18 Uhr“") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = custom.isNotBlank(), onClick = { vm.setStatus("💬", custom.trim(), null); sheet = false }) { Text("Setzen (bis heute Abend)") }
                if (mine != null) OutlinedButton(onClick = { vm.clearStatus(); sheet = false }) { Text("Löschen") }
            }
        }
    }
}
