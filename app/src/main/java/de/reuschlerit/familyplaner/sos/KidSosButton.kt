package de.reuschlerit.familyplaner.sos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * SOS-Knopf im Kinder-Modus.
 * - Kurz drücken: SOS-Meldung an die Eltern ([onTap]).
 * - 1 Sekunde halten (Timerkreis läuft um den Knopf): [onHold] – Meldung, Anruf, lauter Alarm.
 * - Läuft der Alarm, löst ein kurzer Druck [onStopRequest] aus (Beenden, ggf. mit PIN).
 *
 * Der Timer läuft über die Bildwiederholung statt über Compose-Animationen, damit er auch funktioniert,
 * wenn am Handy „Animationen entfernen“ eingeschaltet ist.
 */
@Composable
fun KidSosButton(modifier: Modifier = Modifier, onTap: () -> Unit, onHold: () -> Unit, onStopRequest: (() -> Unit)? = null) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val alarm by SosAlarm.active.collectAsStateWithLifecycle()
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val currentTap by rememberUpdatedState(onTap)
    val currentHold by rememberUpdatedState(onHold)
    val currentStop by rememberUpdatedState(onStopRequest)
    val alarmNow by rememberUpdatedState(alarm)
    LaunchedEffect(alarm) { progress = 0f }

    Box(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                if (alarmNow) {
                    if (waitForUpOrCancellation() != null) currentStop?.invoke() ?: SosAlarm.stop(context)
                    return@awaitEachGesture
                }
                var held = false
                val job = scope.launch {
                    val start = withFrameNanos { it }
                    while (true) {
                        val now = withFrameNanos { it }
                        progress = ((now - start) / 1_000_000_000f).coerceAtMost(1f)
                        if (progress >= 1f) break
                    }
                    held = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentHold()
                }
                val up = waitForUpOrCancellation()
                if (!held) {
                    job.cancel()
                    if (up != null) currentTap()
                }
                progress = 0f
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { if (alarm) 1f else progress },
            color = Color(0xFFC62828), trackColor = Color(0x33C62828), strokeWidth = 8.dp, strokeCap = StrokeCap.Round,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().padding(14.dp).clip(CircleShape).background(if (alarm) Color(0xFF8E0000) else Color(0xFFC62828)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SOS", color = Color.White, fontWeight = FontWeight.Black, fontSize = 34.sp)
                if (alarm) Text("STOPP", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

object SosCall {
    fun hasCallPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Ruft [phone] direkt an (mit Erlaubnis), sonst öffnet sich die Telefon-App mit der Nummer. */
    fun call(context: Context, phone: String) {
        val uri = Uri.parse("tel:" + phone.filter { it.isDigit() || it == '+' })
        val intent = Intent(if (hasCallPermission(context)) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}
