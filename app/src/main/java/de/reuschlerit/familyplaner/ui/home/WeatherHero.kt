package de.reuschlerit.familyplaner.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.shared.WeatherResponse
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.theme.DesignSettings
import de.reuschlerit.familyplaner.ui.theme.WeatherRange
import de.reuschlerit.familyplaner.ui.theme.WeatherStyle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Wetterlage aus dem WMO-Code (Open-Meteo) und der Uhrzeit. */
enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM, NIGHT_CLEAR, NIGHT_CLOUDY }

fun skyFor(code: Int?, hour: Int): Sky {
    val night = SunTimes.isNight(hour + 0.5f)
    return when (code) {
        null -> if (night) Sky.NIGHT_CLEAR else Sky.PARTLY
        0 -> if (night) Sky.NIGHT_CLEAR else Sky.CLEAR
        1, 2 -> if (night) Sky.NIGHT_CLOUDY else Sky.PARTLY
        3 -> if (night) Sky.NIGHT_CLOUDY else Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.PARTLY
    }
}

private fun gradientFor(sky: Sky): List<Color> = when (sky) {
    Sky.CLEAR -> listOf(Color(0xFF3B9BFF), Color(0xFF7CC4FF))
    Sky.PARTLY -> listOf(Color(0xFF4A8FE0), Color(0xFF9CC7F0))
    Sky.CLOUDY -> listOf(Color(0xFF6B7F99), Color(0xFFA9B8CB))
    Sky.FOG -> listOf(Color(0xFF8A96A6), Color(0xFFC3CBD5))
    Sky.RAIN -> listOf(Color(0xFF3E5470), Color(0xFF6E86A3))
    Sky.SNOW -> listOf(Color(0xFF7FA3C8), Color(0xFFD6E4F2))
    Sky.STORM -> listOf(Color(0xFF2B3446), Color(0xFF55627A))
    Sky.NIGHT_CLEAR -> listOf(Color(0xFF0F1C3F), Color(0xFF2C3E73))
    Sky.NIGHT_CLOUDY -> listOf(Color(0xFF1A2440), Color(0xFF3D4A69))
}

/** Kopfzeile der Startseite: Datum, Begrüßung, Aktualisieren, Benachrichtigungen, eigenes Profil; darunter die Familie. */
@Composable
fun HomeHeader(
    greeting: String,
    name: String,
    dateText: String,
    me: MemberDto?,
    members: List<MemberDto>,
    unread: Int,
    onBell: () -> Unit,
    onAvatar: () -> Unit,
    onRefresh: () -> Unit,
    weatherSlot: (@Composable () -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(dateText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Begrüßung in einer Zeile, so groß wie der Name; bei langen Namen wird die Schrift kleiner statt umzubrechen.
                val big = MaterialTheme.typography.headlineMedium
                var size by remember(greeting, name) { mutableStateOf(big.fontSize) }
                Text("$greeting, $name!", style = big.copy(fontSize = size), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (it.hasVisualOverflow && size.value > 18f) size = (size.value * 0.92f).sp })
            }
            onSearch?.let { FilledTonalIconButton(onClick = it) { Icon(Icons.Default.Search, "Suchen") } }
            FilledTonalIconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Aktualisieren") }
            FilledTonalIconButton(onClick = onBell) {
                if (unread > 0) BadgedBox(badge = { Badge { Text(if (unread > 99) "99+" else "$unread") } }) { Icon(Icons.Default.Notifications, "Benachrichtigungen") }
                else Icon(Icons.Default.NotificationsNone, "Benachrichtigungen")
            }
            Spacer(Modifier.width(6.dp))
            MemberAvatar(me, 48.dp, Modifier.clickable(onClick = onAvatar))
        }
        weatherSlot?.invoke()
        val others = members.filter { it.id != me?.id }
        if (others.isNotEmpty()) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                others.take(8).forEach { MemberAvatar(it, 32.dp) }
            }
        }
    }
}

/** Himmel im gewählten Stil (Standard = gezeichnet, Realistisch = Tageszeit, Wolken mit Licht und Schatten, Landschaft). */
@Composable
fun SkyBackdrop(sky: Sky, style: WeatherStyle, animate: Boolean, modifier: Modifier = Modifier, landscape: Boolean = true) {
    if (style == WeatherStyle.REAL) RealSky(sky, animate, modifier, landscape)
    else Box(modifier.background(Brush.verticalGradient(gradientFor(sky)))) { AnimatedSky(sky, animate, Modifier.matchParentSize()) }
}

fun currentSky(weather: WeatherResponse?): Sky = skyFor(weather?.currentCode, java.time.LocalTime.now().hour)

private fun dayLabel(date: String, index: Int): String = when (index) {
    0 -> "Heute"
    1 -> "Morgen"
    else -> runCatching { java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("EE", java.util.Locale.GERMANY)).take(2) }.getOrDefault("")
}

/** Wetter als eigene Kachel – Stil, Zeitraum und Animation laut Design-Einstellungen. */
@Composable
fun WeatherSkyCard(weather: WeatherResponse?, design: DesignSettings, onSetPlace: (() -> Unit)?, onOpen: (() -> Unit)? = null) {
    if (weather == null && onSetPlace == null) return
    val sky = currentSky(weather)
    val real = design.weatherStyle == WeatherStyle.REAL
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .then(
                when {
                    weather == null && onSetPlace != null -> Modifier.clickable(onClick = onSetPlace)
                    weather != null && onOpen != null -> Modifier.clickable(onClick = onOpen)
                    else -> Modifier
                }
            )
    ) {
        SkyBackdrop(sky, design.weatherStyle, design.animateWeather, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (real) 0.12f else 0f), Color.Black.copy(alpha = if (real) 0.28f else 0.15f)))))
        Column(Modifier.padding(18.dp)) {
            if (weather == null) {
                Text("🌤️ Wetter", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Wohnort festlegen, um hier das Wetter und einen Kleidungstipp zu sehen.", color = Color.White.copy(alpha = 0.9f))
                return@Column
            }
            val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = if (real) 0.45f else 0.2f), Offset(0f, 2f), 6f)
            Text(weather.placeName, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.labelLarge.copy(shadow = shadow))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${weather.currentTemp.roundToInt()}°", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Light, lineHeight = 52.sp,
                    style = LocalTextStyle.current.copy(shadow = shadow))
                Column(Modifier.padding(start = 12.dp, bottom = 6.dp)) {
                    Text(weather.description, color = Color.White, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.copy(shadow = shadow))
                    weather.days.firstOrNull()?.let {
                        Text("${it.minTemp.roundToInt()}° / ${it.maxTemp.roundToInt()}°" + if (design.weatherRange == WeatherRange.TODAY && it.rainProbability > 0) " · 💧 ${it.rainProbability}%" else "",
                            color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall.copy(shadow = shadow))
                    }
                }
            }
            if (weather.tip.isNotBlank()) {
                Surface(color = Color.White.copy(alpha = 0.22f), shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Text("👕 ${weather.tip}", color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            when (design.weatherRange) {
                WeatherRange.TODAY -> {}
                WeatherRange.THREE -> Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    weather.days.take(3).forEachIndexed { i, d ->
                        Surface(color = Color.White.copy(alpha = 0.18f), shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(dayLabel(d.date, i), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(de.reuschlerit.familyplaner.ui.screens.weatherEmoji(d.code), fontSize = 26.sp)
                                Text("${d.maxTemp.roundToInt()}° / ${d.minTemp.roundToInt()}°", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                Text("💧 ${d.rainProbability}%", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                WeatherRange.WEEK -> Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    weather.days.take(7).forEachIndexed { i, d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (i == 0) "Heute" else dayLabel(d.date, 2), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall, fontWeight = if (i == 0) FontWeight.Bold else null)
                            Text(de.reuschlerit.familyplaner.ui.screens.weatherEmoji(d.code), fontSize = 18.sp)
                            Text("${d.maxTemp.roundToInt()}°", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Text("${d.minTemp.roundToInt()}°", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                            if (d.rainProbability >= 30) Text("${d.rainProbability}%", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

/** Wetter ohne Kachel: klein in der Begrüßung (Himmel als runder Ausschnitt, Temperatur, Tage). */
@Composable
fun HeaderWeather(weather: WeatherResponse, design: DesignSettings, onOpen: (() -> Unit)? = null) {
    val sky = currentSky(weather)
    // 0.19.8: Antippen öffnet die Wetter-Ansicht (wie bei der Wetter-Kachel)
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium).then(if (onOpen != null) Modifier.clickable(onClickLabel = "Wetter öffnen", onClick = onOpen) else Modifier)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SkyBackdrop(sky, design.weatherStyle, design.animateWeather, Modifier.size(46.dp).clip(CircleShape), landscape = false)
            Column(Modifier.padding(start = 10.dp)) {
                Text("${weather.currentTemp.roundToInt()}° · ${weather.description}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val today = weather.days.firstOrNull()
                Text(listOfNotNull(weather.placeName, today?.let { "${it.minTemp.roundToInt()}° / ${it.maxTemp.roundToInt()}°" }, today?.takeIf { it.rainProbability >= 20 }?.let { "💧 ${it.rainProbability}%" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (weather.tip.isNotBlank()) Text("👕 ${weather.tip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        if (design.weatherRange != WeatherRange.TODAY) {
            Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                weather.days.drop(1).take(design.weatherRange.days - 1).forEachIndexed { i, d ->
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text("${dayLabel(d.date, i + 1)} ${de.reuschlerit.familyplaner.ui.screens.weatherEmoji(d.code)} ${d.maxTemp.roundToInt()}°/${d.minTemp.roundToInt()}°",
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
        }
    }
}

/**
 * Animierter Himmel. Läuft über die Bildwiederholung (ca. 30 Bilder/s) und damit auch dann,
 * wenn am Handy „Animationen entfernen“ aktiv ist – abschaltbar unter Mehr → Design.
 */
@Composable
fun AnimatedSky(sky: Sky, animate: Boolean, modifier: Modifier = Modifier) {
    val time = remember { mutableFloatStateOf(12f) }
    if (animate) LaunchedEffect(Unit) {
        var start = 0L; var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                if (now - last >= 33_000_000L) { last = now; time.floatValue = 12f + (now - start) / 1_000_000_000f }
            }
        }
    }
    Canvas(modifier) {
        // Alles hängt direkt an der fortlaufenden Zeit t (Sekunden) – kein Zurückspringen, nahtlose Endlos-Bewegung.
        val t = time.floatValue
        val pulse = (sin(t * 2 * PI / 8f).toFloat() + 1f) / 2f
        val flash = (t % 9f) / 9f
        val sunC = Offset(size.width * 0.82f, size.height * 0.22f)
        when (sky) {
            Sky.CLEAR -> sun(sunC, size.minDimension * 0.14f, t, pulse)
            Sky.PARTLY -> { sun(sunC, size.minDimension * 0.12f, t, pulse); clouds(t, count = 2, alpha = 0.85f) }
            Sky.CLOUDY -> clouds(t, count = 4, alpha = 0.7f)
            Sky.FOG -> fog(t)
            Sky.RAIN -> { clouds(t, count = 3, alpha = 0.45f); rain(t, drops = 40) }
            Sky.STORM -> {
                clouds(t, count = 3, alpha = 0.35f); rain(t, drops = 52)
                if (flash in 0.0f..0.03f || flash in 0.06f..0.08f) drawRect(Color.White.copy(alpha = 0.3f))
            }
            Sky.SNOW -> { clouds(t, count = 2, alpha = 0.5f); snow(t) }
            Sky.NIGHT_CLEAR -> { stars(t); moon(sunC, size.minDimension * 0.11f) }
            Sky.NIGHT_CLOUDY -> { stars(t); moon(sunC, size.minDimension * 0.1f); clouds(t, count = 2, alpha = 0.35f) }
        }
    }
}

/** Sonne: dreht sich in 3 Minuten einmal, Schein pulsiert sanft. */
private fun DrawScope.sun(c: Offset, r: Float, t: Float, pulse: Float) {
    drawCircle(Color(0x33FFF3B0), r * (2.1f + 0.2f * pulse), c)
    drawCircle(Color(0x55FFE58A), r * 1.5f, c)
    rotate((t * 2f) % 360f, c) {
        for (i in 0 until 12) {
            val a = i * (2 * PI / 12)
            val s = Offset(c.x + cos(a).toFloat() * r * 1.35f, c.y + sin(a).toFloat() * r * 1.35f)
            val e = Offset(c.x + cos(a).toFloat() * r * 1.75f, c.y + sin(a).toFloat() * r * 1.75f)
            drawLine(Color(0xCCFFE27A), s, e, strokeWidth = r * 0.12f, cap = StrokeCap.Round)
        }
    }
    drawCircle(Color(0xFFFFD84D), r, c)
}

private fun DrawScope.cloud(x: Float, y: Float, w: Float, alpha: Float) {
    val col = Color.White.copy(alpha = alpha)
    val h = w * 0.32f
    drawRoundRect(col, Offset(x, y + h * 0.35f), Size(w, h * 0.65f), androidx.compose.ui.geometry.CornerRadius(h * 0.33f))
    drawCircle(col, h * 0.42f, Offset(x + w * 0.32f, y + h * 0.42f))
    drawCircle(col, h * 0.55f, Offset(x + w * 0.58f, y + h * 0.36f))
}

/** Wolken ziehen langsam (eine Durchquerung 70–120 s) und kommen links nahtlos wieder herein. */
private fun DrawScope.clouds(t: Float, count: Int, alpha: Float) {
    for (i in 0 until count) {
        val w = size.width * (0.32f + 0.08f * (i % 2))
        val period = 120f - i * 16f
        val span = size.width + w
        val x = ((t / period + i * 0.37f) % 1f) * span - w
        val y = size.height * (0.08f + 0.14f * i) + sin(t / 9f + i).toFloat() * 3f
        cloud(x, y, w, alpha * (1f - i * 0.12f))
    }
}

/** Regen: ein Tropfen braucht ca. 2,2 s durchs Bild. */
private fun DrawScope.rain(t: Float, drops: Int) {
    for (i in 0 until drops) {
        val seed = (i * 73 % 100) / 100f
        val speed = 0.38f + 0.12f * seed
        val x = size.width * ((i * 0.618f) % 1f)
        val y = ((t * speed + seed) % 1f) * (size.height + 60f) - 30f
        drawLine(Color.White.copy(alpha = 0.4f), Offset(x, y), Offset(x - 5f, y + 22f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
}

/** Schnee: Flocken sinken in 14–25 s und pendeln leicht. */
private fun DrawScope.snow(t: Float) {
    for (i in 0 until 40) {
        val seed = (i * 37 % 100) / 100f
        val p = (t / (14f + 11f * seed) + seed) % 1f
        val x = size.width * ((i * 0.618f) % 1f) + sin(t / 2.5f + i).toFloat() * 12f
        val y = p * (size.height + 20f) - 10f
        drawCircle(Color.White.copy(alpha = 0.85f), 3f + 3f * seed, Offset(x, y))
    }
}

/** Nebelschwaden: zwei versetzte Bänder, nahtlos wiederholt (90 s). */
private fun DrawScope.fog(t: Float) {
    for (i in 0 until 4) {
        val y = size.height * (0.25f + i * 0.18f)
        val dx = ((t / (90f + i * 15f) + i * 0.25f) % 1f) * size.width
        drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(dx - size.width, y), Size(size.width * 1.6f, 18f), androidx.compose.ui.geometry.CornerRadius(9f))
        drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(dx, y), Size(size.width * 1.6f, 18f), androidx.compose.ui.geometry.CornerRadius(9f))
    }
}

/** Sterne funkeln versetzt und langsam. */
private fun DrawScope.stars(t: Float) {
    for (i in 0 until 28) {
        val x = size.width * ((i * 0.618f) % 1f)
        val y = size.height * ((i * 0.382f + 0.05f) % 0.7f)
        val tw = (sin(t * 2 * PI / (6f + i % 5) + i).toFloat() + 1f) / 2f
        drawCircle(Color.White.copy(alpha = 0.3f + 0.6f * tw), 2f + (i % 3), Offset(x, y))
    }
}

private fun DrawScope.moon(c: Offset, r: Float) {
    drawCircle(Color(0x22FFFFFF), r * 2f, c)
    drawCircle(Color(0xFFF5F1DC), r, c)
    drawCircle(Color(0x33A0A0A0), r * 0.22f, Offset(c.x - r * 0.3f, c.y - r * 0.2f))
    drawCircle(Color(0x33A0A0A0), r * 0.15f, Offset(c.x + r * 0.35f, c.y + r * 0.3f))
}
