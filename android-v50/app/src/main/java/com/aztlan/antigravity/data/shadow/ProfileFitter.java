package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure-logic multi-view profile fitting for the v12 local vision pipeline.
 *
 * Takes the per-frame width profiles produced by
 * {@link LocalVisualFeatureExtractor} (plain float arrays, no Android types,
 * so this class is JVM-unit-testable), aligns them across frames, and
 * combines them into one fitted profile. Every slice of the fitted profile
 * is tagged MEASURED when real frames support it or INFERRED when it was
 * filled in by interpolation, and every detected feature (neck, shoulder,
 * handle/hole, protrusion) carries its own confidence and origin. Nothing
 * here claims semantic understanding: a "neck" is a measured local width
 * minimum, not a recognized object part.
 */
final class ProfileFitter {
    static final int SLICES = 16;

    enum Origin { MEASURED, INFERRED }

    /** One frame's width profile: widths and center offsets per slice,
     * normalized by the object's pixel height, slice 0 at the top. */
    static final class FrameProfile {
        final float angleDegrees;
        final float[] widths;
        final float[] centerOffsets;
        /** Interior background gap as a fraction of slice width, per slice. */
        final float[] gapFractions;
        final float symmetry;
        final float confidence;

        FrameProfile(float angleDegrees, float[] widths, float[] centerOffsets,
                     float[] gapFractions, float symmetry, float confidence) {
            this.angleDegrees = angleDegrees;
            this.widths = copySlices(widths);
            this.centerOffsets = copySlices(centerOffsets);
            this.gapFractions = copySlices(gapFractions);
            this.symmetry = symmetry;
            this.confidence = confidence;
        }

        private static float[] copySlices(float[] values) {
            float[] out = new float[SLICES];
            if (values != null) System.arraycopy(values, 0, out, 0, Math.min(SLICES, values.length));
            return out;
        }
    }

    static final class Feature {
        final String type;
        final int slice;
        final float confidence;
        final Origin origin;
        final String detail;

        Feature(String type, int slice, float confidence, Origin origin, String detail) {
            this.type = type;
            this.slice = slice;
            this.confidence = confidence;
            this.origin = origin;
            this.detail = detail;
        }

        @Override public String toString() {
            return String.format(Locale.US, "%s at slice %d (confidence %.0f%%, %s): %s",
                    type, slice, confidence * 100f, origin, detail);
        }
    }

    static final class FittedProfile {
        final float[] widths;
        final float[] centerOffsets;
        final float[] sliceConfidence;
        final Origin[] sliceOrigin;
        final List<Feature> features;
        /** Rotational coverage of the contributing frame angles, degrees. */
        final float coverageDegrees;
        /** Frame-to-frame width consistency of the inputs, 0..1. */
        final float consistency;
        final int framesUsed;

        FittedProfile(float[] widths, float[] centerOffsets, float[] sliceConfidence,
                      Origin[] sliceOrigin, List<Feature> features, float coverageDegrees,
                      float consistency, int framesUsed) {
            this.widths = widths;
            this.centerOffsets = centerOffsets;
            this.sliceConfidence = sliceConfidence;
            this.sliceOrigin = sliceOrigin;
            this.features = features;
            this.coverageDegrees = coverageDegrees;
            this.consistency = consistency;
            this.framesUsed = framesUsed;
        }

        int measuredSliceCount() {
            int count = 0;
            for (Origin origin : sliceOrigin) if (origin == Origin.MEASURED) count++;
            return count;
        }

        int inferredSliceCount() { return sliceOrigin.length - measuredSliceCount(); }

        /** Fitted radius (half width, height-normalized) at height fraction
         * t, 0 = top, 1 = bottom, linearly interpolated between slices. */
        float radiusAtHeightFraction(float t) {
            if (widths.length == 0) return 0f;
            float clamped = Math.max(0f, Math.min(1f, t));
            float position = clamped * (widths.length - 1);
            int lo = (int) Math.floor(position);
            int hi = Math.min(widths.length - 1, lo + 1);
            float blend = position - lo;
            return (widths[lo] + (widths[hi] - widths[lo]) * blend) * 0.5f;
        }
    }

    private ProfileFitter() { }

    static FittedProfile fit(List<FrameProfile> frames, float consistency) {
        List<FrameProfile> usable = new ArrayList<>();
        if (frames != null) {
            for (FrameProfile frame : frames) if (frame != null) usable.add(frame);
        }
        float[] widths = new float[SLICES];
        float[] offsets = new float[SLICES];
        float[] confidence = new float[SLICES];
        Origin[] origin = new Origin[SLICES];
        Arrays.fill(origin, Origin.INFERRED);
        if (usable.isEmpty()) {
            return new FittedProfile(widths, offsets, confidence, origin,
                    new ArrayList<>(), 0f, 0f, 0);
        }

        // Align centerlines first: each frame is re-centered on its own mean
        // offset so a subject that drifted in frame does not widen the fit.
        float[][] alignedWidths = new float[usable.size()][SLICES];
        float[][] alignedOffsets = new float[usable.size()][SLICES];
        for (int f = 0; f < usable.size(); f++) {
            FrameProfile frame = usable.get(f);
            float meanOffset = 0f;
            int counted = 0;
            for (int s = 0; s < SLICES; s++) {
                if (frame.widths[s] > 0f) { meanOffset += frame.centerOffsets[s]; counted++; }
            }
            if (counted > 0) meanOffset /= counted;
            for (int s = 0; s < SLICES; s++) {
                alignedWidths[f][s] = frame.widths[s];
                alignedOffsets[f][s] = frame.centerOffsets[s] - meanOffset;
            }
        }

        // Combine across frames by median: one bad silhouette cannot drag
        // the fitted width the way a mean would let it.
        for (int s = 0; s < SLICES; s++) {
            float[] sliceWidths = new float[usable.size()];
            float[] sliceOffsets = new float[usable.size()];
            int present = 0;
            for (int f = 0; f < usable.size(); f++) {
                if (alignedWidths[f][s] > 0f) {
                    sliceWidths[present] = alignedWidths[f][s];
                    sliceOffsets[present] = alignedOffsets[f][s];
                    present++;
                }
            }
            if (present * 2 >= usable.size() && present > 0) {
                widths[s] = median(sliceWidths, present);
                offsets[s] = median(sliceOffsets, present);
                origin[s] = Origin.MEASURED;
                float spread = 0f;
                for (int f = 0; f < present; f++) spread += Math.abs(sliceWidths[f] - widths[s]);
                spread /= present;
                confidence[s] = clamp01(1f - spread / Math.max(0.02f, widths[s]));
            }
        }

        // Slices no majority of frames measured are filled by interpolation
        // between the nearest measured slices and stay tagged INFERRED.
        fillMissing(widths, origin);
        fillMissing(offsets, null);
        for (int s = 0; s < SLICES; s++) {
            if (origin[s] == Origin.INFERRED) confidence[s] = Math.min(confidence[s], 0.35f);
            else if (confidence[s] <= 0f) confidence[s] = 0.6f;
        }

        List<Feature> features = detectFeatures(usable, widths, origin);
        return new FittedProfile(widths, offsets, confidence, origin, features,
                coverageDegrees(usable), clamp01(consistency), usable.size());
    }

    private static List<Feature> detectFeatures(List<FrameProfile> frames,
                                                float[] widths, Origin[] origin) {
        List<Feature> features = new ArrayList<>();
        for (int s = 1; s < SLICES - 1; s++) {
            float neighbors = (widths[s - 1] + widths[s + 1]) * 0.5f;
            if (neighbors <= 0.01f || widths[s] <= 0.01f) continue;
            if (widths[s] < neighbors * 0.78f) {
                float depth = 1f - widths[s] / neighbors;
                features.add(new Feature("neck", s, clamp01(depth * 2.2f),
                        origin[s], String.format(Locale.US,
                                "width %.3f vs neighbor average %.3f (height-normalized)",
                                widths[s], neighbors)));
            } else if (widths[s] > neighbors * 1.22f) {
                float height = widths[s] / neighbors - 1f;
                features.add(new Feature("protrusion", s, clamp01(height * 2.4f),
                        origin[s], String.format(Locale.US,
                                "width %.3f vs neighbor average %.3f (height-normalized)",
                                widths[s], neighbors)));
            }
        }
        for (int s = 0; s < SLICES / 2; s++) {
            if (widths[s] > 0.01f && widths[s + 1] > widths[s] * 1.30f) {
                features.add(new Feature("shoulder", s + 1,
                        clamp01((widths[s + 1] / widths[s] - 1f) * 1.8f), origin[s + 1],
                        String.format(Locale.US,
                                "width steps from %.3f to %.3f in the upper half",
                                widths[s], widths[s + 1])));
                break;
            }
        }
        // A handle or a through-hole shows up as background INSIDE the
        // bounding box: frames whose slice row splits into two foreground
        // runs with a gap between them. That split is direct pixel
        // evidence, so a majority of frames makes it MEASURED; a minority
        // is reported as an INFERRED candidate only.
        for (int s = 0; s < SLICES; s++) {
            int gapFrames = 0;
            float gapSum = 0f;
            for (FrameProfile frame : frames) {
                if (frame.gapFractions[s] > 0.04f) { gapFrames++; gapSum += frame.gapFractions[s]; }
            }
            if (gapFrames == 0) continue;
            float meanGap = gapSum / gapFrames;
            boolean measured = gapFrames * 2 >= frames.size();
            features.add(new Feature("handle-or-hole", s,
                    clamp01(0.4f + meanGap * 2f + 0.3f * gapFrames / Math.max(1, frames.size())),
                    measured ? Origin.MEASURED : Origin.INFERRED,
                    String.format(Locale.US,
                            "interior background gap in %d of %d frames, mean gap %.0f%% of slice width",
                            gapFrames, frames.size(), meanGap * 100f)));
        }
        return features;
    }

    private static void fillMissing(float[] values, Origin[] origin) {
        int first = -1, last = -1;
        for (int s = 0; s < SLICES; s++) {
            boolean present = origin == null ? values[s] != 0f : origin[s] == Origin.MEASURED;
            if (origin == null && values[s] == 0f) present = false;
            if (present) { if (first < 0) first = s; last = s; }
        }
        if (first < 0) return;
        for (int s = 0; s < first; s++) values[s] = values[first];
        for (int s = last + 1; s < SLICES; s++) values[s] = values[last];
        for (int s = first + 1; s < last; s++) {
            boolean present = origin == null ? values[s] != 0f : origin[s] == Origin.MEASURED;
            if (present) continue;
            int prev = s - 1;
            while (prev > first && (origin == null ? values[prev] == 0f && prev != first
                    : origin[prev] != Origin.MEASURED)) prev--;
            int next = s + 1;
            while (next < last && (origin == null ? false : origin[next] != Origin.MEASURED)) next++;
            if (origin == null) { // offsets: walk to the nearest non-zero anchors
                prev = s - 1; while (prev > first && values[prev] == 0f) prev--;
                next = s + 1; while (next < last && values[next] == 0f) next++;
            }
            float span = Math.max(1, next - prev);
            values[s] = values[prev] + (values[next] - values[prev]) * ((s - prev) / span);
        }
    }

    private static float coverageDegrees(List<FrameProfile> frames) {
        if (frames.size() < 2) return 0f;
        float[] angles = new float[frames.size()];
        for (int i = 0; i < frames.size(); i++) {
            float a = frames.get(i).angleDegrees % 360f;
            angles[i] = a < 0f ? a + 360f : a;
        }
        Arrays.sort(angles);
        float largestGap = 0f;
        for (int i = 0; i < angles.length; i++) {
            float next = i + 1 < angles.length ? angles[i + 1] : angles[0] + 360f;
            largestGap = Math.max(largestGap, next - angles[i]);
        }
        return 360f - largestGap;
    }

    private static float median(float[] values, int count) {
        float[] copy = Arrays.copyOf(values, count);
        Arrays.sort(copy);
        return copy[count / 2];
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
}
