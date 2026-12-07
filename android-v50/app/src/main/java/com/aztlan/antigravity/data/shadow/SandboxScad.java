package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java OpenSCAD generation for ELM's CAD Studio sandbox.
 *
 * Generates the SCAD for the sandbox the same way WonderSpark's
 * clay-to-SCAD builder does (buildVerifiedScadFromClayProfile in
 * {@code claySculptEngine.ts}, ws-logo): clean, human-readable,
 * parametric code with the target dimensions in the header, built
 * from the molded clay slices. For a revolved clay profile the solid
 * is a single {@code rotate_extrude} of the profile polygon — the
 * lathe form the TS engine's revolved mode approximates with stacked
 * frustums — so the sandbox render is fast and manifold.
 *
 * Honesty note carried into the generated file itself: rotate_extrude
 * revolves around the Z axis, so per-slice center offsets cannot be
 * expressed in it. The offsets stay recorded in clay_profile.json in
 * the sandbox; the generated SCAD says so in its header instead of
 * pretending they were applied.
 *
 * No Android imports: JVM-unit-testable.
 */
final class SandboxScad {

    private SandboxScad() { }

    /** One polygon point: {radiusMm, zMm}. */
    static List<double[]> polygonPoints(ClayProfile profile) {
        List<double[]> points = new ArrayList<>();
        points.add(new double[]{0.0, 0.0});
        for (int i = 0; i < ClayProfile.SLICES; i++) {
            float t = i / (float) (ClayProfile.SLICES - 1);
            double z = t * profile.heightMm;
            double r = Math.max(0.5, profile.radiusXMm(i));
            points.add(new double[]{r, z});
        }
        points.add(new double[]{0.0, profile.heightMm});
        return points;
    }

    /** Full revolved-solid SCAD for a clay profile. */
    static String buildRevolvedScad(ClayProfile profile, String title) {
        String safeTitle = title == null || title.trim().isEmpty()
                ? profile.title : title.trim();
        List<double[]> points = polygonPoints(profile);
        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM sandbox model\n");
        scad.append("// Shaped in CAD Studio from: ").append(safeTitle).append('\n');
        scad.append(String.format(Locale.US,
                "// Target size: %.1f mm tall, max radius %.1f mm · %d clay slices, revolved\n",
                profile.heightMm, profile.maxRadiusMm, ClayProfile.SLICES));
        scad.append("// Center offsets are recorded in clay_profile.json; rotate_extrude\n");
        scad.append("// revolves on the Z axis and cannot express them, so they are not applied here.\n");
        scad.append("height = ").append(num(profile.heightMm)).append(";\n");
        scad.append("max_radius = ").append(num(profile.maxRadiusMm)).append(";\n");
        scad.append("$fn = 64;\n\n");
        scad.append("rotate_extrude() polygon(points=[\n");
        for (int i = 0; i < points.size(); i++) {
            double[] p = points.get(i);
            scad.append("    [").append(num(p[0])).append(", ").append(num(p[1])).append("]");
            scad.append(i + 1 < points.size() ? ",\n" : "\n");
        }
        scad.append("]);\n");
        return scad.toString();
    }

    private static String num(double value) {
        return String.format(Locale.US, "%.3f", value);
    }
}
