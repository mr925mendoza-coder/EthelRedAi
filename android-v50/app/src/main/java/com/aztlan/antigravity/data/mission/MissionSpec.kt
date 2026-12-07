package com.aztlan.antigravity.data.mission

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Mission proposals from the AI Corp flight department (Mission Planner -> Flight Safety Reviewer).
 *
 * NOTHING in this file flies anything. A proposal is just JSON; [MissionParser] turns it into a
 * [MissionPlan] only after ETHELREDAI's OWN limits have been applied. The pilot still has to tap
 * CONFIRM, and [MissionExecutor] re-checks the live drone before and during every step.
 *
 * JSON shape (matches InternalDepartment.MISSION_SPEC in the AI Corp patch):
 * {"mission":"name","steps":[{"action":"TAKEOFF|MOVE|LOOK|HOVER|LAND",
 *   "params":{"direction":"forward|back|left|right|up|down","meters":1.0},"max_seconds":10}],
 *  "limits":{"max_altitude_m":3,"max_distance_m":10,"min_battery_percent":30},
 *  "abort_if":["link_lost","battery_low"]}
 */
enum class MissionAction { TAKEOFF, MOVE, LOOK, HOVER, LAND }
enum class MissionDirection { FORWARD, BACK, LEFT, RIGHT, UP, DOWN }

/** Hard ceilings that no proposal can raise. The proposal may only tighten them. */
object MissionLimits {
    const val MAX_STEPS = 20
    const val MAX_STEP_SECONDS = 15.0
    const val MAX_ALTITUDE_M = 3.0
    const val MAX_DISTANCE_M = 10.0
    /** A proposal can ask for a HIGHER battery floor, never a lower one. */
    const val MIN_BATTERY_FLOOR = 30
    const val MIN_DESCENT_ALTITUDE_M = 0.5
    val REQUIRED_ABORTS = setOf("link_lost", "battery_low")
}

/**
 * What the executor can honestly know and do on each drone family.
 *
 * Speeds are STARTING GUESSES, not measured values: a stick percentage is turned into a distance
 * only by (time x assumed speed). Calibrate props-off / tethered, then in an open field, and edit
 * these numbers. If a drone really moves FASTER than its assumed speed it will overshoot, so keep
 * the assumed speeds on the high side.
 */
data class DroneProfile(
    val label: String,
    val hasBattery: Boolean,
    val hasHeight: Boolean,
    val stickPercent: Int,
    val assumedHorizMps: Double,
    val assumedVertMps: Double,
    val takeoffAltM: Double,
    val maxAltitudeM: Double,
    val maxStepMeters: Double,
    val maxTotalSeconds: Double,
    val settleSeconds: Double
) {
    companion object {
        /** Tello reports battery, height and speed, so it can be watched during the flight. */
        val TELLO = DroneProfile("Tello", true, true, 30, 1.2, 0.8, 1.0, 3.0, 3.0, 120.0, 3.0)
        /** KY UFO and LH-X (WiFi UAV) are open loop: no battery, no height, no acknowledgements. */
        val KY = DroneProfile("KY UFO", false, false, 25, 1.2, 0.8, 1.0, 2.0, 2.0, 60.0, 3.0)
        val WIFI_UAV = DroneProfile("LH-X / WiFi UAV", false, false, 25, 1.2, 0.8, 1.0, 2.0, 2.0, 60.0, 3.0)
    }
}

data class MissionStep(
    val action: MissionAction,
    val direction: MissionDirection? = null,
    val meters: Double = 0.0,
    /** How long the executor runs this step. It never runs longer than this. */
    val seconds: Double = 0.0
) {
    fun describe(): String = when (action) {
        MissionAction.MOVE -> "MOVE ${direction?.name?.lowercase()} %.1f m (%.1f s)".format(meters, seconds)
        MissionAction.HOVER -> "HOVER %.1f s".format(seconds)
        MissionAction.LOOK -> "LOOK (hover, one camera still)"
        MissionAction.TAKEOFF -> "TAKEOFF"
        MissionAction.LAND -> "LAND"
    }
}

data class MissionPlan(
    val name: String,
    val steps: List<MissionStep>,
    val maxAltitudeM: Double,
    val maxDistanceM: Double,
    val minBatteryPercent: Int,
    val abortIf: Set<String>,
    val profile: DroneProfile,
    /** Everything ETHELREDAI changed or added to the proposal. Shown to the pilot. */
    val adjustments: List<String>
) {
    val estimatedSeconds: Double get() = steps.sumOf { it.seconds }

    fun summary(): String = buildString {
        appendLine("MISSION \"$name\" on ${profile.label}")
        steps.forEachIndexed { i, s -> appendLine("${i + 1}. ${s.describe()}") }
        appendLine("Limits: alt %.1f m, distance %.0f m, battery %d%%, about %.0f s".format(maxAltitudeM, maxDistanceM, minBatteryPercent, estimatedSeconds))
        if (!profile.hasBattery) appendLine("This drone reports no battery or height: limits are estimates. Watch it.")
        adjustments.forEach { appendLine("Adjusted: $it") }
    }.trimEnd()
}

sealed interface MissionParseResult {
    data class Accepted(val plan: MissionPlan) : MissionParseResult
    data class Rejected(val reasons: List<String>) : MissionParseResult
}

object MissionParser {

    /** True when the pilot's text is a mission proposal (explicit "mission:" prefix or JSON with steps). */
    fun looksLikeMission(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("mission:", ignoreCase = true) || (t.contains("\"steps\"") && t.contains("{"))
    }

    private fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start in 0 until end) text.substring(start, end + 1) else null
    }

    fun parse(text: String, profile: DroneProfile): MissionParseResult {
        val raw = extractJson(text) ?: return MissionParseResult.Rejected(listOf("No JSON mission found in the text."))
        val json = try { JSONObject(raw) } catch (e: Exception) {
            return MissionParseResult.Rejected(listOf("Mission JSON could not be read: ${e.message}"))
        }
        return validate(json, profile)
    }

    private fun direction(s: String?): MissionDirection? = when (s?.trim()?.lowercase()) {
        "forward", "forwards", "ahead" -> MissionDirection.FORWARD
        "back", "backward", "backwards" -> MissionDirection.BACK
        "left" -> MissionDirection.LEFT
        "right" -> MissionDirection.RIGHT
        "up" -> MissionDirection.UP
        "down" -> MissionDirection.DOWN
        else -> null
    }

    fun validate(json: JSONObject, profile: DroneProfile): MissionParseResult {
        val errors = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val name = json.optString("mission", "Untitled mission").ifBlank { "Untitled mission" }.take(60)

        val stepsJson: JSONArray = json.optJSONArray("steps")
            ?: return MissionParseResult.Rejected(listOf("The mission has no steps."))
        if (stepsJson.length() == 0) return MissionParseResult.Rejected(listOf("The mission has no steps."))
        if (stepsJson.length() > MissionLimits.MAX_STEPS) {
            return MissionParseResult.Rejected(listOf("Too many steps (${stepsJson.length()}); the limit is ${MissionLimits.MAX_STEPS}."))
        }

        // Limits: the proposal may only tighten ETHELREDAI's own ceilings.
        val limits = json.optJSONObject("limits")
        val reqAlt = limits?.optDouble("max_altitude_m", Double.NaN) ?: Double.NaN
        val reqDist = limits?.optDouble("max_distance_m", Double.NaN) ?: Double.NaN
        val reqBat = limits?.optDouble("min_battery_percent", Double.NaN) ?: Double.NaN
        val altCeiling = min(MissionLimits.MAX_ALTITUDE_M, profile.maxAltitudeM)
        var maxAlt = altCeiling
        if (!reqAlt.isNaN() && reqAlt > 0) maxAlt = min(altCeiling, reqAlt)
        if (!reqAlt.isNaN() && reqAlt > altCeiling) notes += "altitude limit capped at %.1f m (asked %.1f)".format(altCeiling, reqAlt)
        var maxDist = MissionLimits.MAX_DISTANCE_M
        if (!reqDist.isNaN() && reqDist > 0) maxDist = min(maxDist, reqDist)
        if (!reqDist.isNaN() && reqDist > MissionLimits.MAX_DISTANCE_M) notes += "distance limit capped at %.0f m (asked %.0f)".format(MissionLimits.MAX_DISTANCE_M, reqDist)
        var minBat = MissionLimits.MIN_BATTERY_FLOOR
        if (!reqBat.isNaN() && reqBat > minBat) minBat = min(95.0, reqBat).toInt()
        if (!reqBat.isNaN() && reqBat < MissionLimits.MIN_BATTERY_FLOOR) notes += "battery floor kept at ${MissionLimits.MIN_BATTERY_FLOOR}% (asked ${reqBat.toInt()}%)"

        val abort = mutableSetOf<String>()
        json.optJSONArray("abort_if")?.let { arr -> for (i in 0 until arr.length()) abort += arr.optString(i).lowercase() }
        for (req in MissionLimits.REQUIRED_ABORTS) if (abort.add(req)) notes += "added required abort condition $req"

        val steps = mutableListOf<MissionStep>()
        var tookOff = false
        var landed = false
        var altitude = 0.0
        var horizontal = 0.0
        val last = stepsJson.length() - 1

        for (i in 0..last) {
            val n = i + 1
            val s = stepsJson.optJSONObject(i)
            if (s == null) { errors += "Step $n is not an object."; continue }
            val action = try { MissionAction.valueOf(s.optString("action").trim().uppercase()) } catch (_: Exception) {
                errors += "Step $n has an unknown action \"${s.optString("action")}\"."; continue
            }
            if (landed) { errors += "Step $n comes after LAND."; continue }
            val rawMax = s.optDouble("max_seconds", 10.0)
            val maxSec = (if (rawMax.isNaN()) 10.0 else rawMax).coerceIn(1.0, MissionLimits.MAX_STEP_SECONDS)
            if (!rawMax.isNaN() && rawMax > MissionLimits.MAX_STEP_SECONDS) notes += "step $n time capped at ${MissionLimits.MAX_STEP_SECONDS.toInt()} s"
            val params = s.optJSONObject("params")

            when (action) {
                MissionAction.TAKEOFF -> {
                    if (i != 0) errors += "TAKEOFF must be the first step (step $n)."
                    else if (tookOff) errors += "More than one TAKEOFF."
                    tookOff = true
                    altitude = profile.takeoffAltM
                    steps += MissionStep(MissionAction.TAKEOFF, seconds = profile.settleSeconds)
                }
                MissionAction.MOVE -> {
                    if (!tookOff) { errors += "Step $n moves before TAKEOFF."; continue }
                    val dir = direction(params?.optString("direction"))
                    if (dir == null) { errors += "Step $n has no valid direction."; continue }
                    var meters = params?.optDouble("meters", 0.0) ?: 0.0
                    if (meters.isNaN() || meters < 0.1) { errors += "Step $n needs meters of at least 0.1."; continue }
                    if (meters > profile.maxStepMeters) { notes += "step $n shortened to %.1f m".format(profile.maxStepMeters); meters = profile.maxStepMeters }
                    val vertical = dir == MissionDirection.UP || dir == MissionDirection.DOWN
                    val speed = if (vertical) profile.assumedVertMps else profile.assumedHorizMps
                    var seconds = meters / speed
                    if (seconds > maxSec) {
                        seconds = maxSec
                        meters = seconds * speed
                        notes += "step $n shortened to %.1f m to fit its time limit".format(meters)
                    }
                    when (dir) {
                        MissionDirection.UP -> altitude += meters
                        MissionDirection.DOWN -> altitude -= meters
                        else -> horizontal += meters
                    }
                    if (altitude > maxAlt) errors += "Step $n would reach %.1f m, above the %.1f m altitude limit.".format(altitude, maxAlt)
                    if (altitude < MissionLimits.MIN_DESCENT_ALTITUDE_M) errors += "Step $n would descend below %.1f m. Use LAND to come down.".format(MissionLimits.MIN_DESCENT_ALTITUDE_M)
                    if (horizontal > maxDist) errors += "Step $n takes the total path to %.1f m, past the %.0f m distance limit.".format(horizontal, maxDist)
                    steps += MissionStep(MissionAction.MOVE, dir, meters, seconds)
                }
                MissionAction.HOVER -> {
                    if (!tookOff) { errors += "Step $n hovers before TAKEOFF."; continue }
                    val want = params?.optDouble("seconds", maxSec) ?: maxSec
                    steps += MissionStep(MissionAction.HOVER, seconds = (if (want.isNaN()) maxSec else want).coerceIn(0.5, maxSec))
                }
                MissionAction.LOOK -> {
                    if (!tookOff) { errors += "Step $n looks before TAKEOFF."; continue }
                    steps += MissionStep(MissionAction.LOOK, seconds = min(maxSec, 3.0).coerceAtLeast(1.0))
                }
                MissionAction.LAND -> {
                    if (i != last) errors += "LAND must be the last step (step $n)."
                    landed = true
                    steps += MissionStep(MissionAction.LAND, seconds = 8.0)
                }
            }
        }

        if (errors.isEmpty()) {
            if (steps.firstOrNull()?.action != MissionAction.TAKEOFF) errors += "The mission must begin with TAKEOFF."
            if (!landed) { steps += MissionStep(MissionAction.LAND, seconds = 8.0); notes += "LAND added at the end" }
            val total = steps.sumOf { it.seconds }
            if (total > profile.maxTotalSeconds) errors += "Mission would run %.0f s; the limit on ${profile.label} is %.0f s.".format(total, profile.maxTotalSeconds)
        }
        if (errors.isNotEmpty()) return MissionParseResult.Rejected(errors)
        if (!profile.hasBattery) notes += "${profile.label} reports no battery, so the battery limit cannot be enforced"

        return MissionParseResult.Accepted(
            MissionPlan(name, steps, maxAlt, maxDist, max(minBat, MissionLimits.MIN_BATTERY_FLOOR), abort, profile, notes)
        )
    }
}
