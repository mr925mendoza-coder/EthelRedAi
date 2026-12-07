package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.bridge.BridgeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dispatcher's tool-shelf coverage contract: every command
 * reachable by voice today is reachable as a tool.
 *
 * The shelf is pinned against HER OWN vocabularies, the same way
 * BridgeProtocolTest pins the bridge against FlightAction:
 *   - the shelf's command tools are EXACTLY BridgeProtocol.COMMANDS
 *     (the full manual set BridgeApply dispatches);
 *   - every FlightAction bridge word is on the shelf;
 *   - the shelf's mode tools are EXACTLY BridgeProtocol.MODES;
 *   - the direction tools carry BridgeWords' own pulse vectors —
 *     the same sticks her offline word parser already flies;
 *   - every tool id resolves through FunctionCallBridge (the parser
 *     can never name a tool the shelf doesn't have, and the shelf
 *     never declares a tool the parser can't resolve).
 */
class FlightToolShelfCoverageTest {

    @Test fun shelfCommandsAreExactlyTheBridgeCommands() {
        assertEquals(BridgeProtocol.COMMANDS, FlightToolShelf.commandWordsCovered())
    }

    @Test fun everyFlightActionBridgeWordIsOnTheShelf() {
        for ((action, word) in BridgeProtocol.FLIGHT_ACTION_WORDS) {
            assertTrue(
                "FlightAction $action (bridge word '$word') is not a shelf tool",
                word in FlightToolShelf.commandWordsCovered()
            )
        }
    }

    @Test fun shelfModesAreExactlyTheBridgeModes() {
        assertEquals(BridgeProtocol.MODES, FlightToolShelf.modeNamesCovered())
    }

    @Test fun directionPulsesMatchBridgeWordsVectors() {
        // BridgeWords.hear's own vectors (data/bridge/BridgeWords.kt):
        // forward (0,30,0,0,1500) back (0,-30,0,0) left (-30,0,0,0)
        // right (30,0,0,0) up (0,0,30,0) down (0,0,-30,0) turn (0,0,0,40,1200).
        val expected = mapOf(
            "fly_forward" to FlightToolShelf.Pulse(0, 30, 0, 0, 1500),
            "fly_back" to FlightToolShelf.Pulse(0, -30, 0, 0, 1500),
            "fly_left" to FlightToolShelf.Pulse(-30, 0, 0, 0, 1500),
            "fly_right" to FlightToolShelf.Pulse(30, 0, 0, 0, 1500),
            "fly_up" to FlightToolShelf.Pulse(0, 0, 30, 0, 1500),
            "fly_down" to FlightToolShelf.Pulse(0, 0, -30, 0, 1500),
            "turn" to FlightToolShelf.Pulse(0, 0, 0, 40, 1200)
        )
        for ((id, pulse) in expected) {
            val tool = FlightToolShelf.tool(id)
            assertNotNull("missing direction tool $id", tool)
            assertEquals("pulse for $id", pulse, tool!!.pulse)
        }
    }

    @Test fun everyToolIdResolvesThroughTheParser() {
        for (tool in FlightToolShelf.tools()) {
            assertEquals(
                "tool ${tool.id} does not resolve through FunctionCallBridge",
                tool.id, FunctionCallBridge.resolveToolId(tool.id)
            )
        }
    }

    @Test fun naturalAliasesResolveToShelfTools() {
        assertEquals("takeoff", FunctionCallBridge.resolveToolId("take_off"))
        assertEquals("rtl", FunctionCallBridge.resolveToolId("return_to_launch"))
        assertEquals("rtl", FunctionCallBridge.resolveToolId("come_home"))
        assertEquals("emergency", FunctionCallBridge.resolveToolId("emergency_stop"))
        assertEquals("fly_up", FunctionCallBridge.resolveToolId("climb"))
        assertEquals("hover", FunctionCallBridge.resolveToolId("hold_position"))
    }

    @Test fun nativeDeclarationsCarryEveryTool() {
        val prompt = FlightToolShelf.buildNativeDeclarationPrompt()
        for (tool in FlightToolShelf.tools()) {
            assertTrue(
                "native declaration prompt is missing ${tool.functionName}",
                prompt.contains("\"name\":\"${tool.functionName}\"")
            )
        }
        assertTrue(prompt.contains("<start_function_declaration>"))
        assertTrue(prompt.contains("<end_function_declaration>"))
    }

    @Test fun moveSticksDeclarationCarriesAllFiveArguments() {
        val tool = FlightToolShelf.tool("move_sticks")!!
        val json = FlightToolShelf.declarationJson(tool)
        for (arg in listOf("lr", "fb", "ud", "yaw", "ms")) {
            assertTrue("move_sticks declaration missing $arg", json.contains("\"$arg\""))
        }
    }

    @Test fun modeDeclarationsRequireAValue() {
        for (id in listOf("set_speed", "set_headless")) {
            val json = FlightToolShelf.declarationJson(FlightToolShelf.tool(id)!!)
            assertTrue("$id must declare a value property", json.contains("\"value\""))
            assertTrue("$id must require the value", json.contains("\"required\":[\"value\"]"))
        }
    }

    @Test fun shelfSizeIsTheFullRepertoire() {
        // 7 bridge commands + 7 named directions + move_sticks + 2 modes.
        assertEquals(17, FlightToolShelf.tools().size)
    }
}
