package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Test

/** Fleet 0.1.30: the dead man's switch decides by the gap, and only while flying. */
class ControlWatchdogTest {

    private val w = ControlWatchdog()

    @Test fun groundedNeverActs() {
        assertEquals(ControlWatchdog.Action.NONE, w.decide(false, 999_999))
    }

    @Test fun healthyLoopIsLeftAlone() {
        assertEquals(ControlWatchdog.Action.NONE, w.decide(true, 100))
        assertEquals(ControlWatchdog.Action.NONE, w.decide(true, ControlWatchdog.HOVER_AFTER_MS))
    }

    @Test fun stallHoversThenLands() {
        assertEquals(ControlWatchdog.Action.HOVER, w.decide(true, ControlWatchdog.HOVER_AFTER_MS + 1))
        assertEquals(ControlWatchdog.Action.HOVER, w.decide(true, ControlWatchdog.LAND_AFTER_MS))
        assertEquals(ControlWatchdog.Action.LAND, w.decide(true, ControlWatchdog.LAND_AFTER_MS + 1))
    }
}
