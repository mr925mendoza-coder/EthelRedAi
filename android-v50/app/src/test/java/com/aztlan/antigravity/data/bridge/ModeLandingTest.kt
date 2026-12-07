package com.aztlan.antigravity.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mode landing after linking (v42 wiring fix; the law is Mar's,
 * 2026-12-03): the phone WITH the API key lands in AI CONTROL, the
 * phone WITHOUT it lands in manual CONTROLLER — once, on the
 * link's rising edge. In v39–v41 no landing existed at all:
 * controlMode changed only from the rail buttons.
 */
class ModeLandingTest {

    @Test fun keyPhoneLandsInAiControl() {
        assertEquals("AI", ModeLanding.landingMode(linked = true, hasKey = true))
    }

    @Test fun keylessPhoneLandsInManualController() {
        assertEquals("MANUAL", ModeLanding.landingMode(linked = true, hasKey = false))
    }

    @Test fun noLinkNoLanding() {
        assertNull(ModeLanding.landingMode(linked = false, hasKey = true))
        assertNull(ModeLanding.landingMode(linked = false, hasKey = false))
    }

    @Test fun aiManualIsNeverALandingTarget() {
        // AI MANUAL is entered by its own rail button only.
        for (linked in listOf(true, false)) for (key in listOf(true, false)) {
            val landed = ModeLanding.landingMode(linked, key)
            assertTrue(landed == null || landed == "AI" || landed == "MANUAL")
        }
    }

    @Test fun landingHappensOncePerLinkOnTheRisingEdge() {
        assertTrue(ModeLanding.shouldLand(wasLinked = false, linkedNow = true))
        assertFalse(ModeLanding.shouldLand(wasLinked = true, linkedNow = true))
        assertFalse(ModeLanding.shouldLand(wasLinked = false, linkedNow = false))
        assertFalse(ModeLanding.shouldLand(wasLinked = true, linkedNow = false))
    }
}
