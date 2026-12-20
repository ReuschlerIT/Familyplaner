package de.reuschlerit.familyplaner.ui.phase3

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

val chartColors = listOf(0xFF2E7D6B, 0xFFE07A5F, 0xFF3D5A80, 0xFFF2CC8F, 0xFF81B29A, 0xFF9C6644, 0xFF6D597A, 0xFFB56576, 0xFF457B9D, 0xFFA8DADC).map { Color(it) }

// ====================== Haushaltsbuch ======================

@Composable
fun HouseholdScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    SecureScreen()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(monthText)
    var editing by remember { mutableStateOf<Item<BookEntryData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(("﻿" + Household.csv(entries.map { e -> e.data })).toByteArray()) } }
        }
    }
    if (!vm.isParent) { SubScaffold("Haushaltsbuch", nav) { pad -> Box(Modifier.padding(pad)) { EmptyHint("Nur für Eltern.") } }; return }

    SubScaffold("Haushaltsbuch", nav, actions = {
        IconButton(onClick = { nav.navigate("scanner/receipt") }) { Icon(Icons.Default.DocumentScanner, "Kassenbon scannen") }
        IconButton(onClick = { export.launch("haushaltsbuch-${LocalDate.now()}.csv") }) { Icon(Icons.Default.FileDownload, "Als CSV exportieren") }
    }, fab = { if (tab == 0) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Buchung") } }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Monat") })
                Tab(tab == 1, { tab = 1 }, text = { Text("Daueraufträge") })
                Tab(tab == 2, { tab = 2 }, text = { Text("Budget") })
            }
            when (tab) {
                0 -> MonthTab(vm, month, { monthText = it.toString() }, entries, budgets) { editing = it }
                1 -> StandingTab(vm)
                else -> BudgetTab(vm, entries, budgets)
            }
        }
    }
    if (creating || editing != null) EntryDialog(vm, editing, onDismiss = { creating = false; editing = null }) { data ->
        vm.save(RecordTypes.BOOK_ENTRY, BookEntryData.serializer(), data, editing?.id); creating = false; editing = null
    }
}

@Composable
private fun MonthTab(vm: Phase3ViewModel, month: YearMonth, setMonth: (YearMonth) -> Unit, entries: List<Item<BookEntryData>>, budgets: List<Item<BudgetData>>, onEdit: (Item<BookEntryData>) -> Unit) {
    val summary = Household.summary(entries.map { it.data }, month.toString())
    val list = entries.filter { it.data.date.startsWith(month.toString()) }.sortedByDescending { it.data.date }
    val history = (5 downTo 0).map { month.minusMonths(it.toLong()) }.map { m -> m to Household.summary(entries.map { it.data }, m.toString()) }
    val total = budgets.firstOrNull { it.data.category == null }?.data?.monthlyCents
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { setMonth(month.minusMonths(1)) }) { Icon(Icons.Default.ChevronLeft, "Voriger Monat") }
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", DE)), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { setMonth(month.plusMonths(1)) }) { Icon(Icons.Default.ChevronRight, "Nächster Monat") }
            }
        }
        item {
            FpCard {
                Row {
                    Column(Modifier.weight(1f)) { Text("Einnahmen", style = MaterialTheme.typography.labelMedium); Text(Money.format(summary.incomeCents), color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) { Text("Ausgaben", style = MaterialTheme.typography.labelMedium); Text(Money.format(summary.expenseCents), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) { Text("Saldo", style = MaterialTheme.typography.labelMedium); Text(Money.format(summary.balanceCents), fontWeight = FontWeight.Bold) }
                }
                total?.takeIf { it > 0 }?.let { b ->
                    val p = (summary.expenseCents.toFloat() / b).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (p >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    Text("Budget: ${Money.format(summary.expenseCents)} von ${Money.format(b)}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (summary.byCategory.isNotEmpty()) item {
            FpCard {
                Text("Ausgaben nach Kategorie", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    PieChart(summary.byCategory.map { it.cents }, Modifier.size(130.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        summary.byCategory.take(8).forEachIndexed { i, c ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(chartColors[i % chartColors.size]))
                                Text(" ${Household.emojiFor(c.category)} ${c.category}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(Money.format(c.cents), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        item {
            FpCard {
                Text("Letzte 6 Monate", fontWeight = FontWeight.SemiBold)
                BarChart(history.map { it.second.incomeCents to it.second.expenseCents }, history.map { it.first.format(DateTimeFormatter.ofPattern("MMM", DE)) }, Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("■ Einnahmen", color = Color(0xFF81B29A), style = MaterialTheme.typography.labelSmall)
                    Text("■ Ausgaben", color = Color(0xFFE07A5F), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item { SectionTitle("Buchungen") }
        if (list.isEmpty()) item { EmptyHint("Keine Buchungen in diesem Monat.") }
        items(list, key = { it.id }) { e ->
            ListItem(
                modifier = Modifier.clickable { onEdit(e) },
                leadingContent = { Text(Household.emojiFor(e.data.category), fontSize = 24.sp) },
                headlineContent = { Text(e.data.text.ifBlank { e.data.category }) },
                supportingContent = {
                    Text(listOfNotNull(LocalDate.parse(e.data.date).format(DateTimeFormatter.ofPattern("d. MMM", DE)), e.data.category,
                        if (e.data.standingId != null) "Dauerauftrag" else null, if (e.data.receiptMediaId != null) "🧾" else null).joinToString(" · "))
                },
                trailingContent = {
                    Text((if (e.data.income) "+" else "−") + Money.format(e.data.amountCents), fontWeight = FontWeight.SemiBold,
                        color = if (e.data.income) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface)
                },
            )
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
fun PieChart(values: List<Long>, modifier: Modifier) {
    val total = values.sum().toFloat().coerceAtLeast(1f)
    Canvas(modifier) {
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = v / total * 360f
            drawArc(chartColors[i % chartColors.size], start, sweep, useCenter = false, style = Stroke(width = size.minDimension * 0.22f))
            start += sweep
        }
    }
}

@Composable
private fun BarChart(values: List<Pair<Long, Long>>, labels: List<String>, modifier: Modifier) {
    val max = values.maxOfOrNull { maxOf(it.first, it.second) }?.toFloat()?.coerceAtLeast(1f) ?: 1f
    Column(modifier) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val group = size.width / values.size
            val bar = group * 0.3f
            values.forEachIndexed { i, (inc, exp) ->
                val x = i * group + group * 0.15f
                val hi = inc / max * size.height; val he = exp / max * size.height
                drawRect(Color(0xFF81B29A), Offset(x, size.height - hi), Size(bar, hi))
                drawRect(Color(0xFFE07A5F), Offset(x + bar + 2f, size.height - he), Size(bar, he))
            }
        }
        Row { labels.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall) } }
    }
}

@Composable
private fun CategoryChips(income: Boolean, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (if (income) Household.INCOME_CATEGORIES else Household.EXPENSE_CATEGORIES).forEach { (c, e) ->
            FilterChip(selected = selected == c, onClick = { onSelect(c) }, label = { Text("$e $c") })
        }
    }
}

@Composable
private fun EntryDialog(vm: Phase3ViewModel, item: Item<BookEntryData>?, onDismiss: () -> Unit, onSave: (BookEntryData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = item?.data
    var income by remember { mutableStateOf(d?.income ?: false) }
    var amount by remember { mutableStateOf(d?.amountCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var category by remember { mutableStateOf(d?.category ?: "Lebensmittel") }
    var text by remember { mutableStateOf(d?.text ?: "") }
    var date by remember { mutableStateOf(d?.date?.let { LocalDate.parse(it) } ?: LocalDate.now()) }
    var receipt by remember { mutableStateOf(d?.receiptMediaId) }
    var busy by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) scope.launch { busy = true; vm.uploadJpeg(bmp.toJpeg(90)).onSuccess { receipt = it }; busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            withContext(Dispatchers.IO) { loadBitmap(context, uri, 2400)?.toJpeg(90) }?.let { vm.uploadJpeg(it).onSuccess { id -> receipt = id } }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Neue Buchung" else "Buchung bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !income, onClick = { income = false; category = "Lebensmittel" }, label = { Text("Ausgabe") })
                    FilterChip(selected = income, onClick = { income = true; category = "Gehalt" }, label = { Text("Einnahme") })
                }
                OutlinedTextField(amount, { amount = it.take(12) }, label = { Text("Betrag in €") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                CategoryChips(income, category) { category = it }
                OutlinedTextField(category, { category = it.take(40) }, label = { Text("Kategorie") }, singleLine = true)
                OutlinedTextField(text, { text = it.take(200) }, label = { Text("Text (optional)") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { date = date.minusDays(1) }) { Icon(Icons.Default.ChevronLeft, "Tag zurück") }
                    Text(date.format(DateTimeFormatter.ofPattern("EE, d. MMM yyyy", DE)), Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(onClick = { date = date.plusDays(1) }) { Icon(Icons.Default.ChevronRight, "Tag vor") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    receipt?.let { ServerImage(it, thumb = true, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))) }
                    TextButton(onClick = { camera.launch(null) }) { Text("🧾 Kassenbon fotografieren") }
                    IconButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Default.Image, "Bild wählen") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val cents = Money.parse(amount)?.let { Math.abs(it) }
            TextButton(enabled = cents != null && cents > 0 && category.isNotBlank() && !busy, onClick = {
                onSave(BookEntryData(cents!!, income, category.trim(), date.toString(), text.trim(), receipt, d?.standingId))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                if (item != null) TextButton(onClick = { vm.delete(item.id); onDismiss() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
private fun StandingTab(vm: Phase3ViewModel) {
    val orders by vm.standing.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Item<StandingOrderData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Werden am Fälligkeitstag automatisch gebucht.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { creating = true }) { Text("+ Dauerauftrag") }
            }
        }
        if (orders.isEmpty()) item { EmptyHint("Noch keine Daueraufträge (z. B. Miete, Strom, Kindergeld).") }
        items(orders.sortedBy { it.data.text.lowercase() }, key = { it.id }) { o ->
            ListItem(
                modifier = Modifier.clickable { editing = o },
                leadingContent = { Text(Household.emojiFor(o.data.category), fontSize = 24.sp) },
                headlineContent = { Text(o.data.text) },
                supportingContent = {
                    Text("${o.data.interval.label} ab ${LocalDate.parse(o.data.startDate).format(DateTimeFormatter.ofPattern("d.M.yyyy"))}" +
                        (if (!o.data.active) " · pausiert" else "") + (o.data.lastBookedOn?.let { " · zuletzt ${LocalDate.parse(it).format(DateTimeFormatter.ofPattern("d.M."))}" } ?: ""))
                },
                trailingContent = { Text((if (o.data.income) "+" else "−") + Money.format(o.data.amountCents), fontWeight = FontWeight.SemiBold) },
            )
        }
    }
    if (creating || editing != null) StandingDialog(editing, onDismiss = { creating = false; editing = null }, onDelete = editing?.let { e -> { vm.delete(e.id); editing = null } }) { data ->
        vm.save(RecordTypes.STANDING_ORDER, StandingOrderData.serializer(), data, editing?.id); creating = false; editing = null
    }
}

@Composable
private fun StandingDialog(item: Item<StandingOrderData>?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (StandingOrderData) -> Unit) {
    val d = item?.data
    var income by remember { mutableStateOf(d?.income ?: false) }
    var amount by remember { mutableStateOf(d?.amountCents?.let { Money.format(it).removeSuffix(" €") } ?: "") }
    var category by remember { mutableStateOf(d?.category ?: "Wohnen") }
    var text by remember { mutableStateOf(d?.text ?: "") }
    var interval by remember { mutableStateOf(d?.interval ?: StandingInterval.MONTHLY) }
    var start by remember { mutableStateOf(d?.startDate?.let { LocalDate.parse(it) } ?: LocalDate.now().plusDays(1)) }
    var active by remember { mutableStateOf(d?.active ?: true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Neuer Dauerauftrag" else "Dauerauftrag") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !income, onClick = { income = false }, label = { Text("Ausgabe") })
                    FilterChip(selected = income, onClick = { income = true; category = "Gehalt" }, label = { Text("Einnahme") })
                }
                OutlinedTextField(text, { text = it.take(100) }, label = { Text("Bezeichnung (z. B. Miete)") }, singleLine = true)
                OutlinedTextField(amount, { amount = it.take(12) }, label = { Text("Betrag in €") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                CategoryChips(income, category) { category = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StandingInterval.entries.forEach { i -> FilterChip(selected = interval == i, onClick = { interval = i }, label = { Text(i.label, fontSize = 12.sp) }) }
                }
                Text("Erster Termin", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { start = start.minusDays(1) }) { Icon(Icons.Default.ChevronLeft, "Tag zurück") }
                    Text(start.format(DateTimeFormatter.ofPattern("d. MMMM yyyy", DE)), Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(onClick = { start = start.plusDays(1) }) { Icon(Icons.Default.ChevronRight, "Tag vor") }
                }
                if (item != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("Aktiv", Modifier.weight(1f)); Switch(active, { active = it }) }
            }
        },
        confirmButton = {
            val cents = Money.parse(amount)?.let { Math.abs(it) }
            TextButton(enabled = cents != null && cents > 0 && text.isNotBlank(), onClick = {
                onSave((d ?: StandingOrderData(cents!!, income, category, text, startDate = start.toString())).copy(
                    amountCents = cents!!, income = income, category = category, text = text.trim(), interval = interval, startDate = start.toString(), active = active,
                ))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

@Composable
private fun BudgetTab(vm: Phase3ViewModel, entries: List<Item<BookEntryData>>, budgets: List<Item<BudgetData>>) {
    val month = YearMonth.now().toString()
    val summary = Household.summary(entries.map { it.data }, month)
    var editing by remember { mutableStateOf<BudgetData?>(null) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Monatsbudgets – bei 90 % gibt es einen Hinweis.", style = MaterialTheme.typography.bodySmall) }
        val rows: List<String?> = listOf<String?>(null) + Household.EXPENSE_CATEGORIES.map { it.first }
        items(rows, key = { it ?: "*" }) { cat ->
            val b = budgets.firstOrNull { it.data.category == cat }?.data
            val spent = if (cat == null) summary.expenseCents else summary.byCategory.firstOrNull { it.category == cat }?.cents ?: 0
            FpCard(onClick = { editing = b ?: BudgetData(cat, 0) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((cat?.let { Household.emojiFor(it) + " " + it } ?: "💰 Gesamt"), Modifier.weight(1f), fontWeight = if (cat == null) FontWeight.Bold else null)
                    Text(if (b != null && b.monthlyCents > 0) "${Money.format(spent)} / ${Money.format(b.monthlyCents)}" else Money.format(spent), style = MaterialTheme.typography.bodySmall)
                }
                if (b != null && b.monthlyCents > 0) {
                    val p = (spent.toFloat() / b.monthlyCents).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(top = 4.dp), color = if (p >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    editing?.let { b ->
        var text by remember(b) { mutableStateOf(if (b.monthlyCents > 0) Money.format(b.monthlyCents).removeSuffix(" €") else "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Budget: ${b.category ?: "Gesamt"}") },
            text = { OutlinedTextField(text, { text = it.take(10) }, label = { Text("Pro Monat in € (leer = kein Budget)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) },
            confirmButton = {
                TextButton(onClick = {
                    val cents = Money.parse(text)?.coerceAtLeast(0) ?: 0
                    if (cents > 0) vm.save(RecordTypes.BUDGET, BudgetData.serializer(), b.copy(monthlyCents = cents), BudgetData.idFor(b.category))
                    else vm.delete(BudgetData.idFor(b.category))
                    editing = null
                }) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Abbrechen") } },
        )
    }
}

// ====================== Karten & Codes ======================

/** Barcode als Bild (QR, EAN, Code 128 …). */
@Composable
fun BarcodeImage(content: String, format: CodeFormat, modifier: Modifier = Modifier, binary: Boolean = false) {
    val bmp = remember(content, format, binary) {
        runCatching {
            val f = BarcodeFormat.valueOf(format.name)
            val square = format in setOf(CodeFormat.QR_CODE, CodeFormat.AZTEC, CodeFormat.DATA_MATRIX)
            val w = if (square) 600 else 900
            val h = if (square) 600 else if (format == CodeFormat.PDF_417) 300 else 260
            // Binär-Inhalt (Tickets): Bytes 1:1 als ISO-8859-1-Zeichen kodieren
            val text = if (binary) String(android.util.Base64.decode(content, android.util.Base64.DEFAULT), Charsets.ISO_8859_1) else content
            val hints = buildMap<EncodeHintType, Any> {
                put(EncodeHintType.MARGIN, 2)
                if (binary) put(EncodeHintType.CHARACTER_SET, "ISO-8859-1")
            }
            val m = MultiFormatWriter().encode(text, f, w, h, hints)
            val out = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.RGB_565)
            for (x in 0 until m.width) for (y in 0 until m.height) out.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            out.asImageBitmap()
        }.getOrNull()
    }
    if (bmp != null) Image(bmp, "Barcode", modifier.background(Color.White).padding(8.dp), contentScale = ContentScale.Fit)
    else Text("Barcode kann nicht angezeigt werden – Nummer: $content", modifier)
}

private fun copySecret(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    // Android 13+: als vertraulich markieren (keine Vorschau)
    if (Build.VERSION.SDK_INT >= 24) clip.description.extras = PersistableBundle().apply { putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true) }
    cm.setPrimaryClip(clip)
}

@Composable
fun CodesScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    SecureScreen()
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(AppLock.unlocked) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (!unlocked) AppLock.unlock(context, "Karten & Codes öffnen") { ok, err -> unlocked = ok; error = err }
    }
    val codes by vm.codes.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Item<CodeData>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var showing by remember { mutableStateOf<Item<CodeData>?>(null) }
    var query by remember { mutableStateOf("") }

    SubScaffold("Karten & Codes", nav, fab = {
        if (unlocked && vm.canWrite(Module.CARDS)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neuer Eintrag") }
    }) { pad ->
        if (!unlocked) {
            Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Gesperrt", style = MaterialTheme.typography.headlineSmall)
                ErrorText(error)
                Button(onClick = { AppLock.unlock(context, "Karten & Codes öffnen") { ok, err -> unlocked = ok; error = err } }, Modifier.padding(top = 12.dp)) { Text("Entsperren") }
            }
            return@SubScaffold
        }
        // Tickets haben einen eigenen Bereich (0.12.0)
        val list = codes.filter { it.data.kind != CodeKind.TICKET && (query.isBlank() || it.data.title.contains(query, true)) }.sortedWith(compareBy({ it.data.kind.ordinal }, { it.data.title.lowercase() }))
        val tickets = codes.count { it.data.kind == CodeKind.TICKET }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { OutlinedTextField(query, { query = it }, placeholder = { Text("Suchen") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            item {
                FpCard(onClick = { nav.navigate("tickets") }) {
                    Text("🎫 Tickets & Fahrkarten", fontWeight = FontWeight.SemiBold)
                    Text(if (tickets == 0) "Deutschlandticket, Monatskarte, Bahnticket … mit QR-Code, auch für die Kinder" else "$tickets Ticket(s) – antippen",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (list.isEmpty()) item { EmptyHint("Noch nichts gespeichert. Kundenkarten, WLAN, Alarmanlage, Fahrradschloss … Verschlüsselt auf eurem Server.") }
            items(list, key = { it.id }) { c ->
                val color = c.data.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: MaterialTheme.colorScheme.secondaryContainer
                Surface(color = color, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().clickable { showing = c }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.data.kind.emoji, fontSize = 28.sp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(c.data.title, fontWeight = FontWeight.SemiBold, color = Color(0xFF263238))
                            Text(c.data.kind.label + when {
                                c.data.shareAll -> " · für alle"
                                c.data.sharedWith.isNotEmpty() -> " · mit " + c.data.sharedWith.mapNotNull { vm.member(it)?.name }.joinToString()
                                else -> " · nur für mich"
                            } + if (c.ownerId != vm.myId) " · von ${vm.member(c.ownerId)?.name ?: "?"}" else "", style = MaterialTheme.typography.bodySmall, color = Color(0xFF455A64))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
    showing?.let { c ->
        CodeView(c, canEdit = c.ownerId == vm.myId, onEdit = { showing = null; editing = c }, onDismiss = { showing = null })
    }
    if (creating || editing != null) CodeDialog(vm, editing?.data, onDismiss = { creating = false; editing = null }, onDelete = editing?.let { e -> { vm.delete(e.id); editing = null } }) { data ->
        vm.save(RecordTypes.CODE, CodeData.serializer(), data, editing?.id); creating = false; editing = null
    }
}

@Composable
private fun CodeView(item: Item<CodeData>, canEdit: Boolean, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val c = item.data
    val context = LocalContext.current
    var reveal by remember { mutableStateOf(false) }
    // Karte an der Kasse: Bildschirm hell
    val activity = context as? android.app.Activity
    DisposableEffect(Unit) {
        val old = activity?.window?.attributes?.screenBrightness
        if (c.kind == CodeKind.CARD || c.kind == CodeKind.WIFI) activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = 1f } }
        onDispose { activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = old ?: -1f } } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${c.kind.emoji} ${c.title}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when (c.kind) {
                    CodeKind.CARD -> {
                        if (c.format != CodeFormat.TEXT && c.value.isNotBlank()) BarcodeImage(c.value, c.format, Modifier.fillMaxWidth().heightIn(max = 260.dp))
                        Text(c.value, fontFamily = FontFamily.Monospace, fontSize = 18.sp)
                    }
                    CodeKind.WIFI -> {
                        BarcodeImage(Codes.wifiQr(c), CodeFormat.QR_CODE, Modifier.size(220.dp))
                        Text("Zum Verbinden mit der Handy-Kamera scannen", style = MaterialTheme.typography.labelSmall)
                        Text("Netz: ${c.ssid ?: ""}")
                        SecretRow("Passwort", c.value, reveal, { reveal = !reveal }) { copySecret(context, "WLAN", c.value) }
                    }
                    else -> {
                        c.username?.let { u -> Text("Benutzer: $u") }
                        SecretRow(if (c.kind == CodeKind.NOTE) "Inhalt" else "Code", c.value, reveal, { reveal = !reveal }) { copySecret(context, c.title, c.value) }
                    }
                }
                c.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
        dismissButton = { if (canEdit) TextButton(onClick = onEdit) { Text("Bearbeiten") } },
    )
}

@Composable
private fun SecretRow(label: String, value: String, reveal: Boolean, onToggle: () -> Unit, onCopy: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(if (reveal) value else "•".repeat(value.length.coerceIn(4, 12)), fontFamily = FontFamily.Monospace, fontSize = 20.sp)
        }
        IconButton(onClick = onToggle) { Icon(if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (reveal) "Verbergen" else "Anzeigen") }
        IconButton(onClick = onCopy) { Icon(Icons.Default.ContentCopy, "Kopieren") }
    }
}

private val cardColors = listOf(null, "#FFE0B2", "#C8E6C9", "#BBDEFB", "#F8BBD0", "#D1C4E9", "#FFF9C4", "#CFD8DC")

@Composable
private fun CodeDialog(vm: Phase3ViewModel, initial: CodeData?, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (CodeData) -> Unit) {
    val members by vm.members.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(initial?.kind ?: CodeKind.CARD) }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var value by remember { mutableStateOf(initial?.value ?: "") }
    var format by remember { mutableStateOf(initial?.format ?: CodeFormat.TEXT) }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var ssid by remember { mutableStateOf(initial?.ssid ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var color by remember { mutableStateOf(initial?.color) }
    var shareAll by remember { mutableStateOf(initial?.shareAll ?: false) }
    // Standard für neue Einträge: für die anderen Eltern freigeben
    var shared by remember { mutableStateOf(initial?.sharedWith?.toSet() ?: members.filter { it.role == Role.PARENT && it.id != vm.myId }.map { it.id }.toSet()) }
    var show by remember { mutableStateOf(false) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        if (r.contents != null) {
            value = r.contents
            format = runCatching { CodeFormat.valueOf(r.formatName ?: "") }.getOrDefault(CodeFormat.CODE_128)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Neuer Eintrag" else "Bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CodeKind.entries.filter { it != CodeKind.TICKET }.forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text("${k.emoji} ${k.label}") }) }
                }
                OutlinedTextField(title, { title = it.take(80) }, label = { Text(when (kind) { CodeKind.CARD -> "Name (z. B. dm Payback)"; CodeKind.WIFI -> "Name (z. B. WLAN Zuhause)"; else -> "Titel (z. B. Alarmanlage)" }) }, singleLine = true)
                when (kind) {
                    CodeKind.CARD -> {
                        OutlinedButton(onClick = {
                            scan.launch(ScanOptions().setPrompt("Barcode der Karte scannen").setBeepEnabled(false).setOrientationLocked(false))
                        }) { Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(6.dp)); Text("Karte scannen") }
                        OutlinedTextField(value, { value = it.take(500) }, label = { Text("Kartennummer") }, singleLine = true)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(CodeFormat.TEXT, CodeFormat.EAN_13, CodeFormat.CODE_128, CodeFormat.QR_CODE, CodeFormat.CODE_39, CodeFormat.EAN_8, CodeFormat.PDF_417).forEach { f ->
                                FilterChip(selected = format == f, onClick = { format = f }, label = { Text(if (f == CodeFormat.TEXT) "nur Nummer" else f.name.replace('_', '-'), fontSize = 11.sp) })
                            }
                        }
                        if (format != CodeFormat.TEXT && value.isNotBlank()) BarcodeImage(value, format, Modifier.fillMaxWidth().height(100.dp))
                    }
                    CodeKind.WIFI -> {
                        OutlinedTextField(ssid, { ssid = it.take(64) }, label = { Text("WLAN-Name (SSID)") }, singleLine = true)
                        OutlinedTextField(value, { value = it.take(64) }, label = { Text("Passwort") }, singleLine = true,
                            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Anzeigen") } })
                    }
                    else -> {
                        if (kind == CodeKind.LOGIN) OutlinedTextField(username, { username = it.take(100) }, label = { Text("Benutzername") }, singleLine = true)
                        OutlinedTextField(value, { value = it.take(2000) }, label = { Text(if (kind == CodeKind.NOTE) "Inhalt" else "Code / Passwort") },
                            singleLine = kind != CodeKind.NOTE, visualTransformation = if (show || kind == CodeKind.NOTE) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = { if (kind != CodeKind.NOTE) IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Anzeigen") } })
                    }
                }
                OutlinedTextField(note, { note = it.take(500) }, label = { Text("Notiz (optional)") })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cardColors.forEach { c ->
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(c?.let { Color(android.graphics.Color.parseColor(it)) } ?: MaterialTheme.colorScheme.secondaryContainer)
                            .clickable { color = c }, contentAlignment = Alignment.Center) { if (color == c) Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                    }
                }
                Text("Wer darf das sehen?", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Alle in der Familie (mit Recht)", Modifier.weight(1f)); Switch(shareAll, { shareAll = it }) }
                if (!shareAll) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    members.filter { it.id != vm.myId }.forEach { m ->
                        FilterChip(selected = m.id in shared, onClick = { shared = if (m.id in shared) shared - m.id else shared + m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && (kind != CodeKind.WIFI || ssid.isNotBlank()), onClick = {
                onSave(CodeData(kind, title.trim(), value, if (kind == CodeKind.CARD) format else CodeFormat.TEXT, username.trim().ifBlank { null },
                    ssid.trim().ifBlank { null }, "WPA", note.trim().ifBlank { null }, color, shareAll, if (shareAll) emptyList() else shared.toList()))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}
