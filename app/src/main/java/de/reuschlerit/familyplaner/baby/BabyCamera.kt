package de.reuschlerit.familyplaner.baby

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.*
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.OrientationEventListener
import java.io.ByteArrayOutputStream

/**
 * Kamera des Babygeräts: Einzelbilder 640 × 480, im Dunkeln mit langer Belichtung und zusätzlich aufgehellt.
 * Läuft nur, solange ein Elterngerät zusieht.
 */
class BabyCamera(private val context: Context, private val onError: (String) -> Unit, private val onFrame: (Frame) -> Unit) {
    /** Bild im NV21-Format; erst komprimiert, wenn jemand es braucht. */
    class Frame(private val nv21: ByteArray, private val w: Int, private val h: Int, private val turns: Int) {
        /** Erstes Byte: Vierteldrehungen im Uhrzeigersinn, danach das JPEG. */
        fun jpeg(small: Boolean): ByteArray {
            val out = ByteArrayOutputStream(32_000)
            out.write(turns)
            if (small) YuvImage(half(), ImageFormat.NV21, w / 2, h / 2, null).compressToJpeg(Rect(0, 0, w / 2, h / 2), 40, out)
            else YuvImage(nv21, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), 60, out)
            return out.toByteArray()
        }

        private fun half(): ByteArray {
            val hw = w / 2; val hh = h / 2
            val o = ByteArray(hw * hh * 3 / 2)
            for (y in 0 until hh) for (x in 0 until hw) o[y * hw + x] = nv21[y * 2 * w + x * 2]
            for (y in 0 until hh / 2) for (x in 0 until hw / 2) {
                val from = w * h + y * 2 * w + x * 4
                val to = hw * hh + y * hw + x * 2
                o[to] = nv21[from]; o[to + 1] = nv21[from + 1]
            }
            return o
        }
    }

    private val cm = context.getSystemService(CameraManager::class.java)
    private var thread: HandlerThread? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var tilt: OrientationEventListener? = null
    @Volatile private var degrees = 0
    @Volatile private var generation = 0
    private var front = false
    private var light = false
    var running = false
        private set

    /** Einschalten oder umstellen; mehrfacher Aufruf mit denselben Werten ändert nichts. */
    @Synchronized fun start(front: Boolean, light: Boolean, wanted: () -> Boolean) {
        if (running && this.front == front && this.light == light) return
        if (running && this.front == front) { this.light = light; repeatRequest(); return }
        stop()
        this.front = front; this.light = light
        running = true
        runCatching { open(++generation, wanted) }.onFailure { stop(); onError("Kamera startet nicht: ${it.message}") }
    }

    @Synchronized fun stop() {
        running = false
        generation++
        runCatching { session?.close() }; session = null
        runCatching { device?.close() }; device = null
        runCatching { reader?.close() }; reader = null
        runCatching { tilt?.disable() }; tilt = null
        thread?.quitSafely(); thread = null
    }

    private fun characteristics() = device?.let { cm.getCameraCharacteristics(it.id) }

    @SuppressLint("MissingPermission")
    private fun open(gen: Int, wanted: () -> Boolean) {
        val facing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val ids = cm.cameraIdList
        val id = ids.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing } ?: ids.firstOrNull() ?: error("keine Kamera")
        val ch = cm.getCameraCharacteristics(id)
        val sensor = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val isFront = ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        val h = HandlerThread("baby-cam").also { it.start(); thread = it }
        val handler = Handler(h.looper)
        // Das Babygerät steht oft quer im Regal: Bild nach der tatsächlichen Lage drehen
        tilt = object : OrientationEventListener(context) {
            override fun onOrientationChanged(o: Int) { if (o != ORIENTATION_UNKNOWN) degrees = (o + 45) / 90 * 90 % 360 }
        }.also { if (it.canDetectOrientation()) it.enable() }
        val r = ImageReader.newInstance(W, H, ImageFormat.YUV_420_888, 2)
        reader = r
        r.setOnImageAvailableListener({ ir ->
            val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                if (gen != generation || !wanted()) return@setOnImageAvailableListener
                val turn = if (isFront) (sensor - degrees + 360) % 360 else (sensor + degrees) % 360
                onFrame(Frame(brighten(nv21(img), img.width * img.height), img.width, img.height, turn / 90))
            } catch (_: Exception) { /* Bild ging beim Umschalten verloren */ } finally { img.close() }
        }, handler)
        cm.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) {
                if (gen != generation) { d.close(); return }
                device = d
                @Suppress("DEPRECATION")
                runCatching {
                    d.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) { if (gen == generation) { session = s; repeatRequest() } }
                        override fun onConfigureFailed(s: CameraCaptureSession) { if (gen == generation) { stop(); onError("Kamera startet nicht.") } }
                    }, handler)
                }.onFailure { stop(); onError("Kamera startet nicht.") }
            }
            override fun onDisconnected(d: CameraDevice) { d.close(); if (gen == generation) { stop(); onError("Eine andere App benutzt gerade die Kamera.") } }
            override fun onError(d: CameraDevice, error: Int) { d.close(); if (gen == generation) { stop(); onError("Kamera-Fehler $error.") } }
        }, handler)
    }

    private fun repeatRequest() {
        val d = device ?: return
        val s = session ?: return
        runCatching {
            val ch = characteristics()
            val req = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(reader!!.surface)
                // Kleinste Bildrate = längste Belichtung: im dunklen Kinderzimmer mehr zu sehen
                ch?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.sortedWith(compareBy({ it.lower }, { -it.upper }))?.firstOrNull { it.upper >= 10 }
                    ?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                if (light && ch?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH)
            }.build()
            s.setRepeatingRequest(req, null, Handler(thread!!.looper))
        }.onFailure { onError("Kamera startet nicht.") }
    }

    private fun nv21(img: Image): ByteArray {
        val w = img.width; val h = img.height
        val out = ByteArray(w * h * 3 / 2)
        val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
        var pos = 0
        for (row in 0 until h) { y.buffer.position(row * y.rowStride); y.buffer.get(out, pos, w); pos += w }
        val ub = u.buffer; val vb = v.buffer
        for (row in 0 until h / 2) for (col in 0 until w / 2) {
            out[pos++] = vb.get(row * v.rowStride + col * v.pixelStride)
            out[pos++] = ub.get(row * u.rowStride + col * u.pixelStride)
        }
        return out
    }

    private fun brighten(b: ByteArray, pixels: Int): ByteArray {
        var sum = 0L
        var i = 0
        while (i < pixels) { sum += b[i].toInt() and 0xFF; i += 16 }
        val mean = (sum / (pixels / 16)).toInt()
        if (mean >= 55) return b
        val gain = (80f / mean.coerceAtLeast(12)).coerceAtMost(5f)
        val table = ByteArray(256) { ((it - 6).coerceAtLeast(0) * gain).toInt().coerceAtMost(255).toByte() }
        for (k in 0 until pixels) b[k] = table[b[k].toInt() and 0xFF]
        return b
    }

    private companion object { const val W = 640; const val H = 480 }
}
