package de.reuschlerit.familyplaner.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Feste Farben, die unabhängig vom Design gelten. */
object FpColors {
    val Primary = Color(0xFF14866D)
    val Secondary = Color(0xFFF4A261)

    /** Auswahl an Mitgliedsfarben (Papa, Mama, Lena, Max, Mia aus den Entwürfen + weitere). */
    val Member = listOf("#2F6FD0", "#C2417A", "#B45309", "#6B4FC8", "#2E7D6B", "#0E7490", "#BE123C", "#4D7C0F")
}

fun parseColor(hex: String, fallback: Color = FpColors.Primary): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

// ====================== Design-Einstellungen ======================

enum class ThemeMode(val label: String) { LIGHT("Hell"), DARK("Dunkel"), SYSTEM("Wie Handy"), SKY("Wetter-Blau") }

/** Verlauf des Designs „Wetter-Blau“ (wie die Wetter-Seite): tiefes Nachtblau von oben nach unten. */
val SKY_GRADIENT = listOf(Color(0xFF0B1630), Color(0xFF1B2F6B), Color(0xFF0E1C3F))

/** Akzentfarben: Hauptfarbe hell, Fläche hell, Hauptfarbe dunkel, Fläche dunkel. */
enum class Accent(val label: String, val light: Long, val lightContainer: Long, val dark: Long, val darkContainer: Long) {
    GREEN("Salbei", 0xFF14866D, 0xFFDDF3EC, 0xFF6FD3B8, 0xFF0F4A3D),
    BLUE("Ozean", 0xFF2563EB, 0xFFE0EAFF, 0xFF8AB4FF, 0xFF1C3A7A),
    INDIGO("Indigo", 0xFF5B5BD6, 0xFFE8E8FC, 0xFFA9A9FF, 0xFF2F2F7A),
    VIOLET("Lavendel", 0xFF8B5CF6, 0xFFF0E8FF, 0xFFC4A8FF, 0xFF44287A),
    PINK("Beere", 0xFFDB2777, 0xFFFCE4F0, 0xFFFF8CC0, 0xFF6E1640),
    CORAL("Koralle", 0xFFE4572E, 0xFFFDE7DF, 0xFFFF9E80, 0xFF6E2410),
    AMBER("Sonne", 0xFFD97706, 0xFFFEF0D7, 0xFFFFC266, 0xFF6B3A00),
    GRAPHITE("Graphit", 0xFF374151, 0xFFE8EBEF, 0xFFC9D1DC, 0xFF2B323C),
}

enum class CornerStyle(val label: String, val small: Int, val medium: Int, val large: Int) {
    ROUND("Rund", 12, 20, 28), SOFT("Weich", 8, 14, 20), SHARP("Sachlich", 4, 8, 12)
}

/** Hintergrund der App. */
enum class BackgroundMode(val label: String) { NONE("Standard"), COLOR("Farbe"), GRADIENT("Verlauf"), IMAGE("Bild"), WEATHER("Wetter") }

/** Wie das Wetter gezeichnet wird. */
enum class WeatherStyle(val label: String) { CLASSIC("Standard"), REAL("Realistisch") }

/** Wie viele Tage die Wetteranzeige zeigt. */
enum class WeatherRange(val label: String, val days: Int) { TODAY("Nur heute", 1), THREE("3 Tage", 3), WEEK("Woche", 7) }

/** Wo das Wetter auf der Startseite steht. */
enum class WeatherPlace(val label: String) { TILE("Als Kachel"), HEADER("In der Begrüßung") }

data class DesignSettings(
    val mode: ThemeMode = ThemeMode.LIGHT,
    val accent: Accent = Accent.GREEN,
    /** Material You: Farben aus dem Hintergrundbild des Handys (ab Android 12). */
    val dynamicColor: Boolean = false,
    val fontScale: Float = 1f,
    val corners: CornerStyle = CornerStyle.ROUND,
    /** Bereiche auf Startseite und unter „Mehr“ als Kacheln (true) oder als Liste. */
    val tiles: Boolean = true,
    /** Zuletzt gewählte Kalenderansicht: MONTH, WEEK, DAY, LIST. */
    val calendarView: String = "MONTH",
    /** Karte im dunklen Design ebenfalls dunkel (sonst immer die helle, gut lesbare Karte). */
    val darkMap: Boolean = false,
    /** Eigene Reihenfolge der Kacheln (Schlüssel aus ModuleCatalog); fehlende hinten in Standardreihenfolge. */
    val tileOrder: List<String> = emptyList(),
    /** Auf der Startseite ausgeblendete Kacheln (unter „Mehr“ bleiben sie erreichbar). */
    val hiddenTiles: Set<String> = emptySet(),
    /** Kacheln über die volle Breite. */
    val wideTiles: Set<String> = emptySet(),
    /** Überschriften nach Themen; aus = völlig freie Anordnung. */
    val groupTiles: Boolean = false,
    /** Kacheln mit Inhalt (wie „Heute“, „Offene Aufgaben“, „Countdowns“) statt kompakt. */
    val detailTiles: Set<String> = DEFAULT_DETAIL_TILES,
    /** 0.14.0: Standard-Darstellung aller Kacheln (Startseite und „Mehr“) und Abweichungen je Kachel. */
    val tileStyle: TileStyle = TileStyle.ICON,
    val tileStyles: Map<String, TileStyle> = emptyMap(),
    /** Symbole je Zeile bei „Nur Symbol“. */
    val iconColumns: Int = 4,
    /** Wetter-Kachel auf der Startseite und ob sie animiert ist. */
    val showWeather: Boolean = true,
    val animateWeather: Boolean = true,
    /** Kacheln farbig (Pastell) statt weiß. */
    val colorTiles: Boolean = true,
    /** 0.19.3: moderne Kacheln (Farbverlauf, buntes Symbol wie bei den Familienspielen); aus = klassische Kacheln. */
    val modernTiles: Boolean = true,
    /** 0.19.4: Favoriten ganz oben unter „Mehr“ (an/aus) und die gewählten Bereiche in eigener Reihenfolge. */
    val favoritesEnabled: Boolean = true,
    val favorites: List<String> = emptyList(),
    /** 0.19.3: Kachelfarben der modernen Kacheln – Intensität (0,25–1), Stärke des Farbverlaufs (0–2), Deckkraft (0,3–1). */
    val tileIntensity: Float = 1f,
    val tileGradient: Float = 1f,
    val tileOpacity: Float = 1f,
    /** Eigene Grundfarbe je Kachel (ARGB); fehlt = Farbe des Symbols, 0 = ohne Farbe (weiß). */
    val tileColors: Map<String, Long> = emptyMap(),
    /** Hintergrund der App (gilt für alle Seiten mit normaler Kopfzeile). */
    val background: BackgroundMode = BackgroundMode.NONE,
    val bgColor: Long = 0xFFDCEBFF,
    val bgColor2: Long = 0xFFFCE4EC,
    /** Eigenes Hintergrundbild (Datei im App-Speicher). */
    val bgImage: String? = null,
    /** Helle bzw. dunkle Abdeckung über Bild und Wetter, damit Text lesbar bleibt (0 = keine). */
    val bgDim: Float = 0.35f,
    val weatherStyle: WeatherStyle = WeatherStyle.CLASSIC,
    val weatherRange: WeatherRange = WeatherRange.WEEK,
    val weatherPlace: WeatherPlace = WeatherPlace.TILE,
)

val DEFAULT_DETAIL_TILES = setOf("calendar", "tasks", "countdowns", "meals")

/** Darstellung einer Kachel (0.14.0): nur Symbol (wie „Zuletzt geöffnet“), Listenzeile, kleine Kachel, breit oder mit Inhalt. */
enum class TileStyle(val label: String, val hint: String) {
    ICON("Nur Symbol", "Klein mit Namen, mehrere nebeneinander"),
    LIST("Liste", "Zeile mit kurzer Info"),
    SMALL("Kachel", "Halbe Breite, zwei nebeneinander"),
    WIDE("Breit", "Ganze Zeile, kurze Info"),
    DETAIL("Mit Inhalt", "Ganze Zeile mit Terminen, Aufgaben …"),
}

/** Darstellung einer Kachel: eigene Wahl oder die Standard-Darstellung. */
fun DesignSettings.styleOf(key: String): TileStyle = tileStyles[key] ?: tileStyle

/** Speichert das Design auf dem Gerät (pro Handy, nicht in der Familie). */
object DesignStore {
    private const val PREFS = "design"
    private val _settings = MutableStateFlow(DesignSettings())
    val settings: StateFlow<DesignSettings> = _settings.asStateFlow()
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun <E : Enum<E>> enumOr(values: Array<E>, key: String, def: E) = values.firstOrNull { it.name == p.getString(key, null) } ?: def
        // 0.14.3: neuer Standard für alle – Symbol-Kacheln ohne Themen-Überschriften, 4 nebeneinander (einmalig umstellen)
        if (!p.getBoolean("defaults_0143", false)) {
            p.edit().putBoolean("defaults_0143", true).putBoolean("groupTiles", false).putInt("iconColumns", 4)
                .putString("tileStyle", TileStyle.ICON.name).putString("tileStyles", "").apply()
        }
        _settings.value = DesignSettings(
            mode = enumOr(ThemeMode.entries.toTypedArray(), "mode", ThemeMode.LIGHT),
            accent = enumOr(Accent.entries.toTypedArray(), "accent", Accent.GREEN),
            dynamicColor = p.getBoolean("dynamic", false),
            fontScale = p.getFloat("fontScale", 1f).coerceIn(0.85f, 1.35f),
            corners = enumOr(CornerStyle.entries.toTypedArray(), "corners", CornerStyle.ROUND),
            tiles = p.getBoolean("tiles", true),
            calendarView = p.getString("calendarView", "MONTH") ?: "MONTH",
            darkMap = p.getBoolean("darkMap", false),
            tileOrder = p.getString("tileOrder", "")!!.split(',').filter { it.isNotBlank() },
            hiddenTiles = p.getString("hiddenTiles", "")!!.split(',').filter { it.isNotBlank() }.toSet(),
            wideTiles = p.getString("wideTiles", "")!!.split(',').filter { it.isNotBlank() }.toSet(),
            groupTiles = p.getBoolean("groupTiles", false),
            detailTiles = if (p.contains("detailTiles")) p.getString("detailTiles", "")!!.split(',').filter { it.isNotBlank() }.toSet() else DEFAULT_DETAIL_TILES,
            tileStyle = enumOr(TileStyle.entries.toTypedArray(), "tileStyle", TileStyle.ICON),
            tileStyles = p.getString("tileStyles", "")!!.split(';').mapNotNull { e ->
                val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                TileStyle.entries.firstOrNull { it.name == v }?.let { k to it }
            }.toMap(),
            iconColumns = p.getInt("iconColumns", 4).coerceIn(3, 6),
            showWeather = p.getBoolean("showWeather", true),
            animateWeather = p.getBoolean("animateWeather", true),
            colorTiles = p.getBoolean("colorTiles", true),
            modernTiles = p.getBoolean("modernTiles", true),
            favoritesEnabled = p.getBoolean("favoritesEnabled", true),
            favorites = p.getString("favorites", "")!!.split(',').filter { it.isNotBlank() },
            tileIntensity = p.getFloat("tileIntensity", 1f).coerceIn(0.25f, 1f),
            tileGradient = p.getFloat("tileGradient", 1f).coerceIn(0f, 2f),
            tileOpacity = p.getFloat("tileOpacity", 1f).coerceIn(0.3f, 1f),
            tileColors = p.getString("tileColors", "")!!.split(';').mapNotNull { e ->
                val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                v.toLongOrNull(16)?.let { k to it }
            }.toMap(),
            background = enumOr(BackgroundMode.entries.toTypedArray(), "background", BackgroundMode.NONE),
            bgColor = p.getLong("bgColor", 0xFFDCEBFF),
            bgColor2 = p.getLong("bgColor2", 0xFFFCE4EC),
            bgImage = p.getString("bgImage", null),
            bgDim = p.getFloat("bgDim", 0.35f).coerceIn(0f, 0.9f),
            weatherStyle = enumOr(WeatherStyle.entries.toTypedArray(), "weatherStyle", WeatherStyle.CLASSIC),
            weatherRange = enumOr(WeatherRange.entries.toTypedArray(), "weatherRange", WeatherRange.WEEK),
            weatherPlace = enumOr(WeatherPlace.entries.toTypedArray(), "weatherPlace", WeatherPlace.TILE),
        )
    }

    fun update(change: (DesignSettings) -> DesignSettings) {
        val s = change(_settings.value)
        _settings.value = s
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString("mode", s.mode.name)?.putString("accent", s.accent.name)?.putBoolean("dynamic", s.dynamicColor)
            ?.putFloat("fontScale", s.fontScale)?.putString("corners", s.corners.name)
            ?.putBoolean("tiles", s.tiles)?.putString("calendarView", s.calendarView)
            ?.putBoolean("darkMap", s.darkMap)?.putString("tileOrder", s.tileOrder.joinToString(","))
            ?.putString("hiddenTiles", s.hiddenTiles.joinToString(","))?.putString("wideTiles", s.wideTiles.joinToString(","))
            ?.putBoolean("groupTiles", s.groupTiles)?.putString("detailTiles", s.detailTiles.joinToString(","))
            ?.putString("tileStyle", s.tileStyle.name)?.putString("tileStyles", s.tileStyles.entries.joinToString(";") { "${it.key}=${it.value.name}" })
            ?.putInt("iconColumns", s.iconColumns)
            ?.putBoolean("showWeather", s.showWeather)?.putBoolean("animateWeather", s.animateWeather)
            ?.putBoolean("colorTiles", s.colorTiles)?.putBoolean("modernTiles", s.modernTiles)?.putBoolean("favoritesEnabled", s.favoritesEnabled)?.putString("favorites", s.favorites.joinToString(","))?.putFloat("tileIntensity", s.tileIntensity)?.putFloat("tileGradient", s.tileGradient)?.putFloat("tileOpacity", s.tileOpacity)?.putString("tileColors", s.tileColors.entries.joinToString(";") { "${it.key}=${it.value.toString(16)}" })
            ?.putString("background", s.background.name)?.putLong("bgColor", s.bgColor)?.putLong("bgColor2", s.bgColor2)
            ?.putString("bgImage", s.bgImage)?.putFloat("bgDim", s.bgDim)
            ?.putString("weatherStyle", s.weatherStyle.name)?.putString("weatherRange", s.weatherRange.name)?.putString("weatherPlace", s.weatherPlace.name)
            ?.apply()
    }

    /** Farben/Schrift zurücksetzen; Kalenderansicht und Kachel-Anordnung bleiben. */
    fun reset() = update { DesignSettings(calendarView = it.calendarView, tileOrder = it.tileOrder, hiddenTiles = it.hiddenTiles,
        wideTiles = it.wideTiles, groupTiles = it.groupTiles, detailTiles = it.detailTiles,
        tileStyle = it.tileStyle, tileStyles = it.tileStyles, iconColumns = it.iconColumns, showWeather = it.showWeather,
        colorTiles = it.colorTiles, modernTiles = it.modernTiles, favoritesEnabled = it.favoritesEnabled, favorites = it.favorites, tileColors = it.tileColors, animateWeather = it.animateWeather, weatherStyle = it.weatherStyle,
        weatherRange = it.weatherRange, weatherPlace = it.weatherPlace, bgImage = it.bgImage) }
}

// ====================== Farbschemata ======================

/** Modernes helles Schema: weißer Grund, hellgraue Flächen, kräftige Akzentfarbe. */
fun lightScheme(a: Accent): ColorScheme {
    val primary = Color(a.light)
    val container = Color(a.lightContainer)
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = Color(0xFF111827),
        inversePrimary = Color(a.dark),
        secondary = primary,
        onSecondary = Color.White,
        secondaryContainer = container,
        onSecondaryContainer = Color(0xFF111827),
        tertiary = Color(0xFFE07A2F),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFEBD9),
        onTertiaryContainer = Color(0xFF3B1C00),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF111827),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111827),
        surfaceVariant = Color(0xFFF2F4F7),
        onSurfaceVariant = Color(0xFF5B6472),
        surfaceTint = Color.Transparent,
        inverseSurface = Color(0xFF1F2937),
        inverseOnSurface = Color(0xFFF9FAFB),
        error = Color(0xFFDC2626),
        onError = Color.White,
        errorContainer = Color(0xFFFEE2E2),
        onErrorContainer = Color(0xFF7F1D1D),
        outline = Color(0xFFD0D5DD),
        outlineVariant = Color(0xFFEAECF0),
        scrim = Color(0x99000000),
        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFEEF0F3),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F8FA),
        surfaceContainer = Color(0xFFF3F4F7),
        surfaceContainerHigh = Color(0xFFEEF0F3),
        surfaceContainerHighest = Color(0xFFE8EAEE),
    )
}

/** Dunkles Schema: tiefes Anthrazit statt reinem Schwarz. */
fun darkScheme(a: Accent): ColorScheme {
    val primary = Color(a.dark)
    val container = Color(a.darkContainer)
    return darkColorScheme(
        primary = primary,
        onPrimary = Color(0xFF0B0F14),
        primaryContainer = container,
        onPrimaryContainer = Color(0xFFF3F4F6),
        inversePrimary = Color(a.light),
        secondary = primary,
        onSecondary = Color(0xFF0B0F14),
        secondaryContainer = container,
        onSecondaryContainer = Color(0xFFF3F4F6),
        tertiary = Color(0xFFFFB27A),
        onTertiary = Color(0xFF3B1C00),
        tertiaryContainer = Color(0xFF5A3010),
        onTertiaryContainer = Color(0xFFFFE3CC),
        background = Color(0xFF111418),
        onBackground = Color(0xFFE8EAED),
        surface = Color(0xFF111418),
        onSurface = Color(0xFFE8EAED),
        surfaceVariant = Color(0xFF242930),
        onSurfaceVariant = Color(0xFFA3ABB7),
        surfaceTint = Color.Transparent,
        inverseSurface = Color(0xFFE8EAED),
        inverseOnSurface = Color(0xFF1F2937),
        error = Color(0xFFF87171),
        onError = Color(0xFF450A0A),
        errorContainer = Color(0xFF5C1A1A),
        onErrorContainer = Color(0xFFFEE2E2),
        outline = Color(0xFF3B424C),
        outlineVariant = Color(0xFF2A3038),
        scrim = Color(0xCC000000),
        surfaceBright = Color(0xFF2A2F37),
        surfaceDim = Color(0xFF111418),
        surfaceContainerLowest = Color(0xFF0C0F12),
        surfaceContainerLow = Color(0xFF181C21),
        surfaceContainer = Color(0xFF1C2026),
        surfaceContainerHigh = Color(0xFF22272E),
        surfaceContainerHighest = Color(0xFF2A2F37),
    )
}

/**
 * „Wetter-Blau“: nachtblauer Verlauf, halbdurchsichtige dunkle Kacheln mit feinem hellem Rand, weiße Schrift –
 * wie die Wetter-Seite. Dialoge und Leisten bleiben deckend, damit nichts durchscheint.
 */
fun skyScheme(a: Accent): ColorScheme = darkScheme(a).copy(
    primary = Color(a.dark),
    primaryContainer = Color(0x662E6BD6),
    onPrimaryContainer = Color.White,
    secondaryContainer = Color(0x552E6BD6),
    onSecondaryContainer = Color.White,
    background = Color(0xFF0E1C3F),
    onBackground = Color.White,
    surface = Color(0xFF12224A),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E3366),
    onSurfaceVariant = Color(0xFFC9D6F0),
    outline = Color(0x55FFFFFF),
    outlineVariant = Color(0x26FFFFFF),
    inverseSurface = Color(0xFFE8EEFA),
    inverseOnSurface = Color(0xFF0E1C3F),
    surfaceBright = Color(0xFF223A72),
    surfaceDim = Color(0xFF0B1630),
    surfaceContainerLowest = Color(0x26000000),
    surfaceContainerLow = Color(0x38000000),
    surfaceContainer = Color(0x47000000),
    surfaceContainerHigh = Color(0xFF1A2F5E),
    surfaceContainerHighest = Color(0xFF213869),
)

private fun typography(): Typography {
    val t = Typography()
    return t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private fun shapes(c: CornerStyle) = Shapes(
    extraSmall = RoundedCornerShape((c.small / 2).dp),
    small = RoundedCornerShape(c.small.dp),
    medium = RoundedCornerShape(c.medium.dp),
    large = RoundedCornerShape(c.large.dp),
    extraLarge = RoundedCornerShape((c.large + 4).dp),
)

/** Ist das App-Design gerade dunkel? (für Statusleiste und Symbole) */
@Composable
fun isAppDark(s: DesignSettings = DesignStore.settings.collectAsState().value): Boolean = when (s.mode) {
    // Dunkle Hintergrundfarbe oder dunkler Verlauf: automatisch dunkles Design (helle Schrift, dunkle Kacheln),
    // sonst wäre dunkle Schrift auf dunklem Grund nicht lesbar.
    ThemeMode.LIGHT -> s.colorBackgroundIsDark
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme() || s.colorBackgroundIsDark
    ThemeMode.SKY -> true
}

/** Farbe/Verlauf als Hintergrund ist überwiegend dunkel (mittlere Helligkeit unter 40 %). */
val DesignSettings.colorBackgroundIsDark: Boolean get() = when (background) {
    // Wetter-Himmel: immer helle Schrift und dunkle Kacheln; ein heller Himmel wird dafür abgedunkelt
    BackgroundMode.WEATHER -> true
    BackgroundMode.COLOR -> luminance(bgColor) < 0.4f
    BackgroundMode.GRADIENT -> (luminance(bgColor) + luminance(bgColor2)) / 2f < 0.4f
    else -> false
}

private fun luminance(argb: Long): Float = androidx.compose.ui.graphics.Color(argb).luminance()

/** Ist ein eigener Hintergrund aktiv? Dann sind Seitenflächen durchsichtig. */
val DesignSettings.hasBackground: Boolean get() =
    mode == ThemeMode.SKY || (background != BackgroundMode.NONE && !(background == BackgroundMode.IMAGE && bgImage == null))

/** Aktuelle Design-Einstellungen für Bausteine, die sich danach richten. */
val LocalDesign = staticCompositionLocalOf { DesignSettings() }

@Composable
fun FamilyplanerTheme(override: DesignSettings? = null, content: @Composable () -> Unit) {
    val stored by DesignStore.settings.collectAsState()
    // override: festes Design (z. B. vom Elternteil für den Infoscreen festgelegt) statt der eigenen Einstellungen
    val outerScale = if (override != null) LocalDesign.current.fontScale else 1f
    val s = override ?: stored
    val dark = isAppDark(s)
    val context = LocalContext.current
    val scheme = when {
        s.dynamicColor && Build.VERSION.SDK_INT >= 31 -> {
            val d = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            // Grundflächen bleiben neutral (weiß bzw. anthrazit), nur die Akzente kommen vom Hintergrundbild
            val base = if (dark) darkScheme(s.accent) else lightScheme(s.accent)
            base.copy(primary = d.primary, onPrimary = d.onPrimary, primaryContainer = d.primaryContainer, onPrimaryContainer = d.onPrimaryContainer,
                secondary = d.primary, secondaryContainer = d.secondaryContainer, onSecondaryContainer = d.onSecondaryContainer, inversePrimary = d.inversePrimary)
        }
        s.mode == ThemeMode.SKY -> skyScheme(s.accent)
        dark -> darkScheme(s.accent)
        else -> lightScheme(s.accent)
    }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale / outerScale * s.fontScale),
        LocalDesign provides s,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography(), shapes = shapes(s.corners), content = content)
    }
}
