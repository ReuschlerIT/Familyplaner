package de.reuschlerit.familyplaner.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.GeoPlace
import de.reuschlerit.familyplaner.shared.UpdateFamilyRequest
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

// ====================== Bilder laden / verkleinern ======================

/** Lädt ein Bild aus der Galerie, richtig gedreht und auf höchstens [maxEdge] Pixel verkleinert. */
fun loadBitmap(context: Context, uri: Uri, maxEdge: Int = 2048): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val f = minOf(1.0, maxEdge.toDouble() / max(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }
}.getOrNull()

fun Bitmap.toJpeg(quality: Int = 85): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

// ====================== Profilbild-Editor (Abschnitt 3.5) ======================

private fun editorMatrix(bmp: Bitmap, viewport: Float, scale: Float, offset: Offset, rotation: Int): Matrix {
    val rw = if (rotation % 180 == 0) bmp.width else bmp.height
    val rh = if (rotation % 180 == 0) bmp.height else bmp.width
    val base = max(viewport / rw, viewport / rh) // Bild füllt den Kreis vollständig
    return Matrix().apply {
        postTranslate(-bmp.width / 2f, -bmp.height / 2f)
        postRotate(rotation.toFloat())
        postScale(base * scale, base * scale)
        postTranslate(viewport / 2f + offset.x, viewport / 2f + offset.y)
    }
}

/** Zwei Finger zoomen, ein Finger verschiebt; runde Maske zeigt, was später zu sehen ist. */
@Composable
fun AvatarEditorDialog(bitmap: Bitmap, onCancel: () -> Unit, onApply: (ByteArray) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var rotation by remember { mutableIntStateOf(0) }
    val viewportDp = 300.dp
    val viewportPx = with(LocalDensity.current) { viewportDp.toPx() }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Bild zurechtrücken", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text("Mit zwei Fingern zoomen, mit einem verschieben", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 24.dp))
            Box(
                Modifier.size(viewportDp).clipToBounds().pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 8f)
                        offset += pan
                    }
                },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, editorMatrix(bitmap, viewportPx, scale, offset, rotation), paint) }
                    val mask = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                        addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                    }
                    drawPath(mask, Color.Black.copy(alpha = 0.6f))
                    drawCircle(Color.White, radius = size.minDimension / 2 - 1, style = Stroke(2f))
                }
            }
            Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { rotation = (rotation + 90) % 360 }) {
                    Icon(Icons.Default.RotateRight, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Drehen", color = Color.White)
                }
            }
            Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onCancel) { Text("Abbrechen", color = Color.White) }
                Button(onClick = {
                    val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(out)
                    c.drawColor(android.graphics.Color.WHITE)
                    val m = editorMatrix(bitmap, viewportPx, scale, offset, rotation).apply { postScale(512f / viewportPx, 512f / viewportPx) }
                    c.drawBitmap(bitmap, m, paint)
                    onApply(out.toJpeg(90))
                }) { Text("Übernehmen") }
            }
        }
    }
}

// ====================== Profil ======================

/** Eigenes Profil oder (für Eltern) das Profilbild eines anderen Mitglieds. */
@Composable
fun ProfileScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String? = null) {
    val me by vm.me.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val targetId = memberId ?: me?.member?.id
    val target = members.firstOrNull { it.id == targetId } ?: me?.member?.takeIf { it.id == targetId }
    val isSelf = targetId == me?.member?.id
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(target?.name) { mutableStateOf(target?.name ?: "") }
    var color by remember(target?.color) { mutableStateOf(target?.color ?: "#2E7D6B") }
    var phone by remember(target?.phone) { mutableStateOf(target?.phone ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { editing = withContext(Dispatchers.IO) { loadBitmap(context, uri) }; if (editing == null) error = "Bild konnte nicht geladen werden." }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp -> if (bmp != null) editing = bmp }

    SubScaffold(if (isSelf) "Mein Profil" else "Profil von ${target?.name ?: ""}", nav) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Avatar(name.ifBlank { "?" }, color, 128.dp, mediaId = target?.avatarMediaId)
                if (busy) CircularProgressIndicator()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Foto wählen")
                }
                TextButton(onClick = { camera.launch(null) }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Kamera") }
                if (target?.avatarMediaId != null) TextButton(onClick = {
                    busy = true
                    vm.uploadAvatar(targetId!!, null) { error = it; busy = false }
                }) { Text("Entfernen") }
            }
            if (isSelf) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Farbe")
                ColorPicker(color) { color = it }
                OutlinedTextField(
                    phone, { v -> phone = v.filter { it.isDigit() || it in "+ /-()" }.take(40) },
                    label = { Text("Handynummer (für „Anrufen“ bei SOS)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                ErrorText(error)
                Button(onClick = { vm.updateMe(name.trim(), color, phone.trim()) { err -> error = err; if (err == null) nav.popBackStack() } }, enabled = name.isNotBlank()) { Text("Speichern") }
            } else {
                target?.phone?.let { Text("📞 $it") }
                if (vm.isParent && target?.role != de.reuschlerit.familyplaner.shared.Role.PARENT) {
                    OutlinedButton(onClick = { nav.navigate("notification-settings?member=$targetId") }) { Text("Benachrichtigungen von ${target?.name ?: ""}") }
                }
                ErrorText(error)
            }
        }
    }

    editing?.let { bmp ->
        AvatarEditorDialog(bmp, onCancel = { editing = null }) { jpeg ->
            editing = null
            busy = true
            vm.uploadAvatar(targetId!!, jpeg) { error = it; busy = false }
        }
    }
}

// ====================== Familien-Einstellungen ======================

@Composable
fun FamilySettingsScreen(vm: FamilyViewModel, nav: NavHostController) {
    val me by vm.me.collectAsStateWithLifecycle()
    val family = me?.family
    var name by remember(family?.name) { mutableStateOf(family?.name ?: "") }
    var approval by remember(family?.requireApproval) { mutableStateOf(family?.requireApproval ?: true) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GeoPlace>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        if (query.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(400) // erst suchen, wenn nicht mehr getippt wird
        results = vm.searchPlace(query)
    }
    SubScaffold("Familie", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(name, { name = it }, label = { Text("Familienname") }, singleLine = true, enabled = vm.isParent, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Neue Mitglieder bestätigen")
                        Text("Nach dem Beitritt muss ein Elternteil zustimmen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(approval, { approval = it }, enabled = vm.isParent)
                }
                if (vm.isParent) Button(onClick = { vm.updateFamily(UpdateFamilyRequest(name = name, requireApproval = approval)) { message = it ?: "Gespeichert ✓" } }) { Text("Speichern") }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                SectionTitle("Wohnort (für das Wetter)")
                Text(family?.placeName ?: "Noch nicht festgelegt", style = MaterialTheme.typography.titleMedium)
                if (vm.isParent) OutlinedTextField(
                    query, { query = it }, label = { Text("Ort suchen") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth(),
                )
            }
            items(results) { p ->
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = { Text(listOfNotNull(p.region, p.country).joinToString(", ")) },
                    leadingContent = { Icon(Icons.Default.Place, null) },
                    modifier = Modifier.clickable {
                        vm.updateFamily(UpdateFamilyRequest(placeName = p.name, latitude = p.latitude, longitude = p.longitude)) { message = it ?: "Wohnort gespeichert ✓" }
                        query = ""
                    },
                )
            }
        }
    }
}
