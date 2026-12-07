package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for the v12.2 sandbox SCAD generator: a revolved profile
 * polygon with the right shape guarantees (non-negative radii, z
 * rising monotonically from base to top, caps on the axis).
 */
public class SandboxScadTest {

    @Test public void polygonHasCapsAndSixteenSlices() {
        ClayProfile profile = ClayProfile.clayBall(100, 80);
        List<double[]> points = SandboxScad.polygonPoints(profile);
        assertEquals(ClayProfile.SLICES + 2, points.size());
        assertEquals(0.0, points.get(0)[0], 0.0001); // base cap on the axis
        assertEquals(0.0, points.get(0)[1], 0.0001);
        double[] top = points.get(points.size() - 1);
        assertEquals(0.0, top[0], 0.0001);            // top cap on the axis
        assertEquals(100.0, top[1], 0.0001);
    }

    @Test public void polygonRadiiNonNegativeAndZRises() {
        ClayProfile profile = ClayProfile.clayBall(150, 90);
        List<double[]> points = SandboxScad.polygonPoints(profile);
        double prevZ = -1;
        for (double[] p : points) {
            assertTrue("radius must never be negative", p[0] >= 0.0);
            assertTrue("z must rise monotonically", p[1] >= prevZ);
            prevZ = p[1];
        }
    }

    @Test public void scadIsRevolvedParametricAndHonestAboutOffsets() {
        ClayProfile profile = ClayProfile.clayBall(100, 80);
        String scad = SandboxScad.buildRevolvedScad(profile, "Test ball");
        assertTrue(scad.contains("rotate_extrude()"));
        assertTrue(scad.contains("polygon(points="));
        assertTrue(scad.contains("height = 100.000;"));
        assertTrue(scad.contains("max_radius = 40.000;"));
        assertTrue("the header must admit offsets are not applied by rotate_extrude",
                scad.contains("cannot express them"));
    }

    @Test public void scadFollowsTheClayShape() {
        ClayProfile profile = ClayProfile.clayBall(100, 100);
        profile.radiusX[0] = 0.5f; // bottom slice radius = 25 mm
        String scad = SandboxScad.buildRevolvedScad(profile, null);
        assertTrue(scad.contains("[25.000, 0.000]"));
    }
}
