package de.reuschlerit.familyplaner.guard

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.reuschlerit.familyplaner.MainActivity
import de.reuschlerit.familyplaner.shared.Guard
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.shared.Role
import de.reuschlerit.familyplaner.shared.WhereIs
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.home.FitText
import de.reuschlerit.familyplaner.ui.map.MapViewModel
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.theme.FamilyplanerTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Kinder-Startseite (0.14.7, ausgebaut in 0.14.8): ersetzt am Kindgerät den Hersteller-Launcher, wenn die Eltern sie einschalten.
 * - Uhrzeit, Datum und ein Inhalt nach Wahl des Kindes (gedrückt halten zum Wechseln).
 * - Nur freigegebene Apps, 4 nebeneinander, gleich groß; per Gedrückthalten verschiebbar.
 * - Favoritenleiste unten mit bis zu 5 Apps (hineinziehen), gleichmäßig verteilt.
 * - Notruf 112/110 und SOS-Knopf nach Einstellung der Eltern.
 * Reihenfolge, Favoriten und Inhalt merkt sich das Kindgerät selbst.
 */
@AndroidEntryPoint
class KidLauncherActivity : ComponentActivity() {

    private val modules: ModulesViewModel by viewModels()
    private val mapVm: MapViewModel by viewModels()
    private val familyVm: FamilyViewModel by viewModels()
    private var resumed by mutableStateOf(0L)

    private data class LaunchApp(val key: String, val label: String, val icon: Drawable?)

    /** Inhalt oben auf der Startseite, vom Kind gewählt. */
    private enum class Widget(val label: String) {
        STATUS("Bildschirmzeit"), WHERE("Wo ist …?"), MYSTATUS("Mein Status (Bin unterwegs, Bin da …)"), TASKS("Meine Aufgaben"),
        RIDES("Wer holt mich ab?"), MEAL("Heutiges Essen"), CALL("Anrufen"), MAP("Karte"), NONE("Nichts anzeigen"),
    }

    private val prefs by lazy { getSharedPreferences("kid_launcher", Context.MODE_PRIVATE) }
    private fun loadList(key: String) = prefs.getString(key, "")!!.split(',').filter { it.isNotBlank() }
    private fun saveList(key: String, list: List<String>) = prefs.edit().putString(key, list.joinToString(",")).apply()

    override fun onResume() { super.onResume(); resumed = System.currentTimeMillis() }

    // ---- Hintergrundbild (0.14.9): vom Kind gewählt, als Kopie im App-Speicher ----
    private val bgFile by lazy { java.io.File(filesDir, "launcher_bg.jpg") }
    private var background by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    private val pickImage = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runCatching {
            contentResolver.openInputStream(uri)?.use { input -> bgFile.outputStream().use { input.copyTo(it) } }
            loadBackground()
        }
    }

    private fun loadBackground() {
        background = if (!bgFile.exists()) null else runCatching {
            // Auf Bildschirmgröße verkleinern (spart Speicher)
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(bgFile.path, o)
            val target = resources.displayMetrics.heightPixels.coerceAtLeast(800)
            var sample = 1
            while (o.outHeight / (sample * 2) >= target) sample *= 2
            android.graphics.BitmapFactory.decodeFile(bgFile.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }.getOrNull()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Startseite: Zurück führt nirgendwohin
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() {} })
        loadBackground()
        setContent { FamilyplanerTheme { Launcher() } }
    }

    private fun open(intent: Intent?) { intent?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
    private fun openApp(route: String? = null) = open(
        Intent(this, MainActivity::class.java).apply { if (route != null) { action = Intent.ACTION_VIEW; data = Uri.parse("familyplaner://open/$route") } })

    private fun launch(key: String) = if (key == packageName) openApp() else open(packageManager.getLaunchIntentForPackage(key))

    @Composable
    private fun Launcher() {
        val rules by GuardEngine.rules.collectAsState()
        val tick by GuardEngine.tick.collectAsState()
        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(15_000) } }

        // Nur freigegebene Apps (bei jeder Regeländerung, Rückkehr und jede Minute neu); Familyplaner immer
        var apps by remember { mutableStateOf<Map<String, LaunchApp>>(emptyMap()) }
        LaunchedEffect(rules, tick, resumed, now.minute) {
            val own = LaunchApp(packageName, "Familyplaner", runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull())
            apps = (listOf(own) + GuardEngine.launchable()
                .filter { a -> rules == null || GuardEngine.decide(a.pkg).allowed }
                .map { a -> LaunchApp(a.pkg, a.label, runCatching { packageManager.getApplicationIcon(a.pkg) }.getOrNull()) })
                .associateBy { it.key }
        }

        // Reihenfolge und Favoriten (vom Kind)
        val order = remember { mutableStateListOf<String>().apply { addAll(loadList("order")) } }
        val dock = remember { mutableStateListOf<String>().apply { addAll(loadList("dock")) } }
        var widget by remember { mutableStateOf(runCatching { Widget.valueOf(prefs.getString("widget", "STATUS")!!) }.getOrDefault(Widget.STATUS)) }
        var chooseWidget by remember { mutableStateOf(false) }
        val hidden = remember { mutableStateListOf<String>().apply { addAll(loadList("hidden")) } }
        var appMenu by remember { mutableStateOf<String?>(null) }
        var customize by remember { mutableStateOf(false) }
        LaunchedEffect(apps) {
            // Neue Apps hinten anhängen (Familyplaner zuerst)
            val missing = apps.keys.sortedBy { if (it == packageName) "" else apps[it]?.label?.lowercase() }.filter { it !in order }
            if (missing.isNotEmpty()) { order.addAll(missing); saveList("order", order) }
        }
        val grid = order.filter { it in apps && it !in dock && it !in hidden }
        val dockShown = dock.filter { it in apps && it !in hidden }

        // ---- Verschieben per Gedrückthalten ----
        val gridBounds = remember { mutableMapOf<String, Rect>() }
        val dockBounds = remember { mutableMapOf<String, Rect>() }
        var dockArea by remember { mutableStateOf(Rect.Zero) }
        var rootPos by remember { mutableStateOf(Offset.Zero) }
        var tileSize by remember { mutableStateOf(IntSize.Zero) }
        var dragKey by remember { mutableStateOf<String?>(null) }
        var dragPos by remember { mutableStateOf(Offset.Zero) }
        var hint by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(hint) { if (hint != null) { delay(2500); hint = null } }

        var dragStart by remember { mutableStateOf(Offset.Zero) }
        val menuSlop = with(density) { 20.dp.toPx() }

        fun drop() {
            val k = dragKey ?: return
            val p = dragPos
            dragKey = null
            // Nur gedrückt gehalten, kaum bewegt: Menü (Ausblenden, Favoriten)
            if ((p - dragStart).getDistance() < menuSlop) { appMenu = k; return }
            if (dockArea.contains(p)) {
                // In die Favoritenleiste: Position nach waagerechter Lage
                val others = dockShown.filter { it != k }
                if (k !in dock && dockShown.size >= 5) { hint = "Unten passen höchstens 5 Apps."; return }
                val idx = others.count { o -> (dockBounds[o]?.center?.x ?: Float.MAX_VALUE) < p.x }
                dock.remove(k); dock.removeAll { it !in apps }
                dock.add(idx.coerceIn(0, dock.size), k)
            } else {
                // Ins Raster: an die Stelle der App unter dem Finger
                dock.remove(k)
                val target = gridBounds.entries.firstOrNull { (key, r) -> key != k && r.contains(p) }?.key
                val from = order.indexOf(k)
                if (target != null && from >= 0) { order.removeAt(from); order.add(order.indexOf(target).let { if (from <= it) it + 1 else it }.coerceIn(0, order.size), k) }
            }
            saveList("order", order); saveList("dock", dock)
        }

        fun Modifier.draggableTile(key: String, bounds: MutableMap<String, Rect>): Modifier {
            var dragged = false
            return this
                .onGloballyPositioned { c -> bounds[key] = c.boundsInRoot(); if (tileSize == IntSize.Zero) tileSize = c.size }
                .pointerInput(key) {
                    detectTapGestures(onPress = { dragged = false }, onTap = { if (!dragged) launch(key) })
                }
                .pointerInput(key) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { off -> dragged = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress); dragKey = key; dragPos = (bounds[key]?.topLeft ?: Offset.Zero) + off; dragStart = dragPos },
                        onDrag = { change, amount -> change.consume(); dragPos += amount },
                        onDragEnd = { drop() },
                        onDragCancel = { dragKey = null },
                    )
                }
        }

        val dev = remember(rules, tick, now) { GuardEngine.decide(null) }
        // 0.24.0: „Ausschalten nur mit PIN“ – Gerät fixieren, solange die Startseite vorn ist (gilt dann auch in allen Apps)
        LaunchedEffect(rules, tick, resumed) {
            // Wiederholen: direkt nach dem Einschalten lehnt Android das Fixieren kurz ab
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) { KeyLock.enterFrom(this@KidLauncherActivity); GuardEngine.recheckLock(); delay(2_000) }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF0F172A)))).onGloballyPositioned { rootPos = it.positionInRoot() }) {
            background?.let { bg ->
                Image(bg, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .30f)))   // Text bleibt lesbar
            }
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState(), enabled = dragKey == null).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Uhrzeit und Datum
                    Column(Modifier.fillMaxWidth().longPress { customize = true }.padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light)
                        Text(now.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)), color = Color.White.copy(alpha = .8f), fontSize = 16.sp)
                    }
                    // Sperre/Freigabe immer sichtbar, sonst der gewählte Inhalt
                    rules?.let { r ->
                        val until = Guard.unlockedUntil(r, System.currentTimeMillis())
                        val lockText = when {
                            until != null -> "🔓 Frei bis " + Instant.ofEpochMilli(until).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
                            !dev.allowed && dev.reason == Guard.Reason.BLOCKED_TIME -> "🌙 ${dev.window?.label ?: "Sperrzeit"} bis ${dev.window?.to}"
                            !dev.allowed -> "🔒 ${dev.reason.label}"
                            else -> null
                        }
                        lockText?.let { Card(it) }
                    }
                    Box(Modifier.longPress { chooseWidget = true }) {
                        WidgetContent(widget, rules?.let { r -> Guard.remaining(r, LocalDate.now(), GuardEngine.usedMinutes(r)) }) { chooseWidget = true }
                    }
                    // Apps: 4 nebeneinander, alle gleich groß, verschiebbar
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        grid.chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { k ->
                                    apps[k]?.let { a ->
                                        AppTile(a, Modifier.weight(1f).alpha(if (dragKey == k) .3f else 1f).draggableTile(k, gridBounds),
                                            highlight = dragKey != null && dragKey != k && gridBounds[k]?.contains(dragPos) == true)
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    Text("App gedrückt halten: ziehen zum Verschieben, loslassen für Ausblenden · Uhr gedrückt halten: Hintergrund", color = Color.White.copy(alpha = .5f), fontSize = 12.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    if (rules?.launcherSos == true) de.reuschlerit.familyplaner.ui.modules.SosPanel(modules, mapVm, Modifier.fillMaxWidth(), buttonSize = 110.dp, compact = true)
                    if (rules?.launcherEmergency != false) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("112" to "🚑 Notruf 112", "110" to "🚓 Polizei 110").forEach { (nr, text) ->
                            Button(onClick = { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$nr"))) }, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))) { Text(text, maxLines = 1, softWrap = false) }
                        }
                    }
                }
                // 0.24.0: Ausschalten und Lautstärke mit Eltern-PIN
                val nowMs = remember(rules, tick, now) { System.currentTimeMillis() }
                val keys = listOfNotNull(
                    (Guard.KEY_POWER to if (Guard.powerLocked(rules, nowMs)) "🔒 Ausschalten" else "🔓 Ausschalten").takeIf { rules?.enabled == true && rules?.powerPin == true },
                    (Guard.KEY_VOLUME to if (Guard.volumeLocked(rules, nowMs)) "🔒 Lautstärke" else "🔓 Lautstärke").takeIf { rules?.enabled == true && rules?.volumePin == true },
                )
                if (keys.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    keys.forEach { (k, text) -> TextButton(onClick = { KeyPinActivity.open(this@KidLauncherActivity, k) }) { Text(text, color = Color.White.copy(alpha = .75f), fontSize = 13.sp, maxLines = 1) } }
                }
                // Favoritenleiste: bis zu 5 Apps, gleichmäßig verteilt, Kacheln behalten ihre Größe
                val tileW = with(density) { tileSize.width.toDp() }.takeIf { it > 0.dp } ?: 76.dp
                Box(
                    Modifier.fillMaxWidth().background(Color.White.copy(alpha = if (dragKey != null && dockArea.contains(dragPos)) .22f else .10f))
                        .onGloballyPositioned { dockArea = it.boundsInRoot() }.padding(vertical = 10.dp).heightIn(min = 84.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (dockShown.isEmpty()) Text("Lieblings-Apps hierher ziehen (bis zu 5)", color = Color.White.copy(alpha = .6f), fontSize = 13.sp)
                    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        dockShown.forEach { k ->
                            apps[k]?.let { a -> AppTile(a, Modifier.width(tileW).alpha(if (dragKey == k) .3f else 1f).draggableTile(k, dockBounds)) }
                        }
                    }
                }
            }
            // Gezogene Kachel folgt dem Finger
            dragKey?.let { k ->
                apps[k]?.let { a ->
                    val w = with(density) { tileSize.width.toDp() }
                    AppTile(a, Modifier.zIndex(10f).offset {
                        IntOffset((dragPos.x - rootPos.x - tileSize.width / 2f).roundToInt(), (dragPos.y - rootPos.y - tileSize.height / 2f).roundToInt())
                    }.width(w), lifted = true)
                }
            }
            hint?.let { Surface(Modifier.align(Alignment.TopCenter).padding(top = 48.dp), shape = MaterialTheme.shapes.large, color = Color(0xFFFFF3CD)) {
                Text(it, color = Color.Black, modifier = Modifier.padding(12.dp)) } }
        }

        appMenu?.let { k ->
            val a = apps[k]
            AlertDialog(
                onDismissRequest = { appMenu = null },
                title = { Text(a?.label ?: "App") },
                text = {
                    Column {
                        TextButton(onClick = {
                            if (k in dock) dock.remove(k) else if (dockShown.size < 5) dock.add(k) else hint = "Unten passen höchstens 5 Apps."
                            saveList("dock", dock); appMenu = null
                        }) { Text(if (k in dock) "⬆ Aus der Leiste unten nehmen" else "⬇ In die Leiste unten legen") }
                        if (k != packageName) TextButton(onClick = {
                            hidden.add(k); dock.remove(k); saveList("hidden", hidden); saveList("dock", dock); appMenu = null
                            hint = "„${a?.label}“ ausgeblendet – wieder einblenden: Uhr gedrückt halten."
                        }) { Text("🙈 Von der Startseite ausblenden") }
                    }
                },
                confirmButton = { TextButton(onClick = { appMenu = null }) { Text("Abbrechen") } },
            )
        }

        if (customize) AlertDialog(
            onDismissRequest = { customize = false },
            title = { Text("Startseite anpassen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(onClick = {
                        customize = false
                        pickImage.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("🖼 Hintergrundbild wählen") }
                    if (background != null) TextButton(onClick = { bgFile.delete(); loadBackground(); customize = false }) { Text("Standard-Hintergrund") }
                    TextButton(onClick = { customize = false; chooseWidget = true }) { Text("Inhalt unter der Uhr ändern") }
                    if (hidden.isNotEmpty()) {
                        Text("Ausgeblendete Apps (antippen zum Einblenden)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                        hidden.toList().forEach { k ->
                            TextButton(onClick = { hidden.remove(k); saveList("hidden", hidden) }) {
                                Text("👁 " + (apps[k]?.label ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(k, 0)).toString() }.getOrDefault(k)))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { customize = false }) { Text("Fertig") } },
        )

        if (chooseWidget) AlertDialog(
            onDismissRequest = { chooseWidget = false },
            title = { Text("Was soll oben stehen?") },
            text = {
                Column {
                    Widget.entries.forEach { w ->
                        Row(Modifier.fillMaxWidth().clickable { widget = w; prefs.edit().putString("widget", w.name).apply(); chooseWidget = false },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(widget == w, { widget = w; prefs.edit().putString("widget", w.name).apply(); chooseWidget = false })
                            Text(w.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooseWidget = false }) { Text("Fertig") } },
        )
    }

    /** Gedrückthalten erkennen – auch über antippbaren Inhalten (Erkennung vor den Kindelementen). */
    private fun Modifier.longPress(onLong: () -> Unit): Modifier = pointerInput(Unit) {
        val timeout = viewConfiguration.longPressTimeoutMillis
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val fired = withTimeoutOrNull(timeout) {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                    if (!c.pressed || (c.position - down.position).getDistance() > slop) return@withTimeoutOrNull false
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            if (fired == null) {
                onLong()
                // Rest der Geste schlucken, damit kein Antippen ausgelöst wird
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    e.changes.forEach { it.consume() }
                    if (e.changes.none { it.pressed }) break
                }
            }
        }
    }

    @Composable
    private fun Card(text: String) = Surface(shape = MaterialTheme.shapes.large, color = Color.White.copy(alpha = .12f), modifier = Modifier.fillMaxWidth()) {
        Text(text, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }

    /** Vom Kind gewählter Inhalt; Antippen öffnet die passende Stelle im Familyplaner, Gedrückthalten wechselt den Inhalt. */
    @Composable
    private fun WidgetContent(w: Widget, remaining: Int?, onChoose: () -> Unit) {
        val me by modules.me.collectAsStateWithLifecycle()
        val myId = me?.member?.id
        @Composable
        fun Panel(onClick: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = Surface(
            shape = MaterialTheme.shapes.large, color = Color.White.copy(alpha = .12f),
            modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        ) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content) }
        @Composable
        fun Light(onClick: (() -> Unit)?, content: @Composable () -> Unit) = Surface(
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        ) { Box(Modifier.padding(12.dp)) { content() } }

        when (w) {
            Widget.NONE -> Text("Gedrückt halten, um hier etwas anzuzeigen", color = Color.White.copy(alpha = .4f), fontSize = 12.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable(onClick = onChoose).padding(8.dp))
            Widget.STATUS -> Card(remaining?.let { "⏳ Noch ${Guard.minutesText(it)} Bildschirmzeit heute" } ?: "✅ Heute ohne Zeitlimit")
            Widget.TASKS -> {
                val tasks by modules.tasks.collectAsStateWithLifecycle()
                val open = tasks.filter { it.data.doneAt == null && (it.data.assigneeId == null || it.data.assigneeId == myId) }.take(4)
                Panel({ openApp() }) {
                    Text("Meine Aufgaben", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                    if (open.isEmpty()) Text("Alles erledigt 🎉", color = Color.White)
                    open.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, null, tint = Color.White.copy(alpha = .6f), modifier = Modifier.size(18.dp))
                            Text(t.data.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
            Widget.WHERE -> {
                val members by modules.members.collectAsStateWithLifecycle()
                val statuses by modules.statuses.collectAsStateWithLifecycle()
                var locations by remember { mutableStateOf<List<de.reuschlerit.familyplaner.shared.MemberLocation>>(emptyList()) }
                LaunchedEffect(Unit) { if (modules.canSee(Module.MAP)) while (true) { locations = modules.latestLocations(); delay(60_000) } }
                Panel({ openApp("map") }) {
                    Text("Wo ist …?", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                    members.filter { it.role == Role.PARENT }.forEach { p ->
                        val st = WhereIs.effective(p.id, statuses.map { it.data }, locations)
                        val loc = locations.firstOrNull { it.memberId == p.id }
                        Text("${p.name} " + when { st != null -> "${st.text} ${st.emoji}"; loc == null -> "– weiß ich gerade nicht"; else -> "ist unterwegs" },
                            color = Color.White, fontSize = 16.sp)
                    }
                }
            }
            Widget.MYSTATUS -> {
                val members by modules.members.collectAsStateWithLifecycle()
                Light(null) { de.reuschlerit.familyplaner.ui.automation.QuickStatusRow(familyVm, members, me?.member, modules) }
            }
            Widget.RIDES -> Light({ openApp() }) { de.reuschlerit.familyplaner.ui.modules.RidesTileContent(modules) }
            Widget.MEAL -> Light({ openApp("meals") }) { de.reuschlerit.familyplaner.ui.modules.MealsTileContent(modules) }
            Widget.CALL -> Panel({ openApp("calls") }) { Text("📞 Mama oder Papa anrufen", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
            Widget.MAP -> Panel({ openApp("map") }) { Text("🗺️ Karte öffnen", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    @Composable
    private fun AppTile(a: LaunchApp, modifier: Modifier, highlight: Boolean = false, lifted: Boolean = false) {
        Surface(
            modifier = modifier, shape = MaterialTheme.shapes.large,
            color = Color.White.copy(alpha = if (lifted) .30f else .10f),
            border = BorderStroke(if (highlight) 2.dp else 1.dp, Color.White.copy(alpha = if (highlight) .9f else .15f)),
            shadowElevation = if (lifted) 8.dp else 0.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val bmp = remember(a.key) { runCatching { a.icon?.toBitmap(128, 128)?.asImageBitmap() }.getOrNull() }
                if (bmp != null) Image(bmp, a.label, Modifier.size(44.dp))
                else Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(Color.Gray))
                FitText(a.label, MaterialTheme.typography.labelMedium.copy(color = Color.White), Modifier.padding(top = 6.dp))
            }
        }
    }
}
