package de.reuschlerit.familyplaner.ui.infoscreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import de.reuschlerit.familyplaner.shared.InfoClocks
import de.reuschlerit.familyplaner.shared.InfoscreenConfig
import de.reuschlerit.familyplaner.shared.WeatherResponse
import de.reuschlerit.familyplaner.ui.home.SunTimes
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Schriftfarbe der Uhr: eigene Farbe oder passend zum Hintergrund. */
fun InfoscreenConfig.clockColor(): Color = clockFg?.let { Color(it) } ?: if (Color(clockBg).luminance() > 0.45f) Color(0xFF111827) else Color.White

/** 0.20.0: Uhr im Vollbild. [onTap] zeigt den Infoscreen für eine Minute. */
@Composable
fun FullscreenClock(cfg: InfoscreenConfig, weather: WeatherResponse?, onTap: (() -> Unit)?) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(cfg.clockSeconds) {
        while (true) {
            now = LocalDateTime.now()
            val ms = System.currentTimeMillis()
            // Ohne Sekunden genügt es, zur vollen Minute zu zeichnen (höchstens 10 s warten, falls die Uhr gestellt wird)
            delay(if (cfg.clockSeconds) 1_000 - ms % 1_000 else (60_000 - ms % 60_000).coerceAtMost(10_000))
        }
    }
    // Veraltetes Wetter (Server lange nicht erreichbar) lieber weglassen
    val sky = weather?.takeIf { cfg.clockWeather && System.currentTimeMillis() - it.fetchedAt < 3 * 3_600_000L }
        ?.let { InfoClocks.sky(it.currentCode, SunTimes.isNight(now.hour + now.minute / 60f, now.toLocalDate())) }
    Box(Modifier.fillMaxSize().background(Color(cfg.clockBg)).then(
        if (onTap != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap) else Modifier
    )) { ClockFace(cfg.clockStyle, now, cfg.clockColor(), Color(cfg.clockBg), cfg.clockSeconds, cfg.clockDate, Modifier.fillMaxSize(), sky) }
}

private val DATE = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)
private val DATE_SHORT = DateTimeFormatter.ofPattern("EE, d. MMM", Locale.GERMANY)

/** [sky]: Wetter-Icon neben dem Datum, siehe [InfoClocks.sky]; null = keins. */
@Composable
fun ClockFace(style: String, now: LocalDateTime, fg: Color, bg: Color, seconds: Boolean, date: Boolean, modifier: Modifier = Modifier, sky: String? = null) {
    val tm = rememberTextMeasurer(cacheSize = 80)
    Canvas(modifier) {
        val stripH = if (sky != null) size.height * 0.16f else if (date) size.height * 0.13f else 0f
        // Jede Minute ein wenig versetzt, damit sich auf Dauer nichts einbrennt
        val shift = Offset(((now.minute * 7) % 5 - 2) * size.width * 0.004f, ((now.minute * 3) % 5 - 2) * size.height * 0.004f)
        FacePainter(this, tm, now, fg, bg, seconds, Size(size.width, size.height - stripH), shift).run {
            paint(style)
            if (stripH > 0f) {
                // „Zweigeteilt“: quer steht das Datum in der linken Hälfte, hochkant auf der farbigen unteren
                val half = style == "SPLIT" && size.width > size.height
                val onColor = style == "SPLIT" && !half
                val c = if (onColor) bg else fg.copy(alpha = 0.8f)
                val x = size.width * (if (half) 0.25f else 0.5f); val y = size.height - stripH * 0.6f
                val maxW = size.width * (if (half) 0.42f else 0.9f)
                val icon = if (sky != null) min(stripH * 0.8f, maxW * 0.2f) else 0f
                val quiet = style == "ICE" || style == "LED"
                val t = when { !date -> ""; style == "LED" -> now.format(DATE_SHORT).replace(".,", ",").removeSuffix(".").uppercase(Locale.GERMANY); quiet -> now.format(DATE).uppercase(Locale.GERMANY); else -> now.format(DATE) }
                val px = size.height * (if (quiet) 0.045f else 0.065f)
                val gap = if (date) icon * 0.35f else 0f
                val family = if (style == "LED") FontFamily.Monospace else FontFamily.SansSerif
                val tw = if (date) min(textWidth(t, px, family), maxW - icon - gap) else 0f
                val left = x - (icon + gap + tw) / 2
                if (sky != null) weather(sky, left + icon / 2, y, icon, c, if (onColor) fg else bg)
                if (date) text(t, left + icon + gap + tw / 2, y, px, maxW - icon - gap, if (quiet) c.copy(alpha = 0.6f) else c, family = family)
            }
        }
    }
}

private class FacePainter(
    private val d: DrawScope, private val tm: TextMeasurer, now: LocalDateTime,
    private val fg: Color, private val bg: Color, private val sec: Boolean, area: Size, private val shift: Offset,
) {
    private val h = now.hour; private val m = now.minute; private val s = now.second
    private val w = area.width; private val ht = area.height
    private val cx = w / 2; private val cy = ht / 2 + ht * 0.02f
    private val r = min(w, ht) * 0.45f
    private val hh = "%02d".format(h); private val mm = "%02d".format(m); private val ss = "%02d".format(s)
    private val hm = "$hh:$mm"; private val full = if (sec) "$hm:$ss" else hm
    private val red = Color(0xFFE53935)
    private fun soft(a: Float) = fg.copy(alpha = fg.alpha * a)

    /** Text mit Mittelpunkt ([x], [y]), Schriftgröße in Pixeln; wird verkleinert, wenn er breiter als [maxW] ist. */
    fun text(t: String, x: Float, y: Float, px: Float, maxW: Float = Float.MAX_VALUE, color: Color = fg, weight: FontWeight = FontWeight.Normal,
             family: FontFamily = FontFamily.SansSerif, shadow: Shadow? = null) = with(d) {
        if (px < 1f) return@with
        if (px > 450f && shadow == null) return@with d.drawPath(glyphs(t, x, y, px, maxW, weight, family), color)
        fun lay(p: Float) = tm.measure(t, TextStyle(color = color, fontSize = p.toSp(), fontWeight = weight, fontFamily = family, shadow = shadow), softWrap = false, maxLines = 1)
        var l = lay(px)
        if (l.size.width > maxW) l = lay(px * maxW / l.size.width)
        drawText(l, topLeft = Offset(x - l.size.width / 2f, y - l.size.height / 2f) + shift)
    }

    /**
     * Große Ziffern als Umriss: Android bis 8.1 zeichnet Buchstaben ab etwa 550 Pixeln Höhe gar nicht
     * („Font size too large to fit in cache“) – auf Bilderrahmen fehlte dann die Uhrzeit.
     */
    private fun glyphs(t: String, x: Float, y: Float, px: Float, maxW: Float, weight: FontWeight, family: FontFamily = FontFamily.SansSerif): Path {
        val p = paintOf(weight, family)
        p.textSize = px
        val width = p.measureText(t)
        if (width > maxW) p.textSize = px * maxW / width
        val path = android.graphics.Path()
        val fm = p.fontMetrics
        p.getTextPath(t, 0, t.length, x - p.measureText(t) / 2 + shift.x, y - (fm.ascent + fm.descent) / 2 + shift.y, path)
        return path.asComposePath()
    }

    fun textWidth(t: String, px: Float, family: FontFamily = FontFamily.SansSerif, weight: FontWeight = FontWeight.Normal) =
        paintOf(weight, family).run { textSize = px; measureText(t) }

    private fun paintOf(weight: FontWeight, family: FontFamily): android.graphics.Paint {
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val bold = if (weight.weight >= 600) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
        p.typeface = when {
            family == FontFamily.Serif -> android.graphics.Typeface.create("serif", bold)
            family == FontFamily.Monospace -> android.graphics.Typeface.create("monospace", bold)
            weight.weight >= 900 -> android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)
            weight.weight >= 600 -> android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            weight.weight >= 500 -> android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            weight.weight >= 400 -> android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            weight.weight >= 300 -> android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            else -> android.graphics.Typeface.create("sans-serif-thin", android.graphics.Typeface.NORMAL)
        }
        return p
    }

    private fun line(a: Offset, b: Offset, width: Float, color: Color, cap: StrokeCap = StrokeCap.Round) = d.drawLine(color, a + shift, b + shift, width, cap)
    private fun circle(c: Offset, radius: Float, color: Color, stroke: Float? = null) =
        d.drawCircle(color, radius, c + shift, style = if (stroke == null) androidx.compose.ui.graphics.drawscope.Fill else Stroke(stroke))
    private fun rect(x: Float, y: Float, rw: Float, rh: Float, corner: Float, color: Color) =
        d.drawRoundRect(color, Offset(x, y) + shift, Size(rw, rh), CornerRadius(corner))
    /** Punkt auf einem Kreis um die Mitte; [turn] 0..1, oben beginnend im Uhrzeigersinn. */
    private fun at(turn: Float, radius: Float): Offset {
        val a = turn * 2 * PI - PI / 2
        return Offset(cx + (cos(a) * radius).toFloat(), cy + (sin(a) * radius).toFloat())
    }
    private val hTurn = (h % 12 + m / 60f) / 12f
    private val mTurn = (m + if (sec) s / 60f else 0f) / 60f
    private val sTurn = s / 60f

    fun paint(style: String) = when (style) {
        "BOLD" -> bold()
        "THIN" -> thin()
        "SEGMENT" -> segment()
        "FLIP" -> flip()
        "DOTS" -> dots()
        "NEON" -> neon()
        "BINARY" -> binary()
        "WORDS" -> words()
        "TEXT" -> sentence()
        "SPLIT" -> split()
        "CLASSIC" -> { ticks(false); numerals((1..12).map { "$it" }); hands(r * 0.035f) }
        "MINIMAL" -> hands(r * 0.05f)
        "STATION" -> station()
        "ROMAN" -> { circle(Offset(cx, cy), r, soft(0.7f), r * 0.02f); numerals(ROMAN, FontFamily.Serif); hands(r * 0.03f) }
        "LUME" -> lume()
        "COLOR" -> color()
        "RINGS" -> rings()
        "BARS" -> bars()
        "ORBIT" -> orbit()
        "SERIF" -> text(full, cx, cy, ht * 0.62f, w * 0.86f, family = FontFamily.Serif)
        "MONO" -> text(full, cx, cy, ht * 0.55f, w * 0.88f, weight = FontWeight.Bold, family = FontFamily.Monospace)
        "CONTOUR" -> d.drawPath(big(), fg, style = Stroke(min(w * 0.006f, ht * 0.012f), join = StrokeJoin.Round))
        "STACK" -> stack()
        "STRIPES" -> stripes()
        "GRADIENT" -> d.drawPath(big(), Brush.linearGradient(listOf(fg, Color(0xFFEC407A), Color(0xFF7E57C2)), Offset(w * 0.1f, cy - ht * 0.2f), Offset(w * 0.9f, cy + ht * 0.2f)))
        "RETRO" -> { val o = big().getBounds().height * 0.05f; d.drawPath(big(o * 2), Color(0xFF26A69A)); d.drawPath(big(o), Color(0xFFFF7043)); d.drawPath(big(), fg) }
        "PIXEL" -> pixel()
        "SQUARE" -> square()
        "DOTRING" -> dotRing()
        "SECTOR" -> sector()
        "ONEHAND" -> oneHand()
        "SUN" -> sunMoon()
        "SAND" -> sandglass()
        "WATER" -> water()
        "ICE" -> ice()
        "LED" -> led()
        else -> text(full, cx, cy, ht * 0.6f, w * 0.9f, weight = FontWeight.SemiBold)
    }

    private fun bold() {
        if (w > ht) {
            text(hh, w * 0.27f, cy, ht * 1.0f, w * 0.46f, weight = FontWeight.Black)
            text(mm, w * 0.73f, cy, ht * 1.0f, w * 0.46f, soft(0.55f), FontWeight.Black)
        } else {
            text(hh, cx, ht * 0.28f, ht * 0.5f, w * 0.9f, weight = FontWeight.Black)
            text(mm, cx, ht * 0.72f, ht * 0.5f, w * 0.9f, soft(0.55f), FontWeight.Black)
        }
        if (sec) text(ss, cx, ht * 0.96f, ht * 0.07f, color = soft(0.7f))
    }

    private fun thin() {
        text(full, cx, cy, ht * 0.6f, w * 0.85f, weight = FontWeight.Thin)
        val y = min(ht * 0.88f, cy + w * 0.2f); val lw = w * 0.4f
        line(Offset(cx - lw / 2, y), Offset(cx + lw / 2, y), ht * 0.004f, soft(0.25f))
        val part = if (sec) s / 60f else m / 60f
        if (part > 0) line(Offset(cx - lw / 2, y), Offset(cx - lw / 2 + lw * part, y), ht * 0.008f, fg)
    }

    private fun segment() {
        val units = segmentUnits(full)
        val dw = min(w * 0.9f / units, ht * 0.75f / 1.8f)
        segments(full, cx - dw * units / 2, cy - dw * 0.9f, dw, fg)
    }

    /** Breite von [t] in Ziffernbreiten. */
    private fun segmentUnits(t: String) = t.sumOf { if (it == ':') 0.4 else 1.0 }.toFloat() + (t.length - 1) * 0.22f

    /** Sieben-Segment-Ziffern ab links oben ([x0], [y]), eine Ziffer ist [dw] breit und 1,8-mal so hoch. */
    private fun segments(t: String, x0: Float, y: Float, dw: Float, color: Color) {
        val dh = dw * 1.8f; val th = dw * 0.17f; var x = x0
        t.forEach { c ->
            if (c == ':') { for (k in listOf(0.32f, 0.68f)) circle(Offset(x + dw * 0.2f, y + dh * k), th * 0.6f, color); x += dw * 0.62f }
            else {
                val on = SEGMENTS[c - '0']; val g = th * 0.62f
                fun seg(i: Int, a: Offset, b: Offset) { if (on[i] == '1') line(a, b, th, color) }
                val l = x + th / 2; val rr = x + dw - th / 2; val top = y + th / 2; val mid = y + dh / 2; val bot = y + dh - th / 2
                seg(0, Offset(l + g, top), Offset(rr - g, top)); seg(1, Offset(rr, top + g), Offset(rr, mid - g)); seg(2, Offset(rr, mid + g), Offset(rr, bot - g))
                seg(3, Offset(l + g, bot), Offset(rr - g, bot)); seg(4, Offset(l, mid + g), Offset(l, bot - g)); seg(5, Offset(l, top + g), Offset(l, mid - g))
                seg(6, Offset(l + g, mid), Offset(rr - g, mid))
                x += dw * 1.22f
            }
        }
    }

    private fun flip() {
        val parts = if (sec) listOf(hh, mm, ss) else listOf(hh, mm)
        val n = parts.size; val gap = w * 0.03f
        val cw = min((w * 0.9f - gap * (n - 1)) / n, ht * 0.8f); val ch = cw * 0.9f
        var x = cx - (cw * n + gap * (n - 1)) / 2
        parts.forEach { p ->
            rect(x, cy - ch / 2, cw, ch, cw * 0.08f, soft(0.16f)); rect(x, cy, cw, ch / 2, cw * 0.08f, soft(0.05f))
            text(p, x + cw / 2, cy, ch * 0.78f, cw * 0.88f, weight = FontWeight.Bold)
            line(Offset(x, cy), Offset(x + cw, cy), ch * 0.02f, bg, StrokeCap.Butt)
            x += cw + gap
        }
    }

    /** Breite von [t] in Punkten der Punktmatrix. */
    private fun matrixCols(t: String) = t.length * 6 - t.count { it == ':' } * 4 - 1

    private fun dots() {
        val cols = matrixCols(full); val cell = min(w * 0.92f / cols, ht * 0.75f / 7)
        matrix(full, cx - cell * cols / 2, cell, fg)
    }

    private fun matrix(t: String, x0: Float, cell: Float, colon: Color, plainZero: Boolean = false) {
        var x = x0; val y = cy - cell * 3.5f
        t.forEach { c ->
            if (c == ':') { for (row in listOf(2, 4)) circle(Offset(x + cell / 2, y + cell * (row + 0.5f)), cell * 0.4f, colon); x += cell * 2 }
            else {
                (if (c == '0' && plainZero) ZERO else MATRIX[c - '0']).forEachIndexed { row, bits ->
                    bits.forEachIndexed { col, b -> if (b == '1') circle(Offset(x + cell * (col + 0.5f), y + cell * (row + 0.5f)), cell * 0.4f, fg) }
                }
                x += cell * 6
            }
        }
    }

    private fun neon() {
        val px = min(ht * 0.55f, 600f) // Leuchten geht nur mit echter Schrift, siehe glyphs()
        for (blur in listOf(0.12f, 0.05f)) text(full, cx, cy, px, w * 0.82f, soft(0.55f), FontWeight.Light, shadow = Shadow(fg, blurRadius = min(ht, w * 0.4f) * blur))
        text(full, cx, cy, px, w * 0.82f, if (bg.luminance() > 0.45f) fg else androidx.compose.ui.graphics.lerp(fg, Color.White, 0.65f), FontWeight.Light)
    }

    private fun binary() {
        val digits = (hh + mm + if (sec) ss else "").map { it - '0' }
        val n = digits.size; val step = min(w * 0.9f / n, ht * 0.9f / 5f); val x0 = cx - step * (n - 1) / 2; val y0 = cy - step * 2
        digits.forEachIndexed { i, v ->
            for (b in 0..3) {
                val c = Offset(x0 + step * i, y0 + step * b)
                if (v shr (3 - b) and 1 == 1) circle(c, step * 0.36f, fg)
            }
            text("$v", x0 + step * i, y0 + step * 4, step * 0.45f, color = soft(0.7f))
        }
    }

    private fun words() {
        val rows = InfoClocks.GRID.size; val ch = ht * (if (sec) 0.87f else 0.94f) / rows; val cw = min(w * 0.92f / 10, ch * 1.2f)
        val lit = InfoClocks.words(h, m)
        InfoClocks.GRID.forEachIndexed { row, letters ->
            letters.forEachIndexed { col, c ->
                if (lit.none { it.row == row && col in it.start until it.start + it.length }) return@forEachIndexed
                text("$c", cx + cw * (col - 4.5f), ht * 0.03f + ch * (row + 0.5f), min(ch, cw) * 0.72f, weight = FontWeight.Bold)
            }
        }
        if (sec) text(ss, cx, ht * 0.945f, min(ch, cw) * 0.8f, color = soft(0.7f))
    }

    private fun sentence() {
        // „Es ist / Viertel nach / sieben“: untereinander, das letzte Wort groß
        val words = InfoClocks.phrase(h, m).split(' ')
        val hour = if (words.last() == "Uhr") words.takeLast(2) else words.takeLast(1)
        val middle = words.drop(2).dropLast(hour.size)
        val lines = listOfNotNull(words.take(2).joinToString(" ") to 0.6f, middle.takeIf { it.isNotEmpty() }?.joinToString(" ")?.let { it to 1f }, hour.joinToString(" ") to 1.25f)
        val unit = ht * (if (sec) 0.72f else 0.8f) / lines.sumOf { it.second.toDouble() }.toFloat()
        var y = ht * 0.1f
        lines.forEachIndexed { i, (t, k) -> text(t, cx, y + unit * k / 2, unit * k * 0.72f, w * 0.9f, if (i == 0) soft(0.6f) else fg, if (i == lines.lastIndex) FontWeight.Bold else FontWeight.Light); y += unit * k }
        if (sec) text(ss, cx, ht * 0.9f, ht * 0.09f, color = soft(0.7f))
    }

    private fun split() {
        if (w > ht) {
            d.drawRect(fg, Offset(w / 2, 0f), Size(w / 2, d.size.height))
            text(hh, w * 0.25f, cy, ht * 0.75f, w * 0.42f, weight = FontWeight.Bold)
            text(mm, w * 0.75f, cy, ht * 0.75f, w * 0.42f, bg, FontWeight.Bold)
            if (sec) text(ss, w * 0.75f, d.size.height * 0.92f, ht * 0.09f, color = bg)
        } else {
            d.drawRect(fg, Offset(0f, d.size.height / 2), Size(w, d.size.height / 2))
            text(hh, cx, d.size.height * 0.25f, ht * 0.42f, w * 0.85f, weight = FontWeight.Bold)
            text(mm, cx, d.size.height * (if (sec) 0.67f else 0.7f), ht * (if (sec) 0.36f else 0.42f), w * 0.85f, bg, FontWeight.Bold)
            if (sec) text(ss, cx, d.size.height * 0.82f, ht * 0.05f, color = bg)
        }
    }

    // ---- Zeigeruhren ----

    private fun ticks(bars: Boolean) {
        for (i in 0 until 60) {
            val big = i % 5 == 0
            val len = if (big) (if (bars) 0.24f else 0.08f) else (if (bars) 0.07f else 0.035f)
            line(at(i / 60f, r * (1 - len)), at(i / 60f, r), r * (if (big) (if (bars) 0.07f else 0.025f) else (if (bars) 0.025f else 0.01f)), if (big) fg else soft(0.6f), StrokeCap.Butt)
        }
    }

    private fun numerals(labels: List<String>, family: FontFamily = FontFamily.SansSerif, colors: List<Color>? = null) =
        labels.forEachIndexed { i, t -> val p = at((i + 1) / 12f, r * 0.78f); text(t, p.x, p.y, r * 0.2f, color = colors?.get(i) ?: fg, weight = FontWeight.Medium, family = family) }

    private fun hands(width: Float, hour: Color = fg, minute: Color = fg, second: Color = red) {
        line(at(hTurn + 0.5f, r * 0.08f), at(hTurn, r * 0.5f), width * 1.7f, hour)
        line(at(mTurn + 0.5f, r * 0.1f), at(mTurn, r * 0.82f), width, minute)
        if (sec) line(at(sTurn + 0.5f, r * 0.16f), at(sTurn, r * 0.88f), width * 0.4f, second)
        circle(Offset(cx, cy), width * 1.5f, if (sec) second else hour)
    }

    private fun station() {
        circle(Offset(cx, cy), r * 1.06f, soft(0.5f), r * 0.03f); ticks(true)
        line(at(hTurn + 0.5f, r * 0.2f), at(hTurn, r * 0.6f), r * 0.12f, fg, StrokeCap.Butt)
        line(at(mTurn + 0.5f, r * 0.2f), at(mTurn, r * 0.92f), r * 0.09f, fg, StrokeCap.Butt)
        if (sec) line(at(sTurn + 0.5f, r * 0.24f), at(sTurn, r * 0.7f), r * 0.03f, red, StrokeCap.Butt)
    }

    private fun lume() {
        val glow = if (bg.luminance() > 0.45f) fg else androidx.compose.ui.graphics.lerp(fg, Color(0xFF9CFFB0), 0.7f)
        for (i in 0 until 12) at(i / 12f, r * 0.92f).let { p -> circle(p, r * 0.085f, glow.copy(alpha = 0.18f)); circle(p, r * (if (i % 3 == 0) 0.055f else 0.035f), glow) }
        line(at(0f, 0f), at(hTurn, r * 0.5f), r * 0.16f, glow.copy(alpha = 0.18f)); line(at(0f, 0f), at(mTurn, r * 0.78f), r * 0.13f, glow.copy(alpha = 0.18f))
        hands(r * 0.045f, glow, glow, glow.copy(alpha = 0.7f))
    }

    private fun color() {
        val cols = (0 until 12).map { if (bg.luminance() > 0.45f) Color.hsv(it * 30f, 0.8f, 0.7f) else Color.hsv(it * 30f, 0.5f, 1f) }
        circle(Offset(cx, cy), r * 1.02f, soft(0.12f))
        for (i in 0 until 60) circle(at(i / 60f, r * 0.96f), r * (if (i % 5 == 0) 0.022f else 0.01f), if (i % 5 == 0) cols[(i / 5 + 11) % 12] else soft(0.5f))
        numerals((1..12).map { "$it" }, colors = cols)
        hands(r * 0.05f, Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFFFFB300))
    }

    // ---- Abstrakt ----

    private fun rings() {
        val t = r * 0.11f
        fun ring(i: Int, part: Float, alpha: Float) {
            val rad = r - i * t * 1.5f - t / 2; val tl = Offset(cx - rad, cy - rad) + shift; val sz = Size(rad * 2, rad * 2)
            d.drawArc(soft(0.12f), 0f, 360f, false, tl, sz, style = Stroke(t))
            if (part > 0f) d.drawArc(soft(alpha), -90f, 360f * part, false, tl, sz, style = Stroke(t, cap = StrokeCap.Round))
        }
        ring(0, (h % 12 + m / 60f) / 12f, 1f); ring(1, mTurn, 0.75f); if (sec) ring(2, sTurn, 0.5f)
        text(hm, cx, cy, r * 0.36f, r * (if (sec) 0.95f else 1.2f), weight = FontWeight.SemiBold)
    }

    private fun bars() {
        val rows = listOfNotNull(Triple(hh, (h + m / 60f) / 24f, "Std"), Triple(mm, m / 60f, "Min"), if (sec) Triple(ss, s / 60f, "Sek") else null)
        val bh = ht * 0.9f / rows.size; val x = w * 0.05f; val label = min(w * 0.22f, bh * 1.2f)
        rows.forEachIndexed { i, (t, part, unit) ->
            val y = ht * 0.05f + bh * i; val bw = w * 0.9f - label
            rect(x + label, y + bh * 0.2f, bw, bh * 0.6f, bh * 0.12f, soft(0.12f))
            if (part > 0f) rect(x + label, y + bh * 0.2f, bw * part, bh * 0.6f, bh * 0.12f, soft(1f - i * 0.22f))
            text(t, x + label * 0.45f, y + bh * 0.44f, bh * 0.5f, label * 0.8f, weight = FontWeight.Bold)
            text(unit, x + label * 0.45f, y + bh * 0.76f, bh * 0.13f, label * 0.8f, soft(0.6f))
        }
    }

    // ---- 0.20.1 ----

    /** Uhrzeit groß und fett als Umriss, um [o] verschoben. */
    private fun big(o: Float = 0f) = glyphs(full, cx + o, cy + o, ht * 0.62f, w * 0.88f, FontWeight.Black)

    private fun stack() {
        text(hh, cx, ht * 0.28f, ht * 0.55f, w * 0.8f, weight = FontWeight.Black)
        text(mm, cx, ht * 0.74f, ht * 0.55f, w * 0.8f, weight = FontWeight.Thin)
        if (sec) { if (w > ht) text(ss, cx + ht * 0.45f, ht * 0.74f, ht * 0.1f) else text(ss, cx, ht * 0.97f, ht * 0.04f) }
    }

    private fun stripes() {
        val p = big(); val b = p.getBounds()
        d.drawPath(p, fg)
        // Streifen in der Hintergrundfarbe, nach unten breiter
        val n = 9; val step = b.height / n
        for (i in 0 until n) d.drawRect(bg, Offset(b.left - 1, b.top + step * (i + 0.6f)), Size(b.width + 2, step * (0.12f + 0.4f * i / n)))
    }

    private fun pixel() {
        val cols = matrixCols(full)
        val cell = min(w * 0.92f / cols, ht * 0.75f / 7); var x = cx - cell * cols / 2; val y = cy - cell * 3.5f
        full.forEach { c ->
            if (c == ':') { for (row in listOf(2, 4)) rect(x, y + cell * row, cell, cell, 0f, fg); x += cell * 2 }
            else {
                // Zusammenhängende Kästchen als ein Rechteck, damit keine Fugen entstehen
                MATRIX[c - '0'].forEachIndexed { row, bits ->
                    Regex("1+").findAll(bits).forEach { rect(x + cell * it.range.first, y + cell * row, cell * it.value.length, cell * 1.02f, 0f, fg) }
                }
                x += cell * 6
            }
        }
    }

    /** Wie [at], aber auf dem Rand eines Quadrats. */
    private fun atSquare(turn: Float, half: Float): Offset {
        val a = turn * 2 * PI - PI / 2; val k = half / maxOf(kotlin.math.abs(cos(a)), kotlin.math.abs(sin(a)))
        return Offset(cx + (cos(a) * k).toFloat(), cy + (sin(a) * k).toFloat())
    }

    private fun square() {
        for (i in 0 until 60) { val b = i % 5 == 0; line(atSquare(i / 60f, r * (if (b) 0.88f else 0.95f)), atSquare(i / 60f, r), r * (if (b) 0.03f else 0.012f), if (b) fg else soft(0.6f), StrokeCap.Butt) }
        listOf("12" to 0f, "3" to 0.25f, "6" to 0.5f, "9" to 0.75f).forEach { (t, turn) -> val p = at(turn, r * 0.7f); text(t, p.x, p.y, r * 0.26f, weight = FontWeight.Bold) }
        hands(r * 0.04f)
    }

    private fun dotRing() {
        for (i in 0..m) circle(at(i / 60f, r * 0.94f), r * (if (i % 5 == 0) 0.045f else 0.026f), fg)
        if (sec) circle(at(sTurn, r * 0.8f), r * 0.03f, red)
        text(hm, cx, cy, r * 0.5f, r * 1.35f, weight = FontWeight.SemiBold)
    }

    private fun sector() {
        fun pie(rad: Float, turn: Float, c: Color) = d.drawArc(c, -90f, 360f * turn, true, Offset(cx - rad, cy - rad) + shift, Size(rad * 2, rad * 2))
        pie(r * 0.74f, mTurn, Color(0xFF42A5F5)); pie(r * 0.46f, hTurn, Color(0xFFFF7043))
        for (i in 1..12) { val p = at(i / 12f, r * 0.88f); text("$i", p.x, p.y, r * 0.16f, weight = FontWeight.Medium) }
        if (sec) circle(at(sTurn, r * 0.74f), r * 0.03f, fg)
    }

    /** Nur ein Zeiger: ein Teilstrich sind 10 Minuten. */
    private fun oneHand() {
        for (i in 0 until 72) { val b = i % 6 == 0; line(at(i / 72f, r * (if (b) 0.88f else if (i % 3 == 0) 0.92f else 0.95f)), at(i / 72f, r), r * (if (b) 0.022f else 0.01f), if (b) fg else soft(0.65f), StrokeCap.Butt) }
        numerals((1..12).map { "$it" })
        line(at(hTurn + 0.5f, r * 0.15f), at(hTurn, r * 0.96f), r * 0.028f, red); circle(Offset(cx, cy), r * 0.06f, red)
        if (sec) circle(at(sTurn, r * 1.05f), r * 0.035f, BLUE)
    }

    /** Sonne von 6 bis 18 Uhr, sonst der Mond auf seinem Weg über den Horizont. */
    private fun sunMoon() {
        val rad = min(w * 0.4f, ht * 0.5f); val y0 = ht * 0.62f; val t = h + m / 60f; val day = t >= 6 && t < 18
        val part = (if (day) t - 6 else (t + 6) % 24) / 12f
        fun on(p: Float) = Offset(cx - (cos(p * PI) * rad).toFloat(), y0 - (sin(p * PI) * rad).toFloat())
        for (i in 1..23) circle(on(i / 24f), rad * 0.008f, soft(0.5f))
        val c = on(part); val size = rad * 0.14f
        if (day) {
            circle(c, size, Color(0xFFFFB300))
            for (i in 0 until 12) { val a = i * PI / 6; val v = Offset(cos(a).toFloat(), sin(a).toFloat()); line(c + v * (size * 1.25f), c + v * (size * 1.6f), size * 0.14f, Color(0xFFFFB300)) }
        } else { circle(c, size * 1.1f, if (bg.luminance() > 0.45f) Color(0xFF5C6BC0) else Color(0xFFFFF3C4)); circle(c + Offset(size * 0.5f, -size * 0.3f), size * 0.95f, bg) }
        // Unterhalb des Horizonts verdeckt
        d.drawRect(bg, Offset(0f, y0) + shift, Size(w, ht * 0.2f))
        line(Offset(cx - rad * 1.25f, y0), Offset(cx + rad * 1.25f, y0), ht * 0.008f, fg)
        text(full, cx, ht * 0.82f, ht * 0.3f, w * 0.8f, weight = FontWeight.SemiBold)
    }

    /** Oben die restlichen, unten die vergangenen Minuten dieser Stunde. */
    private fun sandglass() {
        val gh = ht * 0.33f; val gw = min(ht * 0.24f, w * 0.35f); val y0 = ht * 0.38f; val sand = Color(0xFFFFB74D)
        val done = m / 60f; val up = kotlin.math.sqrt(1 - done); val low = kotlin.math.sqrt(1 - done)
        fun poly(c: Color, style: androidx.compose.ui.graphics.drawscope.DrawStyle, p: List<Offset>) =
            d.drawPath(Path().apply { p.forEachIndexed { i, o -> val q = o + shift; if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }, c, style = style)
        val fill = androidx.compose.ui.graphics.drawscope.Fill
        poly(sand, fill, listOf(Offset(cx, y0), Offset(cx - gw * up, y0 - gh * up), Offset(cx + gw * up, y0 - gh * up)))
        if (done > 0f) {
            poly(sand, fill, listOf(Offset(cx - gw, y0 + gh), Offset(cx + gw, y0 + gh), Offset(cx + gw * low, y0 + gh * low), Offset(cx - gw * low, y0 + gh * low)))
            line(Offset(cx, y0), Offset(cx, y0 + gh * low), gw * 0.03f, sand)
        }
        val st = Stroke(ht * 0.014f, join = StrokeJoin.Round)
        poly(fg, st, listOf(Offset(cx, y0), Offset(cx - gw, y0 - gh), Offset(cx + gw, y0 - gh))); poly(fg, st, listOf(Offset(cx, y0), Offset(cx - gw, y0 + gh), Offset(cx + gw, y0 + gh)))
        text(full, cx, ht * 0.87f, ht * 0.22f, w * 0.8f, weight = FontWeight.SemiBold)
    }

    /** Das Wasser steigt im Lauf der Stunde bis zum oberen Rand. */
    private fun water() {
        val full0 = d.size.height; val y = full0 * (1 - (m + if (sec) s / 60f else 0f) / 60f * 0.92f); val amp = ht * 0.015f
        val p = Path().apply {
            moveTo(0f, full0); lineTo(0f, y)
            for (i in 0..60) lineTo(w * i / 60f, y + (sin(i / 60f * 6 * PI + s * 0.7) * amp).toFloat())
            lineTo(w, full0); close()
        }
        d.drawPath(p, if (bg.luminance() > 0.45f) Color(0xFF90CAF9) else Color(0xFF1565C0))
        text(full, cx, cy, ht * 0.6f, w * 0.86f, weight = FontWeight.Bold)
    }

    // ---- 0.20.2 ----

    /** Feine leuchtende Ziffern, Doppelpunkt und Sekunden in Hellblau. */
    private fun ice() {
        val light = bg.luminance() > 0.45f
        val blue = if (light) Color(0xFF0277BD) else Color(0xFF4FC3F7)
        val thin = FontWeight.Thin
        val unit = textWidth(hm, 100f, weight = thin) / 100f; val secW = textWidth("00", 100f, weight = thin) / 100f * 0.32f + 0.08f
        val px = min(ht * 0.72f, w * 0.88f / (unit + if (sec) secW else 0f))
        fun part(t: String, x: Float, y: Float, size: Float, c: Color) {
            val p = glyphs(t, x, y, size, Float.MAX_VALUE, thin)
            if (!light) for (k in 1..14) d.drawPath(p, blue.copy(alpha = 0.022f), style = Stroke(size * 0.009f * k, join = StrokeJoin.Round))
            d.drawPath(p, c); d.drawPath(p, c, style = Stroke(size * 0.004f, join = StrokeJoin.Round))
        }
        val two = textWidth(hh, px, weight = thin); val colon = textWidth(":", px, weight = thin)
        var x = cx - px * (unit + if (sec) secW else 0f) / 2
        part(hh, x + two / 2, cy, px, fg); x += two
        part(":", x + colon / 2, cy, px, blue); x += colon
        part(mm, x + two / 2, cy, px, fg); x += two
        // Sekunden unten bündig mit den großen Ziffern (Ziffernhöhe etwa 0,71 der Schriftgröße)
        if (sec) part(ss, x + px * (0.08f + secW) / 2, cy + digitDrop(px) - digitDrop(px * 0.32f), px * 0.32f, blue)
    }

    /** Abstand von der Mitte einer Textzeile bis zur Grundlinie. */
    private fun digitDrop(px: Float) = paintOf(FontWeight.Thin, FontFamily.SansSerif).run { textSize = px; -(fontMetrics.ascent + fontMetrics.descent) / 2 }

    /** Punktmatrix mit rotem Doppelpunkt, rechts unten kleine rote Sekunden. */
    private fun led() {
        val c = Color(0xFFE53935); val cols = matrixCols(hm); val extra = if (sec) 4.1f else 0f
        val cell = min(w * 0.92f / (cols + extra), ht * 0.75f / 7); val x = cx - cell * (cols + extra) / 2
        matrix(hm, x, cell, c, plainZero = true)
        if (sec) { val dw = cell * 1.4f; segments(ss, x + cell * (cols + 1), cy + cell * 3.4f - dw * 1.8f, dw, c) }
    }

    // ---- Wetter ----

    /** Wetter-Icon mit Mittelpunkt ([x], [y]) und Kantenlänge [size]; [c] Farbe der Wolke, [under] Farbe dahinter. */
    fun weather(kind: String, x: Float, y: Float, size: Float, c: Color, under: Color) {
        val yellow = Color(0xFFFFB300); val u = size / 10
        fun p(dx: Float, dy: Float) = Offset(x + dx * u, y + dy * u)
        fun sun(o: Offset, rad: Float) {
            circle(o, rad, yellow)
            for (i in 0 until 8) { val a = i * PI / 4; val v = Offset(cos(a).toFloat(), sin(a).toFloat()); line(o + v * (rad * 1.4f), o + v * (rad * 1.85f), rad * 0.24f, yellow) }
        }
        fun moon(o: Offset, rad: Float) {
            val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(o + shift, rad)) }
            val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(o + shift + Offset(rad * 0.55f, -rad * 0.35f), rad * 0.9f)) }
            d.drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, cut), if (under.luminance() > 0.45f) Color(0xFF5C6BC0) else Color(0xFFFFF3C4))
        }
        // Als ein Umriss, damit sich halbdurchsichtige Teile nicht überlagern
        fun cloud(dy: Float, k: Float = 1f, dx: Float = 0f) {
            fun oval(ox: Float, oy: Float, rad: Float) = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p(dx + ox * k, dy + oy * k) + shift, rad * k * u)) }
            val a = p(dx - 2.9f * k, dy) + shift; val b = p(dx + 2.9f * k, dy + 2f * k) + shift
            var path = Path().apply { addRect(androidx.compose.ui.geometry.Rect(a, b)) }
            for (o in listOf(oval(-2.9f, 0.4f, 1.6f), oval(2.8f, 0.2f, 1.8f), oval(-0.3f, -1.1f, 2.6f))) path = Path.combine(androidx.compose.ui.graphics.PathOperation.Union, path, o)
            d.drawPath(path, under, style = Stroke(u * 0.9f)); d.drawPath(path, androidx.compose.ui.graphics.lerp(under, c.copy(alpha = 1f), 0.85f))
        }
        when (kind) {
            "SUN" -> sun(p(0f, 0f), 2.6f * u)
            "MOON" -> moon(p(0f, 0f), 3.8f * u)
            "SUNCLOUD" -> { sun(p(1.8f, -2f), 1.8f * u); cloud(1.6f, 0.95f, -0.6f) }
            "MOONCLOUD" -> { moon(p(2f, -2f), 2.6f * u); cloud(1.6f, 0.95f, -0.6f) }
            "FOG" -> listOf(-3f to 3f, -1f to 4.2f, 1f to 3.4f, 3f to 4f).forEach { (dy, l) -> line(p(-l, dy), p(l, dy), u * 0.8f, c) }
            "RAIN" -> { cloud(-1.2f); for (i in -1..1) line(p(i * 2.2f + 0.4f, 2.2f), p(i * 2.2f - 0.5f, 4.4f), u * 0.7f, BLUE) }
            "SNOW" -> { cloud(-1.2f); for (i in -1..1) circle(p(i * 2.2f, if (i == 0) 4.2f else 2.9f), u * 0.65f, if (under.luminance() > 0.45f) BLUE else Color(0xFFB3E5FC)) }
            "STORM" -> {
                cloud(-1.2f)
                val z = listOf(p(0.7f, 0.6f), p(-1.5f, 3.2f), p(-0.1f, 3.2f), p(-0.8f, 5f), p(1.6f, 2.3f), p(0.2f, 2.3f))
                d.drawPath(Path().apply { z.forEachIndexed { i, o -> val q = o + shift; if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }, yellow)
            }
            else -> cloud(0f, 1.15f)
        }
    }

    private fun orbit() {
        circle(Offset(cx, cy), r * 0.16f, Color(0xFFFFB300)); circle(Offset(cx, cy), r * 0.22f, Color(0x33FFB300))
        fun planet(rad: Float, turn: Float, size: Float, c: Color, t: String) {
            circle(Offset(cx, cy), rad, soft(0.22f), r * 0.008f)
            val p = at(turn, rad); circle(p, size, c); text(t, p.x, p.y, size * 1.1f, size * 1.6f, Color.White, FontWeight.Bold)
        }
        planet(r * 0.46f, hTurn, r * 0.13f, Color(0xFFD84315), hh)
        planet(r * 0.84f, mTurn, r * 0.13f, Color(0xFF1565C0), mm)
        if (sec) at(sTurn, r * 0.65f).let { circle(Offset(cx, cy), r * 0.65f, soft(0.12f), r * 0.004f); circle(it, r * 0.04f, soft(0.9f)) }
    }

    private companion object {
        /** Null ohne Schrägstrich. */
        val ZERO = listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110")
        val BLUE = Color(0xFF42A5F5)
        val ROMAN = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII")
        /** Segmente a–g je Ziffer. */
        val SEGMENTS = listOf("1111110", "0110000", "1101101", "1111001", "0110011", "1011011", "1011111", "1110000", "1111111", "1111011")
        val MATRIX = listOf(
            listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"), listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
            listOf("01110", "10001", "00001", "00110", "01000", "10000", "11111"), listOf("01110", "10001", "00001", "00110", "00001", "10001", "01110"),
            listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"), listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
            listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"), listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
            listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"), listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
        )
    }
}
