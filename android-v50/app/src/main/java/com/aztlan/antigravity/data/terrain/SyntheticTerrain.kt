package com.aztlan.antigravity.data.terrain

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Deterministic synthetic terrain used for the offline Terrain Pack demo
 * and for unit tests: a Gaussian hill north-east of center, a gentle
 * regional tilt, a shallow swale west of center, and a mild ripple.
 *
 * This is exactly the same function as the Python terrain service's
 * `synthetic_demo_grid`, so the Android engine and the service can be
 * cross-checked against each other (both produce min 91.35 m,
 * max 158.26 m, relief 66.91 m on the default 25x25 @ 15 m grid).
 */
object SyntheticTerrain {

    fun demoGrid(size: Int = 25, cellSizeMeters: Double = 15.0): DemGrid {
        val center = (size - 1) / 2.0
        return DemGrid.fromFunction(size, size, cellSizeMeters) { row, col ->
            val d2 = ((col - (center + 4.0)) * (col - (center + 4.0)) +
                (row - (center - 3.0)) * (row - (center - 3.0))) / 30.0
            val hill = 55.0 * exp(-d2)
            val tilt = 0.35 * col - 0.20 * row
            val swale = -6.0 * exp(-((col - (center - 6.0)) * (col - (center - 6.0))) / 6.0)
            val ripple = 1.5 * sin(col * 0.55) * cos(row * 0.45)
            100.0 + hill + tilt + swale + ripple
        }
    }
}
