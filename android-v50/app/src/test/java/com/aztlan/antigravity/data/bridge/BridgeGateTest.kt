package com.aztlan.antigravity.data.bridge

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bridge gates at the steps the law puts them on (v42 wiring
 * fix). v39–v41 had the decisions (BridgePlace.canApply /
 * canCommand) but wired the apply decision NOWHERE and the command
 * decision only into one panel's buttons. These tests pin the
 * decisions BridgeGate carries into FlightBridgeServer.apply and
 * BridgeClient's senders:
 *   - only PHONE A + a linked commander applies; B never, UNSET never;
 *   - only PHONE B + linked out commands; the stream from any
 *     other place carries NEUTRAL axes (a pause, not a death);
 *   - the refusal is stated in words, never silent.
 */
class BridgeGateTest {

    @Test fun onlyPhoneAWithACommanderLinkedApplies() {
        assertTrue(BridgeGate.mayApply(PhonePlace.PHONE_A, commanderLinked = true))
        assertFalse(BridgeGate.mayApply(PhonePlace.PHONE_A, commanderLinked = false))
        assertFalse(BridgeGate.mayApply(PhonePlace.PHONE_B, commanderLinked = true))
        assertFalse(BridgeGate.mayApply(PhonePlace.PHONE_B, commanderLinked = false))
        assertFalse(BridgeGate.mayApply(PhonePlace.UNSET, commanderLinked = true))
    }

    @Test fun onlyPhoneBLinkedOutCommands() {
        assertTrue(BridgeGate.mayCommand(PhonePlace.PHONE_B, linkedOut = true))
        assertFalse(BridgeGate.mayCommand(PhonePlace.PHONE_B, linkedOut = false))
        assertFalse(BridgeGate.mayCommand(PhonePlace.PHONE_A, linkedOut = true))
        assertFalse(BridgeGate.mayCommand(PhonePlace.UNSET, linkedOut = true))
    }

    @Test fun commanderAxesPassThroughUnchanged() {
        assertArrayEquals(
            intArrayOf(10, -20, 30, -40),
            BridgeGate.streamAxes(PhonePlace.PHONE_B, true, 10, -20, 30, -40)
        )
    }

    @Test fun nonCommanderStreamIsNeutralButAlive() {
        // The stream is the heartbeat: it must keep flowing (zeros),
        // never stop and never carry a command.
        assertArrayEquals(intArrayOf(0, 0, 0, 0), BridgeGate.streamAxes(PhonePlace.PHONE_A, true, 10, -20, 30, -40))
        assertArrayEquals(intArrayOf(0, 0, 0, 0), BridgeGate.streamAxes(PhonePlace.UNSET, true, 10, -20, 30, -40))
        assertArrayEquals(intArrayOf(0, 0, 0, 0), BridgeGate.streamAxes(PhonePlace.PHONE_B, false, 10, -20, 30, -40))
    }

    @Test fun refusalIsStatedAndNamesThePlace() {
        val note = BridgeGate.refusalNote(PhonePlace.PHONE_B)
        assertTrue(note.contains("NOT applied"))
        assertTrue(note.contains("PHONE_B"))
        assertTrue(note.contains("only PHONE A applies"))
        assertTrue(BridgeGate.refusalNote(PhonePlace.UNSET).contains("UNSET"))
    }
}
