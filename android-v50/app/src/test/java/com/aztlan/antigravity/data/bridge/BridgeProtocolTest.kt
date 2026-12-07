package com.aztlan.antigravity.data.bridge

import com.aztlan.antigravity.data.gemini.FlightAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bridge command-coverage contract (Mar's topology, 2026-12-04):
 * Phone B must be able to do EVERYTHING the manual controller on
 * Phone A can do. These tests pin the bridge vocabulary against the
 * app's own FlightAction set so the two can never drift apart
 * silently again — that drift is exactly how ARM and RTL went missing
 * from the bridge while the local panel had them all along.
 */
class BridgeProtocolTest {

    @Test fun everyFlightActionHasABridgeWord() {
        for (action in FlightAction.values()) {
            val word = BridgeProtocol.FLIGHT_ACTION_WORDS[action.name]
            assertTrue("FlightAction.${action.name} has no bridge word", word != null)
            assertTrue(
                "bridge word '$word' for ${action.name} is not in BridgeProtocol.COMMANDS",
                word in BridgeProtocol.COMMANDS
            )
        }
        // And the map carries nothing the enum does not have.
        assertEquals(FlightAction.values().size, BridgeProtocol.FLIGHT_ACTION_WORDS.size)
    }

    @Test fun bridgeVocabularyIsExactlyTheManualSet() {
        // The full manual command set: the five FlightActions plus the
        // manual panel's hover and gyro calibrate. Nothing less (Phone B
        // must control the manual controller completely), nothing more
        // (no invented commands).
        assertEquals(
            setOf("takeoff", "land", "rtl", "arm", "hover", "emergency", "calibrate"),
            BridgeProtocol.COMMANDS
        )
    }

    @Test fun modeVocabularyMatchesTheManualLaneSwitches() {
        assertEquals(setOf("speed", "headless"), BridgeProtocol.MODES)
    }

    @Test fun protocolIdentityIsUnchanged() {
        // Duplicated in the client by design; change both or neither.
        assertEquals("7d4f2a10-9c3b-4e8a-b5d1-2f6a8c0e5d42", BridgeProtocol.SERVICE_UUID)
        assertEquals("EthelRedStickBridge", BridgeProtocol.SERVICE_NAME)
        assertEquals(200L, BridgeProtocol.HEARTBEAT_MS)
        assertEquals(700L, BridgeProtocol.LINK_DEAD_MS)
    }

    @Test fun stateLineCarriesTheWholeSnapshot() {
        val line = BridgeProtocol.buildStateLine(
            BridgeProtocol.StatePacket(
                lane = "tello", connected = true, armed = true, flying = true,
                batteryPercent = 87, heightCm = 120, floor = "AGENT",
                lastCmd = "takeoff", note = "Airborne. Sticks are live."
            )
        )
        assertTrue(line.startsWith("{\"st\":1"))
        assertTrue(line.contains("\"lane\":\"tello\""))
        assertTrue(line.contains("\"conn\":1"))
        assertTrue(line.contains("\"arm\":1"))
        assertTrue(line.contains("\"fly\":1"))
        assertTrue(line.contains("\"bat\":87"))
        assertTrue(line.contains("\"hcm\":120"))
        assertTrue(line.contains("\"floor\":\"AGENT\""))
        assertTrue(line.contains("\"last\":\"takeoff\""))
        assertTrue(line.contains("\"note\":\"Airborne. Sticks are live.\""))
        assertTrue(line.endsWith("}"))
    }

    @Test fun stateLineEscapesQuotesAndBackslashes() {
        val line = BridgeProtocol.buildStateLine(
            BridgeProtocol.StatePacket(note = "she said \"hold\" \\ now")
        )
        assertTrue(line.contains("she said \\\"hold\\\" \\\\ now"))
        assertFalse(line.contains("\n"))
    }

    @Test fun stateLineDefaultsSayNoLane() {
        val line = BridgeProtocol.buildStateLine(BridgeProtocol.StatePacket())
        assertTrue(line.contains("\"lane\":\"none\""))
        assertTrue(line.contains("\"conn\":0"))
        assertTrue(line.contains("\"bat\":-1"))
    }

    @Test fun livenessIsTimestampMath() {
        assertTrue(BridgeProtocol.linkAlive(1_000L, 1_700L))
        assertFalse(BridgeProtocol.linkAlive(1_000L, 1_701L))
        assertFalse(BridgeProtocol.linkAlive(0L, 100L))
    }

    @Test fun sticksClampToTheWireRange() {
        assertEquals(100, BridgeProtocol.clampStick(140))
        assertEquals(-100, BridgeProtocol.clampStick(-140))
        assertEquals(42, BridgeProtocol.clampStick(42))
    }
}
