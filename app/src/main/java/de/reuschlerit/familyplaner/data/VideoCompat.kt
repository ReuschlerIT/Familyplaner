package de.reuschlerit.familyplaner.data

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import de.reuschlerit.familyplaner.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 0.16.3: Abspielbare Fassung für alte Bilderrahmen. Neue Handys filmen in H.265 (HEVC); ältere Tablets können nur
 * H.264. Ein Elternhandy wandelt Galerie-Videos im Hintergrund in H.264 (720p, 30 Bilder/s) um und lädt sie zusätzlich
 * hoch – nur im WLAN und beim Laden. Der Server rechnet nichts (kein ffmpeg). Der Bilderrahmen nimmt diese Fassung,
 * wenn es sie gibt, sonst das Original.
 */
object VideoCompat {
    fun schedule(context: Context) {
        val c = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("video-compat", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<VideoCompatWorker>(6, TimeUnit.HOURS).setConstraints(c).build())
    }

    /** Videospur der Datei (z. B. „video/hevc“) oder null. */
    fun videoMime(file: File): String? = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            (0 until ex.trackCount).map { ex.getTrackFormat(it) }.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.getString(MediaFormat.KEY_MIME)
        } finally { ex.release() }
    }.getOrNull()

    /** Kann dieses Gerät die Videospur dekodieren? (Größe wird grob mitgeprüft.) */
    fun canPlay(file: File): Boolean = runCatching {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.path)
            val f = (0 until ex.trackCount).map { ex.getTrackFormat(it) }.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?: return@runCatching false
            // Bildrate stört manche alten Decoder beim Suchen – für die Prüfung weglassen
            if (android.os.Build.VERSION.SDK_INT < 30) f.setString(MediaFormat.KEY_FRAME_RATE, null)
            MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f) != null
        } finally { ex.release() }
    }.getOrDefault(true)

    /** In H.264/AAC, höchstens 720p und 30 Bilder/s umwandeln (läuft auf dem Haupt-Looper, wie Media3 es will). */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun convert(context: Context, src: File, out: File) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val encoders = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(2_500_000).build())
                .setEnableFallback(true).build()
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoders)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                }).build()
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(src)))
                .setEffects(Effects(emptyList(), listOf(FrameDropEffect.createDefaultFrameDropEffect(30f), Presentation.createForHeight(720))))
                .build()
            val composition = Composition.Builder(EditedMediaItemSequence(item))
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()
            transformer.start(composition, out.path)
            cont.invokeOnCancellation { runCatching { transformer.cancel() } }
        }
    }

    /** Fehlende Fassungen erzeugen (höchstens [max] pro Lauf). Gibt true zurück, wenn noch welche fehlen. */
    suspend fun run(context: Context, api: ApiClient, sync: SyncRepository, max: Int = 5): Boolean {
        val me = api.me()
        if (me.member.role != Role.PARENT) return false
        val videos = sync.items(RecordTypes.PHOTO, PhotoData.serializer()).filter { it.data.kind == PhotoKind.VIDEO }.map { it.data.mediaId }.distinct()
        if (videos.isEmpty()) return false
        val missing = videos.chunked(500).flatMap { api.compatMissing(it) }
        val dir = File(context.cacheDir, "compat").apply { mkdirs() }
        for (id in missing.take(max)) {
            val src = File(dir, "$id.src")
            val out = File(dir, "$id.mp4")
            try {
                api.downloadMediaTo(id, src)
                if (videoMime(src) == null) continue
                // Schon H.264 und klein genug: das Original genügt als abspielbare Fassung
                if (videoMime(src) == MimeTypes.VIDEO_H264 && src.length() < 40L * 1024 * 1024) api.setMediaCompat(id, src)
                else {
                    convert(context, src, out)
                    if (out.length() in 1..MediaLimits.VIDEO_BYTES) api.setMediaCompat(id, out)
                }
            } catch (e: ApiError) {
                if (e.status == 403) continue else throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("VideoCompat", "Umwandeln fehlgeschlagen: $id", e)
            } finally { src.delete(); out.delete() }
        }
        return missing.size > max
    }
}

@HiltWorker
class VideoCompatWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val api: ApiClient,
    private val sync: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!api.hasSession) return Result.success()
        val more = runCatching { VideoCompat.run(applicationContext, api, sync) }.getOrElse { return if (runAttemptCount < 3) Result.retry() else Result.success() }
        if (more) WorkManager.getInstance(applicationContext).enqueueUniqueWork("video-compat-more", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<VideoCompatWorker>().setInitialDelay(1, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build()).build())
        return Result.success()
    }
}
