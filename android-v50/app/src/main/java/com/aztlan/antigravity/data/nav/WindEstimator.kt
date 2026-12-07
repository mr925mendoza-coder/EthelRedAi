package com.aztlan.antigravity.data.nav

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Fleet 0.1.29 (wind layer) — the drone is the anemometer.
 *
 * Mar's call (2026-12-02, after a windy first takeoff): the stack was missing
 * the WEATHER layer. There is no wind sensor on the phone and no Android door
 * into the stock weather app, so this layer stands on two honest legs:
 *
 *  1. FORECAST (before takeoff): a free weather service reading at the GPS —
 *     see WindService / [WindForecast]. Advisory only: a briefing and a
 *     warning. The pilot decides.
 *  2. TRUTH (in the air): this estimator. The twin's model of the drone is
 *     dead reckoning; every look-back correction moves the pin from where
 *     the model BELIEVED she was to where she measurably IS. That
 *     displacement, accumulated over the seconds since the last correction,
 *     is unmodelled motion — and at drone scale, unmodelled motion is wind.
 *     Each correction therefore teaches the wind vector (low-passed, so one
 *     glitchy sighting cannot invent a storm), and the twin then:
 *       - adds the learned wind to the stick-lane integration (on the Tello
 *         lane the reported speeds are already ground truth — wind is
 *         already inside them, so nothing is added there), and
 *       - hands it to TwinPilot, which leans into it and refuses to fly
 *         the pin when the measured wind beats the controller.
 *
 * Pure Kotlin, no Android: unit-testable offline (WindEstimatorTest).
 */
class WindEstimator {

    var northMps: Double = 0.0; private set
    var eastMps: Double = 0.0; private set
    var samples: Int = 0; private set
    var updatedAtMs: Long = 0L; private set

    /**
     * Learn from one correction: the pin moved ([dNorthM], [dEastM]) metres
     * when the look-back landed, over [overSeconds] since the previous
     * correction (or takeoff). The implied drift rate is the wind estimate.
     */
    fun noteCorrection(dNorthM: Double, dEastM: Double, overSeconds: Double, nowMs: Long) {
        if (overSeconds < MIN_INTERVAL_S) return
        val wn = (dNorthM / overSeconds).coerceIn(-MAX_WIND_MPS, MAX_WIND_MPS)
        val we = (dEastM / overSeconds).coerceIn(-MAX_WIND_MPS, MAX_WIND_MPS)
        val alpha = if (samples == 0) 1.0 else BLEND
        northMps += alpha * (wn - northMps)
        eastMps += alpha * (we - eastMps)
        samples++
        updatedAtMs = nowMs
    }

    fun reset() {
        northMps = 0.0; eastMps = 0.0; samples = 0; updatedAtMs = 0L
    }

    fun speedMps(): Double = hypot(northMps, eastMps)

    /** Compass direction the wind comes FROM (meteorological convention). */
    fun fromDeg(): Double {
        if (speedMps() < 0.1) return 0.0
        return DeadReckoner.normDeg(Math.toDegrees(atan2(-eastMps, -northMps)))
    }

    /** A learned wind older than this is a memory, not a measurement. */
    fun isFresh(nowMs: Long): Boolean = samples > 0 && nowMs - updatedAtMs <= FRESH_MS

    companion object {
        const val MAX_WIND_MPS = 15.0
        const val MIN_INTERVAL_S = 1.0
        const val FRESH_MS = 90_000L
        private const val BLEND = 0.35

        /**
         * Meteorological (speed, direction FROM) -> air velocity vector
         * (north, east) m/s. Wind from the north blows TOWARD the south:
         * its north component is negative.
         */
        fun vectorFromMet(speedMps: Double, fromDeg: Double): Pair<Double, Double> {
            val r = Math.toRadians(fromDeg)
            return (-speedMps * cos(r)) to (-speedMps * sin(r))
        }
    }
}

/** A forecast reading and the briefing discipline around it. */
object WindForecast {

    data class Reading(
        val speedKmh: Double,
        val gustKmh: Double,
        /** Direction the wind comes FROM, degrees. */
        val fromDeg: Double,
        val atMs: Long
    )

    /** Gusts at or above this on a toy-class drone earn a spoken warning. */
    const val WARN_GUST_KMH = 20.0
    /** Gusts at or above this are a no-go argument (advisory — pilot decides). */
    const val NOGO_GUST_KMH = 30.0
    const val FRESH_MS = 15 * 60_000L

    fun isNoGo(r: Reading): Boolean = r.gustKmh >= NOGO_GUST_KMH
    fun isWarn(r: Reading): Boolean = r.gustKmh >= WARN_GUST_KMH

    /** One spoken line, pilot-style. */
    fun line(r: Reading): String {
        val base = "Wind ${r.speedKmh.toInt()} kilometres an hour from ${compass(r.fromDeg)}, " +
            "gusting ${r.gustKmh.toInt()}."
        return when {
            isNoGo(r) -> "$base That's a no-go argument for a drone this light."
            isWarn(r) -> "$base She'll feel that — expect a push."
            else -> base
        }
    }

    fun compass(deg: Double): String {
        val names = arrayOf(
            "north", "north-east", "east", "south-east",
            "south", "south-west", "west", "north-west"
        )
        val i = ((DeadReckoner.normDeg(deg) + 22.5) / 45.0).toInt() % 8
        return names[i]
    }
}
