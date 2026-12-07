package com.aztlan.antigravity.data.shadow;

import java.util.Locale;

/**
 * Pure-logic printable-model rules for the v12 local vision pipeline.
 *
 * Turns a {@link ProfileFitter.FittedProfile} into millimetre dimensions a
 * printer can actually use: one consistent scale for the whole profile,
 * a minimum wall thickness enforced on the hollowed shell, an optional
 * base, and a smoothing pass that can preserve sharp transitions at
 * detected feature slices. The result also reports which slices are
 * measured geometry and which are inferred, so the numbers never pretend
 * to more evidence than the scan frames provided. No Android types:
 * JVM-unit-testable.
 */
final class PrintableModelRules {
    static final float DEFAULT_MIN_WALL_MM = 1.2f;
    static final float DEFAULT_TARGET_HEIGHT_MM = 100f;
    /** Smallest inner radius a hollowed slice may keep, in mm. */
    static final float MIN_INNER_RADIUS_MM = 0.4f;

    static final class Options {
        final float targetHeightMm;
        final float minWallMm;
        final boolean hollow;
        final boolean addBase;
        final float baseThicknessMm;
        /** True keeps radii at feature slices untouched by smoothing. */
        final boolean preserveSharpTransitions;

        Options(float targetHeightMm, float minWallMm, boolean hollow, boolean addBase,
                float baseThicknessMm, boolean preserveSharpTransitions) {
            this.targetHeightMm = targetHeightMm > 0f ? targetHeightMm : DEFAULT_TARGET_HEIGHT_MM;
            this.minWallMm = minWallMm > 0f ? minWallMm : DEFAULT_MIN_WALL_MM;
            this.hollow = hollow;
            this.addBase = addBase;
            this.baseThicknessMm = baseThicknessMm > 0f ? baseThicknessMm : 2f;
            this.preserveSharpTransitions = preserveSharpTransitions;
        }

        static Options defaults() {
            return new Options(DEFAULT_TARGET_HEIGHT_MM, DEFAULT_MIN_WALL_MM,
                    true, true, 2f, false);
        }
    }

    static final class Result {
        /** Outer radius per slice, mm, after scaling, wall rules, smoothing. */
        final float[] outerRadiiMm;
        /** Inner radius per slice, mm; all zero when the model is solid. */
        final float[] innerRadiiMm;
        /** Single scale applied to every slice: mm per height-normalized unit. */
        final float scaleMmPerUnit;
        final float baseRadiusMm;
        final float baseHeightMm;
        /** Slices whose outer radius was raised to satisfy the wall rule. */
        final int wallEnforcements;
        final String report;

        Result(float[] outerRadiiMm, float[] innerRadiiMm, float scaleMmPerUnit,
               float baseRadiusMm, float baseHeightMm, int wallEnforcements, String report) {
            this.outerRadiiMm = outerRadiiMm;
            this.innerRadiiMm = innerRadiiMm;
            this.scaleMmPerUnit = scaleMmPerUnit;
            this.baseRadiusMm = baseRadiusMm;
            this.baseHeightMm = baseHeightMm;
            this.wallEnforcements = wallEnforcements;
            this.report = report;
        }

        /** Outer radius in height-normalized units (STL height = target height). */
        float outerRadiusAtHeightFraction(float t) {
            if (outerRadiiMm.length == 0 || scaleMmPerUnit <= 0f) return 0f;
            float clamped = Math.max(0f, Math.min(1f, t));
            float position = clamped * (outerRadiiMm.length - 1);
            int lo = (int) Math.floor(position);
            int hi = Math.min(outerRadiiMm.length - 1, lo + 1);
            float blend = position - lo;
            float mm = outerRadiiMm[lo] + (outerRadiiMm[hi] - outerRadiiMm[lo]) * blend;
            return mm / scaleMmPerUnit;
        }
    }

    private PrintableModelRules() { }

    static Result apply(ProfileFitter.FittedProfile fitted, Options options) {
        if (options == null) options = Options.defaults();
        int slices = fitted == null ? 0 : fitted.widths.length;
        float[] outer = new float[slices];
        float[] inner = new float[slices];
        float scale = options.targetHeightMm; // widths are height-normalized: height = 1 unit
        if (fitted != null) {
            for (int s = 0; s < slices; s++) outer[s] = fitted.widths[s] * 0.5f * scale;
        }

        boolean[] sharp = new boolean[slices];
        if (fitted != null) {
            for (ProfileFitter.Feature feature : fitted.features) {
                if (feature.slice >= 0 && feature.slice < slices) sharp[feature.slice] = true;
            }
        }
        if (!options.preserveSharpTransitions) smooth(outer, sharp);

        int enforcements = 0;
        if (options.hollow) {
            float floorOuter = options.minWallMm + MIN_INNER_RADIUS_MM;
            for (int s = 0; s < slices; s++) {
                if (outer[s] <= 0f) { inner[s] = 0f; continue; }
                if (outer[s] < floorOuter) { outer[s] = floorOuter; enforcements++; }
                inner[s] = outer[s] - options.minWallMm;
            }
        }

        float maxOuter = 0f;
        for (float r : outer) maxOuter = Math.max(maxOuter, r);
        float baseRadius = options.addBase ? maxOuter * 1.15f + 1f : 0f;
        float baseHeight = options.addBase ? options.baseThicknessMm : 0f;

        return new Result(outer, inner, scale, baseRadius, baseHeight,
                enforcements, buildReport(fitted, options, enforcements, baseRadius, baseHeight));
    }

    /** Wall thickness a hollowed slice actually gets, in mm. */
    static float wallThicknessMm(float outerRadiusMm, float innerRadiusMm) {
        return Math.max(0f, outerRadiusMm - innerRadiusMm);
    }

    private static void smooth(float[] radii, boolean[] sharp) {
        float[] copy = radii.clone();
        for (int i = 1; i < radii.length - 1; i++) {
            if (sharp[i]) continue; // a detected neck/shoulder edge stays an edge
            radii[i] = (copy[i - 1] + 2f * copy[i] + copy[i + 1]) * 0.25f;
        }
    }

    private static String buildReport(ProfileFitter.FittedProfile fitted, Options options,
                                      int enforcements, float baseRadius, float baseHeight) {
        StringBuilder out = new StringBuilder("Printable-model rules (v12): ");
        out.append(String.format(Locale.US,
                "target height %.0f mm, one consistent scale of %.1f mm per unit applied to all slices; ",
                options.targetHeightMm, options.targetHeightMm));
        if (options.hollow) {
            out.append(String.format(Locale.US,
                    "hollowed with minimum wall %.1f mm (%d slice(s) raised to meet it); ",
                    options.minWallMm, enforcements));
        } else {
            out.append("solid (no hollowing); ");
        }
        if (options.addBase) {
            out.append(String.format(Locale.US, "base %.1f mm radius x %.1f mm thick; ",
                    baseRadius, baseHeight));
        } else {
            out.append("no base; ");
        }
        out.append(options.preserveSharpTransitions
                ? "sharp transitions preserved at detected features."
                : "profile smoothed except at detected feature slices.");
        if (fitted != null) {
            out.append(String.format(Locale.US, " Measured vs inferred: %d of %d slices MEASURED, %d INFERRED.",
                    fitted.measuredSliceCount(), fitted.widths.length, fitted.inferredSliceCount()));
        }
        return out.toString();
    }
}
