package com.aztlan.antigravity.data.nav

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fleet 0.1.28 (wiring pass) — the pure control maths for flying FROM the pin.
 *
 * TwinPilot (the Android side) owns the loop and the gates; everything that
 * can be decided without a phone lives here so it can be unit-tested offline:
 *
 *  - [sticksTo]: pin position + target position + the twin's heading ->
 *    body-frame sticks. The world-frame error (north/east metres from
 *    DeadReckoner.vectorM) is rotated into the drone's own frame with the
 *    exact inverse of DeadReckoner.stepBody's rotation, so the twin's model
 *    of the drone and the controller's commands can never disagree about
 *    which way is forward.
 *  - [refusal]: the gate Mar ordered — the controller REFUSES, in words,
 *    when the pin is not running, the drone is not airborne, the pin has
 *    gone quiet, or the uncertainty ring is too wide to fly on. A refusal
 *    is a returned reason, never a silent no-op and never a hopeful launch.
 *
 * Stick discipline (v1): proportional on distance, capped at [MAX_STICK],
 * a [MIN_STICK] floor so a command actually moves the drone, yaw held at 0
 * (she keeps the heading the twin integrated), nothing vertical.
 */
object TwinControl {

    /** Close enough: inside this radius the answer is hover (zero sticks). */
    const val ARRIVE_M = 0.8
    /** Hard cap on any stick the pin may command, percent. */
    const val MAX_STICK = 35
    /** Below this a real drone barely answers; bump small commands up to it. */
    const val MIN_STICK = 8
    /** The speed (m/s) a full stick is assumed to mean — matches DroneTwin's stick-lane model. */
    const val FULL_STICK_MPS = 1.5
    /** Fastest the pin may ask the drone to close, m/s. */
    const val MAX_CLOSE_MPS = 1.2
    /** The pin must speak at least this often while flown on. */
    const val PIN_FRESH_MS = 1500L

    data class Sticks(val lr: Int, val fb: Int, val ud: Int, val yaw: Int) {
        companion object { val ZERO = Sticks(0, 0, 0, 0) }
    }

    /** Sticks that fly the pin's drone from (pinLat, pinLon) toward (targetLat, targetLon). */
    fun sticksTo(
        pinLat: Double, pinLon: Double,
        targetLat: Double, targetLon: Double,
        headingDeg: Double
    ): Sticks {
        val v = DeadReckoner.vectorM(pinLat, pinLon, targetLat, targetLon)
        val dist = hypot(v.first, v.second)
        if (dist <= ARRIVE_M) return Sticks.ZERO
        val speed = minOf(dist * 0.5, MAX_CLOSE_MPS)
        val vn = v.first / dist * speed
        val ve = v.second / dist * speed
        return velocitySticks(vn, ve, headingDeg)
    }

    /**
     * Sticks for a desired WORLD-frame velocity (north, east m/s) at the
     * given heading — the inverse of DeadReckoner.stepBody's rotation, so
     * the controller and the twin can never disagree about forward.
     */
    fun velocitySticks(vNorthMps: Double, vEastMps: Double, headingDeg: Double): Sticks {
        val h = Math.toRadians(headingDeg)
        val f = vNorthMps * cos(h) + vEastMps * sin(h)
        val r = -vNorthMps * sin(h) + vEastMps * cos(h)
        return Sticks(lr = stick(r), fb = stick(f), ud = 0, yaw = 0)
    }

    /**
     * Fleet 0.1.29 (wind layer): the lean. To stand still in wind, the drone
     * must fly AT the wind — command the exact opposite of the air's motion
     * and let the two cancel. Wind blowing toward the south (from the north)
     * means a northward lean: forward stick when she faces north.
     */
    fun windLeanSticks(windNorthMps: Double, windEastMps: Double, headingDeg: Double): Sticks =
        velocitySticks(-windNorthMps, -windEastMps, headingDeg)

    private fun stick(mps: Double): Int {
        var s = (mps / FULL_STICK_MPS * 100.0).roundToInt().coerceIn(-MAX_STICK, MAX_STICK)
        if (s != 0 && abs(s) < MIN_STICK) s = if (s > 0) MIN_STICK else -MIN_STICK
        return s
    }

    /**
     * The refusal gate. Returns the reason the pin may NOT be flown on right
     * now, or null when flying on it is honest. [maxSigmaM] is the widest
     * doubt allowed for this decision (tighter to arm than to keep flying —
     * TwinPilot passes different values).
     */
    fun refusal(
        pinActive: Boolean,
        airborne: Boolean,
        pinAgeMs: Long,
        sigmaM: Double,
        maxSigmaM: Double
    ): String? = when {
        !pinActive -> "the pin is not running — set the start and take off first"
        !airborne -> "the drone is not in the air"
        pinAgeMs > PIN_FRESH_MS -> "the pin has gone quiet — I am not flying on a stale shadow"
        sigmaM > maxSigmaM -> "my doubt is plus-or-minus ${sigmaM.toInt()} metres — too wide to fly on"
        else -> null
    }
}
