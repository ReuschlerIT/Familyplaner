package de.reuschlerit.familyplaner.sos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhonelinkRing
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.shared.MemberStatus
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.map.MapViewModel

/** „Handy suchen“ (nur Eltern): Mitglied wählen, dessen Handy laut klingelt und vibriert. */
@Composable
fun FindPhoneDialog(members: List<MemberDto>, myId: String?, mapVm: MapViewModel, onDismiss: () -> Unit) {
    var result by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.PhonelinkRing, null) },
        title = { Text("Handy suchen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Das Handy klingelt laut und vibriert – auch wenn es lautlos ist – bis „Ton aus“ gedrückt wird, höchstens 3 Minuten.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                members.filter { it.id != myId && it.status == MemberStatus.ACTIVE }.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { result = "Wird gesendet …"; mapVm.findPhone(m.id) { result = it } }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(m, 36.dp)
                        Text(m.name, Modifier.padding(start = 12.dp).weight(1f), fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Default.PhonelinkRing, "Klingeln lassen", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                result?.let { Text(it, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/** Läuft auf diesem Handy der Suchton, erscheint über allem ein großer „Ton aus“-Dialog. */
@Composable
fun FindingOverlay() {
    val context = LocalContext.current
    val finding by SosAlarm.finding.collectAsStateWithLifecycle()
    if (finding) AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Default.PhonelinkRing, null) },
        title = { Text("Handy wird gesucht") },
        text = { Text("Ein Elternteil lässt dieses Handy klingeln.") },
        confirmButton = { Button(onClick = { SosAlarm.stop(context) }) { Text("Gefunden – Ton aus") } },
    )
}
