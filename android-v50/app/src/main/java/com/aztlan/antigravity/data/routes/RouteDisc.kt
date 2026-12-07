package com.aztlan.antigravity.data.routes

import android.content.Context
import android.net.wifi.WifiManager
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.mission.DroneProfile
import com.aztlan.antigravity.data.mission.MissionParseResult
import com.aztlan.antigravity.data.mission.MissionParser
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v1.4.22: ROUTE DISC — one for the DJI Tello, one for the LH-X77PRO (Mar's order, 2026-11-26).
 *
 * The pilot IS the tower: both drones drink from the phone's Wi-Fi, so every route is drawn inside a
 * disc centred on the phone's GPS fix (home), with the radius of THAT drone's link:
 *
 *  TELLO      80 m planning disc. Source: Ryze "Tello User Manual v1.4" — max distance 100 m, max
 *             height 30 m. The manual's number minus a margin.
 *  LH-X77PRO  50 m planning disc. Mar's ruling, 2026-11-26 ("we can get away with 50"). The published
 *             ~60 m figure (Lead Honor catalog DT019287) is the 2.4 GHz HAND REMOTE's distance; the
 *             Wi-Fi link this app flies has no published figure anywhere — Mar's own manual prints no
 *             range number at all (checked page by page, 2026-11-26). The RANGE TEST on the route
 *             screen measures the real Wi-Fi edge; this radius is refined from that, never from a
 *             listing.
 *
 * A disc is a circle, and a circle is convex: a straight leg between two points inside it never
 * leaves it. So the fence check is the waypoints' distances from home — nothing fancier is honest.
 *
 * Neither drone has GPS, so a drawn route is a PLAN, not a steering wheel. Each drone flies it with
 * the machinery it already has, in its own compiler below:
 *  - Tello: the route becomes a chain of SDK `go` steps on the v1.4.21 maneuver rail (flyRoute in
 *    TelloPilotManager), so it inherits the confirmed-axes gate, the clash guards and the abort.
 *  - LH-X77PRO: the route becomes a mission in the app's own mission JSON and is judged by
 *    MissionParser under the app's own limits (10 m total path, profile step caps, 20 steps) —
 *    the parser's verdict is shown to the pilot word for word. The disc plans at 50 m today; the
 *    mission envelope is what is proven, and it widens by flight proof, not by editing this file.
 *
 * Both compilers assume the nose points NORTH (bearing 000) at takeoff: map up = nose forward.
 * If the nose points anywhere else, the whole route flies rotated by that difference. The route
 * screen says so before every flight, and the position the map shows during a flight is an
 * ESTIMATE from the plan, never a measured position.
 */
data class RouteDiscProfile(
    val family: DroneFamily,
    val label: String,
    /** Planning radius of the signal disc, metres from home. */
    val signalRadiusM: Double,
    /** Where the radius comes from, in the pilot's words. Shown on the route screen. */
    val radiusSource: String,
    /** How this drone flies a drawn route, and what binds it today. Shown on the route screen. */
    val navNote: String
)

object RouteDiscProfiles {

    val TELLO = RouteDiscProfile(
        family = DroneFamily.TELLO, label = "DJI Tello",
        signalRadiusM = 80.0,
        radiusSource = "Manual max distance 100 m; planning at 80 m.",
        navNote = "Flies as a chain of go moves (axes must be confirmed). Position hold is the vision " +
            "system's, so a route is only as true as the ground picture under it."
    )

    val LHX77PRO = RouteDiscProfile(
        family = DroneFamily.LHX70, label = "LH-X77PRO",
        signalRadiusM = 50.0,
        radiusSource = "Mar's ruling: 50 m. Published hand-remote distance is ~60 m; the Wi-Fi link " +
            "has no published figure — the RANGE TEST measures it.",
        navNote = "Flies as a mission of timed moves (dead reckoning — it drifts). The mission limits " +
            "in the app decide what is flyable today; the parser's verdict is shown word for word."
    )

    fun of(f: DroneFamily): RouteDiscProfile? = when (f) {
        DroneFamily.TELLO -> TELLO
        DroneFamily.LHX70 -> LHX77PRO
        DroneFamily.NONE -> null
    }

    /** What the AI agent knows about route discs while this drone is connected. Same numbers as the screen. */
    fun agentCard(f: DroneFamily): String {
        val p = of(f) ?: return ""
        val common = "ROUTE DISC (${p.label}): the pilot can draw a route on the map inside a signal disc centred on the " +
            "phone (home), radius ${p.signalRadiusM.roundToInt()} m. ${p.radiusSource} Neither drone has GPS: a drawn route is a plan the app " +
            "flies with its own machinery, the nose must point north at takeoff or the route flies rotated, and any position " +
            "shown during the flight is an estimate, never a measurement. You cannot draw, start or stop a route; the pilot does that on the ROUTE DISC screen. "
        return common + when (f) {
            DroneFamily.TELLO ->
                "On the Tello the route flies as a chain of SDK go moves and needs the axes confirmed (AXES_CONFIRMED), at least 50% battery " +
                    "and 1 m of height, like the signature moves. A stick push, HOVER, LAND or EMERGENCY aborts it."
            DroneFamily.LHX70 ->
                "On the LH-X77PRO the route is compiled into a mission and judged by the app's mission limits (10 m total path today); " +
                    "the pilot sees the parser's verdict before confirming. The drone reports no battery or height, so never quote them."
            DroneFamily.NONE -> ""
        }
    }
}

/** A point on the map. */
data class GeoPoint(val lat: Double, val lon: Double)

/**
 * Local flat-earth frame around home, in metres (equirectangular — the same approximation the map
 * screen already uses for its distances; at disc sizes of 50–80 m the error is centimetres).
 */
object RouteGeo {
    private const val EARTH_R = 6_371_000.0

    /** (east, north) metres of [p] relative to [home]. */
    fun toLocalM(home: GeoPoint, p: GeoPoint): Pair<Double, Double> {
        val dLat = Math.toRadians(p.lat - home.lat)
        val dLon = Math.toRadians(p.lon - home.lon)
        val east = EARTH_R * dLon * cos(Math.toRadians(home.lat))
        val north = EARTH_R * dLat
        return east to north
    }

    fun toGeo(home: GeoPoint, eastM: Double, northM: Double): GeoPoint {
        val lat = home.lat + Math.toDegrees(northM / EARTH_R)
        val lon = home.lon + Math.toDegrees(eastM / (EARTH_R * cos(Math.toRadians(home.lat))))
        return GeoPoint(lat, lon)
    }

    fun distanceM(home: GeoPoint, p: GeoPoint): Double {
        val (e, n) = toLocalM(home, p)
        return sqrt(e * e + n * n)
    }

    /** Compass bearing (0 = north, 90 = east) of a local (east, north) vector. */
    fun bearingDeg(east: Double, north: Double): Double =
        (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0

    /** Points around home at [radiusM], for drawing the disc. */
    fun discPolygon(home: GeoPoint, radiusM: Double, points: Int = 72): List<GeoPoint> =
        (0..points).map { i ->
            val a = 2.0 * Math.PI * i / points
            toGeo(home, radiusM * sin(a), radiusM * cos(a))
        }
}

/** One straight piece of a route, in the local frame. */
data class RouteLeg(
    val index: Int,
    /** (east, north) of the leg's end relative to home, metres. */
    val endEastM: Double,
    val endNorthM: Double,
    val distanceM: Double,
    val bearingDeg: Double,
    /** Leg vector rotated into the body frame for a nose pointing at [headingDeg]: forward + / left +. */
    val fwdM: Double,
    val leftM: Double
) {
    fun describe(): String =
        "Leg $index: %03.0f° · %.1f m (fwd %+.1f, left %+.1f)".format(bearingDeg, distanceM, fwdM, leftM)
}

/** A drawn route judged against its disc. [problems] empty = the route may be compiled and flown. */
data class RouteCheck(
    val legs: List<RouteLeg>,
    val totalPathM: Double,
    val problems: List<String>
)

/**
 * Builds legs home → waypoints → home (routes always close back at home) and judges every waypoint
 * against the disc. [headingDeg] is where the nose points at takeoff; v1 flies with north = 0.
 */
fun checkRoute(
    home: GeoPoint,
    waypoints: List<GeoPoint>,
    profile: RouteDiscProfile,
    headingDeg: Double = 0.0
): RouteCheck {
    val problems = mutableListOf<String>()
    if (waypoints.isEmpty()) problems += "No waypoints yet. Tap the map inside the disc to add them."
    waypoints.forEachIndexed { i, wp ->
        val d = RouteGeo.distanceM(home, wp)
        if (d > profile.signalRadiusM) {
            problems += "Waypoint ${i + 1} is %.0f m from home — outside the %.0f m disc.".format(d, profile.signalRadiusM)
        }
    }
    val hRad = Math.toRadians(headingDeg)
    // Body axes in the (east, north) frame: forward = heading, left = heading − 90°.
    val fwdE = sin(hRad); val fwdN = cos(hRad)
    val leftE = -cos(hRad); val leftN = sin(hRad)
    val legs = mutableListOf<RouteLeg>()
    var prev = 0.0 to 0.0
    val ends = waypoints.map { RouteGeo.toLocalM(home, it) } + (0.0 to 0.0)
    ends.forEachIndexed { i, end ->
        val de = end.first - prev.first
        val dn = end.second - prev.second
        val dist = sqrt(de * de + dn * dn)
        if (dist >= 0.05) {
            legs += RouteLeg(
                index = legs.size + 1,
                endEastM = end.first, endNorthM = end.second,
                distanceM = dist,
                bearingDeg = RouteGeo.bearingDeg(de, dn),
                fwdM = de * fwdE + dn * fwdN,
                leftM = de * leftE + dn * leftN
            )
        }
        prev = end
    }
    return RouteCheck(legs, legs.sumOf { it.distanceM }, problems)
}

// ---------------------------------------------------------------------------
// TELLO compiler: legs -> SDK `go` steps (cm), flown by TelloPilotManager.flyRoute.
// `go` rejects axis values between -20 and 20 unless the axis is 0. Legs are split into equal sub-steps of at most
// ROUTE_MAX_STEP_CM straight-line (so each step stays well inside the 15 s no-command window), and a per-axis error
// carry folds slivers under ROUTE_MIN_AXIS_CM into the next step instead of dropping them, so the flown path ends
// within ROUTE_MIN_AXIS_CM per axis of the drawn one.
// ---------------------------------------------------------------------------

const val MAX_ROUTE_GO_STEPS = 90

/** Flight speed of a route step, cm/s (the SDK allows 10..100). 50 keeps a 160 m closed route inside one battery. */
const val ROUTE_GO_SPEED_CMS = 50
/**
 * Longest single `go`, straight-line cm. At 50 cm/s that is 7 s, well inside the 15 s no-command failsafe window and the
 * 20 s step timeout. (The first draft allowed 500 cm PER AXIS = up to 707 cm diagonal = 14 to 24 s per step at 30 cm/s.)
 */
const val ROUTE_MAX_STEP_CM = 350.0
/** Smallest non-zero axis value sent. The SDK rejects values "between -20 and 20"; 25 keeps clear of the boundary. */
const val ROUTE_MIN_AXIS_CM = 25.0
/** Planning allowance per step for start, stop and settle, seconds. */
const val ROUTE_STEP_OVERHEAD_S = 3.0
/** The route must not need the battery below this % (the app auto-lands at 10%). */
const val ROUTE_RESERVE_BATTERY_PCT = 25
/** Conservative flight seconds per 1% of Tello battery (manual: about 13 min = 780 s per full charge, minus a margin). */
const val ROUTE_SECONDS_PER_BATTERY_PCT = 7.0

/** Estimated flight time of a compiled Tello route, seconds. */
fun telloRouteSeconds(steps: List<IntArray>): Double =
    steps.sumOf { kotlin.math.hypot(it[0].toDouble(), it[1].toDouble()) / ROUTE_GO_SPEED_CMS + ROUTE_STEP_OVERHEAD_S }

/** Flight seconds the Tello battery can spend on a route right now, keeping the reserve. 0 when the battery is unknown. */
fun telloRouteBudgetSeconds(batteryPercent: Int): Double =
    if (batteryPercent !in 0..100) 0.0 else maxOf(0, batteryPercent - ROUTE_RESERVE_BATTERY_PCT) * ROUTE_SECONDS_PER_BATTERY_PCT

data class TelloRouteCompile(
    /** (xFwdCm, yLeftCm) per step — the exact arguments flyRoute hands to the wire, in order. */
    val goStepsCm: List<IntArray>,
    val problems: List<String>
)

fun compileTelloRoute(check: RouteCheck): TelloRouteCompile {
    // Fence problems are shown once by the screen from RouteCheck; this list holds only what the compiler itself finds.
    val problems = mutableListOf<String>()
    val steps = mutableListOf<IntArray>()
    var carryX = 0.0
    var carryY = 0.0
    for (leg in check.legs) {
        val fx = leg.fwdM * 100.0
        val fy = leg.leftM * 100.0
        val n = maxOf(1, ceil(kotlin.math.hypot(fx, fy) / ROUTE_MAX_STEP_CM).toInt())
        val sx = fx / n
        val sy = fy / n
        repeat(n) {
            val rawX = sx + carryX
            val rawY = sy + carryY
            val outX = if (kotlin.math.abs(rawX) < ROUTE_MIN_AXIS_CM) 0 else rawX.roundToInt()
            val outY = if (kotlin.math.abs(rawY) < ROUTE_MIN_AXIS_CM) 0 else rawY.roundToInt()
            carryX = rawX - outX
            carryY = rawY - outY
            if (outX != 0 || outY != 0) steps += intArrayOf(outX, outY)
        }
    }
    // Flush any carried remainder of 20 cm or more as one last correction step.
    val flushX = if (kotlin.math.abs(carryX) >= ROUTE_MIN_AXIS_CM) carryX.roundToInt() else 0
    val flushY = if (kotlin.math.abs(carryY) >= ROUTE_MIN_AXIS_CM) carryY.roundToInt() else 0
    if (flushX != 0 || flushY != 0) steps += intArrayOf(flushX, flushY)
    if (steps.size > MAX_ROUTE_GO_STEPS) {
        problems += "The route needs ${steps.size} go steps; the limit is $MAX_ROUTE_GO_STEPS. Draw a simpler route."
    }
    if (steps.isEmpty() && check.problems.isEmpty()) problems += "The route compiles to no movement. Draw waypoints farther apart."
    return TelloRouteCompile(steps, problems)
}

// ---------------------------------------------------------------------------
// LH-X77PRO compiler: legs -> the app's mission JSON, judged by MissionParser itself.
// Each leg becomes forward/back and left/right MOVE steps in the body frame, pre-split at the
// profile's step cap so the parser never has to shorten (and silently lose) distance. Components
// under 0.3 m are drift noise on this drone and are dropped, with a note.
// ---------------------------------------------------------------------------

data class ProRouteCompile(
    /** MissionParser's own verdict: an accepted plan to offer the pilot, or the rejection reasons. */
    val result: MissionParseResult,
    /** What the compiler itself changed or dropped, in the pilot's words. */
    val notes: List<String>
)

fun compileProRoute(check: RouteCheck, profile: DroneProfile, name: String = "Map route"): ProRouteCompile {
    val notes = mutableListOf<String>()
    val steps = JSONArray()
    steps.put(JSONObject().put("action", "TAKEOFF"))
    fun move(direction: String, meters: Double) {
        var left = meters
        while (left > 0.05) {
            val chunk = minOf(left, profile.maxStepMeters)
            steps.put(
                JSONObject().put("action", "MOVE")
                    .put("params", JSONObject().put("direction", direction).put("meters", chunk))
                    .put("max_seconds", 15)
            )
            left -= chunk
        }
    }
    for (leg in check.legs) {
        val fwd = leg.fwdM
        val leftC = leg.leftM
        val fwdOk = kotlin.math.abs(fwd) >= 0.3
        val leftOk = kotlin.math.abs(leftC) >= 0.3
        if (!fwdOk && kotlin.math.abs(fwd) >= 0.05) notes += "Leg ${leg.index}: dropped a %.1f m forward sliver (drift noise on this drone).".format(fwd)
        if (!leftOk && kotlin.math.abs(leftC) >= 0.05) notes += "Leg ${leg.index}: dropped a %.1f m sideways sliver (drift noise on this drone).".format(leftC)
        if (fwdOk) move(if (fwd > 0) "forward" else "back", kotlin.math.abs(fwd))
        if (leftOk) move(if (leftC > 0) "left" else "right", kotlin.math.abs(leftC))
        if (!fwdOk && !leftOk) notes += "Leg ${leg.index} is too short to fly as a mission step and was skipped."
    }
    steps.put(JSONObject().put("action", "LAND"))
    val json = JSONObject()
        .put("mission", name)
        .put("steps", steps)
        .put(
            "limits", JSONObject()
                .put("max_altitude_m", profile.maxAltitudeM)
                .put("max_distance_m", 10)
                .put("min_battery_percent", 30)
        )
        .put("abort_if", JSONArray().put("link_lost").put("battery_low"))
    return ProRouteCompile(MissionParser.validate(json, profile), notes)
}

// ---------------------------------------------------------------------------
// LINK METER + RANGE TEST: the phone can read the signal strength of the drone's own Wi-Fi
// access point while it is connected to it (ACCESS_WIFI_STATE is already in the manifest).
// The RANGE TEST is a ritual in the AXIS TEST family: fly out, watch the meter, and the weakest
// reading of the run is the edge of the world that day, on that ground.
// ---------------------------------------------------------------------------

object LinkMeter {

    /** RSSI of the currently connected Wi-Fi network in dBm, or null when it cannot be read. */
    fun rssiDbm(context: Context): Int? = try {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        wm?.connectionInfo?.rssi?.takeIf { it != -127 }
    } catch (_: Exception) {
        null
    }

    fun qualityLabel(dbm: Int?): String = when {
        dbm == null -> "LINK — no reading"
        dbm >= -55 -> "LINK STRONG · $dbm dBm"
        dbm >= -67 -> "LINK GOOD · $dbm dBm"
        dbm >= -75 -> "LINK THIN · $dbm dBm"
        else -> "LINK EDGE · $dbm dBm"
    }
}
