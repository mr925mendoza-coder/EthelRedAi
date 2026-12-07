package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for v43's provenance asymmetry in the Shadow's
 * library (Mar's apprenticeship rule): Teach's (EGM) generations
 * run save→curate AUTONOMOUSLY through the same gates and are
 * stamped provenance="gemini", humanVerified=false — never
 * Mar-verified — while ELM and UNKNOWN generations may not enter
 * on that road at all (Mar's press or nothing).
 *
 * Covered: the EGM NEW / BETTER / NOT-BETTER paths with the
 * stamp's honesty in the record AND the log line; a stub refused
 * on the autonomous road exactly as on the press road; ELM and
 * UNKNOWN stamps refused by curateGenerated with the reason
 * stated; the citation and status lines distinguishing the two
 * provenances; and the mode-word mapping (anything but ELM/EGM
 * is UNKNOWN, the conservative road).
 */
public class LibraryProvenanceTest {

    private static final String SPHERE_SCAD =
            "// sphere\nheight_mm = 100.0;\n$fn = 64;\nsphere(r = 50);\n";
    private static final float[] SPHERE_DIMS = {100f, 100f, 100f};
    private static final long T1 = 1765065600000L;
    private static final long T2 = T1 + 60_000L;
    private static final long T3 = T2 + 60_000L;

    private static File workspace() throws Exception {
        return Files.createTempDirectory("library-provenance").toFile();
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

    private static LibraryModels.CurationResult curateGeminiSphere(
            File root, File stl, long when) throws Exception {
        return LibraryModels.curateGenerated(root, "Sphere", "primitive",
                100f, 1f, SPHERE_DIMS, "typical", LibraryModels.MEASURED_UNKNOWN,
                SPHERE_SCAD, stl, when, GenerationProvenance.Stamp.geminiGeneration());
    }

    // --- the stamp itself -------------------------------------------------------------

    @Test public void modeWordsMapConservatively() {
        assertEquals(GenerationProvenance.Source.EGM,
                GenerationProvenance.fromModeWord("EGM"));
        assertEquals(GenerationProvenance.Source.EGM,
                GenerationProvenance.fromModeWord(" egm "));
        assertEquals(GenerationProvenance.Source.ELM,
                GenerationProvenance.fromModeWord("ELM"));
        assertEquals(GenerationProvenance.Source.UNKNOWN,
                GenerationProvenance.fromModeWord(""));
        assertEquals(GenerationProvenance.Source.UNKNOWN,
                GenerationProvenance.fromModeWord(null));
        assertEquals(GenerationProvenance.Source.UNKNOWN,
                GenerationProvenance.fromModeWord("something else"));
    }

    @Test public void stampsSayWhoReallySavedWhat() {
        GenerationProvenance.Stamp gemini = GenerationProvenance.Stamp.geminiGeneration();
        assertTrue(gemini.autoCurates());
        assertFalse(gemini.humanVerified);
        assertEquals("", gemini.verifiedBy);
        assertEquals("gemini", gemini.provenance);
        assertEquals("gemini-3.5-flash-lite", gemini.generatedBy);

        GenerationProvenance.Stamp press = GenerationProvenance.Stamp.marPress();
        assertFalse(press.autoCurates());
        assertTrue(press.humanVerified);
        assertEquals("Mar", press.verifiedBy);
        assertEquals("mar", press.provenance);
    }

    // --- EGM auto-curate: NEW ------------------------------------------------------------

    @Test public void egmGenerationEntersOnItsOwnWithTheGeminiStamp() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult result =
                curateGeminiSphere(root, binaryStl(root, "in.stl", 12), T1);
        assertEquals(LibraryModels.CurationResult.Outcome.NEW_REFERENCE, result.outcome);
        LibraryModels.ModelRecord record = result.record;
        assertNotNull(record);
        assertFalse("Teach's generation is NEVER Mar-verified", record.humanVerified);
        assertEquals("", record.verifiedBy);
        assertEquals("gemini", record.provenance);
        assertEquals("gemini-3.5-flash-lite", record.generatedBy);
        assertEquals(12, record.triangles);
        // The log line says who generated it — and what it is NOT.
        assertTrue(result.logLine, result.logLine.contains("Teach (Gemini"));
        assertTrue(result.logLine, result.logLine.contains("NOT human-verified"));
        assertFalse(result.logLine, result.logLine.contains("human-verified by Mar"));
        // Counts keep the two provenances separate.
        assertEquals(1, LibraryModels.geminiModelCount(root));
        assertEquals(0, LibraryModels.marVerifiedModelCount(root));
        // The citation distinguishes it too.
        String citation = LibraryModels.citationLine(
                LibraryModels.referenceFor(root, "sphere"));
        assertTrue(citation, citation.contains("Teach (Gemini) generated and shelved"));
        assertTrue(citation, citation.contains("not human-verified"));
        // And the status sentence says both halves honestly.
        String status = LibraryModels.statusSentence(root);
        assertTrue(status, status.contains("Teach (Gemini) has also shelved 1 model"));
        assertTrue(status, status.contains("never human-verified"));
    }

    // --- EGM auto-curate: BETTER supersedes, NOT-BETTER keeps -----------------------------

    @Test public void egmBetterSupersedesAndNotBetterKeeps() throws Exception {
        File root = workspace();
        curateGeminiSphere(root, binaryStl(root, "a.stl", 12), T1);
        LibraryModels.CurationResult better =
                curateGeminiSphere(root, binaryStl(root, "b.stl", 500), T2);
        assertEquals(LibraryModels.CurationResult.Outcome.BETTER_REFERENCE, better.outcome);
        assertEquals(500, LibraryModels.referenceFor(root, "sphere").triangles);
        assertTrue(better.logLine, better.logLine.contains("marked superseded"));
        assertTrue(better.logLine, better.logLine.contains("never human-verified"));

        LibraryModels.CurationResult notBetter =
                curateGeminiSphere(root, binaryStl(root, "c.stl", 12), T3);
        assertEquals(LibraryModels.CurationResult.Outcome.NOT_BETTER, notBetter.outcome);
        assertEquals("the stronger reference stands",
                500, LibraryModels.referenceFor(root, "sphere").triangles);
        assertEquals(1, LibraryModels.geminiModelCount(root));
    }

    @Test public void egmCanSupersedeAMarReferenceAndTheLineStaysHonest()
            throws Exception {
        File root = workspace();
        LibraryModels.curate(root, "Sphere", "primitive", 100f, 1f, SPHERE_DIMS,
                "typical", LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                binaryStl(root, "mar.stl", 12), T1);
        LibraryModels.CurationResult result =
                curateGeminiSphere(root, binaryStl(root, "teach.stl", 900), T2);
        assertEquals(LibraryModels.CurationResult.Outcome.BETTER_REFERENCE, result.outcome);
        assertFalse(result.record.humanVerified);
        assertEquals("gemini", result.record.provenance);
        // The beaten record was Mar's, and the line still says so.
        assertTrue(result.logLine, result.logLine.contains("verified"));
        List<LibraryModels.ModelRecord> all = LibraryModels.list(root);
        List<String> stamps = new ArrayList<>();
        for (LibraryModels.ModelRecord r : all) stamps.add(r.provenance + ":" + r.status);
        assertTrue(stamps.toString(), stamps.contains("mar:superseded"));
        assertTrue(stamps.toString(), stamps.contains("gemini:reference"));
    }

    // --- the gates hold on the autonomous road too -----------------------------------------

    @Test public void egmStubIsRefusedBeforeAnythingIsWritten() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult stub =
                curateGeminiSphere(root, binaryStl(root, "stub.stl", 0), T1);
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, stub.outcome);
        assertTrue(stub.logLine, stub.logLine.contains("didn't keep"));
        assertEquals(0, LibraryModels.list(root).size());
        assertFalse(LibraryModels.indexFile(root).exists());
    }

    // --- ELM / UNKNOWN never enter without the press -----------------------------------------

    @Test public void elmAndUnknownStampsAreRefusedOnTheAutonomousRoad() throws Exception {
        File root = workspace();
        LibraryModels.CurationResult elm = LibraryModels.curateGenerated(
                root, "Sphere", "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                binaryStl(root, "elm.stl", 12), T1,
                GenerationProvenance.Stamp.marPress());
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, elm.outcome);
        assertTrue(elm.logLine, elm.logLine.contains("ELM")
                || elm.logLine.contains("local"));
        assertEquals("no press, no entry — nothing was written",
                0, LibraryModels.list(root).size());

        LibraryModels.CurationResult noStamp = LibraryModels.curateGenerated(
                root, "Sphere", "primitive", 100f, 1f, SPHERE_DIMS, "typical",
                LibraryModels.MEASURED_UNKNOWN, SPHERE_SCAD,
                binaryStl(root, "none.stl", 12), T1, null);
        assertEquals(LibraryModels.CurationResult.Outcome.REFUSED, noStamp.outcome);
        assertEquals(0, LibraryModels.list(root).size());
    }

    @Test public void geminiStampConstantMatchesTheBrainDollsModel() {
        // GenerationProvenance.EGM_MODEL_ID must name the same
        // model GeminiGeneration calls in the :brain doll.
        assertEquals(com.aztlan.antigravity.data.brain.GeminiGeneration.MODEL,
                GenerationProvenance.EGM_MODEL_ID);
    }
}
