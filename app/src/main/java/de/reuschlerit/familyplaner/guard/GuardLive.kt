package de.reuschlerit.familyplaner.guard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import de.reuschlerit.familyplaner.R
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.shared.LiveSource
import de.reuschlerit.familyplaner.shared.LiveState
import de.reuschlerit.familyplaner.shared.LiveStateUpdate
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

/**
 * Live-Ansicht am Kindgerät: Das Kind sieht, wer was sehen möchte, und muss zustimmen.
 * Bildschirm: Android fragt zusätzlich selbst („Aufnahme starten?“). Kamera: Übertragung nur mit sichtbarer Benachrichtigung.
 */
class GuardLiveActivity : ComponentActivity() {
    companion object {
        private const val ID_ASK = 4905
        fun ask(context: Context, sessionId: String, source: LiveSource, from: String) {
            val i = Intent(context, GuardLiveActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("id", sessionId).putExtra("source", source.name).putExtra("from", from)
            val pi = PendingIntent.getActivity(context, 9, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, GuardEngine.CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("👀 $from möchte ${what(source)} sehen").setContentText("Antippen zum Zulassen oder Ablehnen")
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_CALL)
                .setContentIntent(pi).setFullScreenIntent(pi, true).setAutoCancel(true).setTimeoutAfter(90_000).build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_ASK, n) }
            runCatching { context.startActivity(i) }
        }

        fun what(s: LiveSource) = when (s) {
            LiveSource.SCREEN -> "deinen Bildschirm"
            LiveSource.CAMERA_BACK -> "deine Kamera (hinten)"
            LiveSource.CAMERA_FRONT -> "deine Kamera (vorne)"
        }
    }

    private lateinit var sessionId: String
    private lateinit var source: LiveSource
    private var from = "Mama oder Papa"
    private var answered = false

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK && r.data != null) {
            GuardLiveService.start(this, sessionId, source, from, r.resultCode, r.data)
            answered = true
            finish()
        } else decline("Bildschirmaufnahme nicht erlaubt.")
    }
    private val camera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else decline("Kamera nicht erlaubt.")
    }

    private fun decline(msg: String) {
        answered = true
        val id = sessionId
        CoroutineScope(Dispatchers.IO).launch { runCatching { GuardEngine.api.guardLiveState(id, LiveStateUpdate(LiveState.DECLINED, msg)) } }
        finish()
    }

    private fun startCamera() {
        GuardLiveService.start(this, sessionId, source, from, 0, null)
        answered = true
        finish()
    }

    private fun accept() {
        getSystemService(NotificationManager::class.java).cancel(ID_ASK)
        when (source) {
            LiveSource.SCREEN -> projection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            else -> if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
                else camera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionId = intent.getStringExtra("id") ?: return finish()
        source = runCatching { LiveSource.valueOf(intent.getStringExtra("source") ?: "") }.getOrDefault(LiveSource.SCREEN)
        from = intent.getStringExtra("from") ?: from
        setContent {
            FamilyplanerTheme {
                // Nach 60 Sekunden ohne Antwort automatisch ablehnen
                LaunchedEffect(Unit) { delay(60_000); if (!answered) decline("Keine Antwort am Kindgerät.") }
                Box(Modifier.fillMaxSize().background(Color(0xFF0F172A)).padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("👀", fontSize = 64.sp)
                        Text("$from möchte ${what(source)} sehen", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("Solange übertragen wird, siehst du oben eine Benachrichtigung und kannst jederzeit beenden. Höchstens ${Guard.LIVE_MAX_MS / 60_000} Minuten.",
                            color = Color.White.copy(alpha = .8f), textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { decline("Abgelehnt.") }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("Ablehnen") }
                            Button(onClick = { accept() }) { Text("Zulassen") }
                        }
                    }
                }
            }
        }
    }
}

/** Überträgt Bildschirm oder Kamera als Einzelbilder (ca. 1–2 pro Sekunde) an den Server. */
class GuardLiveService : Service() {
    companion object {
        private const val ID = 4906
        @Volatile private var running: GuardLiveService? = null

        fun start(context: Context, id: String, source: LiveSource, from: String, resultCode: Int, data: Intent?) {
            val i = Intent(context, GuardLiveService::class.java).putExtra("id", id).putExtra("source", source.name).putExtra("from", from)
                .putExtra("code", resultCode).apply { data?.let { putExtra("data", it) } }
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context, message: String) {
            running?.finish(message) ?: context.stopService(Intent(context, GuardLiveService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sessionId: String? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var cam: CameraDevice? = null
    private var camSession: CameraCaptureSession? = null
    private var thread: HandlerThread? = null
    @Volatile private var latest: ByteArray? = null
    @Volatile private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("id") ?: run { stopSelf(); return START_NOT_STICKY }
        if (running != null) running?.cleanup()
        running = this
        sessionId = id
        stopped = false
        val source = runCatching { LiveSource.valueOf(intent.getStringExtra("source") ?: "") }.getOrDefault(LiveSource.SCREEN)
        val from = intent.getStringExtra("from") ?: "Mama oder Papa"
        val stop = PendingIntent.getBroadcast(this, ID, Intent(this, GuardActionReceiver::class.java).setAction(GuardActionReceiver.STOP_LIVE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, GuardEngine.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("🔴 $from sieht ${GuardLiveActivity.what(source)}").setContentText("Antippen zum Beenden")
            .setOngoing(true).setContentIntent(stop).addAction(0, "Beenden", stop).build()
        val type = when {
            source == LiveSource.SCREEN && Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            source != LiveSource.SCREEN && Build.VERSION.SDK_INT >= 30 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            else -> 0
        }
        runCatching { if (Build.VERSION.SDK_INT >= 29 && type != 0) startForeground(ID, n, type) else startForeground(ID, n) }
            .onFailure { finish("Übertragung konnte nicht starten."); return START_NOT_STICKY }
        val started = runCatching {
            if (source == LiveSource.SCREEN) {
                @Suppress("DEPRECATION") val data: Intent = intent.getParcelableExtra("data") ?: error("keine Freigabe")
                startScreen(intent.getIntExtra("code", 0), data)
            } else startCamera(source == LiveSource.CAMERA_FRONT)
        }
        if (started.isFailure) { finish("Übertragung fehlgeschlagen: ${started.exceptionOrNull()?.message}"); return START_NOT_STICKY }
        scope.launch { runCatching { GuardEngine.api.guardLiveState(id, LiveStateUpdate(LiveState.ACTIVE)) }; loop(id) }
        return START_NOT_STICKY
    }

    private suspend fun loop(id: String) {
        val until = System.currentTimeMillis() + Guard.LIVE_MAX_MS
        var errors = 0
        while (!stopped && System.currentTimeMillis() < until) {
            delay(700)
            val frame = latest ?: continue
            latest = null
            val info = runCatching { GuardEngine.api.guardLivePutFrame(id, frame) }.getOrNull()
            if (info == null) { if (++errors > 15) break else continue }
            errors = 0
            if (info.state == LiveState.ENDED || info.state == LiveState.DECLINED) { finish(null, report = false); return }
        }
        finish("Zeit abgelaufen.")
    }

    private fun jpeg(b: Bitmap, rotate: Int = 0): ByteArray {
        val edge = 720f
        val scale = (edge / maxOf(b.width, b.height)).coerceAtMost(1f)
        val m = Matrix().apply { postScale(scale, scale); if (rotate != 0) postRotate(rotate.toFloat()) }
        val out = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        var q = 60
        var bytes: ByteArray
        do {
            bytes = ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
            q -= 15
        } while (bytes.size > Guard.MAX_FRAME_BYTES && q > 15)
        return bytes
    }

    @SuppressLint("WrongConstant")
    private fun startScreen(code: Int, data: Intent) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val p = mpm.getMediaProjection(code, data) ?: error("keine Freigabe")
        projection = p
        val h = HandlerThread("live").also { it.start(); thread = it }
        val handler = Handler(h.looper)
        p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { finish("Am Kindgerät beendet.") } }, handler)
        val metrics = resources.displayMetrics
        val f = (720f / maxOf(metrics.widthPixels, metrics.heightPixels)).coerceAtMost(1f)
        val w = (metrics.widthPixels * f).toInt() and 0x7FFFFFFE
        val hgt = (metrics.heightPixels * f).toInt() and 0x7FFFFFFE
        val r = ImageReader.newInstance(w, hgt, PixelFormat.RGBA_8888, 2)
        reader = r
        var last = 0L
        r.setOnImageAvailableListener({ ir ->
            val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - last < 600) return@setOnImageAvailableListener
                last = now
                val plane = img.planes[0]
                val rowPad = plane.rowStride - plane.pixelStride * img.width
                val bmp = Bitmap.createBitmap(img.width + rowPad / plane.pixelStride, img.height, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(plane.buffer)
                val cropped = Bitmap.createBitmap(bmp, 0, 0, img.width, img.height)
                latest = jpeg(cropped)
            } finally { img.close() }
        }, handler)
        display = p.createVirtualDisplay("familyplaner-live", w, hgt, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)
    }

    @SuppressLint("MissingPermission")
    private fun startCamera(front: Boolean) {
        val cm = getSystemService(CameraManager::class.java)
        val wanted = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == wanted } ?: cm.cameraIdList.first()
        val chars = cm.getCameraCharacteristics(id)
        val sensor = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val rotate = if (front) (360 - sensor) % 360 else sensor
        val h = HandlerThread("live-cam").also { it.start(); thread = it }
        val handler = Handler(h.looper)
        val r = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2)
        reader = r
        var last = 0L
        r.setOnImageAvailableListener({ ir ->
            val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - last < 600) return@setOnImageAvailableListener
                last = now
                val nv21 = yuvToNv21(img)
                val raw = ByteArrayOutputStream().also { YuvImage(nv21, ImageFormat.NV21, img.width, img.height, null).compressToJpeg(Rect(0, 0, img.width, img.height), 70, it) }.toByteArray()
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                latest = jpeg(bmp, rotate)
            } finally { img.close() }
        }, handler)
        cm.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                cam = device
                @Suppress("DEPRECATION")
                device.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        camSession = session
                        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(r.surface) }.build()
                        runCatching { session.setRepeatingRequest(req, null, handler) }
                    }
                    override fun onConfigureFailed(session: CameraCaptureSession) { finish("Kamera konnte nicht starten.") }
                }, handler)
            }
            override fun onDisconnected(device: CameraDevice) { finish("Kamera getrennt.") }
            override fun onError(device: CameraDevice, error: Int) { finish("Kamera-Fehler $error.") }
        }, handler)
    }

    private fun yuvToNv21(img: android.media.Image): ByteArray {
        val w = img.width; val h = img.height
        val out = ByteArray(w * h * 3 / 2)
        val y = img.planes[0]; val u = img.planes[1]; val v = img.planes[2]
        var pos = 0
        val yb = y.buffer
        for (row in 0 until h) { yb.position(row * y.rowStride); yb.get(out, pos, w); pos += w }
        val ub = u.buffer; val vb = v.buffer
        for (row in 0 until h / 2) for (col in 0 until w / 2) {
            val vi = row * v.rowStride + col * v.pixelStride
            val ui = row * u.rowStride + col * u.pixelStride
            out[pos++] = vb.get(vi); out[pos++] = ub.get(ui)
        }
        return out
    }

    fun cleanup() {
        stopped = true
        runCatching { camSession?.close() }; camSession = null
        runCatching { cam?.close() }; cam = null
        runCatching { display?.release() }; display = null
        runCatching { projection?.stop() }; projection = null
        runCatching { reader?.close() }; reader = null
        runCatching { thread?.quitSafely() }; thread = null
    }

    fun finish(message: String?, report: Boolean = true) {
        if (stopped && running !== this) return
        val id = sessionId
        cleanup()
        if (report && id != null) CoroutineScope(Dispatchers.IO).launch { runCatching { GuardEngine.api.guardLiveState(id, LiveStateUpdate(LiveState.ENDED, message)) } }
        if (running === this) running = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() { cleanup(); if (running === this) running = null; scope.cancel(); super.onDestroy() }
}
