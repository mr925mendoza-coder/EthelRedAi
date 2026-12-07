package com.aztlan.antigravity.data.nav

import com.aztlan.antigravity.data.DroneHub
import com.aztlan.antigravity.data.drone.ActiveDrone
import com.aztlan.antigravity.data.drone.DroneFamily
import com.aztlan.antigravity.data.follow.FollowMe
import com.aztlan.antigravity.data.mission.MissionExecutor
import com.aztlan.antigravity.data.mission.MissionLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Fleet 0.1.28 (wiring pass) — flying FROM the shadow twin. The closed loop
 * Mar ordered: the lookers establish where she is, the twin holds her shadow,
 * and this controller steers the real drone by the shadow — so she can be
 * flown by her estimate even with the phone in the pilot's pocket.
 *
 * The discipline, in the owner's own terms and enforced in code:
 *  - PILOT-ARMED ONLY. Nothing here moves until the pilot says "hold the
 *    pin" or "return on the pin". It is fly-by-wire with the pilot in the
 *    cockpit, never an autonomous launch.
 *  - THE REFUSAL GATE IS THE FEATURE. Arming and every loop tick re-check
 *    TwinControl.refusal(): pin running, drone airborne, pin fresh, and the
 *    uncertainty ring inside the limit. Fail any one and the controller
 *    lets go of the sticks and SAYS why. It never flies on a stale shadow
 *    or a wide doubt.
 *  - SHE YIELDS. A running mission, Follow Me, a family/link change, the
 *    battery floor, landing, the run limit, or the pilot's own stop /
 *    hover / emergency words (the dashboard releases her on those paths)
 *    all end a pin flight instantly, sticks zeroed first.
 *  - THE TWIN EATS WHAT THIS SENDS. On the stick lanes the twin integrates
 *    commanded sticks, and the look-back correction keeps that honest —
 *    the loop is closed through the estimator, not around it.
 *
 * Modes (v1): HOLD — stay where the pin says she is, fighting drift back to
 * the arming point. RETURN — fly the pin back to its start point (the
 * takeoff GPS), then hold there. Yaw is held; nothing vertical is commanded.
 * The maths is TwinControl (pure, unit-tested); this file is the loop, the
 * gates and the stick door — the same door FollowMe writes through.
 */
object TwinPilot {

    enum class Mode { HOLD, RETURN }

    /** Widest doubt (metres) the pilot may ARM on. */
    const val MAX_SIGMA_ARM_M = 6.0
    /** Widest doubt tolerated mid-flight before she lets go. */
    const val MAX_SIGMA_FLY_M = 8.0
    /** Fleet 0.1.29: measured wind (m/s) stronger than this and the pin lets go — truth beats forecast. */
    const val MAX_WIND_FLY_MPS = 5.0
    /** Position sticks + wind lean together never exceed this. */
    const val MAX_TOTAL_STICK = 50
    /** One pin flight never runs longer than this. */
    const val MAX_RUN_S = 90
    private const val LOOP_MS = 200L

    @Volatile var armed: Boolean = false; private set
    @Volatile var mode: Mode? = null; private set
    /** Why she last let go (or refused), in words, for chat/voice. */
    @Volatile var lastRelease: String? = null; private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var family = DroneFamily.NONE
    private var targetLat = 0.0
    private var targetLon = 0.0
    private var startedAtMs = 0L

    fun isActive(): Boolean = armed

    // ------------------------------------------------------------------ commands

    /**
     * Voice/chat commands, in the dashboard's handler style (FollowMe's
     * pattern). Returns the line to speak, or null when the text is not ours.
     */
    fun handleCommand(text: String): String? {
        val t = text.lowercase()

        // "calibrate the twin at 3 metres / 10 feet" — the range calibration.
        val cal = Regex("""calibrate (the )?(twin|range)( at)?\s+(\d+(?:\.\d+)?)\s*(m\b|metres?|meters?|ft\b|feet)""")
            .find(t)
        if (cal != null) {
            var d = cal.groupValues[4].toDouble()
            if (cal.groupValues[5].startsWith("f")) d *= 0.3048
            return DroneTwin.calibrateRange(d)
        }

        if (Regex("""\b(stop|release|drop|kill)( the)? pin\b|\bpin (off|stop)\b""").containsMatchIn(t)) {
            return if (armed) { release("Pilot stopped the pin flight"); "Pin flight stopped. She is yours." }
                   else "No pin flight is running."
        }
        if (Regex("""\b(hold|keep)( the| on)? pin\b|\bpin hold\b""").containsMatchIn(t)) {
            return arm(Mode.HOLD)
        }
        if (Regex("""\b(return|come back|bring her back|fly back|go back)\b[^.]*\bpin\b|\bpin\b[^.]*\b(return|home)\b|\breturn on the pin\b""").containsMatchIn(t)) {
            return arm(Mode.RETURN)
        }
        return null
    }

    // ------------------------------------------------------------------ arming and the loop

    private fun arm(m: Mode): String {
        if (armed) return "The pin is already flying her (${mode?.name}). Say stop pin first."
        if (MissionExecutor.isRunning()) return "I won't fly the pin: a mission is running."
        if (FollowMe.isActive()) return "I won't fly the pin: Follow Me has her."
        val fam = ActiveDrone.family()
        if (fam == DroneFamily.NONE) return "I won't fly the pin: no drone is connected."
        val fix = DroneTwin.pinFix()
        val airborne = laneAirborne()
        val age = if (fix != null) System.currentTimeMillis() - fix.updatedAtMs else Long.MAX_VALUE
        val refusal = TwinControl.refusal(
            pinActive = fix != null,
            airborne = airborne,
            pinAgeMs = age,
            sigmaM = fix?.sigmaM ?: Double.MAX_VALUE,
            maxSigmaM = MAX_SIGMA_ARM_M
        ) ?: laneRefusal(fam)
        if (refusal != null) return "I won't fly the pin: $refusal."

        fix!!
        family = fam
        targetLat = if (m == Mode.RETURN) fix.startLat else fix.lat
        targetLon = if (m == Mode.RETURN) fix.startLon else fix.lon
        mode = m
        armed = true
        startedAtMs = System.currentTimeMillis()
        job = scope.launch { loop() }
        val go = if (m == Mode.HOLD) {
            "Flying on the pin: holding her where the shadow says she is. Doubt is plus-or-minus ${fix.sigmaM.toInt()} metres. Say stop pin any time."
        } else {
            "Flying on the pin: bringing her back to the start shadow. Doubt is plus-or-minus ${fix.sigmaM.toInt()} metres. Say stop pin any time."
        }
        // Wind layer (0.1.29): a no-go FORECAST is spoken as a warning, not a
        // refusal — the pilot decides before takeoff. The MEASURED wind in
        // the gate below is the one that can let go mid-flight.
        val warn = WindService.noGo()?.let {
            " Wind warning: gusts ${it.gustKmh.toInt()} kilometres an hour — the forecast calls that a no-go for a drone this light. Your call, commander."
        } ?: ""
        return go + warn
    }

    /** Let go: sticks zeroed FIRST, then the state, then the words. */
    fun release(reason: String) {
        if (!armed) { lastRelease = reason; return }
        raw(0, 0, 0, 0)
        armed = false
        mode = null
        lastRelease = reason
        job?.cancel(); job = null
    }

    private suspend fun loop() {
        while (armed) {
            val why = gate()
            if (why != null) { release("Pin flight let go: $why"); break }
            val fix = DroneTwin.pinFix()
            if (fix == null) { release("Pin flight let go: the pin stopped"); break }
            val s = TwinControl.sticksTo(fix.lat, fix.lon, targetLat, targetLon, fix.headingDeg)
            // Wind layer (0.1.29): lean into the measured wind on top of the
            // position sticks, so she is not carried while she corrects.
            val wf = DroneTwin.windFix()
            val lean = if (wf.fresh) TwinControl.windLeanSticks(wf.northMps, wf.eastMps, fix.headingDeg)
                       else TwinControl.Sticks.ZERO
            raw(
                (s.lr + lean.lr).coerceIn(-MAX_TOTAL_STICK, MAX_TOTAL_STICK),
                (s.fb + lean.fb).coerceIn(-MAX_TOTAL_STICK, MAX_TOTAL_STICK),
                0, 0
            )
            if (!currentCoroutineActive()) break
            delay(LOOP_MS)
        }
    }

    private suspend fun currentCoroutineActive(): Boolean =
        kotlinx.coroutines.currentCoroutineContext().isActive

    /** Every-tick gates. A returned string is a let-go reason, spoken by the caller path. */
    private fun gate(): String? {
        if (MissionExecutor.isRunning()) return "a mission took her"
        if (FollowMe.isActive()) return "Follow Me took her"
        if (ActiveDrone.family() != family) return "the drone link changed"
        val elapsedS = (System.currentTimeMillis() - startedAtMs) / 1000
        if (elapsedS > MAX_RUN_S) return "the $MAX_RUN_S second pin-flight limit"
        val fix = DroneTwin.pinFix()
        val age = if (fix != null) System.currentTimeMillis() - fix.updatedAtMs else Long.MAX_VALUE
        val base = TwinControl.refusal(
            pinActive = fix != null,
            airborne = laneAirborne(),
            pinAgeMs = age,
            sigmaM = fix?.sigmaM ?: Double.MAX_VALUE,
            maxSigmaM = MAX_SIGMA_FLY_M
        ) ?: laneRefusal(family)
        if (base != null) return base
        // Wind layer (0.1.29): the MEASURED wind is a hard gate. When the air
        // is moving faster than this controller can honestly hold against,
        // she lets go and says so — the lesson of the first windy takeoff.
        val wf = DroneTwin.windFix()
        if (wf.fresh && wf.speedMps > MAX_WIND_FLY_MPS) {
            return "the measured wind is ${"%.1f".format(wf.speedMps)} metres a second — stronger than the pin can hold"
        }
        // Fleet 0.1.31: the pilot's grab wins. MANUAL floor on the lane means
        // his thumbs are on the sticks — the pin pilot lets go, out loud.
        // (This also closes the 0.1.28 known limit: manual grabs on the
        // LH-X / KY lanes are now visible to the pin pilot via the floor.)
        val pilotFloor = when (family) {
            DroneFamily.LHX70 -> when {
                DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.state.value.failsafeFloor
                DroneHub.ky.state.value.connected -> DroneHub.ky.state.value.failsafeFloor
                else -> ""
            }
            DroneFamily.TELLO, DroneFamily.NONE -> ""
        }
        if (pilotFloor == "MANUAL") return "you have the sticks, commander — the pin pilot let go"
        return null
    }

    private fun laneAirborne(): Boolean {
        val tello = DroneHub.tello.state.value
        val wu = DroneHub.wifiUav.state.value
        val ky = DroneHub.ky.state.value
        return when {
            tello.connected -> tello.inAir
            wu.connected -> wu.flying
            ky.connected -> ky.flying
            else -> false
        }
    }

    /** Per-lane health beyond airborne (FollowMe's gate discipline). */
    private fun laneRefusal(fam: DroneFamily): String? = when (fam) {
        DroneFamily.TELLO -> {
            val s = DroneHub.tello.state.value
            when {
                !s.telemetryHealthy -> "Tello telemetry went stale"
                s.batteryPercent in 0 until MissionLimits.MIN_BATTERY_FLOOR -> "the battery is under the floor"
                else -> null
            }
        }
        DroneFamily.LHX70 -> {
            val wu = DroneHub.wifiUav.state.value
            val ky = DroneHub.ky.state.value
            if (!wu.connected && !ky.connected) "the drone link was lost" else null
        }
        DroneFamily.NONE -> "no drone is connected"
    }

    /** The same stick door FollowMe writes through, per connected lane. */
    private fun raw(lr: Int, fb: Int, ud: Int, yaw: Int) {
        when {
            DroneHub.tello.state.value.connected -> DroneHub.tello.setSticks(lr, fb, ud, yaw)
            // Fleet 0.1.30: expiring agent sticks on the streaming lanes (this loop refreshes at 200 ms).
            DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.setSticksAgent(lr, fb, ud, yaw)
            DroneHub.ky.state.value.connected -> DroneHub.ky.setSticksAgent(lr, fb, ud, yaw)
        }
    }
}
