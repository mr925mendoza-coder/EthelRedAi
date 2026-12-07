package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.17's SAVE TO LIBRARY curation
 * ({@link LibraryModels}): Mar's greenlight hands a greenlit
 * STL to her knowledge base library, and SHE does the rest —
 * the deterministic curation that keeps the better verified
 * build as the reference for a shape.
 *
 * Covered: the greenlight rule (gate pass + facet count > 0);
 * the stamp (human_verified, verified_by Mar, the date, the
 * file-counted triangles); the three curation outcomes — NEW,
 * BETTER (the beaten reference is marked superseded in the
 * index, its files kept, nothing deleted), NOT BETTER (nothing
 * written, the log line carries the numbers); the better-rule's
 * leg order (measured share first when both are known, then
 * dimension match, then triangle count — a full tie keeps the
 * incumbent); the held reference's count re-counted from ITS
 * file at compare time (files are ground truth); a stub
 * refused before curation; and the verified-models index under
 * the self-check's integrity read-back.
 */
public class LibraryModelsTest {

    private static final String SPHERE_SCAD =
            "// sphere\nheight_mm = 100.0;\n$fn = 64;\nsphere(r = 50);\n";
    private static final float[] SPHERE_DIMS = {100f, 100f, 100f};
    private static final long T1 = 1765065600000L;
    private static final long T2 = T1 + 60_000L;
    private static final long T3 = T2 + 60_000L;

    // --- fixtures -----------------------------------------------------------------

    private static File workspace() throws Exception {
        return Files.createTempDirectory("library-models").toFile();
    }

    /** A real binary STL holding exactly {@code triangles} triangles. */
    private static File binaryStl(File dir, String name, long triangles) throws Exception {
        byte[] bytes = new byte[(int) (84 + 50 * triangles)];
        bytes[80] = (byte) (triangles & 0xFF);
        bytes[81] = (byte) ((triangles >> 8) & 0xFF);
        bytes[82] = (byte) ((triangles >> 16) & 0xFF);
        bytes[83] = (byte) ((triangles >> 24) & 0xFF);
        File file = new File(dir, name);
        Files.write(file.toPath(), bytes);
        return file;
    }

    /** The stub: an 84-byte binary header carrying a zero count. */
    private static File stubStl(File dir, String name) throws Exception {
        return binaryStl(dir, name, 0);
    }

    private static LibraryModels.CurationResult curateSphere(
            File root, File stl, float[] dims, double measuredShare, long when)
            throws Exception {
        return LibraryModels.curate(root, "Sphere", "primitive",
                100f, 1f, dims, "typical", measuredShare, SPHERE_SCAD, stl, when);
    }

    private static String dateOf(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    private static List<String> indexLines(File root) throws Exception {
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(
                LibraryModels.indexFile(root).toPath(), StandardCharsets.UTF_8)) {
            if (!line.trim().isEmpty()) lines.add(line);
        }
        return lines;
    }

    // --- the greenlight -------------------------------------------------------------

    @Test public void greenlitNeedsGatePassAndRealFacets() throws Exception {
        File dir = workspace();
        assertTrue(LibraryModels.isGreenlit(SPHERE_SCAD, 100f, SPHERE_DIMS,
                binaryStl(dir, "real.stl", 12)));
        assertFalse("a stub is never greenlit", LibraryModels.isGreenlit(
                SPHERE_SCAD, 100f, SPHERE_DIMS, stubStl(dir, "stub.stl")));
        assertFalse("no STL file, no button", LibraryModels.isGreenlit(
                SPHERE_SCAD, 100f, SPHERE_DIMS, null));
        assertFalse("a missing STL file is not greenlit", LibraryModels.isGreenlit(
                SPHERE_SCAD, 100f, SPHERE_DIMS, new File(dir, "gone.stl")));
        assertFalse("empty SCAD fails the gate", LibraryModels.isGreenlit(
                "", 100f, SPHERE_DIMS, binaryStl(dir, "real2.stl", 12)));
        assertFalse("SCAD with no shape call fails the gate", LibraryModels.isGreenlit(
                "// just a comment\n", 100f, SPHERE_DIMS,
                binaryStl(dir, "real3.stl", 12)));
    }

    // --- NEW: the first verified build, with Mar's stamp ------------------------------

    @Test public void newBuildBecomesTheReferenceWithTheStamp() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "in.stl", 12),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        assertEquals(LibraryModels.CurationResult.Outcome.NEW_REFERENCE, result.outcome);
        LibraryModels.ModelRecord record = result.record;
        assertNotNull(record);
        assertTrue("Mar's press is the verification", record.humanVerified);
        assertEquals("Mar", record.verifiedBy);
        assertEquals(dateOf(T1), record.verifiedDate);
        assertEquals(T1, record.verifiedAtMs);
        assertEquals("triangles counted from the file", 12, record.triangles);
        assertEquals(LibraryModels.STATUS_REFERENCE, record.status);
        assertEquals("sphere", record.key);
        // The files are kept, at the paths the index names.
        assertTrue(LibraryModels.resolveFile(root, record.stlPath).isFile());
        assertNotNull(record.scadPath);
        assertTrue(LibraryModels.resolveFile(root, record.scadPath).isFile());
        // One index line, and the lookup finds it.
        assertEquals(1, indexLines(root).size());
        assertEquals(1, LibraryModels.list(root).size());
        LibraryModels.ModelRecord found = LibraryModels.referenceFor(root, "sphere");
        assertNotNull(found);
        assertEquals(12, found.triangles);
        // The citation line, in her words.
        String citation = LibraryModels.citationLine(found);
        assertTrue(citation, citation.contains("I hold a verified sphere"));
        assertTrue(citation, citation.contains("12 triangles"));
        assertTrue(citation, citation.contains("verified by Mar on " + dateOf(T1)));
        // The decision was stated, with the numbers.
        assertTrue(result.logLine, result.logLine.contains("kept the Sphere"));
        assertTrue(result.logLine, result.logLine.contains("human-verified by Mar"));
    }

    // --- BETTER: supersede keeps the beaten build ---------------------------------------

    @Test public void finerBuildSupersedesAndTheOldOneIsKept() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "coarse.stl", 12),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "fine.stl", 500),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T2);
        assertEquals(LibraryModels.CurationResult.Outcome.BETTER_REFERENCE,
                result.outcome);
        assertTrue(result.logLine, result.logLine.contains("marked superseded"));
        assertTrue(result.logLine, result.logLine.contains("kept, not deleted"));
        // History: new + better + the supersede line.
        assertEquals(3, indexLines(root).size());
        // Folded: two builds, the coarse one superseded, the fine one the reference.
        List<LibraryModels.ModelRecord> records = LibraryModels.list(root);
        assertEquals(2, records.size());
        LibraryModels.ModelRecord reference = LibraryModels.referenceFor(root, "sphere");
        assertNotNull(reference);
        assertEquals(500, reference.triangles);
        for (LibraryModels.ModelRecord record : records) {
            if (record.triangles == 12) {
                assertEquals(LibraryModels.STATUS_SUPERSEDED, record.status);
                assertEquals(T2, record.supersededAtMs);
                assertTrue("the beaten build's mesh is kept, not deleted",
                        LibraryModels.resolveFile(root, record.stlPath).isFile());
            }
        }
        assertEquals("still one verified model for the key", 1,
                LibraryModels.verifiedModelCount(root));
    }

    // --- NOT BETTER: nothing written, the numbers stated ----------------------------------

    @Test public void coarserBuildIsNotBetterAndWritesNothing() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "fine.stl", 12288),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "coarse.stl", 3072),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T2);
        assertEquals(LibraryModels.CurationResult.Outcome.NOT_BETTER, result.outcome);
        assertTrue(result.logLine, result.logLine.contains("12,288"));
        assertTrue(result.logLine, result.logLine.contains("3,072"));
        assertTrue(result.logLine,
                result.logLine.contains("stays on the project shelf only"));
        assertEquals("no new index line", 1, indexLines(root).size());
        assertEquals("no new kept build", 1, LibraryModels.list(root).size());
        assertEquals(12288, LibraryModels.referenceFor(root, "sphere").triangles);
    }

    // --- the better-rule's leg order -------------------------------------------------------

    @Test public void measuredShareWinsFirstEvenWithFewerTriangles() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "inferred.stl", 500), SPHERE_DIMS, 0.5, T1);
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "measured.stl", 100),
                        SPHERE_DIMS, 0.9, T2);
        assertEquals("measured beats inferred before mesh density is even read",
                LibraryModels.CurationResult.Outcome.BETTER_REFERENCE, result.outcome);
        assertTrue(result.logLine,
                result.logLine.contains("measured share 90% against the held 50%"));
    }

    @Test public void lowerMeasuredShareLosesEvenWithMoreTriangles() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "measured.stl", 100), SPHERE_DIMS, 0.9, T1);
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "inferred.stl", 500),
                        SPHERE_DIMS, 0.5, T2);
        assertEquals(LibraryModels.CurationResult.Outcome.NOT_BETTER, result.outcome);
        assertEquals(100, LibraryModels.referenceFor(root, "sphere").triangles);
    }

    @Test public void dimensionMatchDecidesWhenTrianglesTie() throws Exception {
        File root = workspace();
        float[] offSize = {120f, 100f, 100f}; // recorded height misses the asked 100 mm
        LibraryModels.CurationResult first = LibraryModels.curate(root, "Sphere",
                "primitive", 100f, 1f, offSize, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                binaryStl(root, "off.stl", 100), T1);
        assertEquals(LibraryModels.CurationResult.Outcome.NEW_REFERENCE, first.outcome);
        LibraryModels.CurationResult result = LibraryModels.curate(root, "Sphere",
                "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                binaryStl(root, "on.stl", 100), T2);
        assertEquals("same triangles, but this one matches the size that was asked",
                LibraryModels.CurationResult.Outcome.BETTER_REFERENCE, result.outcome);
        assertTrue(result.logLine,
                result.logLine.contains("matches the size that was asked"));
    }

    @Test public void fullTieKeepsTheIncumbent() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "a.stl", 100),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "b.stl", 100),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T2);
        assertEquals(LibraryModels.CurationResult.Outcome.NOT_BETTER, result.outcome);
        assertTrue(result.logLine, result.logLine.contains("ties the held reference"));
        assertEquals(T1, LibraryModels.referenceFor(root, "sphere").verifiedAtMs);
    }

    // --- the held count is re-counted from its file ------------------------------------------

    @Test public void heldCountIsRecountedFromTheFile() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult first =
                curateSphere(root, binaryStl(root, "held.stl", 100),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        // The held mesh on disk is swapped for a finer one behind
        // the record's back: the record says 100, the file says 500.
        File heldFile = LibraryModels.resolveFile(root, first.record.stlPath);
        Files.write(heldFile.toPath(),
                Files.readAllBytes(binaryStl(root, "finer.stl", 500).toPath()));
        LibraryModels.CurationResult result =
                curateSphere(root, binaryStl(root, "mid.stl", 300),
                        SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T2);
        assertEquals("the file is ground truth: 300 does not beat the file's 500",
                LibraryModels.CurationResult.Outcome.NOT_BETTER, result.outcome);
        assertEquals(500, result.record.triangles);
    }

    // --- a stub never enters --------------------------------------------------------------------

    @Test public void stubAndGateFailuresAreRefusedBeforeCuration() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult stub = LibraryModels.curate(root, "Sphere",
                "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                stubStl(root, "stub.stl"), T1);
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, stub.outcome);
        assertTrue(stub.logLine, stub.logLine.contains("didn't keep"));
        LibraryModels.CurationResult noScad = LibraryModels.curate(root, "Sphere",
                "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, "",
                binaryStl(root, "real.stl", 12), T1);
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, noScad.outcome);
        LibraryModels.CurationResult noStl = LibraryModels.curate(root, "Sphere",
                "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD, null, T1);
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, noStl.outcome);
        assertFalse("nothing was written for any refusal",
                LibraryModels.indexFile(root).exists());
        assertEquals(0, LibraryModels.list(root).size());
    }

    // --- counts, status, and the integrity read-back ----------------------------------------------

    @Test public void countsArePerKeyAndTheStatusSaysSo() throws Exception {
        File root = workspace();
        assertTrue(LibraryModels.statusSentence(root).contains("no verified models yet"));
        curateSphere(root, binaryStl(root, "s.stl", 12),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        String cubeScad = "// cube\nheight_mm = 100.0;\ncube([100, 100, 100]);\n";
        LibraryModels.curate(root, "Cube", "primitive", 100f, 1f,
                SPHERE_DIMS, "typical", LibraryModels.MEASURED_UNKNOWN, cubeScad,
                binaryStl(root, "c.stl", 12), T2);
        assertEquals(2, LibraryModels.verifiedModelCount(root));
        assertTrue(LibraryModels.statusSentence(root).contains("2 verified models"));
        // Superseding the sphere does not change the per-key count.
        curateSphere(root, binaryStl(root, "s2.stl", 500),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T3);
        assertEquals(2, LibraryModels.verifiedModelCount(root));
        assertEquals(500, LibraryModels.referenceFor(root, "Sphere").triangles);
        assertEquals(12, LibraryModels.referenceFor(root, "cube").triangles);
    }

    @Test public void writtenIndexPassesTheSelfCheckReadBack() throws Exception {
        File root = workspace();
        curateSphere(root, binaryStl(root, "a.stl", 12),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T1);
        curateSphere(root, binaryStl(root, "b.stl", 500),
                SPHERE_DIMS, LibraryModels.MEASURED_UNKNOWN, T2);
        SelfCheck.Item item = SelfCheck.scanLibraryModelsIndex(indexLines(root));
        assertTrue(item.detail, item.pass);
        assertTrue(item.detail, item.detail.contains("3 lines"));
        List<String> corrupt = new ArrayList<>(indexLines(root));
        corrupt.add(1, "{not json");
        SelfCheck.Item bad = SelfCheck.scanLibraryModelsIndex(corrupt);
        assertFalse(bad.pass);
        assertTrue(bad.detail, bad.detail.contains("line 2"));
        assertTrue("an absent index is a pass — nothing kept yet",
                SelfCheck.scanLibraryModelsIndex(null).pass);
    }
}
