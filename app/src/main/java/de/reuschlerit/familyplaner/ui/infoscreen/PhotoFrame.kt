package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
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
import androidx.compose.ui.draw.blur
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
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import kotlinx.coroutines.delay
import java.io.File

/**
 * 0.16.0: Digitaler Bilderrahmen. Fotos und Videos aus den gewählten Galerie-Alben, mit Übergängen;
 * Uhr, Datum und Familienname bleiben unten sichtbar. Läuft wie der Infoscreen angeheftet im Vollbild.
 */
/** Ein fertig geladenes Bild oder Video im Bilderrahmen. [seq] hält die Anzeige beim Wechsel von „neu“ zu „alt“ am Leben. */
private class Slide(
    val seq: Int, val id: String, val photo: PhotoData,
    val image: ImageBitmap? = null, val blurred: ImageBitmap? = null, val portrait: Boolean = false,
    val video: File? = null,
) {
    /** Video zu Ende (oder Fehler). */
    val done = CompletableDeferred<Unit>()
}

/** Übergang: [old] geht, [cur] kommt; [anim] läuft von 0 bis 1. Ein einziger Zustand, damit nie ein halber Wechsel gezeichnet wird. */
private class Stage(val old: Slide?, val cur: Slide?, val fx: String, val anim: Animatable<Float, *>)

@Composable
internal fun PhotoFrame(vm: FamilyViewModel, avm: InfoAppsViewModel, cfg: InfoscreenConfig, now: Long, preview: Boolean, onTap: (() -> Unit)?) {
    val photos by avm.photos.collectAsStateWithLifecycle()
    // Reihenfolge stabil halten: Mischen mit festem Startwert
    val seed = remember { System.currentTimeMillis() }
    val list = remember(photos, cfg.frameAlbums, cfg.frameShuffle, cfg.frameVideos) {
        PhotoFrames.playlist(photos.map { it.id to it.data }, cfg, seed)
    }
    val latestList by rememberUpdatedState(list)
    val latestCfg by rememberUpdatedState(cfg)
    val context = LocalContext.current
    val mediaUrl = LocalMediaUrl.current
    var stage by remember { mutableStateOf(Stage(null, null, "FADE", Animatable(1f))) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)
        .clickable(remember { MutableInteractionSource() }, null, enabled = onTap != null) { onTap?.invoke() }) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val maxEdge = with(density) { maxOf(maxWidth, maxHeight).toPx() }.toInt().coerceIn(800, 2048)

        /** Nächstes Bild vollständig laden (Bild dekodiert bzw. Video heruntergeladen) – erst dann wird gewechselt. */
        suspend fun load(seq: Int, id: String, p: PhotoData): Slide? = runCatching {
            if (p.kind == PhotoKind.VIDEO) {
                val dir = File(context.cacheDir, "frame").apply { mkdirs() }
                // 0.16.3: erst die H.264-Fassung (für alte Tablets), sonst das Original – aber nur, wenn das Gerät es abspielen kann
                val compat = File(dir, p.mediaId + ".c.mp4")
                val file = File(dir, p.mediaId + ".mp4")
                val have = when {
                    compat.exists() && compat.length() > 0 -> compat
                    file.exists() && file.length() > 0 && de.reuschlerit.familyplaner.data.VideoCompat.canPlay(file) &&
                        System.currentTimeMillis() - file.lastModified() < 6 * 3_600_000L -> file
                    else -> {
                        val tmp = File(dir, p.mediaId + ".part")
                        val got = if (vm.api.downloadMediaCompatTo(p.mediaId, tmp)) { tmp.renameTo(compat); compat }
                        else if (file.exists() && file.length() > 0) file.also { it.setLastModified(System.currentTimeMillis()) }
                        else { vm.api.downloadMediaTo(p.mediaId, tmp); if (!tmp.renameTo(file)) return@runCatching null; file }
                        dir.listFiles()?.filter { it.name.endsWith(".mp4") }?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
                        got
                    }
                }
                if (!de.reuschlerit.familyplaner.data.VideoCompat.canPlay(have)) {
                    android.util.Log.i("PhotoFrame", "Video ${p.mediaId} kann hier nicht abgespielt werden (${de.reuschlerit.familyplaner.data.VideoCompat.videoMime(have)}) – wird übersprungen, bis ein Elternhandy es umgewandelt hat")
                    return@runCatching null
                }
                Slide(seq, id, p, video = have)
            } else {
                val url = mediaUrl(p.mediaId, false) ?: return@runCatching null
                val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(maxEdge).allowHardware(false)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED).build())   // RAM schonen (alte Tablets); Plattenspeicher bleibt
                val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@runCatching null
                val portrait = bmp.height > bmp.width * 1.05f
                // Weichgezeichneter Rand: winzig verkleinert, beim Zeichnen weich hochskaliert (geht auch vor Android 12)
                val small = if (portrait) android.graphics.Bitmap.createScaledBitmap(bmp, 16, (16f * bmp.height / bmp.width).toInt().coerceAtLeast(16), true) else null
                Slide(seq, id, p, bmp.asImageBitmap(), small?.asImageBitmap(), portrait)
            }
        }.getOrNull()

        // Ablauf: laden → überblenden → anzeigen lassen → nächstes
        LaunchedEffect(Unit) {
            var seq = 0
            var lastId: String? = null
            var fails = 0
            while (true) {
                val l = latestList
                val i = PhotoFrames.nextIndex(l.map { it.first }, lastId)
                if (i < 0) { stage = Stage(null, null, "FADE", Animatable(1f)); lastId = null; delay(5_000); continue }
                val (id, p) = l[i]
                if (id == stage.cur?.id && l.size == 1) { delay(10_000); continue }   // nur ein Foto: stehen lassen
                val slide = load(++seq, id, p)
                lastId = id
                if (slide == null) { if (++fails >= l.size) { fails = 0; delay(30_000) }; continue }
                fails = 0
                val fx = PhotoFrames.effect(latestCfg.frameTransition, seq)
                val old = stage.cur
                val next = Stage(old, slide, fx, Animatable(if (old == null) 1f else 0f))
                stage = next
                if (old != null) next.anim.animateTo(1f, tween(if (fx == "KEN_BURNS") 1600 else 1100, easing = FastOutSlowInEasing))
                stage = Stage(null, slide, fx, next.anim)   // altes Bild loslassen (das neue bleibt dieselbe Anzeige)
                if (p.kind == PhotoKind.VIDEO) withTimeoutOrNull(((p.durationMs ?: 600_000L) + 5_000L).coerceAtMost(600_000L)) { slide.done.await() }
                else delay(latestCfg.frameSeconds * 1000L)
            }
        }

        val st = stage
        val pr = st.anim.value
        val fill = if (cfg.frameFit == "FIT") ContentScale.Fit else ContentScale.Crop
        listOfNotNull(st.old, st.cur).forEach { s ->
            key(s.seq) {
                val incoming = s === st.cur
                val p = if (st.old == null) 1f else pr
                val kb = remember { Animatable(0f) }
                if (incoming && st.fx == "KEN_BURNS" && s.video == null) LaunchedEffect(Unit) { kb.animateTo(1f, tween(cfg.frameSeconds * 1000 + 1500, easing = LinearEasing)) }
                val dir = if (s.seq % 2 == 0) 1f else -1f
                val layer = Modifier.fillMaxSize().graphicsLayer {
                    if (incoming) when (st.fx) {
                        "SLIDE" -> translationX = (1f - p) * w
                        "ZOOM" -> { scaleX = 0.85f + 0.15f * p; scaleY = scaleX; alpha = p }
                        "FLIP" -> { cameraDistance = 12f * density.density; rotationY = if (p < 0.5f) -90f else (p - 1f) * 180f; alpha = if (p < 0.5f) 0f else 1f }
                        "KEN_BURNS" -> { alpha = p; scaleX = 1.05f + 0.12f * kb.value; scaleY = scaleX; translationX = dir * 0.04f * w * (kb.value - 0.5f) }
                        else -> alpha = p
                    } else {
                        // Ken-Burns-Bewegung des gehenden Bildes einfrieren, wo sie war
                        if (kb.value > 0f) { scaleX = 1.05f + 0.12f * kb.value; scaleY = scaleX; translationX = dir * 0.04f * w * (kb.value - 0.5f) }
                        when (st.fx) {
                            "SLIDE" -> translationX = -p * w
                            "ZOOM" -> { scaleX = 1f + 0.3f * p; scaleY = scaleX; alpha = 1f - p }
                            "FLIP" -> { cameraDistance = 12f * density.density; rotationY = (p * 180f).coerceAtMost(90f); alpha = if (p < 0.5f) 1f else 0f }
                            else -> alpha = 1f - p
                        }
                    }
                }
                if (s.video != null) FrameVideo(s.video, cfg.frameVideoSound, layer) { s.done.complete(Unit) }
                else FrameImage(s, fill, layer)
            }
        }
        if (list.isEmpty() && st.cur == null) Text(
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
        st.cur?.photo?.caption?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = Color.White, fontSize = 20.sp, modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)
                .background(Color.Black.copy(alpha = 0.35f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

/**
 * Foto aus dem fertig geladenen Bitmap (kein Nachladen beim Zeichnen → kein Blinken). Hochformat (0.16.1): ganz zeigen,
 * links und rechts dasselbe Bild weichgezeichnet; ab Android 12 zusätzlich echter Blur.
 */
@Composable
private fun FrameImage(s: Slide, scale: ContentScale, modifier: Modifier) {
    Box(modifier) {
        s.blurred?.let { b ->
            Image(b, null, Modifier.fillMaxSize().then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(24.dp) else Modifier),
                contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
        }
        s.image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = if (s.portrait) ContentScale.Fit else scale, filterQuality = FilterQuality.High) }
    }
}

/**
 * Video (schon heruntergeladen) abspielen; [onDone] bei Ende oder Fehler. 0.16.3: TextureView statt VideoView –
 * VideoView ist eine SurfaceView, die hinter dem Compose-Fenster liegt und von Überblendungen verdeckt wurde.
 */
@Composable
private fun FrameVideo(file: File, sound: Boolean, modifier: Modifier, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    var aspect by remember(file) { mutableStateOf(16f / 9f) }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val player = remember(file) { android.media.MediaPlayer() }
        DisposableEffect(player) { onDispose { runCatching { player.stop() }; player.release() } }
        AndroidView(
            factory = { ctx ->
                android.view.TextureView(ctx).apply {
                    surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                            runCatching {
                                player.setSurface(android.view.Surface(st))
                                player.setDataSource(file.path)
                                if (!sound) player.setVolume(0f, 0f)
                                player.setOnVideoSizeChangedListener { _, vw, vh -> if (vw > 0 && vh > 0) aspect = vw.toFloat() / vh }
                                player.setOnPreparedListener { it.start() }
                                player.setOnCompletionListener { done() }
                                player.setOnErrorListener { _, what, extra -> android.util.Log.w("PhotoFrame", "Video-Fehler $what/$extra"); done(); true }
                                player.prepareAsync()
                            }.onFailure { android.util.Log.w("PhotoFrame", "Video nicht abspielbar", it); done() }
                        }
                        override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                        override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture) = true
                        override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                    }
                }
            },
            modifier = Modifier.fillMaxSize().wrapContentSize().aspectRatio(aspect),
        )
    }
}
