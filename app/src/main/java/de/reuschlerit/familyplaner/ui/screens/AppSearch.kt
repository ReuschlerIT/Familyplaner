package de.reuschlerit.familyplaner.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.ContentSearch
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.shared.RecordTypes
import de.reuschlerit.familyplaner.shared.Role
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.MemberAvatar
import de.reuschlerit.familyplaner.ui.home.IconRow
import de.reuschlerit.familyplaner.ui.home.ModuleCatalog
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Ein Treffer der App-Suche: Bereich oder Einstellung, mit Suchwörtern. */
data class SearchEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Long,
    val route: String,
    val keywords: String = "",
)

/** Wie ein gefundener Inhalt angezeigt und geöffnet wird. */
internal data class ContentKind(val label: String, val icon: ImageVector, val color: Long, val route: (String, JsonObject) -> String)

object AppSearch {
    /** Zusätzliche Suchwörter je Kachel (Schlüssel aus [ModuleCatalog]). */
    private val moduleWords = mapOf(
        "calendar" to "termine termin datum woche monat geburtstag arzt verabredung",
        "tasks" to "aufgaben haushalt erledigen sterne punkte todo putzen",
        "routines" to "routine morgen abend zähne erinnerung wecker",
        "dayplans" to "tagesablauf bildplan morgens abends zähne putzen schultasche abhaken kinder",
        "shopping" to "einkaufen supermarkt liste kaufen laden vorschläge artikel",
        "pantry" to "vorrat kühlschrank vorratsschrank haltbarkeit mhd barcode scannen lebensmittel",
        "meals" to "essen kochen rezept mittag abendessen frühstück wochenplan kochbuch",
        "timetable" to "schule stunden fächer lehrer vertretung",
        "rides" to "fahren auto abholen bringen taxi",
        "scanner" to "scannen foto brief elternbrief kassenbon beleg texterkennung",
        "waste" to "müll mülltonne abfall abfuhr tonne gelber sack papier bio rest",
        "smarthome" to "smart home licht lampe steckdose home assistant szene automatik schalten",
        "departures" to "bus bahn haltestelle abfahrt fahrplan zug straßenbahn öpnv",
        "chat" to "nachricht schreiben whatsapp sprachnachricht foto",
        "calls" to "anruf anrufen telefon telefonieren sprechen klingeln",
        "pinboard" to "zettel notiz pinnwand",
        "map" to "standort karte wo ist gps",
        "gallery" to "fotos bilder videos alben",
        "birthdays" to "geburtstag geschenk party geschenkidee",
        "wishlist" to "wünsche wunsch geschenk",
        "games" to "spiele spielen quiz strichmännchen galgenmännchen tic tac toe tictactoe vier gewinnt vier in einer reihe insel computer",
        "level" to "level xp punkte rangliste ranking sticker album",
        "countdowns" to "countdown tage bis urlaub vorfreude",
        "polls" to "abstimmung umfrage familienrat entscheiden",
        "memories" to "kindermund zeitkapsel brief erinnerung sprüche",
        "sizes" to "kleidergröße schuhgröße größe kleidung",
        "holidays" to "ferien schulferien betreuung",
        "trips" to "urlaub reise packliste koffer",
        "weather" to "wetter regen sonne temperatur pollen radar",
        "babyfon" to "babyphone baby babyfon überwachen kinderzimmer schlafen weinen kamera mikrofon dormi",
        "cycle" to "periode periodenkalender zyklus menstruation tage fruchtbar eisprung",
        "medication" to "medikamente tabletten arzt termin pille",
        "emergency" to "notfall allergie arzt blutgruppe",
        "allowance" to "taschengeld geld sparen sparziel",
        "household" to "haushaltsbuch ausgaben einnahmen budget geld",
        "subscriptions" to "abo vertrag kündigen kündigungsfrist handyvertrag streaming",
        "codes" to "kundenkarte wlan passwort qr code",
        "guard" to "kindergeraete family link bildschirmzeit handyzeit sperren sperrzeit apps freigeben eltern pin kinderschutz lautlos klingeln live bildschirm kamera mein handy",
        "tickets" to "ticket fahrkarte deutschlandticket monatskarte schuelerticket bahn bus zug flug eintritt abo qr aztec",
        "serverhealth" to "server sicherung backup speicher update zustand",
    )

    fun entries(vm: FamilyViewModel): List<SearchEntry> {
        val parent = vm.isParent
        val kid = vm.me.value?.member?.kidMode == true
        val mods = ModuleCatalog.visible({ vm.canSee(it) }, parent).map {
            SearchEntry(it.title, it.description, it.icon, it.color, it.route, it.section + " " + moduleWords[it.key].orEmpty())
        }.toMutableList()
        // Anrufe: Eltern sehen die Kachel immer, Kinder nur mit Freigabe
        if (mods.none { it.route == "calls" } && vm.canCall()) {
            ModuleCatalog.all.first { it.key == "calls" }.let { mods += SearchEntry(it.title, it.description, it.icon, it.color, it.route, moduleWords["calls"].orEmpty()) }
        }
        val extra = buildList {
            add(SearchEntry("Startseite", "Übersicht", Icons.Default.Home, 0xFF2563EB, "home", "start übersicht home heute"))
            add(SearchEntry("Benachrichtigungen ansehen", "Alle Meldungen der letzten Zeit", Icons.Default.NotificationsActive, 0xFFD97706, "notifications", "meldungen mitteilungen glocke verlauf"))
            add(SearchEntry("Stickeralbum", "Sticker sammeln", Icons.Default.Collections, 0xFFF59E0B, "stickers", "sticker album sammeln kinder"))
            if (vm.canSee(Module.GAMES)) {
                add(SearchEntry("Tic-Tac-Toe", "Familienspiele", Icons.Default.Tag, 0xFF0EA5E9, "games", "tictactoe tic tac toe kreis kreuz x o"))
                add(SearchEntry("Vier in einer Reihe", "Familienspiele", Icons.Default.Circle, 0xFF0EA5E9, "games", "vier gewinnt connect four steine"))
                add(SearchEntry("Familien-Quiz", "Familienspiele", Icons.Default.Quiz, 0xFF0EA5E9, "games", "quiz fragen wissen"))
                add(SearchEntry("Strichmännchen", "Familienspiele", Icons.Default.Draw, 0xFF0EA5E9, "games", "galgenmännchen wort raten buchstaben"))
                add(SearchEntry("Mühle", "Familienspiele", Icons.Default.Circle, 0xFF0EA5E9, "games", "mühle muehle neun steine brettspiel"))
                add(SearchEntry("Sudoku", "Familienspiele", Icons.Default.Apps, 0xFF0EA5E9, "games", "sudoku zahlenrätsel rätsel 9x9"))
                add(SearchEntry("Wahrheit oder Pflicht", "Familienspiele", Icons.Default.Apps, 0xFF0EA5E9, "games", "wahrheit pflicht partyspiel fragen aufgaben"))
                add(SearchEntry("Schlangen-Party", "Familienspiele", Icons.Default.Apps, 0xFF22C55E, "arcade/snake", "schlange snake slither live mehrspieler wurm"))
                add(SearchEntry("Blocksturz", "Familienspiele", Icons.Default.Apps, 0xFFF97316, "arcade/blocks", "blöcke steine fallen reihen puzzle tetris"))
                add(SearchEntry("Flipper", "Familienspiele", Icons.Default.Apps, 0xFF8B5CF6, "arcade/pinball", "flipper pinball kugel bumper"))
                add(SearchEntry("Würfelglück", "Familienspiele", Icons.Default.Apps, 0xFFD97706, "games", "würfel kniffel yahtzee würfelspiel pasch full house"))
                add(SearchEntry("Haustier", "Familienspiele", Icons.Default.Apps, 0xFF0EA5E9, "petworld", "tierwelt tiere haustier tamagotchi tierbaby garten füttern"))
                add(SearchEntry("Zahlen-Rommé", "Familienspiele", Icons.Default.Apps, 0xFF0EA5E9, "games", "rommé romme rummy zahlensteine legespiel joker"))
                add(SearchEntry("Malen & Raten", "Familienspiele", Icons.Default.Draw, 0xFFDB2777, "games", "malen zeichnen raten montagsmaler bild wort"))
                add(SearchEntry("Stadt, Land, Fluss", "Familienspiele", Icons.Default.Apps, 0xFF059669, "games", "stadt land fluss buchstabe kategorien wörter"))
                add(SearchEntry("Wortsuche", "Familienspiele", Icons.Default.Apps, 0xFFEA580C, "games", "wörter buchstaben raster verbinden buchstabensalat"))
                add(SearchEntry("Raus mit dir!", "Familienspiele", Icons.Default.Apps, 0xFFE11D48, "games", "würfeln figuren mensch ärgere dich nicht ludo laufspiel rauswerfen brettspiel"))
                add(SearchEntry("Labyrinth-Rennen", "Familienspiele", Icons.Default.Apps, 0xFF16A34A, "games", "irrgarten labyrinth rennen weg"))
                add(SearchEntry("Schätz-Duell", "Familienspiele", Icons.Default.Apps, 0xFF4338CA, "games", "schätzen zahlen raten duell"))
                add(SearchEntry("Entweder – Oder", "Familienspiele", Icons.Default.Apps, 0xFF6D28D9, "games", "entscheidung fragen entweder oder"))
                add(SearchEntry("Geheimwort", "Familienspiele", Icons.Default.Apps, 0xFF7C3AED, "games", "geheimwort bluffen wort hinweis abstimmen spion detektiv"))
                add(SearchEntry("Kartenstapel", "Familienspiele", Icons.Default.Apps, 0xFF0F766E, "games", "karten kartenspiel farbe zahl ablegen aussetzen ziehen uno mau"))
                add(SearchEntry("Foto-Rätsel", "Familienspiele", Icons.Default.Apps, 0xFF0284C7, "games", "foto bild rätsel zoom galerie erkennen raten"))
                add(SearchEntry("Zahlenschieber", "Familienspiele", Icons.Default.Apps, 0xFFEA580C, "arcade/slider", "zahlen schieben verdoppeln 2048 puzzle"))
                add(SearchEntry("Schiebepuzzle", "Familienspiele", Icons.Default.Apps, 0xFFB45309, "arcade/puzzle", "schieben puzzle zahlen foto bild galerie 15er lücke steine"))
                add(SearchEntry("Turmbau", "Familienspiele", Icons.Default.Apps, 0xFF0EA5E9, "arcade/stack", "turm blöcke stapeln stack"))
                add(SearchEntry("Schatzsuche auf See", "Familienspiele", Icons.Default.Apps, 0xFF1D4ED8, "games", "schiffe versenken schatz truhe meer fernrohr"))
                add(SearchEntry("Familien-Paare", "Familienspiele", Icons.Default.Apps, 0xFF6366F1, "games", "paare memory karten gedächtnis fotos galerie"))
                add(SearchEntry("Dame", "Familienspiele", Icons.Default.Circle, 0xFF0EA5E9, "games", "dame checkers brettspiel springen"))
            }
            if (vm.canSee(Module.MEALS)) add(SearchEntry("Essenswünsche", "Was die Kinder gern essen möchten", Icons.Default.Restaurant, 0xFFC2410C, "meals/wishes", "wunsch essen kinder lieblingsessen"))
            if (vm.canSee(Module.WEATHER)) add(SearchEntry("Wetter-Orte", "Urlaubsorte und weitere Orte fürs Wetter", Icons.Default.Place, 0xFFEAB308, "weather-places", "ort orte urlaubsort wetter stadt"))
            if (vm.canSee(Module.SMART_HOME) && parent) add(SearchEntry("Szenen & Automatik", "Smart-Home: mehrere Geräte auf einen Tipp, Licht nach Ort", Icons.Default.AutoMode, 0xFF0D9488, "smarthome/rules", "szene gute nacht automatik heimkommen licht"))
            if (vm.canWrite(Module.CALENDAR)) {
                add(SearchEntry("Kalender importieren", "Samsung Kalender und andere Handy-Kalender", Icons.Default.Download, 0xFF3B6FE0, "calendar-import", "import handy kalender samsung google"))
                add(SearchEntry("Kassenbon scannen", "Betrag ins Haushaltsbuch", Icons.Default.Receipt, 0xFF0F766E, "scanner/receipt", "kassenbon quittung beleg scannen"))
            }
            if (!kid) {
                add(SearchEntry("Familienmitglieder", "Mitglieder, Rechte, Kinder-Modus", Icons.Default.Groups, 0xFF6D4BD8, "members", "mitglieder kinder eltern rechte freigabe entfernen kinder modus"))
                add(SearchEntry("Familie & Wohnort", "Name, Wohnort fürs Wetter, Beitritte", Icons.Default.Home, 0xFF15803D, "family", "familie wohnort ort name"))
                if (parent) {
                    add(SearchEntry("Mitglied einladen", "Einladungs-ID und QR-Code", Icons.Default.PersonAdd, 0xFF0891B2, "invite", "einladen einladung qr code beitreten neues handy"))
                    add(SearchEntry("Beitrittsanfragen", "Neue Mitglieder freigeben", Icons.Default.HowToReg, 0xFFE07A2F, "requests", "anfrage beitritt freigeben"))
                    add(SearchEntry("Infoscreens", "Tablet an der Wand einrichten", Icons.Default.Tv, 0xFF334155, "infoscreens", "infoscreen tablet wand kiosk bildschirm kacheln"))
                }
                add(SearchEntry("Angemeldete Geräte", "Handys der Familie", Icons.Default.Devices, 0xFF475569, "devices", "geräte handy abmelden"))
                add(SearchEntry("Benachrichtigungen einstellen", "Was, wann, Ruhezeit, Selbsttest", Icons.Default.Notifications, 0xFFD97706, "notification-settings", "benachrichtigung push ton ruhezeit nicht stören selbsttest"))
                add(SearchEntry("Standort teilen", "Freigabe, Berechtigungen, Offline-Karte", Icons.Default.LocationOn, 0xFF16A34A, "location-settings", "standort gps teilen offline karte"))
                add(SearchEntry("Sicherheitszonen & Läden", "Ankunft und Verlassen melden, Läden für die Einkaufsliste", Icons.Default.Shield, 0xFF0F766E, "zones", "zone schule zuhause ankunft laden geschäft"))
                add(SearchEntry("Mein Profil", "Name, Foto, Passwort", Icons.Default.Person, 0xFF2563EB, "profile", "profil foto passwort name telefonnummer"))
                add(SearchEntry("Design", "Hell oder dunkel, Farbe, Schriftgröße, Hintergrund", Icons.Default.Palette, 0xFFDB2777, "design", "design dunkel hell farbe schrift schriftgröße hintergrund wetter kacheln"))
                add(SearchEntry("Sicherung", "Alles als Datei exportieren und wieder importieren", Icons.Default.Backup, 0xFF475569, "backup", "sicherung backup export import datei"))
                val locked = !parent && vm.homeLayouts.value.any { it.data.memberId == vm.myId && it.data.locked }
                if (!locked) add(SearchEntry("Kacheln anordnen", "Reihenfolge und Farben der Kacheln", Icons.Default.Dashboard, 0xFF334155, "tiles-edit", "kacheln sortieren reihenfolge farbe"))
            }
        }
        return (mods + extra).distinctBy { it.title }
    }

    private fun norm(s: String) = ContentSearch.norm(s)

    /** Alle Wörter der Eingabe müssen vorkommen; Titeltreffer stehen vorn. */
    fun search(all: List<SearchEntry>, query: String): List<SearchEntry> {
        val words = norm(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.mapNotNull { e ->
            val title = norm(e.title)
            val hay = title + " " + norm(e.subtitle) + " " + norm(e.keywords)
            if (words.all { it in hay }) {
                val score = when {
                    title.startsWith(words.first()) -> 0
                    words.all { it in title } -> 1
                    else -> 2
                }
                score to e
            } else null
        }.sortedWith(compareBy({ it.first }, { it.second.title })).map { it.second }
    }

    private fun JsonObject.s(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

    /** Anzeige und Ziel je Datensatz-Typ. Unbekannte Typen öffnen den zugehörigen Bereich. */
    private val kinds: Map<String, ContentKind> = mapOf(
        RecordTypes.EVENT to ContentKind("Termin", Icons.Default.Event, 0xFF3B6FE0) { id, _ -> "event/$id" },
        RecordTypes.TASK to ContentKind("Aufgabe", Icons.Default.TaskAlt, 0xFF1F8A5B) { _, _ -> "tasks" },
        RecordTypes.ROUTINE to ContentKind("Routine", Icons.Default.Alarm, 0xFFD97706) { _, _ -> "routines" },
        RecordTypes.DAY_PLAN to ContentKind("Tagesablauf", Icons.Default.Checklist, 0xFF0891B2) { _, _ -> "dayplans" },
        RecordTypes.SHOPPING_ITEM to ContentKind("Einkaufsliste", Icons.Default.ShoppingCart, 0xFFE07A2F) { _, o -> o.s("listId")?.let { "shopping/$it" } ?: "shopping" },
        RecordTypes.SHOPPING_LIST to ContentKind("Einkaufsliste", Icons.Default.ShoppingCart, 0xFFE07A2F) { id, _ -> "shopping/$id" },
        RecordTypes.PANTRY_ITEM to ContentKind("Vorrat", Icons.Default.Kitchen, 0xFFB45309) { _, _ -> "pantry" },
        RecordTypes.PIN_POST to ContentKind("Pinnwand", Icons.Default.PushPin, 0xFFD97706) { _, _ -> "pinboard" },
        RecordTypes.CHAT to ContentKind("Chat", Icons.Default.Forum, 0xFF6D4BD8) { id, _ -> "chat/$id" },
        RecordTypes.CHAT_MESSAGE to ContentKind("Chat-Nachricht", Icons.Default.Forum, 0xFF6D4BD8) { _, o -> o.s("chatId")?.let { "chat/$it" } ?: "chat" },
        RecordTypes.RECIPE to ContentKind("Rezept", Icons.AutoMirrored.Filled.MenuBook, 0xFFC2410C) { id, _ -> "recipe/$id" },
        RecordTypes.MEAL to ContentKind("Essensplan", Icons.Default.Restaurant, 0xFFC2410C) { _, o -> o.s("recipeId")?.let { "recipe/$it" } ?: "meals" },
        RecordTypes.MEAL_WISH to ContentKind("Essenswunsch", Icons.Default.Restaurant, 0xFFC2410C) { _, _ -> "meals/wishes" },
        RecordTypes.TIMETABLE to ContentKind("Stundenplan", Icons.Default.School, 0xFF0E7490) { _, _ -> "timetable" },
        RecordTypes.RIDE to ContentKind("Fahrdienst", Icons.Default.DirectionsCar, 0xFF475569) { id, _ -> "ride/$id" },
        RecordTypes.WISH to ContentKind("Wunschzettel", Icons.Default.CardGiftcard, 0xFF9333EA) { _, _ -> "wishlist" },
        RecordTypes.GIFT_IDEA to ContentKind("Geschenkidee", Icons.Default.CardGiftcard, 0xFFBE185D) { _, _ -> "birthdays" },
        RecordTypes.BIRTHDAY_PERSON to ContentKind("Geburtstag", Icons.Default.Cake, 0xFFBE185D) { _, _ -> "birthdays" },
        RecordTypes.SAVINGS_GOAL to ContentKind("Sparziel", Icons.Default.Savings, 0xFF16A34A) { _, _ -> "allowance" },
        RecordTypes.BOOK_ENTRY to ContentKind("Haushaltsbuch", Icons.Default.AccountBalanceWallet, 0xFF0F766E) { _, _ -> "household" },
        RecordTypes.CODE to ContentKind("Karte / Code", Icons.Default.QrCode2, 0xFF334155) { _, o -> if (o.s("kind") == "TICKET") "tickets" else "codes" },
        RecordTypes.CARE_PLAN to ContentKind("Betreuung", Icons.Default.BeachAccess, 0xFF0891B2) { _, _ -> "holidays" },
        RecordTypes.TRIP to ContentKind("Urlaub", Icons.Default.Luggage, 0xFF2563EB) { id, _ -> "trip/$id" },
        RecordTypes.PACK_ITEM to ContentKind("Packliste", Icons.Default.Luggage, 0xFF2563EB) { _, o -> o.s("tripId")?.let { "trip/$it" } ?: "trips" },
        RecordTypes.TRIP_EXPENSE to ContentKind("Urlaubskosten", Icons.Default.Luggage, 0xFF2563EB) { _, o -> o.s("tripId")?.let { "trip/$it" } ?: "trips" },
        RecordTypes.TRIP_DOC to ContentKind("Reiseunterlage", Icons.Default.Description, 0xFF2563EB) { _, o -> o.s("tripId")?.let { "trip/$it" } ?: "trips" },
        RecordTypes.MEDICATION to ContentKind("Medikament", Icons.Default.Medication, 0xFFDC2626) { _, _ -> "medication" },
        RecordTypes.APPOINTMENT to ContentKind("Arzttermin", Icons.Default.Medication, 0xFFDC2626) { _, _ -> "medication" },
        RecordTypes.EMERGENCY_INFO to ContentKind("Notfall-Info", Icons.Default.LocalHospital, 0xFFB91C1C) { _, _ -> "emergency" },
        RecordTypes.ALBUM to ContentKind("Album", Icons.Default.PhotoLibrary, 0xFFDB2777) { id, _ -> "gallery/$id" },
        RecordTypes.PHOTO to ContentKind("Foto", Icons.Default.Photo, 0xFFDB2777) { _, o -> o.s("albumId")?.let { "gallery/$it" } ?: "gallery" },
        RecordTypes.PHOTO_COMMENT to ContentKind("Foto-Kommentar", Icons.Default.Photo, 0xFFDB2777) { _, o -> o.s("albumId")?.let { "gallery/$it" } ?: "gallery" },
        RecordTypes.COUNTDOWN to ContentKind("Countdown", Icons.Default.HourglassTop, 0xFF7C3AED) { _, _ -> "countdowns" },
        RecordTypes.ZONE to ContentKind("Zone / Laden", Icons.Default.Shield, 0xFF0F766E) { id, _ -> "zone/$id" },
        RecordTypes.SUBSCRIPTION to ContentKind("Abo / Vertrag", Icons.Default.Autorenew, 0xFF7C2D12) { _, _ -> "subscriptions" },
        RecordTypes.SIZE_PROFILE to ContentKind("Kleidergrößen", Icons.Default.Checkroom, 0xFF0284C7) { _, _ -> "sizes" },
        RecordTypes.MEMORY to ContentKind("Zeitkapsel", Icons.Default.AutoStories, 0xFFC026D3) { _, _ -> "memories" },
        RecordTypes.POLL to ContentKind("Familienrat", Icons.Default.HowToVote, 0xFF2563EB) { _, _ -> "polls" },
        RecordTypes.WASTE_PICKUP to ContentKind("Müllabfuhr", Icons.Default.DeleteOutline, 0xFF65A30D) { _, _ -> "waste" },
        RecordTypes.SMART_DEVICE to ContentKind("Smart-Home-Gerät", Icons.Default.Power, 0xFF0D9488) { _, _ -> "smarthome" },
        RecordTypes.SMART_SCENE to ContentKind("Szene", Icons.Default.AutoMode, 0xFF0D9488) { _, _ -> "smarthome" },
        RecordTypes.STOP_TIMETABLE to ContentKind("Haltestelle", Icons.Default.DirectionsBus, 0xFF1D4ED8) { _, _ -> "departures" },
    )

    internal fun kindOf(type: String): ContentKind = kinds[type]
        ?: ContentKind("Eintrag", Icons.Default.Description, 0xFF64748B) { _, _ -> "home" }
}

/** Suchfeld oben unter „Mehr“: öffnet die Suche. */
@Composable
fun AppSearchBar(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Bereiche, Termine, Rezepte, Einkauf … suchen", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchHeader(text: String, count: Int? = null) {
    Text(text.uppercase() + (count?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppSearchScreen(vm: FamilyViewModel, nav: NavHostController) {
    var query by rememberSaveable { mutableStateOf("") }
    val members by vm.members.collectAsStateWithLifecycle()
    val recentQueries by UsageStore.recentQueries.collectAsStateWithLifecycle()
    val all = remember(vm.me.value) { AppSearch.entries(vm) }
    val hits = remember(query, all) { AppSearch.search(all, query) }
    var content by remember { mutableStateOf<List<ContentSearch.Hit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var showAllAreas by remember(query) { mutableStateOf(false) }
    var kindFilter by remember(query) { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Inhalte erst nach kurzer Tipp-Pause durchsuchen
    LaunchedEffect(query) {
        if (query.trim().length < 2) { content = emptyList(); searching = false; return@LaunchedEffect }
        searching = true
        delay(250)
        content = runCatching { vm.searchContent(query) }.getOrDefault(emptyList())
        searching = false
    }
    val people = remember(query, members) {
        val w = ContentSearch.norm(query)
        if (w.length < 2) emptyList() else members.filter { it.role != Role.DEVICE && ContentSearch.norm(it.name).contains(w) }
    }
    fun open(route: String) {
        UsageStore.searched(query)
        focusManager.clearFocus()
        nav.navigate(route)
    }

    SubScaffold("Suchen", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(60) },
                placeholder = { Text("z. B. Zahnarzt, Lasagne, Milch, Oma …") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Leeren") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { UsageStore.searched(query); focusManager.clearFocus() }),
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
            )
            if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (query.isBlank()) {
                    if (recentQueries.isNotEmpty()) item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { SearchHeader("Zuletzt gesucht") }
                            TextButton(onClick = { UsageStore.clearQueries() }) { Text("Leeren") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            recentQueries.forEach { q -> AssistChip(onClick = { query = q }, label = { Text(q) }, leadingIcon = { Icon(Icons.Default.History, null, Modifier.size(18.dp)) }) }
                        }
                    }
                    item {
                        Text("Die Suche findet Bereiche und Einstellungen, Personen und Inhalte: Termine, Aufgaben, Einkauf, Vorrat, Rezepte, Chat-Nachrichten, Pinnwand, Geburtstage, Urlaub und mehr.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp, 12.dp))
                    }
                    // Alle Bereiche nach Themen, wie in „Mehr“
                    ModuleCatalog.sections.forEach { sec ->
                        val list = ModuleCatalog.visible({ vm.canSee(it) }, vm.isParent).filter { it.section == sec }
                        if (list.isNotEmpty()) {
                            item(key = "s-$sec") { SearchHeader(sec) }
                            items(list, key = { "a" + it.key }) { m -> IconRow(m.icon, Color(m.color), m.title, m.description, 0) { nav.navigate(m.route) } }
                        }
                    }
                    item { SearchHeader("Einstellungen") }
                    items(all.filter { e -> ModuleCatalog.all.none { it.route == e.route } }.sortedBy { it.title }, key = { "e" + it.title }) { e ->
                        IconRow(e.icon, Color(e.color), e.title, e.subtitle, 0) { nav.navigate(e.route) }
                    }
                    return@LazyColumn
                }
                val nothing = hits.isEmpty() && content.isEmpty() && people.isEmpty() && !searching
                if (nothing) item {
                    Column(Modifier.padding(16.dp)) {
                        Text("Nichts gefunden für „$query“.", fontWeight = FontWeight.SemiBold)
                        Text("Tipp: ein kürzeres Wort probieren (z. B. „Zahn“ statt „Zahnarzttermin“). Gesucht wird nur in Bereichen, die du sehen darfst.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (hits.isNotEmpty()) {
                    item { SearchHeader("Bereiche & Einstellungen", hits.size) }
                    val shown = if (showAllAreas) hits else hits.take(4)
                    items(shown, key = { "h" + it.title }) { e -> IconRow(e.icon, Color(e.color), e.title, e.subtitle, 0) { open(e.route) } }
                    if (hits.size > 4 && !showAllAreas) item { TextButton(onClick = { showAllAreas = true }) { Text("Alle ${hits.size} anzeigen") } }
                }
                if (people.isNotEmpty()) {
                    item { SearchHeader("Personen", people.size) }
                    items(people, key = { "p" + it.id }) { m ->
                        ListItem(
                            headlineContent = { Text(m.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = { Text("Profil, Standort, Benachrichtigungen") },
                            leadingContent = { MemberAvatar(m, 40.dp) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                            modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { open("profile?member=${m.id}") },
                        )
                    }
                }
                if (content.isNotEmpty()) {
                    val groups = content.groupBy { AppSearch.kindOf(it.type).label }
                    item {
                        SearchHeader("Inhalte", content.size)
                        if (groups.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(kindFilter == null, { kindFilter = null }, label = { Text("Alle") })
                            groups.forEach { (label, list) -> FilterChip(kindFilter == label, { kindFilter = if (kindFilter == label) null else label }, label = { Text("$label (${list.size})") }) }
                        }
                    }
                    val list = content.filter { kindFilter == null || AppSearch.kindOf(it.type).label == kindFilter }
                    items(list, key = { "c" + it.id }) { h ->
                        val k = AppSearch.kindOf(h.type)
                        IconRow(k.icon, Color(k.color), h.title.ifBlank { k.label }, listOfNotNull(k.label, h.snippet).joinToString(" · "), 0) {
                            open(k.route(h.id, h.data))
                        }
                    }
                }
            }
        }
    }
}
