package de.reuschlerit.familyplaner.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Kurze Rückmeldung unten am Bildschirm („Status gesetzt ✓“), nachdem etwas erledigt wurde.
 * Aufruf von überall: `Feedback.show("…")`. Gleiche Meldungen kurz hintereinander erscheinen nur einmal.
 */
object Feedback {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()
    private var last: Pair<String, Long>? = null

    fun show(text: String) {
        val now = System.currentTimeMillis()
        val l = last
        if (l != null && l.first == text && now - l.second < 1500) return
        last = text to now
        _messages.tryEmit(text)
    }
}

/** Zeigt die Meldungen aus [Feedback] etwa 2 Sekunden lang an. */
@Composable
fun FeedbackHost(modifier: Modifier = Modifier) {
    val state = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        Feedback.messages.collect { msg ->
            state.currentSnackbarData?.dismiss()
            state.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }
    SnackbarHost(state, modifier) { data ->
        Snackbar(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        ) { Text(data.visuals.message) }
    }
}
