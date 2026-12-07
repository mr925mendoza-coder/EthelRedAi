package com.aztlan.antigravity.data.shadow;

import com.aztlan.antigravity.data.dolls.DollPayloads;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The environment builder (EthelRedAi v41): the Shadow builds its
 * environment in real geometry from what the twin already holds —
 * and says, in the twin's own warning style, what the geometry
 * means. Advisory only: every line this builder produces feeds the
 * twin's existing breach/warning language; nothing here holds or
 * gains any flight authority.
 *
 * Inputs are the twin snapshot (DollPayloads.TwinSnapshot): the
 * pin, its ±σ ring, the phone's position (the pin's start), the
 * planned circle the twin already warns against, the learned wind,
 * and — when the twin carries them — a terrain height grid and
 * obstacle boxes. What the twin does not hold is stated as absent,
 * never invented:
 *   - no height grid → no terrain claim ("bubbles and string only");
 *   - no obstacle list → the safe-volume subtraction is scaffolded
 *     and says so;
 *   - a subtraction that does run states its working-ceiling
 *     assumption in its own line.
 *
 * The bubbles, in the twin's own terms: HERS is the sphere at the
 * phone with the planned circle's radius (RouteDisc's signal
 * radius — the same fence the twin's breach word already uses);
 * THE DRONE'S is the sphere at the pin with radius σ (the twin's
 * own uncertainty). Their intersection is the sweet spot as a
 * volume — the overlap the bubble-keeping job watches, computed,
 * not just watched.
 *
 * Pure Java: JVM-unit-testable.
 */
final class ShadowEnvironment {

    private ShadowEnvironment() { }

    /** Metres per degree of latitude (the reckoning's own round number). */
    private static final double M_PER_DEG_LAT = 111_320.0;

    /** The stated working-ceiling assumption when a subtraction runs: this far above the highest ground in the grid. */
    static final double WORKING_CEILING_ABOVE_GROUND_M = 50.0;

    /** The built environment: what she says, plus the geometry document itself. */
    static final class Report {
        final List<String> lines = new ArrayList<>();
        /** The whole environment as one OpenSCAD document (terrain + bubbles + string), or "" when nothing could be built. */
        String scad = "";
        double bubbleIntersectionM3 = -1.0;
        double stringLengthM = -1.0;
        int terrainTriangles = -1;

        String joined() {
            StringBuilder out = new StringBuilder();
            for (String line : lines) {
                if (out.length() > 0) out.append('\n');
                out.append(line);
            }
            return out.toString();
        }
    }

    /**
     * True when a report is a real BUILT environment (it carries
     * the geometry document). The single-call contract (v43): a
     * build call either returns a built report or a stated fall —
     * and a fall NEVER replaces the last built environment, so
     * this is the test the keeper applies before shelving a
     * report as "current".
     */
    static boolean isBuilt(Report report) {
        return report != null && report.scad != null && !report.scad.isEmpty();
    }

    static Report build(DollPayloads.TwinSnapshot snapshot) {
        Report report = new Report();
        if (snapshot == null || !snapshot.active) {
            report.lines.add("Environment: the pin is not running — no environment to build yet. "
                    + "The Shadow keeps the last built copy, if any.");
            return report;
        }

        // Local frame: phone at the origin, metres east/north.
        double latRad = Math.toRadians(snapshot.phoneLat);
        double mPerDegLon = M_PER_DEG_LAT * Math.cos(latRad);
        double droneEast = (snapshot.pinLon - snapshot.phoneLon) * mPerDegLon;
        double droneNorth = (snapshot.pinLat - snapshot.phoneLat) * M_PER_DEG_LAT;
        double centreDistance = Math.hypot(droneEast, droneNorth);
        report.stringLengthM = centreDistance;

        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM shadow environment\n");
        scad.append(String.format(Locale.US,
                "// pin ±%.1f m, %.0f m from the phone; built by the Shadow from the twin's own numbers\n",
                snapshot.sigmaM, centreDistance));

        // --- terrain ---------------------------------------------------
        DollPayloads.HeightGrid grid = snapshot.grid;
        boolean hasGrid = grid != null && grid.usable();
        EnvGeometry.TerrainMesh terrain = null;
        if (hasGrid) {
            terrain = EnvGeometry.terrainMesh(grid.rows, grid.cols, grid.cellSizeM, grid.heights);
            report.terrainTriangles = terrain.triangleCount();
            report.lines.add(String.format(Locale.US,
                    "Environment terrain: built from a %d×%d grid — %d triangles, relief %.1f m.",
                    grid.rows, grid.cols, terrain.triangleCount(), terrain.reliefM()));
            scad.append(EnvGeometry.terrainScad(terrain, "shadow terrain"));
        } else {
            report.lines.add("Environment terrain: the twin holds no height grid yet — "
                    + "bubbles and string only, no ground claimed.");
        }

        // --- the bubbles -------------------------------------------------
        double herRadius = snapshot.fenceRadiusM;
        double droneRadius = Math.max(0.0, snapshot.sigmaM);
        double[] phonePoint = new double[]{0.0, 0.0, 0.0};
        double[] dronePoint = new double[]{droneEast, droneNorth, 0.0};
        if (herRadius > 0.0) {
            double overlap = EnvGeometry.sphereIntersectionVolume(herRadius, droneRadius, centreDistance);
            report.bubbleIntersectionM3 = overlap;
            scad.append("// her bubble (the planned circle, as a sphere)\n");
            scad.append(EnvGeometry.sphereScad(phonePoint, herRadius)).append('\n');
            scad.append("// the drone's bubble (the pin's own ±sigma)\n");
            scad.append(EnvGeometry.sphereScad(dronePoint, droneRadius)).append('\n');
            if (snapshot.breach) {
                report.lines.add(String.format(Locale.US,
                        "Bubbles: the pin is outside the planned circle — the twin's own warning stands. "
                                + "Shared volume %.0f m³ and shrinking is the geometry of that warning.",
                        overlap));
            } else if (EnvGeometry.whollyInside(herRadius, droneRadius, centreDistance)) {
                report.lines.add(String.format(Locale.US,
                        "Bubbles: the pin sits inside your bubble with its whole ±%.0f m ring to spare — "
                                + "the sweet spot holds, %.0f m³ of shared volume.",
                        droneRadius, overlap));
            } else if (overlap > 0.0) {
                report.lines.add(String.format(Locale.US,
                        "Bubbles: the pin's ring crosses your bubble's edge — %.0f m³ of shared volume left.",
                        overlap));
            } else {
                report.lines.add("Bubbles: the two bubbles do not touch — no shared volume. "
                        + "The string is at full stretch.");
            }
        } else {
            report.lines.add("Bubbles: no planned circle is set, so her bubble has no radius yet — "
                    + "only the pin's own ±" + Math.round(droneRadius) + " m ring is drawn.");
            scad.append(EnvGeometry.sphereScad(dronePoint, droneRadius)).append('\n');
        }

        // --- the string ----------------------------------------------------
        scad.append("// the string (phone eye to drone pin)\n");
        scad.append(EnvGeometry.segmentScad(phonePoint, dronePoint, 0.05)).append('\n');
        report.lines.add(String.format(Locale.US,
                "String: %.0f m of ground between the phone and the pin.", centreDistance));

        // --- wind ------------------------------------------------------------
        if (snapshot.windSpeedMps > 0.0) {
            report.lines.add(String.format(Locale.US,
                    "Wind in the environment: %.1f m/s from %.0f° (the twin's learned wind, laid over the geometry).",
                    snapshot.windSpeedMps, snapshot.windFromDeg));
        }

        // --- safe volume -------------------------------------------------------
        if (hasGrid && snapshot.obstacles != null && !snapshot.obstacles.isEmpty()) {
            List<EnvGeometry.ObstacleBox> boxes = new ArrayList<>();
            double highestTop = Double.NEGATIVE_INFINITY;
            for (DollPayloads.Obstacle obstacle : snapshot.obstacles) {
                boxes.add(new EnvGeometry.ObstacleBox(
                        obstacle.centerEastM, obstacle.centerNorthM,
                        obstacle.sizeEastM, obstacle.sizeNorthM, obstacle.topM));
                highestTop = Math.max(highestTop, obstacle.topM);
            }
            double ceiling = (terrain == null ? 0.0 : terrain.maxZ) + WORKING_CEILING_ABOVE_GROUND_M;
            // Obstacle tops ride in the grid's absolute datum; the
            // subtraction compares them against the grid directly.
            EnvGeometry.SafeVolume safe = EnvGeometry.safeVolume(
                    grid.rows, grid.cols, grid.cellSizeM, grid.heights, ceiling, boxes);
            report.lines.add(String.format(Locale.US,
                    "Safe volume: %.0f m³ of free air under a working ceiling %.0f m above the highest ground "
                            + "(a stated assumption, not a rule) — %d of %d columns blocked by terrain or obstacles.",
                    safe.freeVolumeM3, WORKING_CEILING_ABOVE_GROUND_M,
                    safe.blockedColumns, safe.totalColumns));
            if (highestTop > ceiling) {
                report.lines.add("Safe volume note: the tallest obstacle top rises above that working ceiling — "
                        + "its column is blocked at every height the builder considered.");
            }
        } else if (hasGrid) {
            report.lines.add("Safe volume: no obstacle data in the twin — the subtraction is scaffolded; "
                    + "terrain and bubbles only until the twin holds obstacles.");
        }

        report.scad = scad.toString();
        return report;
    }
}
