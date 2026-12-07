package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.MessageType;
import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;

/**
 * RED EYE Command Agent (spec section 3) + fleet management (section 14).
 *
 * Transmission, delivery, acknowledgment, acceptance, execution and completion
 * are separate states: a unit only counts as succeeded when its own Pilot
 * independently acknowledges. Group requests track each unit individually,
 * including units that failed or never acknowledged.
 */
public final class CommandAgent {

    public static final long DEFAULT_MESSAGE_TTL_MILLIS = 60_000;
    public static final long DEFAULT_STALE_THRESHOLD_MILLIS = 30_000;

    private final String unitId;
    private final EventLog eventLog;
    private final RedEyeConfig config = RedEyeConfig.developmentDefaults();
    private final Transport transport;
    private final Map<String, PilotAgent> pilots = new LinkedHashMap<>();
    private final PairingKeyStore pairingKeys;
    private final Map<String, Long> sequences = new HashMap<>();

    private long messageTtlMillis = DEFAULT_MESSAGE_TTL_MILLIS;
    private long staleThresholdMillis = DEFAULT_STALE_THRESHOLD_MILLIS;

    public CommandAgent(String unitId) {
        this(unitId, new InMemoryPairingKeyStore(), new EventLog(), new SimulatedTransport());
    }

    public CommandAgent(String unitId, PairingKeyStore pairingKeys) {
        this(unitId, pairingKeys, new EventLog(), new SimulatedTransport());
    }

    public CommandAgent(String unitId, PairingKeyStore pairingKeys, EventLog eventLog) {
        this(unitId, pairingKeys, eventLog, new SimulatedTransport());
    }

    public CommandAgent(String unitId, PairingKeyStore pairingKeys, EventLog eventLog, Transport transport) {
        this.unitId = unitId;
        if (pairingKeys == null) throw new IllegalArgumentException("pairingKeys");
        if (eventLog == null) throw new IllegalArgumentException("eventLog");
        if (transport == null) throw new IllegalArgumentException("transport");
        this.pairingKeys = pairingKeys;
        this.eventLog = eventLog;
        this.transport = transport;
        this.messageTtlMillis = config.messageTtlMillis;
        this.staleThresholdMillis = config.staleThresholdMillis;
    }

    public String unitId() { return unitId; }
    public EventLog eventLog() { return eventLog; }
    public RedEyeConfig config() { return config; }
    /** The transport boundary — protocol code depends on this interface only. */
    public Transport transport() { return transport; }
    /** Simulator controls (fault injection) — only valid in the simulator build. */
    public SimulatedTransport simulatedTransport() {
        if (!(transport instanceof SimulatedTransport)) throw new IllegalStateException("CommandAgent is not using SimulatedTransport");
        return (SimulatedTransport) transport;
    }
    public List<PilotAgent> pilots() { return new ArrayList<>(pilots.values()); }
    public PilotAgent pilot(String pilotId) { return pilots.get(pilotId); }
    public long staleThresholdMillis() { return staleThresholdMillis; }
    public void setStaleThresholdMillis(long v) { this.staleThresholdMillis = v; }
    public void setMessageTtlMillis(long v) { this.messageTtlMillis = v; }

    /**
     * Pairing (spec section 13): in this simulator build the operator tapping
     * "pair" is the explicit authorization. A fresh 256-bit pairing key is
     * generated per unit and held only in memory here (device builds must use
     * Android Keystore-backed storage — spec sections 12, 35). Keys are never
     * logged or written to source/config.
     */
    public void pairPilot(PilotAgent pilot, long nowMillis) {
        SecretKey key = pairingKeys.create(pilot.unitId());
        pairingKeys.put(pilot.unitId(), key);
        pilot.setPairingKey(key);
        pilots.put(pilot.unitId(), pilot);
        sequences.put(pilot.unitId(), 0L);
        eventLog.add(nowMillis, "PAIRING_ACCEPTED", pilot.unitId(), "authorized by operator");
    }

    /** Authorize a remote Pilot using a lab pre-shared key. The key must be provisioned out-of-band. */
    public void pairRemotePilot(String pilotId, SecretKey key, long nowMillis) {
        if (pilotId == null || pilotId.isBlank()) throw new IllegalArgumentException("pilotId");
        if (key == null) throw new IllegalArgumentException("key");
        pairingKeys.put(pilotId, key);
        sequences.put(pilotId, 0L);
        eventLog.add(nowMillis, "PAIRING_ACCEPTED", pilotId, "remote Wi-Fi lab unit authorized");
    }

    private RedEyeMessage buildMessage(String pilotId, MessageType type,
                                       Map<String, String> payload, long nowMillis, long ttlMillis) {
        long seq = sequences.getOrDefault(pilotId, 0L) + 1;
        sequences.put(pilotId, seq);
        RedEyeMessage msg = new RedEyeMessage(unitId, pilotId, type,
                nowMillis, nowMillis + ttlMillis, seq, payload);
        SecretKey key = pairingKeys.get(pilotId);
        if (key != null) msg.sign(key);
        return msg;
    }


    /** Send one message to one Pilot and return its individual result (NO_ACK if none). */
    public PilotAgent.Result send(String pilotId, MessageType type,
                                  Map<String, String> payload, long nowMillis) {
        PilotAgent pilot = pilots.get(pilotId);
        if (pilot == null && !pairingKeys.contains(pilotId)) return PilotAgent.Result.noAck();
        RedEyeMessage msg = buildMessage(pilotId, type, payload, nowMillis, messageTtlMillis);
        eventLog.add(nowMillis, "MESSAGE_SENT", pilotId, type.name() + " " + msg.messageId);
        PilotAgent.Result result = transport.deliver(pilot, msg, nowMillis, eventLog);
        if (result == null) {
            eventLog.add(nowMillis, "NO_ACK", pilotId, type.name());
            return PilotAgent.Result.noAck();
        }
        if (!result.accepted) {
            eventLog.add(nowMillis, "MESSAGE_REJECTED", pilotId, result.code);
        }
        return result;
    }

    /** Test/demo helper: builds a message that is already expired on arrival. */
    public PilotAgent.Result sendAlreadyExpired(String pilotId, long nowMillis) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("mission_id", "mission-expired-test");
        payload.put("task", "SITE_PHOTO_SURVEY_SIMULATION");
        payload.put("execution_mode", "SIMULATION_ONLY");
        PilotAgent pilot = pilots.get(pilotId);
        if (pilot == null) return PilotAgent.Result.noAck();
        RedEyeMessage msg = buildMessage(pilotId, MessageType.MISSION_REQUEST, payload,
                nowMillis - 120_000, 60_000); // expired 60s ago
        eventLog.add(nowMillis, "MESSAGE_SENT", pilotId, "MISSION_REQUEST (already expired) " + msg.messageId);
        PilotAgent.Result result = transport.deliver(pilot, msg, nowMillis, eventLog);
        return result == null ? PilotAgent.Result.noAck() : result;
    }

    /** One-to-many (spec section 14): one individually-addressed message per Pilot. */
    public Map<String, PilotAgent.Result> sendMissionTo(List<String> pilotIds, String missionId,
                                                        String task, long nowMillis) {
        Map<String, String> payload =
                com.aztlan.antigravity.command.protocol.payload.MissionRequestPayload
                        .simulation(missionId, task).toMap();
        eventLog.add(nowMillis, "MISSION_REQUESTED", null, missionId + " -> " + pilotIds);
        Map<String, PilotAgent.Result> results = new LinkedHashMap<>();
        for (String pilotId : pilotIds) {
            results.put(pilotId, send(pilotId, MessageType.MISSION_REQUEST, payload, nowMillis));
        }
        return results;
    }

    public Map<String, PilotAgent.Result> requestStatusFromAll(long nowMillis) {
        Map<String, PilotAgent.Result> results = new LinkedHashMap<>();
        for (String pilotId : pilots.keySet()) {
            results.put(pilotId, send(pilotId, MessageType.STATUS_REQUEST,
                    new LinkedHashMap<>(), nowMillis));
        }
        return results;
    }

    /** Dashboard counts (spec section 21). */
    public Map<String, Integer> dashboardCounts(long nowMillis) {
        int connected = 0, stale = 0, offline = 0, activeMissions = 0;
        for (PilotAgent p : pilots.values()) {
            if (!p.isConnected()) offline++;
            else {
                connected++;
                if (p.locateStatus(nowMillis, staleThresholdMillis) == LocateStatus.STALE) stale++;
            }
            if (p.missionState() == PilotAgent.SimState.MISSION_ACCEPTED
                    || p.missionState() == PilotAgent.SimState.MISSION_RUNNING
                    || p.missionState() == PilotAgent.SimState.MISSION_PENDING) activeMissions++;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("authorized", pilots.size());
        counts.put("connected", connected);
        counts.put("stale", stale);
        counts.put("offline", offline);
        counts.put("activeMissions", activeMissions);
        return counts;
    }
}
