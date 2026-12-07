package com.aztlan.antigravity.data.terrain

/**
 * One straight contour segment in fractional grid coordinates
 * (x = column, y = row), produced by the marching-squares tracer.
 */
data class ContourSegment(
    val levelMeters: Double,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double
)

/**
 * Marching-squares contour extraction over a [DemGrid].
 *
 * Original implementation of the classic marching-squares algorithm for
 * TOPO AI. The general approach (extract level lines cell by cell with
 * linear interpolation on cell edges) follows the same method used by
 * open contour tools such as CTopo (MIT); no code was copied — see
 * third_party/COMPONENTS.md.
 */
object ContourTracer {

    /** Contour levels strictly inside the grid's elevation range. */
    fun levelsFor(grid: DemGrid, intervalMeters: Double): List<Double> {
        require(intervalMeters > 0.0) { "Contour interval must be positive." }
        val min = grid.minElevationMeters()
        val max = grid.maxElevationMeters()
        val first = Math.ceil(min / intervalMeters) * intervalMeters
        val levels = mutableListOf<Double>()
        var level = first
        while (level < max) {
            if (level > min) levels.add(level)
            level += intervalMeters
        }
        return levels
    }

    fun trace(grid: DemGrid, levels: List<Double>): List<ContourSegment> {
        val segments = mutableListOf<ContourSegment>()
        for (level in levels) {
            for (row in 0 until grid.rows - 1) {
                for (col in 0 until grid.cols - 1) {
                    traceCell(grid, row, col, level, segments)
                }
            }
        }
        return segments
    }

    // Corner bits: TL = 8, TR = 4, BR = 2, BL = 1. A bit is set when the
    // corner elevation is at or above the level. Edges: T (TL-TR),
    // R (TR-BR), B (BL-BR), L (TL-BL).
    private fun traceCell(
        grid: DemGrid,
        row: Int,
        col: Int,
        level: Double,
        out: MutableList<ContourSegment>
    ) {
        val zTl = grid.elevationAt(row, col)
        val zTr = grid.elevationAt(row, col + 1)
        val zBr = grid.elevationAt(row + 1, col + 1)
        val zBl = grid.elevationAt(row + 1, col)

        var index = 0
        if (zTl >= level) index = index or 8
        if (zTr >= level) index = index or 4
        if (zBr >= level) index = index or 2
        if (zBl >= level) index = index or 1
        if (index == 0 || index == 15) return

        // Interpolated crossing point on an edge, lazily computed.
        fun top(): Pair<Double, Double> {
            val t = fraction(zTl, zTr, level)
            return (col + t) to row.toDouble()
        }
        fun right(): Pair<Double, Double> {
            val t = fraction(zTr, zBr, level)
            return (col + 1).toDouble() to (row + t)
        }
        fun bottom(): Pair<Double, Double> {
            val t = fraction(zBl, zBr, level)
            return (col + t) to (row + 1).toDouble()
        }
        fun left(): Pair<Double, Double> {
            val t = fraction(zTl, zBl, level)
            return col.toDouble() to (row + t)
        }

        fun segment(a: Pair<Double, Double>, b: Pair<Double, Double>) {
            out.add(ContourSegment(level, a.first, a.second, b.first, b.second))
        }

        when (index) {
            1, 14 -> segment(left(), bottom())
            2, 13 -> segment(bottom(), right())
            3, 12 -> segment(left(), right())
            4, 11 -> segment(top(), right())
            6, 9 -> segment(top(), bottom())
            7, 8 -> segment(top(), left())
            5 -> {
                // Saddle: TR and BL above. Center decides the pairing.
                val center = (zTl + zTr + zBr + zBl) / 4.0
                if (center >= level) {
                    segment(top(), left())
                    segment(right(), bottom())
                } else {
                    segment(top(), right())
                    segment(left(), bottom())
                }
            }
            10 -> {
                // Saddle: TL and BR above. Center decides the pairing.
                val center = (zTl + zTr + zBr + zBl) / 4.0
                if (center >= level) {
                    segment(top(), right())
                    segment(left(), bottom())
                } else {
                    segment(top(), left())
                    segment(right(), bottom())
                }
            }
        }
    }

    private fun fraction(zA: Double, zB: Double, level: Double): Double {
        val span = zB - zA
        if (span == 0.0) return 0.5
        return ((level - zA) / span).coerceIn(0.0, 1.0)
    }
}
