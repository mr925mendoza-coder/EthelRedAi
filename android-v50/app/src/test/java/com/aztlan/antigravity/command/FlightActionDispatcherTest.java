package com.aztlan.antigravity.command;

import com.aztlan.antigravity.command.flight.FlightActionDispatcher;
import com.aztlan.antigravity.command.flight.FlightSafetyGate;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FlightActionDispatcherTest {
    private final FlightSafetyGate gate = new FlightSafetyGate();
    private final FlightActionDispatcher dispatcher = new FlightActionDispatcher(gate);
    private static final FlightSafetyGate.Preflight READY = new FlightSafetyGate.Preflight(
            true, true, 90, 30, true, true, true, true);

    @Test public void deniedFlightOrderDoesNotCallVehicleAdapter() {
        AtomicInteger calls = new AtomicInteger();
        FlightSafetyGate.Decision decision = dispatcher.dispatch(
                FlightSafetyGate.Action.TAKEOFF, FlightSafetyGate.Scope.FLIGHT,
                FlightSafetyGate.Environment.SIMULATION_ONLY, false, true, true, true,
                "commander-test", READY, calls::incrementAndGet);
        assertFalse(decision.allowed);
        assertEquals(0, calls.get());
    }

    @Test public void confirmedAndPreflightGreenSitlOrderCallsAdapterOnce() {
        AtomicInteger calls = new AtomicInteger();
        FlightSafetyGate.Decision decision = dispatcher.dispatch(
                FlightSafetyGate.Action.TAKEOFF, FlightSafetyGate.Scope.FLIGHT,
                FlightSafetyGate.Environment.SITL, false, true, true, true,
                "commander-test", READY, calls::incrementAndGet);
        assertTrue(decision.allowed);
        assertEquals(1, calls.get());
    }
}
