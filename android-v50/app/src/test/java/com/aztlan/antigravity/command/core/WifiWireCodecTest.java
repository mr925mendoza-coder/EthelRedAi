package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.MessageType;
import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import org.junit.Test;

import javax.crypto.SecretKey;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Socket-free coverage of the Wi-Fi wire path (V1.4.2): the exact
 * encode/decode the TCP transport uses, plus full Pilot validation of a
 * message that came "off the wire." Runs in any environment, including
 * sandboxes that block raw TCP (where WifiTransportTest skips itself).
 */
public class WifiWireCodecTest {

    private static final String KEY_HEX =
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";
    private static final String WRONG_KEY_HEX =
            "ff0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";
    private static final long NOW = 1_800_000_000_000L;

    @Test public void wireRoundTripStatusAcceptedByPilot() {
        SecretKey key = LabPairingKey.fromHex(KEY_HEX);
        PilotAgent pilot = new PilotAgent("pilot-001", 7L);
        pilot.setPairingKey(key);

        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.STATUS_REQUEST, NOW, NOW + 60_000, 1, new LinkedHashMap<>());
        msg.sign(key);

        String line = WifiWireCodec.encodeRequest(msg, key);
        assertTrue(line.startsWith("REQ1:"));
        RedEyeMessage decoded = WifiWireCodec.decodeRequest(line, key);
        PilotAgent.Result result = pilot.receive(decoded, NOW, null);
        assertTrue(result.accepted);

        String respLine = WifiWireCodec.encodeResponse(result, key);
        assertTrue(respLine.startsWith("RESP1:"));
        PilotAgent.Result back = WifiWireCodec.decodeResponse(respLine, key);
        assertTrue(back.accepted);
        assertEquals(result.code, back.code);
    }

    @Test public void wireRoundTripMissionAccepted() {
        SecretKey key = LabPairingKey.fromHex(KEY_HEX);
        PilotAgent pilot = new PilotAgent("pilot-001", 7L);
        pilot.setPairingKey(key);
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("mission_id", "mission-wire-1");
        payload.put("task", "SITE_PHOTO_SURVEY_SIMULATION");
        payload.put("execution_mode", "SIMULATION_ONLY");
        payload.put("requires_operator_approval", "true");
        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.MISSION_REQUEST, NOW, NOW + 60_000, 1, payload);
        msg.sign(key);
        RedEyeMessage decoded = WifiWireCodec.decodeRequest(
                WifiWireCodec.encodeRequest(msg, key), key);
        assertTrue(pilot.receive(decoded, NOW, null).accepted);
    }

    @Test public void wrongKeyCannotDecryptFrame() {
        SecretKey key = LabPairingKey.fromHex(KEY_HEX);
        SecretKey wrong = LabPairingKey.fromHex(WRONG_KEY_HEX);
        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.STATUS_REQUEST, NOW, NOW + 60_000, 1, new LinkedHashMap<>());
        msg.sign(key);
        String line = WifiWireCodec.encodeRequest(msg, key);
        try {
            WifiWireCodec.decodeRequest(line, wrong);
            fail("AES-GCM must reject a frame encrypted under another key");
        } catch (IllegalArgumentException expected) {
            // expected: GCM integrity check fails
        }
    }

    @Test public void tamperedPayloadAfterWireDecodeRejected() {
        SecretKey key = LabPairingKey.fromHex(KEY_HEX);
        PilotAgent pilot = new PilotAgent("pilot-001", 7L);
        pilot.setPairingKey(key);
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("mission_id", "mission-wire-2");
        payload.put("task", "SITE_PHOTO_SURVEY_SIMULATION");
        payload.put("execution_mode", "SIMULATION_ONLY");
        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.MISSION_REQUEST, NOW, NOW + 60_000, 1, payload);
        msg.sign(key);
        RedEyeMessage decoded = WifiWireCodec.decodeRequest(
                WifiWireCodec.encodeRequest(msg, key), key);
        Map<String, String> tampered = new LinkedHashMap<>(decoded.payload);
        tampered.put("task", "SOMETHING_ELSE");
        RedEyeMessage evil = new RedEyeMessage(decoded, tampered, "tampered-wire-1");
        PilotAgent.Result r = pilot.receive(evil, NOW, null);
        assertFalse(r.accepted);
        assertEquals("REJECTED_UNAUTHENTICATED", r.code);
    }
}
