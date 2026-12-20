package de.reuschlerit.familyplaner.ui.screens

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import kotlinx.coroutines.delay
import java.io.File

/** Aufnahme einer Sprachnachricht (AAC in MP4, gut komprimiert). */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean = runCatching {
        val f = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(64_000)
        r.setAudioSamplingRate(44_100)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        recorder = r
        file = f
        startedAt = System.currentTimeMillis()
        true
    }.getOrDefault(false)

    /** Beendet die Aufnahme. Liefert Datei und Dauer, oder null bei Abbruch / zu kurzer Aufnahme. */
    fun stop(cancel: Boolean): Pair<File, Long>? {
        val r = recorder ?: return null
        val duration = System.currentTimeMillis() - startedAt
        runCatching { r.stop() }
        r.release()
        recorder = null
        val f = file
        if (cancel || duration < 800 || f == null) { f?.delete(); return null }
        return f to duration
    }
}

fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Wiedergabe einer Sprachnachricht mit Fortschritt und Geschwindigkeit 1× / 1,5× / 2×. */
@Composable
fun VoicePlayer(vm: FamilyViewModel, mediaId: String, durationMs: Long?, tint: androidx.compose.ui.graphics.Color) {
    val context = LocalContext.current
    // 0.16.4: dauerhaft auf dem Gerät (früher im Zwischenspeicher, den Android leeren darf)
    val file = remember(mediaId) {
        File(context.filesDir, "chat/audio/$mediaId.m4a").also { f ->
            val old = File(context.cacheDir, "audio/$mediaId.m4a")
            if (!f.exists() && old.exists()) { f.parentFile?.mkdirs(); old.renameTo(f) }
        }
    }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1f) }
    val total = player?.duration?.takeIf { it > 0 }?.toLong() ?: durationMs ?: 0L

    DisposableEffect(mediaId) { onDispose { player?.release(); player = null } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { position = it.currentPosition }
            delay(200)
        }
    }

    fun startPlayback() {
        val p = player ?: MediaPlayer().apply {
            setDataSource(file.absolutePath)
            prepare()
            setOnCompletionListener { playing = false; position = 0 }
        }.also { player = it }
        if (Build.VERSION.SDK_INT >= 23) runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }
        p.start()
        playing = true
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(min = 200.dp)) {
        IconButton(onClick = {
            when {
                playing -> { player?.pause(); playing = false }
                file.exists() -> startPlayback()
                else -> {
                    loading = true
                    vm.downloadMedia(mediaId) { bytes ->
                        loading = false
                        if (bytes != null) {
                            file.parentFile?.mkdirs()
                            file.writeBytes(bytes)
                            startPlayback()
                        }
                    }
                }
            }
        }) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Abspielen", tint = tint)
        }
        Column(Modifier.weight(1f)) {
            LinearProgressIndicator(
                progress = { if (total > 0) position.toFloat() / total else 0f },
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            Text(formatDuration(if (playing || position > 0) position.toLong() else total), style = MaterialTheme.typography.labelSmall)
        }
        TextButton(onClick = {
            speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
            if (playing && Build.VERSION.SDK_INT >= 23) player?.let { p -> runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) } }
        }) { Text(if (speed == 1.5f) "1,5×" else "${speed.toInt()}×", style = MaterialTheme.typography.labelMedium) }
    }
}

/** Datei (z. B. PDF) laden und mit einer passenden App öffnen. */
fun openMediaFile(context: Context, vm: FamilyViewModel, mediaId: String, name: String?, onError: (String) -> Unit) {
    val dir = File(context.filesDir, "chat/files").apply { mkdirs() }   // 0.16.4: dauerhaft
    val file = File(dir, (name ?: mediaId).replace(Regex("[^\\w.\\-]"), "_"))
    fun open() {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val mime = context.contentResolver.getType(uri) ?: "application/pdf"
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { onError("Keine App zum Öffnen gefunden.") }
    }
    if (file.exists()) open() else vm.downloadMedia(mediaId) { bytes ->
        if (bytes == null) onError("Datei konnte nicht geladen werden.") else { file.writeBytes(bytes); open() }
    }
}
