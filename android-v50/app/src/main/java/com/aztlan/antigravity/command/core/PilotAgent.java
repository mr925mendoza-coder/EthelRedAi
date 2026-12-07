package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.MessageType;
import com.aztlan.antigravity.command.protocol.RedEyeMessage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Random;
import java.util.Set;

/**
 * RED EYE Pilot Agent (spec section 4).
 *
 * Runs (in the simulator build) in-process; in the device build it will run on
 * each remote phone. It independently validates EVERY request: recipient,
 * duplicate/replay, expiration, authentication, and capabilities — it never
 * trusts the Command Agent just because it is the Command Agent.
 *
 * Version 1 is SIMULATION ONLY: capabilities report flight_control=false and
 * any request that is not SIMULATION_ONLY is rejected (spec sections 11, 28).
 */
public final class PilotAgent {

    public enum SimState {
        IDLE, READY, MISSION_PENDING, MISSION_ACCEPTED, MISSION_RUNNING,
        MISSION_COMPLETE, ERROR, OFFLINE
    }

    public static final class Result {
        public final boolean accepted;
        /** ACCEPTED, NO_ACK, or a REJECTED_* code. */
        public final String code;
        public final Map<String, String> payload;

        private Result(boolean accepted, String code, Map<String, String> payload) {
            this.accepted = accepted;
            this.code = code;
            this.payload = payload;
        }

        static Result ok(Map<String, String> payload) { return new Result(true, "ACCEPTED", payload); }
        static Result reject(String code) { return new Result(false, code, new LinkedHashMap<>()); }
        public static Result fromWire(boolean accepted, String code, Map<String, String> payload) {
            return new Result(accepted, code == null ? "NO_ACK" : code,
                    payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload));
        }
        public static Result noAck() { return new Result(false, "NO_ACK", new LinkedHashMap<>()); }
    }

    private final String unitId;
    private SecretKey pairingKey; // set at pairing; never logged, never hard-coded
    private final Map<String, Boolean> capabilities = new LinkedHashMap<>();
    private final Set<String> seenMessageIds = new HashSet<>();
    private long lastSequence = 0;
    private boolean connected = true;
    private final LocateStateMachine locateMachine = new LocateStateMachine();
    private SimState missionState = SimState.IDLE;
    private int batteryPercent = 87;
    private LocationReport lastLocation;
    private final Random random;

    public PilotAgent(String unitId, long simulatorSeed) {
        this.unitId = unitId;
        this.random = new Random(simulatorSeed);
        capabilities.put("location", true);
        capabilities.put("telemetry", true);
        capabilities.put("camera", true);
        capabilities.put("simulation", true);
        capabilities.put("flight_control", false); // spec section 7 / 28: V1 never controls real flight
    }

    public String unitId() { return unitId; }
    public boolean isConnected() { return connected; }
    public SimState missionState() { return missionState; }
    public int batteryPercent() { return batteryPercent; }
    public LocationReport lastLocation() { return lastLocation; }
    public Map<String, Boolean> capabilities() { return new LinkedHashMap<>(capabilities); }

    /** Pairing step (spec section 13): explicit operator authorization happens in the UI layer. */
    public void setPairingKey(SecretKey key) { this.pairingKey = key; }
    /**
     * Compatibility boundary for the pure-Java simulator tests and legacy callers.
     * Production Android/Wi-Fi code should use the SecretKey overload so key material
     * remains inside the crypto API and can be backed by Android Keystore.
     */
    public void setPairingKey(byte[] keyBytes) {
        if (keyBytes == null || keyBytes.length == 0) {
            throw new IllegalArgumentException("pairing key bytes required");
        }
        this.pairingKey = new SecretKeySpec(keyBytes.clone(), "HmacSHA256");
    }
    public boolean isPaired() { return pairingKey != null; }

    public void setConnected(boolean connected, long nowMillis, EventLog log) {
        this.connected = connected;
        if (!connected) {
            if (log != null) log.add(nowMillis, "UNIT_DISCONNECTED", unitId, "");
        } else {
            if (log != null) log.add(nowMillis, "UNIT_RECONNECTED", unitId, "");
        }
    }

    /** Simulator-only location update. Source is always labelled SIMULATED. */
    public void updateSimulatedLocation(long nowMillis) {
        double baseLat = 32.7157, baseLon = -117.1611; // San Diego — simulator origin only, not a real fix
        double lat = baseLat + (random.nextDouble() - 0.5) * 0.01;
        double lon = baseLon + (random.nextDouble() - 0.5) * 0.01;
        this.lastLocation = new LocationReport(lat, lon, nowMillis, "SIMULATED", 5.0f);
        this.batteryPercent = Math.max(5, this.batteryPercent - random.nextInt(2));
    }

    public LocateStatus locateStatus(long nowMillis, long staleThresholdMillis) {
        // V1.2: status is owned by the formal LocateStateMachine.
        long age = lastLocation == null ? 0 : lastLocation.ageMillis(nowMillis);
        return locateMachine.update(lastLocation != null, connected, age, staleThresholdMillis);
    }

    public LocateStateMachine locateStateMachine() { return locateMachine; }

    /**
     * Validate and handle one message. Order matters: cheap structural checks
     * first, authentication before any state change (spec sections 4, 12, 23).
     */
    public Result receive(RedEyeMessage msg, long nowMillis, EventLog log) {
        if (!unitId.equals(msg.recipientUnitId)) {
            if (log != null) log.add(nowMillis, "MESSAGE_REJECTED", unitId, "wrong recipient: " + msg.messageId);
            return Result.reject("REJECTED_WRONG_RECIPIENT");
        }
        if (!isPaired() || !msg.verifyAuth(pairingKey)) {
            // Authentication is checked before any other stateful rule so a
            // tampered or forged message can never trigger another code path.
            if (log != null) log.add(nowMillis, "MESSAGE_REJECTED", unitId, "unauthenticated: " + msg.messageId);
            return Result.reject("REJECTED_UNAUTHENTICATED");
        }
        if (msg.isExpired(nowMillis)) {
            // Includes the reconnect case in spec section 23: an expired mission
            // that arrives after reconnect must still be rejected.
            if (log != null) log.add(nowMillis, "MESSAGE_REJECTED", unitId, "expired: " + msg.messageId);
            return Result.reject("REJECTED_EXPIRED");
        }
        if (seenMessageIds.contains(msg.messageId) || msg.sequence <= lastSequence) {
            if (log != null) log.add(nowMillis, "MESSAGE_REJECTED", unitId, "duplicate/replay: " + msg.messageId);
            return Result.reject("REJECTED_DUPLICATE");
        }

        // Capability / policy gate (spec sections 7, 11, 28).
        if (msg.messageType == MessageType.MISSION_REQUEST) {
            String mode = msg.payload.getOrDefault("execution_mode", "");
            if (!"SIMULATION_ONLY".equals(mode) || !Boolean.TRUE.equals(capabilities.get("simulation"))) {
                if (log != null) log.add(nowMillis, "MISSION_REJECTED", unitId, "unsupported mode: " + mode);
                return Result.reject("REJECTED_UNSUPPORTED");
            }
        }

        seenMessageIds.add(msg.messageId);
        lastSequence = msg.sequence;
        if (log != null) log.add(nowMillis, "MESSAGE_RECEIVED", unitId, msg.messageType.name());

        Map<String, String> reply = new HashMap<>();
        switch (msg.messageType) {
            case STATUS_REQUEST:
            case HEARTBEAT:
                updateSimulatedLocation(nowMillis);
                reply.put("state", missionState.name());
                reply.put("battery", String.valueOf(batteryPercent));
                if (lastLocation != null) {
                    reply.put("lat", String.valueOf(lastLocation.latitude));
                    reply.put("lon", String.valueOf(lastLocation.longitude));
                    reply.put("location_ts", String.valueOf(lastLocation.timestampMillis));
                    reply.put("location_source", lastLocation.source);
                }
                return Result.ok(reply);
            case MISSION_REQUEST:
                // Expanded lifecycle (V1.1): PENDING -> ACCEPTED -> RUNNING ->
                // COMPLETE, each transition logged. The simulator still runs
                // instantly; a real adapter would report these asynchronously.
                String missionId = msg.payload.getOrDefault("mission_id", "");
                missionState = SimState.MISSION_PENDING;
                if (log != null) log.add(nowMillis, "MISSION_PENDING", unitId, missionId);
                missionState = SimState.MISSION_ACCEPTED;
                if (log != null) log.add(nowMillis, "MISSION_ACCEPTED", unitId, missionId);
                missionState = SimState.MISSION_RUNNING;
                if (log != null) log.add(nowMillis, "MISSION_RUNNING", unitId, missionId);
                missionState = SimState.MISSION_COMPLETE;
                if (log != null) log.add(nowMillis, "MISSION_COMPLETED", unitId, missionId);
                reply.put("mission_state", missionState.name());
                return Result.ok(reply);
            case ABORT_REQUEST:
                missionState = SimState.IDLE;
                if (log != null) log.add(nowMillis, "MISSION_ABORTED", unitId, "");
                return Result.ok(reply);
            case CAPABILITY_REPORT:
                for (Map.Entry<String, Boolean> e : capabilities.entrySet()) {
                    reply.put("cap_" + e.getKey(), String.valueOf(e.getValue()));
                }
                return Result.ok(reply);
            default:
                return Result.ok(reply);
        }
    }
}
