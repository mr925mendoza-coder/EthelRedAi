package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure-Java 16-slice clay profile for ELM's CAD Studio sandbox.
 *
 * Clean-room Java port of the behavior in WonderSpark's
 * {@code claySculptEngine.ts} (ws-logo): a starting "clay ball" lump,
 * 16 horizontal molding slices carrying a normalized X radius, a
 * normalized Y (depth) radius and a center offset per slice, and the
 * 3-tap weighted smoothing the sculpt engine applies so curves flow
 * without jagged spikes. The overlay refinement pass itself lives in
 * {@link ClayRefinement} (ported from {@code clayRefinementLoop.ts}).
 *
 * Slice order in THIS class is slice 0 = BOTTOM, slice 15 = TOP (the
 * TS engine's order). The v12 vision pipeline (ProfileFitter /
 * PrintableModelRules) is top-first, so the loaders here reverse at
 * the boundary — see {@link #fromOuterRadiiMmTopFirst}.
 *
 * Radii are normalized: 1.0 = maxRadiusMm. No Android imports, so this
 * class is JVM-unit-testable.
 */
final class ClayProfile {
    static final int SLICES = 16;
    static final float MIN_RADIUS = 0.03f;
    static final float MAX_RADIUS = 1.25f;

    /** Normalized X radius per slice, slice 0 = bottom. */
    final float[] radiusX = new float[SLICES];
    /** Normalized Y (depth) radius per slice, slice 0 = bottom. */
    final float[] radiusY = new float[SLICES];
    /** Normalized center offset per slice (-0.35..0.35), slice 0 = bottom. */
    final float[] centerOffsetX = new float[SLICES];
    float heightMm;
    float maxRadiusMm;
    String title = "Clay profile";

    ClayProfile() { }

    /**
     * The neutral starting lump, ported from createRawClayBallProfile:
     * a sphere-ish ball, radius max(0.14, sqrt(max(0.02, 1 - y^2 * 0.92)))
     * with y in -1..1 across the height.
     */
    static ClayProfile clayBall(float heightMm, float widthMm) {
        ClayProfile profile = new ClayProfile();
        profile.heightMm = heightMm > 0f ? heightMm : 100f;
        profile.maxRadiusMm = widthMm > 0f ? widthMm * 0.5f : 50f;
        profile.title = "Raw sculpting clay ball";
        for (int i = 0; i < SLICES; i++) {
            float t = i / (float) (SLICES - 1);
            float yNorm = (t - 0.5f) * 2f;
            float r = Math.max(0.14f, (float) Math.sqrt(Math.max(0.02f, 1f - yNorm * yNorm * 0.92f)));
            profile.radiusX[i] = r;
            profile.radiusY[i] = r;
            profile.centerOffsetX[i] = 0f;
        }
        return profile;
    }

    /**
     * Builds a clay profile from the v12 printable rules output.
     *
     * @param outerRadiiMmTopFirst outer radius per slice in mm, slice 0 = TOP
     *                             (PrintableModelRules.Result order)
     * @param centerOffsetsTopFirst fitted center offsets, slice 0 = TOP, or null
     * @param heightMm              target height the radii were scaled to
     */
    static ClayProfile fromOuterRadiiMmTopFirst(float[] outerRadiiMmTopFirst,
                                                float[] centerOffsetsTopFirst,
                                                float heightMm) {
        ClayProfile profile = new ClayProfile();
        profile.heightMm = heightMm > 0f ? heightMm : 100f;
        profile.title = "Scan-fitted clay profile";
        float max = 0f;
        if (outerRadiiMmTopFirst != null) {
            for (float r : outerRadiiMmTopFirst) max = Math.max(max, r);
        }
        profile.maxRadiusMm = max > 0f ? max : 50f;
        for (int i = 0; i < SLICES; i++) {
            int topFirst = SLICES - 1 - i;
            float rMm = 0f;
            if (outerRadiiMmTopFirst != null && topFirst < outerRadiiMmTopFirst.length) {
                rMm = outerRadiiMmTopFirst[topFirst];
            }
            float normalized = clampRadius(rMm / profile.maxRadiusMm);
            profile.radiusX[i] = normalized;
            // The v12 fit is a width profile; depth starts equal to width
            // (the revolved assumption) until refinement or a drag says more.
            profile.radiusY[i] = normalized;
            float offset = 0f;
            if (centerOffsetsTopFirst != null && topFirst < centerOffsetsTopFirst.length) {
                offset = centerOffsetsTopFirst[topFirst];
            }
            profile.centerOffsetX[i] = Math.max(-0.35f, Math.min(0.35f, offset));
        }
        return profile;
    }

    ClayProfile copy() {
        ClayProfile out = new ClayProfile();
        System.arraycopy(radiusX, 0, out.radiusX, 0, SLICES);
        System.arraycopy(radiusY, 0, out.radiusY, 0, SLICES);
        System.arraycopy(centerOffsetX, 0, out.centerOffsetX, 0, SLICES);
        out.heightMm = heightMm;
        out.maxRadiusMm = maxRadiusMm;
        out.title = title;
        return out;
    }

    /** One 3-tap weighted smoothing pass (claySculptEngine.ts weights:
     * radii 0.22/0.56/0.22, offsets 0.25/0.50/0.25). */
    void smoothPass() {
        float[] rx = radiusX.clone();
        float[] ry = radiusY.clone();
        float[] ox = centerOffsetX.clone();
        for (int i = 0; i < SLICES; i++) {
            int prev = Math.max(0, i - 1);
            int next = Math.min(SLICES - 1, i + 1);
            radiusX[i] = clampRadius(rx[prev] * 0.22f + rx[i] * 0.56f + rx[next] * 0.22f);
            radiusY[i] = clampRadius(ry[prev] * 0.22f + ry[i] * 0.56f + ry[next] * 0.22f);
            centerOffsetX[i] = Math.max(-0.35f, Math.min(0.35f,
                    ox[prev] * 0.25f + ox[i] * 0.5f + ox[next] * 0.25f));
        }
    }

    /**
     * Overlay refinement against measured per-view silhouette widths,
     * delegated to {@link ClayRefinement} (the clayRefinementLoop.ts
     * port). View widths are full widths per ring in units of object
     * height, ring 0 = BOTTOM (this class's order), 0 = unseen.
     *
     * @return the refinement report, or null when there were not enough
     *         views to refine (profile left unchanged in that case too —
     *         the report still describes why; check report.stop)
     */
    ClayRefinement.Report refineAgainstViews(float[][] viewWidthsBottomFirst) {
        if (viewWidthsBottomFirst == null || heightMm <= 0f || maxRadiusMm <= 0f) return null;
        float[] startRx = new float[SLICES];
        float[] startRy = new float[SLICES];
        for (int i = 0; i < SLICES; i++) {
            startRx[i] = radiusX[i] * maxRadiusMm / heightMm;
            startRy[i] = radiusY[i] * maxRadiusMm / heightMm;
        }
        ClayRefinement.Result result = ClayRefinement.refine(viewWidthsBottomFirst, startRx, startRy);
        for (int i = 0; i < SLICES; i++) {
            radiusX[i] = clampRadius(result.rx[i] * heightMm / maxRadiusMm);
            radiusY[i] = clampRadius(result.ry[i] * heightMm / maxRadiusMm);
        }
        return result.report;
    }

    /** Interpolated normalized X radius at height fraction t (0 = bottom, 1 = top). */
    float radiusXAt(float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        float position = clamped * (SLICES - 1);
        int lo = (int) Math.floor(position);
        int hi = Math.min(SLICES - 1, lo + 1);
        float blend = position - lo;
        return radiusX[lo] + (radiusX[hi] - radiusX[lo]) * blend;
    }

    /** X radius in mm at slice i. */
    float radiusXMm(int i) { return radiusX[i] * maxRadiusMm; }

    void setRadiusX(int slice, float normalized) {
        if (slice < 0 || slice >= SLICES) return;
        radiusX[slice] = clampRadius(normalized);
    }

    static float clampRadius(float v) {
        if (!Float.isFinite(v)) return MIN_RADIUS;
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, v));
    }

    // --- sandbox JSON (clay_profile.json) --------------------------------

    JSONObject toJson() throws Exception {
        JSONObject json = new JSONObject();
        json.put("format", "ethelred-clay-profile-v1");
        json.put("title", title);
        json.put("heightMm", heightMm);
        json.put("maxRadiusMm", maxRadiusMm);
        json.put("radiusX", toArray(radiusX));
        json.put("radiusY", toArray(radiusY));
        json.put("centerOffsetX", toArray(centerOffsetX));
        return json;
    }

    static ClayProfile fromJson(JSONObject json) {
        if (json == null) return null;
        ClayProfile profile = new ClayProfile();
        profile.title = json.optString("title", "Clay profile");
        profile.heightMm = (float) json.optDouble("heightMm", 100.0);
        profile.maxRadiusMm = (float) json.optDouble("maxRadiusMm", 50.0);
        readArray(json.optJSONArray("radiusX"), profile.radiusX);
        readArray(json.optJSONArray("radiusY"), profile.radiusY);
        readArray(json.optJSONArray("centerOffsetX"), profile.centerOffsetX);
        return profile;
    }

    /**
     * Builds a clay profile from the reconstructor's fitted_profile.json
     * (arrays stored TOP-first, the v12 pipeline's order).
     */
    static ClayProfile fromFittedProfileJson(JSONObject json) {
        if (json == null) return null;
        float height = (float) json.optDouble("heightMm", 100.0);
        float[] outer = readFloatArray(json.optJSONArray("outerRadiiMm"));
        float[] offsets = readFloatArray(json.optJSONArray("centerOffsets"));
        if (outer == null || outer.length == 0) return null;
        ClayProfile profile = fromOuterRadiiMmTopFirst(outer, offsets, height);
        profile.title = "Scan-fitted clay profile";
        return profile;
    }

    /** Per-view widths from fitted_profile.json, converted to this class's
     * bottom-first ring order; null when the file carried none. */
    static float[][] viewWidthsFromFittedJson(JSONObject json) {
        if (json == null) return null;
        JSONArray views = json.optJSONArray("viewWidths");
        if (views == null || views.length() == 0) return null;
        float[][] out = new float[views.length()][];
        for (int v = 0; v < views.length(); v++) {
            float[] topFirst = readFloatArray(views.optJSONArray(v));
            if (topFirst == null) { out[v] = new float[SLICES]; continue; }
            float[] bottomFirst = new float[SLICES];
            for (int i = 0; i < SLICES; i++) {
                int src = SLICES - 1 - i;
                bottomFirst[i] = src < topFirst.length ? topFirst[src] : 0f;
            }
            out[v] = bottomFirst;
        }
        return out;
    }

    private static JSONArray toArray(float[] values) {
        JSONArray array = new JSONArray();
        for (float v : values) array.put((double) v);
        return array;
    }

    private static void readArray(JSONArray array, float[] out) {
        if (array == null) return;
        for (int i = 0; i < Math.min(SLICES, array.length()); i++) {
            out[i] = (float) array.optDouble(i, out[i]);
        }
    }

    private static float[] readFloatArray(JSONArray array) {
        if (array == null) return null;
        float[] out = new float[array.length()];
        for (int i = 0; i < array.length(); i++) out[i] = (float) array.optDouble(i, 0.0);
        return out;
    }
}
