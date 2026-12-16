package de.reuschlerit.familyplaner.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.Feedback
import de.reuschlerit.familyplaner.ui.components.FpCard
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Mehr → Sicherung: vollständiger Export und Import als JSON-Datei. */
@Composable
fun BackupScreen(vm: FamilyViewModel, nav: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withMedia by remember { mutableStateOf(true) }
    var overwrite by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var confirmImport by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true; result = null
            result = runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { out -> vm.backup.export(out, withMedia) { progress = it } }
            }.fold(
                { r -> "Gesichert: ${r.records} Einträge, ${r.media} Bilder/Dateien" + (if (r.skippedMedia > 0) " (${r.skippedMedia} zu groß oder nicht ladbar)" else "") + " ✓" },
                { "Sicherung fehlgeschlagen: ${it.message}" },
            )
            busy = false; progress = null
            Feedback.show(result ?: "")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) confirmImport = uri }

    SubScaffold("Sicherung", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FpCard {
                Text("Exportieren", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Speichert alles, was du in der App sehen kannst, in einer JSON-Datei: Kalender, Aufgaben, Einkaufsliste, Essensplan, " +
                        "Rezepte, Pinnwand, Periodenkalender, Stundenpläne, Geburtstage, Zonen, Einstellungen und Profilbilder.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(withMedia, { withMedia = it })
                    Text("Auch Fotos, Bilder und Dateien (größere Datei)")
                }
                Text("Die Datei enthält private Daten (z. B. Periodenkalender, Notfall-Infos). Gut aufbewahren und nicht weitergeben.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Button(enabled = !busy, onClick = { exportLauncher.launch("familyplaner-sicherung-${LocalDate.now()}.json") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Sicherung erstellen")
                }
            }
            FpCard {
                Text("Importieren", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Stellt eine Sicherung dieser Familie wieder her: fehlende Einträge kommen zurück, Bilder werden neu hochgeladen. " +
                        "Was dein Konto nicht ändern darf, lehnt der Server ab.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(overwrite, { overwrite = it })
                    Text("Vorhandene Einträge mit dem Stand der Sicherung überschreiben")
                }
                OutlinedButton(enabled = !busy, onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Sicherung auswählen …")
                }
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(progress ?: "Bitte warten …")
            }
            result?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }

    confirmImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmImport = null },
            title = { Text("Sicherung importieren?") },
            text = {
                Text(
                    if (overwrite) "Einträge aus der Sicherung ersetzen den aktuellen Stand, auch auf den Handys der anderen."
                    else "Fehlende Einträge werden ergänzt, vorhandene bleiben unverändert.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = null
                    scope.launch {
                        busy = true; result = null
                        result = runCatching {
                            context.contentResolver.openInputStream(uri)!!.use { input -> vm.backup.import(input, overwrite) { progress = it } }
                        }.fold(
                            { r -> "Wiederhergestellt: ${r.records} Einträge, ${r.media} Bilder/Dateien, ${r.avatars} Profilbilder ✓" },
                            { "Import fehlgeschlagen: ${it.message}" },
                        )
                        busy = false; progress = null
                        Feedback.show(result ?: "")
                        vm.refresh()
                    }
                }) { Text("Importieren") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = null }) { Text("Abbrechen") } },
        )
    }
}
