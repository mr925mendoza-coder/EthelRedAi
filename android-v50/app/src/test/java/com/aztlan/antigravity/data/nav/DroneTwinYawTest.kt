package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class DroneTwinYawTest {
    @Test fun yawWrapAcrossPositiveBoundaryIsSmallPositiveTurn() {
        assertEquals(2, DroneTwin.shortestYawDelta(179, -179))
    }

    @Test fun yawWrapAcrossNegativeBoundaryIsSmallNegativeTurn() {
        assertEquals(-2, DroneTwin.shortestYawDelta(-179, 179))
    }

    @Test fun ordinaryYawChangeIsPreserved() {
        assertEquals(15, DroneTwin.shortestYawDelta(20, 35))
    }
}
