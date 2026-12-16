package de.reuschlerit.familyplaner.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import de.reuschlerit.familyplaner.shared.WeatherResponse
import de.reuschlerit.familyplaner.ui.home.Sky
import de.reuschlerit.familyplaner.ui.home.SkyBackdrop
import de.reuschlerit.familyplaner.ui.home.currentSky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** true, wenn hinter der Seite ein eigener Hintergrund liegt (Seiten sind dann durchsichtig). */
val LocalBackgroundActive = staticCompositionLocalOf { false }

/** Zeichnet den gewählten App-Hintergrund (Farbe, Verlauf, Bild oder Wetter) hinter den Inhalt. */
@Composable
fun AppBackground(design: DesignSettings, weather: WeatherResponse?, content: @Composable () -> Unit) {
    if (!design.hasBackground) { content(); return }
    val dark = isAppDark(design)
    val base = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(base)) {
        when (design.background) {
            BackgroundMode.COLOR -> Box(Modifier.fillMaxSize().background(Color(design.bgColor)))
            BackgroundMode.GRADIENT -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(design.bgColor), Color(design.bgColor2)))))
            BackgroundMode.IMAGE -> {
                val bmp = rememberBackgroundImage(design.bgImage)
                bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            BackgroundMode.WEATHER -> SkyBackdrop(currentSky(weather), design.weatherStyle, design.animateWeather, Modifier.fillMaxSize())
            BackgroundMode.NONE -> if (design.mode == ThemeMode.SKY) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(SKY_GRADIENT)))
        }
        // Abdeckung für lesbaren Text: bei Bild/Wetter einstellbar, bei Farben im dunklen Design automatisch
        val dim = when (design.background) {
            BackgroundMode.IMAGE -> design.bgDim
            // Himmel und Design passen nicht zusammen (dunkler Himmel hinter hellem Design oder umgekehrt):
            // mindestens 55 % abdecken, damit Text gut lesbar bleibt
            BackgroundMode.WEATHER -> {
                val darkSky = currentSky(weather) in setOf(Sky.NIGHT_CLEAR, Sky.NIGHT_CLOUDY, Sky.STORM, Sky.RAIN, Sky.CLOUDY)
                if (darkSky != dark) maxOf(design.bgDim, 0.55f) else design.bgDim
            }
            BackgroundMode.NONE -> 0f
            // Helle Farbe im dunklen Design abdunkeln; ist die Farbe selbst schon dunkel, bleibt sie, wie gewählt.
            else -> if (dark && !design.colorBackgroundIsDark) 0.7f else 0f
        }
        if (dim > 0f) Box(Modifier.fillMaxSize().background(base.copy(alpha = dim)))
        CompositionLocalProvider(LocalBackgroundActive provides true) { content() }
    }
}

@Composable
private fun rememberBackgroundImage(path: String?): ImageBitmap? {
    val context = LocalContext.current
    val img by produceState<ImageBitmap?>(null, path) {
        value = path?.let { p -> withContext(Dispatchers.IO) { runCatching { decodeScaled(File(p), context.resources.displayMetrics.heightPixels)?.asImageBitmap() }.getOrNull() } }
    }
    return img
}

private fun decodeScaled(f: File, maxSide: Int): Bitmap? {
    if (!f.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Gewähltes Foto verkleinert in den App-Speicher kopieren (das Original bleibt unberührt). Liefert den Dateipfad. */
fun importBackgroundImage(context: Context, uri: Uri): String? = runCatching {
    val dir = File(context.filesDir, "design").apply { mkdirs() }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2400) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    // Drehung aus den EXIF-Daten übernehmen
    val rotation = context.contentResolver.openInputStream(uri)?.use {
        when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
            6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
        }
    } ?: 0f
    val out = if (rotation != 0f) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rotation) }, true) else bmp
    dir.listFiles()?.filter { it.name.startsWith("background") }?.forEach { it.delete() }
    val f = File(dir, "background-${System.currentTimeMillis()}.jpg")
    f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    f.path
}.getOrNull()
