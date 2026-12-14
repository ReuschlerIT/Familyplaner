package de.reuschlerit.familyplaner.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.home.IconRow
import de.reuschlerit.familyplaner.ui.home.ModuleCatalog

/** Ein Treffer der App-Suche: Bereich oder Einstellung, mit Suchwörtern. */
data class SearchEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Long,
    val route: String,
    val keywords: String = "",
)

object AppSearch {
    /** Zusätzliche Suchwörter je Kachel (Schlüssel aus [ModuleCatalog]). */
    private val moduleWords = mapOf(
        "calendar" to "termine termin datum woche monat geburtstag",
        "tasks" to "aufgaben haushalt erledigen sterne punkte todo",
        "routines" to "routine morgen abend zähne erinnerung wecker",
        "shopping" to "einkaufen supermarkt liste kaufen",
        "meals" to "essen kochen rezept mittag abendessen frühstück wochenplan",
        "timetable" to "schule stunden fächer lehrer vertretung",
        "rides" to "fahren auto abholen bringen taxi",
        "chat" to "nachricht schreiben whatsapp sprachnachricht foto",
        "calls" to "anruf anrufen telefon telefonieren videoanruf sprechen klingeln",
        "pinboard" to "zettel notiz pinnwand",
        "map" to "standort karte wo ist gps",
        "gallery" to "fotos bilder videos alben",
        "birthdays" to "geburtstag geschenk party",
        "wishlist" to "wünsche wunsch geschenk",
        "games" to "spiele spielen quiz strichmännchen galgenmännchen tic tac toe tictactoe vier gewinnt vier in einer reihe insel computer",
        "level" to "level xp punkte rangliste ranking sticker album",
        "countdowns" to "countdown tage bis urlaub vorfreude",
        "holidays" to "ferien schulferien betreuung",
        "trips" to "urlaub reise packliste koffer",
        "weather" to "wetter regen sonne temperatur",
        "cycle" to "periode periodenkalender zyklus menstruation tage fruchtbar eisprung",
        "medication" to "medikamente tabletten arzt termin pille",
        "emergency" to "notfall allergie arzt blutgruppe",
        "allowance" to "taschengeld geld sparen sparziel",
        "household" to "haushaltsbuch ausgaben einnahmen budget geld",
        "codes" to "kundenkarte wlan passwort qr code",
    )

    fun entries(vm: FamilyViewModel): List<SearchEntry> {
        val parent = vm.isParent
        val kid = vm.me.value?.member?.kidMode == true
        val mods = ModuleCatalog.visible({ vm.canSee(it) }, parent).map {
            SearchEntry(it.title, it.description, it.icon, it.color, it.route, moduleWords[it.key].orEmpty())
        }.toMutableList()
        // Anrufe: Eltern sehen die Kachel immer, Kinder nur mit Freigabe
        if (mods.none { it.route == "calls" } && vm.canCall()) {
            ModuleCatalog.all.first { it.key == "calls" }.let { mods += SearchEntry(it.title, it.description, it.icon, it.color, it.route, moduleWords["calls"].orEmpty()) }
        }
        val extra = buildList {
            add(SearchEntry("Startseite", "Übersicht", Icons.Default.Home, 0xFF2563EB, "home", "start übersicht home"))
            add(SearchEntry("Stickeralbum", "Sticker sammeln", Icons.Default.Collections, 0xFFF59E0B, "stickers", "sticker album sammeln kinder"))
            if (vm.canSee(Module.GAMES)) {
                add(SearchEntry("Tic-Tac-Toe", "Familienspiele", Icons.Default.Tag, 0xFF0EA5E9, "games", "tictactoe tic tac toe kreis kreuz x o"))
                add(SearchEntry("Vier in einer Reihe", "Familienspiele", Icons.Default.Circle, 0xFF0EA5E9, "games", "vier gewinnt connect four steine"))
                add(SearchEntry("Familien-Quiz", "Familienspiele", Icons.Default.Quiz, 0xFF0EA5E9, "games", "quiz fragen wissen"))
                add(SearchEntry("Strichmännchen", "Familienspiele", Icons.Default.Draw, 0xFF0EA5E9, "games", "galgenmännchen wort raten buchstaben"))
                add(SearchEntry("Familieninsel", "Familienspiele", Icons.Default.Landscape, 0xFF0EA5E9, "games", "insel bauen bauernhof"))
            }
            if (vm.canWrite(Module.CALENDAR)) add(SearchEntry("Kalender importieren", "Samsung Kalender und andere Handy-Kalender", Icons.Default.Download, 0xFF3B6FE0, "calendar-import", "import handy kalender samsung google"))
            if (!kid) {
                add(SearchEntry("Familienmitglieder", "Mitglieder, Rechte, Kinder-Modus", Icons.Default.Groups, 0xFF6D4BD8, "members", "mitglieder kinder eltern rechte freigabe entfernen kinder-modus"))
                add(SearchEntry("Familie & Wohnort", "Name, Wohnort fürs Wetter, Beitritte", Icons.Default.Home, 0xFF15803D, "family", "familie wohnort ort name"))
                if (parent) {
                    add(SearchEntry("Mitglied einladen", "Einladungs-ID und QR-Code", Icons.Default.PersonAdd, 0xFF0891B2, "invite", "einladen einladung qr code beitreten"))
                    add(SearchEntry("Beitrittsanfragen", "Neue Mitglieder freigeben", Icons.Default.HowToReg, 0xFFE07A2F, "requests", "anfrage beitritt freigeben"))
                }
                add(SearchEntry("Angemeldete Geräte", "Handys der Familie", Icons.Default.Devices, 0xFF475569, "devices", "geräte handy abmelden"))
                add(SearchEntry("Benachrichtigungen", "Was, wann, Ruhezeit, Selbsttest", Icons.Default.Notifications, 0xFFD97706, "notification-settings", "benachrichtigung push ton ruhezeit nicht stören selbsttest"))
                add(SearchEntry("Standort teilen", "Freigabe, Berechtigungen, Offline-Karte", Icons.Default.LocationOn, 0xFF16A34A, "location-settings", "standort gps teilen offline karte"))
                add(SearchEntry("Sicherheitszonen", "Ankunft und Verlassen melden", Icons.Default.Shield, 0xFF0F766E, "zones", "zone schule zuhause ankunft"))
                add(SearchEntry("Mein Profil", "Name, Foto, Passwort", Icons.Default.Person, 0xFF2563EB, "profile", "profil foto passwort name telefonnummer"))
                add(SearchEntry("Design", "Hell oder dunkel, Farbe, Schriftgröße, Hintergrund", Icons.Default.Palette, 0xFFDB2777, "design", "design dunkel hell farbe schrift hintergrund wetter kacheln"))
                val locked = !parent && vm.homeLayouts.value.any { it.data.memberId == vm.myId && it.data.locked }
                if (!locked) add(SearchEntry("Kacheln anordnen", "Reihenfolge und Farben der Kacheln", Icons.Default.Dashboard, 0xFF334155, "tiles-edit", "kacheln sortieren reihenfolge"))
            }
        }
        return (mods + extra).distinctBy { it.title }
    }

    private fun norm(s: String) = s.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace("-", " ").replace("&", " ")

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
            Text("In der App suchen …", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSearchScreen(vm: FamilyViewModel, nav: NavHostController) {
    var query by remember { mutableStateOf("") }
    val all = remember(vm.me.value) { AppSearch.entries(vm) }
    val hits = remember(query, all) { AppSearch.search(all, query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    SubScaffold("Suchen", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("z. B. Periode, Spiele, Anruf …") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Leeren") } },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (query.isBlank()) {
                    item { Text("Alle Bereiche", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 8.dp)) }
                    items(all.sortedBy { it.title }, key = { "a" + it.title }) { e -> IconRow(e.icon, Color(e.color), e.title, e.subtitle, 0) { nav.navigate(e.route) } }
                } else if (hits.isEmpty()) {
                    item { Text("Nichts gefunden für „$query“.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    items(hits, key = { "h" + it.title }) { e -> IconRow(e.icon, Color(e.color), e.title, e.subtitle, 0) { nav.navigate(e.route) } }
                }
            }
        }
    }
}
