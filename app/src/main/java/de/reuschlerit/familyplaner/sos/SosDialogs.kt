package de.reuschlerit.familyplaner.sos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.reuschlerit.familyplaner.shared.AlarmPinData
import de.reuschlerit.familyplaner.shared.EmergencyContact
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Nach dem Auslösen des Alarms: große Bilder der Eltern (und Notfallkontakte) zum direkten Anrufen.
 * Schließen per Tipp daneben, Zurück-Taste oder „Schließen“ – der Alarm läuft dabei weiter.
 */
@Composable
fun SosCallPopup(parents: List<MemberDto>, contacts: List<EmergencyContact>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Wen möchtest du anrufen?", fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                val callable = parents.filter { !it.phone.isNullOrBlank() }
                // Jedes Elternteil: Telefon (wenn Nummer da) und App-Anruf (geht auch ohne Handyempfang, nur mit WLAN)
                parents.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFFE8F5E9)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MemberAvatar(p, 64.dp)
                        Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        if (!p.phone.isNullOrBlank()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF2E7D32)).clickable { SosCall.call(context, p.phone!!); onDismiss() }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Call, "Telefon", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            Text("Telefon", fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF1565C0)).clickable { de.reuschlerit.familyplaner.call.CallActivity.call(context, p.id); onDismiss() }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Wifi, "App-Anruf", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            Text("App", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                contacts.filter { c -> c.phone.isNotBlank() && callable.none { it.phone == c.phone } }.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFFE3F2FD))
                            .clickable { SosCall.call(context, c.phone); onDismiss() }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF90CAF9)), contentAlignment = Alignment.Center) {
                            Text(c.name.take(1).uppercase(), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Column(Modifier.padding(start = 16.dp).weight(1f)) {
                            Text(c.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            c.relation?.let { Text(it, fontSize = 16.sp) }
                        }
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF1565C0)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Call, "Anrufen", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (parents.isEmpty() && contacts.none { it.phone.isNotBlank() }) {
                    Text("Keine Telefonnummer hinterlegt. Bei Gefahr 112 wählen.", fontSize = 18.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Default.Close, null); Spacer(Modifier.width(8.dp)); Text("Schließen", fontSize = 18.sp)
                }
            }
        }
    }
}

/** PIN-Eingabe zum Beenden des Alarms (große Zifferntasten). */
@Composable
fun AlarmPinDialog(pin: AlarmPinData, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(entered) {
        if (entered.length == 4) {
            checking = true
            val ok = withContext(Dispatchers.Default) { pin.matches(entered) }
            checking = false
            if (ok) onUnlocked() else { error = true; delay(700); entered = "" }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Alarm beenden", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("PIN eingeben", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { i ->
                        Box(Modifier.size(20.dp).clip(CircleShape).background(
                            when { error -> MaterialTheme.colorScheme.error; i < entered.length -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.outlineVariant },
                        ))
                    }
                }
                if (error) Text("Falsche PIN", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
                keys.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                        row.forEach { k ->
                            Box(
                                Modifier.size(72.dp).clip(CircleShape)
                                    .background(if (k.isEmpty()) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable(enabled = k.isNotEmpty() && !checking) {
                                        error = false
                                        entered = if (k == "⌫") entered.dropLast(1) else if (entered.length < 4) entered + k else entered
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (k == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, "Löschen")
                                else Text(k, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp)) { Text("Abbrechen") }
            }
        }
    }
}
