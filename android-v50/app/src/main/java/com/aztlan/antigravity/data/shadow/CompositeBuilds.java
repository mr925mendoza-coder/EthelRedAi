package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ELM's composite builds (v12.11): familiar things that are not
 * single primitives and not standard-profile products, composed
 * honestly out of primitives — a rocket is a cylinder body, a cone
 * nose, fin boxes and a porthole torus; a house is a box, a prism
 * roof and a door cut. Mar asked for "rocket ship" and got the shelf
 * speech before this existed; now composites join the same render
 * flow as the archetypes (sandbox render, load in viewer, completion
 * message, "no, taller" corrections through RenderSession).
 *
 * The dimensions are TYPICAL sizes for a model of the thing, stated
 * as typical in her reply — reference values, never measurements.
 * Each build carries its dictionary definition, thesaurus synonyms
 * and built-in reference tile, like the primitives do.
 *
 * No Android imports, no color() calls: JVM-unit-testable.
 */
final class CompositeBuilds {

    static final class Build {
        final String id;
        final String label;
        /** Dictionary: what the thing is. */
        final String definition;
        /** Thesaurus: other words that land on this build. */
        final String[] synonyms;
        /** What the model is composed of, in plain words (her report). */
        final String composition;
        final float typicalHeightMm;
        final float typicalWidthMm;
        final float typicalDepthMm;

        Build(String id, String label, String definition, String[] synonyms,
              String composition,
              float typicalHeightMm, float typicalWidthMm, float typicalDepthMm) {
            this.id = id;
            this.label = label;
            this.definition = definition;
            this.synonyms = synonyms.clone();
            this.composition = composition;
            this.typicalHeightMm = typicalHeightMm;
            this.typicalWidthMm = typicalWidthMm;
            this.typicalDepthMm = typicalDepthMm;
        }

        String tileAssetPath() {
            return ReferenceTiles.assetPathForKey(id);
        }
    }

    private static final List<Build> BUILDS = new ArrayList<>();

    static {
        BUILDS.add(new Build("rocket", "Rocket",
                "A vehicle or model that flies by pushing exhaust out of its tail: a long body, a pointed nose, and fins at the base to keep it straight.",
                new String[]{"rocket ship", "spaceship", "space ship", "missile"},
                "a cylinder body, a cone nose, three fin boxes and a porthole torus",
                300f, 110f, 110f));
        BUILDS.add(new Build("house", "House",
                "A building people live in: walls, a roof over the top, a door and windows.",
                new String[]{"home", "hut", "cabin", "cottage", "dwelling"},
                "a box for the walls, a prism roof, and door and window cuts",
                200f, 220f, 180f));
        BUILDS.add(new Build("car", "Car",
                "A four-wheeled road vehicle with an enclosed cabin for passengers and a lower body that carries it.",
                new String[]{"auto", "automobile", "vehicle", "sedan"},
                "a rounded lower body box, a cabin box on top, and four cylinder wheels",
                130f, 170f, 380f));
        BUILDS.add(new Build("chair", "Chair",
                "A seat for one person: a flat seat held up by legs, with a back rising behind it.",
                new String[]{"seat", "stool", "armchair"},
                "a flat seat box, four leg cylinders and a back panel",
                450f, 450f, 450f));
        BUILDS.add(new Build("table", "Table",
                "A flat top held up by legs, used for working or eating at.",
                new String[]{"desk", "workbench", "bench table"},
                "a flat top box on four leg cylinders",
                750f, 1200f, 700f));
        BUILDS.add(new Build("tree", "Tree",
                "A tall plant with a single woody trunk and branches carrying leaves at the top.",
                new String[]{"pine", "pine tree", "oak", "sapling"},
                "a cylinder trunk and stacked cone foliage",
                300f, 140f, 140f));
        BUILDS.add(new Build("airplane", "Airplane",
                "A flying vehicle with fixed wings and a long fuselage, carried by engines.",
                new String[]{"plane", "jet", "aircraft", "aeroplane"},
                "a stretched sphere fuselage, a flat wing box, a tail fin and a tail plane",
                120f, 420f, 380f));
        BUILDS.add(new Build("boat", "Boat",
                "A small watercraft: a hull that floats, often with a mast and a sail.",
                new String[]{"ship", "sailboat", "dinghy", "vessel"},
                "a tapered hull, a cylinder mast and a triangular sail",
                220f, 90f, 260f));
        BUILDS.add(new Build("robot", "Robot",
                "A machine built to do tasks: in model form, a boxy body and head with arms and legs.",
                new String[]{"bot", "android", "automaton"},
                "a body box, a head box, cylinder arms and legs, and round eyes",
                250f, 130f, 80f));
        BUILDS.add(new Build("snowman", "Snowman",
                "A figure of a person made from stacked snowballs, traditionally three, with a carrot nose.",
                new String[]{"snow figure", "snow person"},
                "three stacked spheres and a small cone nose",
                240f, 110f, 110f));
        BUILDS.add(new Build("flower", "Flower",
                "The blooming part of a plant: petals around a center, on a stem with leaves.",
                new String[]{"rose", "tulip", "blossom", "bloom", "daisy"},
                "a thin cylinder stem, a leaf, and petal spheres around a round center",
                200f, 90f, 90f));
        BUILDS.add(new Build("mug", "Mug",
                "A sturdy cup with a handle, used for hot drinks.",
                new String[]{"cup", "coffee mug", "coffee cup", "tankard", "stein"},
                "a hollow cylinder cup and a torus handle",
                95f, 110f, 80f));
    }

    private CompositeBuilds() { }

    static List<Build> all() { return new ArrayList<>(BUILDS); }

    static Build byId(String id) {
        if (id == null) return null;
        for (Build build : BUILDS) {
            if (build.id.equals(id)) return build;
        }
        return null;
    }

    /** Finds the composite a prompt names (longest phrase wins), or null. */
    static Build match(String text) {
        if (text == null) return null;
        String q = " " + text.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        Build best = null;
        int bestLength = 0;
        for (Build build : BUILDS) {
            String[] names = new String[build.synonyms.length + 2];
            names[0] = build.id.replace('-', ' ');
            names[1] = build.label.toLowerCase(Locale.US);
            System.arraycopy(build.synonyms, 0, names, 2, build.synonyms.length);
            for (String name : names) {
                String phrase = " " + name.toLowerCase(Locale.US).trim() + " ";
                if (phrase.length() > bestLength && q.contains(phrase)) {
                    best = build;
                    bestLength = phrase.length();
                }
            }
        }
        return best;
    }

    /** {height, width, depth} in mm for a build at the given height. */
    static float[] dimensions(Build build, float heightMm, float widthScale) {
        float height = heightMm > 0f ? heightMm : build.typicalHeightMm;
        float scale = height / build.typicalHeightMm;
        float footprint = widthScale > 0f ? widthScale : 1f;
        return new float[]{height,
                build.typicalWidthMm * scale * footprint,
                build.typicalDepthMm * scale * footprint};
    }

    static String spokenList() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < BUILDS.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(BUILDS.get(i).label.toLowerCase(Locale.US));
        }
        return out.toString();
    }

    // --- parametric SCAD, composed from primitives ---------------------------

    static String buildScad(Build build, float heightMm, float widthScale) {
        float[] dims = dimensions(build, heightMm, widthScale);
        float h = dims[0], w = dims[1], d = dims[2];
        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM composite build\n");
        scad.append("// Thing: ").append(build.label)
                .append(" — composed from primitives: ").append(build.composition).append(".\n");
        scad.append(String.format(Locale.US,
                "// Typical model size: %.0f x %.0f x %.0f mm (H x W x D), reference dimensions.%n",
                build.typicalHeightMm, build.typicalWidthMm, build.typicalDepthMm));
        scad.append(String.format(Locale.US,
                "// This model: height_mm = %.1f, width_mm = %.1f, depth_mm = %.1f.%n", h, w, d));
        scad.append("height_mm = ").append(num(h)).append(";\n");
        scad.append("width_mm = ").append(num(w)).append(";\n");
        scad.append("depth_mm = ").append(num(d)).append(";\n");
        scad.append("$fn = 64;\n\n");
        scad.append("module torus(R, r) { rotate_extrude() translate([R, 0, 0]) circle(r = r); }\n\n");
        scad.append(bodyFor(build.id, h, w, d));
        return scad.toString();
    }

    private static String bodyFor(String id, float h, float w, float d) {
        switch (id) {
            case "rocket": {
                float bodyR = w * 0.27f;
                float bodyH = h * 0.60f;
                float noseH = h * 0.24f;
                return String.format(Locale.US,
                        "// Cylinder body, cone nose, three fin boxes, porthole torus.%n"
                                + "translate([0, 0, %.3f]) cylinder(h = %.3f, r = %.3f);%n"
                                + "translate([0, 0, %.3f]) cylinder(h = %.3f, r1 = %.3f, r2 = 0.5);%n"
                                + "for (a = [0, 120, 240]) rotate([0, 0, a])%n"
                                + "    translate([%.3f, %.3f, %.3f]) cube([%.3f, %.3f, %.3f]);%n"
                                + "translate([0, %.3f, %.3f]) rotate([90, 0, 0]) torus(%.3f, %.3f);%n"
                                + "translate([0, 0, %.3f]) cylinder(h = %.3f, r1 = %.3f, r2 = %.3f);%n",
                        h * 0.10f, bodyH, bodyR,
                        h * 0.10f + bodyH, noseH, bodyR,
                        bodyR * 0.72f, -h * 0.012f, h * 0.02f, w * 0.20f, h * 0.024f, h * 0.20f,
                        -bodyR - w * 0.012f, h * 0.52f, bodyR * 0.34f, Math.max(1.2f, w * 0.02f),
                        0f, h * 0.10f, bodyR * 1.0f, bodyR * 0.55f);
            }
            case "house": {
                float wallH = h * 0.62f;
                float roofH = h - wallH;
                return String.format(Locale.US,
                        "// Box walls, prism roof (a triangular prism via linear_extrude), door and window cuts.%n"
                                + "difference() {%n"
                                + "    union() {%n"
                                + "        translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "        translate([0, 0, %.3f]) rotate([90, 0, 0]) linear_extrude(height = depth_mm + %.3f, center = true)%n"
                                + "            polygon(points = [[-width_mm * 0.58, 0], [width_mm * 0.58, 0], [0, %.3f]]);%n"
                                + "    }%n"
                                + "    translate([-width_mm * 0.09, -depth_mm / 2 - 1, 0]) cube([width_mm * 0.18, 2, %.3f]);%n"
                                + "    translate([-width_mm * 0.34, -depth_mm / 2 - 1, %.3f]) cube([width_mm * 0.16, 2, %.3f]);%n"
                                + "    translate([width_mm * 0.18, -depth_mm / 2 - 1, %.3f]) cube([width_mm * 0.16, 2, %.3f]);%n"
                                + "}%n",
                        wallH,
                        wallH, w * 0.04f, roofH,
                        wallH * 0.62f,
                        wallH * 0.45f, wallH * 0.28f,
                        wallH * 0.45f, wallH * 0.28f);
            }
            case "car": {
                float bodyH = h * 0.42f;
                float wheelR = h * 0.26f;
                return String.format(Locale.US,
                        "// Lower body along the depth axis, cabin on top, four cylinder wheels.%n"
                                + "translate([-width_mm / 2, -depth_mm / 2, %.3f]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "translate([-width_mm * 0.36, -depth_mm * 0.16, %.3f]) cube([width_mm * 0.72, depth_mm * 0.44, %.3f]);%n"
                                + "for (sx = [-1, 1], sz = [-1, 1])%n"
                                + "    translate([sx * (width_mm / 2), sz * depth_mm * 0.30, %.3f]) rotate([0, 90, 0])%n"
                                + "        cylinder(h = %.3f, r = %.3f, center = true);%n",
                        wheelR * 0.8f, bodyH,
                        wheelR * 0.8f + bodyH, h - wheelR * 0.8f - bodyH,
                        wheelR, w * 0.10f, wheelR);
            }
            case "chair": {
                float seatH = h * 0.52f;
                return String.format(Locale.US,
                        "// Seat box, four leg cylinders, back panel with posts.%n"
                                + "translate([-width_mm / 2, -depth_mm / 2, %.3f]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "for (sx = [-1, 1], sy = [-1, 1])%n"
                                + "    translate([sx * width_mm * 0.42, sy * depth_mm * 0.42, 0]) cylinder(h = %.3f, r = %.3f);%n"
                                + "translate([-width_mm / 2, depth_mm / 2 - %.3f, %.3f]) cube([width_mm, %.3f, %.3f]);%n",
                        seatH, h * 0.05f,
                        seatH, w * 0.045f,
                        h * 0.05f, seatH + h * 0.05f, h * 0.05f, h - seatH - h * 0.05f);
            }
            case "table": {
                return String.format(Locale.US,
                        "// Flat top on four leg cylinders.%n"
                                + "translate([-width_mm / 2, -depth_mm / 2, height_mm - %.3f]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "for (sx = [-1, 1], sy = [-1, 1])%n"
                                + "    translate([sx * width_mm * 0.44, sy * depth_mm * 0.42, 0]) cylinder(h = %.3f, r = %.3f);%n",
                        h * 0.05f, h * 0.05f,
                        h * 0.95f, w * 0.025f);
            }
            case "tree": {
                return String.format(Locale.US,
                        "// Trunk cylinder and three stacked foliage cones.%n"
                                + "cylinder(h = height_mm * 0.38, r = width_mm * 0.09);%n"
                                + "translate([0, 0, height_mm * 0.30]) cylinder(h = height_mm * 0.34, r1 = width_mm * 0.50, r2 = width_mm * 0.30);%n"
                                + "translate([0, 0, height_mm * 0.52]) cylinder(h = height_mm * 0.30, r1 = width_mm * 0.36, r2 = width_mm * 0.18);%n"
                                + "translate([0, 0, height_mm * 0.72]) cylinder(h = height_mm * 0.28, r1 = width_mm * 0.22, r2 = 0.5);%n");
            }
            case "airplane": {
                float fuselageK = (h * 0.8f) / d;
                return String.format(Locale.US,
                        "// Stretched sphere fuselage along depth, wing box across, tail fin and tail plane.%n"
                                + "translate([0, 0, height_mm * 0.45]) scale([%.3f, 1, %.3f]) sphere(r = depth_mm / 2);%n"
                                + "translate([-width_mm / 2, -depth_mm * 0.06, height_mm * 0.36]) cube([width_mm, depth_mm * 0.18, %.3f]);%n"
                                + "translate([%.3f, depth_mm * 0.36, height_mm * 0.45]) cube([%.3f, depth_mm * 0.10, height_mm * 0.42]);%n"
                                + "translate([-width_mm * 0.22, depth_mm * 0.38, height_mm * 0.52]) cube([width_mm * 0.44, depth_mm * 0.08, %.3f]);%n",
                        fuselageK, fuselageK,
                        h * 0.06f,
                        -w * 0.02f, w * 0.04f,
                        h * 0.05f);
            }
            case "boat": {
                return String.format(Locale.US,
                        "// Tapered hull (a scaled, cut box), mast cylinder, triangular sail.%n"
                                + "difference() {%n"
                                + "    translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "    translate([-width_mm / 2 - 1, depth_mm * 0.18, -1]) rotate([0, 0, 0]) cube([width_mm + 2, depth_mm, %.3f]);%n"
                                + "    translate([-width_mm * 0.36, -depth_mm * 0.30, %.3f]) cube([width_mm * 0.72, depth_mm * 0.60, %.3f]);%n"
                                + "}%n"
                                + "translate([0, depth_mm * 0.02, 0]) cylinder(h = height_mm * 0.92, r = %.3f);%n"
                                + "translate([%.3f, depth_mm * 0.05, height_mm * 0.16]) rotate([90, 0, 0]) linear_extrude(height = %.3f)%n"
                                + "    polygon(points = [[0, 0], [0, height_mm * 0.66], [depth_mm * 0.30, 0]]);%n",
                        h * 0.30f,
                        h * 0.30f + 2,
                        h * 0.30f * 0.4f, h * 0.30f,
                        w * 0.035f,
                        w * 0.02f, Math.max(1.2f, w * 0.02f));
            }
            case "robot": {
                float legH = h * 0.28f;
                float bodyH = h * 0.36f;
                float headH = h * 0.24f;
                return String.format(Locale.US,
                        "// Body box, head box, cylinder arms and legs, round eyes.%n"
                                + "for (sx = [-1, 1]) translate([sx * width_mm * 0.20, 0, 0]) cylinder(h = %.3f, r = width_mm * 0.11);%n"
                                + "translate([-width_mm / 2, -depth_mm / 2, %.3f]) cube([width_mm, depth_mm, %.3f]);%n"
                                + "for (sx = [-1, 1]) translate([sx * (width_mm / 2 + width_mm * 0.10), 0, %.3f]) cylinder(h = %.3f, r = width_mm * 0.09);%n"
                                + "translate([-width_mm * 0.36, -depth_mm * 0.36, %.3f]) cube([width_mm * 0.72, depth_mm * 0.72, %.3f]);%n"
                                + "for (sx = [-1, 1]) translate([sx * width_mm * 0.16, -depth_mm * 0.36, %.3f]) rotate([90, 0, 0]) cylinder(h = %.3f, r = width_mm * 0.055);%n",
                        legH,
                        legH, bodyH,
                        legH + bodyH * 0.15f, bodyH * 0.8f,
                        legH + bodyH + h * 0.03f, headH,
                        legH + bodyH + h * 0.03f + headH * 0.55f, Math.max(1f, d * 0.06f));
            }
            case "snowman": {
                float baseR = w * 0.50f;
                float midR = w * 0.36f;
                float headR = w * 0.24f;
                float z1 = baseR;
                float z2 = z1 + (baseR + midR) * 0.78f;
                float z3 = z2 + (midR + headR) * 0.78f;
                float stretch = h / (z3 + headR);
                return String.format(Locale.US,
                        "// Three stacked spheres (squashed together) and a cone nose;%n"
                                + "// the stack is stretched in Z so the whole figure stands height_mm tall.%n"
                                + "scale([1, 1, %.3f]) {%n"
                                + "    translate([0, 0, %.3f]) sphere(r = %.3f);%n"
                                + "    translate([0, 0, %.3f]) sphere(r = %.3f);%n"
                                + "    translate([0, 0, %.3f]) sphere(r = %.3f);%n"
                                + "    translate([0, -%.3f, %.3f]) rotate([-90, 0, 0]) cylinder(h = %.3f, r1 = %.3f, r2 = 0.4);%n"
                                + "}%n",
                        stretch,
                        z1, baseR,
                        z2, midR,
                        z3, headR,
                        headR * 0.6f, z3, headR * 1.15f, headR * 0.22f);
            }
            case "flower": {
                return String.format(Locale.US,
                        "// Stem cylinder, one leaf, six petal spheres around a round center.%n"
                                + "cylinder(h = height_mm * 0.72, r = %.3f);%n"
                                + "translate([width_mm * 0.16, 0, height_mm * 0.30]) rotate([0, -35, 0]) scale([1, 0.45, 0.28]) sphere(r = width_mm * 0.20);%n"
                                + "translate([0, 0, height_mm * 0.86]) {%n"
                                + "    for (a = [0, 60, 120, 180, 240, 300]) rotate([0, 0, a])%n"
                                + "        translate([width_mm * 0.26, 0, 0]) scale([1, 0.62, 0.35]) sphere(r = width_mm * 0.20);%n"
                                + "    sphere(r = width_mm * 0.16);%n"
                                + "}%n",
                        Math.max(1.2f, w * 0.03f));
            }
            case "mug": {
                float wall = Math.max(1.6f, w * 0.05f);
                return String.format(Locale.US,
                        "// Hollow cylinder cup (wall %.1f mm) and a torus handle.%n"
                                + "difference() {%n"
                                + "    cylinder(h = height_mm, r = depth_mm / 2);%n"
                                + "    translate([0, 0, %.3f]) cylinder(h = height_mm, r = depth_mm / 2 - %.3f);%n"
                                + "}%n"
                                + "translate([depth_mm / 2 + %.3f, 0, height_mm * 0.52]) rotate([90, 0, 0]) torus(height_mm * 0.26, %.3f);%n",
                        wall, wall, wall,
                        w * 0.03f, Math.max(1.4f, w * 0.035f));
            }
            default:
                return "translate([-width_mm / 2, -depth_mm / 2, 0]) cube([width_mm, depth_mm, height_mm]);\n";
        }
    }

    private static String num(double value) {
        return String.format(Locale.US, "%.3f", value);
    }
}
