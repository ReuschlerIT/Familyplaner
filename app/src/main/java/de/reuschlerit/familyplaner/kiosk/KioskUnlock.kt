package de.reuschlerit.familyplaner.kiosk

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 0.19.10: Fixierung des Infoscreens lösen – Home-Taste 5 Sekunden halten oder Befehl aus der Eltern-App.
 * Gilt, bis jemand wieder fixiert oder die App bzw. das Gerät neu startet.
 */
object KioskUnlock {
    const val HOLD_MS = 5_000L
    /** 0.19.11: So lange bleibt die Home-Taste nach einer Berührung sichtbar. */
    private const val SHOW_MS = 8_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()
    private val _holding = MutableStateFlow(false)
    val holding: StateFlow<Boolean> = _holding.asStateFlow()

    private var hide: Job? = null
    private val _shown = MutableStateFlow(false)
    /** Home-Taste sichtbar? Sonst ist sie ausgeblendet und nimmt keine Berührung an. */
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    /** Bildschirm berührt: Home-Taste zeigen und nach [SHOW_MS] wieder ausblenden. */
    fun touched() {
        _shown.value = true
        hide?.cancel()
        hide = scope.launch { delay(SHOW_MS); _shown.value = false }
    }

    fun set(unlocked: Boolean) { hold(false); _unlocked.value = unlocked }

    /** Home-Taste gedrückt (true) oder losgelassen (false). */
    fun hold(down: Boolean) {
        job?.cancel(); job = null
        _holding.value = down && !_unlocked.value
        if (_holding.value) job = scope.launch { delay(HOLD_MS); _holding.value = false; _unlocked.value = true }
    }
}

/**
 * Echte Home-Taste am Gehäuse: Android meldet sie nur einer Bedienungshilfe. Es wird ausschließlich diese eine Taste
 * beachtet, und nur auf Infoscreens; alle Tasten laufen unverändert weiter. Eingeschaltet wird der Dienst von Hand.
 */
class HomeKeyService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = KioskUnlock.hold(false)
    override fun onDestroy() { KioskUnlock.hold(false); super.onDestroy() }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME || !Kiosk.isInfoscreen(this)) return false
        if (event.action == KeyEvent.ACTION_UP) KioskUnlock.hold(false)
        else if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) KioskUnlock.hold(true)
        return false
    }
}

/** Liegt über dem Infoscreen: kleine Home-Taste zum Halten, gelöst eine Leiste mit den nächsten Schritten. */
@Composable
fun KioskUnlockOverlay() {
    val context = LocalContext.current
    val unlocked by KioskUnlock.unlocked.collectAsStateWithLifecycle()
    val holding by KioskUnlock.holding.collectAsStateWithLifecycle()
    val screenOff by ScreenPower.off.collectAsStateWithLifecycle()
    val shown by KioskUnlock.shown.collectAsStateWithLifecycle()
    if (!holding && !unlocked && (screenOff || !shown)) return
    var hint by remember { mutableStateOf(false) }
    if (hint && !holding) LaunchedEffect(Unit) { delay(2_500); hint = false }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(holding) {
        progress.snapTo(0f)
        if (holding) progress.animateTo(1f, tween(KioskUnlock.HOLD_MS.toInt(), easing = LinearEasing))
    }
    Box(Modifier.fillMaxSize()) {
        if (unlocked) Surface(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
            shape = MaterialTheme.shapes.large, tonalElevation = 3.dp, shadowElevation = 6.dp,
        ) { UnlockedBar(context as? Activity) }
        else Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (holding || hint) Text(
                if (holding) "Weiter halten: Fixierung wird gelöst …" else "Zum Entsperren 5 Sekunden halten",
                color = Color.White, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.75f), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
            )
            Box(
                Modifier.size(56.dp).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        hint = true
                        KioskUnlock.hold(true)
                        try {
                            do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                        } finally { KioskUnlock.hold(false); KioskUnlock.touched() }
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(38.dp).background(Color.Black.copy(alpha = if (holding) 0.75f else 0.28f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Home, "Home-Taste: 5 Sekunden halten zum Entsperren", Modifier.size(22.dp), tint = Color.White.copy(alpha = if (holding) 1f else 0.7f))
                }
                if (holding) CircularProgressIndicator(progress = { progress.value }, modifier = Modifier.size(50.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnlockedBar(a: Activity?) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🔓 Fixierung gelöst", fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Button(onClick = { KioskUnlock.set(false) }) { Text("Wieder fixieren") }
            if (a != null) {
                OutlinedButton(onClick = { Kiosk.openHome(a) }) { Text("Startbildschirm") }
                OutlinedButton(onClick = { runCatching { a.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text("Einstellungen") }
                // Nur bei Geräten mit echter Home-Taste sinnvoll
                if (remember { KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_HOME) }) TextButton(onClick = {
                    runCatching { a.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Gehäuse-Taste einrichten") }
            }
        }
    }
}
