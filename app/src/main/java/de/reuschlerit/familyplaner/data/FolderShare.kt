package de.reuschlerit.familyplaner.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.*
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.screens.loadBitmap
import de.reuschlerit.familyplaner.ui.screens.toJpeg
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 0.16.0: Ordner vom Handy freigeben. Ein Ordner (z. B. DCIM/Kamera oder „Bilderrahmen“) wird regelmäßig mit einem
 * Galerie-Album abgeglichen: neue Fotos und Videos werden hochgeladen, aus dem Ordner gelöschte verschwinden aus dem Album.
 * Die Verknüpfung liegt nur auf diesem Handy (nur dieses Handy kann den Ordner lesen).
 */
object FolderShare {
    @Serializable
    data class Link(
        val treeUri: String,
        val albumId: String,
        val name: String,
        val videos: Boolean = true,
        /** Dokument-ID im Ordner → ID des Foto-Eintrags. */
        val uploaded: Map<String, String> = emptyMap(),
        val lastRun: Long = 0,
        val lastError: String? = null,
    )

    private const val PREFS = "folder_share"
    private const val MAX_PER_RUN = 40
    private val ser = ListSerializer(Link.serializer())

    fun links(context: Context): List<Link> = runCatching {
        FamilyJson.decodeFromString(ser, context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("links", "[]")!!)
    }.getOrDefault(emptyList())

    private fun save(context: Context, list: List<Link>) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("links", FamilyJson.encodeToString(ser, list)).apply()

    private fun update(context: Context, treeUri: String, change: (Link) -> Link) =
        save(context, links(context).map { if (it.treeUri == treeUri) change(it) else it })

    /** Ordnername für die Anzeige. */
    fun folderName(context: Context, tree: Uri): String = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: "Ordner"

    /** Ordner verknüpfen (Leserecht dauerhaft behalten) und sofort abgleichen. */
    fun add(context: Context, tree: Uri, albumId: String, name: String, videos: Boolean) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        save(context, links(context).filter { it.treeUri != tree.toString() } + Link(tree.toString(), albumId, name, videos))
        runNow(context)
        schedule(context)
    }

    /** Freigabe beenden: das Album bleibt, es kommt nur nichts mehr dazu. */
    fun remove(context: Context, treeUri: String) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        save(context, links(context).filter { it.treeUri != treeUri })
        if (links(context).isEmpty()) WorkManager.getInstance(context).cancelUniqueWork("folder-share")
    }

    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("folder-share-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<FolderShareWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }

    /** Alle 6 Stunden im WLAN abgleichen. */
    fun schedule(context: Context) {
        if (links(context).isEmpty()) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("folder-share", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<FolderShareWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build())
    }

    private data class Doc(val id: String, val uri: Uri, val mime: String, val size: Long?, val modified: Long?)

    /** Fotos und Videos im Ordner (mit Unterordnern, höchstens 3 Ebenen). */
    private fun list(context: Context, tree: Uri, videos: Boolean): List<Doc> {
        val out = mutableListOf<Doc>()
        fun walk(docId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val mime = c.getString(1) ?: ""
                    val name = c.getString(4) ?: ""
                    if (name.startsWith(".")) continue   // versteckte Dateien und Ordner (.thumbnails, .trashed …)
                    when {
                        mime == DocumentsContract.Document.MIME_TYPE_DIR -> if (depth < 3) walk(id, depth + 1)
                        mime.startsWith("image/") || (videos && mime.startsWith("video/")) ->
                            out += Doc(id, DocumentsContract.buildDocumentUriUsingTree(tree, id), mime, c.getLong(2).takeIf { it > 0 }, c.getLong(3).takeIf { it > 0 })
                    }
                }
            }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), 0)
        return out
    }

    /** Ein Abgleich aller verknüpften Ordner. true = es bleibt noch etwas zu tun. */
    suspend fun syncAll(context: Context, api: ApiClient, sync: SyncRepository): Boolean {
        var more = false
        for (link in links(context)) {
            val tree = Uri.parse(link.treeUri)
            val listed = runCatching { list(context, tree, link.videos) }
            val docs = listed.getOrNull()
            if (docs == null) {
                update(context, link.treeUri) { it.copy(lastRun = System.currentTimeMillis(), lastError = "Ordner nicht lesbar: ${listed.exceptionOrNull()?.message ?: ""}".take(120)) }
                continue
            }
            val present = docs.associateBy { it.id }
            val uploaded = link.uploaded.toMutableMap()
            // Aus dem Ordner gelöscht → aus dem Album entfernen
            uploaded.keys.filter { it !in present }.forEach { id -> uploaded.remove(id)?.let { runCatching { sync.delete(it) } } }
            var error: String? = null
            val todo = docs.filter { it.id !in uploaded }.sortedByDescending { it.modified ?: 0 }
            if (todo.size > MAX_PER_RUN) more = true
            for (d in todo.take(MAX_PER_RUN)) {
                runCatching { uploaded[d.id] = upload(context, api, sync, link.albumId, d) }
                    .onFailure { error = it.message?.take(120) }
                // Zwischenstand sichern (bei Abbruch nicht doppelt hochladen)
                update(context, link.treeUri) { it.copy(uploaded = uploaded.toMap()) }
            }
            update(context, link.treeUri) { it.copy(uploaded = uploaded.toMap(), lastRun = System.currentTimeMillis(), lastError = error) }
        }
        return more
    }

    private suspend fun upload(context: Context, api: ApiClient, sync: SyncRepository, albumId: String, d: Doc): String {
        val id = UUID.randomUUID().toString()
        if (d.mime.startsWith("video/")) {
            if (d.size != null && d.size > MediaLimits.VIDEO_BYTES) throw IllegalArgumentException("Video größer als 100 MB übersprungen.")
            var duration: Long? = null
            val thumb = runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, d.uri)
                    duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    r.getFrameAtTime(1_000_000)?.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray() }
                } finally { r.release() }
            }.getOrNull()
            val mime = if (d.mime in setOf("video/mp4", "video/3gpp", "video/webm", "video/quicktime")) d.mime else "video/mp4"
            val media = api.uploadStream({ context.contentResolver.openInputStream(d.uri) ?: throw IllegalStateException("Datei nicht lesbar") }, mime, d.size)
            thumb?.let { runCatching { api.setMediaThumb(media.id, it) } }
            sync.save(RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, PhotoKind.VIDEO, takenAt = d.modified, durationMs = duration), id)
        } else {
            val jpeg = loadBitmap(context, d.uri, 2048)?.toJpeg(88) ?: throw IllegalArgumentException("Bild nicht lesbar.")
            val media = api.uploadMedia(jpeg, "image/jpeg")
            sync.save(RecordTypes.PHOTO, PhotoData.serializer(), PhotoData(albumId, media.id, PhotoKind.IMAGE, takenAt = d.modified), id)
        }
        return id
    }
}

/** Größenlimit des Servers für Videos. */
object MediaLimits { const val VIDEO_BYTES = 100L * 1024 * 1024 }

@HiltWorker
class FolderShareWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val api: ApiClient,
    private val sync: SyncRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val more = runCatching { FolderShare.syncAll(applicationContext, api, sync) }.getOrElse { return Result.retry() }
        // Viele neue Dateien: gleich weitermachen (in Portionen)
        if (more) WorkManager.getInstance(applicationContext).enqueueUniqueWork("folder-share-more", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<FolderShareWorker>().setInitialDelay(1, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        return Result.success()
    }
}
