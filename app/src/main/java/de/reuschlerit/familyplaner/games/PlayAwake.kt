package de.reuschlerit.familyplaner.games

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay

/**
 * 0.19.8: Solange ein Spiel offen ist, bleibt das Display an – auch beim Überlegen oder während andere am Zug sind.
 * Liegt das Gerät 30 Minuten unberührt da, gilt wieder die Wartezeit von Android (sonst wäre der Akku morgens leer).
 */
object PlayAwake {
    private const val IDLE_MS = 30 * 60_000L
    @Volatile private var last = 0L
    fun touched() { last = SystemClock.elapsedRealtime() }
    internal fun awake() = SystemClock.elapsedRealtime() - last < IDLE_MS
}

@Composable
fun KeepScreenOnWhilePlaying() {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        PlayAwake.touched()
        while (true) { view.keepScreenOn = PlayAwake.awake(); delay(2_000) }
    }
    DisposableEffect(Unit) { onDispose { view.keepScreenOn = false } }
}
