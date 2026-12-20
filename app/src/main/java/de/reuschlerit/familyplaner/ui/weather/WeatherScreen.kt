package de.reuschlerit.familyplaner.ui.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.screens.SubScaffold
import de.reuschlerit.familyplaner.ui.infoscreen.worldX
import de.reuschlerit.familyplaner.ui.infoscreen.worldY
import de.reuschlerit.familyplaner.ui.modules.ModulesViewModel
import de.reuschlerit.familyplaner.ui.screens.weatherEmoji
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val DE = Locale.GERMANY
private val hourFmt = DateTimeFormatter.ofPattern("HH:mm", DE)
private fun Long.zoned() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())

/** Wetter-Symbol, nachts mit Mond statt Sonne. */
private fun icon(code: Int, isDay: Boolean) = if (!isDay && code in 0..1) "🌙" else if (!isDay && code == 2) "☁️" else weatherEmoji(code)

/** Wetter-Seite: aktuelles Wetter, 48 Stunden, 16 Tage, Regenradar, Luftqualität, Pollen, Wind, Luftdruck, Sonne und Mond. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherScreen(nav: NavHostController, vm: ModulesViewModel = hiltViewModel()) {
    val places by vm.weatherPlaces.collectAsStateWithLifecycle()
    var placeId by rememberSaveable { mutableStateOf<String?>(null) }
    val place = places.firstOrNull { it.id == placeId }?.data
    var data by remember { mutableStateOf<WeatherDetails?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(placeId, reload) {
        error = null
        runCatching { vm.api.weatherDetails(place?.lat, place?.lon, place?.name) }
            .onSuccess { data = it }.onFailure { error = it.message }
    }

    SubScaffold("Wetter", nav, actions = { TextButton(onClick = { nav.navigate("weather-places") }) { Text("Orte") } }) { pad ->
        val w = data
        val night = w?.isDay == false
        val bg = skyBrush(w?.code ?: 0, !night)
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().background(bg),
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(placeId == null, { placeId = null; data = null }, label = { Text("🏠 Zuhause") })
                    places.forEach { p -> FilterChip(placeId == p.id, { placeId = p.id; data = null }, label = { Text("📍 " + p.data.name) }) }
                }
            }
            if (w == null) item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    if (error != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "", color = Color.White, textAlign = TextAlign.Center)
                        TextButton(onClick = { reload++ }) { Text("Erneut versuchen", color = Color.White) }
                    } else CircularProgressIndicator(color = Color.White)
                }
            } else {
                item { Hero(w) }
                item { HourlyCard(w) }
                item { TomorrowCard(w) }
                item { DaysCard(w) }
                item { RadarCard(w, vm) }
                if (w.airQuality != null || w.pollen.isNotEmpty()) item { AirCard(w) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        UvTile(w, Modifier.weight(1f)); HumidityTile(w, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        WindTile(w, Modifier.weight(1f)); DewTile(w, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PressureTile(w, Modifier.weight(1f)); VisibilityTile(w, Modifier.weight(1f))
                    }
                }
                item { SunCard(w) }
                item { MoonCard() }
                item {
                    Text(
                        "Daten: Open-Meteo (über euren Server) · Radar: RainViewer · Stand " + w.fetchedAt.zoned().format(hourFmt),
                        fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(4.dp),
                    )
                }
            }
        }
    }
}

private fun skyBrush(code: Int, day: Boolean): Brush = when {
    !day -> Brush.verticalGradient(listOf(Color(0xFF0B1630), Color(0xFF1B2F6B), Color(0xFF0E1C3F)))
    code in 51..99 -> Brush.verticalGradient(listOf(Color(0xFF41566E), Color(0xFF5F7790), Color(0xFF3B4C61)))
    code >= 3 -> Brush.verticalGradient(listOf(Color(0xFF5E7FA3), Color(0xFF86A2C0), Color(0xFF55708F)))
    else -> Brush.verticalGradient(listOf(Color(0xFF2E7BD6), Color(0xFF63A6EC), Color(0xFF2B6CC0)))
}

@Composable
private fun Panel(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.22f), contentColor = Color.White) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            title?.let { Text(it, fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f)) }
            content()
        }
    }
}

@Composable
private fun Hero(w: WeatherDetails) {
    val today = w.days.firstOrNull { it.date == LocalDate.now().toString() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
        Text(w.placeName, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("%.0f°".format(w.temp), fontSize = 96.sp, fontWeight = FontWeight.Light, color = Color.White)
            Text(icon(w.code, w.isDay), fontSize = 64.sp, modifier = Modifier.padding(start = 12.dp))
        }
        Text(w.description, fontSize = 26.sp, color = Color.White)
        today?.let { Text("↑ %.0f° / ↓ %.0f°".format(it.maxTemp, it.minTemp), fontSize = 18.sp, color = Color.White) }
        w.feelsLike?.let { Text("Gefühlt wie %.0f°".format(it), fontSize = 18.sp, color = Color.White) }
        if (w.tip.isNotBlank()) Text(w.tip, fontSize = 15.sp, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun HourlyCard(w: WeatherDetails) {
    if (w.hours.isEmpty()) return
    Panel(title = "Nächste 48 Stunden") {
        val colW = 58.dp
        val temps = w.hours.map { it.temp }
        val lo = temps.min(); val hi = temps.max(); val span = (hi - lo).coerceAtLeast(1.0)
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                Row {
                    w.hours.forEachIndexed { i, h ->
                        Column(Modifier.width(colW), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (i == 0) "Jetzt" else h.at.zoned().format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 13.sp)
                            Text(icon(h.code, h.isDay), fontSize = 24.sp)
                            Text("☂ ${h.rainProbability} %", fontSize = 11.sp, color = if (h.rainProbability >= 50) Color(0xFF9FD3FF) else Color.White.copy(alpha = 0.75f))
                        }
                    }
                }
                // Temperaturverlauf als Kurve mit Werten
                Box(Modifier.width(colW * w.hours.size).height(70.dp)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cw = size.width / w.hours.size
                        // Punkt: unten 6 dp Rand, oben 22 dp Platz für die Zahl
                        fun y(t: Double) = (size.height - 6.dp.toPx()) - ((t - lo) / span).toFloat() * (size.height - 28.dp.toPx())
                        val path = Path()
                        w.hours.forEachIndexed { i, h ->
                            val x = cw * i + cw / 2
                            if (i == 0) path.moveTo(x, y(h.temp)) else {
                                val px = cw * (i - 1) + cw / 2
                                val py = y(w.hours[i - 1].temp)
                                path.cubicTo((px + x) / 2, py, (px + x) / 2, y(h.temp), x, y(h.temp))
                            }
                        }
                        drawPath(path, Color.White.copy(alpha = 0.8f), style = Stroke(width = 3f))
                        w.hours.forEachIndexed { i, h -> drawCircle(Color.White, 5f, Offset(cw * i + cw / 2, y(h.temp))) }
                    }
                    Row {
                        w.hours.forEach { h ->
                            val frac = ((h.temp - lo) / span).toFloat()
                            Box(Modifier.width(colW).fillMaxHeight()) {
                                // Zahl über dem Punkt (Punkt bei 64 dp − 42 dp · Anteil)
                                Text("%.0f°".format(h.temp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.align(Alignment.TopCenter).offset(y = (42 * (1 - frac)).dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TomorrowCard(w: WeatherDetails) {
    val todayIdx = w.days.indexOfFirst { it.date == LocalDate.now().toString() }
    val today = w.days.getOrNull(todayIdx) ?: return
    val tomorrow = w.days.getOrNull(todayIdx + 1) ?: return
    val diff = tomorrow.maxTemp - today.maxTemp
    val text = when {
        diff <= -4 -> "Morgen deutlich kühler als heute"
        diff <= -1.5 -> "Morgen etwas kühler als heute"
        diff >= 4 -> "Morgen deutlich wärmer als heute"
        diff >= 1.5 -> "Morgen etwas wärmer als heute"
        else -> "Morgen ähnlich warm wie heute"
    }
    Panel(title = "🌡 Morgen") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text + if (tomorrow.rainProbability >= 50) ", Regen wahrscheinlich" else "", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("%.0f° %s".format(tomorrow.maxTemp, if (diff <= -1.5) "↓" else if (diff >= 1.5) "↑" else ""), fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DaysCard(w: WeatherDetails) {
    var all by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val lo = w.days.minOfOrNull { it.minTemp } ?: 0.0
    val hi = w.days.maxOfOrNull { it.maxTemp } ?: 1.0
    Panel(title = "Vorhersage") {
        (if (all) w.days else w.days.take(8)).forEach { d ->
            val date = runCatching { LocalDate.parse(d.date) }.getOrNull() ?: return@forEach
            val past = date.isBefore(today)
            val label = when (date) {
                today.minusDays(1) -> "Gestern"; today -> "Heute"; today.plusDays(1) -> "Morgen"
                else -> date.format(DateTimeFormatter.ofPattern("EE d.M.", DE))
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val alpha = if (past) 0.6f else 1f
                Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = alpha), modifier = Modifier.width(92.dp))
                Text(if (d.rainProbability > 0) "☂ ${d.rainProbability} %" else "", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.width(56.dp))
                Text(weatherEmoji(d.code), fontSize = 22.sp, modifier = Modifier.width(36.dp))
                Text("%.0f°".format(d.minTemp), fontSize = 15.sp, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.width(34.dp), textAlign = TextAlign.End)
                // Temperaturbereich als Balken
                Canvas(Modifier.weight(1f).height(8.dp).padding(horizontal = 8.dp)) {
                    val span = (hi - lo).coerceAtLeast(1.0)
                    drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f))
                    val a = ((d.minTemp - lo) / span).toFloat() * size.width
                    val b = ((d.maxTemp - lo) / span).toFloat() * size.width
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Color(0xFF7CC7FF), Color(0xFFFFD36B), Color(0xFFFF8A50)), startX = 0f, endX = size.width),
                        topLeft = Offset(a, 0f), size = Size((b - a).coerceAtLeast(6f), size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f),
                    )
                }
                Text("%.0f°".format(d.maxTemp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(34.dp))
            }
        }
        if (w.days.size > 8) TextButton(onClick = { all = !all }, modifier = Modifier.align(Alignment.End)) {
            Text(if (all) "Weniger" else "${w.days.size - 1}-Tage-Vorhersage ›", color = Color.White)
        }
    }
}

// ---------------------------------------------------------------- Regenradar

private data class RadarFrame(val time: Long, val url: String)

/** Radarbilder der letzten 2 Stunden und Kurzfrist-Vorhersage von RainViewer (lädt das Handy direkt). */
private suspend fun loadRadarFrames(): List<RadarFrame> = withContext(Dispatchers.IO) {
    runCatching {
        val conn = java.net.URL("https://api.rainviewer.com/public/weather-maps.json").openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 8000; conn.readTimeout = 8000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val root = FamilyJson.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val host = (root["host"] as kotlinx.serialization.json.JsonPrimitive).content
        val radar = root["radar"] as kotlinx.serialization.json.JsonObject
        listOf("past", "nowcast").flatMap { k ->
            (radar[k] as? kotlinx.serialization.json.JsonArray).orEmpty().map { f ->
                val o = f as kotlinx.serialization.json.JsonObject
                RadarFrame(
                    (o["time"] as kotlinx.serialization.json.JsonPrimitive).content.toLong() * 1000,
                    host + (o["path"] as kotlinx.serialization.json.JsonPrimitive).content + "/256/{z}/{x}/{y}/2/1_1.png",
                )
            }
        }
    }.getOrDefault(emptyList())
}

@Composable
private fun RadarCard(w: WeatherDetails, vm: ModulesViewModel) {
    var frames by remember { mutableStateOf<List<RadarFrame>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var zoom by remember { mutableIntStateOf(7) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { frames = loadRadarFrames(); index = frames.indexOfLast { it.time <= System.currentTimeMillis() }.coerceAtLeast(0); loaded = true }
    LaunchedEffect(playing, frames.size) {
        while (playing && frames.isNotEmpty()) { delay(700); index = (index + 1) % frames.size }
    }
    val cfg by produceState<MapConfig?>(null) { value = runCatching { vm.api.mapConfig() }.getOrNull() }
    val street = (cfg?.streetTiles ?: de.reuschlerit.familyplaner.ui.infoscreen.DEFAULT_STREET_TILES) to
        (cfg?.streetAttribution ?: de.reuschlerit.familyplaner.ui.infoscreen.DEFAULT_STREET_ATTRIBUTION)
    Panel(title = "🌧 Regenradar") {
        Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(16.dp))) {
            RasterMap(w.lat, w.lon, zoom, listOfNotNull(street.first to 1f, frames.getOrNull(index)?.url?.let { it to 0.75f }))
            // Eigener Ort
            Box(Modifier.align(Alignment.Center).size(14.dp).clip(CircleShape).background(Color(0xFFE53935)))
            Text(street.second, fontSize = 8.sp, color = Color.Black,
                modifier = Modifier.align(Alignment.TopStart).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 3.dp))
            Column(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                SmallFloatingActionButton(onClick = { zoom = (zoom + 1).coerceAtMost(7) }) { Icon(Icons.Default.Add, "Näher") }
                SmallFloatingActionButton(onClick = { zoom = (zoom - 1).coerceAtLeast(4) }) { Icon(Icons.Default.Remove, "Weiter weg") }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(enabled = frames.isNotEmpty(), onClick = { playing = !playing }) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Anhalten" else "Abspielen", tint = Color.White)
                }
                val f = frames.getOrNull(index)
                Text(
                    when {
                        !loaded -> "Lade Radar …"
                        f == null -> "Radar gerade nicht verfügbar"
                        f.time > System.currentTimeMillis() -> "Vorhersage " + f.time.zoned().format(hourFmt)
                        else -> f.time.zoned().format(hourFmt)
                    },
                    color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        if (frames.size > 1) Slider(index.toFloat(), { index = it.roundToInt(); playing = false }, valueRange = 0f..(frames.size - 1).toFloat(), steps = (frames.size - 2).coerceAtLeast(0))
    }
}

/** Kachelkarte ohne OpenGL: Schichten aus Kartenbildern (Grundkarte, Radar) um einen Mittelpunkt. */
@Composable
private fun RasterMap(lat: Double, lon: Double, z: Int, layers: List<Pair<String, Float>>) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFDDE3EA)).clipToBounds()) {
        val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
        val left = worldX(lon, z) - w / 2; val top = worldY(lat, z) - h / 2
        val n = 1 shl z
        val tileDp = with(density) { 256f.toDp() }
        layers.forEach { (template, alpha) ->
            for (tx in floor(left / 256).toInt()..floor((left + w) / 256).toInt()) {
                for (ty in floor(top / 256).toInt()..floor((top + h) / 256).toInt()) {
                    if (ty !in 0 until n) continue
                    val wx = ((tx % n) + n) % n
                    AsyncImage(
                        model = template.replace("{z}", "$z").replace("{x}", "$wx").replace("{y}", "$ty"),
                        contentDescription = null, contentScale = ContentScale.FillBounds, alpha = alpha,
                        modifier = Modifier.offset { IntOffset((tx * 256 - left).roundToInt(), (ty * 256 - top).roundToInt()) }.requiredSize(tileDp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Luft & Pollen

private fun aqiLabel(v: Int) = when {
    v <= 20 -> "Gut" to Color(0xFF50F0E6); v <= 40 -> "Mittel" to Color(0xFF50CCAA); v <= 60 -> "Mäßig" to Color(0xFFF0E641)
    v <= 80 -> "Schlecht" to Color(0xFFFF5050); v <= 100 -> "Sehr schlecht" to Color(0xFF960032); else -> "Extrem schlecht" to Color(0xFF7D2181)
}

private val POLLEN_NAMES = mapOf("alder" to "Erle", "birch" to "Birke", "grass" to "Gräser", "mugwort" to "Beifuß", "ragweed" to "Ambrosia", "olive" to "Olive")

private fun pollenLevel(key: String, v: Double): String {
    val (low, mid) = when (key) { "alder", "birch" -> 10.0 to 100.0; "grass" -> 5.0 to 30.0; else -> 5.0 to 15.0 }
    return when { v < 1 -> "Keine"; v <= low -> "Gering"; v <= mid -> "Mittel"; else -> "Hoch" }
}

@Composable
private fun AirCard(w: WeatherDetails) {
    Panel(title = "Luftqualität und Pollen") {
        w.airQuality?.let { aqi ->
            val (label, color) = aqiLabel(aqi)
            Text("$label ($aqi)", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f))
                drawRoundRect(color, size = Size(size.width * (aqi / 120f).coerceIn(0.03f, 1f), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f))
            }
            val pm = listOfNotNull(w.pm25?.let { "Feinstaub PM2,5: %.0f µg/m³".format(it) }, w.pm10?.let { "PM10: %.0f µg/m³".format(it) })
            if (pm.isNotEmpty()) Text(pm.joinToString(" · "), fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
        }
        if (w.pollen.isNotEmpty()) {
            Text("Pollenflug", fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("birch", "alder", "grass", "mugwort", "ragweed").filter { it in w.pollen }.forEach { k ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🌿", fontSize = 26.sp)
                        Text(pollenLevel(k, w.pollen[k] ?: 0.0), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(POLLEN_NAMES[k] ?: k, fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Kacheln

@Composable
private fun Tile(title: String, text: String, modifier: Modifier, big: String? = null, graphic: (@Composable () -> Unit)? = null) {
    Panel(modifier.height(210.dp), title = title) {
        Text(text, fontSize = 15.sp)
        Spacer(Modifier.weight(1f))
        graphic?.invoke()
        big?.let { Text(it, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun UvTile(w: WeatherDetails, modifier: Modifier) {
    val uv = w.uvIndex ?: w.days.firstOrNull { it.date == LocalDate.now().toString() }?.uvMax ?: 0.0
    val label = when { uv < 3 -> "Niedrig"; uv < 6 -> "Mäßig"; uv < 8 -> "Hoch"; uv < 11 -> "Sehr hoch"; else -> "Extrem" }
    Tile("☀ UV-Index", if (uv < 3) "Kein Sonnenschutz nötig" else "Sonnenschutz empfohlen", modifier, big = label) {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF7BC043), Color(0xFFF7D038), Color(0xFFF58A1F), Color(0xFFE53935), Color(0xFF8E44AD))),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f))
            drawCircle(Color.White, size.height, Offset(size.width * (uv / 11.0).toFloat().coerceIn(0f, 1f), size.height / 2))
        }
    }
}

@Composable
private fun HumidityTile(w: WeatherDetails, modifier: Modifier) {
    val h = w.humidity ?: return Box(modifier)
    Tile("💧 Feuchtigkeit", when { h < 30 -> "Sehr trockene Luft"; h < 60 -> "Angenehm"; h < 80 -> "Feucht"; else -> "Sehr feucht" }, modifier, big = "$h %") {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            drawRoundRect(Color.White.copy(alpha = 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f))
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFCDF3FF), Color(0xFF5CC8F5))), size = Size(size.width * h / 100f, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f))
        }
    }
}

private fun compass(deg: Int): String = listOf("N", "NNO", "NO", "ONO", "O", "OSO", "SO", "SSO", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")[((deg % 360 + 360) % 360 * 16 / 360.0).roundToInt() % 16]

@Composable
private fun WindTile(w: WeatherDetails, modifier: Modifier) {
    val speed = w.windSpeed ?: return Box(modifier)
    val dir = w.windDirection ?: 0
    val text = when { speed < 6 -> "Windstill"; speed < 20 -> "Leichte Brise"; speed < 39 -> "Mäßiger Wind"; speed < 62 -> "Starker Wind"; else -> "Sturm" }
    Panel(modifier.height(210.dp), title = "🌬 Wind") {
        Text(text + (w.windGust?.takeIf { it >= speed + 10 }?.let { ", Böen %.0f km/h".format(it) } ?: ""), fontSize = 15.sp)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(104.dp)) {
                drawCircle(Color.White.copy(alpha = 0.5f), style = Stroke(3f))
                for (i in 0 until 36) {
                    val a = Math.toRadians(i * 10.0)
                    val r1 = size.minDimension / 2; val r2 = r1 - if (i % 9 == 0) 12f else 6f
                    drawLine(Color.White.copy(alpha = 0.5f), Offset(center.x + (r1 * sin(a)).toFloat(), center.y - (r1 * cos(a)).toFloat()),
                        Offset(center.x + (r2 * sin(a)).toFloat(), center.y - (r2 * cos(a)).toFloat()), 2f)
                }
            }
            // Pfeil am Rand zeigt, woher der Wind kommt (nach innen gerichtet)
            Canvas(Modifier.size(104.dp)) {
                val a = Math.toRadians(dir.toDouble())
                val r = size.minDimension / 2
                val tip = Offset(center.x + ((r - 16.dp.toPx()) * sin(a)).toFloat(), center.y - ((r - 16.dp.toPx()) * cos(a)).toFloat())
                val back = Offset(center.x + ((r + 2.dp.toPx()) * sin(a)).toFloat(), center.y - ((r + 2.dp.toPx()) * cos(a)).toFloat())
                val side = 6.dp.toPx()
                val path = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(back.x + (side * cos(a)).toFloat(), back.y + (side * sin(a)).toFloat())
                    lineTo(back.x - (side * cos(a)).toFloat(), back.y - (side * sin(a)).toFloat())
                    close()
                }
                drawPath(path, Color(0xFFFFD36B))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(compass(dir), fontSize = 13.sp)
                Text("%.0f".format(speed), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("km/h", fontSize = 11.sp)
            }
            Text("N", fontSize = 11.sp, color = Color(0xFFFF8A80), modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun DewTile(w: WeatherDetails, modifier: Modifier) {
    val d = w.dewPoint ?: return Box(modifier)
    Tile("🌡 Taupunkt", when { d < 10 -> "Trocken und angenehm"; d < 16 -> "Angenehm"; d < 19 -> "Etwas schwül"; else -> "Schwül" }, modifier, big = "%.0f°".format(d))
}

@Composable
private fun PressureTile(w: WeatherDetails, modifier: Modifier) {
    val p = w.pressure ?: return Box(modifier)
    val t = w.pressureTrend ?: 0.0
    val text = when { t <= -3 -> "Fällt rasch"; t <= -1 -> "Fällt"; t >= 3 -> "Steigt rasch"; t >= 1 -> "Steigt"; else -> "Gleichbleibend" }
    Panel(modifier.height(210.dp), title = "⏲ Luftdruck") {
        Text(text, fontSize = 15.sp)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(104.dp)) {
                val frac = ((p - 960) / 90).toFloat().coerceIn(0f, 1f)
                drawArc(Color.White.copy(alpha = 0.25f), 135f, 270f, false, style = Stroke(14f, cap = StrokeCap.Round))
                drawArc(Color.White, 135f, 270f * frac, false, style = Stroke(14f, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%.0f".format(p), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("hPa", fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun VisibilityTile(w: WeatherDetails, modifier: Modifier) {
    val v = w.visibility ?: return Box(modifier)
    val km = v / 1000
    Tile("👁 Sichtweite", when { km >= 10 -> "Klare Sicht"; km >= 4 -> "Gute Sicht"; km >= 1 -> "Dunst"; else -> "Nebel" }, modifier,
        big = if (km >= 10) "%.0f km".format(km) else "%.1f km".format(km))
}

@Composable
private fun SunCard(w: WeatherDetails) {
    val today = w.days.firstOrNull { it.date == LocalDate.now().toString() } ?: return
    val rise = today.sunrise ?: return
    val set = today.sunset ?: return
    val now = System.currentTimeMillis()
    Panel(title = "🌅 Sonne") {
        Box(Modifier.fillMaxWidth().height(110.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val horizon = size.height * 0.72f
                drawLine(Color.White.copy(alpha = 0.4f), Offset(0f, horizon), Offset(size.width, horizon), 2f)
                val path = Path()
                for (i in 0..60) {
                    val x = size.width * i / 60f
                    val y = horizon - sin(PI * i / 60).toFloat() * horizon * 0.9f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, Color(0xFFFFC94D), style = Stroke(4f))
                if (now in rise..set) {
                    val f = (now - rise).toFloat() / (set - rise)
                    drawCircle(Color(0xFFFFE082), 12f, Offset(size.width * f, horizon - sin(PI * f).toFloat() * horizon * 0.9f))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Aufgang " + rise.zoned().format(hourFmt), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Untergang " + set.zoned().format(hourFmt), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        val minutes = (set - rise) / 60_000
        Text("Tageslicht: ${minutes / 60} Std. ${minutes % 60} Min.", fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
    }
}

/** Mondphase (0 = Neumond, 0,5 = Vollmond), berechnet aus einem bekannten Neumond. */
internal fun moonPhase(now: Long = System.currentTimeMillis()): Double {
    val synodic = 29.530588853
    val ref = 947_182_440_000L // Neumond 6.1.2000 18:14 UTC
    val days = (now - ref) / 86_400_000.0
    return ((days % synodic) + synodic) % synodic / synodic
}

internal fun moonName(p: Double): String = when {
    p < 0.03 || p > 0.97 -> "Neumond"; p < 0.22 -> "Zunehmende Sichel"; p < 0.28 -> "Erstes Viertel"; p < 0.47 -> "Zunehmender Mond"
    p < 0.53 -> "Vollmond"; p < 0.72 -> "Abnehmender Mond"; p < 0.78 -> "Letztes Viertel"; else -> "Abnehmende Sichel"
}

@Composable
private fun MoonCard() {
    val p = moonPhase()
    val lit = (1 - cos(2 * PI * p)) / 2
    Panel(title = "🌙 Mond") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(80.dp)) {
                val r = size.minDimension / 2
                drawCircle(Color(0xFF2A3350), r)
                // Beleuchtete Hälfte (zunehmend rechts, abnehmend links) plus Ellipse für Sichel/Buckel
                val waxing = p < 0.5
                val half = Path().apply {
                    addArc(androidx.compose.ui.geometry.Rect(center, r), if (waxing) -90f else 90f, 180f)
                }
                drawPath(half, Color(0xFFF2EBD3))
                val ew = (r * cos(2 * PI * p)).toFloat().absoluteValue
                val gibbous = lit > 0.5
                drawOval(if (gibbous) Color(0xFFF2EBD3) else Color(0xFF2A3350), topLeft = Offset(center.x - ew, center.y - r), size = Size(ew * 2, r * 2))
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(moonName(p), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("${(lit * 100).roundToInt()} % beleuchtet", fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f))
                val toFull = ((0.5 - p + 1) % 1) * 29.53
                Text("Vollmond in ${toFull.roundToInt()} Tagen", fontSize = 14.sp, color = Color.White.copy(alpha = 0.8f))
            }
        }
    }
}
