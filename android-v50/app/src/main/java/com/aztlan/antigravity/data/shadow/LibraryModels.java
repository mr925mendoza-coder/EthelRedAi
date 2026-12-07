package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The KNOWLEDGE BASE LIBRARY of verified models (v12.17) — the
 * destination of the SAVE TO LIBRARY button, Mar's design, in his
 * structure:
 *
 * She generates a build; the self-check gates greenlight it (a
 * real SCAD, the stated size matched, an STL with real triangles
 * in it); Mar — the human in the loop, Google's teaching — looks
 * at it and presses SAVE TO LIBRARY. The press runs the EXISTING
 * save route (the project shelf, unchanged — MainActivity wires
 * that half) AND hands the same greenlit STL to this module: his
 * press is the human verification, and the record is stamped
 * {@code human_verified}, {@code verified_by "Mar"}, with the
 * date and the build's facts.
 *
 * From there SHE does the rest of that part (Mar: "I won't
 * necessarily remember, but when it's greenlit to save, she can
 * do the rest"). This module is the rest: a deterministic
 * curation that compares the saved build against the verified
 * reference she already holds for that shape/name key, on STATED
 * measures, and decides — NEW (nothing held: it becomes the
 * reference), BETTER (it beats the held reference: it becomes
 * the reference and the beaten one is marked SUPERSEDED in the
 * index — kept, never deleted, never vanished), or NOT BETTER
 * (the library keeps its stronger reference; the build stays on
 * the project shelf from the normal save). Every outcome is one
 * plain log line with the numbers in it — never silent.
 *
 * THE BETTER-RULE, exactly as implemented (lexicographic — the
 * first leg on which the two builds differ decides):
 *   1. MEASURED SHARE — only when BOTH builds carry a known
 *      measured-vs-inferred share (>= 0): the higher share wins.
 *      (For reconstructions, being measured beats being
 *      inferred — this leg goes first, ahead of mesh density.)
 *   2. DIMENSION MATCH — whether the build's recorded size
 *      matches the size that was asked: dims present, all
 *      positive, and |dims height − stated height| within
 *      max(1 mm, 5% of the stated height). A build that matches
 *      beats one that doesn't; both matching (or both not) ties
 *      the leg.
 *   3. TRIANGLE COUNT — counted from the STL FILES themselves
 *      ({@link SelfCheck#stlFacetCount}), for the candidate and
 *      re-counted for the held reference at compare time: files
 *      are ground truth, never a renderer's say-so. Strictly
 *      higher wins.
 * A full tie is NOT BETTER: the reference already held stands.
 *
 * A stub can never enter: curation first re-runs
 * {@link SelfCheck}'s promote gate over the artifacts, and the
 * facet count must come back above zero — the gate refuses
 * before anything is written.
 *
 * v43 — THE APPRENTICESHIP (Mar, 2026-12-06 14:06): curation now
 * keys on WHICH BRAIN GENERATED the build ({@link
 * GenerationProvenance}). Mar's press ({@link #curate}) is
 * unchanged. A build Teach (Gemini, EGM) generated walks {@link
 * #curateGenerated} instead: pre-trusted, it runs the SAME gates
 * and the SAME better-rule on its own and is stamped
 * provenance="gemini", humanVerified=false, generatedBy the EGM
 * model id — never Mar's name. ELM and UNKNOWN stamps are refused
 * on that road, in words: they enter on the press or not at all.
 *
 * Storage, her flat-file discipline (docs/FLAT_FILE_SCHEMA.md
 * §4): the meshes live at library_models/<slug>/<slug>-<ms>.stl
 * (+ the .scad beside it when one was produced — a timestamped
 * file per kept build, so a superseded reference's mesh is
 * never overwritten), and ONE index, library_models/index.jsonl
 * (org.json, append-only). Readers fold the index in order: the
 * latest line for a build (key + verifiedAt) is that build's
 * state; a key's reference is its build whose state is
 * "reference". Pure Java + org.json: JVM-unit-testable, and
 * every entry point NEVER throws — a curation failure is a
 * stated result, never a failed build.
 */
final class LibraryModels {

    static final String MODELS_DIR_NAME = "library_models";
    static final String INDEX_FILE_NAME = "index.jsonl";

    /** The stamp on every record this module writes: Mar's press. */
    static final String VERIFIED_BY = "Mar";

    static final String STATUS_REFERENCE = "reference";
    static final String STATUS_SUPERSEDED = "superseded";

    /** measuredShare value meaning "the flow didn't say". */
    static final double MEASURED_UNKNOWN = -1.0;

    private LibraryModels() { }

    // --- the record ---------------------------------------------------------------

    /** One kept build, as recorded in the index. */
    static final class ModelRecord {
        /** Lookup key: the normalized title (ReferenceDatabase.normalize). */
        String key = "";
        /** Slug of the title — the model's directory under library_models/. */
        String slug = "";
        /** Display title of the thing, e.g. "Sphere". */
        String title = "";
        /** Which builder made it: primitive / composite / archetype. */
        String kind = "";
        float heightMm = 0f;
        float widthScale = 1f;
        /** {height, width, depth} in mm, or null when not recorded. */
        float[] dims;
        /** Where the size came from ("typical", "reference", "measured", ...). */
        String dimensionSource = "";
        /** Measured-vs-inferred share in [0,1], or MEASURED_UNKNOWN. */
        double measuredShare = MEASURED_UNKNOWN;
        /** Triangles counted from the STL file itself at curation time. */
        long triangles = 0L;
        /** Path of the kept STL, relative to library_models/. */
        String stlPath;
        /** Path of the kept SCAD, relative to library_models/, or null. */
        String scadPath;
        /** Mar's press IS the verification: true ONLY on a record his press wrote. */
        boolean humanVerified = true;
        String verifiedBy = VERIFIED_BY;
        /**
         * v43 provenance: "mar" (his press) or "gemini" (Teach's
         * own generation, pre-trusted under the apprenticeship).
         * Records written before v43 carry no field and read back
         * as "mar" — every one of them WAS his press.
         */
        String provenance = GenerationProvenance.PROVENANCE_MAR;
        /** The generating model id for a gemini record; "" for Mar's. */
        String generatedBy = "";
        long verifiedAtMs = 0L;
        /** "2026-12-06" — the date her answers quote. */
        String verifiedDate = "";
        /** STATUS_REFERENCE or STATUS_SUPERSEDED (the folded state). */
        String status = STATUS_REFERENCE;
        /** When this build was beaten, or 0 while it stands. */
        long supersededAtMs = 0L;

        JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("key", key);
            json.put("slug", slug);
            json.put("title", title);
            json.put("kind", kind);
            json.put("heightMm", heightMm);
            json.put("widthScale", widthScale);
            if (dims != null && dims.length == 3) {
                JSONArray array = new JSONArray();
                array.put(dims[0]);
                array.put(dims[1]);
                array.put(dims[2]);
                json.put("dims", array);
            }
            json.put("dimensionSource", dimensionSource);
            if (measuredShare >= 0.0) json.put("measuredShare", measuredShare);
            json.put("triangles", triangles);
            json.put("stlPath", stlPath == null ? JSONObject.NULL : stlPath);
            json.put("scadPath", scadPath == null ? JSONObject.NULL : scadPath);
            json.put("humanVerified", humanVerified);
            json.put("verifiedBy", verifiedBy);
            json.put("provenance", provenance);
            json.put("generatedBy", generatedBy);
            json.put("verifiedAt", verifiedAtMs);
            json.put("verifiedDate", verifiedDate);
            json.put("status", status);
            if (supersededAtMs > 0L) json.put("supersededAt", supersededAtMs);
            return json;
        }

        static ModelRecord fromJson(JSONObject json) {
            if (json == null) return null;
            ModelRecord record = new ModelRecord();
            record.key = json.optString("key", "");
            record.slug = json.optString("slug", "");
            record.title = json.optString("title", "");
            record.kind = json.optString("kind", "");
            record.heightMm = (float) json.optDouble("heightMm", 0.0);
            record.widthScale = (float) json.optDouble("widthScale", 1.0);
            JSONArray array = json.optJSONArray("dims");
            if (array != null && array.length() == 3) {
                record.dims = new float[]{
                        (float) array.optDouble(0), (float) array.optDouble(1),
                        (float) array.optDouble(2)};
            }
            record.dimensionSource = json.optString("dimensionSource", "");
            record.measuredShare = json.has("measuredShare")
                    ? json.optDouble("measuredShare", MEASURED_UNKNOWN) : MEASURED_UNKNOWN;
            record.triangles = json.optLong("triangles", 0L);
            record.stlPath = json.isNull("stlPath") ? null : json.optString("stlPath", null);
            record.scadPath = json.isNull("scadPath") ? null : json.optString("scadPath", null);
            record.humanVerified = json.optBoolean("humanVerified", false);
            record.verifiedBy = json.optString("verifiedBy", "");
            record.provenance = json.optString("provenance",
                    record.humanVerified
                            ? GenerationProvenance.PROVENANCE_MAR : "");
            record.generatedBy = json.optString("generatedBy", "");
            record.verifiedAtMs = json.optLong("verifiedAt", 0L);
            record.verifiedDate = json.optString("verifiedDate", "");
            record.status = json.optString("status", STATUS_REFERENCE);
            record.supersededAtMs = json.optLong("supersededAt", 0L);
            if (record.key.isEmpty() || record.stlPath == null) return null;
            return record;
        }

        ModelRecord copy() {
            ModelRecord out = new ModelRecord();
            out.key = key;
            out.slug = slug;
            out.title = title;
            out.kind = kind;
            out.heightMm = heightMm;
            out.widthScale = widthScale;
            out.dims = dims == null ? null : dims.clone();
            out.dimensionSource = dimensionSource;
            out.measuredShare = measuredShare;
            out.triangles = triangles;
            out.stlPath = stlPath;
            out.scadPath = scadPath;
            out.humanVerified = humanVerified;
            out.verifiedBy = verifiedBy;
            out.provenance = provenance;
            out.generatedBy = generatedBy;
            out.verifiedAtMs = verifiedAtMs;
            out.verifiedDate = verifiedDate;
            out.status = status;
            out.supersededAtMs = supersededAtMs;
            return out;
        }

        /** "100 x 100 x 100 mm (H x W x D)" when dims were recorded. */
        String dimsLine() {
            if (dims == null) {
                return String.format(Locale.US, "%.0f mm tall", heightMm);
            }
            return String.format(Locale.US, "%.0f x %.0f x %.0f mm (H x W x D)",
                    dims[0], dims[1], dims[2]);
        }

        String dateLine() {
            return verifiedDate == null || verifiedDate.isEmpty()
                    ? "an unrecorded date" : verifiedDate;
        }
    }

    /** The outcome of a curation. Never an exception. */
    static final class CurationResult {
        enum Outcome { NEW_REFERENCE, BETTER_REFERENCE, NOT_BETTER, REFUSED, FAILED }

        final Outcome outcome;
        /** The written record (NEW/BETTER), the held one (NOT_BETTER), or null. */
        final ModelRecord record;
        /** The one plain log line that states the decision, with numbers. */
        final String logLine;

        private CurationResult(Outcome outcome, ModelRecord record, String logLine) {
            this.outcome = outcome;
            this.record = record;
            this.logLine = logLine;
        }

        boolean kept() {
            return outcome == Outcome.NEW_REFERENCE || outcome == Outcome.BETTER_REFERENCE;
        }

        /**
         * The verification clause of a kept record's log line, in
         * the stamp's own honest words: Mar's press is a human
         * verification; Teach's generation is pre-trusted and is
         * NEVER phrased as one.
         */
        private static String stampClause(ModelRecord record) {
            if (GenerationProvenance.PROVENANCE_GEMINI.equals(record.provenance)) {
                return "generated by Teach (Gemini, "
                        + (record.generatedBy == null || record.generatedBy.isEmpty()
                                ? GenerationProvenance.EGM_MODEL_ID : record.generatedBy)
                        + ") and shelved on its own under the apprenticeship on "
                        + record.dateLine()
                        + " — pre-trusted, NOT human-verified";
            }
            return "human-verified by Mar on " + record.dateLine();
        }

        static CurationResult newReference(ModelRecord record) {
            boolean gemini = GenerationProvenance.PROVENANCE_GEMINI
                    .equals(record.provenance);
            return new CurationResult(Outcome.NEW_REFERENCE, record,
                    "Knowledge base library: kept the " + record.title
                            + " as my " + (gemini ? "" : "verified ")
                            + "reference for '" + record.key + "' — "
                            + formatCount(record.triangles)
                            + " triangles counted from the file, " + record.dimsLine()
                            + ", " + stampClause(record) + ".");
        }

        static CurationResult better(ModelRecord record, ModelRecord held, String reason) {
            return new CurationResult(Outcome.BETTER_REFERENCE, record,
                    "Knowledge base library: this " + record.title
                            + " is better than the one I held — " + reason
                            + " — so it is my reference now ("
                            + formatCount(record.triangles)
                            + " triangles, " + stampClause(record)
                            + "). The earlier one (" + formatCount(held.triangles)
                            + " triangles, " + heldStampClause(held)
                            + ") is marked superseded in the index — kept, not deleted.");
        }

        /** How the beaten record's own stamp reads inside a "better" line. */
        private static String heldStampClause(ModelRecord held) {
            if (GenerationProvenance.PROVENANCE_GEMINI.equals(held.provenance)) {
                return "shelved by Teach (Gemini) " + held.dateLine()
                        + ", never human-verified";
            }
            return "verified " + held.dateLine();
        }

        static CurationResult notBetter(ModelRecord held, String title, String reason) {
            return new CurationResult(Outcome.NOT_BETTER, held,
                    "Knowledge base library: I kept my stronger verified " + held.title
                            + " — " + reason + ". This build stays on the project "
                            + "shelf only.");
        }

        static CurationResult refused(String title, String reason) {
            return new CurationResult(Outcome.REFUSED, null,
                    "Knowledge base library: I didn't keep the " + title + " — "
                            + reason + ".");
        }

        static CurationResult failed(String title, String note) {
            return new CurationResult(Outcome.FAILED, null,
                    "Knowledge base library: the save-to-library step failed for the "
                            + title + " (" + note + ") — the build itself stands.");
        }
    }

    // --- paths ----------------------------------------------------------------------

    static File modelsDir(File workspaceRoot) {
        return new File(workspaceRoot, MODELS_DIR_NAME);
    }

    static File indexFile(File workspaceRoot) {
        return new File(modelsDir(workspaceRoot), INDEX_FILE_NAME);
    }

    /** Resolves an index-relative path ("<slug>/<slug>-<ms>.stl") to a file. */
    static File resolveFile(File workspaceRoot, String relativePath) {
        if (relativePath == null || relativePath.isEmpty()) return null;
        return new File(modelsDir(workspaceRoot), relativePath);
    }

    // --- the greenlight (the button's enablement rule) -------------------------------

    /**
     * GREENLIT, the button's rule: the build passed the self-check
     * promote gate (real SCAD, balanced braces, the stated size
     * matched) AND it has an STL whose own file facet-counts above
     * zero. A SCAD-only build is shelf-fine but not button-fine —
     * the library holds verified MODELS, and a model needs its
     * mesh. Deterministic, never throws.
     */
    static boolean isGreenlit(String scadText, float heightMm, float[] dims, File stlFile) {
        try {
            if (stlFile == null || !stlFile.isFile()) return false;
            if (!SelfCheck.gatePromote(scadText, heightMm, dims, stlFile).pass) return false;
            return SelfCheck.stlFacetCount(stlFile) > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // --- curation ---------------------------------------------------------------------

    /**
     * Her curation: judges a greenlit, Mar-saved build against the
     * verified reference she holds for its key and keeps the
     * better one — see the class doc for the exact better-rule.
     * The candidate's triangle count AND the held reference's are
     * both counted from the files at compare time. Runs the
     * promote gate first: a stub (or any gate failure) is REFUSED
     * before anything is written. NEVER throws.
     */
    static CurationResult curate(File workspaceRoot, String title, String kind,
                                 float heightMm, float widthScale, float[] dims,
                                 String dimensionSource, double measuredShare,
                                 String scadText, File stlSource, long timestampMs) {
        return curateInternal(workspaceRoot, title, kind, heightMm, widthScale,
                dims, dimensionSource, measuredShare, scadText, stlSource,
                timestampMs, GenerationProvenance.Stamp.marPress());
    }

    /**
     * The AUTONOMOUS road (v43): a build a brain generated, offered
     * to curation WITHOUT Mar's press. Only an EGM stamp may walk
     * it — Teach's generations are pre-trusted and run the same
     * gates (promote gate, facet gate, the better-rule) on their
     * own. An ELM or UNKNOWN stamp is REFUSED here, in words: local
     * work and unknown work enter only on Mar's press, through
     * {@link #curate}. NEVER throws.
     */
    static CurationResult curateGenerated(File workspaceRoot, String title, String kind,
                                          float heightMm, float widthScale, float[] dims,
                                          String dimensionSource, double measuredShare,
                                          String scadText, File stlSource, long timestampMs,
                                          GenerationProvenance.Stamp stamp) {
        String displayTitle = title == null || title.trim().isEmpty()
                ? "build" : title.trim();
        if (stamp == null || !stamp.autoCurates()) {
            return CurationResult.refused(displayTitle,
                    "it was not offered on Mar's press and it may not enter on its "
                            + "own — "
                            + (stamp == null
                                    ? GenerationProvenance.Stamp.marPress().pressPathReason()
                                    : stamp.pressPathReason()));
        }
        return curateInternal(workspaceRoot, title, kind, heightMm, widthScale,
                dims, dimensionSource, measuredShare, scadText, stlSource,
                timestampMs, stamp);
    }

    private static CurationResult curateInternal(File workspaceRoot, String title,
                                 String kind,
                                 float heightMm, float widthScale, float[] dims,
                                 String dimensionSource, double measuredShare,
                                 String scadText, File stlSource, long timestampMs,
                                 GenerationProvenance.Stamp stamp) {
        String displayTitle = title == null || title.trim().isEmpty()
                ? "build" : title.trim();
        try {
            if (workspaceRoot == null) {
                return CurationResult.failed(displayTitle, "no agent workspace");
            }
            if (stlSource == null || !stlSource.isFile()) {
                return CurationResult.refused(displayTitle,
                        "there is no STL file to keep — the library holds verified "
                                + "models, and a model needs its mesh");
            }
            SelfCheck.PromoteGate gate =
                    SelfCheck.gatePromote(scadText, heightMm, dims, stlSource);
            if (!gate.pass) {
                return CurationResult.refused(displayTitle,
                        "the self-check gate refuses it (" + gate.reason
                                + ") — only a greenlit build can be kept");
            }
            long facets = SelfCheck.stlFacetCount(stlSource);
            if (facets <= 0) {
                return CurationResult.refused(displayTitle,
                        "the STL holds no triangles to keep — a stub never enters "
                                + "the library");
            }
            String slug = ProjectShelf.slugify(displayTitle);
            String key = ReferenceDatabase.normalize(displayTitle);
            ModelRecord held = referenceRecord(list(workspaceRoot), key);
            if (held != null) {
                // The held reference's count is re-counted from ITS
                // file — the record's number is history, the file
                // is ground truth.
                File heldFile = resolveFile(workspaceRoot, held.stlPath);
                long heldFacets = heldFile == null ? -1 : SelfCheck.stlFacetCount(heldFile);
                ModelRecord heldCounted = held.copy();
                if (heldFacets >= 0) heldCounted.triangles = heldFacets;
                Comparison comparison = compare(facets, dims, heightMm, measuredShare,
                        heldCounted);
                if (comparison.verdict <= 0) {
                    return CurationResult.notBetter(heldCounted, displayTitle,
                            comparison.reason);
                }
                ModelRecord record = buildRecord(displayTitle, slug, key, kind, heightMm,
                        widthScale, dims, dimensionSource, measuredShare, facets,
                        scadText, timestampMs, stamp);
                writeModelFiles(workspaceRoot, record, scadText, stlSource);
                appendLine(workspaceRoot, record.toJson());
                ModelRecord superseded = held.copy();
                superseded.status = STATUS_SUPERSEDED;
                superseded.supersededAtMs = timestampMs;
                appendLine(workspaceRoot, superseded.toJson());
                return CurationResult.better(record, heldCounted, comparison.reason);
            }
            ModelRecord record = buildRecord(displayTitle, slug, key, kind, heightMm,
                    widthScale, dims, dimensionSource, measuredShare, facets,
                    scadText, timestampMs, stamp);
            writeModelFiles(workspaceRoot, record, scadText, stlSource);
            appendLine(workspaceRoot, record.toJson());
            return CurationResult.newReference(record);
        } catch (Throwable error) {
            String message = error.getMessage();
            return CurationResult.failed(displayTitle,
                    message == null || message.isEmpty()
                            ? error.getClass().getSimpleName() : message);
        }
    }

    private static ModelRecord buildRecord(String title, String slug, String key,
                                           String kind, float heightMm, float widthScale,
                                           float[] dims, String dimensionSource,
                                           double measuredShare, long facets,
                                           String scadText, long timestampMs,
                                           GenerationProvenance.Stamp stamp) {
        ModelRecord record = new ModelRecord();
        record.key = key;
        record.slug = slug;
        record.title = title;
        record.kind = kind == null ? "" : kind;
        record.heightMm = heightMm;
        record.widthScale = widthScale;
        record.dims = dims != null && dims.length == 3 ? dims.clone() : null;
        record.dimensionSource = dimensionSource == null ? "" : dimensionSource;
        record.measuredShare = measuredShare;
        record.triangles = facets;
        record.stlPath = slug + "/" + slug + "-" + timestampMs + ".stl";
        record.scadPath = scadText == null || scadText.trim().isEmpty()
                ? null : slug + "/" + slug + "-" + timestampMs + ".scad";
        record.humanVerified = stamp.humanVerified;
        record.verifiedBy = stamp.verifiedBy;
        record.provenance = stamp.provenance;
        record.generatedBy = stamp.generatedBy;
        record.verifiedAtMs = timestampMs;
        record.verifiedDate = dateString(timestampMs);
        record.status = STATUS_REFERENCE;
        return record;
    }

    /** Writes the kept build's files (STL always, SCAD when produced). */
    private static void writeModelFiles(File workspaceRoot, ModelRecord record,
                                        String scadText, File stlSource) throws Exception {
        File stlFile = resolveFile(workspaceRoot, record.stlPath);
        copyFile(stlSource, stlFile);
        if (record.scadPath != null) {
            writeText(resolveFile(workspaceRoot, record.scadPath), scadText);
        }
    }

    /** One append-mode write of one JSON line, after the files exist. */
    private static void appendLine(File workspaceRoot, JSONObject json) throws Exception {
        File index = indexFile(workspaceRoot);
        File parent = index.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(index, true)) {
            out.write((json.toString() + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    // --- the better-rule ----------------------------------------------------------------

    /** A comparison's verdict (+1 candidate, −1 held, 0 tie) and its reason. */
    private static final class Comparison {
        final int verdict;
        final String reason;

        Comparison(int verdict, String reason) {
            this.verdict = verdict;
            this.reason = reason;
        }
    }

    /**
     * The better-rule, lexicographic (see the class doc): measured
     * share (both known) → dimension match → triangle count. The
     * first differing leg decides; a full tie keeps the incumbent.
     */
    private static Comparison compare(long candidateFacets, float[] candidateDims,
                                      float candidateHeightMm, double candidateMeasured,
                                      ModelRecord held) {
        if (candidateMeasured >= 0.0 && held.measuredShare >= 0.0
                && candidateMeasured != held.measuredShare) {
            boolean candidateWins = candidateMeasured > held.measuredShare;
            return new Comparison(candidateWins ? 1 : -1,
                    "measured share " + percent(candidateMeasured)
                            + " against the held " + percent(held.measuredShare)
                            + " — being measured beats being inferred");
        }
        boolean candidateMatch = dimsMatch(candidateDims, candidateHeightMm);
        boolean heldMatch = dimsMatch(held.dims, held.heightMm);
        if (candidateMatch != heldMatch) {
            return candidateMatch
                    ? new Comparison(1, "its recorded size matches the size that was "
                            + "asked (" + Math.round(candidateHeightMm)
                            + " mm tall); the held one's does not")
                    : new Comparison(-1, "the held one's recorded size matches the size "
                            + "that was asked (" + Math.round(held.heightMm)
                            + " mm tall); this build's does not");
        }
        if (candidateFacets != held.triangles) {
            boolean candidateWins = candidateFacets > held.triangles;
            return new Comparison(candidateWins ? 1 : -1,
                    formatCount(candidateFacets) + " triangles against the held "
                            + formatCount(held.triangles)
                            + ", counted from the files");
        }
        return new Comparison(0, "it ties the held reference on every stated measure ("
                + formatCount(candidateFacets)
                + " triangles each) — a tie keeps the reference already held");
    }

    /**
     * Dimension match: the recorded size matches the size that was
     * asked — dims present, all positive, and the recorded height
     * within max(1 mm, 5% of the stated height) of the stated one.
     */
    static boolean dimsMatch(float[] dims, float heightMm) {
        if (dims == null || dims.length != 3 || heightMm <= 0f) return false;
        if (dims[0] <= 0f || dims[1] <= 0f || dims[2] <= 0f) return false;
        double tolerance = Math.max(1.0, 0.05 * heightMm);
        return Math.abs(dims[0] - heightMm) <= tolerance;
    }

    // --- reading the library --------------------------------------------------------------

    /**
     * Every kept build, folded: the index is an append-only
     * history, and the latest line for a build (key + verifiedAt)
     * is that build's current state — a supersede line flips its
     * build's state without erasing anything. Never throws.
     */
    static List<ModelRecord> list(File workspaceRoot) {
        List<ModelRecord> records = new ArrayList<>();
        if (workspaceRoot == null) return records;
        File index = indexFile(workspaceRoot);
        if (!index.isFile()) return records;
        Map<String, ModelRecord> byBuild = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(index), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                try {
                    ModelRecord record = ModelRecord.fromJson(new JSONObject(line));
                    if (record != null) {
                        byBuild.put(record.key + "#" + record.verifiedAtMs, record);
                    }
                } catch (Exception ignored) {
                    // A malformed line never hides the rest of the library.
                }
            }
        } catch (Throwable ignored) {
            // An unreadable index reads as an empty library, stated by callers.
        }
        records.addAll(byBuild.values());
        return records;
    }

    /** The current verified reference for a key, or null when none is held. */
    static ModelRecord referenceRecord(List<ModelRecord> records, String key) {
        if (records == null || key == null) return null;
        ModelRecord best = null;
        for (ModelRecord record : records) {
            if (!record.key.equals(key)) continue;
            if (!STATUS_REFERENCE.equals(record.status)) continue;
            if (best == null || record.verifiedAtMs >= best.verifiedAtMs) best = record;
        }
        return best;
    }

    /**
     * The verified reference a spoken/written word points at, or
     * null. Deterministic, like the shelf's matcher: an exact key
     * match beats a title match, which beats a containment match;
     * ties go to the newest verification.
     */
    static ModelRecord referenceFor(File workspaceRoot, String word) {
        if (word == null) return null;
        String wanted = ReferenceDatabase.normalize(word);
        if (wanted.isEmpty()) return null;
        List<ModelRecord> records = list(workspaceRoot);
        ModelRecord best = null;
        int bestScore = 0;
        for (ModelRecord record : records) {
            if (!STATUS_REFERENCE.equals(record.status)) continue;
            int score = matchScore(record, wanted);
            if (score > 0 && (best == null || score > bestScore
                    || (score == bestScore && record.verifiedAtMs >= best.verifiedAtMs))) {
                best = record;
                bestScore = score;
            }
        }
        return best;
    }

    private static int matchScore(ModelRecord record, String wanted) {
        String title = ReferenceDatabase.normalize(record.title);
        if (record.key.equals(wanted) || title.equals(wanted)) return 100;
        if (!title.isEmpty() && (title.contains(wanted) || wanted.contains(title))) return 50;
        return 0;
    }

    /** How many verified references she currently holds (one per key). */
    static int verifiedModelCount(File workspaceRoot) {
        List<ModelRecord> records = list(workspaceRoot);
        Map<String, Boolean> keys = new LinkedHashMap<>();
        for (ModelRecord record : records) {
            if (STATUS_REFERENCE.equals(record.status)) keys.put(record.key, Boolean.TRUE);
        }
        return keys.size();
    }

    // --- her spoken lines -------------------------------------------------------------------

    /** How many references she holds that carry MAR's verification (one per key). */
    static int marVerifiedModelCount(File workspaceRoot) {
        return referenceCountByProvenance(workspaceRoot,
                GenerationProvenance.PROVENANCE_MAR, true);
    }

    /** How many references she holds that Teach (Gemini) shelved (one per key). */
    static int geminiModelCount(File workspaceRoot) {
        return referenceCountByProvenance(workspaceRoot,
                GenerationProvenance.PROVENANCE_GEMINI, false);
    }

    private static int referenceCountByProvenance(File workspaceRoot, String provenance,
                                                  boolean legacyCounts) {
        List<ModelRecord> records = list(workspaceRoot);
        Map<String, Boolean> keys = new LinkedHashMap<>();
        for (ModelRecord record : records) {
            if (!STATUS_REFERENCE.equals(record.status)) continue;
            boolean match = provenance.equals(record.provenance)
                    || (legacyCounts && record.humanVerified
                            && (record.provenance == null || record.provenance.isEmpty()));
            if (match) keys.put(record.key, Boolean.TRUE);
        }
        return keys.size();
    }

    /** The citation a "what is a X" answer may carry — labeled by its provenance. */
    static String citationLine(ModelRecord record) {
        if (record == null) return "";
        if (GenerationProvenance.PROVENANCE_GEMINI.equals(record.provenance)) {
            return "I hold a " + record.key + " that Teach (Gemini) generated and "
                    + "shelved — " + formatCount(record.triangles)
                    + " triangles, saved on " + record.dateLine()
                    + ". It is pre-trusted, not human-verified.";
        }
        return "I hold a verified " + record.key + " — " + formatCount(record.triangles)
                + " triangles, verified by Mar on " + record.dateLine() + ".";
    }

    /** The verified-models sentence of the library status answer. */
    static String statusSentence(File workspaceRoot) {
        int marCount = marVerifiedModelCount(workspaceRoot);
        int geminiCount = geminiModelCount(workspaceRoot);
        if (marCount == 0 && geminiCount == 0) {
            return "My knowledge base library holds no verified models yet — when a "
                    + "build passes my self-check gates, Mar can greenlight it with "
                    + "the Save to Library button and I keep it as a verified reference.";
        }
        StringBuilder out = new StringBuilder("Separately, my knowledge base library holds ");
        if (marCount > 0) {
            out.append(marCount).append(" verified ")
                    .append(marCount == 1 ? "model" : "models")
                    .append(" — builds that passed my self-check gates and were greenlit by ")
                    .append("Mar, human-verified and stamped with his name and the date.");
        }
        if (geminiCount > 0) {
            if (marCount > 0) out.append(" ");
            out.append("Teach (Gemini) has also shelved ").append(geminiCount)
                    .append(geminiCount == 1 ? " model" : " models")
                    .append(" of her own generation — pre-trusted under the "
                            + "apprenticeship, stamped provenance gemini, never "
                            + "human-verified.");
        }
        out.append(" Ask 'what is a ...' about one and I'll cite the model I hold.");
        return out.toString();
    }

    // --- small helpers (the codebase's idiom) -------------------------------------------------

    static String formatCount(long count) {
        return String.format(Locale.US, "%,d", count);
    }

    private static String percent(double share) {
        return Math.round(share * 100.0) + "%";
    }

    private static String dateString(long timestampMs) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(timestampMs));
    }

    private static void writeText(File file, String content) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void copyFile(File source, File target) throws Exception {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
        }
    }
}
