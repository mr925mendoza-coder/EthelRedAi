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
import java.util.List;
import java.util.Locale;

/**
 * The PROJECT SHELF (v12.14): the sandbox-to-project artifact
 * pipeline. Until now a finished build lived only in the shared
 * sandbox files (one fixed scad/stl pair, overwritten by the next
 * job) and in the chat transcript — build a rocket, then a lamp,
 * and the rocket was GONE. Now every successful render completion
 * PROMOTES its finalized artifacts onto a shelf she keeps:
 *
 *   <agent workspace>/projects/<slug-of-title>/<slug>.scad
 *   <agent workspace>/projects/<slug-of-title>/<slug>.stl  (when the
 *                                                          sandbox
 *                                                          produced
 *                                                          one)
 *   <agent workspace>/projects/index.jsonl                 (one JSON
 *     line per promotion: name, kind, title/prompt, params, paths,
 *     timestamp)
 *
 * and two deterministic commands read the shelf back:
 * "my projects" lists it; "reload my <name>" loads a shelved build's
 * SCAD through the existing viewer path — no new build, no network.
 *
 * CONTAINMENT (the v12.13 rule): promotion runs AFTER the job's
 * completion message is posted, and {@link #promote} NEVER throws —
 * a promotion failure is a stated log line and the delivered build
 * stands untouched. The shelf is bookkeeping, never a gate.
 *
 * SCRATCH CLEANUP — scoped, honestly: the sandbox is ONE shared
 * directory with fixed file names (SandboxStudio: sandbox_model.scad
 * / sandbox_model.stl), with NO per-job isolation — the files a job
 * "created" are the same files every job uses, and the port flow
 * reads them after the job ends. Deleting them after promotion
 * would break the sandbox's own contract, so promotion deletes
 * NOTHING. Cleanup of shared scratch is deferred rather than
 * unsafe; the sheet says so plainly.
 *
 * Storage idiom matches the app: files + a JSON-lines index in her
 * agent workspace, no database engine. Pure Java + org.json (the
 * codebase's JSON idiom): JVM-unit-testable.
 *
 * v12.15: the app promotes through {@link #promoteChecked} — the
 * self-check gate ({@link SelfCheck}) wrapped around this writer,
 * with per-job staging in sandbox_work/ (see its doc). The file
 * shapes kept here are defined in docs/FLAT_FILE_SCHEMA.md.
 */
final class ProjectShelf {

    static final String PROJECTS_DIR_NAME = "projects";
    static final String INDEX_FILE_NAME = "index.jsonl";
    /** v12.15: per-job staging scratch for gated promotions. */
    static final String SCRATCH_DIR_NAME = "sandbox_work";

    private ProjectShelf() { }

    /** One shelved build, as recorded in the index. */
    static final class ProjectRecord {
        /** Slug of the title — the project's directory and file stem. */
        String name = "";
        /** Which builder made it: primitive / composite / archetype. */
        String kind = "";
        /** Display title of the thing, e.g. "Rocket". */
        String title = "";
        /** The instruction that started the build. */
        String prompt = "";
        float heightMm = 0f;
        float widthScale = 1f;
        /** {height, width, depth} in mm, or null when not recorded. */
        float[] dims;
        /** Path of the shelved SCAD, relative to the projects dir. */
        String scadPath;
        /** Path of the shelved STL, relative to the projects dir, or null. */
        String stlPath;
        long timestampMs = 0L;

        JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("name", name);
            json.put("kind", kind);
            json.put("title", title);
            json.put("prompt", prompt);
            json.put("heightMm", heightMm);
            json.put("widthScale", widthScale);
            if (dims != null && dims.length == 3) {
                JSONArray array = new JSONArray();
                array.put(dims[0]);
                array.put(dims[1]);
                array.put(dims[2]);
                json.put("dims", array);
            }
            json.put("scadPath", scadPath == null ? JSONObject.NULL : scadPath);
            json.put("stlPath", stlPath == null ? JSONObject.NULL : stlPath);
            json.put("timestamp", timestampMs);
            return json;
        }

        static ProjectRecord fromJson(JSONObject json) {
            if (json == null) return null;
            ProjectRecord record = new ProjectRecord();
            record.name = json.optString("name", "");
            record.kind = json.optString("kind", "");
            record.title = json.optString("title", "");
            record.prompt = json.optString("prompt", "");
            record.heightMm = (float) json.optDouble("heightMm", 0.0);
            record.widthScale = (float) json.optDouble("widthScale", 1.0);
            JSONArray array = json.optJSONArray("dims");
            if (array != null && array.length() == 3) {
                record.dims = new float[]{
                        (float) array.optDouble(0), (float) array.optDouble(1),
                        (float) array.optDouble(2)};
            }
            record.scadPath = json.isNull("scadPath") ? null : json.optString("scadPath", null);
            record.stlPath = json.isNull("stlPath") ? null : json.optString("stlPath", null);
            record.timestampMs = json.optLong("timestamp", 0L);
            if (record.name.isEmpty() || record.scadPath == null) return null;
            return record;
        }

        /** "2026-12-06 14:32" in her local time — for her reports. */
        String savedDateLine() {
            if (timestampMs <= 0L) return "an unrecorded date";
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .format(new Date(timestampMs));
        }

        /** "120 x 80 x 80 mm (H x W x D)" when dims were recorded. */
        String dimsLine() {
            if (dims == null) {
                return String.format(Locale.US, "%.0f mm tall", heightMm);
            }
            return String.format(Locale.US, "%.0f x %.0f x %.0f mm (H x W x D)",
                    dims[0], dims[1], dims[2]);
        }
    }

    /** The outcome of a promotion. Never an exception. */
    static final class PromotionResult {
        final boolean ok;
        /** The record written to the index, or null on failure. */
        final ProjectRecord record;
        /** Plain-language failure note, or null on success. */
        final String failureNote;

        private PromotionResult(boolean ok, ProjectRecord record, String failureNote) {
            this.ok = ok;
            this.record = record;
            this.failureNote = failureNote;
        }

        static PromotionResult ok(ProjectRecord record) {
            return new PromotionResult(true, record, null);
        }

        static PromotionResult failed(String note) {
            return new PromotionResult(false, null, note);
        }
    }

    // --- paths ------------------------------------------------------------------

    static File projectsDir(File workspaceRoot) {
        return new File(workspaceRoot, PROJECTS_DIR_NAME);
    }

    static File indexFile(File workspaceRoot) {
        return new File(projectsDir(workspaceRoot), INDEX_FILE_NAME);
    }

    /** Resolves an index-relative path ("<slug>/<slug>.scad") to a file. */
    static File resolveFile(File workspaceRoot, String relativePath) {
        if (relativePath == null || relativePath.isEmpty()) return null;
        return new File(projectsDir(workspaceRoot), relativePath);
    }

    /** "Rocket Ship!" -> "rocket-ship"; never empty ("build"). */
    static String slugify(String title) {
        if (title == null) return "build";
        String slug = title.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isEmpty() ? "build" : slug;
    }

    // --- promotion ----------------------------------------------------------------

    /**
     * Promotes a finished build onto the shelf: writes the final
     * SCAD into projects/<slug>/, copies the sandbox STL beside it
     * when one exists, and appends one line to the index. Runs after
     * the job's completion has been delivered; NEVER throws — any
     * failure (blocked directory, unwritable file, a vanished STL)
     * comes back as a stated PromotionResult and the job that called
     * it is unaffected.
     *
     * Note on identity: the slug is the project's name. Rebuilding
     * the same thing re-shelves it — the SCAD/STL are overwritten
     * with the newest build and a NEW index line is appended (the
     * index is a history; "reload" picks the newest match).
     */
    static PromotionResult promote(File workspaceRoot, String title, String kind,
                                   String prompt, float heightMm, float widthScale,
                                   float[] dims, String scadText, File stlSource,
                                   long timestampMs) {
        try {
            if (workspaceRoot == null) return PromotionResult.failed("no agent workspace");
            if (scadText == null || scadText.trim().isEmpty()) {
                return PromotionResult.failed("no SCAD to shelve");
            }
            String slug = slugify(title);
            File dir = new File(projectsDir(workspaceRoot), slug);
            if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) {
                return PromotionResult.failed("could not create the project folder "
                        + dir.getPath());
            }
            if (!dir.isDirectory()) {
                return PromotionResult.failed("the project path " + dir.getPath()
                        + " is not a folder");
            }
            ProjectRecord record = new ProjectRecord();
            record.name = slug;
            record.kind = kind == null ? "" : kind;
            record.title = title == null || title.trim().isEmpty() ? slug : title.trim();
            record.prompt = prompt == null ? "" : prompt;
            record.heightMm = heightMm;
            record.widthScale = widthScale;
            record.dims = dims != null && dims.length == 3 ? dims.clone() : null;
            record.timestampMs = timestampMs;
            File scadFile = new File(dir, slug + ".scad");
            writeText(scadFile, scadText);
            record.scadPath = slug + "/" + slug + ".scad";
            if (stlSource != null && stlSource.isFile()) {
                File stlFile = new File(dir, slug + ".stl");
                copyFile(stlSource, stlFile);
                record.stlPath = slug + "/" + slug + ".stl";
            }
            File index = indexFile(workspaceRoot);
            try (FileOutputStream out = new FileOutputStream(index, true)) {
                out.write((record.toJson().toString() + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
            return PromotionResult.ok(record);
        } catch (Throwable error) {
            String message = error.getMessage();
            return PromotionResult.failed("the promotion failed: "
                    + (message == null || message.isEmpty()
                            ? error.getClass().getSimpleName() : message));
        }
    }

    // --- gated promotion (v12.15): staging + the self-check gate -------------------

    /**
     * The job's own staging directory for one gated promotion:
     * {@code <workspace>/sandbox_work/<slug>-<timestampMs>/}. Each
     * job stages in ITS OWN subdir — the fusion of Teach's
     * clean-promotion rule with this line's never-delete-shared
     * rule: after a SUCCESSFUL promotion the job's own subdir (and
     * only that subdir) is cleared; the shared fixed-name sandbox
     * files the render flows own (ethelred_sandbox/sandbox_model.*)
     * are never staged over, never cleared, never deleted.
     */
    static File scratchJobDir(File workspaceRoot, String title, long timestampMs) {
        return new File(new File(workspaceRoot, SCRATCH_DIR_NAME),
                slugify(title) + "-" + timestampMs);
    }

    /**
     * The gated promotion — the ONLY path the app promotes through
     * (v12.15). The finished build's artifacts are first staged
     * into the job's own sandbox_work subdir, {@link SelfCheck}'s
     * promote gate judges the staged artifacts, and only a pass
     * reaches {@link #promote} (the copy + index write above,
     * unchanged). On a gate fail she retries ONCE — the artifacts
     * are re-staged fresh from the live sandbox outputs and judged
     * again (Mar's bounded auto-retry: a still-growing STL can
     * pass the second read). Still failing: no copy, no index
     * line, and the result states the gate's reason — plus the
     * staged copy is KEPT in its sandbox_work subdir, named in the
     * note, so the failure can be looked at. The build that
     * produced the artifacts is never affected either way: this
     * method, like promote(), NEVER throws.
     *
     * Placement, stated plainly: the gate wraps the writer rather
     * than living inside it, because promote()'s writer contract
     * is pinned by the shelf's own tests (which shelve placeholder
     * SCAD through the low-level writer). Every production call
     * goes through this gate — nothing reaches the shelf in the
     * app except past the checklist.
     */
    static PromotionResult promoteChecked(File workspaceRoot, String title, String kind,
                                          String prompt, float heightMm, float widthScale,
                                          float[] dims, String scadText, File stlSource,
                                          long timestampMs) {
        try {
            if (workspaceRoot == null) return PromotionResult.failed("no agent workspace");
            if (scadText == null || scadText.trim().isEmpty()) {
                return PromotionResult.failed("no SCAD to shelve");
            }
            String slug = slugify(title);
            File jobDir = scratchJobDir(workspaceRoot, title, timestampMs);
            SelfCheck.PromoteGate gate = null;
            for (int attempt = 1; attempt <= 2; attempt++) {
                // Stage fresh copies of the job's artifacts into
                // its own scratch subdir (re-staged on the retry,
                // so the gate always judges the newest read of the
                // sandbox outputs).
                deleteRecursively(jobDir);
                if (!jobDir.mkdirs() && !jobDir.isDirectory()) {
                    return PromotionResult.failed("could not create the staging folder "
                            + jobDir.getPath());
                }
                writeText(new File(jobDir, slug + ".scad"), scadText);
                File stagedStl = null;
                if (stlSource != null && stlSource.isFile()) {
                    stagedStl = new File(jobDir, slug + ".stl");
                    copyFile(stlSource, stagedStl);
                }
                gate = SelfCheck.gatePromote(scadText, heightMm, dims, stagedStl);
                if (gate.pass) {
                    PromotionResult result = promote(workspaceRoot, title, kind, prompt,
                            heightMm, widthScale, dims, scadText, stlSource, timestampMs);
                    if (result.ok) {
                        // Clean promotion: the job's OWN scratch
                        // subdir — and only that subdir — is
                        // cleared now that the shelf holds the
                        // build. The shared sandbox files are not
                        // in it and are never touched.
                        deleteRecursively(jobDir);
                    }
                    return result;
                }
            }
            return PromotionResult.failed("the self-check kept this off the shelf: "
                    + (gate == null ? "the gate did not run" : gate.reason)
                    + " (the staged copy is kept at " + SCRATCH_DIR_NAME + "/"
                    + jobDir.getName() + "/ for a look)");
        } catch (Throwable error) {
            String message = error.getMessage();
            return PromotionResult.failed("the gated promotion failed: "
                    + (message == null || message.isEmpty()
                            ? error.getClass().getSimpleName() : message));
        }
    }

    /**
     * Deletes a directory tree — called ONLY on a job's own
     * sandbox_work staging subdir (guarded by its parent's name),
     * never on the shared sandbox or the shelf.
     */
    private static void deleteRecursively(File dir) {
        if (dir == null || !dir.exists()) return;
        File parent = dir.getParentFile();
        if (parent == null || !SCRATCH_DIR_NAME.equals(parent.getName())) return;
        deleteTree(dir);
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        file.delete();
    }

    // --- reading the shelf ---------------------------------------------------------

    /** Every shelved build, oldest first (index order). Never throws. */
    static List<ProjectRecord> list(File workspaceRoot) {
        List<ProjectRecord> records = new ArrayList<>();
        if (workspaceRoot == null) return records;
        File index = indexFile(workspaceRoot);
        if (!index.isFile()) return records;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(index), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                try {
                    ProjectRecord record = ProjectRecord.fromJson(new JSONObject(line));
                    if (record != null) records.add(record);
                } catch (Exception ignored) {
                    // A malformed line never hides the rest of the shelf.
                }
            }
        } catch (Throwable ignored) {
            // An unreadable index reads as an empty shelf, stated by callers.
        }
        return records;
    }

    /** The "my projects" answer: the whole shelf, newest first. */
    static String listAnswer(List<ProjectRecord> records) {
        if (records == null || records.isEmpty()) {
            return "My project shelf is empty — no finished build has been promoted yet. "
                    + "Ask me to build something (a shape, a composite, or a reference "
                    + "build) and the finished build lands on the shelf automatically.";
        }
        StringBuilder out = new StringBuilder();
        out.append("My project shelf — ").append(records.size())
                .append(records.size() == 1 ? " build" : " builds")
                .append(", newest first:\n");
        for (int i = records.size() - 1; i >= 0; i--) {
            ProjectRecord record = records.get(i);
            out.append("• ").append(record.title)
                    .append(" (").append(record.kind.isEmpty() ? "build" : record.kind)
                    .append(") — ").append(record.dimsLine())
                    .append(", saved ").append(record.savedDateLine()).append(".\n");
        }
        out.append("Say 'reload my <name>' and I'll bring one back into the editor "
                + "and viewer — no new build, no network.");
        return out.toString();
    }

    /** Just the titles, for her no-match honesty ("On the shelf: ..."). */
    static String shelfNamesLine(List<ProjectRecord> records) {
        if (records == null || records.isEmpty()) return "my shelf is empty";
        StringBuilder out = new StringBuilder("on my shelf: ");
        boolean first = true;
        for (int i = records.size() - 1; i >= 0; i--) {
            if (!first) out.append(", ");
            out.append(records.get(i).title);
            first = false;
        }
        return out.toString();
    }

    /**
     * The best shelf match for a spoken name, or null. Scoring is
     * deterministic: an exact title/slug match beats a title that
     * contains the query, which beats shared words; ties go to the
     * NEWEST record (rebuilding a thing re-shelves it, and "reload
     * my rocket" means the latest rocket).
     */
    static ProjectRecord findMatch(List<ProjectRecord> records, String query) {
        if (records == null || query == null) return null;
        String wanted = ReferenceDatabase.normalize(query);
        if (wanted.isEmpty()) return null;
        ProjectRecord best = null;
        int bestScore = 0;
        for (ProjectRecord record : records) {
            int score = matchScore(record, wanted);
            if (score > 0 && score >= bestScore) {
                best = record;
                bestScore = score;
            }
        }
        return best;
    }

    private static int matchScore(ProjectRecord record, String wanted) {
        String title = ReferenceDatabase.normalize(record.title);
        String slug = ReferenceDatabase.normalize(record.name.replace('-', ' '));
        if (title.equals(wanted) || slug.equals(wanted)) return 100;
        int score = 0;
        if (title.contains(wanted) || slug.contains(wanted)) score = 60;
        String[] wantedWords = wanted.split(" ");
        String[] titleWords = (title + " " + slug).split(" ");
        int shared = 0;
        for (String w : wantedWords) {
            if (w.isEmpty()) continue;
            for (String t : titleWords) {
                if (t.equals(w)) { shared++; break; }
            }
        }
        if (wantedWords.length > 0 && shared == wantedWords.length) {
            score = Math.max(score, 50);
        } else if (shared > 0) {
            score = Math.max(score, 10 * shared);
        }
        return score;
    }

    // --- file helpers (same idiom as SandboxStudio) --------------------------------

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
