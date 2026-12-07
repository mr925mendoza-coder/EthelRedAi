package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.14's project shelf: promotion (final SCAD +
 * sandbox STL copied under projects/<slug>/, one index line with
 * the right fields), the list answer, reload matching (best match,
 * newest wins ties, honest null), and promotion-failure
 * containment — promote NEVER throws, so a failed promotion can
 * never fail the job that delivered the build.
 */
public class ProjectShelfTest {

    private static final String SCAD = "// rocket\nunion() { cylinder(h=60, r=10); }";
    private static final long T1 = 1765000000000L;

    private static File tempWorkspace() throws Exception {
        return Files.createTempDirectory("project-shelf").toFile();
    }

    private static File fakeStl(File dir) throws Exception {
        File stl = new File(dir, "sandbox_model.stl");
        Files.write(stl.toPath(), "solid fake\nendsolid fake\n".getBytes(StandardCharsets.UTF_8));
        return stl;
    }

    @Test public void promoteShelvesScadStlAndIndexLine() throws Exception {
        File workspace = tempWorkspace();
        File stl = fakeStl(workspace);
        ProjectShelf.PromotionResult result = ProjectShelf.promote(workspace,
                "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, new float[]{120f, 80f, 80f}, SCAD, stl, T1);
        assertTrue(result.ok);
        assertNotNull(result.record);
        assertEquals("rocket-ship", result.record.name);
        assertEquals("composite", result.record.kind);
        assertEquals("rocket-ship/rocket-ship.scad", result.record.scadPath);
        assertEquals("rocket-ship/rocket-ship.stl", result.record.stlPath);
        assertEquals(T1, result.record.timestampMs);

        File scadFile = ProjectShelf.resolveFile(workspace, result.record.scadPath);
        assertTrue(scadFile.isFile());
        assertEquals(SCAD, new String(Files.readAllBytes(scadFile.toPath()),
                StandardCharsets.UTF_8));
        assertTrue(ProjectShelf.resolveFile(workspace, result.record.stlPath).isFile());

        List<ProjectShelf.ProjectRecord> records = ProjectShelf.list(workspace);
        assertEquals(1, records.size());
        ProjectShelf.ProjectRecord loaded = records.get(0);
        assertEquals("Rocket Ship", loaded.title);
        assertEquals("make a rocket ship", loaded.prompt);
        assertEquals(120f, loaded.heightMm, 0.001f);
        assertNotNull(loaded.dims);
        assertEquals(80f, loaded.dims[1], 0.001f);
        assertEquals(T1, loaded.timestampMs);
    }

    @Test public void promoteWithoutStlLeavesStlPathNull() throws Exception {
        File workspace = tempWorkspace();
        ProjectShelf.PromotionResult result = ProjectShelf.promote(workspace,
                "Lamp", "archetype", "make a lamp",
                300f, 1f, new float[]{300f, 150f, 150f}, "// lamp scad", null, T1);
        assertTrue(result.ok);
        assertNull(result.record.stlPath);
        ProjectShelf.ProjectRecord loaded = ProjectShelf.list(workspace).get(0);
        assertNull(loaded.stlPath);
        assertEquals("lamp/lamp.scad", loaded.scadPath);
    }

    @Test public void vanishedStlIsTreatedAsNoStl() throws Exception {
        File workspace = tempWorkspace();
        File ghost = new File(workspace, "not-really-there.stl");
        ProjectShelf.PromotionResult result = ProjectShelf.promote(workspace,
                "Lamp", "archetype", "make a lamp",
                300f, 1f, null, "// lamp scad", ghost, T1);
        assertTrue(result.ok);
        assertNull(result.record.stlPath);
        assertNull(result.record.dims);
    }

    @Test public void listAnswerNamesKindSizeAndDate() throws Exception {
        File workspace = tempWorkspace();
        ProjectShelf.promote(workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, new float[]{120f, 80f, 80f}, SCAD, null, T1);
        String answer = ProjectShelf.listAnswer(ProjectShelf.list(workspace));
        assertTrue(answer.contains("Rocket Ship"));
        assertTrue(answer.contains("composite"));
        assertTrue(answer.contains("120 x 80 x 80 mm"));
        assertTrue(answer.contains("reload my"));
        String empty = ProjectShelf.listAnswer(ProjectShelf.list(tempWorkspace()));
        assertTrue(empty.contains("shelf is empty"));
    }

    @Test public void findMatchPicksBestAndNewest() throws Exception {
        File workspace = tempWorkspace();
        ProjectShelf.promote(workspace, "Rocket Ship", "composite", "make a rocket ship",
                120f, 1f, null, "// v1", null, T1);
        ProjectShelf.promote(workspace, "Lamp", "archetype", "make a lamp",
                300f, 1f, null, "// lamp", null, T1 + 1000L);
        ProjectShelf.promote(workspace, "Rocket Ship", "composite", "make a rocket ship, taller",
                180f, 1f, null, "// v2", null, T1 + 2000L);
        List<ProjectShelf.ProjectRecord> records = ProjectShelf.list(workspace);
        assertEquals(3, records.size());
        ProjectShelf.ProjectRecord rocket = ProjectShelf.findMatch(records, "rocket");
        assertNotNull(rocket);
        assertEquals("the newest rocket wins", T1 + 2000L, rocket.timestampMs);
        assertNotNull(ProjectShelf.findMatch(records, "rocket ship"));
        assertNotNull(ProjectShelf.findMatch(records, "lamp"));
        assertNull("an unrelated name matches nothing — the honest no-match",
                ProjectShelf.findMatch(records, "helicopter"));
        assertNull(ProjectShelf.findMatch(records, ""));
        assertTrue(ProjectShelf.shelfNamesLine(records).contains("Lamp"));
    }

    @Test public void promotionFailureIsContainedNeverThrown() throws Exception {
        // The projects path blocked by a regular file: promotion
        // must come back as a stated failure, not an exception —
        // the delivered build it follows is unaffected either way.
        File workspace = tempWorkspace();
        File blocker = new File(workspace, ProjectShelf.PROJECTS_DIR_NAME);
        Files.write(blocker.toPath(), "not a folder".getBytes(StandardCharsets.UTF_8));
        ProjectShelf.PromotionResult result = ProjectShelf.promote(workspace,
                "Rocket", "composite", "make a rocket",
                120f, 1f, null, SCAD, null, T1);
        assertFalse(result.ok);
        assertNotNull(result.failureNote);
        assertNull(result.record);
    }

    @Test public void promoteRejectsEmptyInputsWithoutThrowing() throws Exception {
        File workspace = tempWorkspace();
        assertFalse(ProjectShelf.promote(workspace, "Rocket", "composite", "x",
                1f, 1f, null, null, null, T1).ok);
        assertFalse(ProjectShelf.promote(workspace, "Rocket", "composite", "x",
                1f, 1f, null, "   ", null, T1).ok);
        assertFalse(ProjectShelf.promote(null, "Rocket", "composite", "x",
                1f, 1f, null, SCAD, null, T1).ok);
        assertTrue("nothing was shelved by the rejected promotions",
                ProjectShelf.list(workspace).isEmpty());
    }

    @Test public void slugifyIsDeterministic() {
        assertEquals("rocket-ship", ProjectShelf.slugify("Rocket Ship!"));
        assertEquals("lamp", ProjectShelf.slugify("  Lamp  "));
        assertEquals("build", ProjectShelf.slugify(""));
        assertEquals("build", ProjectShelf.slugify(null));
        assertEquals("build", ProjectShelf.slugify("!!!"));
    }
}
