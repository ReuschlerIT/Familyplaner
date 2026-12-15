package de.reuschlerit.familyplaner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.call.CallActivity
import de.reuschlerit.familyplaner.shared.MemberStatus
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.shared.Role
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.MemberAvatar

/** Darf diese Person App-Anrufe starten? Eltern immer, alle anderen nur nach Freigabe. */
fun FamilyViewModel.canCall(): Boolean = isParent || canSee(Module.CALLS)

/** Eigene Kachel „Anrufe“: Familienmitglied antippen und über WLAN oder mobile Daten anrufen. */
@Composable
fun CallsScreen(vm: FamilyViewModel, nav: NavHostController) {
    val context = LocalContext.current
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val others = members.filter { it.id != vm.myId && it.status == MemberStatus.ACTIVE }
        .sortedWith(compareBy({ it.role != Role.PARENT }, { it.name.lowercase() }))
    SubScaffold("Anrufe", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF16A34A)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Call, null, tint = Color.White)
                        }
                        Column(Modifier.padding(start = 14.dp)) {
                            Text("App-Anruf", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Über WLAN oder mobile Daten, ohne Telefonnummer. Wer angerufen wird, sieht einen Anrufbildschirm.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (me == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (!vm.canCall()) {
                item {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Anrufen ist für dich noch nicht freigegeben. Frag Mama oder Papa.", Modifier.padding(start = 10.dp))
                    }
                }
            } else if (others.isEmpty()) {
                item { Text("Noch niemand da, den du anrufen kannst.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                item { Text("Wen möchtest du anrufen?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp)) }
                items(others, key = { it.id }) { m ->
                    Card(onClick = { CallActivity.call(context, m.id) }) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            MemberAvatar(m, 48.dp)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(m.name, style = MaterialTheme.typography.titleMedium)
                                Text(when (m.role) { Role.PARENT -> "Elternteil"; Role.CHILD -> "Kind"; Role.GUEST -> "Gast"; Role.DEVICE -> "Infoscreen" },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilledIconButton(onClick = { CallActivity.call(context, m.id) },
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF16A34A))) {
                                Icon(Icons.Default.Call, "${m.name} anrufen", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}
