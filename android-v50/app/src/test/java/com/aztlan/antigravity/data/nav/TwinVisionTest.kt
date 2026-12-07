package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fleet 0.1.28 wiring pass: the look-back geometry, the pin-flight control maths, and the refusal gate. */
class TwinVisionTest {

    @Test fun bearingAtFrameCentreIsThePhoneHeading() {
        val o = TwinVision.observe(100.0, 3, 0f, 0f, 0.08)!!
        assertEquals(100.0, o.bearingDeg, 0.01)
        assertNull(o.rangeM) // speck too small to range: bearing only
    }

    @Test fun bearingAtFrameEdgeIsHalfTheFieldOfView() {
        val o = TwinVision.observe(100.0, 3, 1f, 0f, 0.08)!!
        assertEquals(100.0 + TwinVision.DEFAULT_H_FOV_DEG / 2.0, o.bearingDeg, 0.6)
    }

    @Test fun unreliableCompassGivesNoObservation() {
        assertNull(TwinVision.observe(100.0, 0, 0f, 0.05f, 0.08))
    }

    @Test fun calibrationRoundTripsAKnownRange() {
        val scale = TwinVision.solveSizeScale(3.0, 0.05f, 0.08)!!
        val o = TwinVision.observe(0.0, 3, 0f, 0.05f, 0.08, sizeScale = scale)!!
        assertNotNull(o.rangeM)
        assertEquals(3.0, o.rangeM!!, 0.05)
    }

    @Test fun sticksPointTheBodyAtTheTarget() {
        val base = DeadReckoner.offset(37.0, -121.0, 0.0, 0.0)
        val north = DeadReckoner.offset(base.first, base.second, 10.0, 0.0)
        val ahead = TwinControl.sticksTo(base.first, base.second, north.first, north.second, 0.0)
        assertTrue(ahead.fb > 0 && ahead.lr == 0)
        // Facing east, a target due north is on her LEFT: strafe left, no forward.
        val facingEast = TwinControl.sticksTo(base.first, base.second, north.first, north.second, 90.0)
        assertTrue(facingEast.lr < 0 && facingEast.fb == 0)
        // On target: hover.
        assertEquals(TwinControl.Sticks.ZERO,
            TwinControl.sticksTo(base.first, base.second, base.first, base.second, 0.0))
    }

    @Test fun refusalGateSaysNoOutLoud() {
        assertNotNull(TwinControl.refusal(pinActive = false, airborne = true, pinAgeMs = 0, sigmaM = 1.0, maxSigmaM = 6.0))
        assertNotNull(TwinControl.refusal(pinActive = true, airborne = false, pinAgeMs = 0, sigmaM = 1.0, maxSigmaM = 6.0))
        assertNotNull(TwinControl.refusal(pinActive = true, airborne = true, pinAgeMs = 5000, sigmaM = 1.0, maxSigmaM = 6.0))
        assertNotNull(TwinControl.refusal(pinActive = true, airborne = true, pinAgeMs = 0, sigmaM = 9.0, maxSigmaM = 6.0))
        assertNull(TwinControl.refusal(pinActive = true, airborne = true, pinAgeMs = 100, sigmaM = 3.0, maxSigmaM = 6.0))
    }
}
