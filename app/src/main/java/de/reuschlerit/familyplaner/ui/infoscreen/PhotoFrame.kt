package de.reuschlerit.familyplaner.ui.infoscreen

import android.widget.VideoView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.ui.components.ServerImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 0.16.0: Digitaler Bilderrahmen. Fotos und Videos aus den gewählten Galerie-Alben, mit Übergängen;
 * Uhr, Datum und Familienname bleiben unten sichtbar. Läuft wie der Infoscreen angeheftet im Vollbild.
 */
@Composable
internal fun PhotoFrame(vm: FamilyViewModel, avm: InfoAppsViewModel, cfg: InfoscreenConfig, now: Long, preview: Boolean, onTap: (() -> Unit)?) {
    val photos by avm.photos.collectAsStateWithLifecycle()
    // Reihenfolge stabil halten: Mischen mit festem Startwert, neu nur wenn sich die Auswahl ändert
    val seed = remember { System.currentTimeMillis() }
    val list = remember(photos, cfg.frameAlbums, cfg.frameShuffle, cfg.frameVideos) {
        PhotoFrames.playlist(photos.map { it.id to it.data }, cfg, seed)
    }
    var index by remember { mutableIntStateOf(0) }
    var changes by remember { mutableIntStateOf(0) }
    var prev by remember { mutableStateOf<Pair<String, PhotoData>?>(null) }
    val current = list.getOrNull(if (list.isEmpty()) 0 else index % list.size)
    val progress = remember { Animatable(1f) }
    val effect = PhotoFrames.effect(cfg.frameTransition, changes)
    val context = LocalContext.current
    val mediaUrl = LocalMediaUrl.current

    // Nächstes Foto schon laden, damit der Übergang ohne Lücke läuft
    LaunchedEffect(index, list) {
        list.getOrNull((index + 1) % list.size.coerceAtLeast(1))?.second?.takeIf { it.kind == PhotoKind.IMAGE }?.let { p ->
            mediaUrl(p.mediaId, false)?.let { url -> context.imageLoader.enqueue(ImageRequest.Builder(context).data(url).build()) }
        }
    }
    // Weiterschalten: Fotos nach der eingestellten Zeit, Videos wenn sie zu Ende sind (siehe FrameVideo)
    var videoDone by remember { mutableStateOf(false) }
    fun next() {
        if (list.size < 2) return
        prev = current; index = (index + 1) % list.size; changes++; videoDone = false
    }
    LaunchedEffect(index, list.size, cfg.frameSeconds, current?.second?.kind) {
        if (current?.second?.kind == PhotoKind.VIDEO) return@LaunchedEffect
        delay(cfg.frameSeconds * 1000L)
        next()
    }
    LaunchedEffect(videoDone) { if (videoDone) next() }
    LaunchedEffect(changes) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(if (effect == "KEN_BURNS") 1600 else 1100, easing = FastOutSlowInEasing))
        prev = null
    }

    val tap = Modifier.clickable(remember { MutableInteractionSource() }, null, enabled = onTap != null) { onTap?.invoke() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).then(tap)) {
        val w = with(LocalDensity.current) { maxWidth.toPx() }
        val p = progress.value
        val fit = if (cfg.frameFit == "FIT") ContentScale.Fit else ContentScale.Crop
        // Vorheriges Bild (geht)
        prev?.let { (id, ph) ->
            if (p < 1f) key("prev-$id") {
                FrameImage(ph, fit, Modifier.fillMaxSize().graphicsLayer {
                    when (effect) {
                        "SLIDE" -> translationX = -p * w
                        "ZOOM" -> { scaleX = 1f + 0.3f * p; scaleY = scaleX; alpha = 1f - p }
                        "FLIP" -> { cameraDistance = 12f * density; rotationY = (p * 180f).coerceAtMost(90f); alpha = if (p < 0.5f) 1f else 0f }
                        else -> alpha = 1f - p
                    }
                })
            }
        }
        // Aktuelles Bild/Video (kommt)
        current?.let { (id, ph) ->
            key("cur-$id-$changes") {
                val kb = remember { Animatable(0f) }
                if (effect == "KEN_BURNS" && ph.kind == PhotoKind.IMAGE) LaunchedEffect(Unit) { kb.animateTo(1f, tween(cfg.frameSeconds * 1000 + 1500, easing = LinearEasing)) }
                val dir = if (changes % 2 == 0) 1f else -1f
                val layer = Modifier.fillMaxSize().graphicsLayer {
                    when (effect) {
                        "SLIDE" -> translationX = (1f - p) * w
                        "ZOOM" -> { scaleX = 0.85f + 0.15f * p; scaleY = scaleX; alpha = p }
                        "FLIP" -> { cameraDistance = 12f * density; rotationY = if (p < 0.5f) -90f else (p - 1f) * 180f; alpha = if (p < 0.5f) 0f else 1f }
                        "KEN_BURNS" -> { alpha = p; scaleX = 1.05f + 0.12f * kb.value; scaleY = scaleX; translationX = dir * 0.04f * w * (kb.value - 0.5f) }
                        else -> alpha = p
                    }
                }
                if (ph.kind == PhotoKind.VIDEO) FrameVideo(vm, ph, cfg.frameVideoSound, cfg.frameFit == "FIT", layer) { videoDone = true }
                else FrameImage(ph, fit, layer)
            }
        }
        if (list.isEmpty()) Text(
            if (cfg.frameAlbums.isEmpty()) "Noch keine Fotos in der Galerie.\nFotos hochladen oder einen Ordner vom Handy freigeben."
            else "In den gewählten Alben sind noch keine Fotos.",
            color = Color.White.copy(alpha = 0.8f), fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp),
        )
        // Uhr, Datum und Familienname wie am Infoscreen – unten auf einem dunklen Verlauf
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
            .navigationBarsPadding().padding(top = 40.dp, bottom = 8.dp)) {
            CompositionLocalProvider(
                LocalContentColor provides Color.White,
                LocalTextStyle provides LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)),
            ) { InfoHeader(vm, cfg, now) }
        }
        current?.second?.caption?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = Color.White, fontSize = 20.sp, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)
                .background(Color.Black.copy(alpha = 0.35f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun FrameImage(p: PhotoData, scale: ContentScale, modifier: Modifier) =
    ServerImage(p.mediaId, thumb = false, modifier = modifier, contentScale = scale)

/** Video: einmal herunterladen (Zwischenspeicher), dann abspielen; danach geht es weiter. */
@Composable
private fun FrameVideo(vm: FamilyViewModel, p: PhotoData, sound: Boolean, fit: Boolean, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    val dir = remember { File(context.cacheDir, "frame").apply { mkdirs() } }
    val file = remember(p.mediaId) { File(dir, p.mediaId + ".mp4") }
    var ready by remember(p.mediaId) { mutableStateOf(file.exists() && file.length() > 0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(p.mediaId) {
        if (!ready) {
            val tmp = File(dir, p.mediaId + ".part")
            val ok = runCatching { vm.api.downloadMediaTo(p.mediaId, tmp); tmp.renameTo(file) }.getOrDefault(false)
            // Zwischenspeicher klein halten (höchstens 20 Videos)
            dir.listFiles()?.filter { it.name.endsWith(".mp4") }?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
            if (ok) ready = true else onDone()
        }
    }
    // Sicherheitsnetz: nach höchstens 10 Minuten weiter
    LaunchedEffect(p.mediaId) { delay(((p.durationMs ?: 600_000L) + 5_000L).coerceAtMost(600_000L)); onDone() }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (!ready) ServerImage(p.mediaId, thumb = true, modifier = Modifier.fillMaxSize(), contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
        else AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setOnPreparedListener { mp -> if (!sound) mp.setVolume(0f, 0f); mp.isLooping = false; start() }
                    setOnCompletionListener { scope.launch { onDone() } }
                    setOnErrorListener { _, _, _ -> scope.launch { onDone() }; true }
                    setVideoPath(file.path)
                }
            },
            onRelease = { it.stopPlayback() },
            modifier = if (fit) Modifier.fillMaxSize() else Modifier.fillMaxSize(),
        )
    }
}
