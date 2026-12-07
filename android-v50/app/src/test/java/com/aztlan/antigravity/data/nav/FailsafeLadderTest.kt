package com.aztlan.antigravity.data.nav

import com.aztlan.antigravity.data.nav.FailsafeLadder.Floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fleet 0.1.31: the floors resolve in doctrine order — landing, watchdog, manual, agent, stream, ground. */
class FailsafeLadderTest {

    private val never = Long.MAX_VALUE

    @Test fun floorsResolveInOrder() {
        assertEquals(Floor.GROUND, FailsafeLadder.floor(false, false, false, never, never))
        assertEquals(Floor.LANDING, FailsafeLadder.floor(true, true, true, 0, 0))
        assertEquals(Floor.WATCHDOG, FailsafeLadder.floor(true, false, true, 0, 0))
        assertEquals(Floor.MANUAL, FailsafeLadder.floor(true, false, false, 100, 100))
        assertEquals(Floor.AGENT, FailsafeLadder.floor(true, false, false, never, 100))
        assertEquals(Floor.STREAM, FailsafeLadder.floor(true, false, false, never, never))
    }

    @Test fun grabWindowBoundaries() {
        assertTrue(FailsafeLadder.pilotHasSticks(FailsafeLadder.MANUAL_FRESH_MS))
        assertFalse(FailsafeLadder.pilotHasSticks(FailsafeLadder.MANUAL_FRESH_MS + 1))
    }
}
