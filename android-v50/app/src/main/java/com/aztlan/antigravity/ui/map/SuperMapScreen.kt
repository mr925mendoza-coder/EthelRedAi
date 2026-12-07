package com.aztlan.antigravity.ui.map

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.speech.tts.TextToSpeech
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aztlan.antigravity.data.map.AddressCandidate
import com.aztlan.antigravity.data.map.AddressSearchClient
import com.aztlan.antigravity.data.map.OpenRouteClient
import com.aztlan.antigravity.data.map.RouteResult
import com.aztlan.antigravity.data.routes.GeoPoint
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.aztlan.antigravity.ui.SupportedAiEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.HillshadeLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.geojson.Polygon
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.RasterDemSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

private val Ink = Color(0xFF17232D)
private val Panel = Color(0xFF29416F)
private val Orange = Color(0xFFFFB83D)
private val Green = Color(0xFF28E85C)

object SuperMapViewRegistry {
    var current: MapView? = null
}

/** How a base layer is resolved into a MapLibre style. */
enum class MapBaseKind { VECTOR_URI, RASTER_TILES, VECTOR_PLUS_DEM }

/** One LAYERS switcher entry: its name and where its tiles come from. Pure data — no Android, no Compose. */
data class MapLayerSpec(
    val id: String,
    val label: String,
    val kind: MapBaseKind,
    val styleUri: String? = null,
    val rasterTilesUrl: String? = null,
    val rasterMaxZoom: Int = 18,
    val demTilesUrl: String? = null,
    val demEncoding: String? = null,
    val pitchDeg: Double = 0.0
)

/**
 * The Topo AI v0.4 layer set — VECTOR / TOPO / SAT / 3D — and the pure spec -> style
 * resolution for it, so the mapping is unit-testable on the JVM.
 */
object MapLayerStyles {
    const val LIBERTY_STYLE_URI = "https://tiles.openfreemap.org/styles/liberty"
    const val OPENTOPOMAP_TILES_URL = "https://tile.opentopomap.org/{z}/{x}/{y}.png"
    const val ESRI_WORLD_IMAGERY_TILES_URL = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
    const val TERRARIUM_DEM_TILES_URL = "https://elevation-tiles-prod.s3.amazonaws.com/terrarium/{z}/{x}/{y}.png"
    const val TERRARIUM_ENCODING = "terrarium"
    const val THREE_D_INDEX = 3

    val layers: List<MapLayerSpec> = listOf(
        MapLayerSpec(
            id = "vector", label = "VECTOR", kind = MapBaseKind.VECTOR_URI,
            styleUri = LIBERTY_STYLE_URI
        ),
        MapLayerSpec(
            id = "topo", label = "TOPO", kind = MapBaseKind.RASTER_TILES,
            rasterTilesUrl = OPENTOPOMAP_TILES_URL, rasterMaxZoom = 17
        ),
        MapLayerSpec(
            id = "sat", label = "SAT", kind = MapBaseKind.RASTER_TILES,
            rasterTilesUrl = ESRI_WORLD_IMAGERY_TILES_URL, rasterMaxZoom = 18
        ),
        MapLayerSpec(
            id = "3d", label = "3D", kind = MapBaseKind.VECTOR_PLUS_DEM,
            styleUri = LIBERTY_STYLE_URI,
            demTilesUrl = TERRARIUM_DEM_TILES_URL, demEncoding = TERRARIUM_ENCODING,
            pitchDeg = 60.0
        )
    )

    /** Full MapLibre style JSON for a raster base layer (TOPO / SAT): one raster source, one raster layer. */
    fun rasterStyleJson(spec: MapLayerSpec): String {
        val tiles = requireNotNull(spec.rasterTilesUrl) { "layer ${spec.id} is not a raster layer" }
        return "{\"version\":8,\"name\":\"EthelRed ${spec.label}\"," +
            "\"sources\":{\"base-raster\":{\"type\":\"raster\",\"tiles\":[\"$tiles\"],\"tileSize\":256,\"maxzoom\":${spec.rasterMaxZoom}}}," +
            "\"layers\":[{\"id\":\"base-raster\",\"type\":\"raster\",\"source\":\"base-raster\"}]}"
    }

    /** LIGHTING slider (0..1) -> hillshade-exaggeration paint value for the 3D layer. */
    fun hillshadeExaggeration(lighting: Float): Float = 0.15f + lighting.coerceIn(0f, 1f) * 0.85f
}

/** LAYERS button state: the picked base layer plus the 3D LIGHTING slider. Applied live by SuperMapScreen. */
object MapLayerChoice {
    /** (label, layer id) pairs for the picker dialog. */
    val styles: List<Pair<String, String>> = MapLayerStyles.layers.map { it.label to it.id }
    var selected by mutableStateOf(0)
    /** 0..1. Drives the hillshade while the 3D layer is up (Topo v0.4's LIGHTING slider). */
    var lighting by mutableStateOf(0.5f)
}
private const val ROUTE_SOURCE_ID = "ethelred-route"
private const val ROUTE_CASING_LAYER_ID = "ethelred-route-casing-layer"
private const val ROUTE_LAYER_ID = "ethelred-route-layer"

/**
 * Complete SuperTowCenter map module: GPS permission, address lookup, destination
 * selection, OSRM route planning, native location puck, rerouting, TTS guidance,
 * arrival detection, and the route-aware SuperMap AI assistant.
 */
@Composable
fun SuperMapScreen(
    onClose: () -> Unit,
    startInPlanMode: Boolean = false,
    // v1.4.25: MAP button = a plain map zoomed to the pilot's GPS (no search, no plan). ROUTES = the full planner.
    plainMap: Boolean = false,
    // v1.4.22: the dashboard draws its top bar and side rail OVER this screen. These keep the map's panels clear of them.
    // topInset > 0 means "embedded in the dashboard": the dashboard bar already sits below the status bar.
    topInset: Dp = 0.dp,
    startInset: Dp = 0.dp
) {
    val context = LocalContext.current
    // v45: only the lifecycle was ever needed here (the MapView observer
    // below) -- take it from the composition, never by casting the context.
    // Same family as the VisionSenses Settings crash: a context cast is a
    // crash waiting for a second home (dialog, preview, another host).
    val owner = LocalLifecycleOwner.current
    // Keep this local guard as well as the Application initialization. It
    // prevents MapView construction from ever racing SDK startup after a
    // process recreation or a crash-retry.
    if (!MapLibre.hasInstance()) MapLibre.getInstance(context)
    val mapView = remember { MapView(context) }
    val locationManager = remember { context.getSystemService(LocationManager::class.java) }
    val searchClient = remember { AddressSearchClient() }
    val routeClient = remember { OpenRouteClient() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf<List<AddressCandidate>>(emptyList()) }
    var destination by remember { mutableStateOf<AddressCandidate?>(null) }
    var route by remember { mutableStateOf<RouteResult?>(null) }
    var currentLocation by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var mapStyleLoaded by remember { mutableStateOf(false) }
    var appliedStyle by remember { mutableStateOf(MapLayerChoice.selected) }
    // Camera tilt the pilot had before the 3D layer leaned the camera in; restored when 3D is left.
    var savedTilt by remember { mutableStateOf<Double?>(null) }
    var status by remember { mutableStateOf("Waiting for GPS. Search for a pickup or destination address.") }
    var searching by remember { mutableStateOf(false) }
    var activeNavigation by remember { mutableStateOf(false) }
    var nextStepIndex by remember { mutableStateOf(0) }
    var lastSpokenStep by remember { mutableStateOf(-1) }
    var lastRerouteAt by remember { mutableStateOf(0L) }
    var ttsReady by remember { mutableStateOf(false) }
    val superMapTts = remember { TextToSpeech(context) { result -> ttsReady = result == TextToSpeech.SUCCESS } }
    val aiClient = remember { SuperMapAiClient(context) }
    // v1.4.22: flight-plan mode lives on THIS map: same search, same GPS, plus the drone's disc and pins inside it.
    // The plan survives leaving this screen (CAMERA, etc.): it lives in RoutePlanStore, not in this composable.
    // The address box and its buttons cover a lot of map; the pilot can fold them away (they fold themselves after a flight-plan pick).
    var searchOpen by remember { mutableStateOf(!startInPlanMode) }
    val plan = remember {
        RoutePlanStore.state.also {
            if (startInPlanMode) it.active = true
            if (plainMap) it.active = false
            it.centeredOn = null // the map is new each visit: fly to home again
        }
    }
    RoutePlanEffects(plan, canAutoOpen = !activeNavigation && !plainMap)
    var superMapQuestion by remember { mutableStateOf("") }
    var superMapReply by remember { mutableStateOf("") }
    var askingSuperMap by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { superMapTts.stop(); superMapTts.shutdown() }
    }
    fun speak(message: String) {
        if (ttsReady) superMapTts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "supermap-${System.currentTimeMillis()}")
    }

    var locationGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    val requestLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        locationGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    if (plainMap) {
        // v1.4.25: plain map = ask for GPS if needed, then zoom to the pilot once. After that the pilot can pan freely.
        var plainCentered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!locationGranted) requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        LaunchedEffect(currentLocation, mapStyleLoaded) {
            val here = currentLocation
            if (here != null && mapStyleLoaded && !plainCentered) {
                plainCentered = true
                mapView.getMapAsync { map -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(here.first, here.second), 17.0)) }
            }
        }
    }

    // In plan mode the status line is the plan's; otherwise it is the navigation's.
    fun say(message: String) { if (plan.active) plan.status = message else status = message }

    fun search() {
        val text = query.trim()
        if (text.isBlank()) return
        searching = true
        say("Searching Census Geocoder, then Photon/OpenStreetMap…")
        scope.launch {
            searchClient.search(text)
                .onSuccess {
                    candidates = it
                    say(if (plan.active) "Pick a result: home moves there and the disc follows." else "Select a result to set the destination.")
                }
                .onFailure { candidates = emptyList(); say(it.message ?: "Address search failed.") }
            searching = false
        }
    }

    LaunchedEffect(destination) {
        val target = destination ?: return@LaunchedEffect
        val origin = currentLocation
        if (origin == null) {
            route = null
            status = "Destination set. GPS is still acquiring your starting position."
            return@LaunchedEffect
        }
        status = "Calculating road route…"
        routeClient.route(origin, target.latitude to target.longitude)
            .onSuccess {
                route = it
                nextStepIndex = 0
                lastSpokenStep = -1
                status = "Route ready: ${"%.1f".format(it.distanceMeters / 1609.344)} mi · ${"%.0f".format(it.durationSeconds / 60)} min. Press START ROUTE."
            }
            .onFailure {
                route = null
                status = "Destination pinned, but routing is unavailable: ${it.message ?: "network error"}"
            }
    }

    LaunchedEffect(currentLocation, activeNavigation, route) {
        val position = currentLocation ?: return@LaunchedEffect
        val target = destination ?: return@LaunchedEffect
        val currentRoute = route ?: return@LaunchedEffect
        if (!activeNavigation) return@LaunchedEffect
        val arrivalDistance = distanceMeters(position, target.latitude to target.longitude)
        if (arrivalDistance < 40.0) {
            activeNavigation = false
            status = "Arrived at ${target.address}"
            speak("SuperMap: You have arrived at your destination.")
            return@LaunchedEffect
        }
        val nearestRouteDistance = currentRoute.coordinates.minOf { distanceMeters(position, it) }
        if (nearestRouteDistance > 150.0 && System.currentTimeMillis() - lastRerouteAt > 20_000L) {
            lastRerouteAt = System.currentTimeMillis()
            status = "Off route. SuperMap is recalculating."
            speak("SuperMap: You are off route. Recalculating.")
            routeClient.route(position, target.latitude to target.longitude)
                .onSuccess { route = it; nextStepIndex = 0; lastSpokenStep = -1; status = "New route ready." }
                .onFailure { status = "Off route, but recalculation failed: ${it.message ?: "network error"}" }
            return@LaunchedEffect
        }
        val steps = currentRoute.steps
        if (steps.isNotEmpty() && nextStepIndex < steps.size) {
            val step = steps[nextStepIndex]
            val stepDistance = distanceMeters(position, step.location)
            if (stepDistance < 250.0 && lastSpokenStep != nextStepIndex) {
                lastSpokenStep = nextStepIndex
                speak("SuperMap: In ${"%.0f".format(stepDistance * 3.28084)} feet, ${step.instruction}")
                status = "Next: ${step.instruction} (${"%.0f".format(stepDistance * 3.28084)} ft)"
            }
            if (stepDistance < 45.0) {
                nextStepIndex += 1
                lastSpokenStep = -1
            }
        }
    }

    DisposableEffect(locationGranted, locationManager) {
        if (locationGranted) {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    currentLocation = location.latitude to location.longitude
                    plan.onGps(location.latitude, location.longitude)
                    com.aztlan.antigravity.data.nav.DroneTwin.noteGps(location.latitude, location.longitude, location.accuracy)
                }
            }
            try {
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
                    currentLocation = it.latitude to it.longitude
                    plan.onGps(it.latitude, it.longitude); com.aztlan.antigravity.data.nav.DroneTwin.noteGps(it.latitude, it.longitude, it.accuracy)
                }
                locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let {
                    if (currentLocation == null) {
                        currentLocation = it.latitude to it.longitude
                        plan.onGps(it.latitude, it.longitude); com.aztlan.antigravity.data.nav.DroneTwin.noteGps(it.latitude, it.longitude, it.accuracy)
                    }
                }
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000L, 5f, listener)
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5_000L, 10f, listener)
                status = "GPS active. Search an address or use MY LOCATION."
            } catch (_: SecurityException) {
                status = "Location permission is required for live GPS."
            }
            onDispose { locationManager.removeUpdates(listener) }
        } else {
            onDispose { }
        }
    }

    // Applies the picked base layer (VECTOR / TOPO / SAT / 3D), then puts the route / twin / disc layers back on top.
    fun loadBaseStyle(map: MapLibreMap, index: Int) {
        val spec = MapLayerStyles.layers[index]
        val builder = when (spec.kind) {
            MapBaseKind.RASTER_TILES -> Style.Builder().fromJson(MapLayerStyles.rasterStyleJson(spec))
            else -> Style.Builder().fromUri(spec.styleUri ?: MapLayerStyles.LIBERTY_STYLE_URI)
        }
        map.setStyle(builder) { style ->
            if (spec.kind == MapBaseKind.VECTOR_PLUS_DEM) installHillshade(style, MapLayerChoice.lighting)
            installNavigationRouteLayers(style)
            installTwinLayers(style)
            installDiscLayers(style)
            appliedStyle = index
            mapStyleLoaded = true
            // 3D leans the camera in; leaving 3D restores the tilt the pilot had before it.
            val camera = map.cameraPosition
            if (spec.kind == MapBaseKind.VECTOR_PLUS_DEM) {
                if (savedTilt == null) savedTilt = camera.tilt
                if (camera.tilt != spec.pitchDeg) {
                    map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(camera).tilt(spec.pitchDeg).build()))
                }
            } else if (savedTilt != null) {
                val restore = savedTilt ?: 0.0
                savedTilt = null
                if (camera.tilt != restore) {
                    map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(camera).tilt(restore).build()))
                }
            }
        }
    }

    // LAYERS button: switch the base map live when the pick changes.
    val wantedStyle = MapLayerChoice.selected
    LaunchedEffect(wantedStyle, mapStyleLoaded) {
        if (mapStyleLoaded && wantedStyle != appliedStyle) {
            mapStyleLoaded = false
            mapView.getMapAsync { map: MapLibreMap -> loadBaseStyle(map, wantedStyle) }
        }
    }

    // LIGHTING slider: repaint the 3D hillshade on the live style.
    val lighting = MapLayerChoice.lighting
    LaunchedEffect(lighting, mapStyleLoaded) {
        if (mapStyleLoaded && MapLayerStyles.layers[appliedStyle].kind == MapBaseKind.VECTOR_PLUS_DEM) {
            mapView.getMapAsync { map: MapLibreMap ->
                try {
                    map.style?.takeIf { it.isFullyLoaded }?.let { applyLighting(it, lighting) }
                } catch (_: IllegalStateException) {
                    // Style was swapped mid-repaint; the next style load applies the current lighting.
                }
            }
        }
    }

    DisposableEffect(owner, mapView) {
        SuperMapViewRegistry.current = mapView
        mapStyleLoaded = false
        mapView.onCreate(null)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        mapView.getMapAsync { map: MapLibreMap ->
            loadBaseStyle(map, MapLayerChoice.selected)
            // v1.4.22: in plan mode a tap drops a route pin (only inside the disc); otherwise the tap is left alone.
            map.addOnMapClickListener { latLng -> plan.onMapTap(latLng.latitude, latLng.longitude) }
        }
        onDispose {
            mapStyleLoaded = false
            owner.lifecycle.removeObserver(observer)
            runCatching { mapView.onDestroy() }
            SuperMapViewRegistry.current = null
        }
    }

    val twinNow by com.aztlan.antigravity.data.nav.DroneTwin.state.collectAsState()
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            update = {
                // Read the plan's state here (not inside the map callback) so this update re-runs when it changes.
                val planOn = plan.active
                val planHome = plan.home
                val planPins = plan.waypoints
                val planRadius = plan.radiusM()
                val twin = twinNow
                if (mapStyleLoaded) {
                    mapView.getMapAsync { map ->
                        val loaded = map.style?.takeIf { it.isFullyLoaded }
                        if (loaded != null) {
                            try {
                                renderTwin(loaded, twin)
                                if (planOn) {
                                    // Plan mode: the disc, home and pins; the road route line steps aside.
                                    loaded.getSourceAs<GeoJsonSource>(ROUTE_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                                    renderDiscMap(map, loaded, planHome, planPins, planRadius)
                                    if (planHome != null && plan.centeredOn != planHome) {
                                        plan.centeredOn = planHome
                                        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(planHome.lat, planHome.lon), 17.0))
                                    }
                                } else {
                                    clearDiscMap(loaded)
                                    plan.centeredOn = null
                                    renderNavigationMap(map, loaded, currentLocation, destination, route, activeNavigation, recenter = !plainMap)
                                }
                            } catch (_: IllegalStateException) {
                                // Style was swapped mid-render; the next update redraws.
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (plainMap) {
            // v1.4.25: nothing on the plain map but a recenter button (and a GPS note). The controller layer sits over it.
            Row(
                Modifier.padding(start = startInset + 8.dp, top = topInset + 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = {
                    val here = currentLocation
                    if (here != null) mapView.getMapAsync { map -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(here.first, here.second), 17.0)) }
                    else if (!locationGranted) requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Icon(Icons.Default.MyLocation, contentDescription = "Center on my GPS location", tint = Green) }
                if (currentLocation == null) Text("Waiting for GPS…", color = Color.White, fontSize = 12.sp)
            }
        } else if (!activeNavigation) {
            Column(
                Modifier.fillMaxWidth()
                    .padding(start = startInset, top = topInset)
                    .let { if (topInset == 0.dp) it.statusBarsPadding() else it }
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, null)
                        Text("BACK")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { searchOpen = !searchOpen }) { Text(if (searchOpen) "HIDE SEARCH" else "SEARCH") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { plan.active = false },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!plan.active) Orange else Panel,
                            contentColor = if (!plan.active) Ink else Color.White
                        )
                    ) { Text("NAVIGATE", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            plan.active = true
                            plan.centeredOn = null
                            plan.status = if (plan.home == null) "Flight plan: waiting for GPS, or search an address to plan from there."
                            else "Flight plan: tap inside the orange circle to drop route pins."
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (plan.active) Orange else Panel,
                            contentColor = if (plan.active) Ink else Color.White
                        )
                    ) { Text("PLAN FLIGHT", fontSize = 12.sp) }
                }
                if (searchOpen) Card(
                    colors = CardDefaults.cardColors(containerColor = Panel.copy(alpha = .88f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(
                            query,
                            { query = it },
                            label = { Text("Search address or place") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (!locationGranted) {
                                        requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                    } else {
                                        currentLocation?.let { location ->
                                            mapView.getMapAsync { map ->
                                                map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.first, location.second), 15.0))
                                            }
                                        }
                                        say(if (currentLocation == null) "Waiting for a GPS fix…" else "Centered on your current GPS location.")
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Ink)
                            ) {
                                Icon(Icons.Default.MyLocation, null)
                                Spacer(Modifier.width(4.dp))
                                Text("MY LOCATION")
                            }
                            Button(
                                onClick = { search() },
                                enabled = !searching && query.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Ink)
                            ) {
                                Icon(Icons.Default.Send, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (searching) "SEARCHING…" else "SEARCH")
                            }
                        }
                        if (candidates.isNotEmpty()) {
                            candidates.forEach { candidate ->
                                TextButton(
                                    onClick = {
                                        candidates = emptyList()
                                        if (plan.active) {
                                            searchOpen = false // get the panel off the map; the status line stays
                                            // Flight plan: the picked address becomes HOME; the disc and camera follow, old pins clear.
                                            plan.moveHome(
                                                GeoPoint(candidate.latitude, candidate.longitude),
                                                "Home moved to ${candidate.address}. Pins cleared. Drop new ones inside the disc. SET HOME returns home to your GPS fix."
                                            )
                                        } else {
                                            destination = candidate
                                            status = "Destination set: ${candidate.address}"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                        Text(candidate.address, color = Color.White)
                                        Text(
                                            "${candidate.provider} · ${"%.5f".format(candidate.latitude)}, ${"%.5f".format(candidate.longitude)}",
                                            color = Color.LightGray,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                        if (destination != null && route != null && !plan.active) {
                            Button(
                                onClick = {
                                    val target = destination
                                    val origin = currentLocation
                                    if (target != null && origin != null) {
                                        status = "Starting route from your current GPS position…"
                                        scope.launch {
                                            routeClient.route(origin, target.latitude to target.longitude)
                                                .onSuccess { freshRoute ->
                                                    route = freshRoute
                                                    activeNavigation = true
                                                    nextStepIndex = 0
                                                    lastSpokenStep = -1
                                                    status = "SuperMap is navigating to ${target.address}"
                                                    speak("SuperMap: Starting route to ${target.address}. ${freshRoute.steps.firstOrNull()?.instruction ?: "Follow the highlighted route."}")
                                                }
                                                .onFailure { status = "Could not start from the current GPS position: ${it.message ?: "routing unavailable"}" }
                                        }
                                    } else {
                                        status = "Waiting for a current GPS fix before starting the route."
                                    }
                                },
                                enabled = currentLocation != null,
                                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Ink)
                            ) {
                                Text("START ROUTE")
                            }
                            Text("SuperMap is ready to navigate", color = Orange, fontSize = 12.sp)
                            OutlinedTextField(
                                superMapQuestion,
                                { superMapQuestion = it },
                                label = { Text("Ask SuperMap about this route") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = {
                                    val question = superMapQuestion.trim()
                                    if (question.isNotBlank()) {
                                        askingSuperMap = true
                                        scope.launch {
                                            val contextPrompt = "Current GPS: ${currentLocation ?: "unknown"}. Destination: ${destination?.address ?: "none"}. Navigation active: $activeNavigation. Next maneuver: ${route?.steps?.getOrNull(nextStepIndex)?.instruction ?: "none"}. Remaining distance: ${route?.distanceMeters ?: 0.0} meters. User question: $question"
                                            aiClient.sendText(contextPrompt)
                                                .onSuccess { reply -> superMapReply = reply; speak("SuperMap: $reply") }
                                                .onFailure { superMapReply = it.message ?: "SuperMap is offline. Native route guidance continues." }
                                            askingSuperMap = false
                                        }
                                    }
                                },
                                enabled = !askingSuperMap && superMapQuestion.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Ink)
                            ) {
                                Text(if (askingSuperMap) "ASKING…" else "ASK SUPERMAP")
                            }
                            if (superMapReply.isNotBlank()) Text("SuperMap: $superMapReply", color = Color.White, fontSize = 12.sp)
                        }
                        Text(if (plan.active) plan.status else status, color = Color.White, fontSize = 12.sp)
                    }
                }
                if (!searchOpen) Card(
                    colors = CardDefaults.cardColors(containerColor = Panel.copy(alpha = .80f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        if (plan.active) plan.status else status,
                        color = Color.White, fontSize = 12.sp, maxLines = 3,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                if (plan.active) {
                    RoutePlanPanel(
                        plan,
                        locationGranted = locationGranted,
                        onNeedLocation = {
                            requestLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }
                    )
                }
            }
        } else {
            Surface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = startInset).padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth(),
                color = Color(0xCC17232D),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 8.dp
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("SUPERMAP · NAVIGATING", color = Green, fontSize = 11.sp)
                        Text(route?.steps?.getOrNull(nextStepIndex)?.instruction ?: "Follow the highlighted route", color = Color.White, fontSize = 13.sp)
                        Text(status, color = Color.LightGray, fontSize = 10.sp)
                    }
                    IconButton(onClick = {
                        currentLocation?.let { location ->
                            mapView.getMapAsync { map -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(location.first, location.second), 16.0)) }
                            status = "Centered on your current GPS location."
                        }
                    }) {
                        Icon(Icons.Default.MyLocation, contentDescription = "Center on my GPS location", tint = Green)
                    }
                    Button(
                        onClick = {
                            activeNavigation = false
                            route = null
                            destination = null
                            nextStepIndex = 0
                            lastSpokenStep = -1
                            status = "Route ended. Search for another destination."
                            speak("SuperMap: Route ended.")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3121B), contentColor = Color.White)
                    ) {
                        Text("END ROUTE")
                    }
                }
            }
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun activateNativeLocationComponent(map: MapLibreMap, style: Style, context: Context): Boolean {
    if (!hasLocationPermission(context)) return false
    return try {
        val locationComponent = map.locationComponent
        if (!locationComponent.isLocationComponentActivated) {
            locationComponent.activateLocationComponent(LocationComponentActivationOptions.builder(context, style).build())
        }
        locationComponent.isLocationComponentEnabled = true
        locationComponent.renderMode = RenderMode.NORMAL
        true
    } catch (_: SecurityException) {
        false
    }
}

private const val DEM_SOURCE_ID = "ethelred-dem-source"
private const val HILLSHADE_LAYER_ID = "ethelred-hillshade-layer"

/**
 * The 3D layer's relief: a terrarium raster-DEM source and a hillshade over the vector
 * base, tucked under the base map's own labels (and under our route / twin / disc
 * layers, which are installed after this). Topo v0.4's hillshade, on the free AWS
 * elevation tiles — no key.
 */
private fun installHillshade(style: Style, lighting: Float) {
    if (style.getSource(DEM_SOURCE_ID) == null) {
        val tiles = TileSet("2.2.0", MapLayerStyles.TERRARIUM_DEM_TILES_URL).apply {
            encoding = MapLayerStyles.TERRARIUM_ENCODING
            setMaxZoom(15f)
        }
        style.addSource(RasterDemSource(DEM_SOURCE_ID, tiles, 256))
    }
    if (style.getLayer(HILLSHADE_LAYER_ID) == null) {
        val shade = HillshadeLayer(HILLSHADE_LAYER_ID, DEM_SOURCE_ID).withProperties(
            PropertyFactory.hillshadeExaggeration(MapLayerStyles.hillshadeExaggeration(lighting)),
            PropertyFactory.hillshadeShadowColor("#4A3826"),
            PropertyFactory.hillshadeHighlightColor("#FFFFFF"),
            PropertyFactory.hillshadeAccentColor("#9C8A70")
        )
        val firstLabel = style.layers.firstOrNull { it is SymbolLayer }
        if (firstLabel != null) style.addLayerBelow(shade, firstLabel.id) else style.addLayer(shade)
    } else {
        applyLighting(style, lighting)
    }
}

/** LIGHTING slider moved: repaint the live hillshade. */
private fun applyLighting(style: Style, lighting: Float) {
    style.getLayerAs<HillshadeLayer>(HILLSHADE_LAYER_ID)?.setProperties(
        PropertyFactory.hillshadeExaggeration(MapLayerStyles.hillshadeExaggeration(lighting))
    )
}

private const val TWIN_RING_SRC = "ethelred-twin-ring-src"
private const val TWIN_RING_LAYER = "ethelred-twin-ring-layer"
private const val TWIN_PIN_SRC = "ethelred-twin-pin-src"
private const val TWIN_PIN_LAYER = "ethelred-twin-pin-layer"

/** The dead-reckoned drone pin (red) and its uncertainty ring (translucent orange). Empty until the pin starts. */
private fun installTwinLayers(style: Style) {
    if (style.getSource(TWIN_RING_SRC) == null) style.addSource(GeoJsonSource(TWIN_RING_SRC))
    if (style.getLayer(TWIN_RING_LAYER) == null) {
        style.addLayer(FillLayer(TWIN_RING_LAYER, TWIN_RING_SRC).withProperties(fillColor("#FF6D00"), fillOpacity(0.22f)))
    }
    if (style.getSource(TWIN_PIN_SRC) == null) style.addSource(GeoJsonSource(TWIN_PIN_SRC))
    if (style.getLayer(TWIN_PIN_LAYER) == null) {
        style.addLayer(CircleLayer(TWIN_PIN_LAYER, TWIN_PIN_SRC).withProperties(
            circleColor("#E53935"), circleRadius(9f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
        ))
    }
}

private fun renderTwin(style: Style, twin: com.aztlan.antigravity.data.nav.TwinState) {
    val ringSrc = style.getSourceAs<GeoJsonSource>(TWIN_RING_SRC) ?: return
    val pinSrc = style.getSourceAs<GeoJsonSource>(TWIN_PIN_SRC) ?: return
    if (!twin.active) {
        ringSrc.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        pinSrc.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        return
    }
    val ring = com.aztlan.antigravity.data.nav.DeadReckoner.ringPoints(twin.lat, twin.lon, maxOf(twin.sigmaM, 1.0))
    ringSrc.setGeoJson(Feature.fromGeometry(Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.second, it.first) }))))
    pinSrc.setGeoJson(Feature.fromGeometry(Point.fromLngLat(twin.lon, twin.lat)))
}

private fun installNavigationRouteLayers(style: Style) {
    if (style.getSource(ROUTE_SOURCE_ID) == null) style.addSource(GeoJsonSource(ROUTE_SOURCE_ID))
    if (style.getLayer(ROUTE_CASING_LAYER_ID) == null) {
        style.addLayer(LineLayer(ROUTE_CASING_LAYER_ID, ROUTE_SOURCE_ID).withProperties(lineColor("#FFFFFF"), lineWidth(9f)))
    }
    if (style.getLayer(ROUTE_LAYER_ID) == null) {
        style.addLayer(LineLayer(ROUTE_LAYER_ID, ROUTE_SOURCE_ID).withProperties(lineColor("#1976D2"), lineWidth(5f)))
    }
}

private fun renderNavigationMap(
    map: MapLibreMap,
    style: Style,
    current: Pair<Double, Double>?,
    destination: AddressCandidate?,
    route: RouteResult?,
    followCurrentLocation: Boolean,
    recenter: Boolean = true
) {
    if (route != null) {
        val feature = Feature.fromGeometry(LineString.fromLngLats(route.coordinates.map { Point.fromLngLat(it.second, it.first) }))
        style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE_ID)?.setGeoJson(feature)
        val focus = if (followCurrentLocation && current != null) current else route.coordinates[route.coordinates.size / 2]
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(focus.first, focus.second), if (followCurrentLocation) 16.0 else 12.0))
    } else {
        style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE_ID)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    }
    fun setPoint(id: String, layerId: String, point: Pair<Double, Double>, color: String, radius: Float) {
        val feature = Feature.fromGeometry(Point.fromLngLat(point.second, point.first))
        val source = style.getSourceAs<GeoJsonSource>(id)
        if (source == null) {
            style.addSource(GeoJsonSource(id, feature))
            style.addLayer(
                CircleLayer(layerId, id).withProperties(
                    circleColor(color), circleRadius(radius), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2f)
                )
            )
        } else {
            source.setGeoJson(feature)
        }
    }
    current?.let { setPoint("ethelred-me", "ethelred-me-layer", it, "#1976D2", 7f) }
    destination?.let { setPoint("ethelred-destination", "ethelred-destination-layer", it.latitude to it.longitude, "#F28C28", 8f) }
    if (recenter && route == null && current != null) map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(current.first, current.second), 14.0))
}

private fun distanceMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val latitude = Math.toRadians((a.first + b.first) / 2.0)
    val dLatitude = Math.toRadians(b.first - a.first)
    val dLongitude = Math.toRadians(b.second - a.second)
    val x = dLongitude * cos(latitude)
    return 6_371_000.0 * sqrt(dLatitude.pow(2) + x.pow(2))
}

private class SuperMapAiClient(context: Context) {
    private val preferences = AiPreferenceRepository(context)
    private val client = com.aztlan.antigravity.data.net.NetworkLanes.newInternetClient()
    private val jsonType = "application/json".toMediaType()

    suspend fun sendText(prompt: String): Result<String> = withContext(Dispatchers.IO) {
        val key = preferences.getApiKey(SupportedAiEngine.GEMINI_FLASH_LITE)
            ?: return@withContext Result.failure(IllegalStateException("AI offline: add a Gemini key in Settings"))
        // v44 THE WORK VAN: the map assistant's Gemini call runs
        // inside the :brain doll (the map-ask pass — its system
        // line and generation config ride along, preserved in
        // GeminiGeneration), escorted like every other Gemini
        // call. In v43 this client called the API directly. The
        // Result<String> contract and the no-key line are
        // unchanged.
        // v46 THE DRAWER LAW: the key read just above (in main,
        // the drawer's one owner) rides the request to the doll;
        // through v45 the doll read its own copy of the drawer,
        // which is why a freshly saved key stayed invisible to it.
        runCatching {
            val request = com.aztlan.antigravity.data.dolls.DollPayloads.ElmRequest()
            request.phase = com.aztlan.antigravity.data.brain.BrainGeneration.PHASE_MAP_ASK
            request.command = prompt
            request.geminiKey = key
            val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitBrainGeneration(request)
            val raw = reply?.let {
                com.aztlan.antigravity.data.brain.BrainGeneration.fromPayload(it)
            }
            when {
                raw == null ->
                    throw IllegalStateException("the brain doll is down — its keeper is resurrecting it")
                raw.guardDisabled ->
                    throw IllegalStateException("her brains are off after a brain death — say 'reset brain' to re-enable them")
                !raw.talkerText.isNullOrBlank() -> raw.talkerText
                else ->
                    throw IllegalStateException(raw.unavailableReason ?: "Gemini returned no text")
            }
        }
    }
}
