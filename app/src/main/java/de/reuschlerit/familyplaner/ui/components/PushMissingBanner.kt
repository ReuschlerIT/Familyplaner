package de.reuschlerit.familyplaner.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.reuschlerit.familyplaner.push.UnifiedPush

/**
 * Warnung auf „Heute“, wenn auf diesem Handy kein Push-Verteiler (ntfy) installiert ist.
 * Ohne ntfy weckt nichts die App: Anrufe klingeln dann nur, wenn die App gerade offen ist.
 * Wird beim Zurückkehren in die App neu geprüft; ist ntfy inzwischen da, meldet sich die App sofort an.
 * Außerdem: Warnung, wenn „Bitte nicht stören“ an ist und Familyplaner-Anrufe nicht als Ausnahme erlaubt sind.
 */
@Composable
fun PushMissingBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(false) }
    var dnd by remember { mutableStateOf(false) }
    var batteryBlocks by remember { mutableStateOf(false) }
    var fullScreenOff by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val live = de.reuschlerit.familyplaner.push.LiveService.enabled(context)
        // Mit eigener Dauerverbindung ist ntfy nicht nötig; dafür muss die App von der Akku-Optimierung ausgenommen sein
        missing = !live && UnifiedPush.distributors(context).isEmpty()
        batteryBlocks = live && !context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        // Android 14+ setzt „Vollbild-Benachrichtigungen“ bei jedem App-Update außerhalb des Play Store zurück.
        // „Über anderen Apps einblenden“ bleibt dagegen erhalten und öffnet den Anrufbildschirm ebenfalls
        // (auch über dem Sperrbildschirm) – dann ist keine Warnung nötig (0.14.1).
        fullScreenOff = !de.reuschlerit.familyplaner.call.CallNotifier.canFullScreen(context) && !android.provider.Settings.canDrawOverlays(context)
        if (!missing && UnifiedPush.endpoint(context) == null) UnifiedPush.register(context)
        dnd = de.reuschlerit.familyplaner.call.CallNotifier.blockedByDnd(context)
        android.util.Log.i("FpPush", "Push-Verteiler fehlt: $missing, Bitte-nicht-stören blockiert Anrufe: $dnd")
    }
    if (dnd && !missing) {
        WarnCard(
            modifier,
            "⚠ „Bitte nicht stören“ ist an",
            "Anrufe aus der Familie klingeln dann nicht und der Anrufbildschirm geht nicht auf. " +
                "Tippe auf „Ausnahme erlauben“ und schalte dort „Bitte nicht stören ignorieren“ ein.",
            "Ausnahme erlauben",
        ) { de.reuschlerit.familyplaner.call.CallNotifier.openDndException(context) }
        return
    }
    if (batteryBlocks) {
        @android.annotation.SuppressLint("BatteryLife")
        val open = {
            runCatching {
                context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Unit
        }
        WarnCard(
            modifier,
            "⚠ Anrufe könnten bei gesperrtem Handy nicht ankommen",
            "Android trennt im Ruhezustand die Verbindung zum Familien-Server. Bitte den Familyplaner von der Akku-Optimierung ausnehmen.",
            "Ausnehmen", open,
        )
        return
    }
    if (fullScreenOff) {
        WarnCard(
            modifier,
            "⚠ Anrufbildschirm ist ausgeschaltet",
            "Ein Anruf erscheint sonst nur als kleine Benachrichtigung. Bitte „Über anderen Apps einblenden“ für den Familyplaner erlauben – " +
                "das bleibt auch nach App-Updates erhalten.",
            "Erlauben",
        ) { runCatching { context.startActivity(de.reuschlerit.familyplaner.call.CallNotifier.overlaySettings(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        return
    }
    if (!missing) return
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⚠ Anrufe kommen nicht an", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "Auf diesem Handy fehlt die App „ntfy“. Ohne sie klingelt es nur, wenn der Familyplaner gerade offen ist. " +
                    "Bitte ntfy installieren und einmal öffnen.",
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = { openNtfyStore(context) }) { Text("ntfy installieren") }
        }
    }
}

@Composable
private fun WarnCard(modifier: Modifier, title: String, text: String, button: String, onClick: () -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onClick) { Text(button) }
        }
    }
}

private fun openNtfyStore(context: Context) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${UnifiedPush.NTFY_PACKAGE}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${UnifiedPush.NTFY_PACKAGE}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(market) }.onFailure { runCatching { context.startActivity(web) } }
}
