package com.aztlan.antigravity.command.flight;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ethel-owned deterministic authorization gate for the G1 SITL adapter.
 * This implementation is written independently from the G1 archive; it is
 * not used by the AI chat provider and no model output can call the adapter.
 */
public final class FlightSafetyGate {
    public enum Environment { SIMULATION_ONLY, SITL, REAL_AIRCRAFT }
    public enum Scope { READ, ADMIN, FLIGHT }
    public enum Action {
        TELEMETRY_READ(Scope.READ), CONFIGURE(Scope.ADMIN), SET_FAILSAFE(Scope.ADMIN),
        ARM(Scope.FLIGHT), DISARM(Scope.FLIGHT), TAKEOFF(Scope.FLIGHT),
        MISSION_UPLOAD(Scope.FLIGHT), MISSION_START(Scope.FLIGHT), LAND(Scope.FLIGHT),
        HOLD(Scope.FLIGHT), RTL(Scope.FLIGHT), ABORT(Scope.FLIGHT);
        private final Scope scope;
        Action(Scope scope) { this.scope = scope; }
        public Scope scope() { return scope; }
        public boolean commanderOverride() { return this == HOLD || this == RTL || this == ABORT; }
    }

    public static final class Preflight {
        public final boolean linkLive;
        public final boolean telemetryFresh;
        public final int batteryPercent;
        public final int batteryFloorPercent;
        public final boolean geofenceVerified;
        public final boolean linkLossFailsafeVerified;
        public final boolean lowBatteryFailsafeVerified;
        public final boolean preArmChecksPass;

        public Preflight(boolean linkLive, boolean telemetryFresh, int batteryPercent,
                         int batteryFloorPercent, boolean geofenceVerified,
                         boolean linkLossFailsafeVerified, boolean lowBatteryFailsafeVerified,
                         boolean preArmChecksPass) {
            this.linkLive = linkLive;
            this.telemetryFresh = telemetryFresh;
            this.batteryPercent = batteryPercent;
            this.batteryFloorPercent = batteryFloorPercent;
            this.geofenceVerified = geofenceVerified;
            this.linkLossFailsafeVerified = linkLossFailsafeVerified;
            this.lowBatteryFailsafeVerified = lowBatteryFailsafeVerified;
            this.preArmChecksPass = preArmChecksPass;
        }
    }

    public static final class Decision {
        public final boolean allowed;
        public final List<String> reasons;
        private Decision(boolean allowed, List<String> reasons) {
            this.allowed = allowed;
            this.reasons = Collections.unmodifiableList(new ArrayList<>(reasons));
        }
        @Override public String toString() {
            return (allowed ? "ALLOWED" : "DENIED") + " — " + String.join("; ", reasons);
        }
    }

    public Decision evaluate(Action action, Scope requestedScope, Environment environment,
                            boolean realFlightGateOpen, boolean commanderConfirmed,
                            boolean readbackMatches, boolean unitAcknowledged,
                            String commanderId, Preflight preflight) {
        List<String> reasons = new ArrayList<>();
        if (action == null || requestedScope == null || environment == null) {
            reasons.add("Missing action, scope, or environment.");
            return new Decision(false, reasons);
        }
        if (requestedScope != action.scope()) {
            reasons.add("Requested scope does not match action scope.");
        }
        if (commanderId == null || commanderId.trim().isEmpty()) {
            reasons.add("Commander identity is required.");
        }
        if (!reasons.isEmpty()) return new Decision(false, reasons);

        // Recovery/hold overrides do not wait on preflight; the UI still requires
        // a deliberate operator tap before invoking them.
        if (action.commanderOverride()) {
            reasons.add("Commander recovery override; record and execute the requested safe action.");
            return new Decision(true, reasons);
        }
        if (action.scope() == Scope.READ) {
            reasons.add("Read-only telemetry action.");
            return new Decision(true, reasons);
        }
        if (action.scope() == Scope.ADMIN) {
            if (!commanderConfirmed) reasons.add("Administrative setup requires commander confirmation.");
            if (preflight == null || !preflight.linkLive) reasons.add("A live SITL link is required for configuration.");
            if (!reasons.isEmpty()) return new Decision(false, reasons);
            reasons.add("Commander-confirmed configuration action.");
            return new Decision(true, reasons);
        }

        if (environment == Environment.SIMULATION_ONLY) {
            reasons.add("V1 simulation-only boundary denies flight-control actions.");
            return new Decision(false, reasons);
        }
        if (environment == Environment.REAL_AIRCRAFT && !realFlightGateOpen) {
            reasons.add("Real-flight gate is closed; staged commander sign-off is required.");
        }
        if (!commanderConfirmed) reasons.add("Flight action requires explicit commander confirmation.");
        if (!readbackMatches) reasons.add("Order readback is missing or does not match.");
        if (!unitAcknowledged) reasons.add("SITL system has not acknowledged the order.");
        if (preflight == null) {
            reasons.add("Preflight state is missing; fail closed.");
            return new Decision(false, reasons);
        }
        if (!preflight.linkLive) reasons.add("Command link is not live.");
        if (!preflight.telemetryFresh) reasons.add("Telemetry is not fresh.");
        if (preflight.batteryPercent < preflight.batteryFloorPercent) {
            reasons.add("Battery is below the configured floor.");
        }
        if (!preflight.geofenceVerified) reasons.add("Geofence is not verified by readback.");
        if (!preflight.linkLossFailsafeVerified) reasons.add("Link-loss failsafe is not verified by readback.");
        if (!preflight.lowBatteryFailsafeVerified) reasons.add("Low-battery failsafe is not verified by readback.");
        if (!preflight.preArmChecksPass) reasons.add("Pre-arm health checks are not passing.");
        if (!reasons.isEmpty()) return new Decision(false, reasons);
        reasons.add("SITL flight action passed commander and preflight checks.");
        return new Decision(true, reasons);
    }
}
