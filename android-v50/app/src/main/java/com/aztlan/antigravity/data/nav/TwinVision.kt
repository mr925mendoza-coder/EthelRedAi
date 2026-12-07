package com.aztlan.antigravity.data.nav

import kotlin.math.atan
import kotlin.math.tan

/**
 * Fleet 0.1.28 (wiring pass) — the LOOK-BACK, turned into numbers the twin can eat.
 *
 * The phone eye (PhoneEye, 0.1.26) already finds the drone speck in the phone's
 * camera and reports it to the VisualTether as (errX, sizeRatio): how far the
 * speck sits from frame centre, and how much of the frame's height it fills.
 * This file is the pure geometry that turns one of those sightings, plus the
 * phone's compass heading (PhoneHeadingTracker), into a bearing and a range
 * observation for DeadReckoner's correctBearing() / correctRange():
 *
 *   bearing  = phone heading + the speck's angle off the camera axis
 *              (pinhole: atan(errX * tan(hFov/2)) — NOT a linear slice of the
 *              field of view, so centre-frame readings stay honest)
 *   range    = the drone's real size / its apparent angular size
 *              (pinhole again; only when the speck is big enough to measure)
 *
 * Honest limits, stated up front:
 *  - A compass is a rough witness. The bearing sigma is driven by the compass
 *    accuracy the OS reports; when the compass says "unreliable", this returns
 *    null — no correction at all beats a confident wrong one.
 *  - Range-from-size is a CLOSE-IN sense. A Tello is a speck past a few
 *    metres; below sizeRatio 0.01 the observation is bearing-only. The range
 *    sigma is a deliberately fat 40% until the calibration below says better.
 *  - The drone's "size" here is its EFFECTIVE speck size (body + prop blur +
 *    motion smear), not a spec-sheet number. That is what the calibration is
 *    for: hold the drone at a known distance, solve the scale once, and the
 *    same speck measures true from then on.
 *
 * Pure Kotlin, no Android: unit-testable offline (TwinVisionTest).
 */
object TwinVision {

    data class Observation(
        val bearingDeg: Double,
        val bearingSigmaDeg: Double,
        /** Null when the speck is too small to range: bearing-only observation. */
        val rangeM: Double?,
        val rangeSigmaM: Double?
    )

    /** Phone main-camera fields of view — A14-class starting points, tunable per device. */
    const val DEFAULT_H_FOV_DEG = 67.0
    /** Frame height / width of the phone-eye feed (4:3 capture). */
    const val DEFAULT_ASPECT_HW = 0.75

    /** Below this speck size a range number would be a guess wearing a uniform. */
    const val MIN_RANGE_SIZE_RATIO = 0.01f
    const val MAX_RANGE_M = 40.0

    /**
     * Effective speck sizes (metres) per family — starting points ONLY; the
     * calibration scale ([solveSizeScale], kept in DroneTwin) absorbs the truth.
     */
    fun defaultDroneSizeM(familyName: String): Double = when (familyName) {
        "TELLO" -> 0.08
        else -> 0.12 // LH-X77PRO / KY UFO class
    }

    /**
     * One sighting -> one observation, or null when the compass cannot be trusted.
     *
     * @param phoneHeadingDeg true-north heading of the phone camera axis.
     * @param headingAccuracy SensorManager accuracy of that heading:
     *        3 high, 2 medium, 1 low, anything else (0/-1) = unreliable -> null.
     * @param errX speck centre error, -1 (left edge) .. +1 (right edge).
     * @param sizeRatio speck height / frame height, 0..1.
     * @param droneSizeM effective speck size of the drone (see above).
     * @param sizeScale calibration multiplier on [droneSizeM] (1.0 = uncalibrated).
     */
    fun observe(
        phoneHeadingDeg: Double,
        headingAccuracy: Int,
        errX: Float,
        sizeRatio: Float,
        droneSizeM: Double,
        hFovDeg: Double = DEFAULT_H_FOV_DEG,
        aspectHW: Double = DEFAULT_ASPECT_HW,
        sizeScale: Double = 1.0
    ): Observation? {
        val headingSigma = when (headingAccuracy) {
            3 -> 5.0
            2 -> 8.0
            1 -> 12.0
            else -> return null
        }
        val halfH = Math.toRadians(hFovDeg / 2.0)
        val offsetDeg = Math.toDegrees(atan(errX.toDouble() * tan(halfH)))
        val bearing = DeadReckoner.normDeg(phoneHeadingDeg + offsetDeg)
        // Compass sigma + a slice for frame quantisation / speck-centre jitter.
        val bearingSigma = headingSigma + hFovDeg * 0.03

        var range: Double? = null
        var rangeSigma: Double? = null
        if (sizeRatio >= MIN_RANGE_SIZE_RATIO) {
            val vFovRad = 2.0 * atan(tan(halfH) * aspectHW)
            val angRad = sizeRatio.toDouble() * vFovRad
            val r = (droneSizeM * sizeScale) / (2.0 * tan(angRad / 2.0))
            if (r in 0.5..MAX_RANGE_M) {
                range = r
                rangeSigma = 0.40 * r
            }
        }
        return Observation(bearing, bearingSigma, range, rangeSigma)
    }

    /**
     * Calibration: the pilot holds the drone at a KNOWN range with the phone
     * eye on it. Solve the size scale that makes the sighting agree, so every
     * later sighting ranges true. Returns null when the speck is too small
     * to calibrate from (bring her closer).
     */
    fun solveSizeScale(
        knownRangeM: Double,
        sizeRatio: Float,
        droneSizeM: Double,
        hFovDeg: Double = DEFAULT_H_FOV_DEG,
        aspectHW: Double = DEFAULT_ASPECT_HW
    ): Double? {
        if (sizeRatio < MIN_RANGE_SIZE_RATIO || knownRangeM <= 0.0 || droneSizeM <= 0.0) return null
        val halfH = Math.toRadians(hFovDeg / 2.0)
        val vFovRad = 2.0 * atan(tan(halfH) * aspectHW)
        val angRad = sizeRatio.toDouble() * vFovRad
        val impliedSize = 2.0 * knownRangeM * tan(angRad / 2.0)
        if (impliedSize <= 0.0) return null
        return impliedSize / droneSizeM
    }
}
