package de.reuschlerit.familyplaner.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Realistischer Himmel: Farben nach Tageszeit, Sonne nach Sonnenstand, Mond mit echter Mondphase,
 * Haufenwolken mit Licht und Schatten, Regen und Schnee in mehreren Tiefen, Nebel, Blitze und
 * Hügel am Horizont mit Luftperspektive. Wird für die Wetter-Kachel und als App-Hintergrund benutzt.
 */
@Composable
fun RealSky(sky: Sky, animate: Boolean, modifier: Modifier = Modifier, landscape: Boolean = true) {
    val time = remember { mutableFloatStateOf(30f) }
    if (animate) LaunchedEffect(Unit) {
        var start = 0L; var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                if (now - last >= 33_000_000L) { last = now; time.floatValue = 30f + (now - start) / 1_000_000_000f }
            }
        }
    }
    // Uhrzeit alle 5 Minuten neu (Sonnenstand, Dämmerung)
    val hour by produceState(LocalTime.now().let { it.hour + it.minute / 60f }) {
        while (true) { kotlinx.coroutines.delay(300_000); value = LocalTime.now().let { it.hour + it.minute / 60f } }
    }
    val moon = remember { moonPhase(LocalDate.now()) }
    val sunTimes = remember { SunTimes.of(LocalDate.now()) }
    Spacer(modifier.drawWithCache {
        val scene = Scene(size, sky, hour, moon, sunTimes.first, sunTimes.second)
        onDrawBehind { scene.draw(this, time.floatValue, landscape) }
    })
}

/**
 * Sonnenauf- und -untergang (Ortszeit in Stunden) für Mitteldeutschland (51° N, 10,5° O),
 * mit Sommerzeit. Genau genug für den Himmel (± 15 Minuten).
 */
object SunTimes {
    fun of(d: LocalDate, lat: Double = 51.0, lon: Double = 10.5): Pair<Float, Float> {
        val doy = d.dayOfYear
        val decl = Math.toRadians(-23.44 * kotlin.math.cos(2 * PI / 365 * (doy + 10)))
        val phi = Math.toRadians(lat)
        val cosH = ((kotlin.math.sin(Math.toRadians(-0.833)) - kotlin.math.sin(phi) * kotlin.math.sin(decl)) / (kotlin.math.cos(phi) * kotlin.math.cos(decl))).coerceIn(-1.0, 1.0)
        val halfDay = Math.toDegrees(kotlin.math.acos(cosH)) / 15.0
        // Zeitgleichung (Minuten) für die Sonnenmittagszeit
        val b = 2 * PI * (doy - 81) / 364
        val eot = 9.87 * kotlin.math.sin(2 * b) - 7.53 * kotlin.math.cos(b) - 1.5 * kotlin.math.sin(b)
        val offset = java.time.ZoneId.systemDefault().rules.getOffset(d.atTime(12, 0)).totalSeconds / 3600.0
        val noon = 12.0 + offset - lon / 15.0 - eot / 60.0
        return (noon - halfDay).toFloat() to (noon + halfDay).toFloat()
    }

    fun isNight(hour: Float, d: LocalDate = LocalDate.now()): Boolean = of(d).let { (r, s) -> hour < r - 0.5f || hour > s + 0.75f }
}

/** Mondphase 0..1 (0 = Neumond, 0,5 = Vollmond), aus dem synodischen Monat. */
fun moonPhase(d: LocalDate): Float {
    val days = d.toEpochDay() - LocalDate.of(2000, 1, 6).toEpochDay() + 0.76
    val p = (days / 29.530588853) % 1.0
    return (if (p < 0) p + 1 else p).toFloat()
}

private class Puff(val dx: Float, val dy: Float, val r: Float)
private class CloudShape(val puffs: List<Puff>, val w: Float, val y: Float, val speed: Float, val offset: Float, val scale: Float, val depth: Float)

/** Alles, was nur von der Größe abhängt, wird einmal berechnet (Wolkenformen, Hügel, Sterne). */
private class Scene(val size: Size, val sky: Sky, hour: Float, val moon: Float, rise: Float, set: Float) {
    private val w = size.width
    private val h = size.height
    private val rnd = Random(7)

    // ---- Tageszeit ----
    /** 0 = tiefe Nacht, 1 = voller Tag. */
    val daylight: Float = when {
        hour < rise - 1f || hour >= set + 2f -> 0f
        hour < rise + 1f -> (hour - (rise - 1f)) / 2f
        hour < set - 0.5f -> 1f
        else -> 1f - (hour - (set - 0.5f)) / 2.5f
    }.coerceIn(0f, 1f)

    /** Stärke der Morgen-/Abendröte. */
    val golden: Float = max(1f - abs(hour - (rise + 0.3f)) / 1.4f, 1f - abs(hour - (set - 0.3f)) / 1.6f).coerceIn(0f, 1f)
    val night = daylight < 0.15f || sky == Sky.NIGHT_CLEAR || sky == Sky.NIGHT_CLOUDY

    private val overcast = when (sky) {
        Sky.CLOUDY, Sky.NIGHT_CLOUDY -> 0.65f
        Sky.RAIN -> 0.85f
        Sky.STORM -> 1f
        Sky.FOG -> 0.75f
        Sky.SNOW -> 0.7f
        else -> 0f
    }

    // Sonne: Bogen von Sonnenaufgang bis -untergang
    private val sunT = ((hour - rise) / (set - rise)).coerceIn(0f, 1f)
    val sun = Offset(w * (0.12f + 0.76f * sunT), h * (0.62f - 0.5f * sin(sunT * PI).toFloat()))
    val horizon = h * 0.78f

    // ---- Himmelsfarben ----
    private fun skyColors(): List<Color> {
        val dayTop = Color(0xFF1C5FC4); val dayMid = Color(0xFF4A93E6); val dayLow = Color(0xFFBEDCF6)
        val nightTop = Color(0xFF040A1C); val nightMid = Color(0xFF0E1D3E); val nightLow = Color(0xFF1F2E52)
        val goldTop = Color(0xFF2A4580); val goldMid = Color(0xFFD9895E); val goldLow = Color(0xFFF8C98A)
        var top = lerp(nightTop, dayTop, daylight); var mid = lerp(nightMid, dayMid, daylight); var low = lerp(nightLow, dayLow, daylight)
        if (overcast < 0.5f) { top = lerp(top, goldTop, golden * 0.6f); mid = lerp(mid, goldMid, golden * 0.75f); low = lerp(low, goldLow, golden * 0.85f) }
        val grey = when (sky) {
            Sky.STORM -> listOf(Color(0xFF1C222D), Color(0xFF353D4B), Color(0xFF4F5866))
            Sky.RAIN -> listOf(Color(0xFF4A5566), Color(0xFF6C7787), Color(0xFF939CA8))
            Sky.FOG -> listOf(Color(0xFF9AA4AF), Color(0xFFC2C9D0), Color(0xFFDCE0E4))
            Sky.SNOW -> listOf(Color(0xFF8C9DB2), Color(0xFFBCC8D6), Color(0xFFE3E9F0))
            else -> listOf(Color(0xFF66758A), Color(0xFF8E9AAA), Color(0xFFB9C1CB))
        }.map { lerp(Color(0xFF0B1020), it, 0.25f + 0.75f * daylight) }
        return listOf(lerp(top, grey[0], overcast), lerp(mid, grey[1], overcast), lerp(low, grey[2], overcast))
    }
    private val colors = skyColors()
    private val skyBrush = Brush.verticalGradient(0f to colors[0], 0.55f to colors[1], 1f to colors[2], startY = 0f, endY = horizon + h * 0.1f)

    // ---- Wolkenfarben ----
    private val cloudLight: Color = when {
        night -> Color(0xFF39445C)
        sky == Sky.STORM -> Color(0xFF6B7484)
        sky == Sky.RAIN -> Color(0xFFA8B0BB)
        overcast > 0f -> Color(0xFFDDE2E8)
        else -> lerp(Color.White, Color(0xFFFFD9B0), golden * 0.8f)
    }
    private val cloudShade: Color = when {
        night -> Color(0xFF1B2233)
        sky == Sky.STORM -> Color(0xFF262C37)
        sky == Sky.RAIN -> Color(0xFF5E6773)
        overcast > 0f -> Color(0xFF8D96A3)
        else -> lerp(Color(0xFFB3C3D6), Color(0xFFB27A7A), golden * 0.6f)
    }

    private fun makeCloud(cw: Float, y: Float, speed: Float, offset: Float, depth: Float, flat: Boolean): CloudShape {
        val puffs = buildList {
            val n = 9 + rnd.nextInt(5)
            for (i in 0 until n) {
                val fx = i / (n - 1f)
                // in der Mitte höher (Haufenwolke), bei flachen Wolken gleichmäßiger
                val bump = if (flat) 0.25f else sin(fx * PI).toFloat()
                val r = cw * (0.09f + 0.10f * bump + rnd.nextFloat() * 0.05f)
                add(Puff(dx = cw * (fx * 0.84f + 0.08f), dy = -r * (0.35f + 0.5f * bump) + rnd.nextFloat() * r * 0.25f, r = r))
            }
            // Füllung unten
            for (i in 0 until 5) add(Puff(cw * (0.15f + 0.17f * i), cw * 0.02f, cw * (0.08f + rnd.nextFloat() * 0.03f)))
        }
        return CloudShape(puffs, cw, y, speed, offset, 1f, depth)
    }

    private val clouds: List<CloudShape> = run {
        val list = mutableListOf<CloudShape>()
        val count = when (sky) {
            Sky.CLEAR, Sky.NIGHT_CLEAR -> 1
            Sky.PARTLY -> 4
            Sky.NIGHT_CLOUDY -> 5
            Sky.CLOUDY -> 7
            Sky.FOG -> 3
            Sky.RAIN, Sky.SNOW -> 8
            Sky.STORM -> 9
        }
        val flat = overcast >= 0.65f
        for (i in 0 until count) {
            val depth = i / max(1f, count - 1f) // 0 = fern, 1 = nah
            val cw = w * (0.35f + 0.35f * depth) * (if (flat) 1.3f else 1f)
            val y = if (flat) h * (0.05f + 0.33f * rnd.nextFloat()) else h * (0.12f + 0.38f * rnd.nextFloat()) * (1f - 0.3f * depth) + h * 0.05f
            list += makeCloud(cw, y, speed = 1f / (160f - 90f * depth), offset = rnd.nextFloat(), depth = depth, flat = flat)
        }
        if (sky == Sky.CLEAR) list.clear()
        list.sortedBy { it.depth }
    }

    // ---- Sterne ----
    private class Star(val x: Float, val y: Float, val r: Float, val tw: Float)
    private val stars = List(140) { Star(rnd.nextFloat() * w, rnd.nextFloat() * horizon * 0.95f, 0.6f + rnd.nextFloat() * rnd.nextFloat() * 2.2f, rnd.nextFloat() * 6f) }

    // ---- Hügel mit Luftperspektive ----
    private fun hill(baseY: Float, amp: Float, waves: Int, seed: Int): Path {
        val r = Random(seed)
        val ph = List(3) { r.nextFloat() * 6.28f }
        return Path().apply {
            moveTo(0f, h)
            var x = 0f
            while (x <= w + 8f) {
                val f = x / w
                val y = baseY - amp * (0.55f * sin(f * waves * PI + ph[0]).toFloat() + 0.3f * sin(f * waves * 2.3 * PI + ph[1]).toFloat() + 0.15f * sin(f * waves * 5.1 * PI + ph[2]).toFloat())
                lineTo(x, y)
                x += 8f
            }
            lineTo(w, h); close()
        }
    }
    private val hills = listOf(
        hill(horizon - h * 0.02f, h * 0.05f, 2, 11),
        hill(horizon + h * 0.05f, h * 0.045f, 3, 23),
        hill(horizon + h * 0.13f, h * 0.035f, 2, 37),
    )
    private class Tree(val x: Float, val y: Float, val s: Float)
    private val trees = List(9) { Tree(rnd.nextFloat() * w, 0f, 0.7f + rnd.nextFloat() * 0.6f) }

    private fun hillColor(layer: Int): Color {
        val snowy = sky == Sky.SNOW
        val day = when (layer) { 0 -> if (snowy) Color(0xFFC9D3DF) else Color(0xFF6F8FAE); 1 -> if (snowy) Color(0xFFDDE5EE) else Color(0xFF4E7A5F); else -> if (snowy) Color(0xFFF1F5F9) else Color(0xFF2F5A3C) }
        val nightC = when (layer) { 0 -> Color(0xFF1B2640); 1 -> Color(0xFF131B2E); else -> Color(0xFF0B1120) }
        var c = lerp(nightC, day, daylight)
        // Luftperspektive: ferne Hügel nehmen die Horizontfarbe an, Nebel noch stärker
        val haze = (if (layer == 0) 0.45f else if (layer == 1) 0.22f else 0.08f) + if (sky == Sky.FOG) 0.35f else if (overcast > 0.6f) 0.12f else 0f
        c = lerp(c, colors[2], haze.coerceAtMost(0.9f))
        if (golden > 0f && overcast < 0.5f) c = lerp(c, Color(0xFF6A4A5A), golden * 0.25f * (1f - layer * 0.2f))
        return c
    }

    // ================================================================ Zeichnen

    fun draw(d: DrawScope, t: Float, landscape: Boolean) = with(d) {
        drawRect(skyBrush)
        if (night) drawStars(t)
        if (!night && overcast < 0.6f && daylight > 0.2f) drawSun(t)
        if (night && overcast < 0.8f) drawMoon()
        // Horizont-Dunst
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors[2].copy(alpha = 0.55f)), startY = horizon - h * 0.25f, endY = horizon + h * 0.05f))
        clouds.forEach { drawCloud(it, t) }
        if (sky == Sky.STORM) drawLightning(t)
        if (landscape) drawLandscape()
        when (sky) {
            Sky.RAIN -> drawRain(t, 1f)
            Sky.STORM -> drawRain(t, 1.6f)
            Sky.SNOW -> drawSnow(t)
            Sky.FOG -> drawFog(t)
            else -> {}
        }
    }

    private fun DrawScope.drawStars(t: Float) {
        val vis = (1f - overcast * 0.9f) * (1f - daylight * 4f).coerceIn(0f, 1f)
        if (vis <= 0f) return
        // Milchstraße: zartes, schräges Band
        rotateBand { drawOval(Brush.radialGradient(listOf(Color(0x30C8D2FF), Color.Transparent), center = Offset(w / 2, h * 0.3f), radius = w * 0.7f),
            topLeft = Offset(-w * 0.2f, h * 0.22f), size = Size(w * 1.4f, h * 0.16f)) }
        stars.forEach { s ->
            val tw = 0.55f + 0.45f * sin(t * 1.3f + s.tw * 3f)
            drawCircle(Color.White.copy(alpha = (0.35f + 0.65f * tw) * vis * min(1f, s.r)), s.r, Offset(s.x, s.y))
            if (s.r > 1.8f) drawCircle(Color(0x44BFD3FF).copy(alpha = 0.3f * vis * tw), s.r * 3f, Offset(s.x, s.y))
        }
    }

    private inline fun DrawScope.rotateBand(block: DrawScope.() -> Unit) {
        drawContext.transform.rotate(-18f, Offset(w / 2, h * 0.3f)); block(); drawContext.transform.rotate(18f, Offset(w / 2, h * 0.3f))
    }

    private fun DrawScope.drawSun(t: Float) {
        val r = min(w, h) * 0.065f
        val pulse = 1f + 0.03f * sin(t * 0.8f)
        val warm = lerp(Color(0xFFFFF6D8), Color(0xFFFFB067), golden)
        val glowAlpha = (1f - overcast) * daylight
        // großer Lichthof
        drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.55f * glowAlpha), warm.copy(alpha = 0.12f * glowAlpha), Color.Transparent), center = sun, radius = r * 9f * pulse), r * 9f * pulse, sun)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f * glowAlpha), warm.copy(alpha = 0.5f * glowAlpha), Color.Transparent), center = sun, radius = r * 2.6f), r * 2.6f, sun)
        drawCircle(lerp(Color(0xFFFFFDF2), Color(0xFFFFD58A), golden).copy(alpha = glowAlpha), r, sun)
        // Blendenflecken Richtung Bildmitte
        if (overcast < 0.3f) {
            val c = Offset(w / 2, h / 2)
            listOf(0.35f to 0.5f, 0.6f to 0.9f, 0.85f to 0.35f).forEachIndexed { i, (f, s) ->
                val p = Offset(sun.x + (c.x - sun.x) * f * 2f, sun.y + (c.y - sun.y) * f * 2f)
                drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.10f * glowAlpha), Color.Transparent), center = p, radius = r * s * (2f + i)), r * s * (2f + i), p)
            }
        }
    }

    private fun DrawScope.drawMoon() {
        val r = min(w, h) * 0.055f
        val c = Offset(w * 0.78f, h * 0.2f)
        val vis = 1f - overcast * 0.6f
        drawCircle(Brush.radialGradient(listOf(Color(0x40E6EBFF).copy(alpha = 0.3f * vis), Color.Transparent), center = c, radius = r * 6f), r * 6f, c)
        val path = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
        clipPath(path) {
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFBF8EC), Color(0xFFE0DCC8)), center = Offset(c.x - r * 0.3f, c.y - r * 0.3f), radius = r * 1.4f), r, c)
            // Krater
            listOf(Triple(-0.35f, -0.2f, 0.22f), Triple(0.3f, 0.25f, 0.16f), Triple(0.1f, -0.45f, 0.1f), Triple(-0.15f, 0.4f, 0.13f)).forEach { (x, y, s) ->
                drawCircle(Color(0x22806F50), r * s, Offset(c.x + r * x, c.y + r * y))
            }
            // Schatten je nach Mondphase: zunehmend → Schatten links, abnehmend → rechts
            val lit = 1f - abs(moon - 0.5f) * 2f // 0 Neumond, 1 Vollmond
            if (lit < 0.97f) {
                val dir = if (moon < 0.5f) -1f else 1f
                val off = r * 2f * lit
                drawCircle(colors[0].copy(alpha = 0.92f), r * 1.02f, Offset(c.x + dir * off, c.y))
            }
        }
    }

    private fun DrawScope.drawCloud(c: CloudShape, t: Float) {
        val span = w + c.w * 1.2f
        val x = ((t * c.speed + c.offset) % 1f) * span - c.w * 1.1f
        val y = c.y
        val alpha = (0.55f + 0.45f * c.depth) * (if (sky == Sky.PARTLY || sky == Sky.NIGHT_CLOUDY) 0.95f else 1f)
        val light = lerp(cloudLight, colors[1], (1f - c.depth) * 0.3f)
        val shade = lerp(cloudShade, colors[1], (1f - c.depth) * 0.3f)
        // Schatten an der Unterseite
        drawOval(Brush.radialGradient(listOf(shade.copy(alpha = 0.55f * alpha), Color.Transparent), center = Offset(x + c.w / 2, y + c.w * 0.07f), radius = c.w * 0.5f),
            topLeft = Offset(x, y - c.w * 0.04f), size = Size(c.w, c.w * 0.22f))
        // Ballen: unten dunkler, oben (zur Lichtquelle) heller
        c.puffs.forEach { p ->
            val center = Offset(x + p.dx, y + p.dy)
            val hl = Offset(center.x - p.r * 0.25f, center.y - p.r * 0.45f)
            drawCircle(Brush.radialGradient(0f to light.copy(alpha = alpha), 0.55f to lerp(light, shade, 0.35f).copy(alpha = alpha * 0.95f), 1f to shade.copy(alpha = 0f), center = hl, radius = p.r * 1.35f), p.r * 1.12f, center)
        }
    }

    private fun DrawScope.drawLightning(t: Float) {
        val cycle = t % 7f
        if (cycle > 0.35f) return
        val strength = if (cycle < 0.08f || cycle in 0.16f..0.24f) 1f else 0.35f
        drawRect(Color(0xFFE8ECFF).copy(alpha = 0.22f * strength))
        val r = Random((t / 7f).toInt())
        val path = Path()
        var x = w * (0.25f + 0.5f * r.nextFloat()); var y = h * 0.18f
        path.moveTo(x, y)
        while (y < horizon) { x += (r.nextFloat() - 0.5f) * w * 0.08f; y += h * (0.03f + 0.04f * r.nextFloat()); path.lineTo(x, y) }
        drawPath(path, Color(0x66B9C8FF).copy(alpha = 0.4f * strength), style = Stroke(width = 10f, cap = StrokeCap.Round))
        drawPath(path, Color.White.copy(alpha = strength), style = Stroke(width = 2.5f, cap = StrokeCap.Round))
    }

    private fun DrawScope.drawLandscape() {
        hills.forEachIndexed { i, p -> drawPath(p, hillColor(i)) }
        // Bäume auf der vordersten Hügelkette
        val treeColor = lerp(hillColor(2), Color.Black, 0.18f)
        trees.forEach { tr ->
            val baseY = horizon + h * 0.13f - h * 0.02f
            val th = h * 0.045f * tr.s
            val path = Path().apply { moveTo(tr.x, baseY - th); lineTo(tr.x - th * 0.32f, baseY); lineTo(tr.x + th * 0.32f, baseY); close() }
            drawPath(path, treeColor)
            drawRect(treeColor, Offset(tr.x - th * 0.04f, baseY), Size(th * 0.08f, th * 0.15f))
        }
        // Lichtschein am Boden bei Abendsonne
        if (golden > 0f && overcast < 0.5f) drawRect(Brush.verticalGradient(listOf(Color(0x00FFB070), Color(0xFFFFB070).copy(alpha = 0.18f * golden)), startY = horizon - h * 0.05f, endY = h))
    }

    private fun DrawScope.drawRain(t: Float, intensity: Float) {
        val n = (90 * intensity).toInt()
        for (layer in 0..1) {
            val near = layer == 1
            val len = if (near) h * 0.06f else h * 0.035f
            val col = Color(0xFFD8E2EE).copy(alpha = if (near) 0.42f else 0.22f)
            for (i in 0 until n / (if (near) 2 else 1)) {
                val seed = ((i * 977 + layer * 131) % 1000) / 1000f
                val speed = (if (near) 1.15f else 0.75f) + 0.3f * seed
                val x0 = w * ((i * 0.6180339f + layer * 0.3f) % 1f)
                val p = (t * speed + seed) % 1f
                val y = p * (h + len) - len
                val x = x0 - p * h * 0.12f
                drawLine(col, Offset(x, y), Offset(x - len * 0.2f, y + len), strokeWidth = if (near) 2.2f else 1.2f, cap = StrokeCap.Round)
            }
        }
        // Gischt über dem Boden
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33C8D2DD)), startY = h * 0.75f, endY = h))
    }

    private fun DrawScope.drawSnow(t: Float) {
        for (layer in 0..2) {
            val n = 45 - layer * 10
            for (i in 0 until n) {
                val seed = ((i * 613 + layer * 271) % 1000) / 1000f
                val r = (1.4f + layer * 1.6f) * (0.7f + 0.6f * seed)
                val fall = 0.05f + 0.03f * layer + 0.02f * seed
                val p = (t * fall + seed) % 1f
                val x = w * ((i * 0.6180339f + layer * 0.21f) % 1f) + sin(t * (0.6f + seed) + i).toFloat() * (6f + layer * 6f)
                val y = p * (h + 20f) - 10f
                val a = 0.55f + 0.15f * layer
                if (layer == 2) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), center = Offset(x, y), radius = r * 1.8f), r * 1.8f, Offset(x, y))
                else drawCircle(Color.White.copy(alpha = a), r, Offset(x, y))
            }
        }
    }

    private fun DrawScope.drawFog(t: Float) {
        for (i in 0 until 6) {
            val y = h * (0.35f + i * 0.1f)
            val dx = ((t / (70f + i * 13f) + i * 0.27f) % 1f) * w * 1.6f - w * 0.3f
            for (k in 0..1) {
                val cx = dx + k * w * 1.6f - w * 0.8f * k
                drawOval(Brush.radialGradient(listOf(Color(0xFFF2F4F6).copy(alpha = 0.42f), Color.Transparent), center = Offset(cx, y), radius = w * 0.6f),
                    topLeft = Offset(cx - w * 0.75f, y - h * 0.06f), size = Size(w * 1.5f, h * 0.12f))
            }
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFE9ECEF).copy(alpha = 0.55f)), startY = h * 0.3f, endY = h))
    }
}
