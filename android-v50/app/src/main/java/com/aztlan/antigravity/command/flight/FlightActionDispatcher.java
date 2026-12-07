package com.aztlan.antigravity.command.flight;

/** The only path from Ethel's SITL command adapter to a vehicle action. */
public final class FlightActionDispatcher {
    @FunctionalInterface
    public interface CommandCall { void invoke(); }

    private final FlightSafetyGate gate;

    public FlightActionDispatcher(FlightSafetyGate gate) {
        if (gate == null) throw new IllegalArgumentException("gate");
        this.gate = gate;
    }

    /** Evaluates the gate first; denied actions never invoke the supplied MAVSDK call. */
    public FlightSafetyGate.Decision dispatch(
            FlightSafetyGate.Action action,
            FlightSafetyGate.Scope scope,
            FlightSafetyGate.Environment environment,
            boolean realFlightGateOpen,
            boolean commanderConfirmed,
            boolean readbackMatches,
            boolean systemAcknowledged,
            String commanderId,
            FlightSafetyGate.Preflight preflight,
            CommandCall call) {
        if (call == null) throw new IllegalArgumentException("call");
        FlightSafetyGate.Decision decision = gate.evaluate(action, scope, environment,
                realFlightGateOpen, commanderConfirmed, readbackMatches,
                systemAcknowledged, commanderId, preflight);
        if (decision.allowed) call.invoke();
        return decision;
    }
}
