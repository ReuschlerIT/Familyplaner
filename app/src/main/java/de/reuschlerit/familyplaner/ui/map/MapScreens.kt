package de.reuschlerit.familyplaner.ui.map

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import java.time.LocalDate
import java.time.format.DateTimeFormatter

fun agoText(at: Long, now: Long = System.currentTimeMillis()): String {
    val min = ((now - at) / 60_000).coerceAtLeast(0)
    return when {
        min < 1 -> "gerade eben"
        min < 60 -> "vor $min Min."
        min < 24 * 60 -> "vor ${min / 60} Std."
        else -> "vor ${min / 1440} Tagen"
    }
}

// ====================== Karte ======================

@Composable
fun MapScreen(vm: FamilyViewModel, nav: NavHostController, focusMemberId: String? = null, mapVm: MapViewModel = hiltViewModel()) {
    val config by mapVm.config.collectAsStateWithLifecycle()
    val latest by mapVm.latest.collectAsStateWithLifecycle()
    val zones by mapVm.zones.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val addresses by mapVm.addresses.collectAsStateWithLifecycle()
    val avatars by mapVm.avatars.collectAsStateWithLifecycle()
    val error by mapVm.error.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val markerPx = with(density) { 48.dp.roundToPx() }
    val snackbar = remember { SnackbarHostState() }

    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    var selected by remember { mutableStateOf(focusMemberId) }
    var pressed by remember { mutableStateOf<LatLng?>(null) }
    var cameraSet by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AddressResult>>(emptyList()) }
    // Ansicht (je Gerät): 3D-Blick schräg von vorne (Standard) oder von oben; Satellit an/aus
    val mapCtx = androidx.compose.ui.platform.LocalContext.current
    val mapPrefs = remember { mapCtx.getSharedPreferences("map", android.content.Context.MODE_PRIVATE) }
    var view3d by remember { mutableStateOf(mapPrefs.getBoolean("3d", true)) }
    var satellite by remember { mutableStateOf(mapPrefs.getBoolean("satellite", false)) }
    val tilt = if (view3d) 55.0 else 0.0

    LaunchedEffect(map, view3d) {
        val (m, _) = map ?: return@LaunchedEffect
        m.animateCamera(CameraUpdateFactory.tiltTo(tilt), 500)
    }
    LaunchedEffect(map, satellite, config) {
        val (_, style) = map ?: return@LaunchedEffect
        MapLayers.satellite(style, config.satelliteTiles, config.satelliteAttribution, satellite)
    }

    LaunchedEffect(Unit) {
        while (true) {
            mapVm.refreshLatest()
            delay(30_000)
        }
    }
    LaunchedEffect(members) { members.forEach { mapVm.loadAvatar(it.id, it.avatarMediaId) } }
    LaunchedEffect(query) {
        if (query.length < 3) { results = emptyList(); return@LaunchedEffect }
        delay(500)
        results = mapVm.search(query, latest.firstOrNull { it.memberId == vm.myId })
    }

    // Mitglieder als runde Profilbilder
    LaunchedEffect(map, latest, avatars, selected, members) {
        val (_, style) = map ?: return@LaunchedEffect
        val features = latest.mapNotNull { loc ->
            val m = members.firstOrNull { it.id == loc.memberId } ?: return@mapNotNull null
            val key = "m-${m.id}-${m.avatarMediaId}-${loc.memberId == selected}-${mapVm.avatarFor(m.id, m.avatarMediaId) != null}"
            if (style.getImage(key) == null) {
                style.addImage(key, memberMarker(m.name, m.color, mapVm.avatarFor(m.id, m.avatarMediaId), markerPx, loc.memberId == selected))
            }
            Feature.fromGeometry(Point.fromLngLat(loc.lon, loc.lat)).apply {
                addStringProperty("id", m.id); addStringProperty("image", key)
            }
        }
        MapLayers.set(style, MapLayers.SRC_MEMBERS, features)
    }
    LaunchedEffect(map, zones) {
        val (_, style) = map ?: return@LaunchedEffect
        MapLayers.zones(style, zones.map { it.id to it.data })
    }
    LaunchedEffect(map, pressed) {
        val (_, style) = map ?: return@LaunchedEffect
        MapLayers.point(style, MapLayers.SRC_PIN, pressed?.latitude, pressed?.longitude)
    }
    // Kamera einmalig ausrichten: auf die gesuchte Person, sonst alle, sonst den Wohnort
    LaunchedEffect(map, latest) {
        val (m, _) = map ?: return@LaunchedEffect
        if (cameraSet) return@LaunchedEffect
        val focus = latest.firstOrNull { it.memberId == focusMemberId }
        val mine = latest.firstOrNull { it.memberId == vm.myId }?.let { LatLng(it.lat, it.lon) }
            ?: mapVm.sharing.lastKnown()?.let { LatLng(it.latitude, it.longitude) }
        val points = latest.map { LatLng(it.lat, it.lon) }
        fun at(p: LatLng, zoom: Double) = m.moveCamera(CameraUpdateFactory.newCameraPosition(
            org.maplibre.android.camera.CameraPosition.Builder().target(p).zoom(zoom).tilt(tilt).build()))
        // Start wie nach „Mein Standort“ (Zoom 15), nicht ganz nah heran
        when {
            focus != null -> at(LatLng(focus.lat, focus.lon), 15.0)
            mine != null -> at(mine, 15.0)
            points.size >= 2 -> MapLayers.bounds(points)?.let {
                m.moveCamera(CameraUpdateFactory.newLatLngBounds(it, 160))
                at(m.cameraPosition.target ?: points.first(), minOf(m.cameraPosition.zoom, 15.0))
            }
            points.size == 1 -> at(points.first(), 15.0)
            me?.family?.latitude != null -> at(LatLng(me!!.family.latitude!!, me!!.family.longitude!!), 13.0)
            // Noch keine Position bekannt: Deutschland zeigen statt einer leeren Weltkarte
            else -> { m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(51.1, 10.4), 5.5)); return@LaunchedEffect }
        }
        if (latest.isNotEmpty() || focusMemberId == null) cameraSet = true
    }

    fun center(lat: Double, lon: Double, zoom: Double = 15.0) {
        map?.first?.animateCamera(CameraUpdateFactory.newCameraPosition(
            org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).tilt(tilt).build()), 600)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            FamilyMapView(config.styleLight.let { if (de.reuschlerit.familyplaner.ui.theme.isAppDark() && de.reuschlerit.familyplaner.ui.theme.LocalDesign.current.darkMap) config.styleDark else it }, Modifier.fillMaxSize()) { m, style ->
                val first = map == null
                map = m to style
                if (first) m.addOnMapClickListener { ll ->
                    val hit = m.queryRenderedFeatures(m.projection.toScreenLocation(ll), MapLayers.LAYER_MEMBERS).firstOrNull()
                    selected = hit?.getStringProperty("id")
                    pressed = null
                    hit != null
                }
                if (first) m.addOnMapLongClickListener { ll ->
                    pressed = ll
                    selected = null
                    mapVm.resolveAddress(ll.latitude, ll.longitude)
                    true
                }
            }

            // Suchleiste oben + Knöpfe
            Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(28.dp), shadowElevation = 4.dp, modifier = Modifier.weight(1f)) {
                        TextField(
                            query, { query = it },
                            placeholder = { Text("Adresse oder Ort suchen") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Leeren") } },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    SosButton { mapVm.sendSos { msg -> scope.launch { snackbar.showSnackbar(msg, duration = SnackbarDuration.Long) } } }
                }
                if (results.isNotEmpty()) Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, modifier = Modifier.padding(top = 6.dp).fillMaxWidth()) {
                    Column {
                        results.forEach { r ->
                            ListItem(
                                headlineContent = { Text(r.label, maxLines = 2) },
                                leadingContent = { Icon(Icons.Default.Place, null) },
                                modifier = Modifier.clickable {
                                    pressed = LatLng(r.lat, r.lon); selected = null; query = ""; results = emptyList()
                                    mapVm.resolveAddress(r.lat, r.lon)
                                    center(r.lat, r.lon, 16.0)
                                },
                            )
                        }
                    }
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip(onClick = { nav.navigate("zones") }, label = { Text("Zonen") }, leadingIcon = { Icon(Icons.Default.Shield, null) },
                        colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface))
                    AssistChip(onClick = { nav.navigate("history/${selected ?: vm.myId}") }, label = { Text("Verlauf") }, leadingIcon = { Icon(Icons.Default.Timeline, null) },
                        colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surface))
                    if (!mapVm.sharing.sharingEnabled || !mapVm.sharing.hasForegroundPermission()) {
                        AssistChip(onClick = { nav.navigate("location-settings") }, label = { Text("Mein Standort ist aus") }, leadingIcon = { Icon(Icons.Default.LocationOff, null) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.errorContainer))
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)).padding(6.dp)) }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                // Ansicht: 3D/2D und Satellit
                SmallFloatingActionButton(
                    onClick = { view3d = !view3d; mapPrefs.edit().putBoolean("3d", view3d).apply() },
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.align(Alignment.End).padding(start = 12.dp, end = 12.dp, top = 12.dp),
                ) { Text(if (view3d) "2D" else "3D", fontWeight = FontWeight.Bold) }
                if (config.satelliteTiles != null) SmallFloatingActionButton(
                    onClick = { satellite = !satellite; mapPrefs.edit().putBoolean("satellite", satellite).apply() },
                    containerColor = if (satellite) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.align(Alignment.End).padding(start = 12.dp, end = 12.dp, top = 8.dp),
                ) { Icon(if (satellite) Icons.Default.Map else Icons.Default.Satellite, if (satellite) "Kartenansicht" else "Satellitenansicht") }
                // „Mein Standort“ unten rechts
                SmallFloatingActionButton(
                    onClick = {
                        val mine = latest.firstOrNull { it.memberId == vm.myId }
                        if (mine != null) center(mine.lat, mine.lon)
                        else mapVm.sharing.lastKnown()?.let { center(it.latitude, it.longitude) }
                            ?: scope.launch { snackbar.showSnackbar("Eigener Standort unbekannt – Standort teilen einschalten.") }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.align(Alignment.End).padding(12.dp),
                ) { Icon(Icons.Default.MyLocation, "Mein Standort") }

                // Karte zur ausgewählten Person bzw. zum gedrückten Punkt
                val sel = latest.firstOrNull { it.memberId == selected }
                if (sel != null) {
                    LaunchedEffect(sel.lat, sel.lon) { mapVm.resolveAddress(sel.lat, sel.lon) }
                    MemberLocationCard(vm, nav, sel, sel.zoneName ?: addresses[mapVm.addressKey(sel.lat, sel.lon)])
                }
                pressed?.let { p ->
                    FpCard(Modifier.padding(horizontal = 12.dp)) {
                        Text(addresses[mapVm.addressKey(p.latitude, p.longitude)] ?: "…", style = MaterialTheme.typography.titleMedium)
                        Text("%.5f, %.5f".format(java.util.Locale.ROOT, p.latitude, p.longitude), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            if (vm.isParent) OutlinedButton(onClick = { nav.navigate("zone/new?lat=${p.latitude}&lon=${p.longitude}") }) { Text("Zone hier anlegen") }
                            TextButton(onClick = { pressed = null }) { Text("Schließen") }
                        }
                    }
                }

                // Leiste mit allen Mitgliedern
                Surface(shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(members, key = { it.id }) { m ->
                            val loc = latest.firstOrNull { it.memberId == m.id }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(76.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (selected == m.id) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable(enabled = loc != null) { selected = m.id; pressed = null; loc?.let { center(it.lat, it.lon) } }
                                    .padding(6.dp),
                            ) {
                                Box { MemberAvatar(m, 44.dp, if (loc == null) Modifier.background(Color.White.copy(alpha = 0.5f), CircleShape) else Modifier) }
                                Text(m.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when {
                                        loc == null -> "kein Standort"
                                        loc.zoneName != null -> loc.zoneName!!
                                        else -> agoText(loc.at)
                                    },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberLocationCard(vm: FamilyViewModel, nav: NavHostController, loc: MemberLocation, place: String?) {
    val ringVm: MapViewModel = hiltViewModel()
    val ringCtx = LocalContext.current
    val ringPhone = { id: String -> ringVm.findPhone(id) { android.widget.Toast.makeText(ringCtx, it, android.widget.Toast.LENGTH_LONG).show() } }
    val m = vm.member(loc.memberId) ?: return
    val context = LocalContext.current
    FpCard(Modifier.padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(m, 44.dp)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(place ?: "…", maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(agoText(loc.at) + (loc.accuracy?.let { " · ±${it.toInt()} m" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            loc.battery?.let { b ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        when { loc.charging -> Icons.Default.BatteryChargingFull; b <= 15 -> Icons.Default.BatteryAlert; else -> Icons.Default.BatteryStd },
                        "Akku", tint = if (b <= 15 && !loc.charging) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("$b %", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (vm.isParent || loc.memberId == vm.myId) OutlinedButton(onClick = { nav.navigate("history/${loc.memberId}") }) { Text("Verlauf") }
            if (loc.memberId != vm.myId) {
                OutlinedButton(onClick = { vm.openDirectChat(loc.memberId) { nav.navigate("chat/$it") } }) { Text("Chat") }
                if (vm.isParent) OutlinedButton(onClick = { ringPhone(loc.memberId) }) { Text("Klingeln") }
                m.phone?.let { phone ->
                    OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) }) { Text("Anrufen") }
                }
            }
        }
    }
}

/** SOS: 2 Sekunden gedrückt halten (verhindert versehentliches Auslösen). */
@Composable
fun SosButton(modifier: Modifier = Modifier, onSend: () -> Unit) {
    // Timer über die Bildwiederholung, nicht über Animationen (die bei „Animationen entfernen“ sofort fertig wären).
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var sent by remember { mutableStateOf(false) }
    Box(
        modifier.size(56.dp).clip(CircleShape).background(Color(0xFFC62828))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    sent = false
                    val job = scope.launch {
                        val start = withFrameNanos { it }
                        while (progress < 1f) progress = ((withFrameNanos { it } - start) / 2_000_000_000f).coerceAtMost(1f)
                        sent = true
                        onSend()
                    }
                    waitForUpOrCancellation()
                    if (!sent) job.cancel()
                    progress = 0f
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(progress = { progress }, color = Color.White, trackColor = Color.Transparent, modifier = Modifier.fillMaxSize().padding(3.dp))
        Text("SOS", color = Color.White, fontWeight = FontWeight.Bold)
    }
}

// ====================== SOS empfangen ======================

@Composable
fun SosScreen(vm: FamilyViewModel, nav: NavHostController, memberId: String, mapVm: MapViewModel = hiltViewModel()) {
    val latest by mapVm.latest.collectAsStateWithLifecycle()
    val config by mapVm.config.collectAsStateWithLifecycle()
    val addresses by mapVm.addresses.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val m = members.firstOrNull { it.id == memberId }
    val loc = latest.firstOrNull { it.memberId == memberId }
    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    LaunchedEffect(Unit) { while (true) { mapVm.refreshLatest(); delay(15_000) } }
    LaunchedEffect(map, loc?.lat, loc?.lon) {
        val (mm, style) = map ?: return@LaunchedEffect
        loc ?: return@LaunchedEffect
        MapLayers.point(style, MapLayers.SRC_PIN, loc.lat, loc.lon)
        mm.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.lat, loc.lon), 16.0))
        mapVm.resolveAddress(loc.lat, loc.lon)
    }
    SubScaffold("SOS", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(Color(0xFFC62828)).padding(16.dp)) {
                Text("🆘 ${m?.name ?: "Jemand"} braucht Hilfe", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    loc?.let { listOfNotNull(addresses[mapVm.addressKey(it.lat, it.lon)], agoText(it.at), it.battery?.let { b -> "Akku $b %" }).joinToString(" · ") } ?: "Standort wird geladen …",
                    color = Color.White,
                )
            }
            FamilyMapView(config.styleLight, Modifier.weight(1f).fillMaxWidth()) { mm, style -> map = mm to style }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { m?.phone?.let { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$it"))) } },
                    enabled = m?.phone != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                    modifier = Modifier.weight(1f).height(56.dp),
                ) { Icon(Icons.Default.Call, null); Spacer(Modifier.width(8.dp)); Text(if (m?.phone != null) "Anrufen" else "Keine Nummer") }
                OutlinedButton(onClick = { vm.openDirectChat(memberId) { nav.navigate("chat/$it") } }, modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Chat, null); Spacer(Modifier.width(8.dp)); Text("Im Chat antworten")
                }
            }
            loc?.let {
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${it.lat},${it.lon}?q=${it.lat},${it.lon}")))
                }, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)) { Text("In Navigations-App öffnen") }
            }
        }
    }
}

// ====================== Standortverlauf ======================

private sealed interface TimelineEntry { val at: Long }
private data class StayEntry(val stay: Stay) : TimelineEntry { override val at get() = stay.from }
private data class EventEntry(val event: ZoneEventDto) : TimelineEntry { override val at get() = event.at }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: FamilyViewModel, nav: NavHostController, initialMember: String, mapVm: MapViewModel = hiltViewModel()) {
    val config by mapVm.config.collectAsStateWithLifecycle()
    val zones by mapVm.zones.collectAsStateWithLifecycle()
    val addresses by mapVm.addresses.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var memberId by remember { mutableStateOf(initialMember) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var history by remember { mutableStateOf<LocationHistory?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    var slider by remember { mutableFloatStateOf(1f) }
    var pickDay by remember { mutableStateOf(false) }

    LaunchedEffect(memberId, day) {
        history = null; error = null
        val from = day.atStartOfDay().toMillis()
        mapVm.history(memberId, from, day.plusDays(1).atStartOfDay().toMillis())
            .onSuccess { history = it; slider = 1f }
            .onFailure { error = it.message }
    }
    val points = history?.points ?: emptyList()
    val stays = remember(history) { Geo.stays(points) }
    val timeline = remember(history, stays) {
        (stays.map { StayEntry(it) } + (history?.events ?: emptyList()).map { EventEntry(it) }).sortedBy { it.at }
    }
    LaunchedEffect(map, history) {
        val (m, style) = map ?: return@LaunchedEffect
        MapLayers.history(style, points)
        MapLayers.zones(style, zones.map { it.id to it.data })
        MapLayers.set(style, MapLayers.SRC_STAYS, stays.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
        MapLayers.bounds(points.map { LatLng(it.lat, it.lon) })?.let { m.animateCamera(CameraUpdateFactory.newLatLngBounds(it, 80)) }
            ?: points.firstOrNull()?.let { m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), 15.0)) }
    }
    val current = if (points.isEmpty()) null else points[((points.size - 1) * slider).toInt().coerceIn(0, points.size - 1)]
    LaunchedEffect(map, current) {
        val (_, style) = map ?: return@LaunchedEffect
        MapLayers.point(style, MapLayers.SRC_POS, current?.lat, current?.lon)
    }

    fun placeOf(lat: Double, lon: Double): String =
        zones.firstOrNull { it.data.contains(lat, lon) }?.data?.name
            ?: addresses[mapVm.addressKey(lat, lon)]
            ?: run { mapVm.resolveAddress(lat, lon); "…" }

    SubScaffold("Standortverlauf", nav) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // Person (Eltern: alle; Kinder: nur sich selbst) und Tag
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(members.filter { vm.isParent || it.id == vm.myId }, key = { it.id }) { m ->
                    FilterChip(selected = m.id == memberId, onClick = { memberId = m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 22.dp) })
                }
            }
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val today = LocalDate.now()
                FilterChip(selected = day == today, onClick = { day = today }, label = { Text("Heute") })
                FilterChip(selected = day == today.minusDays(1), onClick = { day = today.minusDays(1) }, label = { Text("Gestern") })
                AssistChip(onClick = { pickDay = true }, label = { Text(day.format(DateTimeFormatter.ofPattern("EE d. MMM", DE))) }, leadingIcon = { Icon(Icons.Default.CalendarMonth, null) })
            }
            FamilyMapView(config.styleLight, Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp)) { m, style -> map = m to style }
            if (points.size > 1) Column(Modifier.padding(horizontal = 16.dp)) {
                Slider(slider, { slider = it })
                current?.let { Text("▶ " + it.at.toLocalDateTime().format(timeFmt) + " Uhr", style = MaterialTheme.typography.labelMedium) }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(0.8f), contentPadding = PaddingValues(16.dp)) {
                when {
                    error != null -> item { ErrorText(error) }
                    history == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    timeline.isEmpty() -> item { EmptyHint(if (points.isEmpty()) "Keine Standortdaten an diesem Tag" else "Keine längeren Aufenthalte") }
                }
                items(timeline, key = { it.at.toString() + it.hashCode() }) { e ->
                    when (e) {
                        is StayEntry -> ListItem(
                            leadingContent = { Icon(Icons.Default.Place, null, tint = MaterialTheme.colorScheme.primary) },
                            headlineContent = { Text(placeOf(e.stay.lat, e.stay.lon)) },
                            supportingContent = { Text("${e.stay.from.toLocalDateTime().format(timeFmt)} – ${e.stay.to.toLocalDateTime().format(timeFmt)}") },
                        )
                        is EventEntry -> ListItem(
                            leadingContent = {
                                Icon(
                                    when (e.event.kind) {
                                        ZoneEventKind.ENTER -> Icons.Default.Login; ZoneEventKind.EXIT -> Icons.Default.Logout
                                        ZoneEventKind.SOS -> Icons.Default.Warning; ZoneEventKind.BATTERY_LOW -> Icons.Default.BatteryAlert
                                        else -> Icons.Default.NotificationImportant
                                    }, null, tint = if (e.event.kind == ZoneEventKind.SOS) Color(0xFFC62828) else MaterialTheme.colorScheme.secondary,
                                )
                            },
                            headlineContent = {
                                Text(
                                    when (e.event.kind) {
                                        ZoneEventKind.ENTER -> "„${e.event.zoneName}“ betreten"
                                        ZoneEventKind.EXIT -> "„${e.event.zoneName}“ verlassen"
                                        ZoneEventKind.NOT_ARRIVED -> "Nicht rechtzeitig in „${e.event.zoneName}“"
                                        ZoneEventKind.SILENT -> "Keine Standortmeldung"
                                        ZoneEventKind.BATTERY_LOW -> "Akku fast leer"
                                        ZoneEventKind.SOS -> "SOS ausgelöst"
                                    },
                                )
                            },
                            supportingContent = { Text(e.event.at.toLocalDateTime().format(timeFmt)) },
                        )
                    }
                }
            }
        }
    }
    if (pickDay) {
        val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDay = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }
                    pickDay = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
}

// ====================== Sicherheitszonen ======================

private val dayNames = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
private fun minuteText(m: Int) = "%02d:%02d".format(m / 60, m % 60)

@Composable
fun ZonesScreen(vm: FamilyViewModel, nav: NavHostController, mapVm: MapViewModel = hiltViewModel()) {
    val zones by mapVm.zones.collectAsStateWithLifecycle()
    SubScaffold("Sicherheitszonen", nav, fab = {
        if (vm.isParent) FloatingActionButton(onClick = { nav.navigate("zone/new") }) { Icon(Icons.Default.Add, "Neue Zone") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "Eltern werden benachrichtigt, wenn ein Kind eine Zone betritt oder verlässt. Optional nur zu bestimmten Zeiten oder mit Warnung, wenn ein Kind bis zu einer Uhrzeit nicht angekommen ist.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (zones.isEmpty()) item { EmptyHint("Noch keine Zonen. Tipp: Auf der Karte lange drücken → „Zone hier anlegen“.") }
            items(zones, key = { it.id }) { z ->
                FpCard(onClick = if (vm.isParent) ({ nav.navigate("zone/${z.id}") }) else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(z.data.name, style = MaterialTheme.typography.titleMedium)
                            val parts = listOfNotNull(
                                "${z.data.radius} m",
                                z.data.days.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(", ") { dayNames[it - 1] },
                                if (z.data.fromMinute != null && z.data.toMinute != null) "${minuteText(z.data.fromMinute!!)}–${minuteText(z.data.toMinute!!)}" else null,
                                z.data.arriveByMinute?.let { "Ankunft bis ${minuteText(it)}" },
                            )
                            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        z.data.rules.keys.forEach { MemberAvatar(vm.member(it), 26.dp) }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ZoneEditScreen(vm: FamilyViewModel, nav: NavHostController, zoneId: String?, initLat: Double?, initLon: Double?, mapVm: MapViewModel = hiltViewModel()) {
    val zones by mapVm.zones.collectAsStateWithLifecycle()
    val config by mapVm.config.collectAsStateWithLifecycle()
    val latest by mapVm.latest.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val existing = zones.firstOrNull { it.id == zoneId }?.data
    if (zoneId != null && existing == null) {
        SubScaffold("Zone", nav) { pad -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("Zone nicht gefunden.") } }
        return
    }
    val startLat = existing?.lat ?: initLat ?: latest.firstOrNull { it.memberId == vm.myId }?.lat ?: me?.family?.latitude ?: 51.0
    val startLon = existing?.lon ?: initLon ?: latest.firstOrNull { it.memberId == vm.myId }?.lon ?: me?.family?.longitude ?: 10.4

    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var lat by remember(existing) { mutableStateOf(startLat) }
    var lon by remember(existing) { mutableStateOf(startLon) }
    var radius by remember(existing) { mutableFloatStateOf((existing?.radius ?: 200).toFloat()) }
    var rules by remember(existing) { mutableStateOf(existing?.rules ?: emptyMap()) }
    var days by remember(existing) { mutableStateOf(existing?.days?.toSet() ?: emptySet()) }
    var from by remember(existing) { mutableStateOf(existing?.fromMinute) }
    var to by remember(existing) { mutableStateOf(existing?.toMinute) }
    var arriveBy by remember(existing) { mutableStateOf(existing?.arriveByMinute) }
    var store by remember(existing) { mutableStateOf(existing?.store ?: false) }
    var pickTime by remember { mutableStateOf<String?>(null) }
    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AddressResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { mapVm.refreshLatest() }
    LaunchedEffect(query) {
        if (query.trim().length < 3) { results = emptyList(); return@LaunchedEffect }
        delay(500)
        searching = true
        results = runCatching { mapVm.search(query.trim(), latest.firstOrNull { it.memberId == vm.myId }) }.getOrDefault(emptyList())
        searching = false
    }
    LaunchedEffect(map, lat, lon, radius) {
        val (_, style) = map ?: return@LaunchedEffect
        MapLayers.zones(style, listOf("edit" to ZoneData(name.ifBlank { "Neue Zone" }, lat, lon, radius.toInt())), "edit")
    }
    val children = members.filter { it.role != Role.PARENT }

    SubScaffold(if (zoneId == null) "Neue Zone" else "Zone bearbeiten", nav, actions = {
        if (zoneId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
        TextButton(enabled = name.isNotBlank(), onClick = {
            val data = ZoneData(
                name.trim(), lat, lon, radius.toInt(), rules, days.sorted(),
                fromMinute = if (from != null && to != null) from else null, toMinute = if (from != null && to != null) to else null,
                arriveByMinute = arriveBy, store = store,
            )
            mapVm.saveZone(zoneId, data) { nav.popBackStack() }
        }) { Text("Speichern") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            // Adresssuche: Treffer antippen = Mittelpunkt der Zone dorthin setzen
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                OutlinedTextField(
                    query, { query = it.take(120) },
                    placeholder = { Text("Adresse suchen (z. B. Schulstraße 5, Musterstadt)") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Leeren") }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                results.forEach { r ->
                    ListItem(
                        headlineContent = { Text(r.label, maxLines = 2) },
                        leadingContent = { Icon(Icons.Default.Place, null) },
                        modifier = Modifier.clickable {
                            lat = r.lat; lon = r.lon; query = ""; results = emptyList()
                            map?.first?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(r.lat, r.lon), 16.0), 600)
                        },
                    )
                }
                if (!searching && query.trim().length >= 3 && results.isEmpty()) {
                    Text("Keine Treffer – Schreibweise prüfen oder Ort ergänzen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(Modifier.fillMaxWidth().height(280.dp)) {
                FamilyMapView(config.styleLight, Modifier.fillMaxSize()) { m, style ->
                    if (map == null) {
                        m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 15.0))
                        m.addOnMapClickListener { ll -> lat = ll.latitude; lon = ll.longitude; true }
                    }
                    map = m to style
                }
                Text(
                    "Adresse suchen oder auf die Karte tippen = Mittelpunkt",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)).padding(6.dp),
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name (z. B. Zuhause, Schule, Oma)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Radius: ${radius.toInt()} m", style = MaterialTheme.typography.labelLarge)
                Slider(radius, { radius = (it / 10).toInt() * 10f }, valueRange = 50f..1000f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Das ist ein Laden 🛒", style = MaterialTheme.typography.titleSmall)
                        Text("Wer vorbeikommt, bekommt eine Nachricht, was für „${name.ifBlank { "diesen Laden" }}“ auf der Einkaufsliste steht.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(store, { store = it })
                }

                SectionTitle("Wen überwachen?")
                if (children.isEmpty()) Text("Noch keine Kinder in der Familie.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                children.forEach { child ->
                    val rule = rules[child.id]
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(rule != null, { on -> rules = if (on) rules + (child.id to ZoneRule()) else rules - child.id })
                            MemberAvatar(child, 30.dp)
                            Text(child.name, Modifier.padding(start = 8.dp))
                        }
                        if (rule != null) Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = rule.exit, onClick = { rules = rules + (child.id to rule.copy(exit = !rule.exit)) }, label = { Text("Verlassen") })
                            FilterChip(selected = rule.enter, onClick = { rules = rules + (child.id to rule.copy(enter = !rule.enter)) }, label = { Text("Betreten") })
                        }
                    }
                }

                SectionTitle("Wann?")
                Text("Tage (keine Auswahl = jeden Tag)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayNames.forEachIndexed { i, d ->
                        FilterChip(selected = (i + 1) in days, onClick = { days = if ((i + 1) in days) days - (i + 1) else days + (i + 1) }, label = { Text(d) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nur zu bestimmten Uhrzeiten", Modifier.weight(1f))
                    Switch(from != null, { on -> if (on) { from = 7 * 60 + 30; to = 13 * 60 + 30 } else { from = null; to = null } })
                }
                if (from != null && to != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickTime = "from" }) { Text("von ${minuteText(from!!)}") }
                    OutlinedButton(onClick = { pickTime = "to" }) { Text("bis ${minuteText(to!!)}") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Warnung bei Nicht-Ankunft")
                        Text("z. B. „Max ist um 8:00 noch nicht in der Schule“", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(arriveBy != null, { on -> arriveBy = if (on) 8 * 60 else null })
                }
                if (arriveBy != null) OutlinedButton(onClick = { pickTime = "arrive" }) { Text("Ankunft bis ${minuteText(arriveBy!!)}") }
                Spacer(Modifier.height(40.dp))
            }
        }
    }

    pickTime?.let { which ->
        val init = when (which) { "from" -> from; "to" -> to; else -> arriveBy } ?: 480
        val state = rememberTimePickerState(init / 60, init % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = null },
            confirmButton = {
                TextButton(onClick = {
                    val v = state.hour * 60 + state.minute
                    when (which) { "from" -> from = v; "to" -> to = v; else -> arriveBy = v }
                    pickTime = null
                }) { Text("OK") }
            },
            text = { TimePicker(state) },
        )
    }
    if (confirmDelete && zoneId != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Zone löschen?") },
        confirmButton = { TextButton(onClick = { mapVm.deleteZone(zoneId); confirmDelete = false; nav.popBackStack() }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}
