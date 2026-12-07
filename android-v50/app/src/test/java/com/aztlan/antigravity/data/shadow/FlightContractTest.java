package com.aztlan.antigravity.data.shadow;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

/**
 * The flight contract (v46): what rides in the dispatcher's
 * purse per call. The safety rules and the authority line are
 * NEVER trimmed; unknown telemetry is stated as unknown, never
 * zeroed; the logbook slice trims before anything else does.
 */
public class FlightContractTest {

    @Test public void theSafetyRulesAlwaysRide() throws Exception {
        File root = Files.createTempDirectory("v46-contract").toFile();
        String contract = FlightContract.assemble(root, "tello",
                FlightContract.telemetryLine("tello", true, true, 55, 1200, "PHONE_A", "ELM"),
                "land", 4, 700);
        assertTrue(contract.contains(FlightContract.AUTHORITY_LINE));
        assertTrue(contract.contains(FlightContract.SAFETY_RULES));
        assertTrue(contract.contains("emergency"));
    }

    @Test public void unknownTelemetryIsStatedUnknown() {
        String line = FlightContract.telemetryLine("tello", false, false, -1, -1, "", "");
        assertTrue(line.contains("battery=unknown"));
        assertTrue(line.contains("height=unknown"));
        assertTrue(line.contains("link=down"));
        assertTrue(line.contains("on the ground"));
    }

    @Test public void knownTelemetryIsStatedPlainly() {
        String line = FlightContract.telemetryLine("tello", true, true, 87, 150, "PHONE_B", "MLM");
        assertTrue(line.contains("battery=87%"));
        assertTrue(line.contains("height=150 cm"));
        assertTrue(line.contains("agent=MLM"));
    }

    @Test public void theSliceTrimsButTheSafetyRulesNeverDo() throws Exception {
        File root = Files.createTempDirectory("v46-contract2").toFile();
        FlightLogbook.seedTelloIfEmpty(root);
        // A tiny ceiling: the logbook slice must shrink or vanish;
        // authority + safety must still be whole.
        String contract = FlightContract.assemble(root, "tello",
                FlightContract.telemetryLine("tello", true, false, 90, -1, "PHONE_A", "ELM"),
                "hovering", 20, 420);
        assertTrue(contract.contains(FlightContract.AUTHORITY_LINE));
        assertTrue(contract.contains(FlightContract.SAFETY_RULES));
    }
}
