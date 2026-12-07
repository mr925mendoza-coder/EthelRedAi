package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fleet 0.1.29 wind layer: met conversion, correction-residual learning, the lean, forecast discipline. */
class WindEstimatorTest {

    @Test fun windFromNorthBlowsTowardSouth() {
        val v = WindEstimator.vectorFromMet(3.0, 0.0)
        assertEquals(-3.0, v.first, 0.01)
        assertEquals(0.0, v.second, 0.01)
    }

    @Test fun correctionsTeachTheWind() {
        val est = WindEstimator()
        est.noteCorrection(-4.0, 0.0, 4.0, 10_000) // pin kept landing 4 m south of belief, over 4 s
        assertEquals(-1.0, est.northMps, 0.01)
        assertEquals(0.0, est.fromDeg(), 1.0) // a northerly: FROM north
        assertTrue(est.isFresh(15_000))
        assertFalse(est.isFresh(200_000))
    }

    @Test fun leanPointsIntoTheWind() {
        // Air moving south at 2 m/s; facing north, the lean is forward.
        val lean = TwinControl.windLeanSticks(-2.0, 0.0, 0.0)
        assertTrue(lean.fb > 0 && lean.lr == 0)
        // Facing east, north is on her left: the lean strafes left.
        val leanEast = TwinControl.windLeanSticks(-2.0, 0.0, 90.0)
        assertTrue(leanEast.lr < 0 && leanEast.fb == 0)
        assertEquals(TwinControl.Sticks.ZERO, TwinControl.windLeanSticks(0.0, 0.0, 0.0))
    }

    @Test fun forecastThresholds() {
        assertFalse(WindForecast.isWarn(WindForecast.Reading(8.0, 12.0, 270.0, 0L)))
        assertTrue(WindForecast.isWarn(WindForecast.Reading(15.0, 24.0, 270.0, 0L)))
        assertTrue(WindForecast.isNoGo(WindForecast.Reading(22.0, 34.0, 270.0, 0L)))
        assertEquals("west", WindForecast.compass(270.0))
    }
}
