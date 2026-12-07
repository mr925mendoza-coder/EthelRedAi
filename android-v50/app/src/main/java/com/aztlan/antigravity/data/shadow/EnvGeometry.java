package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Shadow's geometry bench (EthelRedAi v41): the pure maths the
 * environment builder stands on — no Android, no engine, just
 * numbers that can be checked on a JVM bench.
 *
 * Three benches:
 *   1. BUBBLES — two spheres (hers around the phone, the drone's
 *      uncertainty sphere around the pin) and their INTERSECTION:
 *      the sweet spot as a real volume, computed with the analytic
 *      sphere–sphere lens formula, not estimated.
 *   2. TERRAIN — a height grid becomes a triangle mesh (and the
 *      same mesh as OpenSCAD polyhedron text the Shadow's engine
 *      can render/shelve through the usual gates).
 *   3. SAFE VOLUME — airspace as subtraction on the grid: for every
 *      column, the free height is the ceiling minus the higher of
 *      terrain and any obstacle top over that column; the sum is
 *      the volume she may be in. Obstacles the twin does not hold
 *      are not invented — no obstacle list, no subtraction claim.
 *
 * Local frame: metres, x = east, y = north, z = up, origin at the
 * grid's south-west corner (terrain) or at the phone (bubbles).
 */
final class EnvGeometry {

    private EnvGeometry() { }

    // --- bubbles ------------------------------------------------------------

    /** Volume of one sphere. */
    static double sphereVolume(double radiusM) {
        if (radiusM <= 0.0) return 0.0;
        return 4.0 / 3.0 * Math.PI * radiusM * radiusM * radiusM;
    }

    /**
     * The intersection volume of two spheres whose centres are
     * {@code distanceM} apart — the analytic lens formula.
     * Disjoint spheres intersect in nothing; a sphere wholly inside
     * the other intersects in its own whole volume.
     */
    static double sphereIntersectionVolume(double r1, double r2, double distanceM) {
        if (r1 <= 0.0 || r2 <= 0.0) return 0.0;
        double d = Math.max(0.0, distanceM);
        if (d >= r1 + r2) return 0.0;
        double smaller = Math.min(r1, r2);
        if (d <= Math.abs(r1 - r2)) return sphereVolume(smaller);
        double sum = r1 + r2;
        double term = Math.PI * Math.pow(sum - d, 2.0)
                * (d * d + 2.0 * d * sum - 3.0 * (r1 - r2) * (r1 - r2));
        return term / (12.0 * d);
    }

    /** True when the drone sphere's centre sits inside her sphere with its whole ring to spare. */
    static boolean whollyInside(double outerRadiusM, double innerRadiusM, double distanceM) {
        return distanceM + innerRadiusM <= outerRadiusM;
    }

    // --- terrain mesh ---------------------------------------------------------

    /** A built terrain: the mesh plus the numbers the report quotes. */
    static final class TerrainMesh {
        /** Vertex rows: {eastM, northM, upM} per grid node. */
        final List<double[]> vertices = new ArrayList<>();
        /** Triangle index triples into {@link #vertices}. */
        final List<int[]> faces = new ArrayList<>();
        double minZ;
        double maxZ;

        int triangleCount() { return faces.size(); }

        double reliefM() { return maxZ - minZ; }
    }

    /**
     * Builds the terrain mesh from a height grid (row 0 = northern
     * edge, DemGrid's convention). The grid's base sits at its own
     * minimum elevation so heights in the mesh are relief metres.
     */
    static TerrainMesh terrainMesh(int rows, int cols, double cellSizeM, double[] heights) {
        TerrainMesh mesh = new TerrainMesh();
        if (rows < 2 || cols < 2 || heights == null || heights.length != rows * cols) {
            return mesh;
        }
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (double height : heights) {
            if (height < min) min = height;
            if (height > max) max = height;
        }
        mesh.minZ = min;
        mesh.maxZ = max;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                double east = col * cellSizeM;
                double north = (rows - 1 - row) * cellSizeM;
                double up = heights[row * cols + col] - min;
                mesh.vertices.add(new double[]{east, north, up});
            }
        }
        for (int row = 0; row < rows - 1; row++) {
            for (int col = 0; col < cols - 1; col++) {
                int a = row * cols + col;
                int b = a + 1;
                int c = a + cols;
                int d = c + 1;
                mesh.faces.add(new int[]{a, c, b});
                mesh.faces.add(new int[]{b, c, d});
            }
        }
        return mesh;
    }

    /** The terrain mesh as OpenSCAD polyhedron text (the Shadow engine's own language). */
    static String terrainScad(TerrainMesh mesh, String title) {
        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM shadow environment terrain\n");
        scad.append("// ").append(title == null ? "terrain" : title).append('\n');
        scad.append(String.format(Locale.US,
                "// %d triangles, relief %.1f m, heights relative to the grid minimum\n",
                mesh.triangleCount(), mesh.reliefM()));
        scad.append("polyhedron(points=[\n");
        for (int i = 0; i < mesh.vertices.size(); i++) {
            double[] v = mesh.vertices.get(i);
            scad.append(String.format(Locale.US, "    [%.2f, %.2f, %.2f]", v[0], v[1], v[2]));
            scad.append(i + 1 < mesh.vertices.size() ? ",\n" : "\n");
        }
        scad.append("], faces=[\n");
        for (int i = 0; i < mesh.faces.size(); i++) {
            int[] f = mesh.faces.get(i);
            scad.append(String.format(Locale.US, "    [%d, %d, %d]", f[0], f[1], f[2]));
            scad.append(i + 1 < mesh.faces.size() ? ",\n" : "\n");
        }
        scad.append("]);\n");
        return scad.toString();
    }

    // --- the string -----------------------------------------------------------

    /** The string's length between two local-frame points. */
    static double segmentLength(double[] a, double[] b) {
        double dx = b[0] - a[0];
        double dy = b[1] - a[1];
        double dz = b[2] - a[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The string as SCAD: a hull of two small spheres — robust at any angle, no rotation maths to get wrong. */
    static String segmentScad(double[] a, double[] b, double radiusM) {
        return String.format(Locale.US,
                "hull() { translate([%.2f, %.2f, %.2f]) sphere(r=%.2f); "
                        + "translate([%.2f, %.2f, %.2f]) sphere(r=%.2f); }",
                a[0], a[1], a[2], radiusM, b[0], b[1], b[2], radiusM);
    }

    /** A bubble as SCAD. */
    static String sphereScad(double[] center, double radiusM) {
        return String.format(Locale.US,
                "translate([%.2f, %.2f, %.2f]) sphere(r=%.2f);",
                center[0], center[1], center[2], radiusM);
    }

    // --- safe volume ------------------------------------------------------------

    /** The subtraction's result: free volume plus how much of the plan it cost. */
    static final class SafeVolume {
        double freeVolumeM3;
        double totalVolumeM3;
        int blockedColumns;
        int totalColumns;

        double freeFraction() {
            return totalColumns == 0 ? 0.0 : 1.0 - (double) blockedColumns / (double) totalColumns;
        }
    }

    /**
     * Airspace minus terrain minus obstacles, column by column.
     * Heights are absolute (same datum as the grid); the ceiling is
     * absolute too. An obstacle covers a column when the column's
     * centre falls inside the obstacle's footprint; its top then
     * raises the column's floor.
     */
    static SafeVolume safeVolume(int rows, int cols, double cellSizeM, double[] heights,
                                 double ceilingM, List<ObstacleBox> obstacles) {
        SafeVolume result = new SafeVolume();
        if (rows < 2 || cols < 2 || heights == null || heights.length != rows * cols) {
            return result;
        }
        double cellArea = cellSizeM * cellSizeM;
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                double east = (col + 0.5) * cellSizeM;
                double north = (rows - 1 - row + 0.5) * cellSizeM;
                double floor = heights[row * cols + col];
                if (obstacles != null) {
                    for (ObstacleBox obstacle : obstacles) {
                        if (obstacle == null) continue;
                        if (Math.abs(east - obstacle.centerEastM) <= obstacle.sizeEastM / 2.0
                                && Math.abs(north - obstacle.centerNorthM) <= obstacle.sizeNorthM / 2.0) {
                            floor = Math.max(floor, obstacle.topM);
                        }
                    }
                }
                double free = Math.max(0.0, ceilingM - floor);
                result.freeVolumeM3 += free * cellArea;
                result.totalVolumeM3 += Math.max(0.0, ceilingM) * cellArea;
                result.totalColumns++;
                if (free <= 0.0) result.blockedColumns++;
            }
        }
        return result;
    }

    /** One obstacle box in the grid's local frame (metres; topM absolute, same datum as the grid). */
    static final class ObstacleBox {
        final double centerEastM;
        final double centerNorthM;
        final double sizeEastM;
        final double sizeNorthM;
        final double topM;

        ObstacleBox(double centerEastM, double centerNorthM,
                    double sizeEastM, double sizeNorthM, double topM) {
            this.centerEastM = centerEastM;
            this.centerNorthM = centerNorthM;
            this.sizeEastM = sizeEastM;
            this.sizeNorthM = sizeNorthM;
            this.topM = topM;
        }
    }
}
