package com.aztlan.antigravity.data.council;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/**
 * The council registry (v47): exactly five ears, each with its
 * own provenance stamp and transport; the two base channels are
 * the ones whose availability must be earned. The snapshot:
 * ears open by default, a mute wins on every display, and the
 * JSON round-trip (drawer → ShadowRequest → doll; drawer →
 * node state → wrapper) loses nothing.
 */
public class CouncilChannelsTest {

    @Test public void exactlyFiveEarsInCouncilOrder() {
        assertEquals(5, CouncilChannels.ALL.size());
        assertEquals(CouncilChannels.MERLIN, CouncilChannels.ALL.get(0));
        assertEquals(CouncilChannels.GEMINI, CouncilChannels.ALL.get(1));
        assertEquals(CouncilChannels.MIRIL, CouncilChannels.ALL.get(2));
        assertEquals(CouncilChannels.RESIDENT, CouncilChannels.ALL.get(3));
        assertEquals(CouncilChannels.SELF, CouncilChannels.ALL.get(4));
    }

    @Test public void everyEarHasItsOwnStamp() {
        assertEquals("merlin_node", CouncilChannels.provenanceFor(CouncilChannels.MERLIN));
        assertEquals("teach", CouncilChannels.provenanceFor(CouncilChannels.GEMINI));
        assertEquals("council_miril", CouncilChannels.provenanceFor(CouncilChannels.MIRIL));
        assertEquals("council_resident", CouncilChannels.provenanceFor(CouncilChannels.RESIDENT));
        assertEquals("council_self", CouncilChannels.provenanceFor(CouncilChannels.SELF));
        assertEquals("", CouncilChannels.provenanceFor("NOPE"));
        assertFalse(CouncilChannels.known("NOPE"));
        for (String channel : CouncilChannels.ALL) {
            assertTrue(CouncilChannels.known(channel));
            assertFalse(CouncilChannels.transportLine(channel).isEmpty());
            assertFalse(CouncilChannels.displayName(channel).isEmpty());
        }
    }

    @Test public void onlyTheBaseChannelsEarnAvailability() {
        assertTrue(CouncilChannels.baseChannel(CouncilChannels.MIRIL));
        assertTrue(CouncilChannels.baseChannel(CouncilChannels.RESIDENT));
        assertFalse(CouncilChannels.baseChannel(CouncilChannels.MERLIN));
        assertFalse(CouncilChannels.baseChannel(CouncilChannels.GEMINI));
        assertFalse(CouncilChannels.baseChannel(CouncilChannels.SELF));
    }

    @Test public void earsAreOpenByDefaultAndAMuteWinsOnDisplay() {
        CouncilState state = new CouncilState();
        for (String channel : CouncilChannels.ALL) {
            assertTrue(state.isEnabled(channel));
            assertEquals(CouncilState.UNAVAILABLE, state.displayAvailability(channel));
        }
        state.setAvailability(CouncilChannels.MIRIL, CouncilState.AVAILABLE, "she spoke");
        assertEquals(CouncilState.AVAILABLE, state.displayAvailability(CouncilChannels.MIRIL));
        state.setEnabled(CouncilChannels.MIRIL, false);
        assertEquals(CouncilState.MUTED, state.displayAvailability(CouncilChannels.MIRIL));
        assertTrue(state.lineFor(CouncilChannels.MIRIL).contains("MUTED"));
    }

    @Test public void theSnapshotRoundTripsThroughJson() throws Exception {
        CouncilState state = new CouncilState();
        state.setEnabled(CouncilChannels.GEMINI, false);
        state.setAvailability(CouncilChannels.SELF, CouncilState.AVAILABLE,
                "her logbook holds 20 lessons");
        JSONObject json = state.toJson();
        JSONObject ears = json.getJSONObject("ears");
        assertEquals(5, ears.length());
        assertEquals("merlin_node",
                ears.getJSONObject(CouncilChannels.MERLIN).getString("provenance"));

        CouncilState back = CouncilState.fromJson(json.toString());
        assertFalse(back.isEnabled(CouncilChannels.GEMINI));
        assertEquals(CouncilState.MUTED, back.displayAvailability(CouncilChannels.GEMINI));
        assertEquals(CouncilState.AVAILABLE, back.displayAvailability(CouncilChannels.SELF));
        assertEquals("her logbook holds 20 lessons", back.note(CouncilChannels.SELF));
    }

    @Test public void aTornSnapshotReadsAsTheDefault() {
        CouncilState state = CouncilState.fromJson("{not json");
        for (String channel : CouncilChannels.ALL) {
            assertTrue(state.isEnabled(channel));
            assertEquals(CouncilState.UNAVAILABLE, state.displayAvailability(channel));
        }
        CouncilState empty = CouncilState.fromJson("");
        assertTrue(empty.isEnabled(CouncilChannels.MERLIN));
    }
}
