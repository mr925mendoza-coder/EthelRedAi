package com.aztlan.antigravity.data.shadow;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The Shadow's gate (EthelRedAi v41): the decision half of the
 * Shadow's tool discipline, mirroring FlightToolGate's shape.
 *
 * A proposal that reaches this gate is disposed exactly one of
 * three ways:
 *   - RUN — it names a Shadow tool; the Shadow executes it inside
 *     its own process. Shadow tools think and build; none of them
 *     can actuate anything, so a RUN here can never move a drone.
 *   - FORWARD FLIGHT — it names a FLIGHT tool (her existing flight
 *     vocabulary). The Shadow never disposes flight proposals: the
 *     decision is forwarded back, and only the main process's
 *     FlightToolGate + FlightToolExec may run it. This is the
 *     boundary rule that keeps the dolls honest: crossing into the
 *     Shadow can never become a side door into the flight path.
 *   - REFUSE — it names nothing she has. Stated, never guessed.
 *
 * The flight vocabulary below mirrors FlightToolShelf's tool ids
 * (the main-process shelf stays the source of truth; a bench test
 * pins this mirror against it so the two cannot drift silently).
 *
 * Pure Java: JVM-unit-testable.
 */
public final class ShadowToolGate {

    private ShadowToolGate() { }

    /** Her flight tool ids, mirrored from the flight shelf (pinned by test). */
    public static final Set<String> FLIGHT_TOOL_IDS = new HashSet<>(Arrays.asList(
            "takeoff", "land", "rtl", "arm", "hover", "emergency", "calibrate",
            "fly_forward", "fly_back", "fly_left", "fly_right", "fly_up", "fly_down",
            "turn", "move_sticks", "set_speed", "set_headless"
    ));

    public abstract static class Decision {
        private Decision() { }
    }

    /** Run this Shadow tool, with its raw arguments JSON. */
    public static final class Run extends Decision {
        public final String toolId;
        public Run(String toolId) { this.toolId = toolId; }
    }

    /** A flight proposal: not the Shadow's to dispose. */
    public static final class ForwardFlight extends Decision {
        public final String toolId;
        public ForwardFlight(String toolId) { this.toolId = toolId; }
    }

    /** Nothing runs; the reason is the answer. */
    public static final class Refuse extends Decision {
        public final String reason;
        public Refuse(String reason) { this.reason = reason; }
    }

    /**
     * Disposes one proposed call by name. [flightToolIds] lets the
     * caller pass the live flight shelf's ids; the mirrored default
     * set is used when null is passed (the service's own wiring).
     */
    public static Decision decide(String rawName, Set<String> flightToolIds) {
        String shadowId = ShadowToolShelf.resolve(rawName);
        if (shadowId != null) return new Run(shadowId);
        String normalized = ShadowToolShelf.normalizeName(rawName);
        Set<String> flight = flightToolIds != null ? flightToolIds : FLIGHT_TOOL_IDS;
        if (flight.contains(normalized)) return new ForwardFlight(normalized);
        return new Refuse("The Shadow has no tool named '" + normalized + "'. "
                + "Her shadow tools think and build — they never move the drone — "
                + "and flight actions belong to the flight gate in the main process.");
    }

    /** The forward-flight reply line, in words (what the pilot hears when the boundary is crossed). */
    public static String forwardFlightLine(String toolId) {
        return "'" + toolId + "' is a flight action — the Shadow does not dispose flight actions. "
                + "It goes to the flight gate in the main process, the one apply door, or it does not go at all.";
    }
}
