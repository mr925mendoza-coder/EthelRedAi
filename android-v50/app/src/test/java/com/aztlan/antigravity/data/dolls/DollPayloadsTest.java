package com.aztlan.antigravity.data.dolls;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The dolls' wire language: every payload that crosses a process
 * boundary must round-trip exactly — a snapshot the Shadow builds
 * from must be the snapshot the twin published.
 */
public class DollPayloadsTest {

    @Test
    public void twinSnapshotRoundTripsWithGridAndObstacles() throws Exception {
        DollPayloads.TwinSnapshot snapshot = new DollPayloads.TwinSnapshot();
        snapshot.active = true;
        snapshot.pinLat = 37.5;
        snapshot.pinLon = -122.25;
        snapshot.sigmaM = 4.5;
        snapshot.headingDeg = 123.0;
        snapshot.phoneLat = 37.4999;
        snapshot.phoneLon = -122.2501;
        snapshot.fenceRadiusM = 80.0;
        snapshot.windSpeedMps = 2.5;
        snapshot.windFromDeg = 270.0;
        snapshot.distFromStartM = 42.0;
        snapshot.breach = false;
        snapshot.updatedAtMs = 123456789L;

        DollPayloads.HeightGrid grid = new DollPayloads.HeightGrid();
        grid.rows = 2;
        grid.cols = 3;
        grid.cellSizeM = 10.0;
        grid.heights = new double[]{1, 2, 3, 4, 5, 6};
        snapshot.grid = grid;

        DollPayloads.Obstacle obstacle = new DollPayloads.Obstacle();
        obstacle.name = "barn";
        obstacle.centerEastM = 15.0;
        obstacle.centerNorthM = 5.0;
        obstacle.sizeEastM = 10.0;
        obstacle.sizeNorthM = 8.0;
        obstacle.topM = 12.0;
        snapshot.obstacles.add(obstacle);

        DollPayloads.TwinSnapshot back =
                DollPayloads.TwinSnapshot.fromJson(snapshot.toJson());
        assertTrue(back.active);
        assertEquals(37.5, back.pinLat, 1e-9);
        assertEquals(-122.25, back.pinLon, 1e-9);
        assertEquals(4.5, back.sigmaM, 1e-9);
        assertEquals(80.0, back.fenceRadiusM, 1e-9);
        assertEquals(123456789L, back.updatedAtMs);
        assertTrue(back.grid.usable());
        assertEquals(6, back.grid.heights.length);
        assertEquals(6.0, back.grid.heights[5], 1e-9);
        assertEquals(1, back.obstacles.size());
        assertEquals("barn", back.obstacles.get(0).name);
        assertEquals(12.0, back.obstacles.get(0).topM, 1e-9);
    }

    @Test
    public void malformedGridReadsAsNoGrid() throws Exception {
        JSONObject json = new JSONObject();
        json.put("rows", 3);
        json.put("cols", 3);
        json.put("cellSizeM", 10.0);
        json.put("heights", new org.json.JSONArray().put(1.0).put(2.0)); // too short
        DollPayloads.HeightGrid grid = DollPayloads.HeightGrid.fromJson(json);
        assertFalse(grid.usable());
    }

    @Test
    public void elmPayloadsRoundTrip() throws Exception {
        DollPayloads.ElmRequest request = new DollPayloads.ElmRequest();
        request.phase = "talk";
        request.command = "where is the drone";
        request.talkPrompt = "composed prompt";
        DollPayloads.ElmRequest requestBack = DollPayloads.ElmRequest.fromJson(request.toJson());
        assertEquals("talk", requestBack.phase);
        assertEquals("where is the drone", requestBack.command);
        assertEquals("composed prompt", requestBack.talkPrompt);

        DollPayloads.ElmReply reply = new DollPayloads.ElmReply();
        reply.dispatcherRaw = "<start_function_call>call:takeoff{}<end_function_call>";
        reply.talkerText = "She is 40 metres out.";
        reply.guardDisabled = true;
        DollPayloads.ElmReply replyBack = DollPayloads.ElmReply.fromJson(reply.toJson());
        assertEquals(reply.dispatcherRaw, replyBack.dispatcherRaw);
        assertEquals("She is 40 metres out.", replyBack.talkerText);
        assertTrue(replyBack.guardDisabled);
        assertFalse(replyBack.noBrain);
    }

    @Test
    public void shadowPayloadsRoundTrip() throws Exception {
        DollPayloads.ShadowRequest request = new DollPayloads.ShadowRequest();
        request.kind = DollPayloads.MSG_SHADOW_TOOL;
        request.toolName = "shadow_define_word";
        request.argsJson = "{\"word\":\"sphere\"}";
        request.pilotText = "what is a sphere";
        DollPayloads.ShadowRequest back = DollPayloads.ShadowRequest.fromJson(request.toJson());
        assertEquals(DollPayloads.MSG_SHADOW_TOOL, back.kind);
        assertEquals("shadow_define_word", back.toolName);
        assertEquals("{\"word\":\"sphere\"}", back.argsJson);
        assertEquals("what is a sphere", back.pilotText);

        DollPayloads.ShadowReply reply = new DollPayloads.ShadowReply();
        reply.ok = true;
        reply.lines.add("Sphere — a round solid.");
        reply.lines.add("I hold a verified sphere.");
        DollPayloads.ShadowReply replyBack = DollPayloads.ShadowReply.fromJson(reply.toJson());
        assertTrue(replyBack.ok);
        assertEquals(2, replyBack.lines.size());
        assertEquals("Sphere — a round solid.\nI hold a verified sphere.", replyBack.joined());
    }

    @Test
    public void nullJsonReadsAsDefaults() {
        DollPayloads.TwinSnapshot snapshot = DollPayloads.TwinSnapshot.fromJson(null);
        assertFalse(snapshot.active);
        assertTrue(snapshot.obstacles.isEmpty());
        DollPayloads.ElmReply reply = DollPayloads.ElmReply.fromJson(null);
        assertEquals("", reply.dispatcherRaw);
    }
}
