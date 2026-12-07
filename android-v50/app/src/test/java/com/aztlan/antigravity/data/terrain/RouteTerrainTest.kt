package com.aztlan.antigravity.data.terrain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTerrainTest {
    // 11x11 grid, 10 m cells, centre = cell (5,5). East of centre rises 1 m per cell (10%).
    private val slope = DemGrid.fromFunction(11, 11, 10.0) { _, col -> (col - 5) * 1.0 + 100.0 }
    private val flat = DemGrid.fromFunction(11, 11, 10.0) { _, _ -> 100.0 }

    @Test fun flatGroundHasNoWarnings() {
        val r = assessRouteTerrain(flat, 0.0 to 0.0, listOf(30.0 to 0.0, 0.0 to 30.0))
        assertEquals(0.0, r.maxRiseM, 1e-9)
        assertTrue(r.warnings.isEmpty())
        assertEquals(100.0, r.groundAtHomeM!!, 1e-9)
    }

    @Test fun risingGroundTowardAWaypointWarns() {
        val r = assessRouteTerrain(slope, 0.0 to 0.0, listOf(30.0 to 0.0))
        assertEquals(3.0, r.maxRiseM, 0.01)
        assertEquals(10.0, r.steepestPercent, 0.5)
        assertTrue(r.warnings.any { it.contains("rises") })
    }

    @Test fun fallingGroundIsReportedButDoesNotWarn() {
        val r = assessRouteTerrain(slope, 0.0 to 0.0, listOf(-30.0 to 0.0))
        assertEquals(3.0, r.maxDropM, 0.01)
        assertEquals(0.0, r.maxRiseM, 1e-9)
        assertTrue(r.warnings.isEmpty())
    }

    @Test fun waypointOutsideTheGridIsFlaggedNotInvented() {
        val r = assessRouteTerrain(flat, 0.0 to 0.0, listOf(500.0 to 0.0))
        assertTrue(r.samplesOutsideGrid > 0)
        assertTrue(r.warnings.any { it.contains("outside the elevation data") })
    }

    @Test fun noWaypointsStillReportsGroundAtHome() {
        val r = assessRouteTerrain(slope, 0.0 to 0.0, emptyList())
        assertEquals(100.0, r.groundAtHomeM!!, 1e-9)
        assertTrue(r.warnings.isEmpty())
    }
}
