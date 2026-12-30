package de.reuschlerit.familyplaner.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.withResumed
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import androidx.navigation.NavType
import androidx.navigation.navArgument
import de.reuschlerit.familyplaner.ui.components.LocalMediaUrl
import de.reuschlerit.familyplaner.shared.Module
import de.reuschlerit.familyplaner.shared.Role
import de.reuschlerit.familyplaner.ui.screens.*
import de.reuschlerit.familyplaner.ui.map.*
import de.reuschlerit.familyplaner.ui.modules.*

private data class Tab(val route: String, val label: String, val icon: ImageVector, val module: Module)

private val tabs = listOf(
    Tab("home", "Heute", Icons.Default.Home, Module.HOME),
    Tab("calendar", "Kalender", Icons.Default.CalendarMonth, Module.CALENDAR),
    Tab("tasks", "Aufgaben", Icons.Default.TaskAlt, Module.TASKS),
    Tab("map", "Karte", Icons.Default.Map, Module.MAP),
    Tab("chat", "Chat", Icons.Default.Forum, Module.CHAT),
)

/** Hauptansicht mit unterer Navigation (Heute, Kalender, Aufgaben, Karte, Chat + Mehr) laut Entwürfen. */
@Composable
fun MainScreen(deepLink: Intent?, onDeepLinkHandled: () -> Unit, vm: FamilyViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val me by vm.me.collectAsStateWithLifecycle()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val activityContext = androidx.compose.ui.platform.LocalContext.current
    // „Zuletzt geöffnet“ unter Mehr: nur Bereiche aus dem Katalog merken
    LaunchedEffect(current) { de.reuschlerit.familyplaner.ui.home.ModuleCatalog.byRoute(current)?.let { de.reuschlerit.familyplaner.ui.screens.UsageStore.opened(it.key) } }

    LaunchedEffect(deepLink) {
        if (deepLink?.action == Intent.ACTION_SEND) {
            // „Teilen“ → Familyplaner: Rezept-Link importieren
            deepLink.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.contains("http") }?.let { nav.navigate("recipe-import?text=" + android.net.Uri.encode(it.take(2000))) }
            onDeepLinkHandled()
        } else if (deepLink?.data?.host == "pair") {
            // 0.20.0: QR-Code eines Infoscreens mit der Handy-Kamera gescannt
            nav.navigate("infoscreens?pair=" + android.net.Uri.encode(deepLink.dataString))
            onDeepLinkHandled()
        } else if (deepLink?.data?.host == "babyfon") {
            // 0.32.0: QR-Code eines Babygeräts mit der Handy-Kamera gescannt
            if (vm.mayUseBabyfon()) deepLink.dataString?.let { activityContext.startActivity(de.reuschlerit.familyplaner.baby.BabyActivity.intent(activityContext, link = it)) }
            onDeepLinkHandled()
        } else if (deepLink?.data != null) {
            // Aus einer Benachrichtigung geöffnet → als gelesen markieren (11.6)
            deepLink.getStringExtra(de.reuschlerit.familyplaner.Notifications.EXTRA_NOTIFICATION_LINK)?.let { vm.markNotificationRead(it) }
                ?: deepLink.dataString?.let { vm.markNotificationRead(it) }
            nav.handleDeepLink(deepLink)
            onDeepLinkHandled()
        }
    }
    // 0.19.7: Spiele-Tablet – verknüpft mit dem Konto eines Mitglieds, zeigt aber nur die Familienspiele
    val gamesOnly = vm.gamesOnly
    LaunchedEffect(current) { if (gamesOnly && current != null && current !in GAME_ROUTES && !nav.popBackStack("games", false)) nav.navigate("games") }
    LaunchedEffect(Unit) { if (!gamesOnly) vm.refreshNotifications() }
    // 0.19.8: im Spiel (nicht in der Spiele-Übersicht) bleibt das Display an
    if (current != null && current != "games" && current in GAME_ROUTES) de.reuschlerit.familyplaner.games.KeepScreenOnWhilePlaying()
    de.reuschlerit.familyplaner.sos.FindingOverlay()

    // Infoscreen-Gerät (Wand-Tablet): nur die Übersicht im Kioskmodus, keine Navigation und keine Einstellungen.
    // Alles Weitere legen die Eltern unter Mehr → Infoscreens fest.
    val layouts by vm.homeLayouts.collectAsStateWithLifecycle()
    val isInfoscreen = me?.member?.role == Role.DEVICE
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val unlocked by de.reuschlerit.familyplaner.kiosk.KioskUnlock.unlocked.collectAsStateWithLifecycle()
    LaunchedEffect(isInfoscreen, me != null, unlocked) {
        if (me == null || activity == null) return@LaunchedEffect
        if (isInfoscreen && unlocked) de.reuschlerit.familyplaner.kiosk.Kiosk.unlock(activity)
        // Anheften geht nur im Vordergrund
        else if (isInfoscreen) (activity as androidx.lifecycle.LifecycleOwner).lifecycle.withResumed { de.reuschlerit.familyplaner.kiosk.Kiosk.enter(activity) }
        else de.reuschlerit.familyplaner.kiosk.Kiosk.leave(activity)
    }
    if (isInfoscreen) {
        if (!unlocked) de.reuschlerit.familyplaner.kiosk.ImmersiveMode()
        // 0.19.7: „Display aus“ gilt auch, wenn gerade ein freigegebener Bereich offen ist
        val screenOff by de.reuschlerit.familyplaner.kiosk.ScreenPower.off.collectAsStateWithLifecycle()
        LaunchedEffect(screenOff) { if (screenOff) nav.popBackStack("home", false) }
        // Kiosk: nur freigegebene Bereiche öffnen, keine Einstellungen; nach 3 Minuten zurück zur Übersicht
        LaunchedEffect(current) {
            val r = current ?: return@LaunchedEffect
            if (r != "home" && de.reuschlerit.familyplaner.kiosk.Kiosk.blockedRoute(r)) { nav.popBackStack("home", false); return@LaunchedEffect }
            if (r != "home") { kotlinx.coroutines.delay(180_000); nav.popBackStack("home", false) }
        }
    }

    val visibleTabs = tabs.filter { me == null || vm.canSee(it.module) }
    val showBar = !isInfoscreen && !gamesOnly && (current == null || current in visibleTabs.map { it.route } || current == "more")

    val design by de.reuschlerit.familyplaner.ui.theme.DesignStore.settings.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalMediaUrl provides { id, thumb -> vm.mediaUrl(id, thumb) }) {
    de.reuschlerit.familyplaner.ui.theme.AppBackground(design, weather) {
    Scaffold(
        snackbarHost = { de.reuschlerit.familyplaner.ui.components.FeedbackHost() },
        containerColor = if (de.reuschlerit.familyplaner.ui.theme.LocalBackgroundActive.current) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = { nav.navigateTab(tab.route) },
                        icon = {
                            val unread = if (tab.route == "chat") chats.sumOf { it.unread } else 0
                            if (unread > 0) BadgedBox(badge = { Badge { Text("$unread") } }) { Icon(tab.icon, null) } else Icon(tab.icon, null)
                        },
                        label = { Text(tab.label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)) },
                        colors = navColors(),
                    )
                }
                NavigationBarItem(
                    selected = current == "more",
                    onClick = { nav.navigateTab("more") },
                    icon = { Icon(Icons.Default.Menu, null) },
                    label = { Text("Mehr", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)) },
                    colors = navColors(),
                )
                }
            }
        },
    ) { pad ->
        // 0.19.10: Der Infoscreen hält den Abstand zu den Leisten selbst ein; so bleibt am Rand kein heller Streifen
        val full = isInfoscreen && (current == null || current == "home")
        NavHost(nav, startDestination = if (gamesOnly) "games" else "home", modifier = if (full) Modifier else Modifier.padding(pad)) {
            composable("home") {
                when {
                    isInfoscreen -> de.reuschlerit.familyplaner.ui.infoscreen.InfoScreen(
                        vm, layouts.firstOrNull { it.data.memberId == me?.member?.id }?.data,
                        onOpen = { route -> nav.navigate(route) },
                    )
                    me?.member?.kidMode == true -> KidHomeScreen(nav)
                    else -> HomeScreen(vm, nav)
                }
            }
            // ---------- Etappe 5a: Module Phase 2 ----------
            composable("meals", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/meals" })) { MealsScreen(nav) }
            composable("meals/wishes", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/meals/wishes" })) { MealsScreen(nav, initialTab = 2) }
            composable("recipe/{id}") { e -> RecipeScreen(nav, e.arguments?.getString("id")!!) }
            composable("recipe-edit/{id}") { e -> RecipeEditScreen(nav, e.arguments?.getString("id")!!.takeIf { it != "new" }) }
            composable("recipe-import?text={text}", arguments = listOf(navArgument("text") { type = NavType.StringType; defaultValue = "" })) { e ->
                RecipeImportScreen(nav, e.arguments?.getString("text") ?: "")
            }
            composable("cook/{id}?servings={servings}", arguments = listOf(navArgument("servings") { type = NavType.IntType; defaultValue = 4 })) { e ->
                CookModeScreen(nav, e.arguments?.getString("id")!!, e.arguments?.getInt("servings") ?: 4)
            }
            composable("timetable", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/timetable" })) { TimetableScreen(nav) }
            composable("timetable-edit/{member}") { e -> TimetableEditScreen(nav, e.arguments?.getString("member")!!) }
            composable("allowance", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/allowance" })) { AllowanceScreen(nav) }
            composable("wishlist", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/wishlist" })) { WishlistScreen(nav) }
            composable("birthdays", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/birthdays" })) { BirthdaysScreen(nav) }
            composable("rides") { RidesScreen(nav) }
            composable("ride/{id}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/ride/{id}" })) { e -> RidesScreen(nav, highlight = e.arguments?.getString("id")) }
            composable("weather-places") { WeatherPlacesScreen(nav) }
            composable("backup") { de.reuschlerit.familyplaner.ui.screens.BackupScreen(vm, nav) }
            composable("weather", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/weather" })) { de.reuschlerit.familyplaner.ui.weather.WeatherScreen(nav) }
            composable("household", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/household" })) { de.reuschlerit.familyplaner.ui.phase3.HouseholdScreen(nav) }
            composable("codes", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/codes" })) { de.reuschlerit.familyplaner.ui.phase3.CodesScreen(nav) }
            composable("guard", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/guard" })) { de.reuschlerit.familyplaner.ui.guard.GuardScreen(nav) }
            composable("guard/{memberId}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/guard/{memberId}" })) { e ->
                de.reuschlerit.familyplaner.ui.guard.GuardChildScreen(nav, e.arguments?.getString("memberId") ?: "")
            }
            composable("guard-live/{id}") { e -> de.reuschlerit.familyplaner.ui.guard.GuardLiveScreen(nav, e.arguments?.getString("id") ?: "") }
            // Eigene Oberfläche: öffnen und diese Seite gleich wieder schließen
            composable("babyfon", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/babyfon" })) {
                LaunchedEffect(Unit) { if (vm.mayUseBabyfon()) activityContext.startActivity(de.reuschlerit.familyplaner.baby.BabyActivity.intent(activityContext)); nav.popBackStack() }
            }
            composable("tickets", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/tickets" })) { de.reuschlerit.familyplaner.ui.phase3.TicketsScreen(nav) }
            composable("holidays", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/holidays" })) { de.reuschlerit.familyplaner.ui.phase3.HolidaysScreen(nav) }
            composable("trips", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/trips" })) { de.reuschlerit.familyplaner.ui.phase3.TripsScreen(nav) }
            composable("trip/{id}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/trip/{id}" })) { e -> de.reuschlerit.familyplaner.ui.phase3.TripScreen(nav, e.arguments?.getString("id")!!) }
            composable("medication", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/medication" })) { de.reuschlerit.familyplaner.ui.phase3.MedicationScreen(nav) }
            composable("gallery", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/gallery" })) { de.reuschlerit.familyplaner.ui.phase3.GalleryScreen(nav) }
            composable("gallery/{id}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/gallery/{id}" })) { e -> de.reuschlerit.familyplaner.ui.phase3.AlbumScreen(nav, e.arguments?.getString("id")!!) }
            composable("subscriptions", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/subscriptions" })) { de.reuschlerit.familyplaner.ui.extras.SubscriptionsScreen(nav) }
            composable("sizes", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/sizes" })) { de.reuschlerit.familyplaner.ui.extras.SizesScreen(nav) }
            composable("memories", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/memories" })) { de.reuschlerit.familyplaner.ui.extras.MemoriesScreen(nav) }
            composable("polls", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/polls" })) { de.reuschlerit.familyplaner.ui.extras.PollsScreen(nav) }
            composable("waste", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/waste" })) { de.reuschlerit.familyplaner.ui.extras.WasteScreen(nav) }
            composable("smarthome", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/smarthome" })) { de.reuschlerit.familyplaner.ui.extras.SmartHomeScreen(nav) }
            composable("smarthome/rules") { de.reuschlerit.familyplaner.ui.living.SmartRulesScreen(nav) }
            composable("pantry", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/pantry" })) { de.reuschlerit.familyplaner.ui.living.PantryScreen(nav) }
            composable("departures", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/departures" })) { de.reuschlerit.familyplaner.ui.living.DeparturesScreen(nav) }
            composable("dayplans", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/dayplans" })) { de.reuschlerit.familyplaner.ui.living.DayPlanScreen(nav) }
            composable("serverhealth", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/serverhealth" })) { de.reuschlerit.familyplaner.ui.living.ServerHealthScreen(nav) }
            composable("scanner", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/scanner" })) { de.reuschlerit.familyplaner.ui.extras.ScannerScreen(nav) }
            composable("scanner/receipt") { de.reuschlerit.familyplaner.ui.extras.ScannerScreen(nav, receipt = true) }
            composable("countdowns", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/countdowns" })) { de.reuschlerit.familyplaner.ui.phase3.CountdownsScreen(nav) }
            composable("games", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/games" })) {
                de.reuschlerit.familyplaner.games.GamesScreen(nav, tabletTop = if (!gamesOnly) null else { { GamesTabletHeader(vm, me?.member) } })
            }
            composable("arcade/{key}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/arcade/{key}" })) { e ->
                de.reuschlerit.familyplaner.games.ArcadeScreen(nav, e.arguments?.getString("key") ?: "blocks")
            }
            composable("petworld", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/petworld" })) { de.reuschlerit.familyplaner.games.PetWorldScreen(nav) }
            composable("game/{id}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/game/{id}" })) { e -> de.reuschlerit.familyplaner.games.GameScreen(nav, e.arguments?.getString("id")!!) }
            composable("level", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/level" })) { de.reuschlerit.familyplaner.level.LevelScreen(nav) }
            composable("stickers", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/stickers" })) { de.reuschlerit.familyplaner.level.StickerAlbumScreen(nav) }
            composable("stickers/{member}") { e -> de.reuschlerit.familyplaner.level.StickerAlbumScreen(nav, e.arguments?.getString("member")) }
            composable("calls", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/calls" })) { CallsScreen(vm, nav) }
            composable("search") { AppSearchScreen(vm, nav) }
            composable("home-layout/{id}") { e -> HomeLayoutScreen(vm, nav, e.arguments?.getString("id")!!) }
            composable("infoscreens?pair={pair}", arguments = listOf(navArgument("pair") { type = NavType.StringType; defaultValue = "" })) { e ->
                de.reuschlerit.familyplaner.ui.infoscreen.InfoscreensScreen(vm, nav, e.arguments?.getString("pair") ?: "")
            }
            composable("infoscreen/{id}") { e -> de.reuschlerit.familyplaner.ui.infoscreen.InfoscreenSettingsScreen(vm, nav, e.arguments?.getString("id")!!) }
            composable("cycle", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/cycle" })) { de.reuschlerit.familyplaner.cycle.CycleScreen(nav) }
            composable("cycle-settings") { de.reuschlerit.familyplaner.cycle.CycleSettingsScreen(nav) }
            composable("calendar") { CalendarScreen(vm, nav) }
            composable(
                "event/{id}?title={title}&start={start}&allDay={allDay}",
                arguments = listOf(
                    navArgument("title") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("start") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("allDay") { type = NavType.BoolType; defaultValue = false },
                ),
                deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/event/{id}" }),
            ) { entry ->
                val a = entry.arguments
                EventEditScreen(
                    vm, nav, a?.getString("id")?.takeIf { it != "new" },
                    prefillTitle = a?.getString("title"),
                    prefillStart = a?.getLong("start")?.takeIf { it > 0 },
                    prefillAllDay = a?.getBoolean("allDay") ?: false,
                )
            }
            composable("calendar-import") { CalendarImportScreen(vm, nav) }
            composable(
                "tasks",
                deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/task/{id}" }),
            ) { TasksScreen(vm, nav) }
            composable("shopping", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/shopping" })) { ShoppingScreen(vm, nav) }
            composable("shopping/{list}") { entry -> ShoppingListScreen(vm, nav, entry.arguments?.getString("list")!!) }
            composable("shopping-terms/{list}") { entry -> ShoppingTermsScreen(vm, nav, entry.arguments?.getString("list")!!) }
            composable("map", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/map" })) { MapScreen(vm, nav) }
            composable("map/{member}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/map/{member}" })) { entry ->
                MapScreen(vm, nav, focusMemberId = entry.arguments?.getString("member"))
            }
            composable("sos/{member}", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/sos/{member}" })) { entry ->
                SosScreen(vm, nav, entry.arguments?.getString("member")!!)
            }
            composable("history/{member}") { entry -> HistoryScreen(vm, nav, entry.arguments?.getString("member")!!) }
            composable("zones") { ZonesScreen(vm, nav) }
            composable(
                "zone/{id}?lat={lat}&lon={lon}",
                arguments = listOf(
                    navArgument("lat") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("lon") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val a = entry.arguments
                ZoneEditScreen(vm, nav, a?.getString("id")?.takeIf { it != "new" }, a?.getString("lat")?.toDoubleOrNull(), a?.getString("lon")?.toDoubleOrNull())
            }
            composable("location-settings", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/location-settings" })) { LocationSettingsScreen(vm, nav) }
            composable("notifications", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/notifications" })) { NotificationCenterScreen(vm, nav) }
            composable(
                "notification-settings?member={member}",
                arguments = listOf(navArgument("member") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { entry -> NotificationSettingsScreen(vm, nav, entry.arguments?.getString("member")) }
            composable("chat") { ChatListScreen(vm, nav) }
            composable(
                "chat/{id}",
                deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/chat/{id}" }),
            ) { entry -> ChatScreen(vm, nav, entry.arguments?.getString("id")!!) }
            composable("pinboard", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/pinboard" })) { PinboardScreen(vm, nav) }
            composable("emergency") { EmergencyScreen(vm, nav) }
            composable("routines", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/routines" })) {
                de.reuschlerit.familyplaner.ui.automation.RoutinesScreen(nav)
            }
            composable("family") { FamilySettingsScreen(vm, nav) }
            composable("more", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/update/{code}" })) { MoreScreen(vm, nav) }
            composable("design") { de.reuschlerit.familyplaner.ui.screens.DesignScreen(nav) }
            composable("tiles-edit") { de.reuschlerit.familyplaner.ui.home.TilesEditScreen(vm, nav) }
            composable(
                "profile?member={member}",
                arguments = listOf(navArgument("member") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { entry -> ProfileScreen(vm, nav, entry.arguments?.getString("member")) }
            composable("members") { MembersScreen(vm, nav) }
            composable("former-members") { FormerMembersScreen(vm, nav) }
            composable("invite") { InviteScreen(vm, nav) }
            composable("requests", deepLinks = listOf(navDeepLink { uriPattern = "familyplaner://open/requests" })) { JoinRequestsScreen(vm, nav) }
            composable("permissions/{id}") { entry -> PermissionsScreen(vm, nav, entry.arguments?.getString("id")!!) }
            composable("devices") { DevicesScreen(vm, nav) }
        }
    }
    }
    }
    // 0.19.10: Home-Taste zum Entsperren, auch in freigegebenen Bereichen
    if (isInfoscreen) de.reuschlerit.familyplaner.kiosk.KioskUnlockOverlay()
}

private val GAME_ROUTES = setOf("games", "game/{id}", "arcade/{key}", "petworld")

/** Spiele-Tablet: wer hier spielt, und bei Bedarf der Hinweis auf eine neue App-Version. */
@Composable
private fun GamesTabletHeader(vm: FamilyViewModel, me: de.reuschlerit.familyplaner.shared.MemberDto?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        de.reuschlerit.familyplaner.update.AppUpdateCard(vm.updater, Modifier.fillMaxWidth())
        de.reuschlerit.familyplaner.ui.components.FpCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                de.reuschlerit.familyplaner.ui.components.MemberAvatar(me, 44.dp)
                Column {
                    Text(if (me == null) "Spiele-Tablet" else "Hier spielt ${me.name}", style = MaterialTheme.typography.titleMedium)
                    Text("Spiele-Tablet: Alle Spielstände zählen für dieses Profil.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun ComingSoon(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Construction, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.primary,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
)
