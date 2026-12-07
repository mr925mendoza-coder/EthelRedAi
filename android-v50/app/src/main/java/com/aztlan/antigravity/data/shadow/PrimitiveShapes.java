package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ELM's native shape vocabulary (v12.11). The basic shapes are not
 * things she looks up — they are words she KNOWS, the way she knows
 * her own tools. Before v12.11 a request like "make a circle" fell
 * into the unknown-thing path, got the "not on my standard shelf"
 * speech, and built nothing; extractThingPhrase even rejected the
 * primitive words outright. Now the named-thing flow checks this
 * vocabulary FIRST: a primitive resolves locally to parametric
 * OpenSCAD at a sensible typical size (stated as typical in her
 * reply), never touches the library or the network, and ends with
 * the model rendered in the sandbox and loaded in the viewer.
 *
 * Each shape carries its dictionary entry with it (definition +
 * synonyms) and its built-in reference tile, so the reference
 * library's shape shelf and this vocabulary can never drift apart.
 *
 * Sizes follow the StandardProfiles convention: heightMm is the
 * vertical size she builds at; width/depth scale proportionally from
 * the shape's typical dimensions, with widthScale as the footprint
 * multiplier from "wider/narrower" corrections. Flat shapes (circle,
 * star, ...) are plates: their typical "height" is the plate
 * thickness and the face scales with it proportionally — simple,
 * predictable, and stated in her report.
 *
 * No Android imports, no color() calls: JVM-unit-testable.
 */
final class PrimitiveShapes {

    static final class Shape {
        final String id;
        final String label;
        /** Dictionary: what the word means. */
        final String definition;
        /** Thesaurus: other words that land on this shape. */
        final String[] synonyms;
        /** Typical vertical size in mm (plate thickness for flat shapes). */
        final float typicalHeightMm;
        final float typicalWidthMm;
        final float typicalDepthMm;

        Shape(String id, String label, String definition, String[] synonyms,
              float typicalHeightMm, float typicalWidthMm, float typicalDepthMm) {
            this.id = id;
            this.label = label;
            this.definition = definition;
            this.synonyms = synonyms.clone();
            this.typicalHeightMm = typicalHeightMm;
            this.typicalWidthMm = typicalWidthMm;
            this.typicalDepthMm = typicalDepthMm;
        }

        /** Built-in reference tile asset path for this shape. */
        String tileAssetPath() {
            return ReferenceTiles.assetPathForKey(id);
        }
    }

    private static final List<Shape> SHAPES = new ArrayList<>();

    static {
        SHAPES.add(new Shape("circle", "Circle",
                "A flat round shape: every point on its edge is the same distance from the center.",
                new String[]{"disc", "disk", "round disc", "round"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("ring", "Ring",
                "A flat round band: a circle with a circular hole through its middle.",
                new String[]{"washer", "hoop", "annulus", "band"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("sphere", "Sphere",
                "A perfectly round solid ball: every point on its surface is the same distance from the center.",
                new String[]{"ball", "globe", "orb"},
                50f, 50f, 50f));
        SHAPES.add(new Shape("square", "Square",
                "A flat shape with four equal straight sides and four right angles.",
                new String[]{"square plate", "tile"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("rectangle", "Rectangle",
                "A flat shape with four straight sides and four right angles, longer than it is wide.",
                new String[]{"rectangular plate", "oblong"},
                4f, 60f, 40f));
        SHAPES.add(new Shape("triangle", "Triangle",
                "A flat shape with three straight sides and three corners.",
                new String[]{"triangular plate", "wedge plate"},
                4f, 50f, 44f));
        SHAPES.add(new Shape("cube", "Cube",
                "A solid with six equal square faces.",
                new String[]{"die", "dice"},
                40f, 40f, 40f));
        SHAPES.add(new Shape("box", "Box",
                "A solid with six rectangular faces, like a brick or a crate.",
                new String[]{"block", "cuboid", "brick", "crate", "rectangular block"},
                30f, 50f, 35f));
        SHAPES.add(new Shape("cylinder", "Cylinder",
                "A solid with two flat circular ends and a straight round side, like a can or a post.",
                new String[]{"rod", "post", "can", "round bar", "cylindrical"},
                60f, 30f, 30f));
        SHAPES.add(new Shape("tube", "Tube",
                "A hollow cylinder: a pipe shape with a round hole running through it.",
                new String[]{"pipe", "hollow cylinder", "piping"},
                60f, 30f, 30f));
        SHAPES.add(new Shape("cone", "Cone",
                "A solid with a circular base that tapers to a single point at the top.",
                new String[]{"funnel shape", "pointed cone"},
                60f, 40f, 40f));
        SHAPES.add(new Shape("pyramid", "Pyramid",
                "A solid with a square base and four triangular sides meeting at a point on top.",
                new String[]{"square pyramid"},
                50f, 50f, 50f));
        SHAPES.add(new Shape("torus", "Torus",
                "A round solid shaped like a donut: a circle swept around a ring.",
                new String[]{"donut", "doughnut", "bagel", "o-ring shape"},
                20f, 60f, 60f));
        SHAPES.add(new Shape("star", "Star",
                "A flat shape with five points radiating from a center, like a drawn star.",
                new String[]{"five-pointed star", "star shape", "asterisk shape"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("heart", "Heart",
                "A flat shape like the classic heart symbol: two round lobes on top tapering to a point at the bottom.",
                new String[]{"heart shape", "valentine"},
                6f, 50f, 46f));
        SHAPES.add(new Shape("hexagon", "Hexagon",
                "A flat shape with six equal straight sides, like a honeycomb cell or a nut face.",
                new String[]{"hex", "six-sided shape", "nut shape"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("cross", "Cross",
                "A flat shape made of one vertical bar and one horizontal bar crossing it, like a plus sign.",
                new String[]{"plus sign", "plus", "crucifix shape"},
                4f, 50f, 50f));
        SHAPES.add(new Shape("half-circle", "Half Circle",
                "Half of a circle: a flat shape with one straight edge and one semicircular edge.",
                new String[]{"semicircle", "half disc", "half moon", "half round"},
                4f, 50f, 25f));
    }

    private PrimitiveShapes() { }

    static List<Shape> all() { return new ArrayList<>(SHAPES); }

    static Shape byId(String id) {
        if (id == null) return null;
        for (Shape shape : SHAPES) {
            if (shape.id.equals(id)) return shape;
        }
        return null;
    }

    /**
     * Finds the shape a prompt names, or null. Word-boundary matching
     * over labels and synonyms; the longest phrase wins, so "hollow
     * cylinder" lands on tube (not cylinder) and "half circle" on
     * half-circle (not circle).
     */
    static Shape match(String text) {
        if (text == null) return null;
        String q = " " + text.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        Shape best = null;
        int bestLength = 0;
        for (Shape shape : SHAPES) {
            String[] names = new String[shape.synonyms.length + 2];
            names[0] = shape.id.replace('-', ' ');
            names[1] = shape.label.toLowerCase(Locale.US);
            System.arraycopy(shape.synonyms, 0, names, 2, shape.synonyms.length);
            for (String name : names) {
                String phrase = " " + name.toLowerCase(Locale.US).trim() + " ";
                if (phrase.length() > bestLength && q.contains(phrase)) {
                    best = shape;
                    bestLength = phrase.length();
                }
            }
        }
        return best;
    }

    /** {height, width, depth} in mm for a build at the given height. */
    static float[] dimensions(Shape shape, float heightMm, float widthScale) {
        float height = heightMm > 0f ? heightMm : shape.typicalHeightMm;
        float scale = height / shape.typicalHeightMm;
        float footprint = widthScale > 0f ? widthScale : 1f;
        return new float[]{height,
                shape.typicalWidthMm * scale * footprint,
                shape.typicalDepthMm * scale * footprint};
    }

    /** Short spoken list of the shape words, for her honest replies. */
    static String spokenList() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < SHAPES.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(SHAPES.get(i).label.toLowerCase(Locale.US));
        }
        return out.toString();
    }

    // --- parametric SCAD -----------------------------------------------------

    static String buildScad(Shape shape, float heightMm, float widthScale) {
        float[] dims = dimensions(shape, heightMm, widthScale);
        float h = dims[0], w = dims[1], d = dims[2];
        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM native shape\n");
        scad.append("// Shape: ").append(shape.label).append(" — a basic shape she knows natively;\n");
        scad.append("// no reference lookup and no network were involved in this build.\n");
        scad.append(String.format(Locale.US,
                "// Typical size of a %s plate/form: %.0f x %.0f x %.0f mm (H x W x D).%n",
                shape.label.toLowerCase(Locale.US),
                shape.typicalHeightMm, shape.typicalWidthMm, shape.typicalDepthMm));
        scad.append(String.format(Locale.US,
                "// This model: height_mm = %.1f, width_mm = %.1f, depth_mm = %.1f.%n", h, w, d));
        scad.append("height_mm = ").append(num(h)).append(";\n");
        scad.append("width_mm = ").append(num(w)).append(";\n");
        scad.append("depth_mm = ").append(num(d)).append(";\n");
        scad.append("$fn = 64;\n\n");
        scad.append(bodyFor(shape.id, h, w, d));
        return scad.toString();
    }

    private static String bodyFor(String id, float h, float w, float d) {
        switch (id) {
            case "circle":
                return "// Flat disc standing on the build plate.\n"
                        + "cylinder(h = height_mm, r = width_mm / 2);\n";
            case "ring":
                return "// Flat annulus: outer disc minus the through-hole.\n"
                        + "difference() {\n"
                        + "    cylinder(h = height_mm, r = width_mm / 2);\n"
                        + "    translate([0, 0, -1]) cylinder(h = height_mm + 2, r = width_mm * 0.28);\n"
                        + "}\n";
            case "sphere":
                return "translate([0, 0, height_mm / 2]) sphere(r = height_mm / 2);\n";
            case "square":
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
            case "rectangle":
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
            case "triangle":
                return "// Triangular plate: a 3-point polygon the width and depth of the form, extruded.\n"
                        + "linear_extrude(height = height_mm) polygon(points = [\n"
                        + "    [-width_mm / 2, -depth_mm / 2], [width_mm / 2, -depth_mm / 2], [0, depth_mm / 2]]);\n";
            case "cube":
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
            case "box":
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
            case "cylinder":
                return "cylinder(h = height_mm, r = width_mm / 2);\n";
            case "tube": {
                float wall = Math.max(1.2f, w * 0.12f);
                return String.format(Locale.US,
                        "// Hollow tube: wall %.1f mm (above the 1.2 mm printable minimum).%n"
                                + "difference() {%n"
                                + "    cylinder(h = height_mm, r = width_mm / 2);%n"
                                + "    translate([0, 0, -1]) cylinder(h = height_mm + 2, r = width_mm / 2 - %.3f);%n"
                                + "}%n",
                        wall, wall);
            }
            case "cone":
                return "cylinder(h = height_mm, r1 = width_mm / 2, r2 = 0.5);\n";
            case "pyramid":
                return String.format(Locale.US,
                        "// Square pyramid: a 4-sided cone turned 45 degrees.%n"
                                + "rotate([0, 0, 45]) cylinder(h = height_mm, r1 = %.3f, r2 = 0.5, $fn = 4);%n",
                        (w / 2f) * Math.sqrt(2.0));
            case "torus": {
                float tubeR = h / 2f;
                float ringR = Math.max(tubeR + 1f, w / 2f - tubeR);
                return String.format(Locale.US,
                        "// Donut form: a tube of radius %.1f mm swept around a ring of radius %.1f mm.%n"
                                + "translate([0, 0, %.3f]) rotate_extrude() translate([%.3f, 0, 0]) circle(r = %.3f);%n",
                        tubeR, ringR, tubeR, ringR, tubeR);
            }
            case "star": {
                StringBuilder points = new StringBuilder();
                for (int i = 0; i < 10; i++) {
                    double angle = Math.PI / 2 + i * Math.PI / 5;
                    double radius = (i % 2 == 0) ? w / 2.0 : w * 0.21;
                    if (i > 0) points.append(", ");
                    points.append(String.format(Locale.US, "[%.3f, %.3f]",
                            radius * Math.cos(angle), radius * Math.sin(angle) * (d / (double) w)));
                }
                return "// Five-pointed star plate.\n"
                        + "linear_extrude(height = height_mm) polygon(points = [" + points + "]);\n";
            }
            case "heart": {
                // The classic parametric heart curve, sampled into a
                // polygon and extruded to the plate thickness.
                StringBuilder points = new StringBuilder();
                int steps = 48;
                for (int i = 0; i < steps; i++) {
                    double t = i * 2 * Math.PI / steps;
                    double x = 16 * Math.pow(Math.sin(t), 3);
                    double y = 13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t);
                    if (i > 0) points.append(", ");
                    points.append(String.format(Locale.US, "[%.3f, %.3f]",
                            x * (w / 34.0), y * (d / 34.0)));
                }
                return "// Heart plate: the classic parametric heart outline, extruded.\n"
                        + "linear_extrude(height = height_mm) polygon(points = [" + points + "]);\n";
            }
            case "hexagon":
                return "cylinder(h = height_mm, r = width_mm / 2, $fn = 6);\n";
            case "cross":
                return "// Plus-sign plate: two bars unioned.\n"
                        + "union() {\n"
                        + "    translate([-width_mm / 2, -depth_mm / 6, 0]) cube([width_mm, depth_mm / 3, height_mm]);\n"
                        + "    translate([-width_mm / 6, -depth_mm / 2, 0]) cube([width_mm / 3, depth_mm, height_mm]);\n"
                        + "}\n";
            case "half-circle":
                return "// Semicircle plate: a disc with the back half cut away.\n"
                        + "difference() {\n"
                        + "    cylinder(h = height_mm, r = width_mm / 2);\n"
                        + "    translate([-width_mm / 2 - 1, 0, -1]) cube([width_mm + 2, width_mm / 2 + 1, height_mm + 2]);\n"
                        + "}\n";
            default:
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
        }
    }

    private static String num(double value) {
        return String.format(Locale.US, "%.3f", value);
    }

    /** Kept for callers that think in whole words: word-boundary helper. */
    static boolean namesShape(String text) {
        return match(text) != null;
    }
}
