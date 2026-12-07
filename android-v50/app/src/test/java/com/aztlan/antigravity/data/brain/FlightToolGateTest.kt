package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.bridge.BridgeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The propose/gate split, asserted at the decision layer:
 *
 *   - the brain PROPOSES (a parsed call), FlightToolGate DISPOSES —
 *     a decision's executor fields can only ever carry words from
 *     HER existing vocabularies (BridgeProtocol.COMMANDS / MODES),
 *     stick axes clamped to BridgeProtocol's own range, pulse
 *     durations capped at the brain wire's own 3000 ms;
 *   - FlightToolExec (data/bridge) translates exactly these fields
 *     onto GeminiBrain.Parsed / BridgeApply.mode — the existing
 *     brain-action executor and the ONE apply door. There is no
 *     field in a decision that could reach a drone lane any other
 *     way: ParsedFields IS the whole surface.
 *   - EMERGENCY carries the deterministic door's discipline: the
 *     brain may propose it only when the PILOT's own words were an
 *     explicit emergency ask.
 */
class FlightToolGateTest {

    private fun call(name: String, args: Map<String, String> = emptyMap()): FunctionCallBridge.Call =
        FunctionCallBridge.Call(name, args, FunctionCallBridge.resolveToolId(name))

    private fun decide(name: String, pilot: String? = "take off"): FlightToolGate.Decision =
        FlightToolGate.decide(call(name), pilot)

    // --- commands ------------------------------------------------------

    @Test fun everyShelfCommandBecomesARunCommandWithABridgeWord() {
        for (word in BridgeProtocol.COMMANDS) {
            val pilot = if (word == "emergency") "emergency" else "do it"
            val decision = FlightToolGate.decide(call(word), pilot)
            assertEquals("command $word", FlightToolGate.Decision.RunCommand(word), decision)
            // The decision layer can only emit BridgeApply's vocabulary.
            val fields = FlightToolGate.toParsedFields(decision)!!
            assertTrue(fields.cmd in BridgeProtocol.COMMANDS)
            assertNull(fields.modeName)
        }
    }

    @Test fun emergencyNeedsThePilotsOwnExplicitWords() {
        assertEquals(
            FlightToolGate.Decision.RunCommand("emergency"),
            FlightToolGate.decide(call("emergency"), "emergency")
        )
        assertEquals(
            FlightToolGate.Decision.RunCommand("emergency"),
            FlightToolGate.decide(call("emergency"), "kill it")
        )
        assertEquals(
            FlightToolGate.Decision.RunCommand("emergency"),
            FlightToolGate.decide(call("emergency"), "emergency stop, now")
        )
        val refused = FlightToolGate.decide(call("emergency"), "fly forward a bit")
        assertTrue(refused is FlightToolGate.Decision.Refuse)
        assertTrue((refused as FlightToolGate.Decision.Refuse).reason.contains("EMERGENCY"))
        assertNull(FlightToolGate.toParsedFields(refused))
        // No pilot text at all: also refused.
        assertTrue(FlightToolGate.decide(call("emergency"), null) is FlightToolGate.Decision.Refuse)
    }

    @Test fun pilotAskedEmergencyMatchesTheDeterministicDoorsPatterns() {
        assertTrue(FlightToolGate.pilotAskedEmergency("emergency"))
        assertTrue(FlightToolGate.pilotAskedEmergency("Emergency!"))
        assertTrue(FlightToolGate.pilotAskedEmergency("kill it"))
        assertTrue(FlightToolGate.pilotAskedEmergency("kill the motors"))
        assertTrue(FlightToolGate.pilotAskedEmergency("cut the power"))
        assertTrue(!FlightToolGate.pilotAskedEmergency("land now"))
        assertTrue(!FlightToolGate.pilotAskedEmergency("this is an emergency landing drill"))
        assertTrue(!FlightToolGate.pilotAskedEmergency(null))
    }

    // --- directions + pulses --------------------------------------------

    @Test fun directionToolsBecomeTheirFixedPulses() {
        assertEquals(
            FlightToolGate.Decision.RunPulse(0, 30, 0, 0, 1500),
            decide("fly_forward")
        )
        assertEquals(
            FlightToolGate.Decision.RunPulse(0, 0, 0, 40, 1200),
            decide("turn")
        )
    }

    @Test fun moveSticksClampsAxesAndDurationToTheWireLimits() {
        val decision = FlightToolGate.decide(
            call("move_sticks", mapOf("lr" to "250", "fb" to "-20", "ms" to "99999")), "move"
        )
        assertEquals(FlightToolGate.Decision.RunPulse(100, -20, 0, 0, 3000), decision)
    }

    @Test fun moveSticksDefaultsDurationWhenUnset() {
        val decision = FlightToolGate.decide(call("move_sticks", mapOf("fb" to "30")), "forward")
        assertEquals(FlightToolGate.Decision.RunPulse(0, 30, 0, 0, 1500), decision)
    }

    @Test fun moveSticksAllZeroIsRefused() {
        val decision = FlightToolGate.decide(call("move_sticks", mapOf("lr" to "0")), "move")
        assertTrue(decision is FlightToolGate.Decision.Refuse)
        assertNull(FlightToolGate.toParsedFields(decision))
    }

    // --- modes -----------------------------------------------------------

    @Test fun speedModeAcceptsTheLanesOwnValues() {
        assertEquals(
            FlightToolGate.Decision.RunMode("speed", "fast"),
            FlightToolGate.decide(call("set_speed", mapOf("value" to "fast")), "go fast")
        )
        assertEquals(
            FlightToolGate.Decision.RunMode("speed", "slow"),
            FlightToolGate.decide(call("set_speed", mapOf("value" to "low")), "slow down")
        )
        val fields = FlightToolGate.toParsedFields(
            FlightToolGate.decide(call("set_speed", mapOf("value" to "mid")), "mid")
        )!!
        assertEquals("speed", fields.modeName)
        assertTrue(fields.modeName in BridgeProtocol.MODES)
        assertNull(fields.cmd)
    }

    @Test fun speedModeRefusesInventedValuesAndMissingValues() {
        assertTrue(
            FlightToolGate.decide(call("set_speed", mapOf("value" to "banana")), "banana")
                is FlightToolGate.Decision.Refuse
        )
        assertTrue(
            FlightToolGate.decide(call("set_speed"), "speed")
                is FlightToolGate.Decision.Refuse
        )
    }

    @Test fun headlessModeAcceptsOnOff() {
        assertEquals(
            FlightToolGate.Decision.RunMode("headless", "on"),
            FlightToolGate.decide(call("set_headless", mapOf("value" to "on")), "headless on")
        )
        assertEquals(
            FlightToolGate.Decision.RunMode("headless", "off"),
            FlightToolGate.decide(call("set_headless", mapOf("value" to "false")), "headless off")
        )
        assertTrue(
            FlightToolGate.decide(call("set_headless", mapOf("value" to "maybe")), "maybe")
                is FlightToolGate.Decision.Refuse
        )
    }

    // --- unknown tools + the executor-field surface ----------------------

    @Test fun unknownToolIsRefusedInWordsAndRunsNothing() {
        val decision = FlightToolGate.decide(call("dance"), "dance")
        assertTrue(decision is FlightToolGate.Decision.Refuse)
        assertTrue((decision as FlightToolGate.Decision.Refuse).reason.contains("dance"))
        assertNull(FlightToolGate.toParsedFields(decision))
    }

    @Test fun nullCallIsRefused() {
        assertTrue(FlightToolGate.decide(null, "hi") is FlightToolGate.Decision.Refuse)
    }

    @Test fun pulseFieldsCarryOnlyExecutorInputs() {
        // ParsedFields is the whole surface FlightToolExec translates
        // onto GeminiBrain.Parsed: cmd / lr / fb / ud / yaw / ms for
        // commands and pulses, modeName / modeValue for modes. A
        // pulse decision fills exactly the stick fields.
        val fields = FlightToolGate.toParsedFields(decide("fly_left"))!!
        assertNull(fields.cmd)
        assertEquals(-30, fields.lr)
        assertEquals(0, fields.fb)
        assertEquals(1500L, fields.ms)
        assertNull(fields.modeName)
    }
}
