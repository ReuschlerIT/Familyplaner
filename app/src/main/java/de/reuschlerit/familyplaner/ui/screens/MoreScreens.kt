package de.reuschlerit.familyplaner.ui.screens

import de.reuschlerit.familyplaner.ui.theme.styleOf
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.BuildConfig
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

/** Farbe des Symbols je Eintrag – passend zu den bunten Kacheln. */
private fun menuColor(title: String): Long = when (title) {
    "Kalender importieren" -> 0xFF3B6FE0
    "Familienmitglieder" -> 0xFF6D4BD8
    "Familie & Wohnort" -> 0xFF15803D
    "Mitglied einladen" -> 0xFF0891B2
    "Beitrittsanfragen" -> 0xFFE07A2F
    "Angemeldete Geräte" -> 0xFF475569
    "Benachrichtigungen" -> 0xFFD97706
    "Standort teilen" -> 0xFF16A34A
    "Sicherheitszonen & Läden" -> 0xFF0F766E
    "Kacheln anordnen" -> 0xFF7C3AED
    "Infoscreens" -> 0xFF334155
    "Handy suchen" -> 0xFF0891B2
    "SOS-Alarm-PIN" -> 0xFFDC2626
    "Sicherung" -> 0xFF475569
    "Mein Profil" -> 0xFF2563EB
    "Design" -> 0xFFDB2777
    "Von diesem Gerät abmelden" -> 0xFFDC2626
    else -> 0xFF334155
}

/** Einstellungs-Zeile: exakt derselbe Baustein und Einzug wie die Modul-Zeilen darüber. */
@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String? = null, badge: Int = 0, onClick: () -> Unit) {
    // Gleicher Abstand wie bei den Bereichs-Zeilen darüber, damit jede Zeile als eigene Kachel erkennbar ist.
    Box(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        de.reuschlerit.familyplaner.ui.home.IconRow(icon, androidx.compose.ui.graphics.Color(menuColor(title)), title, subtitle, badge, emoji = de.reuschlerit.familyplaner.ui.home.MENU_EMOJI[title], onClick = onClick)
    }
}

/** Eintrag unter „Mehr“ → Einstellungen (als Symbol-Kachel oder Listenzeile). */
private data class MenuEntry(val icon: ImageVector, val title: String, val subtitle: String? = null, val badge: Int = 0, val onClick: () -> Unit)

/** Abschnitts-Überschrift wie bei den Kacheln (GROSS, gleicher Einzug). */
@Composable
private fun MenuSection(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp))
}

// ====================== Mehr ======================

@Composable
fun MoreScreen(vm: FamilyViewModel, nav: NavHostController) {
    val me by vm.me.collectAsStateWithLifecycle()
    val requests by vm.joinRequests.collectAsStateWithLifecycle()
    var confirmLogout by remember { mutableStateOf(false) }
    var findPhone by remember { mutableStateOf(false) }
    var pinDialog by remember { mutableStateOf(false) }
    val alarmPin by vm.alarmPin.collectAsStateWithLifecycle()
    if (pinDialog) AlarmPinSetupDialog(onSave = { vm.setAlarmPin(it); pinDialog = false }, onDismiss = { pinDialog = false })
    val members by vm.members.collectAsStateWithLifecycle()
    if (findPhone) de.reuschlerit.familyplaner.sos.FindPhoneDialog(members, me?.member?.id,
        androidx.hilt.navigation.compose.hiltViewModel<de.reuschlerit.familyplaner.ui.map.MapViewModel>()) { findPhone = false }
    LaunchedEffect(Unit) { vm.loadJoinRequests() }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item {
            Row(Modifier.fillMaxWidth().clickable { nav.navigate("profile") }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(me?.member, 56.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(me?.member?.name ?: "", style = MaterialTheme.typography.titleLarge)
                    Text(me?.family?.name ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
        }
        // Suchleiste immer direkt unter dem Namen, darunter die Favoriten
        item { AppSearchBar { nav.navigate("search") } }
        // 0.19.4: Favoriten ganz oben (unter Design an- und abschaltbar)
        item {
            val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
            if (design.favoritesEnabled) {
                val catalog = de.reuschlerit.familyplaner.ui.home.ModuleCatalog
                val allowed = catalog.all.filter { vm.canSee(it.module) && (!it.parentOnly || vm.isParent) }
                val favs = design.favorites.mapNotNull { k -> allowed.firstOrNull { it.key == k } }
                var editFavs by remember { mutableStateOf(false) }
                MenuSection("Favoriten")
                Box(Modifier.padding(horizontal = 16.dp)) {
                    de.reuschlerit.familyplaner.ui.home.IconTileGrid(favs.map { it as Any } + Unit, design.iconColumns) { e, mod ->
                        if (e is de.reuschlerit.familyplaner.ui.home.AppModule) de.reuschlerit.familyplaner.ui.home.ModuleIconTile(e, modifier = mod) { nav.navigate(e.route) }
                        else de.reuschlerit.familyplaner.ui.home.IconTile(Icons.Default.Edit, androidx.compose.ui.graphics.Color(0xFF64748B),
                            if (favs.isEmpty()) "Hinzufügen" else "Bearbeiten", 0, mod, emoji = if (favs.isEmpty()) "➕" else "✏️") { editFavs = true }
                    }
                }
                if (editFavs) FavoritesDialog(allowed, design.favorites) { editFavs = false }
            }
        }
        item { de.reuschlerit.familyplaner.update.AppUpdateCard(vm.updater, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        // Zuletzt geöffnet: die Bereiche, die man gerade oft braucht (0.19.4: auch Kalender, Chat … und bis zu zwei Zeilen)
        item {
            val recent by UsageStore.recentAreas.collectAsStateWithLifecycle()
            val catalog = de.reuschlerit.familyplaner.ui.home.ModuleCatalog
            val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
            val mods = recent.mapNotNull { k -> catalog.all.firstOrNull { it.key == k } }
                .filter { vm.canSee(it.module) && (!it.parentOnly || vm.isParent) }.take(design.iconColumns * 2)
            if (mods.isNotEmpty()) {
                MenuSection("Zuletzt geöffnet")
                Box(Modifier.padding(horizontal = 16.dp)) {
                    de.reuschlerit.familyplaner.ui.home.IconTileGrid(mods, design.iconColumns) { m, mod ->
                        de.reuschlerit.familyplaner.ui.home.ModuleIconTile(m, modifier = mod) { nav.navigate(m.route) }
                    }
                }
            }
        }
        item {
            val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
            val catalog = de.reuschlerit.familyplaner.ui.home.ModuleCatalog
            val mods = catalog.arrange(catalog.visible({ vm.canSee(it) }, vm.isParent, includeTabs = false), design.tileOrder, design.groupTiles)
            MenuSection("Alle Bereiche")
            Box(Modifier.padding(horizontal = 16.dp)) {
                de.reuschlerit.familyplaner.ui.home.ModuleSections(mods, { k -> design.styleOf(k).let { st -> if (st == de.reuschlerit.familyplaner.ui.theme.TileStyle.DETAIL) de.reuschlerit.familyplaner.ui.theme.TileStyle.WIDE else st } },
                    grouped = design.groupTiles, iconColumns = design.iconColumns) { m -> nav.navigate(m.route) }
            }
            Text("Reihenfolge, Farben und Darstellung (Symbol, Liste, Kachel …): unten unter „Kacheln anordnen“ und „Design“.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        // Einstellungen: wie die Bereiche als Symbol-Kacheln (oder als Liste, je nach Design), 0.14.3
        val tools = buildList {
            if (vm.isParent) add(MenuEntry(Icons.Default.PhonelinkRing, "Handy suchen", "Handy eines Familienmitglieds klingeln lassen") { findPhone = true })
            if (vm.isParent) add(MenuEntry(Icons.Default.Pin, "SOS-Alarm-PIN", if (alarmPin.isEmpty()) "Noch nicht festgelegt – Alarm lässt sich ohne PIN beenden" else "Festgelegt · zum Ändern tippen") { pinDialog = true })
            if (vm.canWrite(Module.CALENDAR)) add(MenuEntry(Icons.Default.Download, "Kalender importieren", "Samsung Kalender und andere Handy-Kalender") { nav.navigate("calendar-import") })
        }
        val kid = me?.member?.kidMode == true
        val sections = buildList {
            if (tools.isNotEmpty()) add("Werkzeuge" to tools)
            if (!kid) {
                add("Familie verwalten" to buildList {
                    add(MenuEntry(Icons.Default.Groups, "Familienmitglieder", "Rechte, Kinder-Modus, Profile") { nav.navigate("members") })
                    add(MenuEntry(Icons.Default.Home, "Familie & Wohnort", "Name, Wohnort fürs Wetter, Beitritte") { nav.navigate("family") })
                    if (vm.isParent) {
                        add(MenuEntry(Icons.Default.PersonAdd, "Mitglied einladen", "Einladungs-ID und QR-Code erzeugen") { nav.navigate("invite") })
                        add(MenuEntry(Icons.Default.HowToReg, "Beitrittsanfragen", badge = requests.size) { nav.navigate("requests") })
                        add(MenuEntry(Icons.Default.PersonSearch, "Daten ehemaliger Mitglieder", "Stundenplan, Taschengeld … einem anderen Mitglied zuweisen") { nav.navigate("former-members") })
                    }
                    add(MenuEntry(Icons.Default.Devices, "Angemeldete Geräte", "Welche Handys verbunden sind") { nav.navigate("devices") })
                    if (vm.isParent) add(MenuEntry(Icons.Default.Tv, "Infoscreens", "Tablet an der Wand: Termine, Aufgaben, Wetter für alle") { nav.navigate("infoscreens") })
                })
                add("Benachrichtigungen & Standort" to listOf(
                    MenuEntry(Icons.Default.Notifications, "Benachrichtigungen", "Was, wann, Ruhezeit, Selbsttest") { nav.navigate("notification-settings") },
                    MenuEntry(Icons.Default.LocationOn, "Standort teilen", "Freigabe, Berechtigungen, Offline-Karte") { nav.navigate("location-settings") },
                    MenuEntry(Icons.Default.Shield, "Sicherheitszonen & Läden", "Ankunft melden, Läden für die Einkaufsliste") { nav.navigate("zones") },
                ))
                add("Mein Konto & Aussehen" to buildList {
                    add(MenuEntry(Icons.Default.Person, "Mein Profil", "Name, Foto, Passwort") { nav.navigate("profile") })
                    add(MenuEntry(Icons.Default.Palette, "Design", "Hell oder dunkel, Farbe, Schriftgröße, Hintergrund") { nav.navigate("design") })
                    val locked = !vm.isParent && vm.homeLayouts.value.any { it.data.memberId == vm.myId && it.data.locked }
                    if (!locked) add(MenuEntry(Icons.Default.Dashboard, "Kacheln anordnen", "Reihenfolge, Darstellung, Farben") { nav.navigate("tiles-edit") })
                    add(MenuEntry(Icons.Default.Backup, "Sicherung", "Alles als JSON-Datei exportieren und wieder importieren") { nav.navigate("backup") })
                    add(MenuEntry(Icons.AutoMirrored.Filled.Logout, "Abmelden", "Von diesem Gerät abmelden") { confirmLogout = true })
                })
            }
        }
        item {
            Text("EINSTELLUNGEN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 28.dp, bottom = 8.dp))
        }
        item {
            val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
            val asList = design.tileStyle == de.reuschlerit.familyplaner.ui.theme.TileStyle.LIST
            val groups = if (design.groupTiles || asList) sections else listOf("" to sections.flatMap { it.second })
            Column {
                groups.forEach { (title, entries) ->
                    if (title.isNotEmpty()) MenuSection(title)
                    if (asList) entries.forEach { e -> MenuRow(e.icon, e.title, e.subtitle, e.badge, e.onClick) }
                    else Box(Modifier.padding(horizontal = 16.dp)) {
                        de.reuschlerit.familyplaner.ui.home.IconTileGrid(entries, design.iconColumns) { e, mod ->
                            de.reuschlerit.familyplaner.ui.home.IconTile(e.icon, androidx.compose.ui.graphics.Color(menuColor(e.title)), e.title, e.badge, mod, emoji = de.reuschlerit.familyplaner.ui.home.MENU_EMOJI[e.title], onClick = e.onClick)
                        }
                    }
                }
            }
        }
        if (kid) item {
            Text("🔒 Einstellungen sind im Kinder-Modus gesperrt. Frag Mama oder Papa.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text(
                "Familyplaner ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Abmelden?") },
        text = { Text("Dieses Gerät wird vom Familien-Server getrennt. Kinder brauchen danach eine neue Einladung.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; vm.logout {} }) { Text("Abmelden", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Abbrechen") } },
    )
}

// ====================== Mitglieder ======================

private fun Role.label() = when (this) { Role.PARENT -> "Elternteil"; Role.CHILD -> "Kind"; Role.GUEST -> "Gast"; Role.DEVICE -> "Infoscreen" }

@Composable
fun MembersScreen(vm: FamilyViewModel, nav: NavHostController) {
    val members by vm.members.collectAsStateWithLifecycle()
    var remove by remember { mutableStateOf<MemberDto?>(null) }
    var reinvite by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Eltern sehen, auf wessen Handy ntfy fehlt (dann klingeln Anrufe nur bei offener App).
    var push by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(vm.isParent) { if (vm.isParent) push = runCatching { vm.api.pushStatus().ready }.getOrDefault(emptyMap()) }
    SubScaffold("Familienmitglieder", nav, fab = {
        if (vm.isParent) ExtendedFloatingActionButton(onClick = { nav.navigate("invite") }, icon = { Icon(Icons.Default.PersonAdd, null) }, text = { Text("Einladen") })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item { ErrorText(error) }
            items(members, key = { it.id }) { m ->
                ListItem(
                    leadingContent = { MemberAvatar(m, 44.dp) },
                    headlineContent = { Text(m.name + if (m.id == vm.myId) " (du)" else "") },
                    supportingContent = {
                        Column {
                            Text(m.role.label())
                            if (push[m.id] == false) Text(
                                "⚠ Kein Push (ntfy fehlt) – Anrufe und Meldungen kommen nur bei offener App an",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    },
                    trailingContent = {
                        if (vm.isParent && m.id != vm.myId) Row {
                            IconButton(onClick = { reinvite = m.id to m.name }) { Icon(Icons.Default.QrCode, "Erneut einladen") }
                            IconButton(onClick = { nav.navigate("profile?member=${m.id}") }) { Icon(Icons.Default.AddAPhoto, "Profilbild") }
                            if (m.role != Role.PARENT) IconButton(onClick = { nav.navigate("permissions/${m.id}") }) { Icon(Icons.Default.AdminPanelSettings, "Rechte") }
                            IconButton(onClick = { remove = m }) { Icon(Icons.Default.PersonRemove, "Entfernen") }
                        }
                    },
                )
            }
        }
    }
    reinvite?.let { (id, name) -> ReinviteDialog(vm, id, name, removed = false) { reinvite = null } }
    remove?.let { m ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("${m.name} entfernen?") },
            text = {
                Text("Alle Geräte von ${m.name} werden sofort abgemeldet. Alle Einträge (Stundenplan, Taschengeld, Termine, Kinderschutz-Regeln …) bleiben erhalten " +
                    "und lassen sich später unter Mehr → Familie → Daten ehemaliger Mitglieder einem anderen Mitglied zuweisen.")
            },
            confirmButton = { TextButton(onClick = { vm.removeMember(m.id) { error = it }; remove = null }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Abbrechen") } },
        )
    }
}

// ====================== Daten ehemaliger Mitglieder (0.13.1) ======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormerMembersScreen(vm: FamilyViewModel, nav: NavHostController) {
    val members by vm.members.collectAsStateWithLifecycle()
    var list by remember { mutableStateOf<List<FormerMemberDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<FormerMemberDto?>(null) }
    var forget by remember { mutableStateOf<FormerMemberDto?>(null) }
    var reinvite by remember { mutableStateOf<FormerMemberDto?>(null) }
    LaunchedEffect(reload) {
        runCatching { vm.api.formerMembers() }.onSuccess { list = it; error = null }.onFailure { error = it.message ?: "Nicht erreichbar" }
    }
    fun name(f: FormerMemberDto) = f.name ?: "Gelöschtes Mitglied (…${f.id.takeLast(4)})"
    SubScaffold("Daten ehemaliger Mitglieder", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Wird ein Mitglied entfernt, bleiben alle seine Einträge erhalten. Hier lassen sie sich einem anderen Mitglied zuweisen, " +
                    "z. B. der Stundenplan, das Taschengeld-Konto oder die Kinderschutz-Regeln an ein neues Kind.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { ErrorText(error) }
            val l = list
            if (l == null && error == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            if (l != null && l.isEmpty()) item { EmptyHint("Keine Daten ehemaliger Mitglieder vorhanden.") }
            items(l.orEmpty(), key = { it.id }) { f ->
                FpCard(onClick = { open = f }) {
                    Text(name(f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    f.role?.let { Text(it.label(), style = MaterialTheme.typography.bodySmall) }
                    Text(f.counts.entries.sortedByDescending { it.value }.joinToString(" · ") { "${MemberTransfer.label(it.key)}: ${it.value}" },
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Button(onClick = { open = f }) { Text("Zuweisen …") }
                        if (f.name != null) OutlinedButton(onClick = { reinvite = f }) { Text("Erneut einladen") }
                        TextButton(onClick = { forget = f }) { Text("Löschen", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    open?.let { f ->
        val targets = members.filter { it.role != Role.DEVICE }
        var to by remember(f.id) { mutableStateOf(targets.firstOrNull { it.role == (f.role ?: Role.CHILD) && it.id != vm.myId }?.id) }
        var types by remember(f.id) { mutableStateOf(MemberTransfer.defaultTypes(f.counts).toSet()) }
        var replace by remember(f.id) { mutableStateOf(false) }
        var perms by remember(f.id) { mutableStateOf(f.role == Role.CHILD) }
        var busy by remember(f.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) open = null },
            title = { Text("${name(f)}: Daten zuweisen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("An", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        targets.forEach { m -> FilterChip(to == m.id, { to = m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) }) }
                    }
                    Text("Was", style = MaterialTheme.typography.labelLarge)
                    f.counts.keys.filter { it !in MemberTransfer.NEVER }.sortedBy { MemberTransfer.label(it) }.forEach { t ->
                        Row(Modifier.fillMaxWidth().clickable { types = if (t in types) types - t else types + t }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(t in types, { types = if (t in types) types - t else types + t })
                            Text("${MemberTransfer.label(t)} (${f.counts[t]})", Modifier.weight(1f))
                        }
                    }
                    Text("Chatnachrichten, Fotos, Punkte und Verlauf sind vorab abgewählt, weil sie zur Person gehören, die sie erstellt hat.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Vorhandenes ersetzen")
                            Text("Hat das Ziel schon z. B. einen Stundenplan oder ein Taschengeld-Konto, wird es durch das alte ersetzt. Sonst bleibt das alte hier liegen.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(replace, { replace = it })
                    }
                    if (f.role == Role.CHILD && members.firstOrNull { it.id == to }?.role == Role.CHILD) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rechte (Bereiche) übernehmen", Modifier.weight(1f)); Switch(perms, { perms = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && to != null && (types.isNotEmpty() || perms), onClick = {
                    busy = true
                    vm.transferMember(f.id, MemberTransferRequest(to!!, types.toList().ifEmpty { listOf("-") }, replace, perms)) { r, e ->
                        busy = false
                        if (r != null) {
                            open = null; reload++
                            Feedback.show(buildString {
                                append("${r.moved + r.replaced} Einträge zugewiesen ✓")
                                if (r.skipped > 0) append(" · ${r.skipped} übersprungen (schon vorhanden)")
                                if (r.permissions) append(" · Rechte übernommen")
                            })
                        } else error = e
                    }
                }) { Text("Zuweisen") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { open = null }) { Text("Abbrechen") } },
        )
    }
    reinvite?.let { f -> ReinviteDialog(vm, f.id, f.name ?: "", removed = true) { reinvite = null; reload++ } }
    forget?.let { f ->
        AlertDialog(
            onDismissRequest = { forget = null },
            title = { Text("Daten von ${name(f)} löschen?") },
            text = { Text("Alle noch vorhandenen Einträge werden endgültig gelöscht (Chats, Fotos und Videos bleiben). Das lässt sich nicht rückgängig machen.") },
            confirmButton = {
                TextButton(onClick = { forget = null; vm.forgetMember(f.id) { e -> if (e != null) error = e else { Feedback.show("Gelöscht"); reload++ } } }) {
                    Text("Endgültig löschen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { forget = null }) { Text("Abbrechen") } },
        )
    }
}

// ====================== Erneut einladen (0.13.3) ======================

/**
 * Neuer Einladungs-Code für ein bestehendes (oder entferntes) Mitglied. Wer damit beitritt, ist wieder
 * dasselbe Mitglied mit derselben ID – alle Einträge, Rechte und Einstellungen bleiben.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReinviteDialog(vm: FamilyViewModel, memberId: String, name: String, removed: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var replace by remember { mutableStateOf(true) }
    var minutes by remember { mutableIntStateOf(24 * 60) }
    var inv by remember { mutableStateOf<InviteDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val code = inv
    if (code == null) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("$name erneut einladen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    (if (removed) "$name ist entfernt. " else "") +
                        "Mit dem neuen Code meldet sich $name wieder mit dem bisherigen Konto an: gleiche ID, alle Einträge, Rechte und Einstellungen bleiben " +
                        "(Stundenplan, Taschengeld, Kinderschutz …)." + (if (removed) " $name ist danach wieder Mitglied der Familie." else ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bisherige Geräte abmelden")
                        Text("Für ein neues oder zurückgesetztes Handy. Aus = zusätzliches Gerät.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(replace, { replace = it })
                }
                Text("Gültig", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(60 to "1 Stunde", 24 * 60 to "1 Tag", 7 * 24 * 60 to "7 Tage").forEach { (m, l) -> FilterChip(minutes == m, { minutes = m }, label = { Text(l) }) }
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    runCatching { vm.api.createInvite(InviteCreateRequest(Role.CHILD, minutes, forMemberId = memberId, replaceDevices = replace)) }
                        .onSuccess { inv = it }.onFailure { error = it.message }
                    busy = false
                }
            }) { Text("Code erzeugen") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Abbrechen") } },
    ) else AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Code für $name") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Auf dem Handy von $name: Familyplaner öffnen (ggf. vorher abmelden) → „Mit Einladung beitreten“ → QR-Code scannen oder Code eingeben, " +
                    "Namen leer lassen. Gilt nur einmal" + (if (replace) "; alle bisherigen Geräte von $name werden dabei abgemeldet." else "."),
                    style = MaterialTheme.typography.bodySmall)
                Text(code.code ?: "", fontFamily = FontFamily.Monospace, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                code.joinUri?.let { QrCode(it, 200.dp) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fertig") } },
        dismissButton = { TextButton(onClick = { scope.launch { runCatching { vm.api.revokeInvite(code.id) } }; onClose() }) { Text("Widerrufen") } },
    )
}

// ====================== Einladen (Einladungs-ID + QR + Ablauf) ======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteScreen(vm: FamilyViewModel, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var role by remember { mutableStateOf(Role.CHILD) }
    var minutes by remember { mutableIntStateOf(60) }
    var name by remember { mutableStateOf("") }
    var invite by remember { mutableStateOf<InviteDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(invite) { while (invite != null) { now = System.currentTimeMillis(); delay(1000) } }

    SubScaffold("Mitglied einladen", nav) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val inv = invite
            if (inv == null) {
                Text("Wer soll beitreten?", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(Role.CHILD, Role.PARENT, Role.GUEST).forEachIndexed { i, r ->
                        SegmentedButton(selected = role == r, onClick = { role = r }, shape = SegmentedButtonDefaults.itemShape(i, 3), label = { Text(r.label()) })
                    }
                }
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Gültig für", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(15 to "15 Min.", 60 to "1 Std.", 1440 to "24 Std.").forEachIndexed { i, (m, l) ->
                        SegmentedButton(selected = minutes == m, onClick = { minutes = m }, shape = SegmentedButtonDefaults.itemShape(i, 3), label = { Text(l) })
                    }
                }
                ErrorText(error)
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true; error = null
                        scope.launch {
                            runCatching { vm.api.createInvite(InviteCreateRequest(role, minutes, name.ifBlank { null })) }
                                .onSuccess { invite = it }.onFailure { error = it.message }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Einladung erstellen") }
                Text(
                    "Die ID gilt nur einmal und läuft automatisch ab. Danach muss ein Elternteil den Beitritt bestätigen (abschaltbar).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val left = ((inv.expiresAt - now) / 1000).coerceAtLeast(0)
                Text("Einladung für ${inv.prefillName ?: role.label()}", style = MaterialTheme.typography.titleMedium)
                Text(inv.code ?: "", fontFamily = FontFamily.Monospace, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                inv.joinUri?.let { QrCode(it) }
                Text(
                    if (left > 0) "Läuft ab in %d:%02d:%02d".format(left / 3600, (left % 3600) / 60, left % 60) else "Abgelaufen",
                    color = if (left < 120) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val server = inv.joinUri?.substringAfter("server=")?.substringBefore("&")?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                if (server != null) Text("Server: $server", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val text = "Tritt unserer Familie im Familyplaner bei!\nEinladungs-ID: ${inv.code}\n${inv.joinUri}"
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Einladung teilen"))
                    }) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Teilen") }
                    OutlinedButton(onClick = {
                        scope.launch { runCatching { vm.api.revokeInvite(inv.id) }; invite = null }
                    }) { Text("Widerrufen") }
                }
                TextButton(onClick = { invite = null }) { Text("Neue Einladung") }
            }
        }
    }
}

// ====================== Beitrittsanfragen ======================

@Composable
fun JoinRequestsScreen(vm: FamilyViewModel, nav: NavHostController) {
    val requests by vm.joinRequests.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.loadJoinRequests() }
    SubScaffold("Beitrittsanfragen", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ErrorText(error) }
            if (requests.isEmpty()) item { EmptyHint("Keine offenen Anfragen") }
            items(requests, key = { it.memberId }) { r ->
                FpCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.name, r.color, 48.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold)
                            Text("${r.role.label()} · ${r.deviceName}", style = MaterialTheme.typography.bodySmall)
                            Text(r.requestedAt.toLocalDateTime().format(DateTimeFormatter.ofPattern("d.M. HH:mm", DE)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { vm.decideJoin(r.memberId, false) { error = it } }) { Text("Ablehnen") }
                        Button(onClick = { vm.decideJoin(r.memberId, true) { error = it } }) { Text("Bestätigen") }
                    }
                }
            }
        }
    }
}

// ====================== Rechte eines Kindes ======================

internal fun Module.label() = when (this) {
    Module.HOME -> "Startseite"; Module.CALENDAR -> "Kalender"; Module.TASKS -> "Aufgaben"; Module.MAP -> "Karte & Standort"
    Module.CHAT -> "Chat"; Module.PINBOARD -> "Pinnwand"; Module.SHOPPING -> "Einkaufsliste"; Module.MEALS -> "Essensplan"
    Module.TIMETABLE -> "Stundenplan"; Module.ALLOWANCE -> "Taschengeld"; Module.WISHLIST -> "Wunschzettel"; Module.WEATHER -> "Wetter"
    Module.HOUSEHOLD_BOOK -> "Haushaltsbuch"; Module.CARDS -> "Karten & Codes"; Module.HOLIDAYS -> "Ferienplaner"; Module.TRIPS -> "Urlaubsplaner"
    Module.EMERGENCY -> "Notfall-Infos"; Module.RIDES -> "Fahrdienst"; Module.BIRTHDAYS -> "Geburtstage"; Module.GALLERY -> "Galerie"
    Module.MEDICATION -> "Medikamente"; Module.COUNTDOWNS -> "Countdowns"; Module.CYCLE -> "Periodenkalender (privat)"; Module.GAMES -> "Familienspiele"
    Module.CALLS -> "Anrufe (App-Anruf; Lesen oder Schreiben = darf anrufen)"
    Module.SUBSCRIPTIONS -> "Abos & Verträge"; Module.SIZES -> "Kleidergrößen"; Module.MEMORIES -> "Zeitkapsel & Kindermund"
    Module.POLLS -> "Familienrat (Lesen = abstimmen, Schreiben = Fragen stellen)"; Module.WASTE -> "Müllabfuhr"; Module.SMART_HOME -> "Smart-Home (Schreiben = freigegebene Geräte schalten)"
    Module.PANTRY -> "Vorrat (Schreiben = Bestand ändern)"; Module.DEPARTURES -> "Abfahrten Bus & Bahn"
    Module.GUARD -> "Kindergeräte (Lesen = eigene Bildschirmzeit sehen und Freigaben anfragen)"
    Module.DAY_PLANS -> "Tagesablauf (Lesen = eigenen Plan sehen und abhaken)"; Module.ROUTINES -> "Routinen"
    Module.SCANNER -> "Zettel-Scanner (Termine anlegen braucht Kalender: Schreiben)"; Module.LEVEL -> "Level & Sticker"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String) {
    val scope = rememberCoroutineScope()
    val member = vm.member(memberId)
    var levels by remember { mutableStateOf<Map<Module, PermissionLevel>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    // Sortierung (0.15.0): alphabetisch oder wie in der App; gemerkt im Gerät
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val sortPrefs = remember { ctx.getSharedPreferences("permissions_ui", android.content.Context.MODE_PRIVATE) }
    var alpha by remember { mutableStateOf(sortPrefs.getBoolean("alpha", true)) }
    LaunchedEffect(memberId) { runCatching { levels = vm.api.permissions(memberId).levels }.onFailure { error = it.message } }

    SubScaffold("Rechte: ${member?.name ?: ""}", nav, actions = {
        TextButton(enabled = levels != null, onClick = {
            scope.launch {
                runCatching { levels = vm.api.setPermissions(PermissionsDto(memberId, levels!!)).levels; saved = true }.onFailure { error = it.message }
            }
        }) { Text("Speichern") }
    }) { pad ->
        val l = levels
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                ErrorText(error)
                if (saved) Text("Gespeichert ✓", color = MaterialTheme.colorScheme.primary)
                Text("Vorlage anwenden:", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    listOf(PermissionTemplate.CHILD_UNDER_10 to "unter 10", PermissionTemplate.CHILD_10_PLUS to "ab 10", PermissionTemplate.TEEN to "Teenager").forEach { (t, label) ->
                        AssistChip(onClick = {
                            scope.launch { runCatching { levels = vm.api.applyTemplate(memberId, t).levels; saved = true }.onFailure { error = it.message } }
                        }, label = { Text(label) })
                    }
                }
                if (member != null && member.role != Role.PARENT) {
                    OutlinedButton(onClick = { nav.navigate("home-layout/$memberId") }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Icon(Icons.Default.Dashboard, null); Spacer(Modifier.width(8.dp)); Text("Startseite „Heute“ einrichten")
                    }
                }
                if (member != null && member.role == Role.CHILD) {
                    var kid by remember(member.kidMode) { mutableStateOf(member.kidMode) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Kinder-Modus", fontWeight = FontWeight.SemiBold)
                            Text("Große Bilder, Vorlesen, großer SOS-Knopf; Einstellungen gesperrt", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(kid, { on ->
                            kid = on
                            scope.launch { runCatching { vm.api.updateMember(memberId, UpdateMemberRequest(kidMode = on)); vm.refresh() }.onFailure { error = it.message; kid = !on } }
                        })
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Sortieren:", style = MaterialTheme.typography.labelLarge)
                    FilterChip(alpha, { alpha = true; sortPrefs.edit().putBoolean("alpha", true).apply() }, label = { Text("A–Z") })
                    FilterChip(!alpha, { alpha = false; sortPrefs.edit().putBoolean("alpha", false).apply() }, label = { Text("Wie in der App") })
                }
            }
            if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else items(if (alpha) Module.entries.sortedBy { it.label().lowercase(java.util.Locale.GERMAN) } else Module.entries.toList(), key = { it.name }) { mod ->
                val locked = mod in Permissions.PARENT_ONLY
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(mod.label() + if (locked) " (nur Eltern)" else "")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        PermissionLevel.entries.forEachIndexed { i, lvl ->
                            SegmentedButton(
                                selected = l[mod] == lvl,
                                enabled = !locked,
                                onClick = { levels = l + (mod to lvl); saved = false },
                                shape = SegmentedButtonDefaults.itemShape(i, 3),
                                label = { Text(when (lvl) { PermissionLevel.NONE -> "Aus"; PermissionLevel.READ -> "Lesen"; PermissionLevel.WRITE -> "Schreiben" }) },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ====================== Geräte ======================

@Composable
fun DevicesScreen(vm: FamilyViewModel, nav: NavHostController) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<DeviceDto>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() { runCatching { devices = vm.api.devices() }.onFailure { error = it.message } }
    LaunchedEffect(Unit) { load() }
    var link by remember { mutableStateOf<InviteDto?>(null) }
    val members by vm.members.collectAsStateWithLifecycle()
    var pickFor by remember { mutableStateOf(false) }
    var pickGames by remember { mutableStateOf(false) }
    fun createLink(memberId: String, games: Boolean = false) = scope.launch {
        error = null
        runCatching {
            val inv = vm.api.createInvite(InviteCreateRequest(Role.PARENT, 30, forMemberId = memberId, gamesOnly = games))
            // Ein Server vor 0.19.7 kennt die Begrenzung nicht und hätte einen Code mit allen Rechten ausgestellt
            if (games && !inv.gamesOnly) { vm.api.revokeInvite(inv.id); error("Spiele-Tablets brauchen den Server ab Version 0.19.7. Bitte zuerst den Server aktualisieren.") }
            inv
        }.onSuccess { link = it }.onFailure { error = it.message }
    }
    SubScaffold("Angemeldete Geräte", nav) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            item { ErrorText(error) }
            if (vm.isParent) item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Mit demselben Konto auf einem weiteren Handy oder Tablet anmelden: Code erzeugen und auf dem neuen Gerät unter „Mit Einladung beitreten“ scannen oder eingeben.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.myId?.let { createLink(it) } }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Weiteres Gerät für mich") }
                        OutlinedButton(onClick = { pickFor = true }) { Text("Für …") }
                    }
                    Text(
                        "🎮 Spiele-Tablet: mit dem Profil einer Person verknüpft (Kind oder erwachsen), zeigt aber nur die Familienspiele. Kalender, Chat, Fotos und Standorte bekommt das Tablet nie vom Server.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                    )
                    OutlinedButton(onClick = { pickGames = true }) { Icon(Icons.Default.SportsEsports, null); Spacer(Modifier.width(6.dp)); Text("Spiele-Tablet verbinden") }
                }
            }
            items(devices, key = { it.id }) { d ->
                ListItem(
                    leadingContent = { MemberAvatar(vm.member(d.memberId), 40.dp) },
                    headlineContent = { Text((if (d.gamesOnly) "🎮 " else "") + d.name + if (d.current) " (dieses Gerät)" else "") },
                    supportingContent = { Text("${vm.member(d.memberId)?.name ?: ""}${if (d.gamesOnly) " · nur Spiele" else ""} · zuletzt aktiv ${d.lastSeen.toLocalDateTime().format(DateTimeFormatter.ofPattern("d.M. HH:mm", DE))}") },
                    trailingContent = {
                        if (!d.current) IconButton(onClick = { scope.launch { runCatching { vm.api.revokeDevice(d.id) }.onFailure { error = it.message }; load() } }) {
                            Icon(Icons.Default.LinkOff, "Abmelden")
                        }
                    },
                )
            }
        }
    }
    if (pickFor || pickGames) AlertDialog(
        onDismissRequest = { pickFor = false; pickGames = false },
        title = { Text(if (pickGames) "Wer spielt auf dem Tablet?" else "Weiteres Gerät für …") },
        text = {
            Column {
                members.forEach { m ->
                    ListItem(
                        leadingContent = { MemberAvatar(m, 36.dp) },
                        headlineContent = { Text(m.name) },
                        modifier = Modifier.clickable { val g = pickGames; pickFor = false; pickGames = false; createLink(m.id, g) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { pickFor = false; pickGames = false }) { Text("Abbrechen") } },
    )
    link?.let { inv ->
        AlertDialog(
            onDismissRequest = { link = null; scope.launch { load() } },
            title = { Text((if (inv.gamesOnly) "Spiele-Tablet für " else "Weiteres Gerät für ") + (inv.prefillName ?: "")) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text((if (inv.gamesOnly) "Auf dem Tablet" else "Auf dem neuen Gerät") + ": Familyplaner öffnen → „Mit Einladung beitreten“ → QR-Code scannen, Namen leer lassen. Gilt 30 Minuten und nur einmal." +
                        (if (inv.gamesOnly) " Danach erscheinen dort nur die Familienspiele." else ""),
                        style = MaterialTheme.typography.bodySmall)
                    Text(inv.code ?: "", fontFamily = FontFamily.Monospace, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    inv.joinUri?.let { QrCode(it, 200.dp) }
                }
            },
            confirmButton = { TextButton(onClick = { link = null; scope.launch { load() } }) { Text("Fertig") } },
            dismissButton = { TextButton(onClick = { scope.launch { runCatching { vm.api.revokeInvite(inv.id) }; link = null } }) { Text("Widerrufen") } },
        )
    }
}


/** Eltern legen die 4-stellige PIN fest, mit der ein SOS-Alarm nach 5 Sekunden beendet wird. */
@Composable
private fun AlarmPinSetupDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val ok = de.reuschlerit.familyplaner.shared.AlarmPins.valid(a) && a == b
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SOS-Alarm-PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Läuft ein SOS-Alarm länger als 5 Sekunden, lässt er sich nur mit dieser PIN beenden. Sie gilt für alle Kinderhandys der Familie.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf("Neue PIN (4 Ziffern)" to a, "PIN wiederholen" to b).forEachIndexed { i, (label, v) ->
                    OutlinedTextField(v, { t -> val f = t.filter { it.isDigit() }.take(4); if (i == 0) a = f else b = f },
                        label = { Text(label) }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword))
                }
                if (b.length == 4 && a != b) Text("Die PINs stimmen nicht überein.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(a) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}


/** 0.19.4: Favoriten auswählen – Häkchen setzen; die Reihenfolge entspricht der Reihenfolge des Anhakens. */
@Composable
private fun FavoritesDialog(allowed: List<de.reuschlerit.familyplaner.ui.home.AppModule>, current: List<String>, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(current.filter { k -> allowed.any { it.key == k } }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Favoriten") },
        text = {
            Column {
                Text("Diese Bereiche stehen unter „Mehr“ direkt unter der Suche.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(allowed.size) { i ->
                        val m = allowed[i]
                        val on = m.key in chosen
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable { chosen = if (on) chosen - m.key else chosen + m.key }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(de.reuschlerit.familyplaner.ui.home.MODULE_EMOJI[m.key] ?: "⭐", fontSize = 22.sp, modifier = Modifier.width(36.dp))
                            Text(m.title, modifier = Modifier.weight(1f))
                            if (on) Text("${chosen.indexOf(m.key) + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 4.dp))
                            Checkbox(on, { chosen = if (on) chosen - m.key else chosen + m.key })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { de.reuschlerit.familyplaner.ui.theme.DesignStore.update { it.copy(favorites = chosen) }; onDismiss() }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
