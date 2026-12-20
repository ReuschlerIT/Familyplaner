package de.reuschlerit.familyplaner.ui.extras

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.phase3.DateButton
import de.reuschlerit.familyplaner.ui.phase3.TimeButton
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Texterkennung auf dem Handy (ML Kit, offline): Foto → Text. */
internal suspend fun recognize(context: Context, uri: Uri): String = suspendCancellableCoroutine { cont ->
    val image = InputImage.fromFilePath(context, uri)
    val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    client.process(image)
        .addOnSuccessListener { cont.resume(it.text); client.close() }
        .addOnFailureListener { cont.resumeWithException(it); client.close() }
}

/** 0.16.5: Texterkennung mit Lage jedes Worts (für Tabellen wie Fahrplanaushänge). */
internal suspend fun recognizeWords(context: Context, uri: Uri): Pair<String, List<de.reuschlerit.familyplaner.shared.OcrWord>> = suspendCancellableCoroutine { cont ->
    val image = InputImage.fromFilePath(context, uri)
    val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    client.process(image)
        .addOnSuccessListener { r ->
            val words = r.textBlocks.flatMap { b -> b.lines.flatMap { l -> l.elements } }.mapNotNull { e ->
                val box = e.boundingBox ?: return@mapNotNull null
                de.reuschlerit.familyplaner.shared.OcrWord(e.text, box.left, box.top, box.right, box.bottom)
            }
            cont.resume(r.text to words); client.close()
        }
        .addOnFailureListener { cont.resumeWithException(it); client.close() }
}

/** Foto verkleinern (max. 1600 px) für den Beleg im Haushaltsbuch bzw. an der Pinnwand. */
private suspend fun jpeg(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }.getOrNull()
}

/**
 * Zettel-Scanner (Elternbrief, Einladung, Terminkarte → Termin oder Pinnwand-Notiz) und
 * Kassenbon-Scanner (→ Ausgabe im Haushaltsbuch). [receipt] = gleich als Kassenbon starten.
 */
@Composable
fun ScannerScreen(nav: NavHostController, receipt: Boolean = false, vm: ExtrasViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    vm.members.collectAsStateWithLifecycle()
    val canReceipt = vm.isParent && vm.canWrite(Module.HOUSEHOLD_BOOK)
    var mode by remember { mutableIntStateOf(if (receipt && canReceipt) 1 else 0) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val camFile = remember { File(context.cacheDir, "scans").apply { mkdirs() }.let { File(it, "scan.jpg") } }
    val camUri = remember { FileProvider.getUriForFile(context, context.packageName + ".files", camFile) }

    fun process(uri: Uri) {
        photo = uri; text = null; error = null; busy = true
        scope.launch {
            preview = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) } }.getOrNull()
            }
            runCatching { recognize(context, uri) }
                .onSuccess { t -> if (t.isBlank()) error = "Kein Text erkannt. Bitte gerade, hell und scharf fotografieren." else text = t }
                .onFailure {
                    error = if (it is com.google.mlkit.common.MlKitException && it.errorCode == com.google.mlkit.common.MlKitException.UNAVAILABLE)
                        "Die Texterkennung wird gerade über die Google-Play-Dienste eingerichtet (einmalig, braucht Internet). Bitte in einer Minute nochmal versuchen."
                    else "Texterkennung fehlgeschlagen: ${it.message}"
                }
            busy = false
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) process(camUri) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { process(it) } }

    SubScaffold(if (mode == 1) "Kassenbon-Scanner" else "Zettel-Scanner", nav) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canReceipt) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(mode == 0, { mode = 0 }, label = { Text("📄 Zettel → Termin") })
                FilterChip(mode == 1, { mode = 1 }, label = { Text("🧾 Kassenbon → Haushaltsbuch") })
            }
            Text(if (mode == 0) "Elternbrief, Einladung zum Kindergeburtstag oder Terminkarte vom Arzt fotografieren – Datum, Uhrzeit und Ort werden erkannt."
                else "Kassenbon fotografieren – Summe, Datum und Geschäft werden erkannt und als Ausgabe ins Haushaltsbuch übernommen.",
                style = MaterialTheme.typography.bodyMedium)
            Text("Die Texterkennung läuft nur auf diesem Handy, das Foto wird dafür nicht verschickt.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { takePhoto.launch(camUri) }, enabled = !busy) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Fotografieren") }
                OutlinedButton(onClick = { pick.launch("image/*") }, enabled = !busy) { Icon(Icons.Default.Image, null); Spacer(Modifier.width(6.dp)); Text("Aus Galerie") }
            }
            preview?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Text("  Text wird erkannt …") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            text?.let { t ->
                key(t, mode) {
                    if (mode == 0) EventResult(vm, t, photo!!, onDone = { nav.popBackStack() }) else ReceiptResult(vm, t, photo!!, onDone = { nav.popBackStack() })
                }
            }
        }
    }
}

@Composable
private fun EventResult(vm: ExtrasViewModel, text: String, photo: Uri, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val found = remember(text) { Scanner.parseEvent(text, LocalDate.now()) }
    var title by remember { mutableStateOf(found.title) }
    var date by remember { mutableStateOf(found.date ?: LocalDate.now()) }
    var allDay by remember { mutableStateOf(found.start == null) }
    var start by remember { mutableStateOf(found.start ?: LocalTime.of(9, 0)) }
    var end by remember { mutableStateOf(found.end ?: (found.start ?: LocalTime.of(9, 0)).plusHours(1)) }
    var location by remember { mutableStateOf(found.location ?: "") }
    var notes by remember { mutableStateOf(found.notes) }
    var who by remember { mutableStateOf(emptySet<String>()) }
    var saving by remember { mutableStateOf(false) }
    Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Erkannt – bitte prüfen", fontWeight = FontWeight.SemiBold)
        if (found.date == null) Text("⚠ Kein Datum gefunden – bitte wählen.", color = MaterialTheme.colorScheme.error)
        OutlinedTextField(title, { title = it.take(120) }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        DateButton(date, "Datum") { date = it }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Ganztägig", Modifier.weight(1f)); Switch(allDay, { allDay = it }) }
        if (!allDay) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeButton(start) { start = it; if (!end.isAfter(it)) end = it.plusHours(1) }; Text("bis"); TimeButton(end) { end = it }
        }
        OutlinedTextField(location, { location = it.take(200) }, label = { Text("Ort") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Für wen?", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            vm.people.forEach { m -> FilterChip(m.id in who, { who = if (m.id in who) who - m.id else who + m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) }) }
        }
        OutlinedTextField(notes, { notes = it.take(4000) }, label = { Text("Erkannter Text / Notizen") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !saving && title.isNotBlank() && vm.canWrite(Module.CALENDAR), onClick = {
                val zone = ZoneId.systemDefault()
                val s = if (allDay) date.atStartOfDay(zone) else date.atTime(start).atZone(zone)
                val e = if (allDay) date.plusDays(1).atStartOfDay(zone) else date.atTime(end).atZone(zone)
                vm.save(RecordTypes.EVENT, EventData.serializer(), EventData(title.trim(), s.toInstant().toEpochMilli(), e.toInstant().toEpochMilli(), allDay,
                    location.trim().ifEmpty { null }, notes.trim().ifEmpty { null }, who.toList()), msg = "Termin eingetragen ✓ ${date.dayOfMonth}.${date.monthValue}.")
                onDone()
            }) { Icon(Icons.Default.Event, null); Spacer(Modifier.width(6.dp)); Text("In den Kalender") }
            OutlinedButton(enabled = !saving && vm.canWrite(Module.PINBOARD), onClick = {
                saving = true
                scope.launch {
                    val media = jpeg(context, photo)?.let { vm.upload(it, "image/jpeg").getOrNull() }
                    val when_ = if (found.date != null || date != LocalDate.now()) " · ${date.dayOfMonth}.${date.monthValue}." + (if (!allDay) " $start" else "") else ""
                    vm.save(RecordTypes.PIN_POST, PinPostData.serializer(), PinPostData("📄 ${title.trim()}$when_" + (location.trim().takeIf { it.isNotEmpty() }?.let { "\n📍 $it" } ?: ""),
                        mediaId = media), msg = "An die Pinnwand geheftet ✓")
                    saving = false
                    onDone()
                }
            }) { Icon(Icons.Default.PushPin, null); Spacer(Modifier.width(6.dp)); Text("Als Notiz") }
        }
    } }
}

@Composable
private fun ReceiptResult(vm: ExtrasViewModel, text: String, photo: Uri, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val found = remember(text) { Scanner.parseReceipt(text, LocalDate.now()) }
    var amount by remember { mutableStateOf(found.totalCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var date by remember { mutableStateOf(found.date ?: LocalDate.now()) }
    var shop by remember { mutableStateOf(found.merchant ?: "") }
    var category by remember { mutableStateOf(found.category) }
    var keepPhoto by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    Card { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Erkannt – bitte prüfen", fontWeight = FontWeight.SemiBold)
        if (found.totalCents == null) Text("⚠ Keine Summe gefunden – bitte eintragen.", color = MaterialTheme.colorScheme.error)
        OutlinedTextField(amount, { amount = it.take(12) }, label = { Text("Betrag (€)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        DateButton(date, "Datum") { date = it }
        OutlinedTextField(shop, { shop = it.take(80) }, label = { Text("Geschäft / Text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Household.EXPENSE_CATEGORIES.forEach { (c, e) -> FilterChip(category == c, { category = c }, label = { Text("$e $c") }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Foto als Beleg speichern", Modifier.weight(1f)); Switch(keepPhoto, { keepPhoto = it }) }
        TextButton(onClick = { showText = !showText }) { Text(if (showText) "Erkannten Text ausblenden" else "Erkannten Text zeigen") }
        if (showText) Text(text, style = MaterialTheme.typography.bodySmall)
        Button(enabled = !saving && (Money.parse(amount) ?: 0) > 0, onClick = {
            saving = true
            scope.launch {
                val media = if (keepPhoto) jpeg(context, photo)?.let { vm.upload(it, "image/jpeg").getOrNull() } else null
                val cents = Money.parse(amount)!!
                vm.save(RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), BookEntryData(cents, false, category, date.toString(), shop.trim(), media),
                    msg = "Ausgabe ${Money.format(cents)} im Haushaltsbuch ✓")
                saving = false
                onDone()
            }
        }) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(6.dp)); Text("Ins Haushaltsbuch") }
    } }
}
