package de.reuschlerit.familyplaner.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.ui.theme.FpColors
import de.reuschlerit.familyplaner.ui.theme.parseColor

/** Liefert die Adresse eines Bildes auf dem Server (id, Vorschaubild?). Wird in der Hauptansicht gesetzt. */
val LocalMediaUrl = staticCompositionLocalOf<(String, Boolean) -> String?> { { _, _ -> null } }

/** Rundes Profilbild mit Ring in der Mitgliedsfarbe; ohne Foto die Initialen (Worklist 3.5). */
@Composable
fun Avatar(name: String, color: String, size: Dp = 40.dp, modifier: Modifier = Modifier, mediaId: String? = null) {
    val c = parseColor(color)
    val initials = name.trim().split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val large = size > 72.dp
    val thumb = mediaId?.let { LocalMediaUrl.current(it, true) }
    val full = if (large) mediaId?.let { LocalMediaUrl.current(it, false) } else null
    Box(
        modifier
            .size(size)
            .border(2.dp, c, CircleShape)
            .padding(3.dp)
            .clip(CircleShape)
            .background(c.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, color = c, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        // Große Bilder (Anruf, Profil): sofort das kleine Vorschaubild zeigen (meist schon auf dem Handy),
        // das scharfe Foto legt sich darüber, sobald es geladen ist (0.19.6).
        if (thumb != null) AsyncImage(model = thumb, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (full != null) AsyncImage(model = full, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun MemberAvatar(member: MemberDto?, size: Dp = 40.dp, modifier: Modifier = Modifier) =
    Avatar(member?.name ?: "?", member?.color ?: "#9CA3AF", size, modifier, member?.avatarMediaId)

/** Bild vom Server (z. B. im Chat oder auf der Pinnwand). */
@Composable
fun ServerImage(mediaId: String, thumb: Boolean, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, keep: Boolean = false) {
    val url = LocalMediaUrl.current(mediaId, thumb)
    if (keep) {
        // 0.16.4: Chat-Bilder dauerhaft speichern
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? de.reuschlerit.familyplaner.FamilyplanerApp
        if (app != null) { AsyncImage(model = url, contentDescription = null, imageLoader = app.chatImageLoader, contentScale = contentScale, modifier = modifier); return }
    }
    AsyncImage(model = url, contentDescription = null, contentScale = contentScale, modifier = modifier)
}

/** Farbauswahl für Mitglieder. */
@Composable
fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FpColors.Member.forEach { hex ->
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(parseColor(hex))
                    .clickable { onSelect(hex) },
                contentAlignment = Alignment.Center,
            ) {
                if (hex.equals(selected, ignoreCase = true)) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = androidx.compose.ui.unit.TextUnit(0.4f, androidx.compose.ui.unit.TextUnitType.Sp),
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

/** Moderne Karte: hellgraue Fläche ohne Schatten, große Rundung (folgt der Design-Einstellung). */
@Composable
fun FpCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth()
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val shape = MaterialTheme.shapes.large
    val border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Card(onClick = onClick, modifier = m, shape = shape, colors = colors, border = border, elevation = CardDefaults.cardElevation(0.dp)) {
            Column(Modifier.padding(18.dp), content = content)
        }
    } else {
        Card(modifier = m, shape = shape, colors = colors, border = border, elevation = CardDefaults.cardElevation(0.dp)) {
            Column(Modifier.padding(18.dp), content = content)
        }
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ErrorText(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
}

/** QR-Code als Bild (für Einladungen). */
@Composable
fun QrCode(content: String, size: Dp = 220.dp) {
    val bitmap = remember(content) {
        val px = 512
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, px, px, mapOf(EncodeHintType.MARGIN to 1))
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.RGB_565)
        for (x in 0 until px) for (y in 0 until px) bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        bmp.asImageBitmap()
    }
    Image(bitmap, contentDescription = "QR-Code", modifier = Modifier.size(size))
}
