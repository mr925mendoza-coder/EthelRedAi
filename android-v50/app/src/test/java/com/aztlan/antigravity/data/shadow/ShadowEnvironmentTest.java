package com.aztlan.antigravity.data.shadow;

import com.aztlan.antigravity.data.dolls.DollPayloads;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The environment builder's honesty contract: it builds real
 * geometry from what the twin holds, computes the sweet spot as a
 * volume, and STATES what the twin does not hold instead of
 * inventing it.
 */
public class ShadowEnvironmentTest {

    private static DollPayloads.TwinSnapshot activeSnapshot() {
        DollPayloads.TwinSnapshot snapshot = new DollPayloads.TwinSnapshot();
        snapshot.active = true;
        snapshot.phoneLat = 37.5000;
        snapshot.phoneLon = -122.2500;
        snapshot.pinLat = 37.5000;
        snapshot.pinLon = -122.2500;
        snapshot.sigmaM = 5.0;
        snapshot.fenceRadiusM = 80.0;
        return snapshot;
    }

    @Test
    public void inactivePinBuildsNothing() {
        ShadowEnvironment.Report report = ShadowEnvironment.build(new DollPayloads.TwinSnapshot());
        assertEquals(1, report.lines.size());
        assertTrue(report.lines.get(0).contains("pin is not running"));
        assertEquals("", report.scad);
    }

    @Test
    public void pinAtPhoneIsWhollyInTheSweetSpot() {
        ShadowEnvironment.Report report = ShadowEnvironment.build(activeSnapshot());
        // The drone sphere (r=5) sits at the phone: wholly inside
        // hers, so the shared volume is the drone sphere's own.
        assertEquals(EnvGeometry.sphereVolume(5.0), report.bubbleIntersectionM3, 1e-6);
        assertEquals(0.0, report.stringLengthM, 1e-6);
        String text = report.joined();
        assertTrue(text.contains("sweet spot holds"));
        assertTrue(text.contains("no height grid yet"));
        assertTrue(report.scad.contains("sphere(r=80.00)"));
    }

    @Test
    public void breachKeepsTheTwinsOwnWarning() {
        DollPayloads.TwinSnapshot snapshot = activeSnapshot();
        snapshot.breach = true;
        // ~111 m north: outside the 80 m planned circle.
        snapshot.pinLat = 37.5010;
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        assertTrue(report.joined().contains("the twin's own warning stands"));
    }

    @Test
    public void noPlannedCircleStatesNoBubble() {
        DollPayloads.TwinSnapshot snapshot = activeSnapshot();
        snapshot.fenceRadiusM = 0.0;
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        assertTrue(report.joined().contains("no planned circle is set"));
        assertEquals(-1.0, report.bubbleIntersectionM3, 0.0);
    }

    @Test
    public void terrainBuildsAndSafeVolumeIsScaffoldedWithoutObstacles() {
        DollPayloads.TwinSnapshot snapshot = activeSnapshot();
        DollPayloads.HeightGrid grid = new DollPayloads.HeightGrid();
        grid.rows = 3;
        grid.cols = 3;
        grid.cellSizeM = 10.0;
        grid.heights = new double[]{100, 100, 100, 100, 104, 100, 100, 100, 100};
        snapshot.grid = grid;
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        assertEquals(8, report.terrainTriangles);
        String text = report.joined();
        assertTrue(text.contains("built from a 3×3 grid"));
        assertTrue(text.contains("scaffolded"));
    }

    @Test
    public void obstaclesRunTheSubtractionWithItsAssumptionStated() {
        DollPayloads.TwinSnapshot snapshot = activeSnapshot();
        DollPayloads.HeightGrid grid = new DollPayloads.HeightGrid();
        grid.rows = 3;
        grid.cols = 3;
        grid.cellSizeM = 10.0;
        grid.heights = new double[]{100, 100, 100, 100, 100, 100, 100, 100, 100};
        snapshot.grid = grid;
        DollPayloads.Obstacle obstacle = new DollPayloads.Obstacle();
        obstacle.name = "barn";
        obstacle.centerEastM = 15.0;
        obstacle.centerNorthM = 15.0;
        obstacle.sizeEastM = 10.0;
        obstacle.sizeNorthM = 10.0;
        obstacle.topM = 200.0; // above the working ceiling (150): its column blocks fully
        snapshot.obstacles.add(obstacle);
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        String text = report.joined();
        assertTrue(text.contains("Safe volume:"));
        assertTrue(text.contains("a stated assumption, not a rule"));
        assertTrue(text.contains("1 of 9 columns blocked"));
    }

    @Test
    public void windIsLaidOverTheGeometry() {
        DollPayloads.TwinSnapshot snapshot = activeSnapshot();
        snapshot.windSpeedMps = 3.0;
        snapshot.windFromDeg = 270.0;
        ShadowEnvironment.Report report = ShadowEnvironment.build(snapshot);
        assertTrue(report.joined().contains("Wind in the environment: 3.0 m/s from 270°"));
    }
}
