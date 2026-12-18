package de.reuschlerit.familyplaner.ui.phase3

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ResultMetadataType
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMANY)
private fun String?.day(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** Gefundener Barcode eines Tickets. Bei [binary] ist [value] Base64 der Rohdaten. */
data class TicketCode(val value: String, val format: CodeFormat, val binary: Boolean)

/** Barcode in einem Bild finden (Screenshot, Foto, PDF-Seite) – läuft nur auf dem Handy. */
object TicketDecoder {
    private val formats = listOf(
        com.google.zxing.BarcodeFormat.AZTEC, com.google.zxing.BarcodeFormat.QR_CODE, com.google.zxing.BarcodeFormat.PDF_417,
        com.google.zxing.BarcodeFormat.DATA_MATRIX, com.google.zxing.BarcodeFormat.CODE_128, com.google.zxing.BarcodeFormat.EAN_13,
    )

    fun decode(bmp: Bitmap): TicketCode? {
        // Mehrere Größen versuchen: große Bilder verkleinern hilft oft, kleine nicht
        val sizes = listOf(bmp, scaled(bmp, 1600), scaled(bmp, 1000)).distinct()
        for (b in sizes) {
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            val src = RGBLuminanceSource(b.width, b.height, px)
            for (bin in listOf(HybridBinarizer(src), GlobalHistogramBinarizer(src))) {
                val r = runCatching {
                    MultiFormatReader().decode(BinaryBitmap(bin), mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.POSSIBLE_FORMATS to formats))
                }.getOrNull() ?: continue
                return toCode(r.text, r.barcodeFormat.name, (r.resultMetadata?.get(ResultMetadataType.BYTE_SEGMENTS) as? List<*>)?.filterIsInstance<ByteArray>())
            }
        }
        return null
    }

    /** Text oder Rohdaten: Tickets (VDV, UIC) enthalten Binärdaten, die als Text kaputtgingen. */
    fun toCode(text: String?, formatName: String?, segments: List<ByteArray>?): TicketCode? {
        val format = runCatching { CodeFormat.valueOf(formatName ?: "") }.getOrDefault(CodeFormat.QR_CODE)
        val bytes = segments?.takeIf { it.isNotEmpty() }?.fold(ByteArray(0)) { a, b -> a + b }
        val printable = text != null && text.isNotEmpty() && text.all { it == '\n' || it == '\r' || it == '\t' || (it >= ' ' && it != '\uFFFD' && it.code !in 0x7F..0x9F) }
        return when {
            bytes != null && !printable -> TicketCode(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), format, true)
            text != null && text.isNotEmpty() -> TicketCode(text, format, false)
            else -> null
        }
    }

    private fun scaled(b: Bitmap, maxEdge: Int): Bitmap {
        val edge = maxOf(b.width, b.height)
        if (edge <= maxEdge) return b
        val f = maxEdge.toFloat() / edge
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }

    /** Bild oder erste PDF-Seite laden (PDF in guter Auflösung für den Barcode). */
    fun load(context: Context, uri: Uri): Bitmap? {
        val mime = context.contentResolver.getType(uri).orEmpty()
        return if (mime == "application/pdf" || uri.toString().endsWith(".pdf", true)) pdfPage(context, uri)
        else context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }

    private fun pdfPage(context: Context, uri: Uri): Bitmap? {
        val fd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        return fd.use { pfd ->
            PdfRenderer(pfd).use { r ->
                if (r.pageCount == 0) return null
                r.openPage(0).use { p ->
                    val scale = (2000f / maxOf(p.width, p.height)).coerceIn(1f, 4f)
                    val bmp = Bitmap.createBitmap((p.width * scale).toInt(), (p.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(AColor.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }

    fun jpeg(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
}

@Composable
fun TicketsScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    SecureScreen()
    val codes by vm.codes.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    vm.me.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Item<CodeData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf<Item<CodeData>?>(null) }
    val today = LocalDate.now()
    val tickets = codes.filter { it.data.kind == CodeKind.TICKET }
    // Eigene Tickets zuerst, dann nach Person; abgelaufene ans Ende
    val sorted = tickets.sortedWith(compareBy(
        { if (it.data.holderId == vm.myId) 0 else 1 },
        { Tickets.state(it.data, today) == Tickets.State.EXPIRED },
        { vm.member(it.data.holderId)?.name ?: "" },
        { it.data.validTo ?: "9999" },
    ))
    fun canEdit(c: Item<CodeData>) = c.ownerId == vm.myId || (vm.isParent && vm.myId in c.data.sharedWith)

    SubScaffold("Tickets", nav, fab = {
        if (vm.canWrite(Module.CARDS)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Ticket hinzufügen") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tickets.isEmpty()) item {
                FpCard {
                    Text("Tickets der Familie an einem Ort", fontWeight = FontWeight.SemiBold)
                    Text("Deutschlandticket, Monatskarte, Bahn- oder Flugticket hinterlegen: Screenshot, PDF oder Foto auswählen – der QR- oder Aztec-Code wird erkannt. " +
                        "Für ein Kind angelegt, sieht das Kind sein Ticket in seiner App. Gespeichert verschlüsselt auf eurem Server.",
                        style = MaterialTheme.typography.bodySmall)
                    if (!vm.canWrite(Module.CARDS)) Text("Tickets legt ein Elternteil an.", style = MaterialTheme.typography.bodySmall)
                }
            }
            items(sorted, key = { it.id }) { t ->
                val c = t.data
                val state = Tickets.state(c, today)
                val holder = vm.member(c.holderId)
                Surface(onClick = { showing = t }, shape = RoundedCornerShape(18.dp),
                    color = if (state == Tickets.State.EXPIRED) MaterialTheme.colorScheme.surfaceVariant else Color(0xFFE3F2FD), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (holder != null) MemberAvatar(holder, 44.dp) else Text("🎫", fontSize = 32.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(c.title, fontWeight = FontWeight.Bold, color = Color(0xFF0D47A1))
                            Text(listOfNotNull(holder?.name, c.ticketType?.takeIf { it != c.title }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Color(0xFF37474F))
                            val until = c.validTo.day()?.let { "bis " + it.format(dayFmt) }
                            Text(listOfNotNull(state.label, until).joinToString(" "), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                color = when (state) { Tickets.State.EXPIRED -> Color(0xFFC62828); Tickets.State.EXPIRES_SOON -> Color(0xFFE65100); Tickets.State.NOT_YET -> Color(0xFF546E7A); else -> Color(0xFF2E7D32) })
                        }
                        Icon(Icons.Default.QrCode2, null, tint = Color(0xFF0D47A1), modifier = Modifier.size(32.dp))
                    }
                }
            }
            if (tickets.isNotEmpty()) item {
                Text("Tipp: Ticket antippen zeigt es groß mit voller Helligkeit. Manche Verkehrsbetriebe erkennen nur Tickets in ihrer eigenen App – im Zweifel dort vorzeigen.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    showing?.let { t ->
        TicketView(t.data, vm.member(t.data.holderId), canEdit = canEdit(t), onEdit = { showing = null; editing = t },
            onNextMonth = if (canEdit(t)) ({ vm.save(RecordTypes.CODE, CodeData.serializer(), Tickets.nextMonth(t.data), t.id); showing = null; Feedback.show("Für den nächsten Monat eingetragen ✓") }) else null,
            onDismiss = { showing = null })
    }
    if (creating || editing != null) TicketDialog(vm, members, editing?.data,
        onDelete = editing?.let { e -> { vm.delete(e.id); editing = null } },
        onDismiss = { creating = false; editing = null }) { data ->
        vm.save(RecordTypes.CODE, CodeData.serializer(), data, editing?.id); creating = false; editing = null
        Feedback.show("Ticket gespeichert ✓")
    }
}

/** Ticket groß zum Vorzeigen: Bildschirm auf volle Helligkeit, Code oder Original-Bild. */
@Composable
private fun TicketView(c: CodeData, holder: MemberDto?, canEdit: Boolean, onEdit: () -> Unit, onNextMonth: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    DisposableEffect(Unit) {
        val old = activity?.window?.attributes?.screenBrightness
        activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = 1f } }
        onDispose { activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = old ?: -1f } } }
    }
    val hasCode = c.value.isNotBlank() && c.format != CodeFormat.TEXT
    // Original-Bild zuerst (so wie ausgestellt); erzeugter Code als Alternative
    var showOriginal by remember { mutableStateOf(c.mediaId != null) }
    val state = Tickets.state(c, LocalDate.now())
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.White) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0D47A1))
                        holder?.let { Text(it.name, fontSize = 18.sp, color = Color(0xFF263238)) }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Schließen", tint = Color(0xFF263238)) }
                }
                val from = c.validFrom.day()?.format(dayFmt)
                val to = c.validTo.day()?.format(dayFmt)
                if (from != null || to != null) Text(listOfNotNull(from?.let { "ab $it" }, to?.let { "bis $it" }).joinToString(" "), color = Color(0xFF37474F))
                Text(state.label.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold,
                    color = when (state) { Tickets.State.EXPIRED -> Color(0xFFC62828); Tickets.State.EXPIRES_SOON -> Color(0xFFE65100); Tickets.State.NOT_YET -> Color(0xFF546E7A); else -> Color(0xFF2E7D32) })
                Spacer(Modifier.height(12.dp))
                if (showOriginal && c.mediaId != null) {
                    ServerImage(c.mediaId!!, thumb = false, modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp), contentScale = ContentScale.Fit)
                } else if (hasCode) {
                    BarcodeImage(c.value, c.format, Modifier.fillMaxWidth().aspectRatio(if (c.format == CodeFormat.PDF_417 || c.format == CodeFormat.CODE_128) 2.5f else 1f), binary = c.binary)
                } else Text("Kein Code hinterlegt.", color = Color(0xFF546E7A))
                if (c.mediaId != null && hasCode) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    FilterChip(showOriginal, { showOriginal = true }, label = { Text("Original") })
                    FilterChip(!showOriginal, { showOriginal = false }, label = { Text("Nur Code groß") })
                }
                c.note?.let { Text(it, color = Color(0xFF37474F), modifier = Modifier.padding(top = 10.dp), textAlign = TextAlign.Center) }
                Spacer(Modifier.height(12.dp))
                if (onNextMonth != null && state != Tickets.State.NOT_YET && c.validTo != null) OutlinedButton(onClick = onNextMonth) { Text("Gleiches Ticket für den nächsten Monat") }
                if (canEdit) TextButton(onClick = onEdit) { Text("Bearbeiten") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TicketDialog(vm: Phase3ViewModel, members: List<MemberDto>, initial: CodeData?, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (CodeData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val people = members.filter { it.role != Role.DEVICE }
    var type by remember { mutableStateOf(initial?.ticketType ?: Tickets.TYPES.first()) }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var holder by remember { mutableStateOf(initial?.holderId ?: vm.myId) }
    var from by remember { mutableStateOf(initial?.validFrom.day()) }
    var to by remember { mutableStateOf(initial?.validTo.day()) }
    var code by remember { mutableStateOf(initial?.takeIf { it.value.isNotBlank() }?.let { TicketCode(it.value, it.format, it.binary) }) }
    var mediaId by remember { mutableStateOf(initial?.mediaId) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var remind by remember { mutableStateOf(initial?.remind ?: true) }
    // Standard: das Kind (Inhaber) und die anderen Eltern sehen es
    var shared by remember { mutableStateOf(initial?.sharedWith?.toSet() ?: people.filter { it.role == Role.PARENT && it.id != vm.myId }.map { it.id }.toSet()) }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    fun monthly() = type.startsWith("Deutschlandticket") || type == "Monatskarte" || type == "Schülerticket"
    if (initial == null && from == null && monthly()) { val (f, t) = Tickets.month(LocalDate.now()); from = LocalDate.parse(f); to = LocalDate.parse(t) }

    fun importUri(uri: Uri) {
        busy = true; info = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { runCatching { TicketDecoder.load(context, uri) }.getOrNull() }
            if (bmp == null) { info = "Datei konnte nicht gelesen werden."; busy = false; return@launch }
            val found = withContext(Dispatchers.Default) { TicketDecoder.decode(bmp) }
            if (found != null) code = found
            // Original als Bild speichern (Server verkleinert auf max. 2048 Pixel)
            val up = withContext(Dispatchers.IO) { vm.uploadJpeg(TicketDecoder.jpeg(bmp)) }
            up.onSuccess { mediaId = it }
            info = when {
                found != null && up.isSuccess -> "Code erkannt (${found.format.name.replace('_', '-')}) und Bild gespeichert ✓"
                found != null -> "Code erkannt ✓ – Bild konnte nicht hochgeladen werden."
                up.isSuccess -> "Kein Code gefunden – das Bild wird als Ticket gezeigt."
                else -> "Kein Code gefunden und Bild nicht hochgeladen."
            }
            busy = false
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::importUri) }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importUri) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val segs = (0 until 4).mapNotNull { r.originalIntent?.getByteArrayExtra("SCAN_RESULT_BYTE_SEGMENTS_$it") }
        TicketDecoder.toCode(r.contents, r.formatName, segs)?.let { code = it; info = "Code gescannt ✓" }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Ticket hinzufügen" else "Ticket bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Art", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Tickets.TYPES.forEach { t -> FilterChip(type == t, {
                        type = t
                        if (t.startsWith("Deutschlandticket") || t == "Monatskarte") { val (f, e) = Tickets.month(from ?: LocalDate.now()); from = LocalDate.parse(f); to = LocalDate.parse(e) }
                    }, label = { Text(t) }) }
                }
                OutlinedTextField(title, { title = it.take(80) }, label = { Text("Name (leer = ${type})") }, singleLine = true)
                Text("Für wen?", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    people.forEach { m -> FilterChip(holder == m.id, { holder = m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) }) }
                }
                Text("Ticket übernehmen", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = { pickImage.launch("image/*") }, label = { Text("🖼️ Screenshot / Foto") })
                    AssistChip(onClick = { pickPdf.launch(arrayOf("application/pdf")) }, label = { Text("📄 PDF") })
                    AssistChip(onClick = { scan.launch(ScanOptions().setPrompt("QR- oder Aztec-Code des Tickets scannen").setBeepEnabled(false).setOrientationLocked(false)) },
                        label = { Text("📷 Code scannen") })
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                info?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                code?.let { c ->
                    Box(Modifier.fillMaxWidth().background(Color.White).padding(8.dp), contentAlignment = Alignment.Center) {
                        BarcodeImage(c.value, c.format, Modifier.size(160.dp), binary = c.binary)
                    }
                    TextButton(onClick = { code = null }) { Text("Code entfernen") }
                }
                mediaId?.let { id ->
                    ServerImage(id, thumb = true, modifier = Modifier.fillMaxWidth().height(120.dp), contentScale = ContentScale.Fit)
                    TextButton(onClick = { mediaId = null }) { Text("Bild entfernen") }
                }
                Text("Gültig", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DateButton(from ?: LocalDate.now(), "ab") { from = it }
                    DateButton(to ?: (from ?: LocalDate.now()), "bis") { to = it }
                }
                if (from != null || to != null) TextButton(onClick = { from = null; to = null }) { Text("ohne Datum") }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Erinnern, bevor es abläuft", Modifier.weight(1f)); Switch(remind, { remind = it }) }
                OutlinedTextField(note, { note = it.take(300) }, label = { Text("Notiz (z. B. Abo-Nummer, Zone)") })
                Text("Wer darf es außerdem sehen?", style = MaterialTheme.typography.labelLarge)
                Text("Die Person, für die das Ticket ist, sieht es immer (mit dem Recht „Karten & Codes“ lesen).", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    people.filter { it.id != vm.myId && it.id != holder }.forEach { m ->
                        FilterChip(m.id in shared, { shared = if (m.id in shared) shared - m.id else shared + m.id }, label = { Text(m.name) })
                    }
                }
                onDelete?.let { TextButton(onClick = it) { Text("Ticket löschen", color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && holder != null && (code != null || mediaId != null), onClick = {
                val c = code
                onSave(CodeData(
                    kind = CodeKind.TICKET, title = title.trim().ifEmpty { type }, value = c?.value ?: "", format = c?.format ?: CodeFormat.TEXT,
                    note = note.trim().ifEmpty { null }, color = initial?.color, sharedWith = (shared - (holder ?: "")).toList(),
                    holderId = holder, ticketType = type, validFrom = from?.toString(), validTo = to?.toString(), mediaId = mediaId,
                    binary = c?.binary ?: false, remind = remind,
                ))
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
