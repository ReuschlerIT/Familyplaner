package de.reuschlerit.familyplaner.guard

import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.ui.home.FitText
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Kinder-Startseite (0.14.7): ersetzt am Kindgerät den Hersteller-Launcher, wenn die Eltern sie einschalten.
 * Zeigt Uhrzeit, Restzeit, offene Aufgaben, nur die freigegebenen Apps, den Familyplaner und den Notruf.
 * Als Geräteeigentümer fest als Startseite gesetzt (GuardEngine.applyLauncher) – das Kind kann sie nicht wechseln.
 */
@AndroidEntryPoint
class KidLauncherActivity : ComponentActivity() {

    private val modules: ModulesViewModel by viewModels()
    private var resumed by mutableStateOf(0L)

    private data class LaunchApp(val pkg: String, val label: String, val icon: Drawable?)

    override fun onResume() { super.onResume(); resumed = System.currentTimeMillis() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Startseite: Zurück führt nirgendwohin
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() {} })
        setContent { FamilyplanerTheme { Launcher() } }
    }

    private fun open(intent: Intent?) { intent?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }

    @Composable
    private fun Launcher() {
        val rules by GuardEngine.rules.collectAsState()
        val tick by GuardEngine.tick.collectAsState()
        val tasks by modules.tasks.collectAsStateWithLifecycle()
        val me by modules.me.collectAsStateWithLifecycle()
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(15_000) } }

        // Nur freigegebene Apps (bei jeder Regeländerung, Rückkehr und jede Minute neu)
        var apps by remember { mutableStateOf<List<LaunchApp>>(emptyList()) }
        LaunchedEffect(rules, tick, resumed, now.minute) {
            apps = GuardEngine.launchable()
                .filter { a -> rules == null || GuardEngine.decide(a.pkg).allowed }
                .map { a -> LaunchApp(a.pkg, a.label, runCatching { packageManager.getApplicationIcon(a.pkg) }.getOrNull()) }
        }
        val dev = remember(rules, tick, now) { GuardEngine.decide(null) }
        val myId = me?.member?.id
        val open = tasks.filter { it.data.doneAt == null && (it.data.assigneeId == null || it.data.assigneeId == myId) }.take(3)

        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F172A))))) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Uhrzeit und Datum
                Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light)
                    Text(now.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)), color = Color.White.copy(alpha = .8f), fontSize = 16.sp)
                }
                // Status: Restzeit, Sperrzeit, Freigabe
                rules?.let { r ->
                    val today = LocalDate.now()
                    val used = GuardEngine.usedMinutes(r)
                    val rem = Guard.remaining(r, today, used)
                    val until = Guard.unlockedUntil(r, System.currentTimeMillis())
                    val text = when {
                        until != null -> "🔓 Frei bis " + Instant.ofEpochMilli(until).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
                        !dev.allowed && dev.reason == Guard.Reason.BLOCKED_TIME -> "🌙 ${dev.window?.label ?: "Sperrzeit"} bis ${dev.window?.to}"
                        !dev.allowed -> "🔒 ${dev.reason.label}"
                        rem != null -> "⏳ Noch ${Guard.minutesText(rem)} Bildschirmzeit heute"
                        else -> "✅ Viel Spaß!"
                    }
                    Surface(shape = MaterialTheme.shapes.large, color = Color.White.copy(alpha = .12f), modifier = Modifier.fillMaxWidth()) {
                        Text(text, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
                    }
                }
                // Offene Aufgaben
                if (open.isNotEmpty()) Surface(
                    onClick = { open(Intent(this@KidLauncherActivity, MainActivity::class.java)) },
                    shape = MaterialTheme.shapes.large, color = Color.White.copy(alpha = .12f), modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Meine Aufgaben", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                        open.forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color.White.copy(alpha = .6f), modifier = Modifier.size(18.dp))
                                Text(t.data.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
                // Feste Kacheln + freigegebene Apps, 4 nebeneinander, alle gleich groß
                val fixed = listOf<@Composable (Modifier) -> Unit>(
                    { m -> FixedTile("Familyplaner", Icons.Default.Home, Color(0xFF16A34A), m) { open(Intent(this@KidLauncherActivity, MainActivity::class.java)) } },
                    { m -> FixedTile("Telefon", Icons.Default.Call, Color(0xFF2563EB), m) { open(Intent(Intent.ACTION_DIAL)) } },
                )
                val tiles = fixed + apps.map { a -> @Composable { m: Modifier -> AppTile(a, m) { open(packageManager.getLaunchIntentForPackage(a.pkg)) } } }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tiles.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { it(Modifier.weight(1f)) }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (apps.isEmpty()) Text("Gerade sind keine weiteren Apps freigegeben.", color = Color.White.copy(alpha = .7f),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.weight(1f, fill = false))
                // Notruf – immer erreichbar
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("112" to "🚑 Notruf 112", "110" to "🚓 Polizei 110").forEach { (nr, text) ->
                        Button(onClick = { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$nr"))) }, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))) { Text(text, maxLines = 1, softWrap = false) }
                    }
                }
            }
        }
    }

    @Composable
    private fun TileFrame(title: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
        Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = Color.White.copy(alpha = .10f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = .15f))) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { icon() }
                FitText(title, MaterialTheme.typography.labelMedium.copy(color = Color.White), Modifier.padding(top = 6.dp))
            }
        }
    }

    @Composable
    private fun FixedTile(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) =
        TileFrame(title, modifier, onClick) {
            Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(color), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }

    @Composable
    private fun AppTile(a: LaunchApp, modifier: Modifier, onClick: () -> Unit) =
        TileFrame(a.label, modifier, onClick) {
            val bmp = remember(a.pkg) { runCatching { a.icon?.toBitmap(128, 128)?.asImageBitmap() }.getOrNull() }
            if (bmp != null) Image(bmp, a.label, Modifier.size(44.dp))
            else Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(Color.Gray))
        }
}
