package com.aztlan.antigravity.data.nav

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.atan2
import kotlin.math.tan

/**
 * Where is the drone, with no GPS on it? A guess, and an honest one: start from the pilot's GPS, add up the
 * motion, and carry an uncertainty (sigma, metres) that GROWS with every metre flown and every second the
 * telemetry goes quiet, and SHRINKS only when something outside (the phone looking at the drone) corrects it.
 *
 * Pure Kotlin, no Android: unit-testable offline. Heading is degrees clockwise from true north. Local flat-earth
 * maths is fine at drone range (a few hundred metres).
 */
class DeadReckoner {
    var started = false; private set
    var lat = 0.0; private set
    var lon = 0.0; private set
    var sigmaM = 0.0; private set
    var travelledM = 0.0; private set
    var startLat = 0.0; private set
    var startLon = 0.0; private set

    fun reset() { started = false; sigmaM = 0.0; travelledM = 0.0 }

    /** The drone starts beside the pilot: the phone's GPS fix, plus about a metre for where the drone actually sits. */
    fun start(latDeg: Double, lonDeg: Double, gpsAccuracyM: Double) {
        lat = latDeg; lon = lonDeg; startLat = latDeg; startLon = lonDeg
        sigmaM = max(gpsAccuracyM, 2.0) + 1.0
        travelledM = 0.0
        started = true
    }

    /** Velocity in the drone's own frame (forward, right; m/s) and the world heading of its nose. */
    fun stepBody(dtS: Double, forwardMps: Double, rightMps: Double, headingDeg: Double, driftFraction: Double = DRIFT_FRACTION) {
        val h = Math.toRadians(headingDeg)
        val north = forwardMps * cos(h) - rightMps * sin(h)
        val east = forwardMps * sin(h) + rightMps * cos(h)
        stepWorld(dtS, north, east, driftFraction)
    }

    fun stepWorld(dtS: Double, northMps: Double, eastMps: Double, driftFraction: Double = DRIFT_FRACTION) {
        if (!started || dtS <= 0.0) return
        if (dtS > MAX_STEP_S) { noteUnknownGap(dtS); return }
        val n = northMps * dtS
        val e = eastMps * dtS
        val p = offset(lat, lon, n, e)
        lat = p.first; lon = p.second
        val d = hypot(n, e)
        travelledM += d
        sigmaM += dtS * BASE_DRIFT_MPS + d * driftFraction
    }

    /** Telemetry went quiet: do not move the pin (we do not know where), but admit we know less. */
    fun noteUnknownGap(dtS: Double) {
        if (!started || dtS <= 0.0) return
        sigmaM += dtS * UNKNOWN_MOTION_MPS
    }

    /** An outside fix of the position itself (e.g. a hand-placed correction). Kalman-style scalar blend. */
    fun correctPosition(measLat: Double, measLon: Double, measSigmaM: Double) {
        if (!started) return
        val ms = max(measSigmaM, MIN_SIGMA_M)
        val k = (sigmaM * sigmaM) / (sigmaM * sigmaM + ms * ms)
        lat += k * (measLat - lat)
        lon += k * (measLon - lon)
        sigmaM = max(sqrt((1.0 - k) * sigmaM * sigmaM), MIN_SIGMA_M)
    }

    /** The phone sees the drone and knows its distance (rough): pull the pin along the anchor-to-pin line. */
    fun correctRange(anchorLat: Double, anchorLon: Double, rangeM: Double, rangeSigmaM: Double) {
        if (!started) return
        val v = vectorM(anchorLat, anchorLon, lat, lon)
        val r = hypot(v.first, v.second)
        if (r < 0.5) return
        val rs = max(rangeSigmaM, MIN_SIGMA_M)
        val k = (sigmaM * sigmaM) / (sigmaM * sigmaM + rs * rs)
        val scale = (r + k * (rangeM - r)) / r
        val p = offset(anchorLat, anchorLon, v.first * scale, v.second * scale)
        lat = p.first; lon = p.second
        sigmaM = max(sigmaM * sqrt(1.0 - 0.5 * k), MIN_SIGMA_M)
    }

    /**
     * The phone sees the drone at a compass bearing (phone heading + where it is in the frame): the drone is
     * somewhere on that line. Slide the pin sideways onto the line; along the line stays as it was.
     */
    fun correctBearing(anchorLat: Double, anchorLon: Double, bearingDeg: Double, bearingSigmaDeg: Double) {
        if (!started) return
        val v = vectorM(anchorLat, anchorLon, lat, lon)
        val r = hypot(v.first, v.second)
        val b = Math.toRadians(bearingDeg)
        val un = cos(b); val ue = sin(b)
        val along = v.first * un + v.second * ue
        val perpN = v.first - along * un
        val perpE = v.second - along * ue
        val ms = max(max(r, 1.0) * tan(Math.toRadians(max(bearingSigmaDeg, 0.5))), MIN_SIGMA_M)
        val k = (sigmaM * sigmaM) / (sigmaM * sigmaM + ms * ms)
        val p = offset(lat, lon, -k * perpN, -k * perpE)
        lat = p.first; lon = p.second
        sigmaM = max(sigmaM * sqrt(1.0 - 0.5 * k), MIN_SIGMA_M)
    }

    fun distanceFromStartM(): Double = if (started) distanceM(startLat, startLon, lat, lon) else 0.0

    companion object {
        const val M_PER_DEG_LAT = 111_320.0
        /** Even a perfect gyro-and-speed log drifts: 0.05 m/s of base uncertainty growth while we are dead reckoning. */
        const val BASE_DRIFT_MPS = 0.05
        /** Fraction of distance flown that turns into uncertainty (speed scale, wind, heading error). Deliberately pessimistic. */
        const val DRIFT_FRACTION = 0.12
        const val UNKNOWN_MOTION_MPS = 1.0
        const val MAX_STEP_S = 1.0
        const val MIN_SIGMA_M = 0.5

        fun normDeg(d: Double): Double { val m = d % 360.0; return if (m < 0) m + 360.0 else m }

        /** (lat, lon) moved [northM] north and [eastM] east. */
        fun offset(lat: Double, lon: Double, northM: Double, eastM: Double): Pair<Double, Double> {
            val dLat = northM / M_PER_DEG_LAT
            val dLon = eastM / (M_PER_DEG_LAT * max(cos(Math.toRadians(lat)), 0.01))
            return (lat + dLat) to (lon + dLon)
        }

        /** (north, east) metres from a to b. */
        fun vectorM(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Pair<Double, Double> {
            val n = (bLat - aLat) * M_PER_DEG_LAT
            val e = (bLon - aLon) * M_PER_DEG_LAT * cos(Math.toRadians((aLat + bLat) / 2.0))
            return n to e
        }

        fun distanceM(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val v = vectorM(aLat, aLon, bLat, bLon)
            return hypot(v.first, v.second)
        }

        /** Compass bearing from a to b, 0..360. */
        fun bearingDeg(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
            val v = vectorM(aLat, aLon, bLat, bLon)
            return normDeg(Math.toDegrees(atan2(v.second, v.first)))
        }

        /** A closed ring (first point repeated at the end) of [n] points around the centre, as (lat, lon). */
        fun ringPoints(lat: Double, lon: Double, radiusM: Double, n: Int = 48): List<Pair<Double, Double>> {
            val pts = ArrayList<Pair<Double, Double>>(n + 1)
            for (i in 0 until n) {
                val a = 2.0 * PI * i / n
                pts.add(offset(lat, lon, radiusM * cos(a), radiusM * sin(a)))
            }
            pts.add(pts[0])
            return pts
        }
    }
}
