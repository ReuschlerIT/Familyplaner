package de.reuschlerit.familyplaner.shared

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * „Heute“-Ansicht eines Kindes, festgelegt von den Eltern (0.8.0).
 * [order] = Kacheln in dieser Reihenfolge (Schlüssel wie in der App-Kachelliste), [hidden] = ausgeblendete Kacheln,
 * [hiddenWidgets] = ausgeblendete Bausteine oben auf der Seite (siehe [HomeLayouts.WIDGETS]),
 * [locked] = das Kind darf die Ansicht nicht selbst ändern.
 */
@Serializable
data class HomeLayoutData(
    val memberId: String,
    val order: List<String> = emptyList(),
    val hidden: List<String> = emptyList(),
    val hiddenWidgets: List<String> = emptyList(),
    val locked: Boolean = true,
    /** Veraltet (0.8.5): Infoscreens sind seit 0.8.6 eigene Geräte mit der Rolle DEVICE. */
    val infoscreen: Boolean = false,
    /** Aussehen eines Infoscreen-Geräts (Rolle DEVICE); legen nur die Eltern fest, das Tablet selbst hat keine Einstellungen. */
    val info: InfoscreenConfig = InfoscreenConfig(),
) {
    companion object {
        fun idFor(memberId: String): String = UUID.nameUUIDFromBytes("home_layout:$memberId".toByteArray()).toString()
    }
}

object HomeLayouts {
    /** Bausteine oben auf der normalen „Heute“-Seite: Schlüssel → Bezeichnung. */
    val WIDGETS: List<Pair<String, String>> = listOf(
        "status" to "Status-Leiste (Bin unterwegs, Bin da …)",
        "level" to "Level-Karte",
        "weather" to "Wetter",
    )

    /** Karten im Kinder-Modus (Reihenfolge = Standard). Der SOS-Knopf bleibt immer sichtbar. */
    val KID_CARDS: List<Pair<String, String>> = listOf(
        "level" to "Level-Karte",
        "stickers" to "Knopf „Mein Stickeralbum“",
        "meal" to "Heutiges Essen",
        "countdown" to "Countdowns",
        "tasks" to "Meine Aufgaben",
        "rides" to "Wer holt mich ab?",
        "where" to "Wo ist …?",
        "school" to "Schule heute",
        "buttons" to "Knöpfe Chat, Wünsche, Geld",
        "shopping" to "Einkaufsliste",
        "calls" to "Knopf „Anrufen“",
    )

    const val KID_PREFIX = "kid:"

    /** Karten des Infoscreens (Wand-Tablet), Reihenfolge = Standard. In order/hidden mit [INFO_PREFIX]. */
    val INFO_CARDS: List<Pair<String, String>> = listOf(
        "clock" to "Uhr und Datum",
        "weather" to "Wetter",
        "today" to "Termine heute",
        "week" to "Nächste 7 Tage",
        "tasks" to "Offene Aufgaben",
        "meals" to "Essensplan heute und morgen",
        "shopping" to "Einkaufsliste",
        "members" to "Wer ist wo (Status)",
        "pins" to "Pinnwand",
        "timetable" to "Stundenplan heute",
        "map" to "Karte mit Standorten",
        "calls" to "Anrufen",
        "dayplan" to "Tagesablauf (Kinder)",
    ) + InfoApps.ALL.map { (m, title, icon) -> InfoApps.key(m) to "$icon $title" }

    /** Seit 0.8.8 neue Karten: erst sichtbar, wenn ein Elternteil sie einschaltet. Bereichs-Kacheln (0.9.4) ebenso. */
    val INFO_DEFAULT_OFF = setOf("timetable", "map", "calls", "dayplan") + InfoApps.MODULES.map { InfoApps.key(it) }

    const val INFO_PREFIX = "info:"

    /** Alle Infoscreen-Karten in der festgelegten Reihenfolge, mit Sichtbarkeit. */
    fun infoCardsAll(l: HomeLayoutData?): List<Pair<String, Boolean>> {
        val all = INFO_CARDS.map { it.first }
        val hidden = l?.hidden.orEmpty()
        // Bis 0.9.3 gab es die Sammelkachel „Weitere Bereiche“ (apps) mit einer Liste von Bereichen:
        // war sie sichtbar, werden daraus an ihrer Stelle einzelne Bereichs-Kacheln.
        val legacyApps = l?.info?.apps.orEmpty().mapNotNull { n -> InfoApps.MODULES.firstOrNull { it.name == n } }.map { InfoApps.key(it) }
        val legacyVisible = l != null && INFO_PREFIX + "apps" in l.order && INFO_PREFIX + "apps" !in hidden
        val ordered = l?.order.orEmpty().filter { it.startsWith(INFO_PREFIX) }.map { it.removePrefix(INFO_PREFIX) }
            .flatMap { if (it == "apps") (if (legacyVisible) legacyApps else emptyList()) else listOf(it) }
            .filter { it in all }.distinct()
        return (ordered + (all - ordered.toSet())).map { k ->
            k to (INFO_PREFIX + k !in hidden && (k in ordered || k !in INFO_DEFAULT_OFF))
        }
    }

    /** Sichtbare Infoscreen-Karten in der festgelegten Reihenfolge. */
    fun infoCards(l: HomeLayoutData?): List<String> = infoCardsAll(l).filter { it.second }.map { it.first }

    /** Bereiche, die es als eigene Kachel gibt (privat oder heikel: Chat, Periodenkalender, Haushaltsbuch, Abos, Codes, Spiele nicht). */
    val INFO_APPS: List<Module> get() = InfoApps.MODULES

    /**
     * Rechte eines Infoscreens passend zu seinen Karten: nur lesen; Aufgaben abhaken und Einkaufsliste ergänzen
     * nur, wenn das bei der Karte erlaubt ist; Anrufen nur mit Anruf-Karte.
     */
    fun devicePermissions(l: HomeLayoutData?): Map<Module, PermissionLevel> {
        val cards = infoCards(l).toSet()
        val cfg = l?.info ?: InfoscreenConfig()
        val out = mutableMapOf<Module, PermissionLevel>()
        fun read(m: Module) { if (out[m] == null) out[m] = PermissionLevel.READ }
        read(Module.HOME); read(Module.WEATHER); read(Module.HOLIDAYS)
        if ("today" in cards || "week" in cards) read(Module.CALENDAR)
        if ("tasks" in cards) out[Module.TASKS] = if (cfg.card("tasks").interact) PermissionLevel.WRITE else PermissionLevel.READ
        if ("shopping" in cards) out[Module.SHOPPING] = if (cfg.card("shopping").interact) PermissionLevel.WRITE else PermissionLevel.READ
        if ("meals" in cards) read(Module.MEALS)
        if ("pins" in cards) read(Module.PINBOARD)
        if ("timetable" in cards) read(Module.TIMETABLE)
        if ("members" in cards || "map" in cards) read(Module.MAP)
        if ("calls" in cards) out[Module.CALLS] = PermissionLevel.WRITE
        // Tagesablauf: Kinder haken am Infoscreen ab, wenn erlaubt (nur das Abhaken, siehe Server)
        if ("dayplan" in cards) out[Module.DAY_PLANS] = if (cfg.card("dayplan").interact) PermissionLevel.WRITE else PermissionLevel.READ
        if (cfg.motionEntity != null) read(Module.SMART_HOME)
        // Bilderrahmen: Fotos und Videos der Galerie (nur lesen)
        if (cfg.mode == "FRAME") read(Module.GALLERY)
        cards.mapNotNull { InfoApps.moduleOf(it) }.forEach { m ->
            // Smart-Home: schalten nur, wenn bei der Kachel „Bedienen erlaubt“ an ist
            if (m == Module.SMART_HOME && cfg.card(InfoApps.key(m)).interact) out[m] = PermissionLevel.WRITE else read(m)
        }
        return Module.entries.associateWith { out[it] ?: PermissionLevel.NONE }
    }

    /** Kinder-Modus-Karten in der festgelegten Reihenfolge, ohne ausgeblendete. */
    fun kidCards(l: HomeLayoutData?): List<String> {
        val all = KID_CARDS.map { it.first }
        if (l == null) return all
        val ordered = l.order.filter { it.startsWith(KID_PREFIX) }.map { it.removePrefix(KID_PREFIX) }.filter { it in all }
        return (ordered + (all - ordered.toSet())).filter { KID_PREFIX + it !in l.hidden }
    }
}

/**
 * Aussehen des Infoscreens (Wand-Tablet). Werte wie in den App-Einstellungen „Design“:
 * [theme] LIGHT, DARK, NIGHT (nachts dunkel) oder SKY (Wetter-Blau), [accent] Name einer Akzentfarbe, [corners] ROUND/SOFT/SHARP,
 * [background] NONE, COLOR, GRADIENT, IMAGE (Foto [bgImageMediaId]) oder WEATHER (Himmel zum aktuellen Wetter).
 */
/**
 * 0.16.2: Fernbefehle der Eltern an einen Infoscreen („App starten“, „App aktualisieren“). Sie reisen als
 * Benachrichtigung mit eigenem Link; der Infoscreen führt sie aus und zeigt nichts an.
 */
object DeviceCommands {
    const val START = "START"
    const val UPDATE = "UPDATE"
    /** 0.19.7: Display aus- und wieder einschalten. */
    const val SCREEN_OFF = "SCREEN_OFF"
    const val SCREEN_ON = "SCREEN_ON"
    /** 0.19.10: Fixierung (Kioskmodus) lösen und wieder setzen. */
    const val UNLOCK = "UNLOCK"
    const val LOCK = "LOCK"
    const val LINK = "familyplaner://device/"
    val ALL = listOf(START, UPDATE, SCREEN_OFF, SCREEN_ON, UNLOCK, LOCK)

    /** Großschreibung egal; unbekannt = null. */
    fun normalize(action: String): String? = action.uppercase().takeIf { it in ALL }
    fun link(action: String) = LINK + action.lowercase()
    fun parse(deepLink: String): String? = if (deepLink.startsWith(LINK)) normalize(deepLink.removePrefix(LINK)) else null
}

@Serializable
data class InfoscreenConfig(
    val theme: String = "LIGHT",
    val accent: String = "GREEN",
    val corners: String = "ROUND",
    val background: String = "WEATHER",
    val bgColor: Long = 0xFFDCEBFF,
    val bgColor2: Long = 0xFFFCE4EC,
    val bgImageMediaId: String? = null,
    /** Abdeckung über Bild und Wetterhimmel (0 = keine). */
    val bgDim: Float = 0.35f,
    val weatherStyle: String = "REAL",
    val animateWeather: Boolean = true,
    /** Tage in der Wettervorhersage (0 = nur aktuelles Wetter). */
    val forecastDays: Int = 4,
    /** Schriftgröße (1 = normal). */
    val textScale: Float = 1.2f,
    /** Mindestbreite einer Karte in dp: kleiner = mehr Spalten. */
    val cardWidth: Int = 340,
    /** Deckkraft der Karten (0,5 = halb durchsichtig, 1 = voll). */
    val cardAlpha: Float = 0.92f,
    /** Eigene Kartenfarbe (ARGB) oder null = passend zum Design. */
    val cardColor: Long? = null,
    /** Überschrift neben der Uhr (leer = Familienname). */
    val title: String = "",
    val showSeconds: Boolean = false,
    /** Höchstzahl Einträge je Karte. */
    val maxItems: Int = 10,
    /** Nachtruhe von/bis (volle Stunde, -1 = aus): Bildschirm wird abgedunkelt. */
    val nightFrom: Int = -1,
    val nightTo: Int = -1,
    val nightDim: Float = 0.7f,
    /** Nur für diese Person (z. B. Kinderzimmer) oder null = ganze Familie. */
    val forMemberId: String? = null,
    /** Datum oben in der Mitte statt neben der Uhr. */
    val dateCentered: Boolean = false,
    /** Schriftfarbe von Uhr, Datum und Überschrift (ARGB) oder null = passend zum Design. */
    val headerColor: Long? = null,
    /** Spalten des Rasters; Kartenbreite und -höhe zählen in Spalten bzw. Zeilen. */
    val columns: Int = 3,
    /** Höhe einer Zeile in dp (für Karten mit fester Höhe). */
    val rowHeight: Int = 200,
    /** Einstellungen je Karte (Schlüssel wie in [HomeLayouts.INFO_CARDS]). */
    val cards: Map<String, InfoCardOptions> = emptyMap(),
    /** Bereiche (Module-Namen) für die Karte „Weitere Bereiche“, siehe [HomeLayouts.INFO_APPS]. */
    val apps: List<String> = emptyList(),
    /** Karte: AUTO (moderne Karte, auf alten Tablets automatisch die einfache) oder SIMPLE (immer die einfache). */
    val mapMode: String = "AUTO",
    /** 0.10.0: Bewegungsmelder aus Home Assistant (binary_sensor.…), der den Bildschirm aufweckt; null = aus. */
    val motionEntity: String? = null,
    /** So lange bleibt der Bildschirm nach der letzten Bewegung hell (Minuten). */
    val motionMinutes: Int = 5,
    /** NIGHT = nur in der Nachtruhe, ALWAYS = immer dunkel ohne Bewegung. */
    val motionMode: String = "NIGHT",
    // ---- 0.16.0: Digitaler Bilderrahmen ----
    /** INFO = Infoscreen, FRAME = Bilderrahmen (Fotos und Videos aus der Galerie, Uhr/Datum/Name bleiben). */
    val mode: String = "INFO",
    /** Alben für den Bilderrahmen (leer = alle Alben, die der Infoscreen sehen darf). */
    val frameAlbums: List<String> = emptyList(),
    /** Sekunden je Foto. */
    val frameSeconds: Int = 12,
    /** Übergang, siehe [PhotoFrames.TRANSITIONS]. */
    val frameTransition: String = "MIX",
    val frameShuffle: Boolean = true,
    val frameVideos: Boolean = true,
    val frameVideoSound: Boolean = false,
    /** FILL = Bildschirm füllen (zuschneiden), FIT = ganzes Bild zeigen. */
    val frameFit: String = "FILL",
    /** Antippen zeigt für eine Minute den Infoscreen. */
    val frameTapInfo: Boolean = true,
    // ---- 0.19.7: Display aus (Nachtmodus) ----
    /** Display ganz ausschalten von/bis (Minuten seit Mitternacht, über Mitternacht möglich, -1 = nie). */
    val screenOffFrom: Int = -1,
    val screenOffTo: Int = -1,
    // ---- 0.20.0: Vollbild-Uhr ----
    /** OFF, ALWAYS oder TIMES (nur von [clockFrom] bis [clockTo]), siehe [InfoClocks.MODES]. */
    val clockMode: String = "OFF",
    /** Minuten seit Mitternacht, über Mitternacht möglich. */
    val clockFrom: Int = 20 * 60,
    val clockTo: Int = 7 * 60,
    /** Aussehen, siehe [InfoClocks.STYLES]. */
    val clockStyle: String = "DIGITAL",
    val clockBg: Long = 0xFF000000,
    /** Farbe von Ziffern und Zeigern (ARGB) oder null = passend zum Hintergrund. */
    val clockFg: Long? = null,
    val clockDate: Boolean = true,
    val clockSeconds: Boolean = false,
    /** 0.20.2: aktuelles Wetter als Icon neben dem Datum. */
    val clockWeather: Boolean = false,
) {
    /** Zeigt der Infoscreen um diese Zeit (Minuten seit Mitternacht) die Vollbild-Uhr? */
    fun isClock(minute: Int): Boolean = when (clockMode) {
        "ALWAYS" -> true
        "TIMES" -> if (clockFrom <= clockTo) minute in clockFrom until clockTo else minute >= clockFrom || minute < clockTo
        else -> false
    }

    fun card(key: String): InfoCardOptions = cards[key] ?: InfoCardOptions()

    /** Werte in sinnvolle Grenzen bringen (der Server speichert nur bereinigte Einstellungen). */
    fun sanitized(): InfoscreenConfig = copy(
        theme = theme.take(10), accent = accent.take(20), corners = corners.take(10), background = background.take(10),
        bgImageMediaId = bgImageMediaId?.take(40), bgDim = bgDim.coerceIn(0f, 0.9f), weatherStyle = weatherStyle.take(10),
        forecastDays = forecastDays.coerceIn(0, 7), textScale = textScale.coerceIn(0.7f, 2.2f), cardWidth = cardWidth.coerceIn(220, 700),
        cardAlpha = cardAlpha.coerceIn(0.3f, 1f), title = title.trim().take(60), maxItems = maxItems.coerceIn(3, 30),
        nightFrom = nightFrom.coerceIn(-1, 23), nightTo = nightTo.coerceIn(-1, 23), nightDim = nightDim.coerceIn(0f, 0.95f),
        forMemberId = forMemberId?.take(40), columns = columns.coerceIn(1, 6), rowHeight = rowHeight.coerceIn(80, 600),
        cards = cards.filterKeys { k -> HomeLayouts.INFO_CARDS.any { it.first == k } }
            .mapValues { (_, o) -> o.copy(width = o.width.coerceIn(1, 6), height = o.height.coerceIn(0, 6)) },
        apps = apps.distinct().filter { n -> HomeLayouts.INFO_APPS.any { it.name == n } },
        mapMode = if (mapMode == "SIMPLE") "SIMPLE" else "AUTO",
        motionEntity = motionEntity?.trim()?.takeIf { Regex("^binary_sensor\\.[a-z0-9_]+$").matches(it) },
        motionMinutes = motionMinutes.coerceIn(1, 60),
        motionMode = if (motionMode == "ALWAYS") "ALWAYS" else "NIGHT",
        mode = if (mode == "FRAME") "FRAME" else "INFO",
        frameAlbums = frameAlbums.map { it.take(40) }.distinct().take(50),
        frameSeconds = frameSeconds.coerceIn(3, 600),
        frameTransition = frameTransition.takeIf { t -> PhotoFrames.TRANSITIONS.any { it.first == t } } ?: "MIX",
        frameFit = if (frameFit == "FIT") "FIT" else "FILL",
        screenOffFrom = screenOffFrom.coerceIn(-1, 1439), screenOffTo = screenOffTo.coerceIn(-1, 1439),
        clockMode = clockMode.takeIf { m -> InfoClocks.MODES.any { it.first == m } } ?: "OFF",
        clockFrom = clockFrom.coerceIn(0, 1439), clockTo = clockTo.coerceIn(0, 1439),
        clockStyle = clockStyle.takeIf { s -> InfoClocks.STYLES.any { it.first == s } } ?: "DIGITAL",
    )

    /** Gibt es feste Zeiten für „Display aus“? */
    val hasScreenOffTimes: Boolean get() = screenOffFrom >= 0 && screenOffTo >= 0 && screenOffFrom != screenOffTo

    /** Letzter Wechsel (Beginn oder Ende der Display-aus-Zeit) bis [now] bzw. der nächste danach; null = keine Zeiten. */
    private fun screenSwitches(now: Long, zone: ZoneId): List<Long> {
        if (!hasScreenOffTimes) return emptyList()
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (-1L..1L).flatMap { d ->
            listOf(screenOffFrom, screenOffTo).map { m -> day.plusDays(d).atTime(m / 60, m % 60).atZone(zone).toInstant().toEpochMilli() }
        }.sorted()
    }
    fun nextScreenSwitch(now: Long, zone: ZoneId): Long? = screenSwitches(now, zone).firstOrNull { it > now }

    /**
     * Soll das Display jetzt aus sein? Ein Befehl der Eltern ([manualOff], gegeben um [manualAt]) gilt bis zum nächsten
     * Wechsel der festen Zeiten, ohne feste Zeiten bis zum nächsten Befehl.
     */
    fun isScreenOff(now: Long, zone: ZoneId, manualOff: Boolean?, manualAt: Long): Boolean {
        val last = screenSwitches(now, zone).lastOrNull { it <= now }
        if (manualOff != null && (last == null || manualAt >= last)) return manualOff
        if (!hasScreenOffTimes) return false
        val t = Instant.ofEpochMilli(now).atZone(zone).let { it.hour * 60 + it.minute }
        return if (screenOffFrom < screenOffTo) t in screenOffFrom until screenOffTo else t >= screenOffFrom || t < screenOffTo
    }

    /** Ist gerade Nachtruhe (Stunde 0..23)? */
    fun isNight(hour: Int): Boolean {
        if (nightFrom < 0 || nightTo < 0 || nightFrom == nightTo) return false
        return if (nightFrom < nightTo) hour in nightFrom until nightTo else hour >= nightFrom || hour < nightTo
    }

    /**
     * Bildschirm dunkel? Mit Bewegungsmelder: dunkel, solange seit [motionMinutes] niemand vorbeiging –
     * im Modus NIGHT nur während der Nachtruhe, im Modus ALWAYS immer. Ohne Bewegungsmelder wie bisher die Nachtruhe.
     */
    fun isDark(hour: Int, lastMotionAt: Long?, now: Long): Boolean {
        val night = isNight(hour)
        if (motionEntity == null) return night
        if (motionMode != "ALWAYS" && !night) return false
        return lastMotionAt == null || now - lastMotionAt > motionMinutes * 60_000L
    }
}

/** Einstellungen einer Infoscreen-Karte. */
@Serializable
data class InfoCardOptions(
    /** Breite in Spalten. */
    val width: Int = 1,
    /** Höhe in Zeilen, 0 = so hoch wie der Inhalt. */
    val height: Int = 0,
    /** Bilder zeigen (Essensplan, Pinnwand) bzw. Profilbilder (Aufgaben, Wer ist wo). */
    val images: Boolean = true,
    /** Bedienen erlaubt: Aufgaben abhaken, Einkaufsliste ergänzen und abhaken. */
    val interact: Boolean = false,
    /** Auswahl je Kachel (0.10.0): Wohnort bei der Müllabfuhr. null = alle. */
    val place: String? = null,
)


/**
 * Raster des Infoscreens: Kacheln werden der Reihe nach an die erste freie Stelle (von oben links) gesetzt.
 * So stapeln sich kleine Kacheln neben einer hohen Kachel, und alle Kanten liegen auf dem Raster.
 */
object InfoGridPacker {
    data class Cell(val row: Int, val col: Int)

    /** [sizes]: Breite (Spalten) und Höhe (Zeilen, mindestens 1) je Kachel. Ergebnis: linke obere Zelle je Kachel. */
    fun pack(cols: Int, sizes: List<Pair<Int, Int>>): List<Cell> {
        val c = cols.coerceAtLeast(1)
        val used = mutableListOf<BooleanArray>()
        fun free(r: Int, col: Int) = r >= used.size || !used[r][col]
        return sizes.map { (w0, h0) ->
            val w = w0.coerceIn(1, c)
            val h = h0.coerceAtLeast(1)
            var r = 0
            var found: Cell? = null
            while (found == null) {
                for (col in 0..c - w) {
                    if ((r until r + h).all { rr -> (col until col + w).all { cc -> free(rr, cc) } }) { found = Cell(r, col); break }
                }
                if (found == null) r++
            }
            while (used.size < found.row + h) used += BooleanArray(c)
            for (rr in found.row until found.row + h) for (cc in found.col until found.col + w) used[rr][cc] = true
            found
        }
    }

    /** Anzahl belegter Zeilen. */
    fun rows(cells: List<Cell>, sizes: List<Pair<Int, Int>>): Int =
        cells.indices.maxOfOrNull { cells[it].row + sizes[it].second.coerceAtLeast(1) } ?: 0
}

/** 0.16.0: Digitaler Bilderrahmen auf dem Infoscreen. */
object PhotoFrames {
    /** Übergänge (Schlüssel → Anzeige). MIX wechselt zufällig zwischen allen. */
    val TRANSITIONS: List<Pair<String, String>> = listOf(
        "MIX" to "Gemischt", "FADE" to "Überblenden", "SLIDE" to "Schieben", "ZOOM" to "Zoomen", "KEN_BURNS" to "Langsamer Schwenk", "FLIP" to "Drehen",
    )
    val EFFECTS: List<String> get() = TRANSITIONS.map { it.first }.filter { it != "MIX" }

    /**
     * Wiedergabeliste: Fotos (und auf Wunsch Videos) der gewählten Alben (leer = alle), neueste zuerst.
     * Zufällige Reihenfolge: siehe [ShuffleDeck].
     */
    fun playlist(photos: List<Pair<String, PhotoData>>, cfg: InfoscreenConfig): List<Pair<String, PhotoData>> =
        photos.filter { (_, p) -> (cfg.frameAlbums.isEmpty() || p.albumId in cfg.frameAlbums) && (cfg.frameVideos || p.kind == PhotoKind.IMAGE) }
            .sortedWith(compareByDescending<Pair<String, PhotoData>> { it.second.takenAt ?: 0 }.thenBy { it.first })

    /**
     * 0.16.1: Position des nächsten Eintrags nach [lastId]. Ändert sich die Liste (Abgleich), geht es hinter dem
     * zuletzt gezeigten Foto weiter statt an einer zufälligen Stelle; ist es weg, von vorn.
     */
    fun nextIndex(ids: List<String>, lastId: String?): Int {
        if (ids.isEmpty()) return -1
        val i = ids.indexOf(lastId)
        return if (i < 0) 0 else (i + 1) % ids.size
    }

    /**
     * Zufällige Reihenfolge, über alle Alben gemischt (0.20.3): Erst wird das Album gewählt – große öfter, aber je länger eines
     * nicht dran war, desto eher –, dann daraus ein Bild. Je Album kommt jedes Bild einmal dran, bevor sich eines wiederholt.
     * So läuft auch ein neu dazugekommenes Album nicht am Stück durch.
     * [history] = Zeilen aus [line] bzw. [lines] (älteste zuerst), damit es nach einem Neustart weitergeht.
     */
    class ShuffleDeck(history: List<String>, private val random: kotlin.random.Random = kotlin.random.Random.Default) {
        /** In der laufenden Runde ihres Albums gezeigt: Bild → Album. */
        private val seen = LinkedHashMap<String, String>()
        private val recent = ArrayDeque<String>()
        val lastId: String? get() = recent.lastOrNull()

        init {
            // Zeile ohne Album (0.20.2 oder frühere Runde): zählt nur als „kürzlich gezeigt“
            history.forEach { l -> if ('\t' in l) shown(l.substringBefore('\t'), l.substringAfter('\t')) else remember(l) }
        }

        /** Nächstes Bild aus [photos] (Bild, Album). */
        fun pick(photos: List<Pair<String, String>>): String? {
            if (photos.isEmpty()) return null
            val albums = photos.groupBy({ it.second }, { it.first })
            val avoid = recent.takeLast((photos.size / 3).coerceIn(1, RECENT)).toSet()
            // Je Album: was in seiner Runde noch fehlt (sonst neue Runde), ohne die zuletzt gezeigten
            fun open(skip: Set<String>) = albums.mapValues { (album, ids) ->
                ids.filter { seen[it] != album }.ifEmpty { ids }.filter { it !in skip }
            }.filterValues { it.isNotEmpty() }
            val open = open(avoid).ifEmpty { open(setOfNotNull(lastId)) }
            if (open.isEmpty()) return photos.map { it.first }.let { all -> all.filter { it != lastId }.ifEmpty { all } }.random(random)
            val albumOf = photos.toMap()
            val lastAt = HashMap<String, Int>()
            recent.forEachIndexed { i, id -> albumOf[id]?.let { lastAt[it] = i } }
            val album = open.keys.maxBy { a ->
                val waited = recent.size - (lastAt[a] ?: -1)
                kotlin.math.sqrt(albums.getValue(a).size.toDouble()) * waited * (0.5 + random.nextDouble())
            }
            return open.getValue(album).random(random)
        }

        /** [id] aus [album] wurde gezeigt. */
        fun shown(id: String, album: String) {
            if (seen[id] == album) seen.values.removeAll { it == album }   // neue Runde dieses Albums
            seen.remove(id)
            seen[id] = album
            remember(id)
        }

        private fun remember(id: String) {
            recent += id
            if (recent.size > RECENT) recent.removeFirst()
        }

        /** Alles Nötige zum Weitermachen, kurz gefasst. */
        fun lines(): List<String> {
            val late = recent.toSet()
            return seen.filterKeys { it !in late }.map { line(it.key, it.value) } +
                recent.mapIndexed { i, id -> seen[id]?.takeIf { recent.lastIndexOf(id) == i }?.let { line(id, it) } ?: id }
        }

        companion object {
            private const val RECENT = 100
            fun line(id: String, album: String) = "$id\t$album"
        }
    }

    /** Effekt für den [index]-ten Wechsel (bei MIX abwechselnd, ohne zweimal denselben hintereinander). */
    fun effect(transition: String, index: Int): String =
        if (transition != "MIX") transition else EFFECTS[Math.floorMod(index * 7 + index / EFFECTS.size, EFFECTS.size)]
}
