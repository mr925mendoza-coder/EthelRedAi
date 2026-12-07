package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The run-recipes book (EthelRedAi v44 — THE WORK VAN).
 *
 * Mar's design (2026-12-06): at EVERY Gemini call site, a clone of
 * the little local LM rides along with the Gemini call — "they get
 * in this little work van to go do the call together" — so the
 * apprentice learns HOW the run is done, not just what came back.
 * The van's logbook is this file: one compact JSON object per run,
 * appended to {@code run_recipes.jsonl} in the Shadow's workspace,
 * in the flat-file discipline of docs/FLAT_FILE_SCHEMA.md.
 *
 * One recipe records: the intent tag (which kind of run it was),
 * the TRIMMED key inputs, the steps taken, the gate outcome
 * (answered / fell, with the reason when it fell), a pointer to
 * what the run produced (a learned key, a model slug, or none),
 * the provenance, and the timestamp. Falls are recorded AS falls.
 *
 * REDACTION LAW (Mar's, stated in the sheet and enforced here, in
 * the one place every recipe passes through before it is written):
 * a recipe NEVER carries an API key, an OAuth token, a credential,
 * or a full private payload. {@link #redact} scrubs key-shaped
 * material (Google API keys, Bearer tokens, {@code key=} query
 * values, anything after a "token"/"password"/"secret" label) and
 * {@link #trimInput} caps what survives at
 * {@link #MAX_INPUT_CHARS} characters. The bench pins this with
 * fixture secrets that must never land in the book.
 *
 * Dedup: a recipe whose intent+inputs hash already stands in the
 * book is not written twice — the van does not log the same run
 * twice; the first telling stands (its outcome may have been a
 * fall; a later success with the same intent+inputs is a NEW run
 * only when its inputs differ).
 *
 * This class is pure file work — no Android, no process, no
 * network — so the bench drives it whole. Writing a recipe NEVER
 * throws to its caller: a failed write returns false and the run
 * that produced the recipe is untouched (the escort law: the
 * recipe rides along; it never drives).
 */
public final class RunRecipes {

    /** The book's file name inside the Shadow's workspace. */
    public static final String FILE_NAME = "run_recipes.jsonl";

    /** Inputs are trimmed to at most this many characters (after redaction). */
    public static final int MAX_INPUT_CHARS = 200;

    /** At most this many steps are kept, each at most {@link #MAX_STEP_CHARS}. */
    public static final int MAX_STEPS = 8;
    public static final int MAX_STEP_CHARS = 80;

    /** Outcome words. */
    public static final String OUTCOME_ANSWERED = "answered";
    public static final String OUTCOME_FELL = "fell";

    private RunRecipes() {}

    /** One run's recipe — the fields of docs/FLAT_FILE_SCHEMA.md §5. */
    public static final class Recipe {
        public long ts;
        public String intent = "";
        public String inputs = "";
        public final List<String> steps = new ArrayList<>();
        public String outcome = OUTCOME_ANSWERED;
        public String reason = "";
        public String pointer = "";
        public String provenance = "gemini";
        public String hash = "";

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("ts", ts);
                json.put("intent", intent == null ? "" : intent);
                json.put("inputs", inputs == null ? "" : inputs);
                JSONArray array = new JSONArray();
                for (String step : steps) array.put(step == null ? "" : step);
                json.put("steps", array);
                json.put("outcome", outcome == null ? "" : outcome);
                json.put("reason", reason == null ? "" : reason);
                json.put("pointer", pointer == null ? "" : pointer);
                json.put("provenance", provenance == null ? "" : provenance);
                json.put("hash", hash == null ? "" : hash);
            } catch (Throwable ignored) {
                // org.json on Android does not throw for these puts;
                // the JVM jar can only fail on a null key, which
                // never happens here.
            }
            return json;
        }

        public static Recipe fromJson(JSONObject json) {
            Recipe recipe = new Recipe();
            if (json == null) return recipe;
            recipe.ts = json.optLong("ts", 0L);
            recipe.intent = json.optString("intent", "");
            recipe.inputs = json.optString("inputs", "");
            JSONArray array = json.optJSONArray("steps");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    recipe.steps.add(array.optString(i, ""));
                }
            }
            recipe.outcome = json.optString("outcome", "");
            recipe.reason = json.optString("reason", "");
            recipe.pointer = json.optString("pointer", "");
            recipe.provenance = json.optString("provenance", "");
            recipe.hash = json.optString("hash", "");
            return recipe;
        }
    }

    // --- redaction + trimming (the law, in one place) -------------------

    private static final Pattern GOOGLE_KEY =
            Pattern.compile("AIza[0-9A-Za-z_\\-]{10,}");
    private static final Pattern BEARER =
            Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9_\\-\\.]+");
    private static final Pattern KEY_PARAM =
            Pattern.compile("(?i)([?&]key=)[^&\\s]+");
    private static final Pattern LABELLED_SECRET =
            Pattern.compile("(?i)(api[_ ]?key|access[_ ]?token|token|password|secret|authorization)\\s*[:=]\\s*[^\\s,;]+");

    /**
     * Scrubs credential-shaped material out of a string that is
     * about to be recorded. Applied to inputs, steps and reasons
     * alike — nothing enters the book unscrubbed.
     */
    public static String redact(String text) {
        if (text == null) return "";
        String out = text;
        out = GOOGLE_KEY.matcher(out).replaceAll("[redacted-key]");
        out = BEARER.matcher(out).replaceAll("Bearer [redacted]");
        out = KEY_PARAM.matcher(out).replaceAll("$1[redacted]");
        out = LABELLED_SECRET.matcher(out).replaceAll("$1=[redacted]");
        return out;
    }

    /** Redact, collapse whitespace, and cap at {@link #MAX_INPUT_CHARS}. */
    public static String trimInput(String text) {
        String cleaned = redact(text).replaceAll("\\s+", " ").trim();
        if (cleaned.length() > MAX_INPUT_CHARS) {
            cleaned = cleaned.substring(0, MAX_INPUT_CHARS - 1).trim() + "…";
        }
        return cleaned;
    }

    /** One step, scrubbed and capped. */
    public static String trimStep(String step) {
        String cleaned = redact(step).replaceAll("\\s+", " ").trim();
        if (cleaned.length() > MAX_STEP_CHARS) {
            cleaned = cleaned.substring(0, MAX_STEP_CHARS - 1).trim() + "…";
        }
        return cleaned;
    }

    /** The dedup hash: SHA-256 over intent + the trimmed inputs. */
    public static String hashOf(String intent, String trimmedInputs) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(
                    ((intent == null ? "" : intent) + "\n"
                            + (trimmedInputs == null ? "" : trimmedInputs))
                            .getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) out.append(String.format(Locale.US, "%02x", b));
            return out.toString();
        } catch (Throwable error) {
            return Integer.toHexString(
                    ((intent == null ? "" : intent) + trimmedInputs).hashCode());
        }
    }

    /**
     * Builds a recipe from raw run facts, applying the redaction
     * law and the trims. This is the ONLY way production code
     * makes a recipe (the gateway calls it), so the law has one
     * door.
     */
    public static Recipe draft(long ts, String intent, String rawInputs,
                               List<String> rawSteps, boolean answered,
                               String reason, String pointer, String provenance) {
        Recipe recipe = new Recipe();
        recipe.ts = ts;
        recipe.intent = trimStep(intent == null ? "" : intent);
        recipe.inputs = trimInput(rawInputs);
        if (rawSteps != null) {
            for (String step : rawSteps) {
                if (recipe.steps.size() >= MAX_STEPS) break;
                String cleaned = trimStep(step);
                if (!cleaned.isEmpty()) recipe.steps.add(cleaned);
            }
        }
        recipe.outcome = answered ? OUTCOME_ANSWERED : OUTCOME_FELL;
        recipe.reason = answered ? "" : trimInput(reason);
        recipe.pointer = trimStep(pointer == null ? "" : pointer);
        recipe.provenance = (provenance == null || provenance.isEmpty())
                ? "gemini" : trimStep(provenance);
        recipe.hash = hashOf(recipe.intent, recipe.inputs);
        return recipe;
    }

    // --- the book ---------------------------------------------------------

    public static File storeFile(File workspaceRoot) {
        return new File(workspaceRoot, FILE_NAME);
    }

    /** Every recipe in the book, in the order they were written. Never null. */
    public static List<Recipe> readAll(File workspaceRoot) {
        List<Recipe> out = new ArrayList<>();
        File file = storeFile(workspaceRoot);
        if (!file.isFile()) return out;
        try (InputStream in = new FileInputStream(file)) {
            String text = new String(readAllBytes(in), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                try {
                    out.add(Recipe.fromJson(new JSONObject(trimmed)));
                } catch (Throwable ignored) {
                    // A torn line is skipped, never fatal: the
                    // book stays readable around damage.
                }
            }
        } catch (Throwable ignored) {
            // An unreadable book reads as the recipes read so far.
        }
        return out;
    }

    /**
     * Appends one recipe unless its intent+inputs hash already
     * stands in the book. Returns true when the recipe was
     * written, false when it was a duplicate or the write failed.
     * NEVER throws.
     */
    public static synchronized boolean append(File workspaceRoot, Recipe recipe) {
        if (workspaceRoot == null || recipe == null) return false;
        try {
            if (recipe.hash == null || recipe.hash.isEmpty()) {
                recipe.hash = hashOf(recipe.intent, recipe.inputs);
            }
            for (Recipe held : readAll(workspaceRoot)) {
                if (recipe.hash.equals(held.hash)) return false;
            }
            if (!workspaceRoot.isDirectory() && !workspaceRoot.mkdirs()) return false;
            File file = storeFile(workspaceRoot);
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write((recipe.toJson().toString() + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * "How did Teach do this": the recipes whose intent or inputs
     * mention the query (case-insensitive substring; an empty
     * query returns the most recent recipes). Newest first, at
     * most {@code limit}.
     */
    public static List<Recipe> lookup(File workspaceRoot, String query, int limit) {
        List<Recipe> all = readAll(workspaceRoot);
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
        List<Recipe> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < Math.max(1, limit); i--) {
            Recipe recipe = all.get(i);
            if (needle.isEmpty()
                    || recipe.intent.toLowerCase(Locale.US).contains(needle)
                    || recipe.inputs.toLowerCase(Locale.US).contains(needle)
                    || recipe.pointer.toLowerCase(Locale.US).contains(needle)) {
                out.add(recipe);
            }
        }
        return out;
    }

    /** One recipe as a spoken/readable line — the lookup's voice. */
    public static String describe(Recipe recipe) {
        if (recipe == null) return "";
        StringBuilder out = new StringBuilder();
        out.append("Teach's run (").append(recipe.intent).append("): ");
        if (!recipe.inputs.isEmpty()) out.append("asked about \"")
                .append(recipe.inputs).append("\". ");
        if (!recipe.steps.isEmpty()) {
            out.append("Steps: ");
            for (int i = 0; i < recipe.steps.size(); i++) {
                if (i > 0) out.append(" → ");
                out.append(recipe.steps.get(i));
            }
            out.append(". ");
        }
        if (OUTCOME_FELL.equals(recipe.outcome)) {
            out.append("It fell");
            if (!recipe.reason.isEmpty()) out.append(" — ").append(recipe.reason);
            out.append(".");
        } else {
            out.append("It answered");
            if (!recipe.pointer.isEmpty()) {
                out.append(" — saved as ").append(recipe.pointer);
            }
            out.append(".");
        }
        return out.toString();
    }

    private static byte[] readAllBytes(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) buffer.write(chunk, 0, read);
        return buffer.toByteArray();
    }
}
