package com.aztlan.antigravity.data.bridge

import com.aztlan.antigravity.data.fleet.GamepadGate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v43 stick / manual-takeover path tests at the pure layer — the
 * trace behind Mar's v39 field report ("the joysticks did not
 * control it; the manual takeover didn't work"):
 *
 *   dashboard sticks → BridgeClient stream → bridge →
 *   FlightBridgeServer.apply (BridgeGate) → BridgeApply → lanes,
 *   and the takeover gates (GamepadGate over the FleetNodes
 *   manual handoff; ModeLanding's handoff coupling).
 *
 * v42 wired the bridge gates (covered here as regression pins);
 * v43's defect was in the LANDING: it changed controlMode
 * without moving the FleetNodes manual handoff the gamepad gate
 * reads. These tests pin the coupling both ways.
 */
class StickTakeoverPathTest {

    // --- the bridge stream: only the commander seat commands -------------------

    @Test
    fun commanderAxesRideTheStreamOtherPlacesStreamNeutral() {
        assertArrayEquals(
            intArrayOf(10, -20, 30, -40),
            BridgeGate.streamAxes(PhonePlace.PHONE_B, linkedOut = true, 10, -20, 30, -40)
        )
        assertArrayEquals(
            intArrayOf(0, 0, 0, 0),
            BridgeGate.streamAxes(PhonePlace.PHONE_A, linkedOut = true, 10, -20, 30, -40)
        )
        assertArrayEquals(
            intArrayOf(0, 0, 0, 0),
            BridgeGate.streamAxes(PhonePlace.UNSET, linkedOut = true, 10, -20, 30, -40)
        )
        assertArrayEquals(
            intArrayOf(0, 0, 0, 0),
            BridgeGate.streamAxes(PhonePlace.PHONE_B, linkedOut = false, 10, -20, 30, -40)
        )
    }

    // --- the apply step: only PHONE A with a commander linked applies -----------

    @Test
    fun applyGateNeedsPhoneAAndALinkedCommander() {
        assertTrue(BridgeGate.mayApply(PhonePlace.PHONE_A, commanderLinked = true))
        assertFalse(BridgeGate.mayApply(PhonePlace.PHONE_A, commanderLinked = false))
        assertFalse(BridgeGate.mayApply(PhonePlace.PHONE_B, commanderLinked = true))
        assertFalse(BridgeGate.mayApply(PhonePlace.UNSET, commanderLinked = true))
    }

    // --- the gamepad gate: it reads the manual handoff, not the mode word --------

    @Test
    fun gamepadSticksFollowTheManualHandoff() {
        assertTrue(GamepadGate.sticksAllowed(GamepadGate.PHONE_SLOT))
        assertFalse(GamepadGate.sticksAllowed(null))
        assertFalse(GamepadGate.sticksAllowed(1))
        assertFalse(GamepadGate.sticksAllowed(3))
        // Buttons follow the same handoff; only the emergency key bypasses it.
        assertTrue(GamepadGate.keyAllowed(isEmergencyKey = false, manualSlot = 0))
        assertFalse(GamepadGate.keyAllowed(isEmergencyKey = false, manualSlot = null))
        assertTrue(GamepadGate.keyAllowed(isEmergencyKey = true, manualSlot = null))
    }

    // --- v43's fix: the landing and the handoff are one act -----------------------

    @Test
    fun landingMovesTheHandoffWithTheMode() {
        assertEquals(
            ModeLanding.Handoff.GRANT_MANUAL,
            ModeLanding.handoffFor(ModeLanding.landingMode(linked = true, hasKey = false))
        )
        assertEquals(
            ModeLanding.Handoff.RELEASE_MANUAL,
            ModeLanding.handoffFor(ModeLanding.landingMode(linked = true, hasKey = true))
        )
        assertEquals(ModeLanding.Handoff.NONE, ModeLanding.handoffFor(null))
        assertEquals(ModeLanding.Handoff.NONE, ModeLanding.handoffFor("AI_MANUAL"))
        assertEquals(
            ModeLanding.Handoff.NONE,
            ModeLanding.handoffFor(ModeLanding.landingMode(linked = false, hasKey = false))
        )
    }

    @Test
    fun landingStillLandsOncePerLink() {
        assertTrue(ModeLanding.shouldLand(wasLinked = false, linkedNow = true))
        assertFalse(ModeLanding.shouldLand(wasLinked = true, linkedNow = true))
        assertFalse(ModeLanding.shouldLand(wasLinked = false, linkedNow = false))
    }
}
