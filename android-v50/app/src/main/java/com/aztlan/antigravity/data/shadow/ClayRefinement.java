package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java clay overlay refinement loop for the CAD Studio sandbox.
 *
 * Clean-room Java port of the behavior in WonderSpark's
 * {@code clayRefinementLoop.ts} (ws-logo): the one-shot fused profile
 * is only the starting lump; this loop predicts how the clay would
 * look from each scanned view, overlays that on what the frame really
 * showed, measures the difference per ring, pushes the clay, and goes
 * around again — until it converges, stalls, runs out of budget, or
 * there are not enough views. A view that disagrees far below the pack
 * is quarantined at cycle 4 (named in the report), a falling score
 * halves the push rate instead of oscillating, and the BEST clay seen
 * survives — never merely the last one tried. The report says honestly
 * which stop happened.
 *
 * Units: everything is in "object heights" (1.0 = full height), so
 * widths from different frames are comparable. View angles are ASSUMED
 * to be an even sweep across the captured frames (silhouette width of
 * an ellipse repeats every 180 degrees, so the sweep covers 180), and
 * the report says so.
 *
 * No Android imports: JVM-unit-testable.
 */
final class ClayRefinement {
    static final float CONVERGE_AGREEMENT = 0.92f;
    static final float STALL_GAIN = 0.002f;
    static final int MAX_CYCLES = 40;
    private static final float MAX_PUSH_FRACTION = 0.10f;

    enum Stop { CONVERGED, STALLED, BUDGET, INSUFFICIENT_VIEWS }

    static final class Report {
        final Stop stop;
        final int cycles;
        final float agreementBefore;
        final float agreementAfter;
        final int viewsUsed;
        final List<Integer> quarantinedViews;
        final String summary;

        Report(Stop stop, int cycles, float agreementBefore, float agreementAfter,
               int viewsUsed, List<Integer> quarantinedViews, String summary) {
            this.stop = stop;
            this.cycles = cycles;
            this.agreementBefore = agreementBefore;
            this.agreementAfter = agreementAfter;
            this.viewsUsed = viewsUsed;
            this.quarantinedViews = quarantinedViews;
            this.summary = summary;
        }
    }

    static final class Result {
        /** Half-width radius along the width axis per ring, bottom -> top, object heights. */
        final float[] rx;
        /** Half-depth radius per ring, bottom -> top, object heights. */
        final float[] ry;
        final Report report;

        Result(float[] rx, float[] ry, Report report) {
            this.rx = rx;
            this.ry = ry;
            this.report = report;
        }
    }

    private ClayRefinement() { }

    /**
     * @param viewWidths one array per usable view: full silhouette width
     *                   per ring (bottom -> top) in object heights, 0 = unseen
     * @param startRx    starting lump X half-widths, object heights
     * @param startRy    starting lump Y half-widths, object heights
     */
    static Result refine(float[][] viewWidths, float[] startRx, float[] startRy) {
        int rings = startRx.length;
        int views = viewWidths == null ? 0 : viewWidths.length;
        float[] thetas = new float[views];
        for (int k = 0; k < views; k++) thetas[k] = (float) (k / Math.max(1, views) * Math.PI);

        float maxR0 = 0.05f;
        for (float v : startRx) maxR0 = Math.max(maxR0, v);
        for (float v : startRy) maxR0 = Math.max(maxR0, v);
        float maxStep = maxR0 * MAX_PUSH_FRACTION;

        if (views < 2) {
            return new Result(startRx.clone(), startRy.clone(), new Report(
                    Stop.INSUFFICIENT_VIEWS, 0, 0f, 0f, views, new ArrayList<>(),
                    "Only one usable view, so depth is a guess (not seen). Add more angles "
                            + "(video orbit or several photos) to mold real depth."));
        }

        boolean[] quarantined = new boolean[views];
        float[] rx = startRx.clone();
        float[] ry = startRy.clone();
        float[] pv = perViewAgreement(rx, ry, viewWidths, thetas);
        float before = totalAgreement(pv, quarantined);
        float[] bestRx = rx.clone();
        float[] bestRy = ry.clone();
        float bestScore = before;
        float rate = 0.5f;
        float prevScore = before;
        int convergedStreak = 0;
        int stallStreak = 0;
        Stop stop = Stop.BUDGET;
        int cycles = 0;

        for (int cycle = 1; cycle <= MAX_CYCLES; cycle++) {
            cycles = cycle;

            // Quarantine: a view far below the pack drags the clay, so it
            // stops pushing (and is named in the report).
            if (cycle == 4) {
                float[] sorted = pv.clone();
                Arrays.sort(sorted);
                float median = sorted[sorted.length / 2];
                int remaining = 0;
                for (boolean q : quarantined) if (!q) remaining++;
                for (int k = 0; k < views; k++) {
                    if (pv[k] < median - 0.2f && remaining > 2) {
                        quarantined[k] = true;
                        remaining--;
                    }
                }
            }

            float[] nextRx = rx.clone();
            float[] nextRy = ry.clone();
            for (int i = 0; i < rings; i++) {
                float numX = 0f, denX = 0f, numY = 0f, denY = 0f;
                for (int k = 0; k < views; k++) {
                    if (quarantined[k]) continue;
                    float o = viewWidthAt(viewWidths, k, i) * 0.5f;
                    if (!(o > 0f)) continue;
                    float p = predictedHalfWidth(rx[i], ry[i], thetas[k]);
                    float err = o - p; // + = clay too thin here, - = too fat
                    float c = (float) Math.cos(thetas[k]);
                    float s = (float) Math.sin(thetas[k]);
                    float c2 = c * c;
                    float s2 = s * s;
                    numX += err * c2;
                    denX += c2;
                    numY += err * s2;
                    denY += s2;
                }
                // Only push an axis some view actually constrains (never
                // invent radius no view supports).
                if (denX > 0.25f) nextRx[i] = rx[i] + clamp(rate * numX / denX, -maxStep, maxStep);
                if (denY > 0.25f) nextRy[i] = ry[i] + clamp(rate * numY / denY, -maxStep, maxStep);
            }
            rx = smoothAndClamp(nextRx, maxStep);
            ry = smoothAndClamp(nextRy, maxStep);
            for (int i = 0; i < rings; i++) {
                rx[i] = clamp(rx[i], 0.02f, 1.5f);
                ry[i] = clamp(ry[i], 0.02f, 1.5f);
            }

            pv = perViewAgreement(rx, ry, viewWidths, thetas);
            float score = totalAgreement(pv, quarantined);

            if (score < prevScore - 1e-6f) rate = Math.max(0.05f, rate / 2f); // back off, don't oscillate
            if (score > bestScore) {
                bestScore = score;
                bestRx = rx.clone();
                bestRy = ry.clone();
            }

            boolean allGood = true;
            for (int k = 0; k < views; k++) {
                if (!quarantined[k] && pv[k] < CONVERGE_AGREEMENT) { allGood = false; break; }
            }
            convergedStreak = allGood ? convergedStreak + 1 : 0;
            stallStreak = (score - prevScore < STALL_GAIN) ? stallStreak + 1 : 0;
            prevScore = score;

            if (convergedStreak >= 2) { stop = Stop.CONVERGED; break; }
            if (stallStreak >= 3) { stop = Stop.STALLED; break; }
        }

        // The best clay seen survives, never merely the last one tried.
        List<Integer> quarantinedList = new ArrayList<>();
        for (int k = 0; k < views; k++) if (quarantined[k]) quarantinedList.add(k + 1);
        int viewsUsed = views - quarantinedList.size();
        String summary;
        if (stop == Stop.CONVERGED) {
            summary = String.format(Locale.US,
                    "Converged after %d cycles: the clay matches %d view(s) at %s (was %s). "
                            + "View angles were assumed to be an even sweep, not measured.",
                    cycles, viewsUsed, pct(bestScore), pct(before));
        } else if (stop == Stop.STALLED) {
            summary = String.format(Locale.US,
                    "STALLED after %d cycles at %s agreement (was %s): a simple round-ish body "
                            + "cannot match every view (handles, holes or mixed angles). Treat the shape as approximate.",
                    cycles, pct(bestScore), pct(before));
        } else {
            summary = String.format(Locale.US,
                    "Hit the %d-cycle budget at %s agreement (was %s). Treat the shape as approximate.",
                    MAX_CYCLES, pct(bestScore), pct(before));
        }
        if (!quarantinedList.isEmpty()) {
            summary += " Ignored disagreeing view(s): " + join(quarantinedList) + ".";
        }
        return new Result(bestRx, bestRy, new Report(stop, cycles, before, bestScore,
                viewsUsed, quarantinedList, summary));
    }

    private static float viewWidthAt(float[][] viewWidths, int view, int ring) {
        float[] widths = viewWidths[view];
        if (widths == null || ring >= widths.length) return 0f;
        return widths[ring];
    }

    private static float predictedHalfWidth(float rx, float ry, float theta) {
        float c = (float) Math.cos(theta);
        float s = (float) Math.sin(theta);
        return (float) Math.sqrt(rx * rx * c * c + ry * ry * s * s);
    }

    /** Mean min/max width ratio over the rings a view actually observed (1 = perfect overlap). */
    private static float viewAgreement(float[] rx, float[] ry, float[] obs, float theta) {
        float sum = 0f;
        int n = 0;
        for (int i = 0; i < rx.length; i++) {
            float o = (obs != null && i < obs.length ? obs[i] : 0f) * 0.5f;
            if (!(o > 0f)) continue;
            float p = predictedHalfWidth(rx[i], ry[i], theta);
            sum += Math.min(p, o) / Math.max(Math.max(p, o), 1e-6f);
            n++;
        }
        return n > 0 ? sum / n : 0f;
    }

    private static float[] perViewAgreement(float[] rx, float[] ry, float[][] viewWidths, float[] thetas) {
        float[] out = new float[viewWidths.length];
        for (int k = 0; k < viewWidths.length; k++) {
            out[k] = viewAgreement(rx, ry, viewWidths[k], thetas[k]);
        }
        return out;
    }

    private static float totalAgreement(float[] pv, boolean[] quarantined) {
        float sum = 0f;
        int n = 0;
        for (int k = 0; k < pv.length; k++) {
            if (!quarantined[k]) { sum += pv[k]; n++; }
        }
        return n > 0 ? sum / n : 0f;
    }

    private static float[] smoothAndClamp(float[] arr, float maxStep) {
        float[] out = arr.clone();
        for (int i = 0; i < arr.length; i++) {
            float a = arr[Math.max(0, i - 1)];
            float b = arr[Math.min(arr.length - 1, i + 1)];
            out[i] = arr[i] * 0.6f + (a + b) * 0.2f;
        }
        // Spike clamp: one ring may not stick out of its neighbours by
        // more than maxStep.
        for (int i = 1; i < out.length - 1; i++) {
            float hi = Math.max(out[i - 1], out[i + 1]) + maxStep;
            float lo = Math.min(out[i - 1], out[i + 1]) - maxStep;
            out[i] = clamp(out[i], lo, hi);
        }
        return out;
    }

    private static String pct(float n) { return Math.round(n * 100f) + "%"; }

    private static String join(List<Integer> values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(values.get(i));
        }
        return out.toString();
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
