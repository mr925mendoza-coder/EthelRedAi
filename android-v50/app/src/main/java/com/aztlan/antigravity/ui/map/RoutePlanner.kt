package com.aztlan.antigravity.ui.map

import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.mission.DroneProfile
import com.aztlan.antigravity.data.mission.MissionExecutor
import com.aztlan.antigravity.data.mission.MissionParseResult
import com.aztlan.antigravity.data.routes.GeoPoint
import com.aztlan.antigravity.data.routes.LinkMeter
import com.aztlan.antigravity.data.routes.ROUTE_GO_SPEED_CMS
import com.aztlan.antigravity.data.routes.RouteDiscProfiles
import com.aztlan.antigravity.data.routes.RouteGeo
import com.aztlan.antigravity.data.routes.checkRoute
import com.aztlan.antigravity.data.routes.compileProRoute
import com.aztlan.antigravity.data.routes.compileTelloRoute
import com.aztlan.antigravity.data.routes.telloRouteBudgetSeconds
import com.aztlan.antigravity.data.routes.telloRouteSeconds
import com.aztlan.antigravity.data.terrain.DemGrid
import com.aztlan.antigravity.data.terrain.ElevationGridResult
import com.aztlan.antigravity.data.terrain.UsgsElevationClient
import com.aztlan.antigravity.data.terrain.assessRouteTerrain
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

private val PInk = Color(0xFF17232D)
private val PPanel = Color(0xFF29416F)
private val POrange = Color(0xFFFFB83D)
private val PGreen = Color(0xFF28E85C)
private val PWarn = Color(0xFFFF4E52)

private const val MAX_PINS = 20
private const val DISC_SOURCE_ID = "ethelred-disc"
private const val DISC_FILL_LAYER_ID = "ethelred-disc-fill-layer"
private const val DISC_EDGE_LAYER_ID = "ethelred-disc-edge-layer"
private const val DROUT_SOURCE_ID = "ethelred-droute"
private const val DROUT_LAYER_ID = "ethelred-droute-layer"
private const val HOME_SOURCE_ID = "ethelred-dhome"
private const val HOME_LAYER_ID = "ethelred-dhome-layer"
private const val WP_SOURCE_ID = "ethelred-dwaypoints"
private const val WP_LAYER_ID = "ethelred-dwaypoints-layer"

/**
 * v1.4.22: FLIGHT PLAN MODE on the existing SuperMap screen (no second map screen).
 *
 * One state holder, shared by SuperMapScreen (map, search, GPS) and the plan panel below. SuperMap keeps doing
 * what it already does: address search, the GPS puck, OSRM turn-by-turn. In PLAN mode the same map and the same
 * search box also place HOME (search result or GPS fix), draw the connected drone's signal disc around it, and
 * accept route pins only inside that disc. Nothing here flies by itself: FLY THIS ROUTE asks for confirmation
 * and uses the Tello go-chain (flyRoute) or the mission parser (MissionExecutor), exactly as in the first build.
 * The nose must point NORTH at takeoff or the route flies rotated; any position shown is an estimate.
 */
class RoutePlanState {
    var active by mutableStateOf(false)
    var family by mutableStateOf(ActiveDrone.family().takeIf { it != DroneFamily.NONE } ?: DroneFamily.TELLO)
    var home by mutableStateOf<GeoPoint?>(null)
    var gpsFix by mutableStateOf<GeoPoint?>(null)
    var waypoints by mutableStateOf<List<GeoPoint>>(emptyList())
    var status by mutableStateOf("Flight plan: waiting for GPS, or search an address to plan from there. Tap inside the orange circle to drop pins; PANEL has the tools.")
    // Closed to start with so the map stays visible; PANEL opens the pin tools, the readout and FLY THIS ROUTE.
    var panelOpen by mutableStateOf(false)
    var rssi by mutableStateOf<Int?>(null)
    var rangeTestOn by mutableStateOf(false)
    var rangeMinRssi by mutableStateOf<Int?>(null)

    /** Fleet 0.1.12: TOPO AI terrain. Ground-elevation grid centred on [terrainCenter] (the home it was fetched for). */
    var terrainGrid by mutableStateOf<DemGrid?>(null)
    var terrainCenter by mutableStateOf<GeoPoint?>(null)
    var terrainStatus by mutableStateOf("")

    /** Where the camera was last sent; plain field, the map update reads it. Null = fly to home next update. */
    var centeredOn: GeoPoint? = null

    /** Radius of the CURRENT drone's disc; the map tap handler reads it live, so switching drones changes the fence at once. */
    fun radiusM(): Double = RouteDiscProfiles.of(family)?.signalRadiusM ?: 50.0

    /** Every GPS fix from the map screen lands here. The first one becomes home if nothing else has. */
    fun onGps(lat: Double, lon: Double) {
        val fix = GeoPoint(lat, lon)
        gpsFix = fix
        if (home == null) {
            home = fix
            if (active) status = "Home set to your GPS fix. Tap inside the orange circle to drop route pins."
        }
    }

    /** Home moves (address picked, or SET HOME); the disc follows, the camera flies there, old pins are cleared. */
    fun moveHome(p: GeoPoint, why: String) {
        home = p
        waypoints = emptyList()
        centeredOn = null
        status = why
    }

    /** ADD by bearing + distance from home (ported from the Command cockpit). Same disc fence and pin cap as a map tap. */
    fun addByBearing(bearingDeg: Double, distanceM: Double): Boolean {
        val h = home
        if (h == null) { status = "Set home first (GPS or an address), then give a bearing and a distance."; return false }
        if (bearingDeg < 0.0 || bearingDeg > 360.0 || distanceM <= 0.0) { status = "Bearing must be 0 to 360 and the distance over 0."; return false }
        val r = radiusM()
        if (distanceM > r) { status = "%.0f m is outside the %.0f m disc. Use a shorter distance.".format(distanceM, r); return false }
        if (waypoints.size >= MAX_PINS) { status = "Pin limit ($MAX_PINS) reached. UNDO one or CLEAR."; return false }
        val rad = Math.toRadians(bearingDeg)
        waypoints = waypoints + RouteGeo.toGeo(h, distanceM * Math.sin(rad), distanceM * Math.cos(rad))
        status = "Pin ${waypoints.size} added: %.0f° and %.0f m from home.".format(bearingDeg, distanceM)
        return true
    }

    /** A tap on the map. Returns true when plan mode consumed it. */
    fun onMapTap(lat: Double, lon: Double): Boolean {
        if (!active) return false
        val h = home
        val point = GeoPoint(lat, lon)
        if (h == null) {
            status = "No home yet. Wait for GPS, or search an address to plan from there."
            return true
        }
        val d = RouteGeo.distanceM(h, point)
        val r = radiusM()
        if (d > r) {
            status = "That tap is %.0f m from home, outside the %.0f m disc. Drop pins inside the orange circle.".format(d, r)
        } else if (waypoints.size >= MAX_PINS) {
            status = "Pin limit ($MAX_PINS) reached. UNDO one or CLEAR."
        } else {
            waypoints = waypoints + point
            status = "Pin ${waypoints.size} dropped, %.0f m from home.".format(d)
        }
        return true
    }
}

/**
 * The ONE plan for the whole app process. The map screen is torn down whenever the pilot switches to CAMERA,
 * so the plan cannot live inside it: home, pins, the chosen drone, panel state and the range-test reading are
 * kept here and are still there when the pilot comes back to the map.
 */
object RoutePlanStore {
    val state = RoutePlanState()
}

/**
 * Always composed while the map screen is open. Keeps the plan's drone family in step with whatever is connected;
 * when a drone CONNECTS while the screen is open (and the pilot is not mid-navigation), plan mode opens on that
 * drone's disc. Opening the map with a drone already connected does not hijack the normal map.
 * Also runs the live link meter while plan mode is on.
 */
@Composable
fun RoutePlanEffects(plan: RoutePlanState, canAutoOpen: Boolean) {
    val context = LocalContext.current
    val telloState by DroneHub.tello.state.collectAsState()
    val wuState by DroneHub.wifiUav.state.collectAsState()
    val kyState by DroneHub.ky.state.collectAsState()
    var wasConnected by remember { mutableStateOf(ActiveDrone.family() != DroneFamily.NONE) }

    LaunchedEffect(telloState.connected, wuState.connected, kyState.connected) {
        val f = ActiveDrone.family()
        if (f != DroneFamily.NONE) {
            plan.family = f
            val p = RouteDiscProfiles.of(f)
            if (p != null && !wasConnected && canAutoOpen) {
                plan.active = true
                plan.centeredOn = null
                plan.status = "${p.label} connected: its ${p.signalRadiusM.roundToInt()} m disc is on the map. Tap inside the orange circle to drop route pins."
            }
        }
        wasConnected = f != DroneFamily.NONE
    }

    LaunchedEffect(plan.active, plan.rangeTestOn) {
        if (!plan.active) return@LaunchedEffect
        if (plan.rangeTestOn) plan.rangeMinRssi = null
        while (true) {
            val r = LinkMeter.rssiDbm(context)
            plan.rssi = r
            if (plan.rangeTestOn && r != null) {
                plan.rangeMinRssi = plan.rangeMinRssi?.let { minOf(it, r) } ?: r
            }
            delay(1_000L)
        }
    }
}

/** The plan panel: drone chips, pin tools, the compiled route, the verdicts, and FLY THIS ROUTE (always behind a confirm). */
@Composable
fun RoutePlanPanel(plan: RoutePlanState, locationGranted: Boolean, onNeedLocation: () -> Unit) {
    // v45: only lifecycleScope is used (the FLY THIS ROUTE launch below) --
    // take the owner from the composition, never by casting the context.
    // Same family as the VisionSenses Settings crash.
    val owner = LocalLifecycleOwner.current
    val telloState by DroneHub.tello.state.collectAsState()
    var confirmFly by remember { mutableStateOf(false) }

    val family = plan.family
    val home = plan.home
    val waypoints = plan.waypoints
    val profile = RouteDiscProfiles.of(family)
    val check = remember(home, waypoints, family) {
        val p = profile
        if (home != null && p != null) checkRoute(home, waypoints, p) else null
    }
    // Fleet 0.1.12: fetch ground elevation around home (USGS, US only). Warning-only; never blocks a flight.
    LaunchedEffect(home, family, plan.active) {
        val h = home
        val p = profile
        if (!plan.active || h == null || p == null) return@LaunchedEffect
        val have = plan.terrainGrid
        if (have != null && plan.terrainCenter == h && have.cellSizeMeters * 3.0 >= p.signalRadiusM) return@LaunchedEffect
        plan.terrainGrid = null
        plan.terrainCenter = null
        plan.terrainStatus = "Fetching ground elevation (USGS)..."
        val spacing = maxOf(15.0, kotlin.math.ceil(p.signalRadiusM * 1.15 / 3.0))
        when (val r = UsgsElevationClient().fetchGrid(h.lat, h.lon, 7, spacing)) {
            is ElevationGridResult.Success -> { plan.terrainGrid = r.grid; plan.terrainCenter = h; plan.terrainStatus = "" }
            is ElevationGridResult.Failure -> plan.terrainStatus = "Terrain check unavailable: " + r.message
        }
    }
    val terrainReport = remember(home, waypoints, plan.terrainGrid, plan.terrainCenter) {
        val g = plan.terrainGrid
        val c = plan.terrainCenter
        if (g != null && c != null && home != null) {
            assessRouteTerrain(g, RouteGeo.toLocalM(c, home), waypoints.map { RouteGeo.toLocalM(c, it) })
        } else null
    }
    val telloCompile = remember(check, family) {
        if (family == DroneFamily.TELLO && check != null) compileTelloRoute(check) else null
    }
    val proCompile = remember(check, family) {
        if (family == DroneFamily.LHX70 && check != null) {
            compileProRoute(check, MissionExecutor.liveProfile() ?: DroneProfile.WIFI_UAV)
        } else null
    }
    val proPlan = (proCompile?.result as? MissionParseResult.Accepted)?.plan
    // A Tello route is minutes of flight; it must fit the live battery (flyRoute re-checks).
    val telloEstS = telloCompile?.goStepsCm?.takeIf { it.isNotEmpty() }?.let { telloRouteSeconds(it) }
    val telloBudgetS = telloRouteBudgetSeconds(telloState.batteryPercent)
    val telloOverBudget = telloEstS != null && telloState.batteryPercent in 0..100 && telloEstS > telloBudgetS
    val canFlyTello = family == DroneFamily.TELLO && check != null && check.problems.isEmpty() &&
        telloCompile != null && telloCompile.problems.isEmpty() && telloCompile.goStepsCm.isNotEmpty() && !telloOverBudget
    val canFlyPro = family == DroneFamily.LHX70 && check != null && check.problems.isEmpty() && proPlan != null

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { plan.family = DroneFamily.TELLO },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (family == DroneFamily.TELLO) POrange else PPanel,
                    contentColor = if (family == DroneFamily.TELLO) PInk else Color.White
                )
            ) { Text("TELLO 80", fontSize = 12.sp) }
            Button(
                onClick = { plan.family = DroneFamily.LHX70 },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (family == DroneFamily.LHX70) POrange else PPanel,
                    contentColor = if (family == DroneFamily.LHX70) PInk else Color.White
                )
            ) { Text("X77PRO 50", fontSize = 12.sp) }
            Button(
                onClick = { plan.panelOpen = !plan.panelOpen },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PPanel, contentColor = Color.White)
            ) { Text(if (plan.panelOpen) "HIDE PANEL" else "PANEL", fontSize = 12.sp) }
        }
        if (plan.panelOpen) Card(
            modifier = Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.35f).dp),
            colors = CardDefaults.cardColors(containerColor = PPanel.copy(alpha = .92f)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (profile != null) {
                    Text("${profile.label} · disc %.0f m".format(profile.signalRadiusM), color = Color.White, fontSize = 14.sp)
                    Text(profile.radiusSource, color = Color.LightGray, fontSize = 11.sp)
                    Text(profile.navNote, color = Color.LightGray, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val fix = plan.gpsFix
                            if (!locationGranted) {
                                onNeedLocation()
                            } else if (fix != null) {
                                plan.moveHome(fix, "Home re-pinned to your current GPS fix. Pins cleared.")
                            } else plan.status = "Waiting for a GPS fix…"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PGreen, contentColor = PInk)
                    ) { Text("SET HOME") }
                    Button(
                        onClick = { plan.waypoints = plan.waypoints.dropLast(1) },
                        enabled = waypoints.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = PPanel, contentColor = Color.White)
                    ) { Text("UNDO") }
                    Button(
                        onClick = { plan.waypoints = emptyList() },
                        enabled = waypoints.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = PPanel, contentColor = Color.White)
                    ) { Text("CLEAR") }
                }
                var bearingText by remember { mutableStateOf("") }
                var distanceText by remember { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(
                        value = bearingText, onValueChange = { bearingText = it }, singleLine = true,
                        label = { Text("Bearing °") }, modifier = Modifier.weight(1f),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = distanceText, onValueChange = { distanceText = it }, singleLine = true,
                        label = { Text("Distance m") }, modifier = Modifier.weight(1f),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    )
                    Button(
                        onClick = {
                            val b = bearingText.toDoubleOrNull()
                            val d = distanceText.toDoubleOrNull()
                            if (b == null || d == null) plan.status = "Enter a bearing (0 to 360) and a distance in metres."
                            else if (plan.addByBearing(b, d)) { bearingText = ""; distanceText = "" }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PPanel, contentColor = Color.White)
                    ) { Text("ADD") }
                }
                val rssi = plan.rssi
                Text(LinkMeter.qualityLabel(rssi), color = if (rssi != null && rssi <= -75) PWarn else PGreen, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { plan.rangeTestOn = !plan.rangeTestOn },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (plan.rangeTestOn) POrange else PPanel,
                            contentColor = if (plan.rangeTestOn) PInk else Color.White
                        )
                    ) { Text(if (plan.rangeTestOn) "RANGE TEST: ON" else "RANGE TEST") }
                    if (plan.rangeTestOn || plan.rangeMinRssi != null) {
                        Text(
                            "Weakest seen: ${plan.rangeMinRssi?.let { "$it dBm" } ?: "…"} — fly out and back; that reading is today's edge.",
                            color = Color.LightGray, fontSize = 11.sp
                        )
                    }
                }
                if (check != null) {
                    check.legs.forEach { leg -> Text(leg.describe(), color = Color.White, fontSize = 12.sp) }
                    if (check.legs.isNotEmpty()) {
                        Text("Total path %.1f m, closing back at home.".format(check.totalPathM), color = Color.White, fontSize = 12.sp)
                    }
                    check.problems.forEach { Text(it, color = PWarn, fontSize = 12.sp) }
                }
                if (plan.terrainStatus.isNotEmpty()) Text(plan.terrainStatus, color = Color.LightGray, fontSize = 11.sp)
                if (terrainReport != null) {
                    terrainReport.summaryLines.forEach { Text(it, color = Color.LightGray, fontSize = 11.sp) }
                    terrainReport.warnings.forEach { Text(it, color = PWarn, fontSize = 12.sp) }
                }
                if (family == DroneFamily.TELLO && telloCompile != null) {
                    telloCompile.problems.forEach { Text(it, color = PWarn, fontSize = 12.sp) }
                    if (telloCompile.goStepsCm.isNotEmpty()) {
                        Text(
                            "Compiled: ${telloCompile.goStepsCm.size} go steps at $ROUTE_GO_SPEED_CMS cm/s, about ${(telloEstS ?: 0.0).toInt()} s of flight.",
                            color = Color.White, fontSize = 12.sp
                        )
                        if (telloOverBudget) {
                            Text(
                                "Too long for the battery (${telloState.batteryPercent}% allows about ${telloBudgetS.toInt()} s). Draw a shorter route or fit a fresh battery.",
                                color = PWarn, fontSize = 12.sp
                            )
                        }
                    }
                    if (telloState.statusMessage.isNotBlank()) {
                        Text(telloState.statusMessage, color = PGreen, fontSize = 12.sp)
                    }
                }
                if (family == DroneFamily.LHX70 && proCompile != null) {
                    proCompile.notes.forEach { Text(it, color = Color.LightGray, fontSize = 11.sp) }
                    when (val r = proCompile.result) {
                        is MissionParseResult.Accepted -> Text(r.plan.summary(), color = Color.White, fontSize = 12.sp)
                        is MissionParseResult.Rejected -> r.reasons.forEach { Text(it, color = PWarn, fontSize = 12.sp) }
                    }
                }
                Text("Point the nose NORTH before takeoff, or the whole route flies rotated.", color = POrange, fontSize = 12.sp)
                Button(
                    onClick = { confirmFly = true },
                    enabled = canFlyTello || canFlyPro,
                    colors = ButtonDefaults.buttonColors(containerColor = POrange, contentColor = PInk),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("FLY THIS ROUTE") }
            }
        }
    }

    if (confirmFly) {
        AlertDialog(
            onDismissRequest = { confirmFly = false },
            title = { Text("Fly this route?") },
            text = {
                Text(
                    when (family) {
                        DroneFamily.TELLO ->
                            "The Tello must already be airborne, nose pointing NORTH, axes confirmed, battery at least 50%. " +
                                "The route flies as ${telloCompile?.goStepsCm?.size ?: 0} go steps and closes back at home. " +
                                "A stick push, HOVER, LAND or EMERGENCY aborts it." +
                                (terrainReport?.warnings?.takeIf { it.isNotEmpty() }?.joinToString(" ", prefix = "\n\nTERRAIN: ") ?: "")
                        else ->
                            "The route flies as the mission shown, under the app's mission limits, and the drone drifts (dead reckoning). " +
                                "Nose pointing NORTH at takeoff. ABORT and the sticks stay live the whole flight." +
                                (terrainReport?.warnings?.takeIf { it.isNotEmpty() }?.joinToString(" ", prefix = "\n\nTERRAIN: ") ?: "")
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFly = false
                    if (family == DroneFamily.TELLO) {
                        val steps = telloCompile?.goStepsCm.orEmpty()
                        // The activity's scope, not the screen's: leaving the map must not cancel a flight in progress.
                        owner.lifecycleScope.launch {
                            val ok = DroneHub.tello.flyRoute(steps)
                            plan.status = if (ok) "Route flown. Land her." else "Route ended early — see the Tello status above."
                        }
                    } else {
                        val p = proPlan
                        plan.status = if (p == null) "No accepted plan to fly."
                        else MissionExecutor.start(p) ?: "Route mission started. Watch her — she drifts."
                    }
                }) { Text("FLY") }
            },
            dismissButton = { TextButton(onClick = { confirmFly = false }) { Text("NOT YET") } }
        )
    }
}

internal fun installDiscLayers(style: Style) {
    if (style.getSource(DISC_SOURCE_ID) == null) style.addSource(GeoJsonSource(DISC_SOURCE_ID))
    if (style.getLayer(DISC_FILL_LAYER_ID) == null) {
        style.addLayer(FillLayer(DISC_FILL_LAYER_ID, DISC_SOURCE_ID).withProperties(fillColor("#FFB83D"), fillOpacity(0.15f)))
    }
    if (style.getLayer(DISC_EDGE_LAYER_ID) == null) {
        style.addLayer(LineLayer(DISC_EDGE_LAYER_ID, DISC_SOURCE_ID).withProperties(lineColor("#FFB83D"), lineWidth(2f)))
    }
    if (style.getSource(DROUT_SOURCE_ID) == null) style.addSource(GeoJsonSource(DROUT_SOURCE_ID))
    if (style.getLayer(DROUT_LAYER_ID) == null) {
        style.addLayer(LineLayer(DROUT_LAYER_ID, DROUT_SOURCE_ID).withProperties(lineColor("#28E85C"), lineWidth(5f)))
    }
}

/** Plan mode off: take the disc, pins and plan line off the map (the normal navigation layers are untouched). */
internal fun clearDiscMap(style: Style) {
    val empty = FeatureCollection.fromFeatures(emptyList())
    style.getSourceAs<GeoJsonSource>(DISC_SOURCE_ID)?.setGeoJson(empty)
    style.getSourceAs<GeoJsonSource>(DROUT_SOURCE_ID)?.setGeoJson(empty)
    style.getSourceAs<GeoJsonSource>(WP_SOURCE_ID)?.setGeoJson(empty)
    style.getSourceAs<GeoJsonSource>(HOME_SOURCE_ID)?.setGeoJson(empty)
}

internal fun renderDiscMap(
    map: MapLibreMap,
    style: Style,
    home: GeoPoint?,
    waypoints: List<GeoPoint>,
    radiusM: Double
) {
    fun setPoint(id: String, layerId: String, point: GeoPoint, color: String, radius: Float) {
        val feature = Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat))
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
    if (home == null) {
        clearDiscMap(style)
        return
    }
    val disc = RouteGeo.discPolygon(home, radiusM)
    style.getSourceAs<GeoJsonSource>(DISC_SOURCE_ID)?.setGeoJson(
        Feature.fromGeometry(Polygon.fromLngLats(listOf(disc.map { Point.fromLngLat(it.lon, it.lat) })))
    )
    setPoint(HOME_SOURCE_ID, HOME_LAYER_ID, home, "#1976D2", 8f)
    val wpFeatures = waypoints.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }
    val wpSource = style.getSourceAs<GeoJsonSource>(WP_SOURCE_ID)
    if (wpSource == null) {
        style.addSource(GeoJsonSource(WP_SOURCE_ID, FeatureCollection.fromFeatures(wpFeatures)))
        style.addLayer(
            CircleLayer(WP_LAYER_ID, WP_SOURCE_ID).withProperties(
                circleColor("#FFB83D"), circleRadius(6f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2f)
            )
        )
    } else {
        wpSource.setGeoJson(FeatureCollection.fromFeatures(wpFeatures))
    }
    val routePoints = (listOf(home) + waypoints + home).map { Point.fromLngLat(it.lon, it.lat) }
    style.getSourceAs<GeoJsonSource>(DROUT_SOURCE_ID)?.let { routeSource ->
        if (waypoints.isEmpty()) {
            routeSource.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        } else {
            routeSource.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(routePoints)))
        }
    }
}
