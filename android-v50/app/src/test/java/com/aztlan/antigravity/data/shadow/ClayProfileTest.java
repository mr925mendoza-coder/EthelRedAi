package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * JVM tests for the v12.2 sandbox clay: the 16-slice profile, its
 * smoothing pass, the fitted-profile loading (top-first -> bottom-first
 * reversal), JSON round-trip, and the overlay refinement math ported
 * from WonderSpark's clayRefinementLoop.
 */
public class ClayProfileTest {

    @Test public void clayBallHas16SlicesAndBallShape() {
        ClayProfile ball = ClayProfile.clayBall(100, 80);
        assertEquals(ClayProfile.SLICES, ball.radiusX.length);
        assertEquals(100f, ball.heightMm, 0.001f);
        assertEquals(40f, ball.maxRadiusMm, 0.001f);
        // A ball is widest in the middle and narrower at both ends.
        float mid = ball.radiusX[ClayProfile.SLICES / 2];
        assertTrue(mid > ball.radiusX[0]);
        assertTrue(mid > ball.radiusX[ClayProfile.SLICES - 1]);
        for (float r : ball.radiusX) {
            assertTrue(r >= ClayProfile.MIN_RADIUS && r <= 1.0f);
        }
    }

    @Test public void smoothingPassTamesASpike() {
        ClayProfile profile = ClayProfile.clayBall(100, 100);
        profile.radiusX[8] = 1.2f;
        float before = profile.radiusX[8];
        profile.smoothPass();
        assertTrue("one smoothing pass must pull a spike toward its neighbours",
                profile.radiusX[8] < before);
        assertTrue(profile.radiusX[8] > profile.radiusX[0]);
    }

    @Test public void fittedRadiiAreReversedAndNormalized() {
        // Top-first radii (v12 pipeline order): narrow neck at the top,
        // wide body at the bottom.
        float[] topFirst = new float[ClayProfile.SLICES];
        for (int i = 0; i < topFirst.length; i++) topFirst[i] = 10f + i * 2f; // top=10 .. bottom=40
        ClayProfile profile = ClayProfile.fromOuterRadiiMmTopFirst(topFirst, null, 100);
        assertEquals(40f, profile.maxRadiusMm, 0.001f);
        // Clay order is bottom-first: slice 0 must be the wide bottom.
        assertEquals(1.0f, profile.radiusX[0], 0.001f);
        assertEquals(10f / 40f, profile.radiusX[ClayProfile.SLICES - 1], 0.001f);
        // Depth starts equal to width (revolved assumption).
        assertEquals(profile.radiusX[3], profile.radiusY[3], 0.0001f);
    }

    @Test public void jsonRoundTripPreservesProfile() throws Exception {
        ClayProfile profile = ClayProfile.clayBall(120, 90);
        profile.radiusX[4] = 0.5f;
        profile.centerOffsetX[4] = 0.12f;
        ClayProfile back = ClayProfile.fromJson(new JSONObject(profile.toJson().toString()));
        assertNotNull(back);
        assertEquals(120f, back.heightMm, 0.001f);
        assertEquals(45f, back.maxRadiusMm, 0.001f);
        assertEquals(0.5f, back.radiusX[4], 0.001f);
        assertEquals(0.12f, back.centerOffsetX[4], 0.001f);
    }

    @Test public void fittedJsonLoadsClayAndBottomFirstViewWidths() throws Exception {
        JSONObject json = new JSONObject();
        json.put("format", "tepeu-fitted-profile-v1");
        json.put("heightMm", 100.0);
        JSONArray outer = new JSONArray();
        for (int i = 0; i < ClayProfile.SLICES; i++) outer.put(20.0); // constant 20 mm radius
        json.put("outerRadiiMm", outer);
        JSONArray view = new JSONArray();
        for (int i = 0; i < ClayProfile.SLICES; i++) view.put(0.40); // full width 0.4 heights
        JSONArray views = new JSONArray();
        views.put(view);
        views.put(view);
        json.put("viewWidths", views);

        ClayProfile clay = ClayProfile.fromFittedProfileJson(json);
        assertNotNull(clay);
        assertEquals(20f, clay.maxRadiusMm, 0.001f);
        assertEquals(1.0f, clay.radiusX[0], 0.001f);

        float[][] widths = ClayProfile.viewWidthsFromFittedJson(json);
        assertNotNull(widths);
        assertEquals(2, widths.length);
        assertEquals(ClayProfile.SLICES, widths[0].length);
        assertEquals(0.40f, widths[0][0], 0.001f);
    }

    /** Silhouette half-width of an ellipse cross-section seen at theta. */
    private static float predictedHalfWidth(float rx, float ry, double theta) {
        double c = Math.cos(theta), s = Math.sin(theta);
        return (float) Math.sqrt(rx * rx * c * c + ry * ry * s * s);
    }

    @Test public void refinementConvergesOnSyntheticEllipseViews() {
        int views = 6;
        float trueRx = 0.40f, trueRy = 0.25f;
        float[][] viewWidths = new float[views][ClayProfile.SLICES];
        for (int k = 0; k < views; k++) {
            double theta = k / (double) views * Math.PI;
            for (int i = 0; i < ClayProfile.SLICES; i++) {
                viewWidths[k][i] = 2f * predictedHalfWidth(trueRx, trueRy, theta);
            }
        }
        // Start from a round lump of the wrong size; refinement must mold
        // it toward the ellipse and honestly report better agreement.
        ClayProfile profile = ClayProfile.clayBall(100, 60); // maxRadius 30mm -> 0.3 heights
        ClayRefinement.Report report = profile.refineAgainstViews(viewWidths);
        assertNotNull(report);
        assertTrue("agreement must improve: " + report.summary,
                report.agreementAfter > report.agreementBefore);
        assertTrue("agreement must end high: " + report.summary, report.agreementAfter > 0.85f);
        // The molded profile is no longer round: X radius exceeds Y radius.
        assertTrue(profile.radiusX[8] > profile.radiusY[8]);
    }

    @Test public void refinementWithOneViewReportsInsufficientViews() {
        float[][] oneView = new float[1][ClayProfile.SLICES];
        for (int i = 0; i < ClayProfile.SLICES; i++) oneView[0][i] = 0.5f;
        ClayProfile profile = ClayProfile.clayBall(100, 60);
        ClayRefinement.Report report = profile.refineAgainstViews(oneView);
        assertNotNull(report);
        assertEquals(ClayRefinement.Stop.INSUFFICIENT_VIEWS, report.stop);
    }
}
