package com.aztlan.antigravity.data.terrain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/**
 * Fleet 0.1.12: judges a drawn route against ground elevation (TOPO AI terrain engine).
 *
 * The Tello and the LH-X77PRO have no GPS and fly a route at constant height above their takeoff point.
 * So the question terrain can honestly answer is: does the ground along the route rise toward that height?
 * Takeoff hover is about 1 m on the Tello; that figure is an ASSUMPTION ([ASSUMED_HOVER_HEIGHT_M]), not measured.
 *
 * Data is USGS bare-earth at a coarse spacing: trees, buildings, fences and wires are NOT in it, and a few metres
 * of error is normal. Everything here is a warning for the pilot, never a gate and never an autopilot input.
 */
const val ASSUMED_HOVER_HEIGHT_M = 1.0
const val TERRAIN_CLEARANCE_MARGIN_M = 0.5

data class TerrainReport(
    /** Ground elevation at home, metres above sea level; null if home is outside the grid. */
    val groundAtHomeM: Double?,
    /** Highest ground along the path above home's ground (0 if the path never rises). */
    val maxRiseM: Double,
    /** Lowest ground along the path below home's ground (0 if the path never falls). */
    val maxDropM: Double,
    /** Steepest grade between neighbouring samples along the path, percent. */
    val steepestPercent: Double,
    /** Path samples that fell outside the elevation grid (not judged). */
    val samplesOutsideGrid: Int,
    /** Relief of the whole grid around home, metres. */
    val gridReliefM: Double,
    val summaryLines: List<String>,
    val warnings: List<String>
)

/**
 * [grid] is centred on the point the (east, north) metres are measured from. [home] and [waypoints] are in that frame.
 * The path is home -> waypoints -> home, sampled every [sampleStepM] metres or finer.
 */
fun assessRouteTerrain(
    grid: DemGrid,
    home: Pair<Double, Double>,
    waypoints: List<Pair<Double, Double>>,
    hoverHeightM: Double = ASSUMED_HOVER_HEIGHT_M,
    sampleStepM: Double = 5.0
): TerrainReport {
    val centreRow = (grid.rows - 1) / 2.0
    val centreCol = (grid.cols - 1) / 2.0
    fun groundAt(p: Pair<Double, Double>): Double? {
        val row = centreRow - p.second / grid.cellSizeMeters
        val col = centreCol + p.first / grid.cellSizeMeters
        if (row < 0.0 || col < 0.0 || row > grid.rows - 1.0 || col > grid.cols - 1.0) return null
        return grid.sampleBilinear(row, col)
    }

    val homeGround = groundAt(home)
    val path = listOf(home) + waypoints + home
    var outside = 0
    var maxRise = 0.0
    var maxDrop = 0.0
    var steepest = 0.0
    var prevGround: Double? = null
    var prevPoint: Pair<Double, Double>? = null
    for (i in 0 until path.size - 1) {
        val a = path[i]; val b = path[i + 1]
        val len = hypot(b.first - a.first, b.second - a.second)
        val n = max(1, ceil(len / sampleStepM).toInt())
        for (k in (if (i == 0) 0 else 1)..n) {
            val t = k.toDouble() / n
            val p = (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t)
            val g = groundAt(p)
            if (g == null) { outside++; prevGround = null; prevPoint = null; continue }
            if (homeGround != null) {
                maxRise = max(maxRise, g - homeGround)
                maxDrop = max(maxDrop, homeGround - g)
            }
            val pg = prevGround; val pp = prevPoint
            if (pg != null && pp != null) {
                val run = hypot(p.first - pp.first, p.second - pp.second)
                if (run > 0.5) steepest = max(steepest, abs(g - pg) / run * 100.0)
            }
            prevGround = g; prevPoint = p
        }
    }

    val summary = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    if (homeGround != null) summary += "Ground at home: %.0f m above sea level (USGS). Terrain around home varies %.0f m.".format(homeGround, grid.reliefMeters())
    if (waypoints.isNotEmpty() && homeGround != null) {
        summary += "Along the route the ground rises up to %.1f m and falls up to %.1f m relative to home; steepest %.0f%%.".format(maxRise, maxDrop, steepest)
    }
    if (outside > 0) warnings += "$outside route sample(s) lie outside the elevation data and were not checked."
    if (homeGround != null && maxRise > hoverHeightM - TERRAIN_CLEARANCE_MARGIN_M) {
        warnings += ("Ground rises %.1f m above home along this route. The drone holds its height from takeoff " +
            "(assumed about %.1f m above home ground), so it may meet the ground. Check it by eye or pick flatter ground.")
            .format(maxRise, hoverHeightM)
    }
    summary += "Elevation is USGS bare earth at about %.0f m spacing: trees, buildings, fences and wires are not in it.".format(grid.cellSizeMeters)

    return TerrainReport(homeGround, maxRise, maxDrop, steepest, outside, grid.reliefMeters(), summary, warnings)
}
