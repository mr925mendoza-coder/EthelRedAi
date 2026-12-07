package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure-Java standard profile library for ELM: recognized object
 * archetypes with typical real-world dimensions and parametric SCAD
 * starter models.
 *
 * Clean-room Java port of the archetype system in Brand Builder's
 * {@code productSynthesizer.ts} (the superset build Mar pointed at in
 * the "So" folder): its {@code PRODUCT_PRESETS} (label, category,
 * physical description per archetype), its {@code detectArchetype}
 * keyword routing, and its {@code synthesizeBrandAndScad} idea — a
 * recognizable parametric OpenSCAD model per archetype. That brand /
 * archetype system never made it into the WonderSpark Android build;
 * this class is what closes that gap for Ethel Red.
 *
 * HARD RULE honored: only logic and data came across. The Brand
 * Builder product NAMES (its espresso machine / flacon / speaker
 * brand names), its taglines, and its color palette extraction did
 * NOT — archetypes here carry generic labels only, and the generated
 * SCAD contains no color() calls and no foreign branding. Anything
 * visual in Ethel Red stays Ethel Red's own palette.
 *
 * Dimensions: the height/width/depth per archetype are TYPICAL
 * real-world reference dimensions for that kind of object (stated in
 * the field comments), the sort of size a reference book lists. They
 * are reference values, not measurements of any specific product.
 *
 * The width shapes are 16-slice silhouette profiles, slice 0 = TOP,
 * each value a fraction of the archetype's max width — the same slice
 * count the v12 ProfileFitter produces, so a fitted scan profile can
 * be matched against them directly.
 *
 * No Android imports: JVM-unit-testable.
 */
final class StandardProfiles {
    static final int SLICES = 16;

    static final class Archetype {
        final String id;
        final String label;
        final String category;
        /** Physical description (what it looks like), from the preset family. */
        final String description;
        /** Typical real-world height in mm (reference value, not a measurement). */
        final float typicalHeightMm;
        /** Typical real-world max width in mm. */
        final float typicalWidthMm;
        /** Typical real-world depth in mm. */
        final float typicalDepthMm;
        /** Silhouette width per slice as a fraction of max width, slice 0 = TOP. */
        final float[] widthShape;

        Archetype(String id, String label, String category, String description,
                  float typicalHeightMm, float typicalWidthMm, float typicalDepthMm,
                  float[] widthShape) {
            this.id = id;
            this.label = label;
            this.category = category;
            this.description = description;
            this.typicalHeightMm = typicalHeightMm;
            this.typicalWidthMm = typicalWidthMm;
            this.typicalDepthMm = typicalDepthMm;
            this.widthShape = widthShape.clone();
        }

        /** Expected fitted-profile width at slice s, in the ProfileFitter's
         * units (width normalized by object height). */
        float expectedWidthAt(int s) {
            return (typicalWidthMm / typicalHeightMm) * widthShape[s];
        }
    }

    static final class Match {
        final Archetype archetype;
        /** Mean absolute difference per slice, in height-normalized units. */
        final float meanDifference;
        /** Scale factor from the printable-rules 100 mm build height to
         * this archetype's typical real height. */
        final float scaleFactorToTypical;

        Match(Archetype archetype, float meanDifference, float scaleFactorToTypical) {
            this.archetype = archetype;
            this.meanDifference = meanDifference;
            this.scaleFactorToTypical = scaleFactorToTypical;
        }

        String reportLine() {
            return String.format(Locale.US,
                    "Standard profile: closest recognized standard profile is the %s "
                            + "(mean width difference %.3f per slice, height-normalized). "
                            + "The printable rules built it at the standard 100 mm height; the %s's "
                            + "typical real height is %.0f mm, so matching the standard profile's "
                            + "real size applies a scale factor of x%.2f.",
                    archetype.label, meanDifference, archetype.label,
                    archetype.typicalHeightMm, scaleFactorToTypical);
        }
    }

    private static final List<Archetype> ARCHETYPES = new ArrayList<>();

    static {
        // Typical dimensions are ordinary real-world sizes for the kind
        // of object: a home espresso machine is roughly 330 mm tall, a
        // 50 ml perfume flacon about 105 mm, a rangefinder body is
        // about 138 x 80 x 38 mm (a classic M-body), and so on.
        ARCHETYPES.add(new Archetype("espresso", "Espresso Machine", "Home & Kitchen Hardware",
                "A compact home espresso machine: a vertical tower chassis with an overhanging "
                        + "group head canopy, a recessed brew bay, a drip tray at the base, "
                        + "pressure gauges, and a portafilter handle.",
                330f, 280f, 420f,
                new float[]{0.80f, 0.90f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.95f, 0.90f}));
        ARCHETYPES.add(new Archetype("bottle", "Bottle", "Containers & Fragrance",
                "A bottle with a narrow cap and neck, a sloped shoulder widening into a "
                        + "straight-sided body, and a flat base. The perfume flacon form: "
                        + "heavy glass body, short collar, solid cap.",
                105f, 55f, 30f,
                new float[]{0.30f, 0.30f, 0.30f, 0.42f, 0.70f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.96f}));
        ARCHETYPES.add(new Archetype("speaker", "Speaker", "Audio Hardware",
                "A cylindrical speaker enclosure, near-uniform in width from base to top, "
                        + "with a perforated acoustic grille around the body, a control ring "
                        + "on the top deck, and a small base ring.",
                250f, 180f, 180f,
                new float[]{0.88f, 0.97f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.94f}));
        ARCHETYPES.add(new Archetype("headphones", "Headphones", "Audio Hardware",
                "Over-ear headphones: a thin arched headband across the top, yoke arms "
                        + "coming down on both sides, and two round earcups at the lower "
                        + "third, widest at the cups.",
                200f, 190f, 90f,
                new float[]{0.50f, 0.62f, 0.72f, 0.80f, 0.86f, 0.90f, 0.94f, 0.97f,
                        1.00f, 1.00f, 1.00f, 1.00f, 0.98f, 0.95f, 0.90f, 0.85f}));
        ARCHETYPES.add(new Archetype("watch", "Watch", "Horology & Wearables",
                "A wristwatch: a round case seen face-on, with a stepped bezel ring, a "
                        + "dial inside it, and a small knurled crown on one side. The "
                        + "silhouette is the disc of the case.",
                42f, 42f, 13f,
                new float[]{0.55f, 0.80f, 0.92f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.92f, 0.80f, 0.55f}));
        ARCHETYPES.add(new Archetype("camera", "Camera", "Optical Precision",
                "A compact rangefinder-style camera body: a wide, flat rectangular body "
                        + "of near-uniform width, a stepped lens barrel protruding from the "
                        + "front, and small dials along the top plate.",
                80f, 138f, 38f,
                new float[]{0.90f, 0.98f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.98f, 0.95f}));
        ARCHETYPES.add(new Archetype("lamp", "Lamp", "Lighting",
                "A desk lamp: a wide weighted round base, a long thin mast rising from "
                        + "it, and a shade at the top — wide at the shade, thin through "
                        + "the middle, wide again at the base.",
                450f, 180f, 400f,
                new float[]{1.00f, 0.90f, 0.70f, 0.30f, 0.18f, 0.18f, 0.18f, 0.18f,
                        0.18f, 0.18f, 0.18f, 0.18f, 0.20f, 0.35f, 0.80f, 1.00f}));
        ARCHETYPES.add(new Archetype("gadget", "Gadget", "Devices",
                "A small handheld device: a rounded rectangular unibody, near-uniform "
                        + "in width, with a recessed front screen and a small control "
                        + "dial. The generic fallback form when no other archetype fits.",
                160f, 80f, 20f,
                new float[]{0.85f, 0.97f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
                        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 0.97f, 0.90f}));
    }

    private StandardProfiles() { }

    static List<Archetype> all() { return new ArrayList<>(ARCHETYPES); }

    static Archetype byId(String id) {
        if (id == null) return null;
        for (Archetype archetype : ARCHETYPES) {
            if (archetype.id.equals(id)) return archetype;
        }
        return null;
    }

    /**
     * Keyword routing ported from productSynthesizer's detectArchetype
     * (same keyword families, same order). One difference, deliberate:
     * the TS version fell back to 'gadget' for anything unmatched; here
     * an unmatched text returns null so ELM can say honestly that she
     * has no standard profile for the thing, and 'gadget' is only
     * returned when the text actually names a generic device.
     */
    static Archetype detectArchetype(String text) {
        if (text == null) return null;
        String combined = text.toLowerCase(Locale.US);
        if (matches(combined, "espresso|coffee|barista|kettle|brewer|toaster")) return byId("espresso");
        if (matches(combined, "perfume|fragrance|bottle|flask|flacon|serum|cosmetic|skincare|beverage|thermos|tumbler|parfum|cologne|vial|decanter")) return byId("bottle");
        if (matches(combined, "speaker|loudspeaker|subwoofer|turntable|soundbar|hi-fi|radio")) return byId("speaker");
        if (matches(combined, "headphone|earcup|headset|earphone|earbud")) return byId("headphones");
        if (matches(combined, "watch|chronograph|timepiece|horology|wristwatch|clock")) return byId("watch");
        if (matches(combined, "camera|lens|rangefinder|photo")) return byId("camera");
        if (matches(combined, "lamp|luminaire|lantern|sconce|desk light")) return byId("lamp");
        if (matches(combined, "gadget|gizmo|device|appliance")) return byId("gadget");
        return null;
    }

    private static boolean matches(String text, String regex) {
        // Leading boundary only: keywords are stems, so plurals and
        // compounds route too ("headphones" -> headphone). A trailing
        // \b here made "headphones" match NOTHING (found by the test
        // suite in the v12.5 verification run).
        return Pattern.compile("\\b(?:" + regex + ")").matcher(text).find();
    }

    /**
     * Closest standard profile for a fitted scan profile: the archetype
     * whose expected slice widths differ least, on average, from the
     * fitted widths (both in height-normalized units). Null when the
     * fit carries no usable widths.
     */
    static Match match(ProfileFitter.FittedProfile fitted) {
        if (fitted == null || fitted.widths == null || fitted.widths.length < SLICES) return null;
        float maxWidth = 0f;
        for (float w : fitted.widths) maxWidth = Math.max(maxWidth, w);
        if (maxWidth <= 0.01f) return null;
        Archetype best = null;
        float bestScore = Float.MAX_VALUE;
        for (Archetype archetype : ARCHETYPES) {
            float sum = 0f;
            for (int s = 0; s < SLICES; s++) {
                sum += Math.abs(fitted.widths[s] - archetype.expectedWidthAt(s));
            }
            float score = sum / SLICES;
            if (score < bestScore) { bestScore = score; best = archetype; }
        }
        if (best == null) return null;
        return new Match(best, bestScore,
                best.typicalHeightMm / PrintableModelRules.DEFAULT_TARGET_HEIGHT_MM);
    }

    // --- parametric SCAD ---------------------------------------------------
    // Ported behavior: synthesizeBrandAndScad's per-archetype parametric
    // assemblies, re-derived at the archetype's TYPICAL size (the TS
    // versions were drawn at a stylized ~40-unit scale with brand
    // colors; here the geometry is generated at real millimetre size
    // and carries NO color() calls — Ethel Red's viewer applies Ethel Red's own
    // model color). The file is self-contained: rounded_cube and torus
    // helpers are defined at the top, as the TS engine's runtime did.

    /**
     * @param heightMm   target height; width/depth scale proportionally
     *                   from the typical dimensions
     * @param widthScale extra footprint multiplier (1 = proportional);
     *                   a "wider" follow-up raises it without touching height
     */
    static String buildScad(Archetype archetype, float heightMm, float widthScale) {
        float height = heightMm > 0f ? heightMm : archetype.typicalHeightMm;
        float footprint = widthScale > 0f ? widthScale : 1f;
        float scale = height / archetype.typicalHeightMm;
        float w = archetype.typicalWidthMm * scale * footprint;
        float d = archetype.typicalDepthMm * scale * footprint;
        StringBuilder scad = new StringBuilder();
        scad.append("// ETHEL RED · ELM standard profile model\n");
        scad.append("// Archetype: ").append(archetype.label)
                .append(" (").append(archetype.category).append(")\n");
        scad.append(String.format(Locale.US,
                "// Typical real size of a %s: %.0f x %.0f x %.0f mm (H x W x D), reference dimensions.%n",
                archetype.label.toLowerCase(Locale.US),
                archetype.typicalHeightMm, archetype.typicalWidthMm, archetype.typicalDepthMm));
        scad.append(String.format(Locale.US,
                "// This model: height_mm = %.1f, width_mm = %.1f, depth_mm = %.1f.%n", height, w, d));
        scad.append("// Starter model from ELM's standard profile library — a recognizable\n");
        scad.append("// parametric form at reference size, ready to edit. No measured scan data in it.\n");
        scad.append("height_mm = ").append(num(height)).append(";\n");
        scad.append("width_mm = ").append(num(w)).append(";\n");
        scad.append("depth_mm = ").append(num(d)).append(";\n");
        scad.append("$fn = 64;\n\n");
        scad.append("module rounded_cube(size, r) {\n");
        scad.append("    hull() for (x = [r, size[0]-r], y = [r, size[1]-r], z = [r, size[2]-r])\n");
        scad.append("        translate([x, y, z]) sphere(r = r);\n");
        scad.append("}\n");
        scad.append("module torus(R, r) { rotate_extrude() translate([R, 0, 0]) circle(r = r); }\n\n");
        switch (archetype.id) {
            case "bottle": scad.append(bottleScad(archetype, height, w, d)); break;
            case "speaker": scad.append(speakerScad(height, w)); break;
            case "headphones": scad.append(headphonesScad(height, w, d)); break;
            case "watch": scad.append(watchScad(height, w, d)); break;
            case "camera": scad.append(cameraScad(height, w, d)); break;
            case "lamp": scad.append(lampScad(height, w)); break;
            case "espresso": scad.append(espressoScad(height, w, d)); break;
            default: scad.append(gadgetScad(height, w, d)); break;
        }
        return scad.toString();
    }

    /** Revolved bottle: the archetype's own width shape becomes the profile. */
    private static String bottleScad(Archetype archetype, float height, float w, float d) {
        StringBuilder scad = new StringBuilder();
        scad.append("// Revolved bottle form: profile from the standard width shape,\n");
        scad.append("// squashed in depth to the typical bottle depth.\n");
        scad.append("scale([1, depth_mm / width_mm, 1])\n");
        scad.append("rotate_extrude() polygon(points = [\n");
        scad.append("    [0, 0]");
        for (int s = SLICES - 1; s >= 0; s--) { // shape is top-first; polygon runs bottom-up
            float t = (SLICES - 1 - s) / (float) (SLICES - 1);
            double r = Math.max(0.5, archetype.widthShape[s] * w * 0.5f);
            scad.append(String.format(Locale.US, ",%n    [%.3f, %.3f]", r, t * height));
        }
        scad.append(String.format(Locale.US, ",%n    [0, %.3f]%n]);%n", height));
        return scad.toString();
    }

    private static String speakerScad(float height, float w) {
        return String.format(Locale.US,
                "// Cylindrical enclosure, top control ring, grille rings.%n"
                        + "cylinder(h = height_mm, r = width_mm / 2);%n"
                        + "translate([0, 0, height_mm - %.3f]) torus(width_mm / 2 - %.3f, %.3f);%n"
                        + "for (z = [%.3f : %.3f : height_mm - %.3f])%n"
                        + "    translate([0, 0, z]) torus(width_mm / 2 + 0.2, %.3f);%n"
                        + "translate([0, 0, %.3f]) cylinder(h = %.3f, r = width_mm / 2 + %.3f);%n",
                height * 0.03f, height * 0.03f, Math.max(1f, w * 0.008f),
                height * 0.15f, height * 0.07f, height * 0.12f,
                Math.max(0.8f, w * 0.006f),
                height * 0.005f, height * 0.02f, w * 0.02f);
    }

    private static String headphonesScad(float height, float w, float d) {
        float cupR = w * 0.21f;
        float cupH = d * 0.55f;
        return String.format(Locale.US,
                "// Headband arch (torus, top half) and two earcups.%n"
                        + "difference() {%n"
                        + "    torus(width_mm * 0.36, %.3f);%n"
                        + "    translate([-width_mm / 2, -width_mm / 2, -height_mm]) cube([width_mm, width_mm, height_mm]);%n"
                        + "}%n"
                        + "for (sx = [-1, 1]) {%n"
                        + "    translate([sx * (width_mm / 2 - %.3f), 0, %.3f]) rotate([0, 90, 0])%n"
                        + "        cylinder(h = %.3f, r = %.3f, center = true);%n"
                        + "    translate([sx * (width_mm / 2 - %.3f), 0, %.3f]) rotate([0, 90, 0])%n"
                        + "        torus(%.3f, %.3f);%n"
                        + "}%n",
                Math.max(2f, height * 0.03f),
                cupH * 0.5f, height * 0.28f, cupH, cupR,
                cupH * 0.5f + cupH * 0.4f, height * 0.28f, cupR * 0.78f, Math.max(1.2f, cupR * 0.09f));
    }

    private static String watchScad(float height, float w, float d) {
        return String.format(Locale.US,
                "// Round case face-on, stepped bezel, crown on the side.%n"
                        + "rotate([90, 0, 0]) cylinder(h = depth_mm, r = width_mm / 2, center = true);%n"
                        + "translate([0, -depth_mm / 2 - %.3f, 0]) rotate([90, 0, 0]) torus(width_mm * 0.42, %.3f);%n"
                        + "translate([0, -depth_mm / 2 - %.3f, 0]) rotate([90, 0, 0])%n"
                        + "    cylinder(h = %.3f, r = width_mm * 0.40, center = true);%n"
                        + "translate([width_mm / 2 + %.3f, 0, 0]) rotate([0, 90, 0])%n"
                        + "    cylinder(h = %.3f, r = width_mm * 0.07, center = true);%n",
                d * 0.06f, Math.max(0.8f, w * 0.03f),
                d * 0.02f, Math.max(0.6f, d * 0.08f),
                w * 0.03f, Math.max(1f, d * 0.35f));
    }

    private static String cameraScad(float height, float w, float d) {
        return String.format(Locale.US,
                "// Flat rangefinder body, stepped lens barrel, top dials.%n"
                        + "translate([-width_mm / 2, -depth_mm / 2, 0]) rounded_cube([width_mm, depth_mm, height_mm], %.3f);%n"
                        + "translate([0, -depth_mm / 2, height_mm * 0.45]) rotate([90, 0, 0]) {%n"
                        + "    cylinder(h = %.3f, r = height_mm * 0.34);%n"
                        + "    translate([0, 0, %.3f]) cylinder(h = %.3f, r = height_mm * 0.27);%n"
                        + "    translate([0, 0, %.3f]) cylinder(h = %.3f, r = height_mm * 0.20);%n"
                        + "}%n"
                        + "for (dx = [-width_mm * 0.32, width_mm * 0.32])%n"
                        + "    translate([dx, 0, height_mm]) cylinder(h = %.3f, r = height_mm * 0.07);%n",
                Math.max(1f, height * 0.06f),
                d * 0.55f, d * 0.55f, d * 0.30f, d * 0.85f, Math.max(0.8f, d * 0.06f),
                Math.max(1f, height * 0.05f));
    }

    private static String lampScad(float height, float w) {
        return String.format(Locale.US,
                "// Weighted base, thin mast, conical shade at the top.%n"
                        + "cylinder(h = height_mm * 0.03, r1 = width_mm / 2, r2 = width_mm * 0.46);%n"
                        + "translate([0, 0, height_mm * 0.02]) cylinder(h = height_mm * 0.80, r = width_mm * 0.045);%n"
                        + "translate([0, 0, height_mm * 0.80]) difference() {%n"
                        + "    cylinder(h = height_mm * 0.20, r1 = width_mm * 0.16, r2 = width_mm / 2);%n"
                        + "    translate([0, 0, -height_mm * 0.01]) cylinder(h = height_mm * 0.20, r1 = width_mm * 0.12, r2 = width_mm * 0.46);%n"
                        + "}%n");
    }

    private static String espressoScad(float height, float w, float d) {
        return String.format(Locale.US,
                "// Tower chassis with brew bay recess, group head, drip tray.%n"
                        + "difference() {%n"
                        + "    translate([-width_mm / 2, -depth_mm / 2, 0]) rounded_cube([width_mm, depth_mm, height_mm], %.3f);%n"
                        + "    translate([-width_mm * 0.32, -depth_mm / 2 - 1, height_mm * 0.30])%n"
                        + "        cube([width_mm * 0.64, depth_mm * 0.45, height_mm * 0.42]);%n"
                        + "}%n"
                        + "translate([0, -depth_mm * 0.30, height_mm * 0.68]) rotate([90, 0, 0])%n"
                        + "    cylinder(h = %.3f, r = width_mm * 0.13);%n"
                        + "translate([0, -depth_mm * 0.30, height_mm * 0.60]) rotate([90, 0, 0])%n"
                        + "    cylinder(h = %.3f, r = width_mm * 0.045);%n"
                        + "translate([-width_mm * 0.38, -depth_mm * 0.52, height_mm * 0.02])%n"
                        + "    cube([width_mm * 0.76, depth_mm * 0.30, height_mm * 0.03]);%n",
                Math.max(1.5f, height * 0.02f),
                d * 0.12f, d * 0.35f);
    }

    private static String gadgetScad(float height, float w, float d) {
        return String.format(Locale.US,
                "// Rounded unibody with recessed front screen and a top dial.%n"
                        + "difference() {%n"
                        + "    translate([-width_mm / 2, -depth_mm / 2, 0]) rounded_cube([width_mm, depth_mm, height_mm], %.3f);%n"
                        + "    translate([-width_mm * 0.38, -depth_mm / 2 - 1, height_mm * 0.55])%n"
                        + "        cube([width_mm * 0.76, 2, height_mm * 0.34]);%n"
                        + "}%n"
                        + "translate([width_mm * 0.22, 0, height_mm]) cylinder(h = %.3f, r = width_mm * 0.13);%n",
                Math.max(1f, height * 0.05f), Math.max(1f, height * 0.03f));
    }

    private static String num(double value) {
        return String.format(Locale.US, "%.3f", value);
    }
}
