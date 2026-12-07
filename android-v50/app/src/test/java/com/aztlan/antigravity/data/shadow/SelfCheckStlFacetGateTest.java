package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.16's STL FACET GATE (SelfCheck.stlFacetCount
 * + the tightened STL item in SelfCheck.gatePromote): the
 * promote gate no longer weighs the STL — it counts the
 * triangles IN the file. Teach's catch: an OpenSCAD headless
 * export whose boolean difference()/union() cancels out writes
 * a stub — an 84-byte binary header with a zero triangle
 * count, or a "solid … endsolid" ASCII shell with no facets —
 * and a stub is non-empty, so v12.15's exists-and-length()>0
 * check shelved it. Now a stub fails the gate with the reason
 * stated in words ("STL is a stub — 0 triangles"), the gate's
 * retry and stated-skip behavior apply unchanged, and nothing
 * reaches the shelf index past it.
 *
 * The rule under test, exactly as implemented: a file is
 * BINARY when its length is exactly 84 + 50 × the
 * little-endian uint32 count at offset 80 (the disambiguation
 * — a header opening with "solid" does not make it ASCII);
 * a binary-shaped file whose length contradicts its header
 * count is truncated/corrupt (-1); anything else is scanned
 * as ASCII and must open with "solid", its count being its
 * "facet normal" lines. Missing/unreadable/not-an-STL is -1.
 */
public class SelfCheckStlFacetGateTest {

    private static final String GOOD_SCAD =
            "// rocket\nheight_mm = 120.0;\ncube([120, 80, 80]);\n";
    private static final float[] GOOD_DIMS = {120f, 80f, 80f};

    private static SelfCheck.Report gate(File stl) {
        return SelfCheck.gatePromote(GOOD_SCAD, 120f, GOOD_DIMS, stl).report;
    }

    /** A binary-STL-shaped fixture: totalLength bytes, count written at offset 80. */
    private static File writeBinaryStl(File dir, String name, long count,
                                       int totalLength, boolean solidHeader)
            throws Exception {
        byte[] bytes = new byte[totalLength];
        if (solidHeader) {
            byte[] word = "solid".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(word, 0, bytes, 0, word.length);
        }
        if (totalLength >= 84) {
            bytes[80] = (byte) (count & 0xFF);
            bytes[81] = (byte) ((count >> 8) & 0xFF);
            bytes[82] = (byte) ((count >> 16) & 0xFF);
            bytes[83] = (byte) ((count >> 24) & 0xFF);
        }
        File file = new File(dir, name);
        Files.write(file.toPath(), bytes);
        return file;
    }

    private static String asciiStl(int facets) {
        StringBuilder out = new StringBuilder("solid test\n");
        for (int i = 0; i < facets; i++) {
            out.append("  facet normal 0 0 1\n")
                    .append("    outer loop\n")
                    .append("      vertex 0 0 0\n")
                    .append("      vertex 1 0 0\n")
                    .append("      vertex 0 1 0\n")
                    .append("    endloop\n")
                    .append("  endfacet\n");
        }
        return out.append("endsolid test\n").toString();
    }

    private static File writeText(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    // --- the counter itself -----------------------------------------------------------

    @Test public void binaryStubCountsZero() throws Exception {
        File dir = Files.createTempDirectory("facet-binstub").toFile();
        File stub = writeBinaryStl(dir, "stub.stl", 0, 84, false);
        assertEquals(0L, SelfCheck.stlFacetCount(stub));
    }

    @Test public void binaryOneTriangleCountsOne() throws Exception {
        File dir = Files.createTempDirectory("facet-binone").toFile();
        File stl = writeBinaryStl(dir, "one.stl", 1, 84 + 50, false);
        assertEquals(1L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void binaryTruncatedCountsMinusOne() throws Exception {
        File dir = Files.createTempDirectory("facet-bintrunc").toFile();
        // The header claims 10 triangles (584 bytes) but the file is 84.
        File stl = writeBinaryStl(dir, "truncated.stl", 10, 84, false);
        assertEquals(-1L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void solidNamedBinaryIsReadAsBinary() throws Exception {
        File dir = Files.createTempDirectory("facet-solidbin").toFile();
        // Opens with the bytes "solid" but is laid out as binary:
        // 84 + 50*2 = 184 bytes, count 2 at offset 80.
        File stl = writeBinaryStl(dir, "solidname.stl", 2, 184, true);
        assertEquals(2L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void asciiZeroFacetsCountsZero() throws Exception {
        File dir = Files.createTempDirectory("facet-asciizero").toFile();
        File stl = writeText(dir, "cancelled.stl", asciiStl(0));
        assertEquals(0L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void asciiFacetsAreCounted() throws Exception {
        File dir = Files.createTempDirectory("facet-asciithree").toFile();
        File stl = writeText(dir, "three.stl", asciiStl(3));
        assertEquals(3L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void missingAndUnreadableCountMinusOne() throws Exception {
        File dir = Files.createTempDirectory("facet-missing").toFile();
        assertEquals(-1L, SelfCheck.stlFacetCount(new File(dir, "not-there.stl")));
        assertEquals(-1L, SelfCheck.stlFacetCount(dir)); // a directory is not a file
        assertEquals(-1L, SelfCheck.stlFacetCount(null));
    }

    @Test public void garbageCountsMinusOne() throws Exception {
        File dir = Files.createTempDirectory("facet-garbage").toFile();
        byte[] junk = new byte[200];
        java.util.Arrays.fill(junk, (byte) 'x');
        File stl = new File(dir, "junk.stl");
        Files.write(stl.toPath(), junk);
        assertEquals(-1L, SelfCheck.stlFacetCount(stl));
    }

    @Test public void zeroLengthFileCountsZero() throws Exception {
        File dir = Files.createTempDirectory("facet-zero").toFile();
        File empty = new File(dir, "empty.stl");
        assertTrue(empty.createNewFile());
        assertEquals(0L, SelfCheck.stlFacetCount(empty));
    }

    // --- the gate ----------------------------------------------------------------------

    @Test public void binaryStubFailsTheGateAsAStub() throws Exception {
        File dir = Files.createTempDirectory("facet-gatestub").toFile();
        File stub = writeBinaryStl(dir, "stub.stl", 0, 84, false);
        SelfCheck.Report report = gate(stub);
        assertFalse(report.toText(), report.allPass());
        assertTrue(report.firstFailure(),
                report.firstFailure().contains("stub — 0 triangles"));
    }

    @Test public void binaryStlPassesTheGateAndReportsTheFileCount() throws Exception {
        File dir = Files.createTempDirectory("facet-gatepass").toFile();
        File stl = writeBinaryStl(dir, "one.stl", 1, 84 + 50, false);
        SelfCheck.Report report = gate(stl);
        assertTrue(report.toText(), report.allPass());
        assertTrue(report.toText(),
                report.toText().contains("1 triangle")
                        && report.toText().contains("counted from the file itself"));
    }

    @Test public void asciiStubFailsTheGateAsAStub() throws Exception {
        File dir = Files.createTempDirectory("facet-gateascii").toFile();
        File stl = writeText(dir, "cancelled.stl", asciiStl(0));
        SelfCheck.Report report = gate(stl);
        assertFalse(report.toText(), report.allPass());
        assertTrue(report.firstFailure(),
                report.firstFailure().contains("stub — 0 triangles"));
    }

    @Test public void truncatedBinaryFailsTheGate() throws Exception {
        File dir = Files.createTempDirectory("facet-gatetrunc").toFile();
        File stl = writeBinaryStl(dir, "truncated.stl", 10, 84, false);
        SelfCheck.Report report = gate(stl);
        assertFalse(report.toText(), report.allPass());
        assertTrue(report.firstFailure(),
                report.firstFailure().contains("cannot be read as an STL"));
    }

    @Test public void zeroLengthStlFailsTheGateNamingBothFacts() throws Exception {
        File dir = Files.createTempDirectory("facet-gatezero").toFile();
        File empty = new File(dir, "empty.stl");
        assertTrue(empty.createNewFile());
        SelfCheck.Report report = gate(empty);
        assertFalse(report.allPass());
        assertTrue(report.firstFailure(),
                report.firstFailure().contains("stub — 0 triangles"));
        assertTrue(report.firstFailure(),
                report.firstFailure().contains("empty (0 bytes)"));
    }

    // --- gate level: promoteChecked ------------------------------------------------------

    @Test public void stubStlShelvesNothing() throws Exception {
        File workspace = Files.createTempDirectory("facet-shelvestub").toFile();
        File stub = writeBinaryStl(workspace, "job.stl", 0, 84, false);

        ProjectShelf.PromotionResult result = ProjectShelf.promoteChecked(
                workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, GOOD_DIMS, GOOD_SCAD, stub, 5150L);

        assertFalse(result.ok);
        assertTrue("the failure states the facet verdict: " + result.failureNote,
                result.failureNote.contains("0 triangles"));
        assertTrue("no index line was written", ProjectShelf.list(workspace).isEmpty());
        File projectDir = new File(new File(workspace, "projects"), "rocket-ship");
        assertFalse("no project copy was written", projectDir.exists());
    }

    @Test public void realBinaryStlShelvesThroughTheGate() throws Exception {
        File workspace = Files.createTempDirectory("facet-shelveok").toFile();
        File stl = writeBinaryStl(workspace, "job.stl", 12, 84 + 50 * 12, false);

        ProjectShelf.PromotionResult result = ProjectShelf.promoteChecked(
                workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, GOOD_DIMS, GOOD_SCAD, stl, 6160L);

        assertTrue(result.failureNote, result.ok);
        assertEquals(1, ProjectShelf.list(workspace).size());
        assertEquals("rocket-ship/rocket-ship.stl",
                ProjectShelf.list(workspace).get(0).stlPath);
    }
}
