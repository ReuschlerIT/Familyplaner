package de.reuschlerit.familyplaner.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.reuschlerit.familyplaner.shared.Module
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import de.reuschlerit.familyplaner.ui.theme.LocalDesign
import de.reuschlerit.familyplaner.ui.theme.isAppDark

/** Ein Bereich der App, wie er als Kachel oder Listenzeile erscheint. */
data class AppModule(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val color: Long,
    val route: String,
    val module: Module,
    val section: String,
    val description: String,
    val parentOnly: Boolean = false,
    /** Teil der unteren Leiste (öffnet als Reiter). */
    val tab: Boolean = false,
)

object ModuleCatalog {
    // Themen (0.11.0 neu geordnet): vom Alltag zum Seltenen
    const val PLAN = "Alltag planen"
    const val HOME = "Haushalt & Zuhause"
    const val FAMILY = "Familie & Kontakt"
    const val FUN = "Spiel & Erinnerungen"
    const val TRAVEL = "Freizeit & Unterwegs"
    const val HEALTH = "Gesundheit & Sicherheit"
    const val MONEY = "Geld & Verwaltung"

    val all = listOf(
        AppModule("calendar", "Kalender", Icons.Default.CalendarMonth, 0xFF3B6FE0, "calendar", Module.CALENDAR, PLAN, "Termine der Familie", tab = true),
        AppModule("tasks", "Aufgaben", Icons.Default.TaskAlt, 0xFF1F8A5B, "tasks", Module.TASKS, PLAN, "Wer macht was?", tab = true),
        AppModule("routines", "Routinen", Icons.Default.Alarm, 0xFFD97706, "routines", Module.ROUTINES, PLAN, "Jeden Tag erinnert werden"),
        AppModule("dayplans", "Tagesablauf", Icons.Default.Checklist, 0xFF0891B2, "dayplans", Module.DAY_PLANS, PLAN, "Bildplan für Kinder zum Abhaken"),
        AppModule("timetable", "Stundenplan", Icons.Default.School, 0xFF0E7490, "timetable", Module.TIMETABLE, PLAN, "Schule und A/B-Wochen"),
        AppModule("rides", "Fahrdienst", Icons.Default.DirectionsCar, 0xFF475569, "rides", Module.RIDES, PLAN, "Wer fährt wann?"),
        AppModule("scanner", "Zettel-Scanner", Icons.Default.DocumentScanner, 0xFF4F46E5, "scanner", Module.SCANNER, PLAN, "Brief abfotografieren → Termin"),

        AppModule("shopping", "Einkaufsliste", Icons.Default.ShoppingCart, 0xFFE07A2F, "shopping", Module.SHOPPING, HOME, "Mehrere Listen, Vorschläge, nach Läden"),
        AppModule("shopping2", "Einkaufsliste 2.0", Icons.Default.ShoppingBasket, 0xFF0284C7, "shopping2", Module.SHOPPING, HOME, "Zum Testen: Artikel mit Bild antippen"),
        AppModule("pantry", "Vorrat", Icons.Default.Kitchen, 0xFFB45309, "pantry", Module.PANTRY, HOME, "Was ist da, was läuft ab?"),
        AppModule("meals", "Essensplan", Icons.Default.Restaurant, 0xFFC2410C, "meals", Module.MEALS, HOME, "Wochenplan, Rezepte, Wünsche"),
        AppModule("waste", "Müllabfuhr", Icons.Default.DeleteOutline, 0xFF65A30D, "waste", Module.WASTE, HOME, "Abfuhrtermine, wer stellt raus"),
        AppModule("smarthome", "Smart-Home", Icons.Default.Power, 0xFF0D9488, "smarthome", Module.SMART_HOME, HOME, "Szenen, Steckdosen & Licht"),

        AppModule("chat", "Chat", Icons.Default.Forum, 0xFF6D4BD8, "chat", Module.CHAT, FAMILY, "Nachrichten", tab = true),
        AppModule("calls", "Anrufe", Icons.Default.Call, 0xFF16A34A, "calls", Module.CALLS, FAMILY, "App-Anruf an die Familie"),
        AppModule("map", "Karte", Icons.Default.Map, 0xFF15803D, "map", Module.MAP, FAMILY, "Wo ist wer?", tab = true),
        AppModule("pinboard", "Pinnwand", Icons.Default.PushPin, 0xFFD97706, "pinboard", Module.PINBOARD, FAMILY, "Zettel für alle"),
        AppModule("polls", "Familienrat", Icons.Default.HowToVote, 0xFF2563EB, "polls", Module.POLLS, FAMILY, "Gemeinsam abstimmen"),
        AppModule("birthdays", "Geburtstage", Icons.Default.Cake, 0xFFBE185D, "birthdays", Module.BIRTHDAYS, FAMILY, "mit Geschenkideen"),
        AppModule("wishlist", "Wunschzettel", Icons.Default.CardGiftcard, 0xFF9333EA, "wishlist", Module.WISHLIST, FAMILY, "Wünsche aller"),
        AppModule("sizes", "Kleidergrößen", Icons.Default.Checkroom, 0xFF0284C7, "sizes", Module.SIZES, FAMILY, "Größen der Kinder"),

        AppModule("games", "Familienspiele", Icons.Default.SportsEsports, 0xFF0EA5E9, "games", Module.GAMES, FUN, "Quiz, Vier in einer Reihe, Insel …"),
        AppModule("level", "Level & Sticker", Icons.Default.EmojiEvents, 0xFFF59E0B, "level", Module.LEVEL, FUN, "Rangliste, Stickeralbum"),
        AppModule("gallery", "Galerie", Icons.Default.PhotoLibrary, 0xFFDB2777, "gallery", Module.GALLERY, FUN, "Alben, Fotos, Videos"),
        AppModule("memories", "Zeitkapsel", Icons.Default.AutoStories, 0xFFC026D3, "memories", Module.MEMORIES, FUN, "Kindermund, Briefe an später"),
        AppModule("countdowns", "Countdowns", Icons.Default.HourglassTop, 0xFF7C3AED, "countdowns", Module.COUNTDOWNS, FUN, "Worauf wir uns freuen"),

        AppModule("weather", "Wetter", Icons.Default.WbSunny, 0xFFEAB308, "weather", Module.WEATHER, TRAVEL, "Vorhersage, Regenradar, Pollen"),
        AppModule("departures", "Abfahrten", Icons.Default.DirectionsBus, 0xFF1D4ED8, "departures", Module.DEPARTURES, TRAVEL, "Bus & Bahn vor der Haustür"),
        AppModule("holidays", "Ferien & Betreuung", Icons.Default.BeachAccess, 0xFF0891B2, "holidays", Module.HOLIDAYS, TRAVEL, "Schulferien, wer betreut"),
        AppModule("trips", "Urlaub", Icons.Default.Luggage, 0xFF2563EB, "trips", Module.TRIPS, TRAVEL, "Reisen, Packlisten"),
        AppModule("tickets", "Tickets", Icons.Default.ConfirmationNumber, 0xFF0D47A1, "tickets", Module.CARDS, TRAVEL, "Deutschlandticket, Fahrkarten"),

        AppModule("emergency", "Notfall-Infos", Icons.Default.LocalHospital, 0xFFB91C1C, "emergency", Module.EMERGENCY, HEALTH, "Allergien, Ärzte – offline"),
        AppModule("medication", "Medikamente", Icons.Default.Medication, 0xFFDC2626, "medication", Module.MEDICATION, HEALTH, "Einnahme, Arzttermine"),
        AppModule("guard", "Kindergeräte", Icons.Default.AdminPanelSettings, 0xFF4338CA, "guard", Module.GUARD, HEALTH, "Bildschirmzeit, Apps, Sperren"),
        AppModule("cycle", "Periodenkalender", Icons.Default.WaterDrop, 0xFFE91E63, "cycle", Module.CYCLE, HEALTH, "Zyklus, Vorhersage – privat"),

        AppModule("allowance", "Taschengeld", Icons.Default.Savings, 0xFF16A34A, "allowance", Module.ALLOWANCE, MONEY, "Konto und Sparziele"),
        AppModule("household", "Haushaltsbuch", Icons.Default.AccountBalanceWallet, 0xFF0F766E, "household", Module.HOUSEHOLD_BOOK, MONEY, "Einnahmen, Ausgaben", parentOnly = true),
        AppModule("subscriptions", "Abos & Verträge", Icons.Default.Autorenew, 0xFF7C2D12, "subscriptions", Module.SUBSCRIPTIONS, MONEY, "Kündigungsfristen im Blick", parentOnly = true),
        AppModule("codes", "Karten & Codes", Icons.Default.QrCode2, 0xFF334155, "codes", Module.CARDS, MONEY, "Kundenkarten, WLAN"),
        AppModule("serverhealth", "Server-Zustand", Icons.Default.Dns, 0xFF334155, "serverhealth", Module.HOME, MONEY, "Sicherung, Speicher, Updates", parentOnly = true),
    )

    val sections = listOf(PLAN, HOME, FAMILY, FUN, TRAVEL, HEALTH, MONEY)

    /** Bereich zu einer Route (für „Zuletzt geöffnet“). */
    fun byRoute(route: String?): AppModule? {
        val r = route ?: return null
        all.firstOrNull { it.route == r }?.let { return it }
        // 0.19.4: Unterseiten mit Kennung (z. B. „game/{id}“, „chat/{id}“, aus Benachrichtigungen) dem Bereich zuordnen
        val base = r.substringBefore('?').substringBefore('/')
        val key = ROUTE_ALIASES[base] ?: base
        return all.firstOrNull { it.route == key }
    }

    private val ROUTE_ALIASES = mapOf(
        "game" to "games", "arcade" to "games", "petworld" to "games",
        "recipe" to "meals", "recipe-edit" to "meals", "cook" to "meals",
        "ride" to "rides", "trip" to "trips", "guard-live" to "guard", "timetable-edit" to "timetable",
        "stickers" to "level", "history" to "level", "shopping-terms" to "shopping",
    )

    fun visible(canSee: (Module) -> Boolean, isParent: Boolean, includeTabs: Boolean = true) =
        all.filter { canSee(it.module) && (!it.parentOnly || isParent) && (includeTabs || !it.tab) }

    /** Eigene Reihenfolge anwenden; bei Gruppierung zuerst nach Thema. Unbekannte Kacheln hinten in Standardreihenfolge. */
    fun arrange(mods: List<AppModule>, order: List<String>, grouped: Boolean): List<AppModule> {
        val idx = order.withIndex().associate { it.value to it.index }
        val def = all.withIndex().associate { it.value.key to it.index }
        val byOrder = compareBy<AppModule> { idx[it.key] ?: (10_000 + (def[it.key] ?: 0)) }
        return if (grouped) mods.sortedWith(compareBy<AppModule> { sections.indexOf(it.section) }.then(byOrder)) else mods.sortedWith(byOrder)
    }
}

/** Kachel wie in den Entwürfen: farbiges Symbol, Pfeil, Titel, zweizeilige Info. */
/** Grundfarben zur Auswahl je Kachel; die Kachel zeigt davon eine helle Pastell-Variante. */
val TILE_PALETTE: List<Pair<Long, String>> = listOf(
    0xFF2563EB to "Blau", 0xFF0EA5E9 to "Hellblau", 0xFF0D9488 to "Türkis", 0xFF16A34A to "Grün", 0xFF65A30D to "Lindgrün",
    0xFFCA8A04 to "Gelb", 0xFFEA580C to "Orange", 0xFFDC2626 to "Rot", 0xFFDB2777 to "Pink", 0xFF7C3AED to "Lila",
    0xFF92400E to "Braun", 0xFF64748B to "Grau",
)

/** Helle Pastellfarbe zu einer Grundfarbe (im Dunkelmodus eine gedeckte dunkle Variante). */
fun pastelOf(base: Color, dark: Boolean): Color = if (dark) lerp(base, Color(0xFF1C1E21), 0.74f) else lerp(base, Color.White, 0.84f)

/** Grundfarbe der Kachel: eigene Wahl, sonst Symbolfarbe; null = ohne Farbe. */
fun tileBaseColor(key: String, iconColor: Long, colorTiles: Boolean, custom: Map<String, Long>): Color? {
    if (!colorTiles) return null
    val c = custom[key] ?: iconColor
    return if (c == 0L) null else Color(c)
}

@Composable
fun tileContainerColor(m: AppModule): Color {
    val s = LocalDesign.current
    val base = tileBaseColor(m.key, m.color, s.colorTiles, s.tileColors)
    // Wetter-Blau: Glas-Kacheln – dunkel durchscheinend, farbige Kacheln nur leicht eingefärbt
    if (s.mode == de.reuschlerit.familyplaner.ui.theme.ThemeMode.SKY) return base?.copy(alpha = 0.24f) ?: MaterialTheme.colorScheme.surfaceContainerLow
    base ?: return MaterialTheme.colorScheme.surfaceContainerLowest
    return pastelOf(base, isAppDark())
}

@Composable
private fun tileBorder(m: AppModule): BorderStroke? {
    val s = LocalDesign.current
    return if (s.mode == de.reuschlerit.familyplaner.ui.theme.ThemeMode.SKY || tileBaseColor(m.key, m.color, s.colorTiles, s.tileColors) == null)
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
}

// ====================== 0.19.3: moderne Kacheln ======================

/** Bunte Symbole je Bereich (moderne Kacheln). */
val MODULE_EMOJI: Map<String, String> = mapOf(
    "calendar" to "📅", "tasks" to "✅", "routines" to "⏰", "dayplans" to "📋", "timetable" to "🎒", "rides" to "🚗", "scanner" to "📄",
    "shopping" to "🛒", "shopping2" to "🧺", "pantry" to "🥫", "meals" to "🍝", "waste" to "🗑️", "smarthome" to "💡",
    "chat" to "💬", "calls" to "📞", "map" to "🗺️", "pinboard" to "📌", "polls" to "🗳️", "birthdays" to "🎂", "wishlist" to "🎁", "sizes" to "👕",
    "games" to "🎮", "level" to "🏆", "gallery" to "🖼️", "memories" to "📖", "countdowns" to "⏳",
    "weather" to "☀️", "departures" to "🚌", "holidays" to "🏖️", "trips" to "🧳", "tickets" to "🎫",
    "emergency" to "🚑", "medication" to "💊", "guard" to "🛡️", "cycle" to "🌸",
    "allowance" to "🐷", "household" to "📒", "subscriptions" to "🔁", "codes" to "💳", "serverhealth" to "🖥️",
)

/** Bunte Symbole für die Einträge unter „Mehr“ → Einstellungen (nach Titel). */
val MENU_EMOJI: Map<String, String> = mapOf(
    "Kalender importieren" to "📥", "Familienmitglieder" to "👨‍👩‍👧", "Familie & Wohnort" to "🏡", "Mitglied einladen" to "✉️",
    "Beitrittsanfragen" to "🙋", "Daten ehemaliger Mitglieder" to "🗂️", "Angemeldete Geräte" to "📱", "Infoscreens" to "📺",
    "Benachrichtigungen" to "🔔", "Standort teilen" to "📍", "Sicherheitszonen & Läden" to "🛡️", "Mein Profil" to "🙂",
    "Design" to "🎨", "Kacheln anordnen" to "🧩", "Sicherung" to "💾", "Abmelden" to "🚪", "Handy suchen" to "🔎", "SOS-Alarm-PIN" to "🆘",
)

/** Farbverlauf einer modernen Kachel aus ihrer Grundfarbe (oben links heller, unten rechts dunkler). */
@Composable
fun modernBrush(c: Color): androidx.compose.ui.graphics.Brush = modernBrushOf(listOf(c))

/**
 * Farbverlauf aus einer oder mehreren Farben – angepasst an die Einstellungen unter Design → Kachelfarben:
 * Intensität (Richtung Weiß abschwächen), Stärke des Verlaufs und Deckkraft.
 */
@Composable
fun modernBrushOf(colors: List<Color>): androidx.compose.ui.graphics.Brush {
    val s = LocalDesign.current
    val tones = colors.map { lerp(Color.White, it, s.tileIntensity) }
    val k = if (tones.size > 1) 0.5f else 1f
    val first = lerp(tones.first(), Color.White, (0.22f * k * s.tileGradient).coerceAtMost(0.9f)).copy(alpha = s.tileOpacity)
    val last = lerp(tones.last(), Color.Black, (0.30f * k * s.tileGradient).coerceAtMost(0.9f)).copy(alpha = s.tileOpacity)
    val mid = tones.drop(1).dropLast(1).map { it.copy(alpha = s.tileOpacity) }
    return androidx.compose.ui.graphics.Brush.linearGradient(listOf(first) + mid + listOf(last))
}

/** Schatten nur bei deckenden Kacheln – bei durchscheinenden würde er als Rechteck durchscheinen. */
@Composable
fun tileShadow(normal: androidx.compose.ui.unit.Dp = 2.dp): androidx.compose.ui.unit.Dp = if (LocalDesign.current.tileOpacity < 0.99f) 0.dp else normal

/** Schriftfarbe auf einer modernen Kachel: Weiß, bei sehr hellen Kacheln (wenig Intensität/Deckkraft) dunkel. */
@Composable
fun tileOn(c: Color): Color {
    val s = LocalDesign.current
    val eff = lerp(MaterialTheme.colorScheme.background, lerp(Color.White, c, s.tileIntensity), s.tileOpacity)
    return if (eff.luminance() > 0.5f) Color(0xFF1F2937) else Color.White
}

/** Grundfarbe einer Bereichs-Kachel im modernen Stil: eigene Farbe aus der Palette, sonst Symbolfarbe. */
@Composable
fun modernBase(m: AppModule): Color {
    val custom = LocalDesign.current.tileColors[m.key]
    return if (custom != null && custom != 0L) Color(custom) else Color(m.color)
}

/** Symbol auf leuchtendem Kreis (wie bei den Familienspielen); ohne Emoji das normale Symbol in Weiß. */
@Composable
fun EmojiOrb(emoji: String?, icon: ImageVector, size: androidx.compose.ui.unit.Dp, badge: Int = 0) {
    Box(
        Modifier.size(size).background(
            androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .08f))),
            androidx.compose.foundation.shape.CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        val inner: @Composable () -> Unit = {
            if (emoji != null) Text(emoji, fontSize = (size.value * 0.52f).sp, lineHeight = (size.value * 0.6f).sp)
            else Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
        }
        if (badge > 0) BadgedBox(badge = { Badge { Text(if (badge > 99) "99+" else "$badge") } }) { inner() } else inner()
    }
}

@Composable
fun ModuleTile(m: AppModule, subtitle: String?, badge: Int = 0, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (LocalDesign.current.modernTiles) {
        Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent), elevation = CardDefaults.cardElevation(tileShadow())) {
            val on = tileOn(modernBase(m))
            Column(Modifier.fillMaxWidth().heightIn(min = 132.dp).background(modernBrush(modernBase(m))).padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    EmojiOrb(MODULE_EMOJI[m.key], m.icon, 48.dp, badge)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = on.copy(alpha = .85f))
                }
                Spacer(Modifier.height(10.dp))
                Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle ?: m.description, style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = .88f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        return
    }
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 132.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor(m)),
        border = tileBorder(m),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(Color(m.color)), contentAlignment = Alignment.Center) {
                    if (badge > 0) BadgedBox(badge = { Badge { Text(if (badge > 99) "99+" else "$badge") } }) { Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                    else Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
            }
            Spacer(Modifier.height(12.dp))
            Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle ?: m.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Kachel mit Inhalt (Termine, Aufgaben, Countdowns …) über die volle Breite. */
@Composable
fun ModuleDetailCard(m: AppModule, subtitle: String?, badge: Int, content: (@Composable ColumnScope.() -> Unit)?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tileContainerColor(m)),
        border = tileBorder(m),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (LocalDesign.current.modernTiles) Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(modernBrush(modernBase(m))), contentAlignment = Alignment.Center) {
                    val e = MODULE_EMOJI[m.key]
                    if (e != null) Text(e, fontSize = 21.sp) else Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
                } else Box(Modifier.size(38.dp).clip(MaterialTheme.shapes.medium).background(Color(m.color)), contentAlignment = Alignment.Center) {
                    Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(21.dp))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (content != null && subtitle != null) Text(subtitle.lineSequence().first(), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (badge > 0) Badge { Text(if (badge > 99) "99+" else "$badge") }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
            }
            Column(Modifier.padding(top = 10.dp)) {
                if (content != null) content()
                else Text(subtitle ?: m.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Listenzeile als Alternative zur Kachel. */
@Composable
fun ModuleRow(m: AppModule, subtitle: String?, badge: Int = 0, onClick: () -> Unit) =
    IconRow(m.icon, Color(m.color), m.title, subtitle ?: m.description, badge, emoji = MODULE_EMOJI[m.key], onClick = onClick)

/** Gemeinsame Zeile: farbiges Symbolfeld, Titel, eine Zeile Info, Pfeil – für Module und Einstellungen unter „Mehr“. */
@Composable
fun IconRow(icon: ImageVector, color: Color, title: String, subtitle: String?, badge: Int = 0, emoji: String? = null, onClick: () -> Unit) {
    val modern = LocalDesign.current.modernTiles
    ListItem(
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        leadingContent = {
            if (modern) Box(Modifier.size(42.dp).clip(MaterialTheme.shapes.medium).background(modernBrush(color)), contentAlignment = Alignment.Center) {
                if (emoji != null) Text(emoji, fontSize = 22.sp) else Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            } else Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(color), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (badge > 0) Badge { Text("$badge") }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick),
    )
}

/**
 * Bereiche als Kacheln, je Kachel in eigener Darstellung ([TileStyle]): Symbole stehen zu mehreren in einer Zeile
 * (wie „Zuletzt geöffnet“), kleine Kacheln paarweise, Listenzeilen, breite Kacheln und Kacheln mit Inhalt allein.
 * Optional mit Themen-Überschriften.
 */
@Composable
fun ModuleSections(
    modules: List<AppModule>,
    styleOf: (String) -> de.reuschlerit.familyplaner.ui.theme.TileStyle,
    subtitles: Map<String, String> = emptyMap(),
    badges: Map<String, Int> = emptyMap(),
    grouped: Boolean = true,
    iconColumns: Int = 4,
    content: Map<String, @Composable ColumnScope.() -> Unit> = emptyMap(),
    onOpen: (AppModule) -> Unit,
) {
    val groups: List<Pair<String?, List<AppModule>>> =
        if (grouped) ModuleCatalog.sections.map { sec -> sec to modules.filter { it.section == sec } }.filter { it.second.isNotEmpty() }
        else listOf(null to modules)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { (section, list) ->
            if (section != null) Text(section.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
            styledRows(list, styleOf, iconColumns).forEach { (style, row) ->
                when (style) {
                    de.reuschlerit.familyplaner.ui.theme.TileStyle.ICON -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { m -> ModuleIconTile(m, badges[m.key] ?: 0, Modifier.weight(1f)) { onOpen(m) } }
                        repeat(iconColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    de.reuschlerit.familyplaner.ui.theme.TileStyle.SMALL -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { m -> ModuleTile(m, subtitles[m.key], badges[m.key] ?: 0, Modifier.weight(1f)) { onOpen(m) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                    de.reuschlerit.familyplaner.ui.theme.TileStyle.WIDE -> row.forEach { m -> ModuleTile(m, subtitles[m.key], badges[m.key] ?: 0, Modifier.fillMaxWidth()) { onOpen(m) } }
                    de.reuschlerit.familyplaner.ui.theme.TileStyle.DETAIL -> row.forEach { m -> ModuleDetailCard(m, subtitles[m.key], badges[m.key] ?: 0, content[m.key]) { onOpen(m) } }
                    de.reuschlerit.familyplaner.ui.theme.TileStyle.LIST -> row.forEach { m -> ModuleRow(m, subtitles[m.key], badges[m.key] ?: 0) { onOpen(m) } }
                }
            }
        }
    }
}

/** Aufeinanderfolgende Symbole bzw. kleine Kacheln zu Zeilen bündeln, alles andere einzeln. */
fun styledRows(
    list: List<AppModule>, styleOf: (String) -> de.reuschlerit.familyplaner.ui.theme.TileStyle, iconColumns: Int,
): List<Pair<de.reuschlerit.familyplaner.ui.theme.TileStyle, List<AppModule>>> {
    val out = mutableListOf<Pair<de.reuschlerit.familyplaner.ui.theme.TileStyle, List<AppModule>>>()
    for (m in list) {
        val st = styleOf(m.key)
        val max = when (st) { de.reuschlerit.familyplaner.ui.theme.TileStyle.ICON -> iconColumns; de.reuschlerit.familyplaner.ui.theme.TileStyle.SMALL -> 2; else -> 1 }
        val last = out.lastOrNull()
        if (last != null && last.first == st && last.second.size < max) out[out.lastIndex] = st to (last.second + m)
        else out += st to listOf(m)
    }
    return out
}

/** Kleine Kachel nur mit Symbol und Namen (wie unter „Mehr“ → „Zuletzt geöffnet“). */
@Composable
fun ModuleIconTile(m: AppModule, badge: Int = 0, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val custom = LocalDesign.current.tileColors[m.key]
    if (LocalDesign.current.modernTiles) IconTile(m.icon, modernBase(m), m.title, badge, modifier, emoji = MODULE_EMOJI[m.key], onClick = onClick)
    else IconTile(m.icon, Color(m.color), m.title, badge, modifier,
        container = if (custom != null && custom != 0L) pastelOf(Color(custom), isAppDark()) else null, onClick = onClick)
}

/**
 * Symbol-Kachel: farbiges Symbol und Name darunter. Alle gleich hoch (Name immer zweizeilig reserviert)
 * und – in einer Zeile mit weight(1f) – gleich breit (0.14.3).
 */
@Composable
fun IconTile(icon: ImageVector, color: Color, title: String, badge: Int = 0, modifier: Modifier = Modifier, container: Color? = null, emoji: String? = null, onClick: () -> Unit) {
    if (LocalDesign.current.modernTiles) {
        Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = Color.Transparent, shadowElevation = tileShadow()) {
            Column(Modifier.fillMaxWidth().background(modernBrush(color)).padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                EmojiOrb(emoji, icon, 44.dp, badge)
                FitText(title, MaterialTheme.typography.labelMedium.copy(color = tileOn(color), fontWeight = FontWeight.Bold), Modifier.padding(top = 6.dp))
            }
        }
        return
    }
    Surface(
        onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large,
        color = container ?: MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.medium).background(color), contentAlignment = Alignment.Center) {
                if (badge > 0) BadgedBox(badge = { Badge { Text(if (badge > 99) "99+" else "$badge") } }) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                else Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            FitText(title, MaterialTheme.typography.labelMedium, Modifier.padding(top = 6.dp))
        }
    }
}

/**
 * Einzeilig und vollständig: Passt der Text nicht in die Breite, wird die Schrift schrittweise verkleinert
 * (bis höchstens 55 % der normalen Größe). Die Zeilenhöhe bleibt gleich, damit alle Kacheln gleich hoch sind.
 */
@Composable
fun FitText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    val base = style.fontSize
    var scale by androidx.compose.runtime.remember(text, base) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var ready by androidx.compose.runtime.remember(text, base) { androidx.compose.runtime.mutableStateOf(false) }
    Text(
        text, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        style = style.copy(fontSize = base * scale, lineHeight = style.lineHeight),
        modifier = modifier.fillMaxWidth().drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            if (r.didOverflowWidth && scale > 0.56f) scale -= 0.05f else ready = true
        },
    )
}

/** Symbol-Kacheln in Zeilen zu je [columns], letzte Zeile links bündig (gleich breite Kacheln). */
@Composable
fun <T> IconTileGrid(items: List<T>, columns: Int, tile: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns.coerceAtLeast(1)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Zeilen bilden: breite Kacheln allein, schmale paarweise nebeneinander. */
fun tileRows(list: List<AppModule>, wide: Set<String>): List<List<AppModule>> {
    val rows = mutableListOf<List<AppModule>>()
    var pending: AppModule? = null
    for (m in list) {
        if (m.key in wide) { pending?.let { rows += listOf(it) }; pending = null; rows += listOf(m) }
        else if (pending == null) pending = m
        else { rows += listOf(pending, m); pending = null }
    }
    pending?.let { rows += listOf(it) }
    return rows
}
