package com.aztlan.antigravity.data.nav

import android.content.Context
import android.net.wifi.WifiManager
import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.routes.RouteDiscProfiles
import com.aztlan.antigravity.data.vision.agent.PhoneEye
import com.aztlan.antigravity.data.vision.agent.VisualTether
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

data class TwinState(
    val active: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val sigmaM: Double = 0.0,
    val headingDeg: Double = 0.0,
    val phoneHeadingDeg: Double? = null,
    val phoneHeadingAgeMs: Long = Long.MAX_VALUE,
    /** Fleet 0.1.28 wiring: how many look-back corrections have landed this flight, and whether one is fresh. */
    val visionCorrections: Int = 0,
    val visionLive: Boolean = false,
    /** Fleet 0.1.29 wind layer: the learned wind (the drone is the anemometer) and the forecast briefing. */
    val windSpeedMps: Double = 0.0,
    val windFromDeg: Double = 0.0,
    val windSamples: Int = 0,
    val forecastNote: String = "",
    val distFromStartM: Double = 0.0,
    val breach: Boolean = false,
    val note: String = "Pin: it starts at takeoff, from your phone's GPS."
)

/**
 * The shadow twin, kept honest: a dead-reckoned PIN for a drone that has no GPS, drawn on the map with an
 * uncertainty ring. It starts at the pilot's GPS at takeoff with the drone's nose pointing NORTH (the start
 * procedure), then integrates what the drone reports (Tello speed + yaw) or what the sticks command (LH-X / KY).
 * Ticked about 4 times a second from the dashboard. It WARNS when the pin, plus its uncertainty, leaves the
 * planned circle. It does not fly the drone (auto-hold needs a logged test flight first).
 *
 * UNVERIFIED until a real flight is logged (see twin_log.csv in the app's files folder):
 *   - Tello speedX/speedY units (assumed cm/s) and frame (assumed the drone's own body frame, X forward, Y right);
 *   - the speed and turn-rate gains for the stick lanes below.
 * These are plain fields so the log can tune them without touching the maths.
 */
object DroneTwin {
    /** Smallest signed change between wrapped compass/yaw readings, in degrees. */
    internal fun shortestYawDelta(previousDeg: Int, currentDeg: Int): Int =
        ((currentDeg - previousDeg + 540) % 360) - 180

    // ---- tuning (all guesses until a flight log says otherwise) ----
    @Volatile var noseHeadingDeg = 0.0            // start procedure: drone nose points north
    @Volatile var telloGain = 1.0                 // multiplies the reported speed
    @Volatile var telloForwardSign = 1.0
    @Volatile var telloRightSign = 1.0
    @Volatile var telloSpeedIsBodyFrame = true    // false = speeds are in the takeoff frame (nose-at-start axes)
    @Volatile var stickSpeedMps = 1.0             // full forward stick, metres per second
    @Volatile var stickYawRateDegPerS = 90.0      // full yaw stick, degrees per second
    private const val STICK_DRIFT_FRACTION = 0.30 // stick lanes are far less certain than Tello's own speed
    private const val HELD_STICK_MAX_AGE_MS = 600L
    private const val GPS_MAX_AGE_MS = 15_000L
    private const val HEADING_MAX_AGE_MS = 2_000L

    private val engine = DeadReckoner()
    private val _state = MutableStateFlow(TwinState())
    val state: StateFlow<TwinState> = _state.asStateFlow()

    @Volatile private var gpsLat = 0.0
    @Volatile private var gpsLon = 0.0
    @Volatile private var gpsAcc = 10.0
    @Volatile private var gpsAtMs = 0L

    @Volatile private var stLr = 0
    @Volatile private var stFb = 0
    @Volatile private var stUd = 0
    @Volatile private var stYw = 0
    @Volatile private var stHeld = false
    @Volatile private var stAtMs = 0L

    private var lastTickMs = 0L
    private var wasAirborne = false
    private var yawAtStart = 0
    private var lastTelloYaw = 0
    private var unwrappedTelloYaw = 0.0
    private var stickHeading = 0.0
    private var lastPublishMs = 0L
    private var lastLogMs = 0L
    private var logFile: File? = null

    // ---- Fleet 0.1.28 wiring: the look-back correction (phone eye -> twin) ----
    private val eyeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastCorrectionSightingMs = 0L
    private var lastCorrectionAtMs = 0L
    private var corrections = 0
    /** Range calibration: solved by [calibrateRange], survives pin restarts (it is a camera/drone property). */
    @Volatile var rangeSizeScale = 1.0

    // ---- Fleet 0.1.29 wind layer: learned from this flight's corrections ----
    private val wind = WindEstimator()
    private var flightStartMs = 0L
    /** Phone camera horizontal field of view for the look-back geometry (TwinVision). */
    @Volatile var hFovDeg = TwinVision.DEFAULT_H_FOV_DEG

    // ---- Drawn track layer: the line, written down ----
    // The estimate lives in this object's head and dies with the process;
    // the drawn line is the same history laid on disk (DrawnTrackStore), so
    // she wakes with it already drawn and the reckoning has a base to be
    // checked against. Keyed by drone: one line for the solo pilot, one
    // coloured string per bird in fleet mode.
    private var trackStore: DrawnTrackStore? = null
    /** App context from [attach], kept so [aircraftId] can read the Wi-Fi the phone is joined to. */
    @Volatile private var appContext: Context? = null

    /**
     * The drawn-track key for the aircraft this twin shadows: family + the
     * aircraft's own id (see [aircraftId]), so two birds of one family draw
     * two lines in two colours — one string per DRONE, not per family.
     * When no id can be read, the family alone is the key: the line still
     * draws, it just cannot tell same-family aircraft apart.
     */
    private fun trackKey(): String =
        DrawnTrackStore.keyFor(ActiveDrone.family().name, aircraftId())

    /**
     * The connected aircraft's own id: the BSSID (MAC) of the drone access
     * point the phone is currently joined to, read off the same WifiInfo
     * the range test reads RSSI from (RouteDisc.LinkMeter). Per-aircraft —
     * every drone's AP has its own MAC — and stable: an SSID can be
     * renamed on some drones, the MAC cannot. Null when it cannot be
     * read; the read must never crash or block the twin, so every failure
     * along the way is simply null and the key falls back to the family.
     */
    private fun aircraftId(): String? {
        val ctx = appContext ?: return null
        return try {
            val wm = ctx.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            @Suppress("DEPRECATION") val info = wm.connectionInfo ?: return null
            info.bssid
        } catch (_: Exception) {
            null
        }
    }

    fun attach(context: Context) {
        appContext = context.applicationContext
        if (logFile == null) logFile = File(context.applicationContext.filesDir, "twin_log.csv")
        if (trackStore == null) {
            val store = DrawnTrackStore(context.applicationContext.filesDir)
            trackStore = store
            // The wake: pull the connected drone's line off disk NOW, so a
            // process death mid-flight does not erase where she has been.
            if (ActiveDrone.family().name != "NONE") store.track(trackKey())
        }
        PhoneHeadingTracker.start(context.applicationContext)
    }

    /** Every GPS fix from the phone (the map screen forwards them). */
    fun noteGps(lat: Double, lon: Double, accuracyM: Float) {
        gpsLat = lat; gpsLon = lon; gpsAcc = if (accuracyM > 0f) accuracyM.toDouble() else 10.0; gpsAtMs = System.currentTimeMillis()
        PhoneHeadingTracker.updateDeclination(lat, lon)
        WindService.maybeFetch(lat, lon)
    }

    /** What the sticks last commanded on the LH-X / KY lanes (the lane managers call this). */
    fun noteSticks(leftRight: Int, forwardBack: Int, upDown: Int, yaw: Int, held: Boolean) {
        stLr = leftRight; stFb = forwardBack; stUd = upDown; stYw = yaw; stHeld = held; stAtMs = System.currentTimeMillis()
    }

    private fun gpsFresh(now: Long) = gpsAtMs > 0L && now - gpsAtMs < GPS_MAX_AGE_MS

    /** "Set the start here": restart the pin at the phone's GPS now (drone assumed beside you, nose north). */
    fun restart(): String {
        val now = System.currentTimeMillis()
        engine.reset()
        stickHeading = noseHeadingDeg
        yawAtStart = DroneHub.tello.state.value.yaw
        lastTelloYaw = yawAtStart
        unwrappedTelloYaw = 0.0
        corrections = 0; lastCorrectionSightingMs = 0L; lastCorrectionAtMs = 0L
        wind.reset(); flightStartMs = 0L
        if (!gpsFresh(now)) {
            publish(force = true, note = "Pin: no GPS fix yet. Open the MAP, wait for the fix, then say set the start again.")
            return "I have no GPS fix yet. Open the map and let it find you, then ask me again."
        }
        engine.start(gpsLat, gpsLon, gpsAcc)
        trackStore?.beginTrack(trackKey()) // a new pin starts a new line
        publish(force = true, note = startNote())
        return "Pin restarted at your GPS, give or take ${gpsAcc.toInt()} metres. Drone nose should point north."
    }

    private fun startNote() = "Pin started at your GPS (±${gpsAcc.toInt()} m), drone nose assumed NORTH."

    fun tick(nowMs: Long = System.currentTimeMillis()) {
        val dtS = if (lastTickMs == 0L) 0.0 else (nowMs - lastTickMs) / 1000.0
        lastTickMs = nowMs
        val fam = ActiveDrone.family()
        if (fam.name == "NONE") { wasAirborne = false; return }

        val tello = DroneHub.tello.state.value
        val wu = DroneHub.wifiUav.state.value
        val ky = DroneHub.ky.state.value
        val lane = when {
            tello.connected -> 0
            wu.connected -> 1
            ky.connected -> 2
            else -> return
        }
        val airborne = when (lane) { 0 -> tello.inAir; 1 -> wu.flying; else -> ky.flying }
        val takeoffEdge = airborne && !wasAirborne

        if (!engine.started) {
            if (takeoffEdge) {
                if (gpsFresh(nowMs)) {
                    engine.start(gpsLat, gpsLon, gpsAcc)
                    stickHeading = noseHeadingDeg
                    yawAtStart = tello.yaw
                    lastTelloYaw = tello.yaw
                    unwrappedTelloYaw = 0.0
                    wind.reset(); flightStartMs = nowMs
                    trackStore?.beginTrack(trackKey()) // a new pin starts a new line
                    publish(force = true, note = startNote())
                } else {
                    publish(force = true, note = "Pin: no GPS fix at takeoff, so no pin this flight. Open the MAP before takeoff.")
                }
            } else if (!airborne) {
                publish(note = "Pin: ready. It starts at takeoff from your GPS, nose north.")
            }
            wasAirborne = airborne
            return
        }

        // Fleet 0.1.28 wiring: while she is up, the phone eye watches for her
        // (machine-only feed, per the owner's rule) and every fresh sighting
        // corrects this pin. No sighting = no correction = the ring keeps
        // growing, honestly.
        if (airborne) {
            PhoneEye.start(eyeScope)
            tryVisionCorrection(nowMs)
        }

        if (dtS > 0.0) {
            if (dtS > DeadReckoner.MAX_STEP_S) engine.noteUnknownGap(dtS)
            else if (airborne) {
                if (lane == 0) {
                    val f = tello.speedX * 0.01 * telloGain * telloForwardSign
                    val r = tello.speedY * 0.01 * telloGain * telloRightSign
                    val yawStep = shortestYawDelta(lastTelloYaw, tello.yaw)
                    unwrappedTelloYaw += yawStep
                    lastTelloYaw = tello.yaw
                    val heading = if (telloSpeedIsBodyFrame) noseHeadingDeg + unwrappedTelloYaw else noseHeadingDeg
                    engine.stepBody(dtS, f, r, heading)
                } else {
                    val stale = stHeld && nowMs - stAtMs > HELD_STICK_MAX_AGE_MS
                    val lr = if (stale) 0 else stLr
                    val fb = if (stale) 0 else stFb
                    val yw = if (stale) 0 else stYw
                    stickHeading = DeadReckoner.normDeg(stickHeading + yw / 100.0 * stickYawRateDegPerS * dtS)
                    var fbMps = fb / 100.0 * stickSpeedMps
                    var lrMps = lr / 100.0 * stickSpeedMps
                    // Wind layer (0.1.29): the stick lanes integrate COMMANDED
                    // motion, so the learned wind is added here — the air moves
                    // her whether the sticks say so or not. (The Tello lane
                    // above integrates REPORTED ground speed: wind is already
                    // inside it, so nothing is added there.)
                    if (wind.samples > 0) {
                        val hRad = Math.toRadians(stickHeading)
                        fbMps += wind.northMps * kotlin.math.cos(hRad) + wind.eastMps * kotlin.math.sin(hRad)
                        lrMps += -wind.northMps * kotlin.math.sin(hRad) + wind.eastMps * kotlin.math.cos(hRad)
                    }
                    engine.stepBody(dtS, fbMps, lrMps, stickHeading, STICK_DRIFT_FRACTION)
                }
            }
        }
        if (airborne && nowMs - lastLogMs >= 1000L) { lastLogMs = nowMs; appendLog(nowMs, lane, tello, airborne) }
        // Drawn track: every estimate tick lays the current pin onto the
        // line (the store itself skips points too close to the last drawn
        // point to count as new line).
        if (airborne) drawTrackPoint(nowMs)
        wasAirborne = airborne
        publish(note = null)
    }

    /** One estimate tick onto the drawn line, in the twin's own frame. */
    private fun drawTrackPoint(nowMs: Long) {
        val store = trackStore ?: return
        val heading = if (ActiveDrone.family().name == "TELLO") {
            DeadReckoner.normDeg(noseHeadingDeg + unwrappedTelloYaw)
        } else {
            DeadReckoner.normDeg(stickHeading)
        }
        store.append(trackKey(), TrackPoint(nowMs, engine.lat, engine.lon, heading))
    }

    private fun appendLog(nowMs: Long, lane: Int, tello: com.aztlan.antigravity.data.tello.TelloState, airborne: Boolean) {
        val f = logFile ?: return
        try {
            if (!f.exists()) f.writeText("t_ms,lane,lat,lon,sigma_m,dist_m,tello_vx,tello_vy,tello_yaw,tello_h_cm,st_lr,st_fb,st_yw,airborne\n")
            f.appendText("$nowMs,$lane,${engine.lat},${engine.lon},${"%.2f".format(engine.sigmaM)},${"%.2f".format(engine.distanceFromStartM())}," +
                "${tello.speedX},${tello.speedY},${tello.yaw},${tello.heightCm},$stLr,$stFb,$stYw,$airborne\n")
        } catch (_: Exception) { /* logging must never break flight */ }
    }

    private fun publish(force: Boolean = false, note: String? = null) {
        val now = System.currentTimeMillis()
        val old = _state.value
        val fam = ActiveDrone.family()
        val fence = RouteDiscProfiles.of(fam)?.signalRadiusM ?: 0.0
        val dist = if (engine.started) engine.distanceFromStartM() else 0.0
        val breach = engine.started && fence > 0.0 && dist + engine.sigmaM > fence
        val text = note ?: if (engine.started) {
            "Pin ±${engine.sigmaM.toInt()} m, ${dist.toInt()} m from start" + if (breach) ". Outside the planned circle." else "."
        } else old.note
        val moved = hypot((engine.lat - old.lat) * DeadReckoner.M_PER_DEG_LAT, (engine.lon - old.lon) * DeadReckoner.M_PER_DEG_LAT)
        val changed = engine.started != old.active || breach != old.breach || moved > 0.3 ||
            abs(engine.sigmaM - old.sigmaM) > 0.3 || text != old.note
        if (!force && (!changed || now - lastPublishMs < 400L)) return
        lastPublishMs = now
        _state.value = TwinState(
            active = engine.started, lat = engine.lat, lon = engine.lon, sigmaM = engine.sigmaM,
            headingDeg = if (fam.name == "TELLO") DeadReckoner.normDeg(noseHeadingDeg + unwrappedTelloYaw) else DeadReckoner.normDeg(stickHeading),
            phoneHeadingDeg = PhoneHeadingTracker.heading.value?.trueNorthDeg,
            phoneHeadingAgeMs = PhoneHeadingTracker.heading.value?.let { now - it.timestampMs } ?: Long.MAX_VALUE,
            visionCorrections = corrections,
            visionLive = corrections > 0 && now - lastCorrectionAtMs <= 3_000L,
            windSpeedMps = wind.speedMps(),
            windFromDeg = wind.fromDeg(),
            windSamples = wind.samples,
            forecastNote = WindService.brief(),
            distFromStartM = dist, breach = breach, note = text
        )
    }

    /**
     * Fleet 0.1.28 wiring — the look-back, connected at last: one fresh
     * phone-eye sighting of the drone becomes one bearing correction (and a
     * range correction when the speck is big enough to range) against the
     * phone's current GPS. Every gate is a silence, not a guess: no fresh
     * sighting, no fresh GPS, no fresh compass, or a compass the OS calls
     * unreliable — and the pin simply keeps dead reckoning.
     */
    private fun tryVisionCorrection(now: Long) {
        val s = VisualTether.phoneSighting() ?: return
        if (s.atMs <= lastCorrectionSightingMs) return
        if (!gpsFresh(now)) return
        val h = PhoneHeadingTracker.heading.value ?: return
        if (now - h.timestampMs > HEADING_MAX_AGE_MS) return
        val obs = TwinVision.observe(
            phoneHeadingDeg = h.trueNorthDeg,
            headingAccuracy = h.accuracy,
            errX = s.errX,
            sizeRatio = s.sizeRatio,
            droneSizeM = TwinVision.defaultDroneSizeM(ActiveDrone.family().name),
            hFovDeg = hFovDeg,
            sizeScale = rangeSizeScale
        ) ?: return
        lastCorrectionSightingMs = s.atMs
        val beforeLat = engine.lat; val beforeLon = engine.lon
        engine.correctBearing(gpsLat, gpsLon, obs.bearingDeg, obs.bearingSigmaDeg)
        if (obs.rangeM != null && obs.rangeSigmaM != null) {
            engine.correctRange(gpsLat, gpsLon, obs.rangeM, obs.rangeSigmaM)
        }
        corrections++
        // Wind layer (0.1.29): however far this correction just moved the
        // pin, over the time since the last one, is motion the model did not
        // command or report — at drone scale, that is the wind confessing.
        val moved = DeadReckoner.vectorM(beforeLat, beforeLon, engine.lat, engine.lon)
        val sinceMs = now - (if (lastCorrectionAtMs > 0L) lastCorrectionAtMs else flightStartMs)
        if (kotlin.math.hypot(moved.first, moved.second) > 0.3 && sinceMs > 0L) {
            wind.noteCorrection(moved.first, moved.second, sinceMs / 1000.0, now)
        }
        lastCorrectionAtMs = now
    }

    /**
     * "Calibrate the twin at 3 metres": the pilot holds the drone at a known
     * distance with the phone eye on her; solve the range size scale once so
     * every later sighting ranges true. Returns the line to speak.
     */
    fun calibrateRange(knownM: Double): String {
        val s = VisualTether.phoneSighting()
            ?: return "I can't calibrate: the phone eye is not holding the drone. Point the phone camera at her first."
        val scale = TwinVision.solveSizeScale(
            knownM, s.sizeRatio,
            TwinVision.defaultDroneSizeM(ActiveDrone.family().name), hFovDeg
        ) ?: return "I can't calibrate from a speck that small. Bring her closer and try again."
        rangeSizeScale = scale
        return "Twin range calibrated at ${knownM.toInt()} metres. Every look-back ranges true now."
    }

    /** A snapshot of the pin for the flight controller (TwinPilot). Null until the pin is running. */
    data class PinFix(
        val lat: Double, val lon: Double, val sigmaM: Double, val headingDeg: Double,
        val startLat: Double, val startLon: Double, val updatedAtMs: Long
    )

    fun pinFix(): PinFix? {
        if (!engine.started) return null
        val heading = if (ActiveDrone.family().name == "TELLO") {
            DeadReckoner.normDeg(noseHeadingDeg + unwrappedTelloYaw)
        } else {
            DeadReckoner.normDeg(stickHeading)
        }
        return PinFix(
            lat = engine.lat, lon = engine.lon, sigmaM = engine.sigmaM, headingDeg = heading,
            startLat = engine.startLat, startLon = engine.startLon, updatedAtMs = lastTickMs
        )
    }

    /** Fleet 0.1.29: the learned wind, for TwinPilot's gate and lean. */
    data class WindFix(
        val northMps: Double, val eastMps: Double, val speedMps: Double,
        val fromDeg: Double, val samples: Int, val fresh: Boolean
    )

    fun windFix(): WindFix = WindFix(
        northMps = wind.northMps, eastMps = wind.eastMps,
        speedMps = wind.speedMps(), fromDeg = wind.fromDeg(),
        samples = wind.samples, fresh = wind.isFresh(System.currentTimeMillis())
    )

    /** The forecast briefing line ("" when there is no fresh forecast). */
    fun forecastBrief(): String = WindService.brief()

    /** A snapshot of the drawn line's newest end, for the flight controller (TwinPilot) and the correction path. Null until a line exists. */
    data class TrackFix(
        val lat: Double, val lon: Double,
        /** Heading ALONG the line at its newest end — the direction the line itself is travelling — degrees clockwise from north. */
        val headingDeg: Double,
        /** This drone's colour on the string layer (hex string, stable per drone). */
        val colorHex: String,
        val points: Int, val updatedAtMs: Long
    )

    fun trackFix(): TrackFix? {
        val store = trackStore ?: return null
        val key = trackKey()
        val line = store.track(key)
        val last = line.lastOrNull() ?: return null
        return TrackFix(
            lat = last.lat, lon = last.lon,
            headingDeg = DrawnTrackStore.lineHeadingDeg(line) ?: last.headingDeg,
            colorHex = store.colorFor(key),
            points = line.size, updatedAtMs = last.atMs
        )
    }

    /**
     * Cross-track deviation: how far the current pin sits off its own drawn
     * line, in metres — the reckoning checked against its written base.
     * Null when there is no pin or no line to measure against. Local only:
     * no network, no API.
     */
    fun crossTrackM(): Double? {
        if (!engine.started) return null
        val store = trackStore ?: return null
        return store.deviationM(trackKey(), engine.lat, engine.lon)
    }

    /** The drawn-track store itself (one line per drone key) — fleet code reads other drones' lines here. Null until [attach]. */
    fun drawnTracks(): DrawnTrackStore? = trackStore
}
