package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.15's PROMOTE GATE (SelfCheck.gatePromote +
 * ProjectShelf.promoteChecked): the checklist a build must pass
 * before it is shelved — the SCAD builds something (a shape or
 * module call), its braces balance, the artifact matches the
 * size she said she built (the stated height appears in the
 * SCAD, or the dims are present and all-positive), and an STL,
 * when there is one, exists with bytes in it. The gate stages
 * the job's artifacts in its OWN sandbox_work/&lt;job&gt;
 * subdir, retries once on a fail, and never touches the shared
 * sandbox files; a still-failing gate writes no copy and no
 * index line, and says why.
 */
public class SelfCheckPromoteGateTest {

    private static final String GOOD_SCAD =
            "// rocket\nheight_mm = 120.0;\ncube([120, 80, 80]);\n";
    private static final float[] GOOD_DIMS = {120f, 80f, 80f};

    private static SelfCheck.Report gate(String scad, float heightMm, float[] dims,
                                         java.io.File stl) {
        return SelfCheck.gatePromote(scad, heightMm, dims, stl).report;
    }

    // --- the gate itself -------------------------------------------------------------

    @Test public void goodScadPassesOnTheHeightInTheScad() {
        SelfCheck.Report report = gate(GOOD_SCAD, 120f, null, null);
        assertTrue(report.toText(), report.allPass());
    }

    @Test public void goodScadPassesOnAllPositiveDims() {
        SelfCheck.Report report = gate(
                "union() { cylinder(h=60, r=10); }\n", 999f, GOOD_DIMS, null);
        assertTrue(report.toText(), report.allPass());
    }

    @Test public void unbalancedBracesFail() {
        SelfCheck.Report report = gate(
                "union() { cube([10, 10, 10]);\n", 10f,
                new float[]{10f, 10f, 10f}, null);
        assertFalse(report.allPass());
        assertTrue(report.firstFailure().contains("braces"));
    }

    @Test public void scadWithNoShapeCallFails() {
        SelfCheck.Report report = gate(
                "// just a comment\nheight_mm = 120.0;\n", 120f, null, null);
        assertFalse(report.allPass());
        assertTrue(report.firstFailure().contains("builds something"));
    }

    @Test public void heightMismatchFails() {
        SelfCheck.Report report = gate(
                "height_mm = 90.0;\ncube([90, 90, 90]);\n", 120f, null, null);
        assertFalse(report.allPass());
        assertTrue(report.firstFailure().contains("stated size"));
    }

    @Test public void zeroLengthStlFails() throws Exception {
        File dir = Files.createTempDirectory("selfcheck-stl").toFile();
        File empty = new File(dir, "model.stl");
        assertTrue(empty.createNewFile());
        SelfCheck.Report report = gate(GOOD_SCAD, 120f, GOOD_DIMS, empty);
        assertFalse(report.allPass());
        assertTrue(report.firstFailure().contains("empty (0 bytes)"));
    }

    @Test public void missingStlPassesAsScadOnly() throws Exception {
        File dir = Files.createTempDirectory("selfcheck-nostl").toFile();
        File absent = new File(dir, "model.stl");
        assertTrue(gate(GOOD_SCAD, 120f, GOOD_DIMS, absent).allPass());
        assertTrue(gate(GOOD_SCAD, 120f, GOOD_DIMS, null).allPass());
    }

    @Test public void nonEmptyStlPasses() throws Exception {
        File dir = Files.createTempDirectory("selfcheck-okstl").toFile();
        File stl = new File(dir, "model.stl");
        Files.write(stl.toPath(), ("solid x\n"
            + "  facet normal 0 0 1\n"
            + "    outer loop\n"
            + "      vertex 0 0 0\n"
            + "      vertex 1 0 0\n"
            + "      vertex 0 1 0\n"
            + "    endloop\n"
            + "  endfacet\n"
            + "endsolid x\n").getBytes(StandardCharsets.UTF_8));
        SelfCheck.Report report = gate(GOOD_SCAD, 120f, GOOD_DIMS, stl);
        assertTrue(report.toText(), report.allPass());
    }

    // --- promoteChecked: staging, retry, and the fusion rule ---------------------------

    @Test public void promoteCheckedShelvesAndClearsOnlyItsOwnStaging() throws Exception {
        File workspace = Files.createTempDirectory("selfcheck-promote").toFile();
        // The shared fixed-name sandbox file of the current flows:
        // the promotion path must never touch it.
        File sharedDir = new File(workspace, "ethelred_sandbox");
        assertTrue(sharedDir.mkdirs());
        File shared = new File(sharedDir, "sandbox_model.scad");
        Files.write(shared.toPath(), "// shared sandbox file".getBytes(StandardCharsets.UTF_8));

        File stlSource = new File(workspace, "job.stl");
        Files.write(stlSource.toPath(), ("solid x\n"
            + "  facet normal 0 0 1\n"
            + "    outer loop\n"
            + "      vertex 0 0 0\n"
            + "      vertex 1 0 0\n"
            + "      vertex 0 1 0\n"
            + "    endloop\n"
            + "  endfacet\n"
            + "endsolid x\n").getBytes(StandardCharsets.UTF_8));

        ProjectShelf.PromotionResult result = ProjectShelf.promoteChecked(
                workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, GOOD_DIMS, GOOD_SCAD, stlSource, 4242L);

        assertTrue(result.failureNote, result.ok);
        assertEquals(1, ProjectShelf.list(workspace).size());
        // The job's own staging subdir was cleared after success...
        File staging = ProjectShelf.scratchJobDir(workspace, "Rocket Ship", 4242L);
        assertFalse("the job's staging dir is cleared after a successful promotion",
                staging.exists());
        // ...and the shared sandbox file stands untouched.
        assertTrue(shared.isFile());
        assertEquals("// shared sandbox file",
                new String(Files.readAllBytes(shared.toPath()), StandardCharsets.UTF_8));
    }

    @Test public void promoteCheckedGateFailWritesNothingAndKeepsTheStaging() throws Exception {
        File workspace = Files.createTempDirectory("selfcheck-promotefail").toFile();
        File emptyStl = new File(workspace, "job.stl");
        assertTrue(emptyStl.createNewFile()); // zero-length: the gate must refuse

        ProjectShelf.PromotionResult result = ProjectShelf.promoteChecked(
                workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, GOOD_DIMS, GOOD_SCAD, emptyStl, 777L);

        assertFalse(result.ok);
        assertTrue("the failure states the self-check: " + result.failureNote,
                result.failureNote.contains("self-check"));
        assertTrue("no index line was written", ProjectShelf.list(workspace).isEmpty());
        File projectDir = new File(new File(workspace, "projects"), "rocket-ship");
        assertFalse("no project copy was written", projectDir.exists());
        // The staged copy is kept, named in the note, for a look.
        File staging = ProjectShelf.scratchJobDir(workspace, "Rocket Ship", 777L);
        assertTrue("the failed job's staging dir is kept", staging.isDirectory());
        assertTrue(new File(staging, "rocket-ship.scad").isFile());
    }

    @Test public void promoteCheckedScadOnlyStillShelves() throws Exception {
        File workspace = Files.createTempDirectory("selfcheck-scadonly").toFile();
        ProjectShelf.PromotionResult result = ProjectShelf.promoteChecked(
                workspace, "Lamp", "archetype", "make a lamp",
                120f, 1f, GOOD_DIMS, GOOD_SCAD, null, 99L);
        assertTrue(result.failureNote, result.ok);
        assertEquals(1, ProjectShelf.list(workspace).size());
        assertNull(ProjectShelf.list(workspace).get(0).stlPath);
    }
}
