package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.MessageType;

import org.junit.Test;

import javax.crypto.SecretKey;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * V1.4.2 replacement for the stale V1.4 test, which referenced a removed
 * API (connect/isConnected/send). This is a REAL loopback test: a live
 * WifiPilotServer on localhost, real TCP sockets, AES-GCM wire codec,
 * HMAC-authenticated RED EYE messages — the same path the PC lab uses.
 */
public class WifiTransportTest {

    private static final String TEST_KEY_HEX =
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f";

    @Test public void loopbackStatusMissionAndNoAckAfterServerStops() throws Exception {
        org.junit.Assume.assumeTrue(
                "environment must allow plain loopback TCP for this test",
                loopbackTcpWorks());
        SecretKey key = LabPairingKey.fromHex(TEST_KEY_HEX);
        PilotAgent pilot = new PilotAgent("pilot-001", 7L);
        WifiPilotServer server = new WifiPilotServer(pilot, key, new EventLog(), 0);
        server.start();
        int port = server.boundPort();
        assertTrue("server should bind an ephemeral port", port > 0);
        try {
            CommandAgent command = newCommand(port, key);
            PilotAgent.Result status = command.send("pilot-001",
                    MessageType.STATUS_REQUEST, new LinkedHashMap<>(), System.currentTimeMillis());
            assertTrue("status over Wi-Fi loopback should be accepted", status.accepted);

            PilotAgent.Result mission = command.sendMissionTo(List.of("pilot-001"),
                    "mission-wifi-1", "SITE_PHOTO_SURVEY_SIMULATION",
                    System.currentTimeMillis()).get("pilot-001");
            assertTrue("simulation mission over Wi-Fi loopback should be accepted", mission.accepted);
        } finally {
            server.close();
        }

        // Server down: the transport must report NO_ACK, never fake success.
        CommandAgent command2 = newCommand(port, key);
        PilotAgent.Result after = command2.send("pilot-001",
                MessageType.STATUS_REQUEST, new LinkedHashMap<>(), System.currentTimeMillis());
        assertEquals("NO_ACK", after.code);
    }

    /**
     * Some sandboxes intercept raw TCP sockets. Probe with a plain
     * ServerSocket/Socket round-trip first; if the environment cannot do
     * loopback TCP, this test SKIPS instead of failing — the wire codec
     * itself is covered socket-free by WifiWireCodecTest.
     */
    private static boolean loopbackTcpWorks() {
        try (java.net.ServerSocket ss = new java.net.ServerSocket(0)) {
            Thread server = new Thread(() -> {
                try (java.net.Socket s = ss.accept();
                     java.io.BufferedWriter out = new java.io.BufferedWriter(
                             new java.io.OutputStreamWriter(s.getOutputStream()))) {
                    out.write("REDEYE-PROBE\n");
                    out.flush();
                } catch (Exception ignored) {
                }
            });
            server.start();
            try (java.net.Socket c = new java.net.Socket("127.0.0.1", ss.getLocalPort());
                 java.io.BufferedReader in = new java.io.BufferedReader(
                         new java.io.InputStreamReader(c.getInputStream()))) {
                c.setSoTimeout(3000);
                return "REDEYE-PROBE".equals(in.readLine());
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static CommandAgent newCommand(int port, SecretKey key) {
        WifiTransport transport = new WifiTransport("pilot-001", "127.0.0.1", port, key);
        CommandAgent command = new CommandAgent("command-test",
                new InMemoryPairingKeyStore(), new EventLog(), transport);
        command.pairRemotePilot("pilot-001", key, System.currentTimeMillis());
        return command;
    }
}
