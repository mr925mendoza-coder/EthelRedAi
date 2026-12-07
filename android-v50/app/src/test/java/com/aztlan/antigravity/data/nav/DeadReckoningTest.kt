package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadReckoningTest {
    private val lat0 = 40.0
    private val lon0 = -105.0

    private fun fresh(): DeadReckoner = DeadReckoner().also { it.start(lat0, lon0, 3.0) }

    @Test fun forwardFacingNorthMovesNorth() {
        val d = fresh()
        repeat(10) { d.stepBody(1.0, 1.0, 0.0, 0.0) }
        assertEquals(10.0, d.distanceFromStartM(), 0.1)
        assertEquals(0.0, DeadReckoner.bearingDeg(lat0, lon0, d.lat, d.lon), 0.5)
    }

    @Test fun forwardFacingEastMovesEast() {
        val d = fresh()
        repeat(10) { d.stepBody(1.0, 1.0, 0.0, 90.0) }
        assertEquals(10.0, d.distanceFromStartM(), 0.1)
        assertEquals(90.0, DeadReckoner.bearingDeg(lat0, lon0, d.lat, d.lon), 0.5)
    }

    @Test fun rightWhileFacingNorthMovesEast() {
        val d = fresh()
        repeat(5) { d.stepBody(1.0, 0.0, 1.0, 0.0) }
        assertEquals(90.0, DeadReckoner.bearingDeg(lat0, lon0, d.lat, d.lon), 0.5)
    }

    @Test fun uncertaintyGrowsWithDistance() {
        val d = fresh()
        val s0 = d.sigmaM
        repeat(10) { d.stepBody(1.0, 1.0, 0.0, 0.0) }
        assertTrue(d.sigmaM > s0 + 1.0)
    }

    @Test fun telemetryGapDoesNotMoveButAdmitsDoubt() {
        val d = fresh()
        val s0 = d.sigmaM
        d.stepBody(3.0, 5.0, 0.0, 0.0)
        assertEquals(0.0, d.distanceFromStartM(), 0.001)
        assertTrue(d.sigmaM > s0)
    }

    @Test fun positionFixPullsPinAndShrinksSigma() {
        val d = fresh()
        repeat(20) { d.stepBody(1.0, 1.0, 0.0, 0.0) }
        val s = d.sigmaM
        val target = DeadReckoner.offset(lat0, lon0, 18.0, 0.0)
        val before = DeadReckoner.distanceM(d.lat, d.lon, target.first, target.second)
        d.correctPosition(target.first, target.second, 1.0)
        assertTrue(DeadReckoner.distanceM(d.lat, d.lon, target.first, target.second) < before)
        assertTrue(d.sigmaM < s)
    }

    @Test fun rangeFixPullsAlongTheLine() {
        val d = fresh()
        repeat(20) { d.stepBody(1.0, 1.0, 0.0, 0.0) } // about 20 m north of the phone
        d.correctRange(lat0, lon0, 15.0, 1.0)
        val r = DeadReckoner.distanceM(lat0, lon0, d.lat, d.lon)
        assertTrue(r < 20.0 && r > 14.0)
    }

    @Test fun bearingFixSlidesPinOntoTheLine() {
        val d = fresh()
        repeat(10) { d.stepBody(1.0, 1.0, 0.0, 90.0) } // 10 m east of the phone
        repeat(10) { d.stepBody(1.0, 1.0, 0.0, 0.0) }  // then 10 m north: pin sits at (10 N, 10 E)
        // the phone says the drone is due north of it (bearing 0): the east offset should shrink
        val before = DeadReckoner.vectorM(lat0, lon0, d.lat, d.lon).second
        d.correctBearing(lat0, lon0, 0.0, 3.0)
        val after = DeadReckoner.vectorM(lat0, lon0, d.lat, d.lon).second
        assertTrue(Math.abs(after) < Math.abs(before))
    }

    @Test fun ringIsClosedAndRoundish() {
        val pts = DeadReckoner.ringPoints(lat0, lon0, 20.0)
        assertEquals(pts.first(), pts.last())
        pts.forEach { assertEquals(20.0, DeadReckoner.distanceM(lat0, lon0, it.first, it.second), 0.3) }
    }
}
