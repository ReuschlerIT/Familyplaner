package de.reuschlerit.familyplaner.update

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Hinweis „Neue Version verfügbar“ mit Download- und Installieren-Knopf. Unsichtbar, wenn kein Update da ist. */
@Composable
fun AppUpdateCard(updater: AppUpdater, modifier: Modifier = Modifier) {
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val info = when (val s = state) {
        is AppUpdater.State.Available -> s.info
        is AppUpdater.State.Downloading -> s.info
        is AppUpdater.State.Ready -> s.info
        is AppUpdater.State.Failed -> s.info
        AppUpdater.State.Idle -> return
    }
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⬆ Neue Version ${info.versionName} verfügbar", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (info.notes.isNotBlank()) Text(info.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            when (val s = state) {
                is AppUpdater.State.Downloading -> {
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    Text("Wird geladen … ${(s.progress * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                }
                is AppUpdater.State.Ready -> {
                    if (!updater.canInstall()) Text(
                        "Einmalig erlauben: In den Einstellungen „Apps aus dieser Quelle zulassen“ für den Familyplaner einschalten, dann zurück und „Installieren“ tippen.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else if (updater.installsItself(s.info)) Text(
                        "Wird von selbst installiert, sobald du die App verlässt.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Button(onClick = { updater.install() }) { Text(if (updater.installsItself(s.info)) "Jetzt installieren" else "Installieren") }
                }
                is AppUpdater.State.Failed -> {
                    Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { updater.startDownloadAndInstall() }) { Text("Nochmal versuchen") }
                }
                else -> {
                    val mb = if (info.size > 0) " (%.0f MB)".format(info.size / 1_048_576.0) else ""
                    Button(onClick = { updater.startDownloadAndInstall() }) { Text("Herunterladen und installieren$mb") }
                }
            }
        }
    }
}
