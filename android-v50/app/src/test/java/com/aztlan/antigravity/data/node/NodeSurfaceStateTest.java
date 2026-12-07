package com.aztlan.antigravity.data.node;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.aztlan.antigravity.data.council.CouncilChannels;
import com.aztlan.antigravity.data.council.CouncilState;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/**
 * The v47 state document — the wrapper's whole surface: beside
 * the v46 heartbeat it carries the council snapshot (the five
 * ears), the big sandbox's tail, the backup's last-run line and
 * the active agent. A torn council snapshot degrades to an empty
 * council object, never to a torn document; the v46 shape is
 * untouched underneath.
 */
public class NodeSurfaceStateTest {

    private String surface(CouncilState council) {
        return MerlinNodeCore.stateJson(
                "ethel-node", "MLM", true, "PHONE_A", true, false, 87,
                Arrays.asList("ran: takeoff"),
                council == null ? null : council.toJson().toString(),
                Arrays.asList("[SELF] Ethel (herself): debriefed"),
                "backup: shipped to Drive at 21:02", 1_700_000_000_000L);
    }

    @Test public void theSurfaceCarriesEarsSandboxBackupAndAgent() throws Exception {
        CouncilState council = new CouncilState();
        council.setEnabled(CouncilChannels.MIRIL, true);
        council.setAvailability(CouncilChannels.MIRIL, CouncilState.UNAVAILABLE,
                "no word from the base yet");
        JSONObject json = new JSONObject(surface(council));
        assertEquals("v47", json.getString("surface"));
        assertEquals("MLM", json.getString("agent"));
        assertEquals("backup: shipped to Drive at 21:02", json.getString("backup"));
        assertEquals(1, json.getJSONArray("sandboxTail").length());
        assertTrue(json.getJSONArray("sandboxTail").getString(0).contains("[SELF]"));
        JSONObject ears = json.getJSONObject("council").getJSONObject("ears");
        assertEquals(5, ears.length());
        assertEquals("unavailable",
                ears.getJSONObject(CouncilChannels.MIRIL).getString("availability"));
        assertEquals("merlin_node",
                ears.getJSONObject(CouncilChannels.MERLIN).getString("provenance"));
        // The v46 heartbeat rides underneath, unchanged.
        assertEquals("ethel-node", json.getString("node"));
        assertEquals(87, json.getInt("batteryPercent"));
        assertEquals("merlin_node", json.getString("provenance"));
    }

    @Test public void aMutedEarReadsMutedOnTheSurface() throws Exception {
        CouncilState council = new CouncilState();
        council.setEnabled(CouncilChannels.GEMINI, false);
        JSONObject ears = new JSONObject(surface(council))
                .getJSONObject("council").getJSONObject("ears");
        assertFalse(ears.getJSONObject(CouncilChannels.GEMINI).getBoolean("enabled"));
        assertEquals("muted",
                ears.getJSONObject(CouncilChannels.GEMINI).getString("availability"));
    }

    @Test public void absentSurfaceInputsRideAsEmptyNeverInvented() throws Exception {
        JSONObject json = new JSONObject(MerlinNodeCore.stateJson(
                "ethel-node", "ELM", false, "", false, false, -1,
                Collections.emptyList(), null, null, null, 5L));
        assertEquals(0, json.getJSONObject("council").length());
        assertEquals(0, json.getJSONArray("sandboxTail").length());
        assertEquals("", json.getString("backup"));
    }

    @Test public void aTornCouncilSnapshotDegradesToAnEmptyCouncil() throws Exception {
        JSONObject json = new JSONObject(MerlinNodeCore.stateJson(
                "ethel-node", "MLM", true, "", false, false, -1,
                Collections.emptyList(), "{torn", null, "", 5L));
        assertEquals(0, json.getJSONObject("council").length());
        assertEquals("MLM", json.getString("agent"));
    }
}
