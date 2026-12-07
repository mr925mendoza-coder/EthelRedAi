package com.aztlan.antigravity.command;

import com.aztlan.antigravity.command.core.CommandAgent;
import com.aztlan.antigravity.command.core.LocateStatus;
import com.aztlan.antigravity.command.core.PilotAgent;
import com.aztlan.antigravity.command.protocol.MessageType;
import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Acceptance-style tests for the RED EYE simulator core (spec sections 29, 42).
 * These run on the JVM: the core uses no Android APIs.
 */
public class RedEyeProtocolTest {

    private static final long NOW = 1_800_000_000_000L;

    private CommandAgent commandWithPilots(int n) {
        CommandAgent command = new CommandAgent("command-001");
        for (int i = 1; i <= n; i++) {
            command.pairPilot(new PilotAgent("pilot-00" + i, 42L + i), NOW);
        }
        return command;
    }

    @Test public void statusRequestAccepted() {
        CommandAgent command = commandWithPilots(1);
        PilotAgent.Result r = command.send("pilot-001", MessageType.STATUS_REQUEST,
                new LinkedHashMap<>(), NOW);
        assertTrue(r.accepted);
    }

    @Test public void tamperedMessageRejectedUnauthenticated() {
        // Pair a pilot with a test-owned key so we can sign directly.
        PilotAgent pilot = new PilotAgent("pilot-001", 99L);
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) key[i] = (byte) i;
        // V1.3 replaced the byte[] pairing API with SecretKey; same key bytes.
        pilot.setPairingKey(new javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"));

        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("mission_id", "mission-test-tamper");
        payload.put("task", "SITE_PHOTO_SURVEY_SIMULATION");
        payload.put("execution_mode", "SIMULATION_ONLY");
        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.MISSION_REQUEST, NOW, NOW + 60_000, 1, payload);
        msg.sign(key);

        // Untampered: accepted.
        PilotAgent.Result ok = pilot.receive(msg, NOW, null);
        assertTrue(ok.accepted);

        // Same envelope, payload changed after signing: authentication must fail.
        Map<String, String> tampered = new LinkedHashMap<>(payload);
        tampered.put("task", "SOMETHING_ELSE");
        RedEyeMessage evil = new RedEyeMessage(msg, tampered, "tampered-id-1");
        PilotAgent.Result r = pilot.receive(evil, NOW, null);
        assertFalse(r.accepted);
        assertEquals("REJECTED_UNAUTHENTICATED", r.code);
    }

    @Test public void wrongRecipientRejected() {
        CommandAgent command = commandWithPilots(2);
        PilotAgent pilot2 = command.pilot("pilot-002");
        Map<String, String> payload = new LinkedHashMap<>();
        RedEyeMessage msg = new RedEyeMessage("command-001", "pilot-001",
                MessageType.STATUS_REQUEST, NOW, NOW + 60_000, 99, payload);
        PilotAgent.Result r = pilot2.receive(msg, NOW, command.eventLog());
        assertFalse(r.accepted);
        assertEquals("REJECTED_WRONG_RECIPIENT", r.code);
    }

    @Test public void expiredMessageRejected() {
        CommandAgent command = commandWithPilots(1);
        PilotAgent.Result r = command.sendAlreadyExpired("pilot-001", NOW);
        assertFalse(r.accepted);
        assertEquals("REJECTED_EXPIRED", r.code);
    }

    @Test public void duplicateMessageRejected() {
        CommandAgent command = commandWithPilots(1);
        command.simulatedTransport().duplicateNextMessage();
        PilotAgent.Result r = command.send("pilot-001", MessageType.STATUS_REQUEST,
                new LinkedHashMap<>(), NOW);
        assertTrue(r.accepted); // first copy accepted
        // The duplicate copy was delivered by the transport and rejected;
        // verify via a direct second delivery of an identical envelope:
        // (messageId/sequence reuse is covered by PilotAgent's seen-set.)
        String log = command.eventLog().renderLast(50);
        assertTrue(log.contains("duplicate/replay"));
    }

    @Test public void groupMissionPartialSuccess() {
        CommandAgent command = commandWithPilots(3);
        command.pilot("pilot-002").setConnected(false, NOW, command.eventLog());
        Map<String, PilotAgent.Result> results = command.sendMissionTo(
                Arrays.asList("pilot-001", "pilot-002", "pilot-003"),
                "mission-test-001", "SITE_PHOTO_SURVEY_SIMULATION", NOW);
        assertTrue(results.get("pilot-001").accepted);
        assertFalse(results.get("pilot-002").accepted);
        assertEquals("NO_ACK", results.get("pilot-002").code);
        assertTrue(results.get("pilot-003").accepted);
    }

    @Test public void nonSimulationMissionRejected() {
        CommandAgent command = commandWithPilots(1);
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("mission_id", "mission-real-001");
        payload.put("task", "REAL_FLIGHT");
        payload.put("execution_mode", "REAL");
        PilotAgent.Result r = command.send("pilot-001", MessageType.MISSION_REQUEST, payload, NOW);
        assertFalse(r.accepted);
        assertEquals("REJECTED_UNSUPPORTED", r.code);
    }

    @Test public void staleLocationDetected() {
        CommandAgent command = commandWithPilots(1);
        PilotAgent pilot = command.pilot("pilot-001");
        pilot.updateSimulatedLocation(NOW);
        long later = NOW + CommandAgent.DEFAULT_STALE_THRESHOLD_MILLIS + 1;
        assertEquals(LocateStatus.STALE,
                pilot.locateStatus(later, CommandAgent.DEFAULT_STALE_THRESHOLD_MILLIS));
        assertEquals(LocateStatus.LIVE,
                pilot.locateStatus(NOW + 1000, CommandAgent.DEFAULT_STALE_THRESHOLD_MILLIS));
    }

    @Test public void offlineUnitKeepsLastKnownLocation() {
        CommandAgent command = commandWithPilots(1);
        PilotAgent pilot = command.pilot("pilot-001");
        pilot.updateSimulatedLocation(NOW);
        pilot.setConnected(false, NOW, command.eventLog());
        assertEquals(LocateStatus.OFFLINE,
                pilot.locateStatus(NOW, CommandAgent.DEFAULT_STALE_THRESHOLD_MILLIS));
        assertTrue(pilot.lastLocation() != null); // last known preserved, shown as OFFLINE not LIVE
    }
}
