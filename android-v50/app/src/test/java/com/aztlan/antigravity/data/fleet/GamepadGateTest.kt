package com.aztlan.antigravity.data.fleet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamepadGateTest {
    @Test fun sticksIgnoredUnderAi() { assertFalse(GamepadGate.sticksAllowed(null)) }
    @Test fun sticksIgnoredWhenAnotherNodeIsManual() { assertFalse(GamepadGate.sticksAllowed(2)) }
    @Test fun sticksAllowedWhenPhoneNodeIsManual() { assertTrue(GamepadGate.sticksAllowed(0)) }
    @Test fun flightButtonsBlockedUnderAi() { assertFalse(GamepadGate.keyAllowed(false, null)) }
    @Test fun emergencyAlwaysAllowed() { assertTrue(GamepadGate.keyAllowed(true, null)); assertTrue(GamepadGate.keyAllowed(true, 3)) }
}
