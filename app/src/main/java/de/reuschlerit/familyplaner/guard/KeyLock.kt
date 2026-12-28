package de.reuschlerit.familyplaner.guard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.kiosk.KioskAdminReceiver
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.launch

/**
 * 0.24.0: Ausschalten und Lautstärketasten nur mit Eltern-PIN.
 *
 * Ausschalten: Als Geräteeigentümer mit Kinder-Startseite läuft das Gerät im Sperrmodus (Lock Task) mit ALLEN Paketen und allen
 * Funktionen außer Ausschaltmenü, Schnelleinstellungen und App-Übersicht – Startseite, Benachrichtigungen und Sperrbildschirm gehen normal weiter.
 * Ohne Geräteeigentümer schließt die Bedienungshilfe das Menü, sobald es erscheint.
 *
 * Lautstärke: Die Bedienungshilfe schluckt die Tasten. (Bewusst nicht DISALLOW_ADJUST_VOLUME: das schaltet das Gerät stumm
 * und würde auch die Lautstärke-Befehle der Eltern verhindern.)
 */
object KeyLock {
    private const val PREF = "powerLock"
    private fun prefs(c: Context) = c.getSharedPreferences("guard", Context.MODE_PRIVATE)
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    private fun admin(c: Context) = ComponentName(c, KioskAdminReceiver::class.java)
    private fun locked() = Guard.powerLocked(GuardEngine.rules.value, System.currentTimeMillis())
    private fun hardLocked() = GuardBlockActivity.hardActive || GuardEngine.rules.value != null && GuardEngine.decide(null).let { !it.allowed && Guard.hardLock(it.reason) }
    private fun pinned(c: Context) = c.getSystemService(ActivityManager::class.java).lockTaskModeState == ActivityManager.LOCK_TASK_MODE_LOCKED

    /** Ist das Gerät gerade durch die Ausschaltsperre fixiert? */
    fun pinnedByPower(c: Context) = powerActive(c) && pinned(c)

    /** Hält der Kinderschutz die Fixierung? */
    fun powerActive(c: Context) = prefs(c).getBoolean(PREF, false)

    // ---------------- Ausschalten ----------------

    /** Richtlinien setzen bzw. zurücknehmen (bei jeder Regeländerung und alle 30 s, damit Freigaben ablaufen). */
    fun applyPower(c: Context) {
        if (Build.VERSION.SDK_INT < 28 || !GuardEngine.isDeviceOwner(c) || GuardBlockActivity.hardActive) return
        if (c.getSharedPreferences("kiosk", Context.MODE_PRIVATE).getBoolean("kioskOwner", false)) return
        val r = GuardEngine.rules.value
        val want = r != null && r.enabled && r.launcher && r.powerPin && prefs(c).getBoolean("launcher", false)
        val d = dpm(c); val a = admin(c)
        runCatching {
            if (!want) {
                if (powerActive(c)) { d.setLockTaskPackages(a, emptyArray()); prefs(c).edit().putBoolean(PREF, false).apply() }
                return
            }
            // Ohne LOCK_TASK_FEATURE_OVERVIEW: damit legt Android 17 die App-Übersicht ungefragt über die offene App (z. B. beim Wechsel in den Dunkelmodus)
            var f = DevicePolicyManager.LOCK_TASK_FEATURE_HOME or
                DevicePolicyManager.LOCK_TASK_FEATURE_NOTIFICATIONS or DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO or DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD
            if (!locked()) f = f or DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS
            // Nur ergänzen: wird ein Paket entfernt, beendet Android dessen offene App
            val before = d.getLockTaskPackages(a).toSet()
            val all = GuardEngine.allPackages()
            if (!before.containsAll(all)) d.setLockTaskPackages(a, (before + all).toTypedArray())
            if (d.getLockTaskFeatures(a) != f) d.setLockTaskFeatures(a, f)
            prefs(c).edit().putBoolean(PREF, true).apply()
        }.onFailure { android.util.Log.w("FPGuard", "Ausschaltsperre fehlgeschlagen", it) }
    }

    /** Von der Kinder-Startseite: Sperrmodus beginnen, wenn er gebraucht wird und noch nicht läuft. */
    fun enterFrom(a: Activity) {
        if (Build.VERSION.SDK_INT < 28 || !powerActive(a) || pinned(a) || GuardBlockActivity.hardActive) return
        // Ohne Erlaubnis würde Android stattdessen „App anheften?“ fragen
        if (!dpm(a).isLockTaskPermitted(a.packageName)) return
        runCatching { a.startLockTask() }.onFailure { android.util.Log.w("FPGuard", "Fixieren fehlgeschlagen", it) }
    }

    /**
     * Im Sperrmodus liegt der Hersteller-Launcher vorn: Android 17 öffnet dessen (leere) App-Übersicht z. B. beim ersten Wechsel
     * in den Dunkelmodus. Bleibt sie stehen, zurück zur Startseite; beim Wischen ist sie nur einen Moment zu sehen.
     */
    fun onOtherLauncher(c: Context, pkg: String) {
        if (!powerActive(c) || !pinned(c)) return
        handler.postDelayed({
            if (GuardEngine.foreground == pkg && powerActive(c) && pinned(c))
                runCatching { c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, 800)
    }

    /** Nach einer harten Sperre (Sperrzeit, Bildschirmsperre) die Ausschaltsperre wieder herstellen. */
    fun restore(c: Context) {
        val app = c.applicationContext
        if (!powerActive(app)) return
        applyPower(app)
        Handler(Looper.getMainLooper()).postDelayed({
            // Der Sperrmodus beginnt nur auf der Startseite
            if (powerActive(app) && !pinned(app) && !GuardBlockActivity.hardActive)
                runCatching { app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, 500)
    }

    /** Titel des Ausschaltmenüs in der Sprache des Geräts („Telefonoptionen“, „Phone options“ …). */
    private fun menuTitles(c: Context): Set<String> {
        fun text(res: android.content.res.Resources, pkg: String, name: String) =
            runCatching { res.getIdentifier(name, "string", pkg).takeIf { it != 0 }?.let { res.getString(it) } }.getOrNull()
        val ui = runCatching { c.packageManager.getResourcesForApplication("com.android.systemui") }.getOrNull()
        return setOfNotNull(
            text(c.resources, "android", "global_actions"), text(c.resources, "android", "global_action_power_off"),
            ui?.let { text(it, "com.android.systemui", "accessibility_quick_settings_power_menu") },
        ).map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    /** Bedienungshilfe: Ist das neue Fenster das Ausschaltmenü und gesperrt? Dann schließen und nach der PIN fragen. */
    fun onWindow(s: AccessibilityService, pkg: String, cls: String?, title: String?): Boolean {
        if (pkg != "com.android.systemui" && pkg != "android" && !pkg.contains("globalactions")) return false
        val n = cls?.lowercase() ?: return false
        if (!locked()) return false
        // Neuere Android-Versionen nennen nur noch „SystemUIDialog“ – dann entscheidet der Titel
        if (!n.contains("globalactions") && !n.contains("shutdown") && title?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } !in menuTitles(s)) return false
        s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        if (!hardLocked() && !s.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) KeyPinActivity.open(s, Guard.KEY_POWER)
        return true
    }

    // ---------------- Lautstärke ----------------

    private val handler = Handler(Looper.getMainLooper())
    private var lastToast = 0L

    /** Tasten nur dann über die Bedienungshilfe leiten, wenn die Sperre gilt. */
    fun applyVolume() {
        val s = GuardEngine.service ?: return
        val on = Guard.volumeLocked(GuardEngine.rules.value, System.currentTimeMillis())
        handler.post {
            runCatching {
                val i = s.serviceInfo ?: return@runCatching
                val f = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                val want = if (on) i.flags or f else i.flags and f.inv()
                if (want != i.flags) { i.flags = want; s.serviceInfo = i }
            }.onFailure { android.util.Log.w("FPGuard", "Lautstärkesperre fehlgeschlagen", it) }
        }
    }

    private val hold = Runnable { GuardEngine.service?.let { if (!hardLocked()) KeyPinActivity.open(it, Guard.KEY_VOLUME) } }

    fun onKey(c: Context, e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_VOLUME_UP && e.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && e.keyCode != KeyEvent.KEYCODE_VOLUME_MUTE) return false
        if (!Guard.volumeLocked(GuardEngine.rules.value, System.currentTimeMillis())) return false
        // Im Gespräch bleibt die Lautstärke des Hörers einstellbar
        val mode = c.getSystemService(AudioManager::class.java).mode
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return false
        when (e.action) {
            KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) {
                handler.removeCallbacks(hold)
                handler.postDelayed(hold, 1_000)
                val now = SystemClock.elapsedRealtime()
                if (now - lastToast > 4_000) {
                    lastToast = now
                    Toast.makeText(c, "🔒 Lautstärke gesperrt. Eltern: Taste gedrückt halten für PIN.", Toast.LENGTH_SHORT).show()
                }
            }
            KeyEvent.ACTION_UP -> handler.removeCallbacks(hold)
        }
        return true
    }
}

/** Eltern-PIN für eine Taste: [Guard.KEY_POWER] oder [Guard.KEY_VOLUME]. */
class KeyPinActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_KEY = "key"
        fun open(c: Context, key: String) {
            runCatching { c.startActivity(Intent(c, KeyPinActivity::class.java).putExtra(EXTRA_KEY, key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)) }
                .onFailure { android.util.Log.w("FPGuard", "PIN-Eingabe nicht möglich", it) }
        }
    }

    private var key by mutableStateOf(Guard.KEY_VOLUME)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        key = intent.getStringExtra(EXTRA_KEY) ?: Guard.KEY_VOLUME
        setContent { FamilyplanerTheme { key(key) { PinScreen(key == Guard.KEY_POWER) } } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); key = intent.getStringExtra(EXTRA_KEY) ?: Guard.KEY_VOLUME }

    /** Nicht offen liegen lassen: verlassen heißt schließen. */
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PinScreen(power: Boolean) {
        val scope = rememberCoroutineScope()
        val rules by GuardEngine.rules.collectAsState()
        val tick by GuardEngine.tick.collectAsState()
        val free = remember(rules, tick) { System.currentTimeMillis().let { if (power) !Guard.powerLocked(rules, it) else !Guard.volumeLocked(rules, it) } }
        var pin by remember { mutableStateOf("") }
        var minutes by remember { mutableIntStateOf(if (power) Guard.POWER_MINUTES else 5) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        fun submit() {
            if (busy || !Guard.validPin(pin)) return
            busy = true; error = null
            scope.launch {
                val r = GuardEngine.pinUnlock(pin, key, minutes)
                pin = ""; busy = false
                if (!r.ok) error = r.message ?: "Falsche PIN."
            }
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (power) "🔌" else "🔊", fontSize = 56.sp)
                Text(if (power) "Gerät ausschalten" else "Lautstärke ändern", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                if (free) {
                    Text(if (power) "Freigegeben ✓ Jetzt die Ein/Aus-Taste lange drücken (bei manchen Handys zusammen mit „Lauter“) und „Ausschalten“ wählen."
                        else "Freigegeben ✓ Die Lautstärketasten gehen jetzt.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
                    if (power && GuardEngine.service != null) Button(onClick = { GuardEngine.service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }, modifier = Modifier.fillMaxWidth()) { Text("Ausschaltmenü öffnen") }
                } else {
                    Text("Das geht nur mit der Eltern-PIN.", color = MaterialTheme.colorScheme.onBackground)
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("Eltern-PIN") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    if (!power) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 5, 15, 60).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(Guard.minutesText(m), maxLines = 1, softWrap = false) }) }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                    Button(onClick = { submit() }, enabled = !busy && Guard.validPin(pin), modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "Prüfe …" else "${Guard.minutesText(minutes)} freigeben")
                    }
                }
                TextButton(onClick = { finish() }) { Text(if (free) "Schließen" else "Abbrechen") }
            }
        }
    }
}
