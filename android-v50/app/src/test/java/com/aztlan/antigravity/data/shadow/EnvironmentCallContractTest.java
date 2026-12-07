package com.aztlan.antigravity.data.shadow;

import com.aztlan.antigravity.data.dolls.DollPayloads;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * JVM tests for v43's single-call environment contract: ONE
 * simple tool call (shadow_build_environment, no arguments)
 * triggers the whole build inside the :shadow doll, and the call
 * either returns a built environment or a stated fall — the
 * Shadow keeps its last built environment, never a half-built
 * state (ShadowEnvironment.isBuilt is the keeper's test).
 */
public class EnvironmentCallContractTest {

    @Test public void theEnvironmentToolIsOneSimpleCall() {
        ShadowToolShelf.Tool tool = ShadowToolShelf.tool("shadow_build_environment");
        assertNotNull(tool);
        assertEquals("no arguments — the model names the act, the engine does the work",
                0, tool.argNames.length);
        assertEquals("shadow_build_environment",
                ShadowToolShelf.resolve("build_environment"));
        assertEquals("shadow_build_environment",
                ShadowToolShelf.resolve("environment"));
    }

    @Test public void aFallIsStatedAndNeverCountsAsBuilt() {
        ShadowEnvironment.Report noSnapshot = ShadowEnvironment.build(null);
        assertFalse(ShadowEnvironment.isBuilt(noSnapshot));
        assertTrue(noSnapshot.scad.isEmpty());
        assertTrue(noSnapshot.joined(),
                noSnapshot.joined().contains("keeps the last built copy"));

        DollPayloads.TwinSnapshot inactive = new DollPayloads.TwinSnapshot();
        inactive.active = false;
        ShadowEnvironment.Report report = ShadowEnvironment.build(inactive);
        assertFalse(ShadowEnvironment.isBuilt(report));
    }

    @Test public void anActiveSnapshotBuildsWhole() {
        DollPayloads.TwinSnapshot snapshot = new DollPayloads.TwinSnapshot();
        snapshot.active = true;
        snapshot.phoneLat = 38.0;
        snapshot.phoneLon = -121.9;
        snapshot.pinLat = 38.0005;
        snapshot.pinLon = -121.8995;
        snapshot.sigmaM = 12.0;
        snapshot.fenceRadiusM = 100.0;
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        assertTrue(ShadowEnvironment.isBuilt(report));
        assertFalse(report.scad.isEmpty());
        assertTrue("the overlap is computed, not narrated",
                report.bubbleIntersectionM3 >= 0.0);
        assertTrue(report.stringLengthM > 0.0);
        assertTrue(report.joined(), report.joined().contains("Bubbles:"));
    }
}
