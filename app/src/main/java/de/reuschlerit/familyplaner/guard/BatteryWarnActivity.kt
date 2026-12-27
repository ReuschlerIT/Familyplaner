package de.reuschlerit.familyplaner.guard

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme

/**
 * 0.23.0: „Bitte aufladen!“ groß über allem, bei jedem Einschalten des Displays, solange der Akku höchstens 15 % hat
 * und kein Ladegerät steckt (nur mit Kinder-Startseite). Lässt sich wegdrücken; verschwindet beim Anstecken von selbst.
 */
class BatteryWarnActivity : ComponentActivity() {
    private var percent by mutableIntStateOf(0)

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { read(i).let { (p, plugged) -> if (Guard.batteryWarning(p, plugged)) percent = p!! else finish() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        percent = state(this).first ?: 0
        ContextCompat.registerReceiver(this, battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent { FamilyplanerTheme { Warning(percent) { finish() } } }
    }

    /** Display aus oder andere App: beenden, das nächste Einschalten zeigt die Meldung neu. */
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) finish() }
    override fun onDestroy() { runCatching { unregisterReceiver(battery) }; super.onDestroy() }

    companion object {
        private val handler = Handler(Looper.getMainLooper())
        private var shown = false

        private fun read(i: Intent?): Pair<Int?, Boolean> {
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            return (if (level < 0 || scale <= 0) null else level * 100 / scale) to ((i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
        }

        private fun state(c: Context) = read(c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))

        /** Klingelt oder läuft gerade ein Anruf oder Wecker? Dann nicht verdecken. */
        private fun busy(c: Context): Boolean {
            val am = c.getSystemService(AudioManager::class.java)
            return am.mode != AudioManager.MODE_NORMAL || runCatching {
                am.activePlaybackConfigurations.any { it.audioAttributes.usage in listOf(AudioAttributes.USAGE_ALARM, AudioAttributes.USAGE_NOTIFICATION_RINGTONE) }
            }.getOrDefault(false)
        }

        /** Display an ([Intent.ACTION_SCREEN_ON]) oder entsperrt: höchstens einmal je Einschalten zeigen. */
        fun onScreen(c: Context, action: String?) {
            if (action == Intent.ACTION_SCREEN_ON) shown = false
            handler.removeCallbacksAndMessages(null)
            // kurz warten: Anruf oder Wecker, die das Display einschalten, sollen Vorrang haben
            handler.postDelayed({
                val (p, plugged) = state(c)
                if (shown || !Guard.batteryWarning(p, plugged) || busy(c)) return@postDelayed
                shown = true
                runCatching { c.startActivity(Intent(c, BatteryWarnActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
                    .onFailure { android.util.Log.w("FPGuard", "Akku-Meldung nicht möglich", it) }
            }, 600)
        }
    }
}

@Composable
private fun Warning(percent: Int, onClose: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFDC2626), Color(0xFF7F1D1D)))).systemBarsPadding().padding(24.dp)) {
        val wide = maxWidth > maxHeight
        val icon = if (wide) minOf(maxHeight * .8f, maxWidth * .35f) else minOf(maxWidth * .75f, maxHeight * .38f)
        val content: @Composable ColumnScope.() -> Unit = {
            Text("Akku fast leer!", color = Color.White, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Text("$percent %", color = Color(0xFFFDE047), fontSize = 72.sp, lineHeight = 80.sp, fontWeight = FontWeight.Black)
            Text("Bitte jetzt das Ladegerät anschließen.", color = Color.White, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Button(onClose, Modifier.padding(top = 24.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(30.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF991B1B))) {
                Text("Okay, mache ich", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            PlugIcon(Modifier.size(icon))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        } else Column(Modifier.fillMaxWidth().align(Alignment.Center).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            PlugIcon(Modifier.size(icon)); Spacer(Modifier.height(16.dp)); content()
        }
    }
}

/** Stecker mit Blitz, gezeichnet auf einem Feld von 100 × 100. */
@Composable
private fun PlugIcon(modifier: Modifier) = Canvas(modifier.semantics { contentDescription = "Stecker mit Blitz" }) {
    withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
        val metal = Color(0xFFE5E7EB)
        drawRoundRect(metal, Offset(32f, 2f), Size(9f, 26f), CornerRadius(4f))
        drawRoundRect(metal, Offset(59f, 2f), Size(9f, 26f), CornerRadius(4f))
        drawLine(Color.White, Offset(50f, 78f), Offset(50f, 98f), 8f, StrokeCap.Round)
        drawPath(Path().apply {
            moveTo(18f, 24f); lineTo(82f, 24f); lineTo(82f, 48f)
            cubicTo(82f, 70f, 68f, 82f, 50f, 82f); cubicTo(32f, 82f, 18f, 70f, 18f, 48f); close()
        }, Color.White)
        val bolt = Path().apply { moveTo(55f, 29f); lineTo(35f, 56f); lineTo(48f, 56f); lineTo(44f, 76f); lineTo(65f, 47f); lineTo(52f, 47f); close() }
        drawPath(bolt, Color(0xFFFACC15))
        drawPath(bolt, Color(0xFFB45309), style = Stroke(1.5f))
    }
}
