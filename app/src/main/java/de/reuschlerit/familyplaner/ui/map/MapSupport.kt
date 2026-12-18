package de.reuschlerit.familyplaner.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.annotation.SuppressLint
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import de.reuschlerit.familyplaner.shared.Geo
import de.reuschlerit.familyplaner.shared.LocationPoint
import de.reuschlerit.familyplaner.shared.ZoneData
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.*
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.*

/**
 * Karte (Abschnitt 3.7): MapLibre mit OpenStreetMap-Daten über OpenFreeMap – ohne API-Schlüssel.
 * Der Stil wird beim Laden umgefärbt, damit er ruhig und vertraut wirkt wie Google Maps:
 * helle Flächen, weiße Straßen, gelb/orange Hauptstraßen, hellblaues Wasser, hellgrüne Parks.
 */
@Composable
fun FamilyMapView(
    styleUrl: String,
    modifier: Modifier = Modifier,
    onReady: (MapLibreMap, Style) -> Unit,
) {
    val context = LocalContext.current
    // Hell wie Google Maps; dunkel nur, wenn das App-Design dunkel ist UND „Karte auch dunkel“ gewählt wurde
    val dark = de.reuschlerit.familyplaner.ui.theme.isAppDark() && de.reuschlerit.familyplaner.ui.theme.LocalDesign.current.darkMap
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapLibre.getInstance(context)
        // TextureView statt SurfaceView: zeichnet in Compose zuverlässig sofort (vorher blieb die Karte
        // teils leer, bis die Kamera bewegt wurde).
        val options = org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(context).textureMode(true)
        MapView(context, options).apply {
            onCreate(null)
            // Mit einem Finger verschieben, auch wenn die Karte in einer scrollbaren Seite liegt:
            // Solange der Finger auf der Karte ist, darf die Seite die Geste nicht übernehmen.
            @SuppressLint("ClickableViewAccessibility")
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_POINTER_DOWN ->
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        // Falls die Ansicht erst nach dem Start erscheint
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }
    LaunchedEffect(styleUrl, dark) {
        mapView.getMapAsync { map ->
            map.uiSettings.isCompassEnabled = true
            map.uiSettings.isLogoEnabled = false
            map.uiSettings.isAttributionEnabled = true // „© OpenStreetMap“ muss sichtbar sein
            map.uiSettings.isRotateGesturesEnabled = true
            map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
                applyFamilyLook(style, dark)
                MapLayers.ensure(style)
                onReady(map, style)
                mapView.post { map.triggerRepaint() }
            }
        }
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

/** Färbt den OpenFreeMap-Stil Google-ähnlich um. Unbekannte Ebenen bleiben, wie sie sind. */
fun applyFamilyLook(style: Style, dark: Boolean) {
    val c = if (dark) DarkColors else LightColors
    style.layers.forEach { layer ->
        val id = layer.id
        runCatching {
            when {
                layer is BackgroundLayer -> layer.setProperties(backgroundColor(c.land))
                layer is FillLayer && id.startsWith("water") -> layer.setProperties(fillColor(c.water))
                layer is LineLayer && id.startsWith("waterway") -> layer.setProperties(lineColor(c.water))
                layer is FillLayer && (id.startsWith("park") || id == "landcover_grass" || id == "landcover_wood" || id == "landuse_pitch" || id == "landuse_cemetery") ->
                    layer.setProperties(fillColor(c.park), fillOpacity(1f))
                layer is FillLayer && id == "landuse_residential" -> layer.setProperties(fillColor(c.land), fillOpacity(1f))
                layer is FillLayer && (id == "landuse_school" || id == "landuse_hospital") -> layer.setProperties(fillColor(c.poiArea))
                layer is FillLayer && id == "building" -> layer.setProperties(fillColor(c.building), fillOutlineColor(c.buildingOutline))
                layer is LineLayer && id.contains("casing") -> layer.setProperties(lineColor(c.roadCasing))
                layer is LineLayer && (id.contains("motorway")) -> layer.setProperties(lineColor(c.motorway))
                layer is LineLayer && (id.contains("trunk_primary")) -> layer.setProperties(lineColor(c.primary))
                layer is LineLayer && (id.contains("secondary_tertiary")) -> layer.setProperties(lineColor(c.secondary))
                layer is LineLayer && (id.contains("minor") || id.contains("street") || id.contains("link") || id.contains("service")) ->
                    layer.setProperties(lineColor(c.road))
                layer is SymbolLayer && (id.startsWith("label_") || id.startsWith("highway-name") || id.startsWith("water_name")) ->
                    layer.setProperties(textColor(if (id.startsWith("water")) c.waterText else c.text), textHaloColor(c.halo))
            }
        }
    }
}

private data class MapColors(
    val land: String, val water: String, val waterText: String, val park: String, val poiArea: String,
    val building: String, val buildingOutline: String, val road: String, val roadCasing: String,
    val secondary: String, val primary: String, val motorway: String, val text: String, val halo: String,
)

private val LightColors = MapColors(
    land = "#F5F3EF", water = "#AADAFF", waterText = "#3F7FB5", park = "#C8EFC8", poiArea = "#F2E9E6",
    building = "#E8E5E0", buildingOutline = "#DAD6CF", road = "#FFFFFF", roadCasing = "#DADCE0",
    secondary = "#FFFFFF", primary = "#FDE293", motorway = "#F9B76F", text = "#5F6368", halo = "#FFFFFF",
)

private val DarkColors = MapColors(
    land = "#242F3E", water = "#17263C", waterText = "#6B8CB5", park = "#263C3F", poiArea = "#2B3544",
    building = "#2E3848", buildingOutline = "#36404F", road = "#38414E", roadCasing = "#212A37",
    secondary = "#4A5363", primary = "#746855", motorway = "#8A6C42", text = "#D5C7AE", halo = "#1E2732",
)

/** Eigene Ebenen: Zonen, Verlauf, Mitglieder, Markierung. Werden einmal pro Stil angelegt. */
object MapLayers {
    const val SRC_ZONES = "fp-zones"
    const val SRC_ZONE_LABELS = "fp-zone-labels"
    const val SRC_HISTORY = "fp-history"
    const val SRC_STAYS = "fp-stays"
    const val SRC_POS = "fp-pos"
    const val SRC_MEMBERS = "fp-members"
    const val SRC_PIN = "fp-pin"
    const val LAYER_MEMBERS = "fp-members-layer"

    /** Satellitenbilder unter den Beschriftungen ein-/ausblenden. */
    fun satellite(style: Style, tiles: String?, attribution: String?, on: Boolean) {
        if (tiles == null) return
        if (style.getSource("fp-sat") == null) {
            if (!on) return
            val set = org.maplibre.android.style.sources.TileSet("2.2.0", tiles).apply { attribution?.let { this.attribution = it }; maxZoom = 19f }
            style.addSource(org.maplibre.android.style.sources.RasterSource("fp-sat", set, 256))
            val firstSymbol = style.layers.firstOrNull { it is SymbolLayer }?.id
            val layer = RasterLayer("fp-sat-layer", "fp-sat")
            if (firstSymbol != null) style.addLayerBelow(layer, firstSymbol) else style.addLayer(layer)
        }
        style.getLayer("fp-sat-layer")?.setProperties(visibility(if (on) Property.VISIBLE else Property.NONE))
    }

    fun ensure(style: Style) {
        if (style.getSource(SRC_MEMBERS) != null) return
        listOf(SRC_ZONES, SRC_ZONE_LABELS, SRC_HISTORY, SRC_STAYS, SRC_POS, SRC_MEMBERS, SRC_PIN).forEach {
            style.addSource(GeoJsonSource(it, FeatureCollection.fromFeatures(emptyList())))
        }
        style.addLayer(FillLayer("fp-zones-fill", SRC_ZONES).withProperties(fillColor(Expression.get("color")), fillOpacity(0.18f)))
        style.addLayer(LineLayer("fp-zones-line", SRC_ZONES).withProperties(lineColor(Expression.get("color")), lineWidth(2f)))
        style.addLayer(
            SymbolLayer("fp-zones-label", SRC_ZONE_LABELS).withProperties(
                textField(Expression.get("name")), textFont(arrayOf("Noto Sans Bold")), textSize(13f),
                textColor("#2E7D6B"), textHaloColor("#FFFFFF"), textHaloWidth(1.5f), textAllowOverlap(false),
            ),
        )
        style.addLayer(LineLayer("fp-history-line", SRC_HISTORY).withProperties(lineColor("#1E88E5"), lineWidth(4f), lineOpacity(0.85f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
        style.addLayer(CircleLayer("fp-stays", SRC_STAYS).withProperties(circleRadius(7f), circleColor("#FFFFFF"), circleStrokeColor("#1E88E5"), circleStrokeWidth(3f)))
        style.addLayer(CircleLayer("fp-pos", SRC_POS).withProperties(circleRadius(9f), circleColor("#1E88E5"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)))
        style.addLayer(CircleLayer("fp-pin", SRC_PIN).withProperties(circleRadius(8f), circleColor("#C62828"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)))
        style.addLayer(
            SymbolLayer(LAYER_MEMBERS, SRC_MEMBERS).withProperties(
                iconImage(Expression.get("image")), iconAllowOverlap(true), iconIgnorePlacement(true), iconAnchor(Property.ICON_ANCHOR_CENTER),
            ),
        )
    }

    fun set(style: Style, source: String, features: List<Feature>) {
        (style.getSource(source) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    fun zones(style: Style, zones: List<Pair<String, ZoneData>>, highlight: String? = null) {
        set(style, SRC_ZONES, zones.map { (id, z) ->
            val ring = Geo.circle(z.lat, z.lon, z.radius.toDouble()).map { (lon, lat) -> Point.fromLngLat(lon, lat) }
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))).apply {
                addStringProperty("id", id)
                addStringProperty("color", if (id == highlight) "#F57C00" else "#2E7D6B")
            }
        })
        set(style, SRC_ZONE_LABELS, zones.map { (_, z) ->
            Feature.fromGeometry(Point.fromLngLat(z.lon, z.lat)).apply { addStringProperty("name", z.name) }
        })
    }

    fun history(style: Style, points: List<LocationPoint>) {
        set(style, SRC_HISTORY, if (points.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) }))))
    }

    fun point(style: Style, source: String, lat: Double?, lon: Double?) {
        set(style, source, if (lat == null || lon == null) emptyList() else listOf(Feature.fromGeometry(Point.fromLngLat(lon, lat))))
    }

    fun bounds(points: List<LatLng>): LatLngBounds? = when {
        points.size >= 2 -> LatLngBounds.Builder().includes(points).build()
        else -> null
    }
}

/** Rundes Profilbild mit Ring in der Mitgliedsfarbe; ohne Bild die Initialen (wie in der App). */
fun memberMarker(name: String, colorHex: String, avatar: Bitmap?, sizePx: Int, highlight: Boolean = false): Bitmap {
    val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val color = runCatching { Color.parseColor(colorHex) }.getOrDefault(Color.parseColor("#2E7D6B"))
    val r = sizePx / 2f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    // Schatten-Ring
    p.color = Color.argb(60, 0, 0, 0); c.drawCircle(r, r + 2, r - 1, p)
    p.color = if (highlight) Color.parseColor("#F57C00") else color; c.drawCircle(r, r, r - 2, p)
    p.color = Color.WHITE; c.drawCircle(r, r, r - sizePx * 0.09f, p)
    val inner = r - sizePx * 0.13f
    if (avatar != null) {
        val shader = BitmapShader(avatar, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = (inner * 2) / minOf(avatar.width, avatar.height)
        shader.setLocalMatrix(Matrix().apply {
            postScale(scale, scale)
            postTranslate(r - avatar.width * scale / 2, r - avatar.height * scale / 2)
        })
        c.drawCircle(r, r, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
    } else {
        p.color = color; c.drawCircle(r, r, inner, p)
        p.color = Color.WHITE
        p.textSize = inner * 0.9f
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true
        val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
        c.drawText(initials, r, r - (p.descent() + p.ascent()) / 2, p)
    }
    return out
}

/** Kartenausschnitt um den Wohnort auf dem Handy speichern (ca. 8 × 8 km, Zoom 10–15). */
object OfflineMaps {
    fun download(context: Context, styleUrl: String, lat: Double, lon: Double, onProgress: (String) -> Unit) {
        val bounds = LatLngBounds.from(lat + 0.036, lon + 0.057, lat - 0.036, lon - 0.057)
        // 0.14.5: MapLibre vorher starten – sonst Absturz, wenn die Karte in dieser Sitzung noch nicht offen war
        runCatching { MapLibre.getInstance(context.applicationContext) }.onFailure { onProgress("Karte konnte nicht starten: ${it.message}"); return }
        val definition = OfflineTilePyramidRegionDefinition(styleUrl, bounds, 10.0, 15.0, context.resources.displayMetrics.density)
        OfflineManager.getInstance(context).createOfflineRegion(definition, "Wohnort".toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                    override fun onStatusChanged(status: OfflineRegionStatus) {
                        if (status.isComplete) {
                            onProgress("Offline-Karte gespeichert ✓")
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                        } else if (status.requiredResourceCount > 0) {
                            onProgress("Lade … ${100 * status.completedResourceCount / status.requiredResourceCount} %")
                        }
                    }

                    override fun onError(error: OfflineRegionError) = onProgress("Fehler: ${error.message}")
                    override fun mapboxTileCountLimitExceeded(limit: Long) = onProgress("Zu viele Kacheln (Grenze $limit).")
                })
                offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
            }

            override fun onError(error: String) = onProgress("Fehler: $error")
        })
    }
}
