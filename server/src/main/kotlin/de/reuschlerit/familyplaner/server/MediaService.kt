package de.reuschlerit.familyplaner.server

import de.reuschlerit.familyplaner.shared.MediaDto
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * Fotos, Sprachnachrichten und Dokumente der Familie, gespeichert im Datenordner des Servers.
 * Bilder werden neu kodiert (JPEG): Dabei fallen alle Metadaten wie GPS-Position (EXIF) weg.
 * Zusätzlich entsteht ein Vorschaubild (256 px) für Listen, Chat und Profilbilder.
 */
class MediaService(private val db: Db, config: ServerConfig, private val clock: AppClock) {
    private val dir = File(config.dataDir, "media").apply { mkdirs() }

    companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
        /** Videos für die Galerie (Worklist 8.3: bis 100 MB). */
        const val MAX_VIDEO_BYTES = 100L * 1024 * 1024
        const val MAX_IMAGE_EDGE = 2048
        const val THUMB_EDGE = 256

        /** Erlaubte Dateiarten. Alles andere wird abgelehnt. */
        val ALLOWED = setOf(
            "image/jpeg", "image/png", "image/webp", "image/gif",
            "audio/mp4", "audio/aac", "audio/m4a", "audio/ogg", "audio/mpeg", "audio/webm",
            "video/mp4", "video/3gpp", "video/webm", "video/quicktime",
            "application/pdf",
        )
    }

    data class Info(val id: String, val familyId: String, val ownerId: String, val mime: String, val size: Long, val hasThumb: Boolean)

    fun store(caller: Caller, mimeIn: String, bytes: ByteArray): MediaDto {
        val mime = mimeIn.substringBefore(';').trim().lowercase()
        if (mime !in ALLOWED) throw badRequest("bad_type", "Dieser Dateityp wird nicht unterstützt ($mime).")
        if (bytes.isEmpty()) throw badRequest("empty", "Leere Datei.")
        val limit = if (mime.startsWith("video/")) MAX_VIDEO_BYTES else MAX_BYTES
        if (bytes.size > limit) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Die Datei ist größer als ${limit / 1024 / 1024} MB.")

        val id = UUID.randomUUID().toString()
        var storedMime = mime
        var data = bytes
        var thumb: ByteArray? = null

        // GIFs bleiben unverändert (Animation), andere Bilder werden neu kodiert.
        if (mime.startsWith("image/") && mime != "image/gif") {
            val img = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
                ?: throw badRequest("bad_image", "Das Bild konnte nicht gelesen werden.")
            data = jpeg(scale(img, MAX_IMAGE_EDGE), 0.85f)
            thumb = jpeg(scale(img, THUMB_EDGE), 0.8f)
            storedMime = "image/jpeg"
        }

        File(dir, id).writeBytes(data)
        thumb?.let { File(dir, "$id.thumb").writeBytes(it) }
        db.tx {
            MediaTable.insert {
                it[MediaTable.id] = id
                it[familyId] = caller.familyId
                it[ownerId] = caller.memberId
                it[MediaTable.mime] = storedMime
                it[size] = data.size.toLong()
                it[hasThumb] = thumb != null
                it[createdAt] = clock.now()
            }
        }
        return MediaDto(id, storedMime, data.size.toLong(), thumb != null)
    }

    fun info(familyId: String, id: String): Info? = db.tx {
        MediaTable.selectAll().where { (MediaTable.id eq id) and (MediaTable.familyId eq familyId) }.singleOrNull()?.let {
            Info(it[MediaTable.id], it[MediaTable.familyId], it[MediaTable.ownerId], it[MediaTable.mime], it[MediaTable.size], it[MediaTable.hasThumb])
        }
    }

    /** Datei für die Auslieferung; nur innerhalb derselben Familie. */
    fun file(caller: Caller, id: String, thumb: Boolean): Pair<Info, File> {
        if (!id.matches(Regex("[0-9a-f-]{36}"))) throw notFound()
        val info = info(caller.familyId, id) ?: throw notFound()
        val f = if (thumb && info.hasThumb) File(dir, "$id.thumb") else File(dir, id)
        if (!f.exists()) throw notFound()
        return (if (thumb && info.hasThumb) info.copy(mime = "image/jpeg") else info) to f
    }

    /**
     * Vorschaubild für ein Video, erzeugt vom Handy (kein ffmpeg auf dem Server – Entscheidung 5b).
     * Nur wer die Datei hochgeladen hat; das Bild wird neu kodiert (keine Metadaten).
     */
    fun setThumb(caller: Caller, id: String, bytes: ByteArray) {
        if (!id.matches(Regex("[0-9a-f-]{36}"))) throw notFound()
        val info = info(caller.familyId, id) ?: throw notFound()
        if (info.ownerId != caller.memberId) throw forbidden()
        if (!info.mime.startsWith("video/")) throw badRequest("not_video", "Nur für Videos.")
        if (bytes.size > 5 * 1024 * 1024) throw ApiException(HttpStatusCode.PayloadTooLarge, "too_large", "Vorschaubild zu groß.")
        val img = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: throw badRequest("bad_image", "Das Bild konnte nicht gelesen werden.")
        File(dir, "$id.thumb").writeBytes(jpeg(scale(img, THUMB_EDGE * 2), 0.8f))
        db.tx { MediaTable.update({ MediaTable.id eq id }) { it[hasThumb] = true } }
    }

    private fun scale(src: BufferedImage, maxEdge: Int): BufferedImage {
        val factor = minOf(1.0, maxEdge.toDouble() / maxOf(src.width, src.height))
        val w = (src.width * factor).toInt().coerceAtLeast(1)
        val h = (src.height * factor).toInt().coerceAtLeast(1)
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.color = java.awt.Color.WHITE
        g.fillRect(0, 0, w, h)
        g.drawImage(src, 0, 0, w, h, null)
        g.dispose()
        return out
    }

    private fun jpeg(img: BufferedImage, quality: Float): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
            writer.write(null, IIOImage(img, null, null), param)
        }
        writer.dispose()
        return out.toByteArray()
    }
}
