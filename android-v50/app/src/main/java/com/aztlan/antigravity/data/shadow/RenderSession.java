package com.aztlan.antigravity.data.shadow;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java persisted state for ELM's named-thing renders (v12.3).
 *
 * The v12.1 lesson was that she answered and forgot. The scan loop
 * fixed that for scans with LocalScanTask; this is the same idea for
 * reference renders: when she builds a named thing ("make a lamp"),
 * the thing, its reference entry, its archetype and the size she
 * actually used are saved to render_session.json in her sandbox. A
 * short follow-up correction — "no, taller", "make it wider", "250
 * mm tall" — then adjusts THAT build from the same reference entry
 * instead of starting over or falling through to the help text.
 *
 * No Android imports: JVM-unit-testable.
 */
final class RenderSession {
    static final String FILE_NAME = "render_session.json";

    /** Session kinds (v12.11): which builder generated the model. */
    static final String KIND_ARCHETYPE = "archetype";
    static final String KIND_PRIMITIVE = "primitive";
    static final String KIND_COMPOSITE = "composite";

    /** Which builder generated the model: KIND_* (default archetype). */
    String kind = KIND_ARCHETYPE;
    /** PrimitiveShapes / CompositeBuilds id for shape-kind sessions. */
    String shapeId = "";
    /** Reference library key of the entry she used, e.g. "lamp". */
    String entryKey = "";
    /** StandardProfiles archetype id the model was generated from. */
    String archetypeId = "";
    /** Display name of the thing, e.g. "Lamp". */
    String title = "";
    /** Height she built at, mm. */
    float heightMm = 0f;
    /** Footprint multiplier from "wider/narrower" corrections (1 = proportional). */
    float widthScale = 1f;
    /** Where the size came from: "measured" (scan), "reference", "typical", "your stated size". */
    String dimensionSource = "";
    /** The instruction that started this build. */
    String lastInstruction = "";
    long updatedMs = 0L;

    JSONObject toJson() throws Exception {
        JSONObject json = new JSONObject();
        json.put("format", "ethelred-render-session-v1");
        json.put("kind", kind);
        json.put("shapeId", shapeId);
        json.put("entryKey", entryKey);
        json.put("archetypeId", archetypeId);
        json.put("title", title);
        json.put("heightMm", heightMm);
        json.put("widthScale", widthScale);
        json.put("dimensionSource", dimensionSource);
        json.put("lastInstruction", lastInstruction);
        json.put("updatedMs", updatedMs);
        return json;
    }

    static RenderSession fromJson(JSONObject json) {
        if (json == null) return null;
        RenderSession session = new RenderSession();
        session.kind = json.optString("kind", KIND_ARCHETYPE);
        session.shapeId = json.optString("shapeId", "");
        session.entryKey = json.optString("entryKey", "");
        session.archetypeId = json.optString("archetypeId", "");
        session.title = json.optString("title", "");
        session.heightMm = (float) json.optDouble("heightMm", 0.0);
        session.widthScale = (float) json.optDouble("widthScale", 1.0);
        session.dimensionSource = json.optString("dimensionSource", "");
        session.lastInstruction = json.optString("lastInstruction", "");
        session.updatedMs = json.optLong("updatedMs", 0L);
        if (session.heightMm <= 0f) return null;
        // A session is only usable when its builder's id is present:
        // an archetype id for archetype sessions, a shape id for the
        // primitive / composite kinds (v12.11).
        if (session.isShapeKind()) {
            if (session.shapeId.isEmpty()) return null;
        } else if (session.archetypeId.isEmpty()) {
            return null;
        }
        return session;
    }

    /** True for the v12.11 shape kinds (primitive / composite builds). */
    boolean isShapeKind() {
        return KIND_PRIMITIVE.equals(kind) || KIND_COMPOSITE.equals(kind);
    }

    // --- follow-up corrections ----------------------------------------------

    static final class Adjustment {
        boolean applies = false;
        /** Multiplies the height (1 = unchanged). */
        float heightFactor = 1f;
        /** Added to the height in mm before the factor (0 = none). */
        float heightDeltaMm = 0f;
        /** Absolute height in mm, or negative when the prompt gave none. */
        float absoluteHeightMm = -1f;
        /** Multiplies the footprint width scale (1 = unchanged). */
        float widthFactor = 1f;
        /** Plain-language description for her reply, e.g. "taller (x1.20)". */
        String description = "";
    }

    private static final Pattern PERCENT =
            Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:%|percent)");
    private static final Pattern BY_MM =
            Pattern.compile("by\\s+(\\d+(?:\\.\\d+)?)\\s*(?:mm|millimetres?|millimeters?)");
    private static final Pattern ABSOLUTE_TALL =
            Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:mm\\s+)?(?:tall|high)\\b");
    private static final Pattern HEIGHT_OF =
            Pattern.compile("height\\s+(?:of\\s+)?(\\d+(?:\\.\\d+)?)\\s*(?:mm)?\\b");

    /**
     * Parses a follow-up size correction. Recognizes taller / shorter /
     * longer, wider / narrower, bigger / smaller, with an optional
     * percent ("20% taller", "taller by 20%"), an optional mm delta
     * ("taller by 30 mm"), or an absolute height ("250 mm tall",
     * "height of 250"). Defaults: x1.20 up, x0.85 down — big enough to
     * see, small enough not to wreck the proportions in one step.
     */
    static Adjustment parseAdjustment(String prompt) {
        Adjustment adjustment = new Adjustment();
        if (prompt == null) return adjustment;
        String q = prompt.toLowerCase(Locale.US).trim();
        boolean taller = containsWord(q, "taller") || containsWord(q, "longer");
        boolean shorter = containsWord(q, "shorter");
        boolean wider = containsWord(q, "wider") || containsWord(q, "broader");
        boolean narrower = containsWord(q, "narrower") || containsWord(q, "thinner");
        boolean bigger = containsWord(q, "bigger") || containsWord(q, "larger");
        boolean smaller = containsWord(q, "smaller");
        if (smaller && taller) smaller = false; // "smaller but taller" is a height instruction

        Matcher absolute = ABSOLUTE_TALL.matcher(q);
        Matcher heightOf = HEIGHT_OF.matcher(q);
        if (absolute.find()) {
            adjustment.absoluteHeightMm = Float.parseFloat(absolute.group(1));
        } else if (heightOf.find()) {
            adjustment.absoluteHeightMm = Float.parseFloat(heightOf.group(1));
        }

        float percentFactor = 0f;
        Matcher percent = PERCENT.matcher(q);
        if (percent.find()) {
            float pct = Float.parseFloat(percent.group(1));
            percentFactor = pct / 100f;
        }
        float deltaMm = 0f;
        Matcher byMm = BY_MM.matcher(q);
        if (byMm.find()) deltaMm = Float.parseFloat(byMm.group(1));

        StringBuilder description = new StringBuilder();
        if (taller) {
            if (deltaMm > 0) { adjustment.heightDeltaMm = deltaMm; description.append("taller by ").append(num(deltaMm)).append(" mm"); }
            else if (percentFactor > 0) { adjustment.heightFactor = 1f + percentFactor; description.append("taller (x").append(num(adjustment.heightFactor)).append(")"); }
            else { adjustment.heightFactor = 1.20f; description.append("taller (x1.20)"); }
        } else if (shorter) {
            if (deltaMm > 0) { adjustment.heightDeltaMm = -deltaMm; description.append("shorter by ").append(num(deltaMm)).append(" mm"); }
            else if (percentFactor > 0) { adjustment.heightFactor = Math.max(0.1f, 1f - percentFactor); description.append("shorter (x").append(num(adjustment.heightFactor)).append(")"); }
            else { adjustment.heightFactor = 0.85f; description.append("shorter (x0.85)"); }
        }
        if (wider) {
            adjustment.widthFactor = percentFactor > 0 ? 1f + percentFactor : 1.20f;
            if (description.length() > 0) description.append(", ");
            description.append("wider (x").append(num(adjustment.widthFactor)).append(")");
        } else if (narrower) {
            adjustment.widthFactor = percentFactor > 0 ? Math.max(0.1f, 1f - percentFactor) : 0.85f;
            if (description.length() > 0) description.append(", ");
            description.append("narrower (x").append(num(adjustment.widthFactor)).append(")");
        }
        if (bigger && !taller && !wider) {
            adjustment.heightFactor = percentFactor > 0 ? 1f + percentFactor : 1.20f;
            adjustment.widthFactor = adjustment.heightFactor;
            if (description.length() > 0) description.append(", ");
            description.append("bigger all over (x").append(num(adjustment.heightFactor)).append(")");
        } else if (smaller && !shorter && !narrower) {
            float factor = percentFactor > 0 ? Math.max(0.1f, 1f - percentFactor) : 0.85f;
            adjustment.heightFactor = factor;
            adjustment.widthFactor = factor;
            if (description.length() > 0) description.append(", ");
            description.append("smaller all over (x").append(num(factor)).append(")");
        }
        if (adjustment.absoluteHeightMm > 0f) {
            if (description.length() > 0) description.append(", ");
            description.append("height set to ").append(num(adjustment.absoluteHeightMm)).append(" mm");
        }
        adjustment.applies = taller || shorter || wider || narrower || bigger || smaller
                || adjustment.absoluteHeightMm > 0f;
        adjustment.description = description.toString();
        return adjustment;
    }

    /** Applies a parsed adjustment to this session's size, in place. */
    void apply(Adjustment adjustment) {
        if (adjustment == null || !adjustment.applies) return;
        if (adjustment.absoluteHeightMm > 0f) {
            heightMm = adjustment.absoluteHeightMm;
        } else {
            heightMm = Math.max(5f, (heightMm + adjustment.heightDeltaMm) * adjustment.heightFactor);
        }
        widthScale = Math.max(0.2f, Math.min(4f, widthScale * adjustment.widthFactor));
        updatedMs = System.currentTimeMillis();
    }

    /** True when the prompt names a (possibly different) buildable thing —
     * a new instruction, not a correction of this session. Since
     * v12.11 the buildable things include the native primitives and
     * the composite builds, not just the standard profiles. */
    static boolean mentionsNewThing(String prompt) {
        return StandardProfiles.detectArchetype(prompt) != null
                || PrimitiveShapes.match(prompt) != null
                || CompositeBuilds.match(prompt) != null;
    }

    private static boolean containsWord(String q, String word) {
        return Pattern.compile("(?<![a-z])" + Pattern.quote(word) + "(?![a-z])").matcher(q).find();
    }

    private static String num(double value) {
        return String.format(Locale.US, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", ".0");
    }
}
