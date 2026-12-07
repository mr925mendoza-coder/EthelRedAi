package com.aztlan.antigravity.command;

import com.aztlan.antigravity.command.flight.FlightSafetyGate;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FlightSafetyGateTest {
    private final FlightSafetyGate gate = new FlightSafetyGate();
    private static final FlightSafetyGate.Preflight READY = new FlightSafetyGate.Preflight(
            true, true, 90, 30, true, true, true, true);

    private FlightSafetyGate.Decision arm(FlightSafetyGate.Environment env, boolean confirmed,
                                           boolean realGate, FlightSafetyGate.Preflight state) {
        return gate.evaluate(FlightSafetyGate.Action.ARM, FlightSafetyGate.Scope.FLIGHT,
                env, realGate, confirmed, true, true, "commander-test", state);
    }

    @Test public void completeSITLPreflightAndCommanderConfirmationAuthorizeArm() {
        assertTrue(arm(FlightSafetyGate.Environment.SITL, true, false, READY).allowed);
    }

    @Test public void deniedPreflightMustNotAuthorizeArm() {
        assertFalse(arm(FlightSafetyGate.Environment.SITL, true, false, null).allowed);
        assertFalse(arm(FlightSafetyGate.Environment.SITL, true, false,
                new FlightSafetyGate.Preflight(false, true, 90, 30, true, true, true, true)).allowed);
    }

    @Test public void lowBatteryOrMissingFailsafeDeniesArm() {
        assertFalse(arm(FlightSafetyGate.Environment.SITL, true, false,
                new FlightSafetyGate.Preflight(true, true, 20, 30, true, true, true, true)).allowed);
        assertFalse(arm(FlightSafetyGate.Environment.SITL, true, false,
                new FlightSafetyGate.Preflight(true, true, 90, 30, true, false, true, true)).allowed);
    }

    @Test public void unconfirmedOrMismatchedOrderDeniesFlightAction() {
        assertFalse(arm(FlightSafetyGate.Environment.SITL, false, false, READY).allowed);
        assertFalse(gate.evaluate(FlightSafetyGate.Action.TAKEOFF, FlightSafetyGate.Scope.FLIGHT,
                FlightSafetyGate.Environment.SITL, false, true, false, true,
                "commander-test", READY).allowed);
    }

    @Test public void versionOneSimulationBoundaryStillDeniesFlightActions() {
        assertFalse(arm(FlightSafetyGate.Environment.SIMULATION_ONLY, true, false, READY).allowed);
    }

    @Test public void realFlightRemainsClosedWithoutStagedSignoff() {
        assertFalse(arm(FlightSafetyGate.Environment.REAL_AIRCRAFT, true, false, READY).allowed);
        assertTrue(arm(FlightSafetyGate.Environment.REAL_AIRCRAFT, true, true, READY).allowed);
    }

    @Test public void commanderRecoveryOverrideDoesNotDependOnStalePreflight() {
        assertTrue(gate.evaluate(FlightSafetyGate.Action.RTL, FlightSafetyGate.Scope.FLIGHT,
                FlightSafetyGate.Environment.SITL, false, false, false, false,
                "commander-test", null).allowed);
        assertFalse(gate.evaluate(FlightSafetyGate.Action.RTL, FlightSafetyGate.Scope.FLIGHT,
                FlightSafetyGate.Environment.SITL, false, true, true, true,
                "", READY).allowed);
    }

    @Test public void scopeMismatchFailsClosed() {
        assertFalse(gate.evaluate(FlightSafetyGate.Action.TAKEOFF, FlightSafetyGate.Scope.READ,
                FlightSafetyGate.Environment.SITL, false, true, true, true,
                "commander-test", READY).allowed);
    }
}
