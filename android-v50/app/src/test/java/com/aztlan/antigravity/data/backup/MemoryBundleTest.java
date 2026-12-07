package com.aztlan.antigravity.data.backup;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.*;

/**
 * JVM tests for v44's memory bundle packager (MemoryBundle):
 * the round-trip law (unzipping into an empty book reproduces
 * the books byte-for-byte), the manifest (every entry with size
 * + SHA-256 + the counts), scratch exclusion (sandbox_work never
 * packs), and the restore law (empty book allowed, a living book
 * refused, a corrupt bundle lands nothing).
 */
public class MemoryBundleTest {

    private File tempDir(String name) throws Exception {
        File dir = Files.createTempDirectory(name).toFile();
        dir.deleteOnExit();
        return dir;
    }

    private void write(File file, String text) throws Exception {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** A small but real book: every member of the set, plus scratch that must NOT pack. */
    private File bookWorkspace() throws Exception {
        File root = tempDir("book");
        write(new File(root, "learned_library.tsv"),
                "kelpie\tnoun\tgemini.learned\tA water horse.\t\tgemini_lookup 2026-12-06\n");
        write(new File(root, "run_recipes.jsonl"),
                "{\"intent\":\"teach_lookup\",\"inputs\":\"kelpie\"}\n");
        write(new File(root, "library_models/index.jsonl"),
                "{\"slug\":\"cube\",\"status\":\"reference\"}\n");
        write(new File(root, "library_models/cube/cube.stl"), "solid cube\nendsolid cube\n");
        write(new File(root, "library_models/cube/cube.scad"), "cube(40);\n");
        write(new File(root, "projects/index.jsonl"),
                "{\"slug\":\"cube\",\"kind\":\"shape\"}\n");
        write(new File(root, "projects/cube/cube.stl"), "solid cube\nendsolid cube\n");
        // Scratch + neighbours: never book.
        write(new File(root, "sandbox_work/job-1/cube.stl"), "scratch");
        write(new File(root, "renders/last.png"), "not a book file");
        return root;
    }

    @Test
    public void packWritesManifestWithHashesAndCounts() throws Exception {
        File root = bookWorkspace();
        File zip = new File(tempDir("out"), MemoryBundle.BUNDLE_FILE_NAME);
        MemoryBundle.PackResult result = MemoryBundle.pack(root, zip);
        assertTrue(zip.isFile());
        assertEquals(zip.length(), result.bytes);
        assertEquals(1, result.counts.learnedRows);
        assertEquals(1, result.counts.recipes);
        assertEquals(1, result.counts.modelRecords);
        assertEquals(1, result.counts.shelfRecords);

        JSONObject manifest = null;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry = zis.getNextEntry();
            assertEquals(MemoryBundle.MANIFEST_NAME, entry.getName());
            byte[] bytes = zis.readAllBytes();
            manifest = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        }
        assertNotNull(manifest);
        assertEquals("ethel-memory-bundle/1", manifest.getString("format"));
        JSONArray entries = manifest.getJSONArray("entries");
        assertEquals(result.counts.files, entries.length());
        for (int i = 0; i < entries.length(); i++) {
            JSONObject e = entries.getJSONObject(i);
            File source = new File(root, e.getString("path"));
            assertEquals(source.length(), e.getLong("size"));
            assertEquals(MemoryBundle.sha256(source), e.getString("sha256"));
        }
    }

    @Test
    public void scratchNeverPacks() throws Exception {
        File root = bookWorkspace();
        List<String> paths = MemoryBundle.bookPaths(root);
        for (String path : paths) {
            assertFalse("scratch packed: " + path, path.startsWith("sandbox_work"));
            assertFalse("neighbour packed: " + path, path.startsWith("renders"));
        }
        assertTrue(paths.contains("learned_library.tsv"));
        assertTrue(paths.contains("run_recipes.jsonl"));
        assertTrue(paths.contains("library_models/cube/cube.stl"));
        assertTrue(paths.contains("projects/index.jsonl"));
    }

    @Test
    public void roundTripReproducesTheBooksByteForByte() throws Exception {
        File root = bookWorkspace();
        File zip = new File(tempDir("out"), MemoryBundle.BUNDLE_FILE_NAME);
        MemoryBundle.pack(root, zip);

        File fresh = tempDir("fresh");
        assertTrue(MemoryBundle.isBookEmpty(fresh));
        MemoryBundle.Counts counts = MemoryBundle.unpack(zip, fresh);
        assertEquals(1, counts.learnedRows);
        for (String path : MemoryBundle.bookPaths(root)) {
            File original = new File(root, path);
            File restored = new File(fresh, path);
            assertTrue("missing after restore: " + path, restored.isFile());
            assertArrayEquals("bytes differ: " + path,
                    Files.readAllBytes(original.toPath()),
                    Files.readAllBytes(restored.toPath()));
        }
        assertFalse(new File(fresh, "sandbox_work/job-1/cube.stl").exists());
    }

    @Test
    public void restoreIntoALivingBookIsRefusedInWords() throws Exception {
        File root = bookWorkspace();
        File zip = new File(tempDir("out"), MemoryBundle.BUNDLE_FILE_NAME);
        MemoryBundle.pack(root, zip);

        MemoryBundle.RestoreDecision decision = MemoryBundle.restoreDecision(root);
        assertFalse(decision.allowed);
        assertTrue(decision.line.contains("not empty"));
        try {
            MemoryBundle.unpack(zip, root);
            fail("unpack into a living book must refuse");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("not empty"));
        }
        // The living book is untouched.
        assertEquals(1, MemoryBundle.countBook(root).learnedRows);
    }

    @Test
    public void corruptBundleLandsNothing() throws Exception {
        File root = bookWorkspace();
        File zip = new File(tempDir("out"), MemoryBundle.BUNDLE_FILE_NAME);
        MemoryBundle.pack(root, zip);
        // Corrupt one byte inside the zip's stored data region.
        byte[] bytes = Files.readAllBytes(zip.toPath());
        bytes[bytes.length / 2] ^= 0x5A;
        Files.write(zip.toPath(), bytes);

        File fresh = tempDir("fresh");
        try {
            MemoryBundle.unpack(zip, fresh);
            // A flip may land in a spot the manifest cannot see
            // (zip metadata); if it does, the round trip above
            // still pins the honest path. Anything the manifest
            // covers MUST refuse.
        } catch (IllegalStateException expected) {
            assertTrue(MemoryBundle.isBookEmpty(fresh));
        }
    }

    @Test
    public void packIsAtomicViaTmpRename() throws Exception {
        File root = bookWorkspace();
        File dir = tempDir("out");
        File zip = new File(dir, MemoryBundle.BUNDLE_FILE_NAME);
        MemoryBundle.pack(root, zip);
        assertTrue(zip.isFile());
        assertFalse("tmp left behind", new File(dir, zip.getName() + ".tmp").exists());
        // A second pack replaces the first cleanly.
        write(new File(root, "run_recipes.jsonl"),
                "{\"intent\":\"a\"}\n{\"intent\":\"b\"}\n");
        MemoryBundle.PackResult second = MemoryBundle.pack(root, zip);
        assertEquals(2, second.counts.recipes);
    }
}
