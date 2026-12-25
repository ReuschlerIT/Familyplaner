package de.reuschlerit.familyplaner.data

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import de.reuschlerit.familyplaner.Notifications
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.screens.loadBitmap
import de.reuschlerit.familyplaner.ui.screens.toJpeg
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 0.20.3: Beliebig viele Fotos und Videos in ein Album laden. Die Auswahl liegt als Warteschlange auf dem Handy und wird
 * im Hintergrund abgearbeitet – auch wenn man das Album verlässt oder das Netz kurz weg ist.
 */
object AlbumUpload {
    /** [id] = ID des späteren Foto-Eintrags; bleibt bei Wiederholung gleich, damit nichts doppelt im Album landet. */
    data class Entry(val id: String, val albumId: String, val uri: String)
    data class State(val total: Int = 0, val done: Int = 0, val failed: Int = 0, val error: String? = null, val albums: Set<String> = emptySet(), val waiting: Boolean = false) {
        val running: Boolean get() = done < total
    }

    private const val WORK = "album-upload"
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private fun file(c: Context) = File(c.filesDir, "album-upload.txt")
    private fun prefs(c: Context) = c.getSharedPreferences("album_upload", Context.MODE_PRIVATE)
    private var entries: MutableList<Entry>? = null

    /** Warteschlange (einmal von der Platte lesen, danach im Speicher). */
    private fun load(c: Context): MutableList<Entry> = entries ?: runCatching { file(c).readLines() }.getOrDefault(emptyList())
        .mapNotNull { l -> l.split('\t', limit = 3).takeIf { it.size == 3 }?.let { Entry(it[0], it[1], it[2]) } }.toMutableList().also { list ->
            entries = list
            val p = prefs(c)
            _state.value = State(list.size, p.getInt("done", 0).coerceAtMost(list.size), p.getInt("failed", 0), p.getString("error", null), list.map { it.albumId }.toSet())
        }

    fun init(context: Context) { synchronized(this) { load(context) } }

    fun add(context: Context, albumId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        synchronized(this) {
            if (load(context).isNotEmpty() && !_state.value.running) clear(context)
            val list = load(context)
            val new = uris.map { Entry(UUID.randomUUID().toString(), albumId, it.toString()) }
            file(context).appendText(new.joinToString("") { "${it.id}\t${it.albumId}\t${it.uri}\n" })
            list += new
            _state.value = _state.value.copy(total = list.size, albums = _state.value.albums + albumId)
            // Leserecht über einen App-Neustart hinaus behalten; Android erlaubt nur begrenzt viele, der Rest rückt in [finish] nach
            for (i in 0 until KEEP) list.getOrNull(_state.value.done + i)?.let { keep(context, it) }
        }
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<AlbumUploadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS).build())
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        synchronized(this) { load(context).drop(_state.value.done).take(KEEP).forEach { release(context, it) }; clear(context) }
    }

    /** Meldung nach dem Ende ausblenden. */
    fun dismiss(context: Context) = synchronized(this) { load(context); if (!_state.value.running) clear(context) }

    private fun clear(c: Context) {
        file(c).delete(); prefs(c).edit().clear().apply()
        entries = mutableListOf(); _state.value = State()
    }

    fun next(context: Context): Entry? = synchronized(this) { load(context).getOrNull(_state.value.done) }

    fun waiting(on: Boolean) = synchronized(this) { _state.value = _state.value.copy(waiting = on) }

    /** [e] ist erledigt ([error] = null) oder wird übersprungen. */
    fun finish(context: Context, e: Entry, error: String?) = synchronized(this) {
        val list = load(context)
        val s = _state.value
        if (list.getOrNull(s.done)?.id != e.id) return@synchronized   // inzwischen abgebrochen
        val n = s.copy(done = s.done + 1, failed = s.failed + if (error != null) 1 else 0, error = error ?: s.error, waiting = false)
        prefs(context).edit().putInt("done", n.done).putInt("failed", n.failed).putString("error", n.error).commit()
        _state.value = n
        release(context, e)
        list.getOrNull(n.done + KEEP - 1)?.let { keep(context, it) }
        if (!n.running && n.failed == 0) clear(context)
    }

    // Android merkt sich je App höchstens 512 Freigaben (vor Android 11: 128) und wirft sonst die ältesten weg – auch die der Ordner-Freigabe.
    private val KEEP = if (Build.VERSION.SDK_INT >= 30) 300 else 80
    private fun keep(c: Context, e: Entry) { runCatching { c.contentResolver.takePersistableUriPermission(Uri.parse(e.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    private fun release(c: Context, e: Entry) { runCatching { c.contentResolver.releasePersistableUriPermission(Uri.parse(e.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }

    /**
     * Foto oder Video hochladen und ins Album legen. Fotos werden verkleinert (der Server entfernt GPS-Daten);
     * Videos werden gestreamt, das Vorschaubild erzeugt das Handy.
     */
    suspend fun upload(context: Context, api: ApiClient, sync: SyncRepository, albumId: String, uri: Uri, mime: String, size: Long?, takenAt: Long?, id: String) {
        val data = if (mime.startsWith("video/")) {
            if (size != null && size > MediaLimits.VIDEO_BYTES) throw IllegalArgumentException("Video größer als 100 MB übersprungen.")
            var duration: Long? = null
            val thumb = runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    r.getFrameAtTime(1_000_000)?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray() }
                } finally { r.release() }
            }.getOrNull()
            val type = if (mime in setOf("video/mp4", "video/3gpp", "video/webm", "video/quicktime")) mime else "video/mp4"
            val media = api.uploadStream({ context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Datei nicht lesbar") }, type, size)
            thumb?.let { runCatching { api.setMediaThumb(media.id, it) } }
            PhotoData(albumId, media.id, PhotoKind.VIDEO, takenAt = takenAt, durationMs = duration)
        } else {
            val jpeg = loadBitmap(context, uri, 2048)?.let { b -> b.toJpeg(88).also { b.recycle() } } ?: throw IllegalArgumentException("Bild nicht lesbar.")
            PhotoData(albumId, api.uploadMedia(jpeg, "image/jpeg").id, PhotoKind.IMAGE, takenAt = takenAt)
        }
        sync.save(RecordTypes.PHOTO, PhotoData.serializer(), data, id)
    }

    fun sizeOf(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0).takeIf { it > 0 } else null }
    }.getOrNull()
}

@HiltWorker
class AlbumUploadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val api: ApiClient,
    private val sync: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val s = AlbumUpload.state.value
        val n = NotificationCompat.Builder(applicationContext, Notifications.CHANNEL_UPLOAD).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Fotos werden hochgeladen").setContentText("${s.done} von ${s.total}").setProgress(s.total, s.done, false)
            .setOngoing(true).setOnlyAlertOnce(true).build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(ID, n)
    }

    override suspend fun doWork(): Result {
        val c = applicationContext
        var last: String? = null
        var tries = 0
        while (true) {
            val e = AlbumUpload.next(c) ?: return Result.success()
            if (e.id != last) { last = e.id; tries = 0 }
            // Android kann den Vordergrund verweigern (App im Hintergrund) – dann läuft es in Portionen weiter
            try { setForeground(getForegroundInfo()) } catch (x: CancellationException) { throw x } catch (_: Exception) {}
            val uri = Uri.parse(e.uri)
            try {
                val mime = c.contentResolver.getType(uri) ?: "image/jpeg"
                AlbumUpload.upload(c, api, sync, e.albumId, uri, mime, AlbumUpload.sizeOf(c, uri), System.currentTimeMillis(), e.id)
                AlbumUpload.finish(c, e, null)
            } catch (x: CancellationException) {
                throw x
            } catch (x: ApiError) {
                when {
                    // Netz oder Server weg: Platz in der Warteschlange behalten, später weiter
                    x.code == "offline" -> { AlbumUpload.waiting(true); if (++tries < 3) delay(5_000) else return Result.retry() }
                    // Älterer Server: höchstens 60 Dateien je Minute
                    x.status == 429 -> delay(10_000)
                    x.status >= 500 && ++tries < 3 -> delay(5_000)
                    else -> AlbumUpload.finish(c, e, x.message)
                }
            } catch (x: SecurityException) {
                AlbumUpload.finish(c, e, "Kein Zugriff mehr auf die Datei – bitte noch einmal auswählen.")
            } catch (x: Exception) {
                AlbumUpload.finish(c, e, x.message ?: "Hochladen fehlgeschlagen")
            }
        }
    }

    private companion object { const val ID = 7203 }
}
