package com.aztlan.antigravity.data.backup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The memory bundle (EthelRedAi v44): ONE zip that carries the
 * Shadow's whole distilled book — Mar's law (2026-12-06): the
 * flat-file books ARE the model; losing the phone must never mean
 * retraining from zero.
 *
 * THE BOOK SET (what the bundle packs — gate-approved books and
 * artifacts only, from the Shadow's workspace root):
 *   learned_library.tsv            — the learned book (incl. Teach)
 *   run_recipes.jsonl              — the work van's logbook (v44)
 *   flight_logbook.jsonl           — the pilot's logbook (v46)
 *   council_sandbox.jsonl          — the big sandbox (v47)
 *   library_models/index.jsonl     — the verified-models index
 *   library_models/<slug>/...      — the curated models (.stl/.scad)
 *   projects/index.jsonl           — the project shelf index
 *   projects/<slug>/...            — the shelved builds (.stl/.scad)
 * SCRATCH IS EXCLUDED by construction: sandbox_work/ (per-job
 * staging), the OpenSCAD runtime extraction, renders and every
 * other workspace neighbour are NOT in the set — the packer walks
 * only the paths above.
 *
 * THE MANIFEST: the zip's first entry is MANIFEST.json — every
 * packed entry with its size and SHA-256, plus the book counts
 * (learned rows, recipes, model records, shelf records). A restore
 * verifies every entry against the manifest before a single byte
 * lands in the book.
 *
 * ATOMICITY: the packer writes <name>.tmp and renames over the
 * target, so an upload never reads a half-written bundle and a
 * crash mid-pack leaves the last good bundle standing.
 *
 * THE RESTORE LAW: restore lands ONLY into an EMPTY book
 * ({@link #isBookEmpty}). A non-empty book is refused in words —
 * never silently overwritten, never merged. The round-trip law:
 * unzipping a bundle into an empty book reproduces the packed
 * files byte-for-byte (the bench pins it).
 *
 * Pure file work (java.util.zip + org.json) — no Android — so the
 * bench drives it whole. The Android wrappers (the :shadow doll
 * packs it; the main process's workers ship the file) are thin.
 */
public final class MemoryBundle {

    /** The bundle's file name, wherever it lives. */
    public static final String BUNDLE_FILE_NAME = "ethel_memory_bundle.zip";

    /** The manifest entry name inside the zip. */
    public static final String MANIFEST_NAME = "MANIFEST.json";

    /** The bundle's folder under the app's files dir (shared by all her processes). */
    public static final String BUNDLE_DIR_NAME = "backup";

    /** The book set: workspace-relative paths the packer may pack. */
    public static final String LEARNED_FILE = "learned_library.tsv";
    public static final String RECIPES_FILE = "run_recipes.jsonl";
    /** v46: the pilot's flight logbook (FlightLogbook) — part of the book, so it rides the bundle. */
    public static final String LOGBOOK_FILE = "flight_logbook.jsonl";
    /** v47: the council's big sandbox (CouncilSandbox) — deliberation is book too, so it rides the bundle. */
    public static final String SANDBOX_FILE = "council_sandbox.jsonl";
    public static final String MODELS_DIR = "library_models";
    public static final String PROJECTS_DIR = "projects";

    /** Workspace directories that are scratch, never book. */
    public static final String SCRATCH_DIR = "sandbox_work";

    private MemoryBundle() {}

    /** The shared bundle file: filesDir/backup/ethel_memory_bundle.zip. */
    public static File bundleFile(File filesDir) {
        return new File(new File(filesDir, BUNDLE_DIR_NAME), BUNDLE_FILE_NAME);
    }

    // --- the book set -----------------------------------------------------

    /**
     * Every workspace-relative file path in the book set that
     * exists under {@code workspaceRoot}, sorted for a stable
     * bundle. Scratch and non-book neighbours never appear.
     */
    public static List<String> bookPaths(File workspaceRoot) {
        List<String> out = new ArrayList<>();
        if (workspaceRoot == null || !workspaceRoot.isDirectory()) return out;
        addIfFile(out, workspaceRoot, LEARNED_FILE);
        addIfFile(out, workspaceRoot, RECIPES_FILE);
        addIfFile(out, workspaceRoot, LOGBOOK_FILE);
        addIfFile(out, workspaceRoot, SANDBOX_FILE);
        addTree(out, workspaceRoot, MODELS_DIR);
        addTree(out, workspaceRoot, PROJECTS_DIR);
        out.sort(String::compareTo);
        return out;
    }

    private static void addIfFile(List<String> out, File root, String relative) {
        if (new File(root, relative).isFile()) out.add(relative);
    }

    private static void addTree(List<String> out, File root, String dirName) {
        File dir = new File(root, dirName);
        if (!dir.isDirectory()) return;
        List<File> stack = new ArrayList<>();
        stack.add(dir);
        while (!stack.isEmpty()) {
            File current = stack.remove(stack.size() - 1);
            File[] children = current.listFiles();
            if (children == null) continue;
            for (File child : children) {
                if (child.isDirectory()) {
                    stack.add(child);
                } else if (child.isFile()) {
                    out.add(relativeTo(root, child));
                }
            }
        }
    }

    private static String relativeTo(File root, File file) {
        String rootPath = root.getAbsolutePath();
        String path = file.getAbsolutePath();
        String relative = path.startsWith(rootPath)
                ? path.substring(rootPath.length()) : path;
        return relative.replace(File.separatorChar, '/').replaceFirst("^/", "");
    }

    /**
     * The restore law's test: the book is EMPTY when none of the
     * book set's files exist (or the workspace does not exist).
     */
    public static boolean isBookEmpty(File workspaceRoot) {
        return bookPaths(workspaceRoot).isEmpty();
    }

    /** Counts over the book files, for the manifest and status lines. */
    public static final class Counts {
        public int learnedRows;
        public int recipes;
        public int logbookEntries;
        public int sandboxEntries;
        public int modelRecords;
        public int shelfRecords;
        public int files;

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("learnedRows", learnedRows);
                json.put("recipes", recipes);
                json.put("logbookEntries", logbookEntries);
                json.put("sandboxEntries", sandboxEntries);
                json.put("modelRecords", modelRecords);
                json.put("shelfRecords", shelfRecords);
                json.put("files", files);
            } catch (Throwable ignored) {}
            return json;
        }

        public static Counts fromJson(JSONObject json) {
            Counts counts = new Counts();
            if (json == null) return counts;
            counts.learnedRows = json.optInt("learnedRows", 0);
            counts.recipes = json.optInt("recipes", 0);
            counts.logbookEntries = json.optInt("logbookEntries", 0);
            counts.sandboxEntries = json.optInt("sandboxEntries", 0);
            counts.modelRecords = json.optInt("modelRecords", 0);
            counts.shelfRecords = json.optInt("shelfRecords", 0);
            counts.files = json.optInt("files", 0);
            return counts;
        }

        public String describe() {
            return learnedRows + " learned rows, " + recipes + " run recipes, "
                    + logbookEntries + " logbook entries, "
                    + sandboxEntries + " sandbox entries, "
                    + modelRecords + " verified models, " + shelfRecords
                    + " shelved builds (" + files + " files)";
        }
    }

    /** Counts the book under a workspace root (line counts over the flat books). */
    public static Counts countBook(File workspaceRoot) {
        Counts counts = new Counts();
        List<String> paths = bookPaths(workspaceRoot);
        counts.files = paths.size();
        counts.learnedRows = countLines(new File(workspaceRoot, LEARNED_FILE));
        counts.recipes = countLines(new File(workspaceRoot, RECIPES_FILE));
        counts.logbookEntries = countLines(new File(workspaceRoot, LOGBOOK_FILE));
        counts.sandboxEntries = countLines(new File(workspaceRoot, SANDBOX_FILE));
        counts.modelRecords = countLines(new File(workspaceRoot,
                MODELS_DIR + "/" + "index.jsonl"));
        counts.shelfRecords = countLines(new File(workspaceRoot,
                PROJECTS_DIR + "/" + "index.jsonl"));
        return counts;
    }

    private static int countLines(File file) {
        if (file == null || !file.isFile()) return 0;
        int count = 0;
        try (InputStream in = new FileInputStream(file)) {
            byte[] chunk = new byte[8192];
            int read;
            boolean any = false;
            int last = -1;
            while ((read = in.read(chunk)) != -1) {
                any = true;
                for (int i = 0; i < read; i++) {
                    if (chunk[i] == '\n') count++;
                    last = chunk[i];
                }
            }
            if (any && last != '\n') count++;
        } catch (Throwable ignored) {
            return 0;
        }
        return count;
    }

    // --- packing ------------------------------------------------------------

    /** The outcome of a pack: the bundle file, its size, and the counts it carries. */
    public static final class PackResult {
        public final File file;
        public final long bytes;
        public final Counts counts;

        PackResult(File file, long bytes, Counts counts) {
            this.file = file;
            this.bytes = bytes;
            this.counts = counts;
        }
    }

    /**
     * Packs the book set under {@code workspaceRoot} into
     * {@code targetZip}, atomically (tmp → rename). The manifest
     * is the first entry. Throws on a real failure — the caller
     * (the Shadow doll) turns it into a stated line.
     */
    public static PackResult pack(File workspaceRoot, File targetZip) throws Exception {
        List<String> paths = bookPaths(workspaceRoot);
        Counts counts = countBook(workspaceRoot);

        // Hash and size every entry first: the manifest leads the zip.
        JSONArray entries = new JSONArray();
        for (String relative : paths) {
            File file = new File(workspaceRoot, relative.replace('/', File.separatorChar));
            JSONObject entry = new JSONObject();
            entry.put("path", relative);
            entry.put("size", file.length());
            entry.put("sha256", sha256(file));
            entries.put(entry);
        }
        JSONObject manifest = new JSONObject();
        manifest.put("format", "ethel-memory-bundle/1");
        manifest.put("packedAt", System.currentTimeMillis());
        manifest.put("counts", counts.toJson());
        manifest.put("entries", entries);
        byte[] manifestBytes = manifest.toString(2).getBytes(StandardCharsets.UTF_8);

        File parent = targetZip.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        File temp = new File(parent, targetZip.getName() + ".tmp");
        byte[] buffer = new byte[8192];
        try (ZipOutputStream zos = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(temp)))) {
            zos.putNextEntry(new ZipEntry(MANIFEST_NAME));
            zos.write(manifestBytes);
            zos.closeEntry();
            for (String relative : paths) {
                File file = new File(workspaceRoot,
                        relative.replace('/', File.separatorChar));
                zos.putNextEntry(new ZipEntry(relative));
                try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
                    int read;
                    while ((read = in.read(buffer)) != -1) zos.write(buffer, 0, read);
                }
                zos.closeEntry();
            }
        }
        if (targetZip.exists() && !targetZip.delete()) {
            throw new IllegalStateException("could not replace the old bundle");
        }
        if (!temp.renameTo(targetZip)) {
            // Same-directory rename is the norm; fall back to a copy.
            copyFile(temp, targetZip);
            temp.delete();
        }
        return new PackResult(targetZip, targetZip.length(), counts);
    }

    // --- restoring ----------------------------------------------------------

    /** Why a restore did or did not run, in words. */
    public static final class RestoreDecision {
        public final boolean allowed;
        public final String line;

        RestoreDecision(boolean allowed, String line) {
            this.allowed = allowed;
            this.line = line;
        }
    }

    /** The restore law as a pure decision (the bench pins both branches). */
    public static RestoreDecision restoreDecision(File workspaceRoot) {
        if (isBookEmpty(workspaceRoot)) {
            return new RestoreDecision(true,
                    "the local book is empty — the restore may land");
        }
        Counts counts = countBook(workspaceRoot);
        return new RestoreDecision(false,
                "Restore refused: this phone's book is not empty ("
                        + counts.describe()
                        + "). The bundle never overwrites or merges a living book — "
                        + "restore is for a fresh phone or a wiped book.");
    }

    /**
     * Restores a bundle into an EMPTY workspace: verifies every
     * entry against the manifest (size + SHA-256) into a staging
     * folder first, and only then moves the verified files into
     * place — a corrupt bundle lands nothing. Returns the counts
     * restored. Throws with a stated reason on refusal/corruption.
     */
    public static Counts unpack(File zipFile, File workspaceRoot) throws Exception {
        RestoreDecision decision = restoreDecision(workspaceRoot);
        if (!decision.allowed) throw new IllegalStateException(decision.line);
        if (zipFile == null || !zipFile.isFile()) {
            throw new IllegalStateException("no bundle file to restore from");
        }
        File staging = new File(workspaceRoot.getParentFile(),
                workspaceRoot.getName() + "-restore-staging");
        deleteTree(staging);
        if (!staging.mkdirs()) {
            throw new IllegalStateException("could not make the restore staging folder");
        }
        try {
            JSONObject manifest = null;
            List<String> seen = new ArrayList<>();
            byte[] buffer = new byte[8192];
            try (ZipInputStream zis = new ZipInputStream(
                    new BufferedInputStream(new FileInputStream(zipFile)))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (name.contains("..") || name.startsWith("/")) {
                        throw new IllegalStateException(
                                "the bundle carries an unsafe path: " + name);
                    }
                    File out = new File(staging, name.replace('/', File.separatorChar));
                    if (entry.isDirectory()) {
                        out.mkdirs();
                        continue;
                    }
                    File dir = out.getParentFile();
                    if (dir != null) dir.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) fos.write(buffer, 0, read);
                    }
                    if (MANIFEST_NAME.equals(name)) {
                        manifest = new JSONObject(new String(
                                readFileBytes(out), StandardCharsets.UTF_8));
                    } else {
                        seen.add(name);
                    }
                }
            }
            if (manifest == null) {
                throw new IllegalStateException("the bundle has no manifest — not one of hers");
            }
            // Verify every manifest entry against what was staged.
            JSONArray entries = manifest.optJSONArray("entries");
            if (entries == null) {
                throw new IllegalStateException("the bundle's manifest lists no entries");
            }
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                String path = entry.optString("path", "");
                File staged = new File(staging, path.replace('/', File.separatorChar));
                if (!staged.isFile()) {
                    throw new IllegalStateException("the bundle is missing " + path);
                }
                if (staged.length() != entry.optLong("size", -1)) {
                    throw new IllegalStateException("the bundle's " + path + " is the wrong size");
                }
                if (!sha256(staged).equals(entry.optString("sha256", ""))) {
                    throw new IllegalStateException("the bundle's " + path + " failed its hash check");
                }
                if (!seen.contains(path)) {
                    throw new IllegalStateException("the bundle is missing " + path);
                }
            }
            // Verified whole: move into the (empty) book.
            if (!workspaceRoot.isDirectory() && !workspaceRoot.mkdirs()) {
                throw new IllegalStateException("could not make the book folder");
            }
            for (int i = 0; i < entries.length(); i++) {
                String path = entries.getJSONObject(i).optString("path", "");
                File staged = new File(staging, path.replace('/', File.separatorChar));
                File target = new File(workspaceRoot,
                        path.replace('/', File.separatorChar));
                File dir = target.getParentFile();
                if (dir != null) dir.mkdirs();
                if (!staged.renameTo(target)) {
                    copyFile(staged, target);
                    staged.delete();
                }
            }
            return Counts.fromJson(manifest.optJSONObject("counts"));
        } catch (java.io.IOException corrupt) {
            // v47: a torn zip's read failures (EOF, a bad header)
            // ARE corruption, and corruption is stated in the same
            // words as every other refusal — a raw stream exception
            // never leaks out of the restore door. (The v47 counts
            // addition shifted the bench's corruption pin onto a
            // header byte and exposed that this path was unwrapped.)
            throw new IllegalStateException("the bundle could not be read — "
                    + "it is corrupt or torn (" + corrupt.getMessage()
                    + "); nothing was restored");
        } finally {
            deleteTree(staging);
        }
    }

    // --- hashes + io ---------------------------------------------------------

    /** SHA-256 of a file, lowercase hex. */
    public static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[8192];
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        StringBuilder out = new StringBuilder();
        for (byte b : digest.digest()) {
            out.append(String.format(Locale.US, "%02x", b));
        }
        return out.toString();
    }

    private static byte[] readFileBytes(File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) != -1) buffer.write(chunk, 0, read);
            return buffer.toByteArray();
        }
    }

    private static void copyFile(File source, File target) throws Exception {
        byte[] buffer = new byte[8192];
        try (InputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        file.delete();
    }
}
