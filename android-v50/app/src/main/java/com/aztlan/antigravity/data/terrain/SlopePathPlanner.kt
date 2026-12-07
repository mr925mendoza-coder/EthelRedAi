package com.aztlan.antigravity.data.terrain

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.sqrt

/** A cell address inside a [DemGrid]. */
data class GridCell(val row: Int, val col: Int)

/** The result of a successful slope-aware path plan. */
data class PathPlan(
    val cells: List<GridCell>,
    val lengthMeters: Double,
    val maxSlopePercent: Double,
    val meanSlopePercent: Double,
    val elevationGainMeters: Double,
    val totalCost: Double
)

/**
 * Slope-aware path search over a [DemGrid] using A*.
 *
 * Each step costs its ground distance multiplied by a slope penalty, and
 * any step steeper than [maxSlopePercent] is forbidden, so the planner
 * finds driveway-style routes that climb gently instead of charging
 * straight up a hillside. Returns null when no route exists within the
 * slope limit.
 *
 * Original implementation for TOPO AI. The problem framing — plan routes
 * on terrain while respecting slope — was informed by the MIT-licensed
 * Autonomous-topography-based-path-planning-using-RRT project; that
 * project plans with RRT, this one is an independent A* implementation
 * and shares no code with it. See third_party/COMPONENTS.md.
 */
object SlopePathPlanner {

    fun plan(
        grid: DemGrid,
        start: GridCell,
        goal: GridCell,
        maxSlopePercent: Double = 40.0,
        slopePenalty: Double = 8.0
    ): PathPlan? {
        require(start.row in 0 until grid.rows && start.col in 0 until grid.cols) { "Start out of bounds." }
        require(goal.row in 0 until grid.rows && goal.col in 0 until grid.cols) { "Goal out of bounds." }
        if (start == goal) {
            return PathPlan(listOf(start), 0.0, 0.0, 0.0, 0.0, 0.0)
        }

        val cols = grid.cols
        fun key(cell: GridCell) = cell.row * cols + cell.col
        fun heuristic(cell: GridCell): Double {
            val dr = (cell.row - goal.row).toDouble()
            val dc = (cell.col - goal.col).toDouble()
            return sqrt(dr * dr + dc * dc) * grid.cellSizeMeters
        }

        val gScore = HashMap<Int, Double>()
        val cameFrom = HashMap<Int, GridCell>()
        val closed = HashSet<Int>()
        val open = PriorityQueue<GridCell>(compareBy { cell -> (gScore[key(cell)] ?: Double.POSITIVE_INFINITY) + heuristic(cell) })
        gScore[key(start)] = 0.0
        open.add(start)

        val directions = listOf(
            -1 to -1, -1 to 0, -1 to 1,
            0 to -1, 0 to 1,
            1 to -1, 1 to 0, 1 to 1
        )

        while (open.isNotEmpty()) {
            val current = open.poll() ?: break
            val currentKey = key(current)
            if (current == goal) {
                return reconstruct(grid, cameFrom, current, gScore[currentKey] ?: 0.0)
            }
            if (!closed.add(currentKey)) continue
            val currentZ = grid.elevationAt(current.row, current.col)
            val currentG = gScore[currentKey] ?: Double.POSITIVE_INFINITY
            for ((dr, dc) in directions) {
                val nr = current.row + dr
                val nc = current.col + dc
                if (nr !in 0 until grid.rows || nc !in 0 until grid.cols) continue
                val stepDistance = grid.cellSizeMeters * sqrt((dr * dr + dc * dc).toDouble())
                val dz = grid.elevationAt(nr, nc) - currentZ
                val slopePercent = abs(dz) / stepDistance * 100.0
                if (slopePercent > maxSlopePercent) continue
                val stepCost = stepDistance * (1.0 + slopePenalty * abs(dz) / stepDistance)
                val tentativeG = currentG + stepCost
                val neighbor = GridCell(nr, nc)
                val neighborKey = key(neighbor)
                if (tentativeG < (gScore[neighborKey] ?: Double.POSITIVE_INFINITY)) {
                    gScore[neighborKey] = tentativeG
                    cameFrom[neighborKey] = current
                    open.add(neighbor)
                }
            }
        }
        return null
    }

    private fun reconstruct(
        grid: DemGrid,
        cameFrom: HashMap<Int, GridCell>,
        goal: GridCell,
        totalCost: Double
    ): PathPlan {
        val cols = grid.cols
        val cells = mutableListOf(goal)
        var current = goal
        while (true) {
            val prev = cameFrom[current.row * cols + current.col] ?: break
            cells.add(prev)
            current = prev
        }
        cells.reverse()

        var length = 0.0
        var gain = 0.0
        var maxSlope = 0.0
        var slopeSum = 0.0
        var steps = 0
        for (i in 1 until cells.size) {
            val a = cells[i - 1]
            val b = cells[i]
            val dr = (b.row - a.row).toDouble()
            val dc = (b.col - a.col).toDouble()
            val distance = grid.cellSizeMeters * sqrt(dr * dr + dc * dc)
            val dz = grid.elevationAt(b.row, b.col) - grid.elevationAt(a.row, a.col)
            val slope = abs(dz) / distance * 100.0
            length += distance
            if (dz > 0) gain += dz
            if (slope > maxSlope) maxSlope = slope
            slopeSum += slope
            steps++
        }
        return PathPlan(
            cells = cells,
            lengthMeters = length,
            maxSlopePercent = maxSlope,
            meanSlopePercent = if (steps > 0) slopeSum / steps else 0.0,
            elevationGainMeters = gain,
            totalCost = totalCost
        )
    }
}
