package de.reuschlerit.familyplaner.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.delay
import javax.inject.Inject

/** Anrufbildschirm: klingeln (Annehmen/Ablehnen), Verbindungsaufbau, Gespräch (Stumm, Lautsprecher, Auflegen). */
@AndroidEntryPoint
class CallActivity : ComponentActivity() {
    @Inject lateinit var calls: CallManager
    @Inject lateinit var api: de.reuschlerit.familyplaner.data.ApiClient

    private var pending: (() -> Unit)? = null
    private var onDenied: (() -> Unit)? = null
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending?.invoke() else {
            Toast.makeText(this, "Ohne Mikrofon-Erlaubnis geht kein Anruf.", Toast.LENGTH_LONG).show()
            onDenied?.invoke()
        }
        pending = null; onDenied = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handle(intent)
        setContent {
            FamilyplanerTheme {
                val st by calls.state.collectAsStateWithLifecycle()
                LaunchedEffect(st.phase) { if (st.phase == CallManager.Phase.IDLE) { delay(300); if (calls.state.value.phase == CallManager.Phase.IDLE) finish() } }
                // Ohne die Server-Adresse zeigt MemberAvatar nur die Initialen statt des Profilbilds.
                CompositionLocalProvider(LocalMediaUrl provides { id, thumb -> api.mediaUrl(id, thumb) }) { CallUi(st,
                    onAccept = { st.callId?.let { id -> withMic({ calls.accept(id) }, { calls.decline(id) }) } },
                    onDecline = { st.callId?.let { calls.decline(it) } },
                    onHangup = { calls.hangup() },
                    onMute = { calls.toggleMute() },
                    onRoute = { calls.selectRoute(it) },
                    onClose = { finish() }) }
            }
        }
    }

    // Solange der Anrufbildschirm zu sehen ist, verdeckt kein Klingel-Banner die Knöpfe.
    override fun onResume() {
        super.onResume()
        if (calls.state.value.phase == CallManager.Phase.INCOMING) CallNotifier.hideIncoming(this)
    }

    override fun onPause() {
        super.onPause()
        val st = calls.state.value
        if (st.phase == CallManager.Phase.INCOMING && !isFinishing) st.callId?.let { CallNotifier.restoreIncoming(this, it) }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        // Lautstärketasten beim Klingeln: wie beim Telefon nur den Klingelton stummschalten
        if ((keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP) && calls.state.value.phase == CallManager.Phase.INCOMING) {
            calls.silenceRinging(); return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        when (i?.action) {
            ACTION_ANSWER -> i.getStringExtra(EXTRA_CALL)?.let { id -> withMic({ calls.accept(id) }, { calls.decline(id) }) }
            ACTION_CALL -> i.getStringExtra(EXTRA_MEMBER)?.let { m -> withMic({ calls.startCall(m) }, { finish() }) }
        }
    }

    private fun withMic(action: () -> Unit, denied: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else { pending = action; onDenied = denied; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    companion object {
        const val ACTION_SHOW = "de.reuschlerit.familyplaner.call.SHOW"
        const val ACTION_ANSWER = "de.reuschlerit.familyplaner.call.ANSWER"
        const val ACTION_CALL = "de.reuschlerit.familyplaner.call.CALL"
        const val EXTRA_CALL = "callId"
        const val EXTRA_MEMBER = "memberId"

        fun showIntent(context: Context, callId: String) = Intent(context, CallActivity::class.java).setAction(ACTION_SHOW).putExtra(EXTRA_CALL, callId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun answerIntent(context: Context, callId: String) = Intent(context, CallActivity::class.java).setAction(ACTION_ANSWER).putExtra(EXTRA_CALL, callId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /**
         * Anruf vom Infoscreen: im selben Task öffnen. Im angehefteten Zustand (Kioskmodus) blockiert Android
         * Aktivitäten in einem anderen Task – so bleibt der Anruf möglich und kehrt danach zum Infoscreen zurück.
         */
        fun callInTask(activity: android.app.Activity, memberId: String) {
            activity.startActivity(Intent(activity, CallActivity::class.java).setAction(ACTION_CALL).putExtra(EXTRA_MEMBER, memberId))
        }

        /** App-Anruf an ein Familienmitglied starten. */
        fun call(context: Context, memberId: String) {
            context.startActivity(Intent(context, CallActivity::class.java).setAction(ACTION_CALL).putExtra(EXTRA_MEMBER, memberId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }
}

@Composable
private fun CallUi(
    st: CallManager.State,
    onAccept: () -> Unit, onDecline: () -> Unit, onHangup: () -> Unit,
    onMute: () -> Unit, onRoute: (CallRoute) -> Unit, onClose: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(st.phase) { while (st.phase == CallManager.Phase.ACTIVE) { now = System.currentTimeMillis(); delay(1000) } }
    val status = when (st.phase) {
        CallManager.Phase.OUTGOING -> "Klingelt …"
        CallManager.Phase.INCOMING -> "ruft dich an (App-Anruf)"
        CallManager.Phase.CONNECTING -> "Verbinde …"
        CallManager.Phase.ACTIVE -> ((now - st.since) / 1000).let { "%d:%02d".format(it / 60, it % 60) }
        CallManager.Phase.ENDED -> st.message ?: "Anruf beendet."
        CallManager.Phase.IDLE -> "Kein Anruf"
    }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1F4E45), Color(0xFF0F2A25)))).systemBarsPadding(),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MemberAvatar(st.peer, 140.dp)
            Spacer(Modifier.height(20.dp))
            Text(st.peer?.name ?: st.peerName ?: "Familie", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(status, color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (st.phase) {
                CallManager.Phase.INCOMING -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundButton(Icons.Default.CallEnd, "Ablehnen", Color(0xFFD32F2F), onDecline)
                    RoundButton(Icons.Default.Call, "Annehmen", Color(0xFF2E7D32), onAccept)
                }
                CallManager.Phase.OUTGOING, CallManager.Phase.CONNECTING, CallManager.Phase.ACTIVE -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        RoundButton(if (st.muted) Icons.Default.MicOff else Icons.Default.Mic, if (st.muted) "Stumm" else "Mikrofon", if (st.muted) Color.White else Color(0x33FFFFFF), onMute, dark = st.muted)
                        RouteButton(st, onRoute)
                    }
                    Spacer(Modifier.height(32.dp))
                    RoundButton(Icons.Default.CallEnd, "Auflegen", Color(0xFFD32F2F), onHangup)
                }
                else -> OutlinedButton(onClick = onClose) { Text("Schließen", color = Color.White) }
            }
        }
    }
}

/** Ohne Headset schaltet der Knopf den Lautsprecher um; mit Headset öffnet er die Auswahl. */
@Composable
private fun RouteButton(st: CallManager.State, onRoute: (CallRoute) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val headset = st.routes.any { it == CallRoute.BLUETOOTH || it == CallRoute.WIRED }
    if (!headset) {
        val on = st.route == CallRoute.SPEAKER
        RoundButton(routeIcon(CallRoute.SPEAKER), "Lautsprecher", if (on) Color.White else Color(0x33FFFFFF), { onRoute(if (on) CallRoute.PHONE else CallRoute.SPEAKER) }, dark = on)
        return
    }
    Box {
        val on = st.route != CallRoute.PHONE
        RoundButton(routeIcon(st.route), st.route.label, if (on) Color.White else Color(0x33FFFFFF), { open = true }, dark = on)
        DropdownMenu(open, { open = false }) {
            st.routes.forEach { r ->
                DropdownMenuItem(
                    text = { Text(r.label) },
                    leadingIcon = { Icon(routeIcon(r), null) },
                    trailingIcon = { if (r == st.route) Icon(Icons.Default.Check, "ausgewählt") },
                    onClick = { open = false; onRoute(r) },
                )
            }
        }
    }
}

private fun routeIcon(r: CallRoute): ImageVector = when (r) {
    CallRoute.PHONE -> Icons.Default.PhoneAndroid
    CallRoute.SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp
    CallRoute.WIRED -> Icons.Default.Headset
    CallRoute.BLUETOOTH -> Icons.Default.BluetoothAudio
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit, dark: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick = onClick, shape = CircleShape, color = color, modifier = Modifier.size(76.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, label, tint = if (dark) Color(0xFF0F2A25) else Color.White, modifier = Modifier.size(36.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 15.sp)
    }
}
