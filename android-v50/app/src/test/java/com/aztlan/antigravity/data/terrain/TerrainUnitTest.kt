package com.aztlan.antigravity.data.terrain

import com.aztlan.antigravity.data.terrain.UsgsElevationParser
import com.aztlan.antigravity.data.terrain.ContourTracer
import com.aztlan.antigravity.data.terrain.DemGrid
import com.aztlan.antigravity.data.terrain.GridCell
import com.aztlan.antigravity.data.terrain.SlopePathPlanner
import com.aztlan.antigravity.data.terrain.SyntheticTerrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.4 Terrain Pack tests: DEM math, contours, path planning, EPQS parsing. */
class TerrainUnitTest {

    @Test
    fun inclinedPlaneHasKnownSlope() {
        // Rises exactly 1 m per 10 m cell going east: a 10 percent grade.
        val grid = DemGrid.fromFunction(5, 5, 10.0) { _, col -> col * 1.0 }
        assertEquals(10.0, grid.slopePercentAt(2, 2), 0.001)
        assertEquals(4.0, grid.reliefMeters(), 0.001)
    }

    @Test
    fun flatGridHasZeroSlopeAndFullBuildableFraction() {
        val grid = DemGrid.fromFunction(6, 6, 10.0) { _, _ -> 100.0 }
        assertEquals(0.0, grid.maxSlopePercent(), 0.001)
        assertEquals(1.0, grid.buildableFraction(15.0), 0.001)
        assertNull(grid.aspectDegreesAt(3, 3))
    }

    @Test
    fun syntheticTerrainMatchesPythonServiceCrossCheck() {
        // The Python terrain service computes the same function; these are
        // its verified demo outputs (min 91.347, max 158.260, relief 66.913).
        val grid = SyntheticTerrain.demoGrid()
        assertEquals(91.347, grid.minElevationMeters(), 0.05)
        assertEquals(158.260, grid.maxElevationMeters(), 0.05)
        assertEquals(66.913, grid.reliefMeters(), 0.05)
    }

    @Test
    fun contourTracerProducesSegmentsInsideTheGrid() {
        val grid = SyntheticTerrain.demoGrid()
        val levels = ContourTracer.levelsFor(grid, 5.0)
        assertEquals(13, levels.size)
        val segments = ContourTracer.trace(grid, levels)
        assertTrue("expected hundreds of segments, got ${segments.size}", segments.size in 400..560)
        assertTrue(segments.all { segment ->
            segment.x1 in 0.0..24.0 && segment.x2 in 0.0..24.0 &&
                segment.y1 in 0.0..24.0 && segment.y2 in 0.0..24.0
        })
    }

    @Test
    fun flatGridPathIsTheStraightDiagonal() {
        val grid = DemGrid.fromFunction(10, 10, 10.0) { _, _ -> 50.0 }
        val plan = SlopePathPlanner.plan(grid, GridCell(9, 0), GridCell(0, 9))
        assertNotNull(plan)
        assertEquals(10, plan!!.cells.size)
        assertEquals(127.28, plan.lengthMeters, 0.5)
        assertEquals(0.0, plan.maxSlopePercent, 0.001)
    }

    @Test
    fun pathDetoursThroughGapInSteepWall() {
        // Column 5 is a +50 m wall for rows 0..8; rows 9..10 are the gap.
        val grid = DemGrid.fromFunction(11, 11, 10.0) { row, col ->
            if (col == 5 && row <= 8) 150.0 else 100.0
        }
        val plan = SlopePathPlanner.plan(grid, GridCell(5, 0), GridCell(5, 10))
        assertNotNull(plan)
        assertTrue(plan!!.cells.none { it.col == 5 && it.row <= 8 })
        assertTrue(plan.maxSlopePercent <= 40.0)
    }

    @Test
    fun impossiblySteepPlaneHasNoPath() {
        // 10 m rise per 10 m cell everywhere = 100 percent grade.
        val grid = DemGrid.fromFunction(8, 8, 10.0) { _, col -> col * 10.0 }
        val plan = SlopePathPlanner.plan(grid, GridCell(4, 0), GridCell(4, 7))
        assertNull(plan)
    }

    @Test
    fun epqsParserHandlesCurrentAndLegacyShapes() {
        assertEquals(321.5, UsgsElevationParser.parsePoint("""{"value":"321.5","units":"Meters"}""")!!, 0.001)
        assertEquals(
            88.25,
            UsgsElevationParser.parsePoint(
                """{"USGS_Elevation_Point_Query_Service":{"Elevation_Query":{"Elevation":88.25}}}"""
            )!!,
            0.001
        )
        assertNull(UsgsElevationParser.parsePoint("""{"value":"-1000000"}"""))
        assertNull(UsgsElevationParser.parsePoint("""not json"""))
    }
}
