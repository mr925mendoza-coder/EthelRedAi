package com.aztlan.antigravity.data.node;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.aztlan.antigravity.data.brain.FlightToolGate;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Merlin Node's core (v46): command documents parse into the
 * closed vocabulary or are refused in words; stick frames are
 * refused BY SHAPE before any routing; the MLM seat verdict never
 * substitutes another brain; routing passes through the same
 * FlightToolGate a brain turn uses (its emergency discipline
 * included); every document out carries the merlin_node
 * provenance stamp.
 */
public class MerlinNodeCoreTest {

    private static String doc(String name) {
        return "{\"id\":\"cmd-1\",\"type\":\"command\",\"name\":\"" + name + "\","
                + "\"args\":{},\"words\":\"" + name + "\",\"provenance\":\"merlin_node\"}";
    }

    @Test public void aClosedVocabularyCommandParses() {
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(doc("takeoff"));
        assertEquals(MerlinNodeCore.Parsed.Kind.COMMAND, parsed.kind);
        assertEquals("takeoff", parsed.call.getToolId());
        assertEquals("cmd-1", parsed.id);
    }

    @Test public void aShadowCommandParses() {
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(doc("shadow_library_status"));
        assertEquals(MerlinNodeCore.Parsed.Kind.COMMAND, parsed.kind);
        assertEquals(MerlinNodeCore.Routed.Lane.SHADOW,
                MerlinNodeCore.route(parsed.call, "status").lane);
    }

    @Test public void anUnknownNameIsRefused() {
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(doc("self_destruct"));
        assertEquals(MerlinNodeCore.Parsed.Kind.REJECTED, parsed.kind);
        assertTrue(parsed.reason.contains("not in the closed vocabulary"));
    }

    @Test public void stickTypesAreRefusedByShape() {
        for (String type : new String[]{"sticks", "stick_stream", "stream", "axes"}) {
            MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(
                    "{\"id\":\"s1\",\"type\":\"" + type + "\",\"lr\":10,\"fb\":0}");
            assertEquals("type " + type, MerlinNodeCore.Parsed.Kind.STICKS_REJECTED, parsed.kind);
            assertTrue(parsed.reason.contains("stick streams are refused"));
        }
    }

    @Test public void stickKeysAnywhereAreRefusedByShape() {
        // A "command" whose args carry stick axes is a stick frame
        // wearing a command's coat — refused the same way. This is
        // also why the shelf's move_sticks cannot ride the node.
        MerlinNodeCore.Parsed inArgs = MerlinNodeCore.parseCommand(
                "{\"id\":\"s2\",\"type\":\"command\",\"name\":\"move_sticks\","
                        + "\"args\":{\"lr\":10,\"fb\":20,\"ud\":0,\"yaw\":0,\"ms\":500}}");
        assertEquals(MerlinNodeCore.Parsed.Kind.STICKS_REJECTED, inArgs.kind);
        MerlinNodeCore.Parsed atTop = MerlinNodeCore.parseCommand(
                "{\"id\":\"s3\",\"type\":\"command\",\"name\":\"hover\",\"yaw\":15}");
        assertEquals(MerlinNodeCore.Parsed.Kind.STICKS_REJECTED, atTop.kind);
    }

    @Test public void aNonCommandTypeIsRefused() {
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(
                "{\"id\":\"x\",\"type\":\"telemetry\",\"name\":\"takeoff\"}");
        assertEquals(MerlinNodeCore.Parsed.Kind.REJECTED, parsed.kind);
    }

    @Test public void garbageIsRefusedNotGuessed() {
        assertEquals(MerlinNodeCore.Parsed.Kind.REJECTED,
                MerlinNodeCore.parseCommand("not json").kind);
        assertEquals(MerlinNodeCore.Parsed.Kind.REJECTED,
                MerlinNodeCore.parseCommand("").kind);
        assertEquals(MerlinNodeCore.Parsed.Kind.REJECTED,
                MerlinNodeCore.parseCommand(null).kind);
    }

    @Test public void theSeatVerdictMatrix() {
        // Not MLM: refused, naming the seat.
        MerlinNodeCore.Seat elm = MerlinNodeCore.seatVerdict("ELM", true, true);
        assertFalse(elm.live);
        assertTrue(elm.statement.contains("not MLM"));
        // MLM + node off: unavailable, with the door named — and no
        // substitution promised anywhere in the wording.
        MerlinNodeCore.Seat off = MerlinNodeCore.seatVerdict("MLM", false, false);
        assertFalse(off.live);
        assertTrue(off.statement.contains("the Merlin Node is off"));
        assertTrue(off.statement.contains("Settings → LINK"));
        assertTrue(off.statement.contains("no local brain is substituted"));
        // MLM + on + unconnected: unavailable, the card named.
        MerlinNodeCore.Seat dark = MerlinNodeCore.seatVerdict("MLM", true, false);
        assertFalse(dark.live);
        assertTrue(dark.statement.contains("not connected"));
        // MLM + on + connected: live.
        assertTrue(MerlinNodeCore.seatVerdict("MLM", true, true).live);
    }

    @Test public void routingPassesThroughTheGate() {
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(doc("takeoff"));
        MerlinNodeCore.Routed routed = MerlinNodeCore.route(parsed.call, "take off");
        assertEquals(MerlinNodeCore.Routed.Lane.FLIGHT, routed.lane);
        assertTrue(routed.decision instanceof FlightToolGate.Decision.RunCommand);
    }

    @Test public void theGateEmergencyDisciplineAppliesToTheNode() {
        // A node emergency whose operator words do NOT explicitly
        // ask for an emergency stop is refused by the gate — the
        // same discipline as a brain's proposal.
        MerlinNodeCore.Parsed parsed = MerlinNodeCore.parseCommand(
                "{\"id\":\"e1\",\"type\":\"command\",\"name\":\"emergency\","
                        + "\"args\":{},\"words\":\"status report please\"}");
        MerlinNodeCore.Routed routed = MerlinNodeCore.route(parsed.call, parsed.words);
        assertTrue(routed.decision instanceof FlightToolGate.Decision.Refuse);
        // With Mar's explicit emergency words, the gate runs it.
        MerlinNodeCore.Routed allowed = MerlinNodeCore.route(parsed.call, "emergency stop");
        assertTrue(allowed.decision instanceof FlightToolGate.Decision.RunCommand);
    }

    @Test public void documentsOutCarryTheProvenanceStamp() throws Exception {
        JSONObject state = new JSONObject(MerlinNodeCore.stateJson(
                "ethel-node", "MLM", true, "PHONE_A", false, true, 87,
                Arrays.asList("ran: takeoff"), 1234L));
        assertEquals("merlin_node", state.getString("provenance"));
        assertEquals("MLM", state.getString("agent"));
        assertEquals(87, state.getInt("batteryPercent"));

        JSONObject result = new JSONObject(MerlinNodeCore.resultJson(
                "cmd-1", true, Arrays.asList("takeoff sent"), 99L));
        assertEquals("merlin_node", result.getString("provenance"));
        assertEquals("MLM", result.getString("agent"));
        assertTrue(result.getBoolean("ok"));
    }

    @Test public void idsAreFreshOnce() {
        List<String> seen = new ArrayList<>();
        assertTrue(MerlinNodeCore.isFresh("a", seen));
        assertFalse(MerlinNodeCore.isFresh("a", seen));
        assertTrue(MerlinNodeCore.isFresh("b", seen));
        // Empty ids are never deduped (nothing to address a result to twice).
        assertTrue(MerlinNodeCore.isFresh("", seen));
        assertTrue(MerlinNodeCore.isFresh("", seen));
    }
}
