package de.reuschlerit.familyplaner.ui.infoscreen

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import de.reuschlerit.familyplaner.shared.MemberDto
import de.reuschlerit.familyplaner.shared.MemberLocation
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.Avatar
import de.reuschlerit.familyplaner.ui.map.FamilyMapView
import de.reuschlerit.familyplaner.ui.map.MapLayers
import de.reuschlerit.familyplaner.ui.map.MapViewModel
import de.reuschlerit.familyplaner.ui.map.memberMarker
import kotlinx.coroutines.delay
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import kotlin.math.*

/** Kacheln der einfachen Karte, falls der Server (vor 0.8.8) keine nennt. */
internal const val DEFAULT_STREET_TILES = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}"
internal const val DEFAULT_STREET_ATTRIBUTION = "Karte © Esri, HERE, Garmin, © OpenStreetMap-Mitwirkende"

/**
 * Kann das Gerät die moderne Karte (MapLibre, braucht OpenGL ES 3.0) zeichnen? Ältere Tablets mit
 * Mali-400-Grafik (z. B. Galaxy Tab A SM-T560) können nur OpenGL ES 2.0 und bekommen die einfache Karte.
 */
fun supportsModernMap(context: Context): Boolean =
    runCatching { context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion >= 0x30000 }.getOrDefault(false)

/** Standorte der Familie für den Infoscreen; [only] = nur diese Person. */
@Composable
fun InfoMap(vm: FamilyViewModel, members: List<MemberDto>, simple: Boolean, showAvatars: Boolean, modifier: Modifier = Modifier, mapVm: MapViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val latest by mapVm.latest.collectAsStateWithLifecycle()
    val config by mapVm.config.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    // Standorte alle 2 Minuten neu holen
    LaunchedEffect(Unit) { while (true) { mapVm.refreshLatest(); delay(120_000) } }
    val ids = members.map { it.id }.toSet()
    val locs = latest.filter { it.memberId in ids }
    val home = me?.family?.let { f -> if (f.latitude != null && f.longitude != null) f.latitude!! to f.longitude!! else null }
    val modern = !simple && remember { supportsModernMap(context) }

    Box(modifier.clipToBounds()) {
        if (modern) ModernMap(mapVm, members, locs, home, showAvatars, config.styleLight)
        else SimpleMap(members, locs, home, showAvatars, config.streetTiles ?: DEFAULT_STREET_TILES, config.streetAttribution ?: DEFAULT_STREET_ATTRIBUTION)
        if (locs.isEmpty()) Text(
            "Noch keine Standorte geteilt.", fontSize = 15.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(8.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ModernMap(mapVm: MapViewModel, members: List<MemberDto>, locs: List<MemberLocation>, home: Pair<Double, Double>?, showAvatars: Boolean, styleUrl: String) {
    var map by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    val avatars by mapVm.avatars.collectAsStateWithLifecycle()
    val markerPx = with(LocalDensity.current) { 46.dp.roundToPx() }
    LaunchedEffect(members, showAvatars) { if (showAvatars) members.forEach { mapVm.loadAvatar(it.id, it.avatarMediaId) } }
    FamilyMapView(styleUrl, Modifier.fillMaxSize()) { m, style -> map = m to style }
    LaunchedEffect(map, locs, avatars, showAvatars) {
        val (m, style) = map ?: return@LaunchedEffect
        val features = locs.mapNotNull { loc ->
            val mem = members.firstOrNull { it.id == loc.memberId } ?: return@mapNotNull null
            val avatar = if (showAvatars) mapVm.avatarFor(mem.id, mem.avatarMediaId) else null
            val key = "info-${mem.id}-${mem.avatarMediaId}-${avatar != null}"
            if (style.getImage(key) == null) style.addImage(key, memberMarker(mem.name, mem.color, avatar, markerPx))
            Feature.fromGeometry(Point.fromLngLat(loc.lon, loc.lat)).apply { addStringProperty("id", mem.id); addStringProperty("image", key) }
        }
        MapLayers.set(style, MapLayers.SRC_MEMBERS, features)
        val points = locs.map { LatLng(it.lat, it.lon) }
        when {
            points.size >= 2 -> MapLayers.bounds(points)?.let { m.moveCamera(CameraUpdateFactory.newLatLngBounds(it, 80)) }
            points.size == 1 -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(points.first(), 14.0))
            home != null -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(home.first, home.second), 13.0))
            else -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(51.1, 10.4), 5.5))
        }
    }
}

/** Web-Mercator: Pixel-Koordinaten bei Zoomstufe [z] (Kachelgröße 256). */
internal fun worldX(lon: Double, z: Int) = (lon + 180.0) / 360.0 * 256.0 * (1 shl z)
internal fun worldY(lat: Double, z: Int): Double {
    val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * 256.0 * (1 shl z)
}

/**
 * Einfache Karte ohne OpenGL ES 3: fertige Kartenbilder (Rasterkacheln) nebeneinander, Personen darüber.
 * Läuft auch auf alten Tablets; Ausschnitt passt sich automatisch an alle Standorte an.
 */
@Composable
private fun SimpleMap(members: List<MemberDto>, locs: List<MemberLocation>, home: Pair<Double, Double>?, showAvatars: Boolean, tiles: String, attribution: String) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFE8E4DA))) {
        val w = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val h = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val pts = locs.map { it.lat to it.lon }.ifEmpty { listOfNotNull(home) }
        // Größte Zoomstufe, bei der alle Punkte mit Rand hineinpassen
        val z = when {
            pts.isEmpty() -> 5
            pts.size == 1 -> if (locs.isEmpty()) 13 else 15
            else -> (16 downTo 2).firstOrNull { zz ->
                val xs = pts.map { worldX(it.second, zz) }; val ys = pts.map { worldY(it.first, zz) }
                (xs.max() - xs.min()) < w * 0.75 && (ys.max() - ys.min()) < h * 0.75
            } ?: 2
        }
        val center = if (pts.isEmpty()) 51.1 to 10.4 else (pts.minOf { it.first } + pts.maxOf { it.first }) / 2 to (pts.minOf { it.second } + pts.maxOf { it.second }) / 2
        val cx = worldX(center.second, z); val cy = worldY(center.first, z)
        val left = cx - w / 2; val top = cy - h / 2
        val n = 1 shl z
        val tileDp = with(density) { 256f.toDp() }
        for (tx in floor(left / 256).toInt()..floor((left + w) / 256).toInt()) {
            for (ty in floor(top / 256).toInt()..floor((top + h) / 256).toInt()) {
                if (ty !in 0 until n) continue
                val wx = ((tx % n) + n) % n
                val url = tiles.replace("{z}", "$z").replace("{x}", "$wx").replace("{y}", "$ty")
                AsyncImage(
                    model = url, contentDescription = null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier.offset { IntOffset((tx * 256 - left).roundToInt(), (ty * 256 - top).roundToInt()) }.requiredSize(tileDp),
                )
            }
        }
        val markerDp = 40.dp
        val markerPx = with(density) { markerDp.toPx() }
        locs.forEach { loc ->
            val m = members.firstOrNull { it.id == loc.memberId } ?: return@forEach
            val px = worldX(loc.lon, z) - left; val py = worldY(loc.lat, z) - top
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset { IntOffset((px - markerPx).roundToInt(), (py - markerPx / 2).roundToInt()) }.width(markerDp * 2),
            ) {
                Avatar(m.name, m.color, markerDp, mediaId = if (showAvatars) m.avatarMediaId else null)
                Text(m.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.Black, maxLines = 1,
                    modifier = Modifier.background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp))
            }
        }
        Text(attribution, fontSize = 9.sp, color = Color.Black,
            modifier = Modifier.align(Alignment.BottomEnd).background(Color.White.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp))
    }
}
