package de.reuschlerit.familyplaner.guard

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.AppMode
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.shared.GuardRequestKind
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.launch

/**
 * Sperrbildschirm des Kinderschutzes. Zeigt den Grund und bietet: Eltern-PIN (persönlich freigeben),
 * Freigabe per Push anfragen, Startbildschirm, Telefon und Familyplaner (immer erlaubt).
 * Mit [EXTRA_MESSAGE] zeigt er stattdessen eine Nachricht der Eltern.
 */
class GuardBlockActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_REASON = "reason"
        private const val EXTRA_MESSAGE = "message"
        private const val EXTRA_FROM = "from"
        private const val ID_MESSAGE = 4904
        @Volatile var visible = false
        /** Harte Sperre hat die Fixierung gerade für sich (siehe [KeyLock]). */
        @Volatile var hardActive = false

        fun show(context: Context, pkg: String?, label: String?, reason: Guard.Reason) {
            val i = Intent(context, GuardBlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_PKG, pkg).putExtra(EXTRA_LABEL, label).putExtra(EXTRA_REASON, reason.name)
            runCatching { context.startActivity(i) }.onFailure {
                // Ohne Bedienungshilfe darf Android die Seite evtl. nicht öffnen: dann als Benachrichtigung
                val pi = PendingIntent.getActivity(context, 7, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                GuardEngine.notify(GuardEngine.ID_ALERT, "⛔ ${label ?: "Gesperrt"}", reason.label, pi)
            }
        }

        fun message(context: Context, from: String, text: String) {
            val i = Intent(context, GuardBlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_MESSAGE, text).putExtra(EXTRA_FROM, from)
            val pi = PendingIntent.getActivity(context, 8, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, GuardEngine.CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("💬 Nachricht von $from").setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(pi).setFullScreenIntent(pi, true).setAutoCancel(true).build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_MESSAGE, n) }
            runCatching { context.startActivity(i) }
        }
    }

    private var pkg by mutableStateOf<String?>(null)
    private var label by mutableStateOf<String?>(null)
    private var reason by mutableStateOf(Guard.Reason.LOCKED)
    private var message by mutableStateOf<String?>(null)
    private var from by mutableStateOf<String?>(null)

    private fun read(i: Intent) {
        pkg = i.getStringExtra(EXTRA_PKG)
        label = i.getStringExtra(EXTRA_LABEL)
        reason = runCatching { Guard.Reason.valueOf(i.getStringExtra(EXTRA_REASON) ?: "") }.getOrDefault(Guard.Reason.LOCKED)
        message = i.getStringExtra(EXTRA_MESSAGE)
        from = i.getStringExtra(EXTRA_FROM)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); read(intent)
        if (Guard.hardLock(reason) && message == null && visible) enterHardLock()
    }

    override fun onResume() { super.onResume(); visible = true; if (Guard.hardLock(reason) && message == null) enterHardLock() }
    override fun onPause() { super.onPause(); visible = false }

    // ---------------- Harte Bildschirmsperre (0.14.3) ----------------
    // Als Geräteeigentümer: Sperrmodus (Lock Task) ohne Home, Übersicht, Statusleiste, Benachrichtigungen und
    // ohne Power-Menü (langer Druck: kein Neustart/Ausschalten). Der Powerknopf schaltet das Display weiter an/aus.
    // Erlaubt bleibt nur die Telefon-App (Notruf).
    private var hardLock = false

    private fun enterHardLock() {
        if (!GuardEngine.isDeviceOwner(this)) return
        runCatching {
            val d = getSystemService(android.app.admin.DevicePolicyManager::class.java)
            val a = android.content.ComponentName(this, de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver::class.java)
            // Telefon/Notruf und die von den Eltern als „Immer erlaubt“ markierten Apps (bei jedem Anzeigen neu, 0.14.6)
            val allowed = GuardEngine.lockTaskAllowed().filter { p -> p == packageName || runCatching { packageManager.getPackageInfo(p, 0) }.isSuccess }
            // 0.24.0: Läuft schon die Ausschaltsperre, nur verschärfen. Würde die Paketliste kleiner, beendete Android auch
            // diesen Sperrbildschirm; gesperrte Apps sind ohnehin angehalten, und ohne Home/Übersicht führt kein Weg hinaus.
            val running = KeyLock.pinnedByPower(this)
            if (!running) d.setLockTaskPackages(a, allowed.toTypedArray())
            if (hardLock) return@runCatching
            hardActive = true
            if (android.os.Build.VERSION.SDK_INT >= 28) d.setLockTaskFeatures(a, android.app.admin.DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            d.setStatusBarDisabled(a, true)
            if (!running) startLockTask()
            hardLock = true
        }.onFailure { hardActive = hardLock }   // beim nächsten Anzeigen neu versuchen
    }

    private fun leaveHardLock() {
        if (!hardLock) return
        hardLock = false
        hardActive = false
        // Immer lösen: nach einem App-Neustart während der Sperre gehört die Fixierung dieser Seite, und Android ließe sie sonst nicht schließen.
        // Die Ausschaltsperre beginnt danach neu (KeyLock.restore).
        runCatching { stopLockTask() }
        runCatching {
            val d = getSystemService(android.app.admin.DevicePolicyManager::class.java)
            val a = android.content.ComponentName(this, de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver::class.java)
            d.setStatusBarDisabled(a, false)
            // Infoscreen-Kiosk nicht stören: nur zurücksetzen, wenn kein Kiosk die Geräteverwaltung nutzt
            if (!getSharedPreferences("kiosk", MODE_PRIVATE).getBoolean("kioskOwner", false) && !KeyLock.powerActive(this)) d.setLockTaskPackages(a, emptyArray())
        }
        KeyLock.restore(this)
    }

    override fun finish() { leaveHardLock(); super.finish() }
    override fun onDestroy() { leaveHardLock(); super.onDestroy() }

    /** Während der Bildschirmsperre alle Tasten schlucken (Lautstärke, Kamera, Assistent …) – Power regelt Android selbst. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        if (Guard.hardLock(reason) && message == null && keyCode != android.view.KeyEvent.KEYCODE_POWER) true else super.onKeyDown(keyCode, event)
    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        if (Guard.hardLock(reason) && message == null && keyCode != android.view.KeyEvent.KEYCODE_POWER) true else super.onKeyUp(keyCode, event)
    override fun onKeyLongPress(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        if (Guard.hardLock(reason) && message == null && keyCode != android.view.KeyEvent.KEYCODE_POWER) true else super.onKeyLongPress(keyCode, event)

    private fun home() {
        runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            // Bei der Bildschirmsperre führt Zurück nirgendwohin
            override fun handleOnBackPressed() { if (!Guard.hardLock(reason)) home() }
        })
        setContent {
            FamilyplanerTheme {
                val tick by GuardEngine.tick.collectAsState()
                val rules by GuardEngine.rules.collectAsState()
                val msg = message
                if (msg != null) { MessageScreen(from ?: "Mama oder Papa", msg) { message = null; finish() }; return@FamilyplanerTheme }
                // Nicht mehr gesperrt (Freigabe kam an)? Dann zurück zur App bzw. schließen.
                LaunchedEffect(tick, rules) {
                    // 0.24.0: nicht die eigene Kinder-Startseite – der Familyplaner ist immer erlaubt, die Sperre schloss sich dann selbst
                    val d = GuardEngine.decide(pkg ?: GuardEngine.foreground?.takeIf { it != packageName && GuardEngine.isLauncher(it) })
                    if (d.allowed) {
                        pkg?.let { p -> packageManager.getLaunchIntentForPackage(p)?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
                        finish()
                    }
                }
                BlockScreen()
            }
        }
    }

    @Composable
    private fun MessageScreen(from: String, text: String, onOk: () -> Unit) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F766E)))).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("💬", fontSize = 64.sp)
                Text("Nachricht von $from", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(text, color = Color.White, fontSize = 26.sp, textAlign = TextAlign.Center)
                Button(onClick = onOk) { Text("OK") }
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BlockScreen() {
        val scope = rememberCoroutineScope()
        var pinOpen by remember { mutableStateOf(false) }
        var askOpen by remember { mutableStateOf(false) }
        var info by remember { mutableStateOf<String?>(null) }
        val rules = GuardEngine.rules.collectAsState().value
        val screen = Guard.hardLock(reason)
        val always = rules?.apps?.filter { it.mode == AppMode.ALWAYS }.orEmpty()
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF312E81), Color(0xFF1E1B4B)))), contentAlignment = Alignment.Center) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (reason) { Guard.Reason.BLOCKED_TIME -> "🌙"; Guard.Reason.DAILY_LIMIT, Guard.Reason.APP_LIMIT -> "⏳"; else -> "🔒" }, fontSize = 72.sp)
                label?.let { Text(it, color = Color.White.copy(alpha = .8f), fontSize = 18.sp) }
                Text(reason.label, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                rules?.lockMessage?.takeIf { reason == Guard.Reason.LOCKED }?.let { Text(it, color = Color.White, textAlign = TextAlign.Center) }
                if (reason == Guard.Reason.BLOCKED_TIME) GuardEngine.rules.value?.let { r ->
                    Guard.activeWindow(r, java.time.LocalDateTime.now())?.let { w -> Text("${w.label ?: "Sperrzeit"} bis ${w.to} Uhr", color = Color.White.copy(alpha = .85f)) }
                }
                info?.let { Text(it, color = Color(0xFFBBF7D0), textAlign = TextAlign.Center) }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { askOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("🙋 Mama oder Papa fragen") }
                OutlinedButton(onClick = { pinOpen = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("🔑 Eltern-PIN eingeben") }
                if (!screen) OutlinedButton(onClick = { home() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("Zum Startbildschirm") }
                // Notruf immer erreichbar (0.14.6)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("112" to "🚑 Notruf 112", "110" to "🚓 Polizei 110").forEach { (nr, text) ->
                        Button(onClick = { runCatching { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$nr")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)), modifier = Modifier.weight(1f)) { Text(text, maxLines = 1, softWrap = false) }
                    }
                }
                Text("Immer erlaubt", color = Color.White.copy(alpha = .7f), modifier = Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { runCatching { startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, label = { Text("📞 Telefon", color = Color.White) })
                    if (!screen) AssistChip(onClick = { startActivity(Intent(this@GuardBlockActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() },
                        label = { Text("🏠 Familyplaner", color = Color.White) })
                }
                if (always.isNotEmpty()) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    always.forEach { a ->
                        // Bei harter Sperre bleibt der Sperrbildschirm darunter (Zurück führt wieder hierher)
                        AssistChip(onClick = { packageManager.getLaunchIntentForPackage(a.pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); if (!screen) finish() } },
                            label = { Text(a.label ?: a.pkg.substringAfterLast('.'), color = Color.White) })
                    }
                }
            }
        }
        if (pinOpen) PinDialog(onDismiss = { pinOpen = false }) { pin, minutes, onlyApp, done ->
            scope.launch {
                val r = GuardEngine.pinUnlock(pin, if (onlyApp) pkg else null, minutes)
                done(r.message ?: if (r.ok) null else "Falsche PIN.")
                if (r.ok) { pinOpen = false; info = if (screen) "Entsperrt ✓" else "Freigegeben ✓" }
            }
        }
        if (askOpen) AskDialog(onDismiss = { askOpen = false }) { kind, minutes, text ->
            scope.launch { GuardEngine.request(kind, minutes, pkg, text) }
            askOpen = false
            info = "Anfrage gesendet – du bekommst Bescheid, sobald Mama oder Papa antworten."
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PinDialog(onDismiss: () -> Unit, onSubmit: (String, Int, Boolean, (String?) -> Unit) -> Unit) {
        var pin by remember { mutableStateOf("") }
        var minutes by remember { mutableStateOf(30) }
        var onlyApp by remember { mutableStateOf(pkg != null) }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Eltern-PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mama oder Papa geben hier die PIN ein.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    if (!Guard.hardLock(reason)) {
                        Text("Wie lange freigeben?", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Guard.PIN_MINUTES.forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                        }
                    }
                    if (pkg != null && !Guard.hardLock(reason) && reason != Guard.Reason.APP_PIN) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(onlyApp, { onlyApp = it }); Text("Nur ${label ?: "diese App"}")
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && Guard.validPin(pin), onClick = {
                    busy = true; error = null
                    onSubmit(pin, minutes, onlyApp) { e -> busy = false; error = e; pin = "" }
                }) { Text(if (Guard.hardLock(reason)) "Entsperren" else "Freigeben") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        )
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun AskDialog(onDismiss: () -> Unit, onSend: (GuardRequestKind, Int, String) -> Unit) {
        val defaultKind = when (reason) {
            Guard.Reason.APP_BLOCKED, Guard.Reason.APP_PIN, Guard.Reason.NEW_APP, Guard.Reason.APP_LIMIT -> GuardRequestKind.APP
            Guard.Reason.DAILY_LIMIT -> GuardRequestKind.MORE_TIME
            else -> GuardRequestKind.UNLOCK
        }
        var kind by remember { mutableStateOf(defaultKind) }
        var minutes by remember { mutableStateOf(30) }
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Freigabe anfragen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GuardRequestKind.entries.filter { it != GuardRequestKind.APP || pkg != null }.forEach { k ->
                            FilterChip(kind == k, { kind = k }, label = { Text(if (k == GuardRequestKind.APP) (label ?: k.label) else k.label, maxLines = 1, softWrap = false) })
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 60).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                    }
                    OutlinedTextField(text, { text = it.take(200) }, label = { Text("Warum? (optional)") })
                }
            },
            confirmButton = { TextButton(onClick = { onSend(kind, minutes, text) }) { Text("Senden") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        )
    }
}
