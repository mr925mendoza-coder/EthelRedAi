package com.aztlan.antigravity.data.terrain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * A regular grid of ground elevations (a small DEM), row-major.
 *
 * Row 0 is the NORTHERN edge of the grid and row indices increase southward;
 * column 0 is the WESTERN edge and column indices increase eastward. All
 * elevations are meters; [cellSizeMeters] is the ground distance between
 * adjacent cell centers.
 *
 * Original code for TOPO AI. Grid conventions follow the usual heightmap
 * practice (see third_party/COMPONENTS.md).
 */
class DemGrid(
    val rows: Int,
    val cols: Int,
    val cellSizeMeters: Double,
    private val elevationsMeters: DoubleArray
) {
    init {
        require(rows >= 2 && cols >= 2) { "A DEM grid must be at least 2x2." }
        require(cellSizeMeters.isFinite() && cellSizeMeters > 0.0) { "Cell size must be positive." }
        require(elevationsMeters.size == rows * cols) { "Elevation data does not match grid dimensions." }
        require(elevationsMeters.all { it.isFinite() }) { "Elevations must be finite." }
    }

    fun elevationAt(row: Int, col: Int): Double {
        require(row in 0 until rows && col in 0 until cols) { "Cell out of bounds: ($row, $col)" }
        return elevationsMeters[row * cols + col]
    }

    fun minElevationMeters(): Double = elevationsMeters.min()

    fun maxElevationMeters(): Double = elevationsMeters.max()

    fun reliefMeters(): Double = maxElevationMeters() - minElevationMeters()

    fun meanElevationMeters(): Double = elevationsMeters.average()

    /** Bilinearly interpolated elevation at fractional grid coordinates. */
    fun sampleBilinear(rowFraction: Double, colFraction: Double): Double {
        val r = rowFraction.coerceIn(0.0, (rows - 1).toDouble())
        val c = colFraction.coerceIn(0.0, (cols - 1).toDouble())
        val r0 = r.toInt().coerceAtMost(rows - 2)
        val c0 = c.toInt().coerceAtMost(cols - 2)
        val fr = r - r0
        val fc = c - c0
        val z00 = elevationAt(r0, c0)
        val z01 = elevationAt(r0, c0 + 1)
        val z10 = elevationAt(r0 + 1, c0)
        val z11 = elevationAt(r0 + 1, c0 + 1)
        val top = z00 + (z01 - z00) * fc
        val bottom = z10 + (z11 - z10) * fc
        return top + (bottom - top) * fr
    }

    /**
     * Ground slope at a cell as a ratio (rise over run), using Horn's method
     * over the 3x3 neighborhood. Edge cells clamp neighbor indices, matching
     * the behavior of common GIS slope tools on small rasters.
     */
    fun slopeRatioAt(row: Int, col: Int): Double {
        val (dzdx, dzdy) = gradientsAt(row, col)
        return sqrt(dzdx * dzdx + dzdy * dzdy)
    }

    fun slopePercentAt(row: Int, col: Int): Double = slopeRatioAt(row, col) * 100.0

    /** Slope in degrees: 45 degrees equals a 100 percent grade. */
    fun slopeDegreesAt(row: Int, col: Int): Double =
        Math.toDegrees(kotlin.math.atan(slopeRatioAt(row, col)))

    /**
     * Downhill direction at a cell, in degrees clockwise from north
     * (0 = north, 90 = east). Returns null on a perfectly flat cell.
     */
    fun aspectDegreesAt(row: Int, col: Int): Double? {
        val (dzdx, dzdy) = gradientsAt(row, col)
        if (abs(dzdx) < 1e-12 && abs(dzdy) < 1e-12) return null
        // Gradient points uphill (east = +dzdx, south = +dzdy because rows
        // increase southward). Downhill is the opposite vector; convert to a
        // compass bearing where north is up (negative row direction).
        val downhillEast = -dzdx
        val downhillNorth = dzdy
        var bearing = Math.toDegrees(atan2(downhillEast, downhillNorth))
        if (bearing < 0.0) bearing += 360.0
        return bearing
    }

    fun maxSlopePercent(): Double {
        var max = 0.0
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val slope = slopePercentAt(row, col)
                if (slope > max) max = slope
            }
        }
        return max
    }

    /** Fraction of cells whose slope is at or below [maxSlopePercent]. */
    fun buildableFraction(maxSlopePercent: Double): Double {
        var ok = 0
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                if (slopePercentAt(row, col) <= maxSlopePercent) ok++
            }
        }
        return ok.toDouble() / (rows * cols).toDouble()
    }

    private fun gradientsAt(row: Int, col: Int): Pair<Double, Double> {
        val rm = (row - 1).coerceAtLeast(0)
        val rp = (row + 1).coerceAtMost(rows - 1)
        val cm = (col - 1).coerceAtLeast(0)
        val cp = (col + 1).coerceAtMost(cols - 1)
        val zNw = elevationAt(rm, cm)
        val zN = elevationAt(rm, col)
        val zNe = elevationAt(rm, cp)
        val zW = elevationAt(row, cm)
        val zE = elevationAt(row, cp)
        val zSw = elevationAt(rp, cm)
        val zS = elevationAt(rp, col)
        val zSe = elevationAt(rp, cp)
        val divisor = 8.0 * cellSizeMeters
        val dzdx = ((zNe + 2.0 * zE + zSe) - (zNw + 2.0 * zW + zSw)) / divisor
        val dzdy = ((zSw + 2.0 * zS + zSe) - (zNw + 2.0 * zN + zNe)) / divisor
        return dzdx to dzdy
    }

    companion object {
        fun fromFunction(
            rows: Int,
            cols: Int,
            cellSizeMeters: Double,
            elevation: (row: Int, col: Int) -> Double
        ): DemGrid {
            val data = DoubleArray(rows * cols)
            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    data[row * cols + col] = elevation(row, col)
                }
            }
            return DemGrid(rows, cols, cellSizeMeters, data)
        }
    }
}
