package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.11 "she knows shapes": the three defects Mar hit
 * on his phone — the shelf speech for basic shapes, the dictionary
 * without pictures, and the web fetch that could kill the job.
 *
 *  - Primitive routing: basic shapes resolve natively, never via the
 *    library / network / unknown-thing path.
 *  - Primitive + composite SCAD generation from primitives.
 *  - Tile coverage: every dictionary word (primitive, composite,
 *    archetype) carries a definition and a built-in tile, and every
 *    tile file actually exists in the bundled assets.
 *  - Fetch resilience: a fetcher that throws still yields a
 *    completed, honest outcome object.
 */
public class SheKnowsShapesTest {

    // --- primitive routing ---------------------------------------------------

    @Test public void circleResolvesNatively() {
        PrimitiveShapes.Shape shape = PrimitiveShapes.match("make a circle");
        assertNotNull("a circle is a native shape, not a lookup", shape);
        assertEquals("circle", shape.id);
        assertEquals("circle", PrimitiveShapes.match("Make me a CIRCLE!").id);
        assertEquals("circle", PrimitiveShapes.match("draw a disc").id);
    }

    @Test public void primitiveSynonymsLandOnTheirShapes() {
        assertEquals("torus", PrimitiveShapes.match("make a donut").id);
        assertEquals("torus", PrimitiveShapes.match("make a doughnut").id);
        assertEquals("sphere", PrimitiveShapes.match("make a ball").id);
        assertEquals("sphere", PrimitiveShapes.match("make a globe").id);
        assertEquals("tube", PrimitiveShapes.match("make a pipe").id);
        assertEquals("tube", PrimitiveShapes.match("make a hollow cylinder").id);
        assertEquals("cylinder", PrimitiveShapes.match("make a cylinder").id);
        assertEquals("half-circle", PrimitiveShapes.match("make a half circle").id);
        assertEquals("half-circle", PrimitiveShapes.match("make a semicircle").id);
        assertEquals("ring", PrimitiveShapes.match("make a washer").id);
        assertEquals("box", PrimitiveShapes.match("make a block").id);
    }

    @Test public void nonShapesDoNotMatchPrimitives() {
        assertNull(PrimitiveShapes.match("make a lamp"));
        assertNull(PrimitiveShapes.match("make a rocket ship"));
        assertNull(PrimitiveShapes.match("open the gallery"));
        assertNull(PrimitiveShapes.match(null));
        assertNull(PrimitiveShapes.match(""));
    }

    @Test public void shapeWordsCountAsNewThingsForCorrections() {
        assertTrue(RenderSession.mentionsNewThing("no, make a circle instead"));
        assertTrue(RenderSession.mentionsNewThing("no, build a rocket ship instead"));
        assertFalse(RenderSession.mentionsNewThing("no, taller"));
    }

    // --- SCAD generation -------------------------------------------------------

    @Test public void primitiveScadIsRealGeometry() {
        String circle = PrimitiveShapes.buildScad(PrimitiveShapes.byId("circle"), 0f, 1f);
        assertTrue(circle.contains("cylinder("));
        assertTrue(circle.contains("height_mm"));

        String torus = PrimitiveShapes.buildScad(PrimitiveShapes.byId("torus"), 0f, 1f);
        assertTrue(torus.contains("rotate_extrude"));

        String heart = PrimitiveShapes.buildScad(PrimitiveShapes.byId("heart"), 0f, 1f);
        assertTrue(heart.contains("polygon("));
        assertTrue(heart.contains("linear_extrude"));

        String tube = PrimitiveShapes.buildScad(PrimitiveShapes.byId("tube"), 0f, 1f);
        assertTrue("a tube is hollow", tube.contains("difference()"));

        for (PrimitiveShapes.Shape shape : PrimitiveShapes.all()) {
            String scad = PrimitiveShapes.buildScad(shape, shape.typicalHeightMm, 1f);
            assertFalse("scad must be non-empty for " + shape.id, scad.trim().isEmpty());
            assertFalse("no foreign colors in " + shape.id, scad.contains("color("));
            float[] dims = PrimitiveShapes.dimensions(shape, shape.typicalHeightMm, 1f);
            assertEquals(shape.typicalHeightMm, dims[0], 0.01f);
            assertEquals(shape.typicalWidthMm, dims[1], 0.01f);
            assertEquals(shape.typicalDepthMm, dims[2], 0.01f);
        }
    }

    @Test public void compositeScadIsComposedFromPrimitives() {
        String rocket = CompositeBuilds.buildScad(CompositeBuilds.byId("rocket"), 0f, 1f);
        assertTrue("rocket body is a cylinder", rocket.contains("cylinder("));
        assertTrue("rocket porthole is a torus", rocket.contains("torus("));
        assertTrue("rocket fins are boxes", rocket.contains("cube(["));

        String house = CompositeBuilds.buildScad(CompositeBuilds.byId("house"), 0f, 1f);
        assertTrue("house has a prism roof", house.contains("linear_extrude"));
        assertTrue("house door is a cut", house.contains("difference()"));

        assertEquals("rocket", CompositeBuilds.match("let's make a rocket ship").id);
        assertEquals("rocket", CompositeBuilds.match("make a spaceship").id);
        assertEquals("mug", CompositeBuilds.match("make a coffee mug").id);
        assertNull(CompositeBuilds.match("make a lamp"));

        for (CompositeBuilds.Build build : CompositeBuilds.all()) {
            String scad = CompositeBuilds.buildScad(build, build.typicalHeightMm, 1f);
            assertFalse("scad must be non-empty for " + build.id, scad.trim().isEmpty());
            assertFalse("no foreign colors in " + build.id, scad.contains("color("));
        }
    }

    // --- dictionary + tiles ----------------------------------------------------

    private static File tilesDir() {
        String[] candidates = {
                "src/main/assets/reference_tiles",
                "app/src/main/assets/reference_tiles",
                "../app/src/main/assets/reference_tiles",
                "../../app/src/main/assets/reference_tiles",
        };
        for (String candidate : candidates) {
            File dir = new File(candidate);
            if (dir.isDirectory()) return dir;
        }
        // Walk up from the working dir looking for the assets folder.
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 5 && dir != null; i++) {
            File found = new File(dir, "app/src/main/assets/reference_tiles");
            if (found.isDirectory()) return found;
            found = new File(dir, "src/main/assets/reference_tiles");
            if (found.isDirectory()) return found;
            dir = dir.getParentFile();
        }
        return null;
    }

    @Test public void everyDictionaryWordHasADefinitionAndATile() {
        for (PrimitiveShapes.Shape shape : PrimitiveShapes.all()) {
            assertFalse("definition for " + shape.id, shape.definition.isEmpty());
            assertNotNull("tile for " + shape.id, shape.tileAssetPath());
        }
        for (CompositeBuilds.Build build : CompositeBuilds.all()) {
            assertFalse("definition for " + build.id, build.definition.isEmpty());
            assertNotNull("tile for " + build.id, build.tileAssetPath());
        }
        for (ReferenceLibrary.Entry seed : ReferenceLibrary.seedEntries()) {
            assertFalse("definition for " + seed.key, seed.definition.isEmpty());
            assertNotNull("tile for archetype " + seed.key, seed.tileAssetPath);
            assertEquals("a tile-bearing seed reports the built-in tile state",
                    ReferenceLibrary.PICTURE_TILE, seed.pictureState());
            assertNull("tiles never pretend to be a fetched picture file", seed.pictureFileName);
        }
    }

    @Test public void everyTileFileExistsInTheBundledAssets() {
        File dir = tilesDir();
        assertNotNull("reference_tiles assets dir must be findable from the test working dir", dir);
        assertEquals("36 bundled tiles", 36, ReferenceTiles.tileFiles().size());
        for (String file : ReferenceTiles.tileFiles()) {
            assertTrue("tile bundled: " + file, new File(dir, file).isFile());
        }
        File[] pngs = dir.listFiles((d, name) -> name.endsWith(".png"));
        assertNotNull(pngs);
        assertEquals("exactly the 36 tiles ship", 36, pngs.length);
    }

    @Test public void builtInDictionaryEntriesCarryTiles() {
        ReferenceLibrary.Entry circle = ReferenceLibrary.builtInEntry("circle");
        assertNotNull(circle);
        assertEquals("circle", circle.key);
        assertFalse(circle.definition.isEmpty());
        assertEquals(ReferenceLibrary.PICTURE_TILE, circle.pictureState());
        assertTrue(circle.tileAssetPath.endsWith("circle.png"));

        ReferenceLibrary.Entry rocket = ReferenceLibrary.builtInEntry("rocket ship");
        assertNotNull(rocket);
        assertEquals("rocket", rocket.key);
        assertEquals(ReferenceLibrary.PICTURE_TILE, rocket.pictureState());

        assertNull(ReferenceLibrary.builtInEntry("helicopter"));
        assertNull(ReferenceLibrary.builtInEntry(null));
    }

    // --- fetch resilience ------------------------------------------------------

    @Test public void aThrowingFetcherStillYieldsACompletedOutcome() {
        ReferenceFetcher.FetchOutcome outcome = ReferenceFetcher.fetchEntryGuarded(
                "giraffe", null,
                (thing, dir) -> { throw new OutOfMemoryError("simulated fetch blowup"); });
        assertNotNull("the job always gets an outcome object", outcome);
        assertFalse(outcome.hasEntry());
        assertNotNull("the failure is stated, not swallowed", outcome.failureNote);
        assertTrue(outcome.failureNote.contains("failed"));
    }

    @Test public void anEmptyFetchIsAnHonestFailureOutcome() {
        ReferenceFetcher.FetchOutcome outcome = ReferenceFetcher.fetchEntryGuarded(
                "giraffe", null, (thing, dir) -> null);
        assertFalse(outcome.hasEntry());
        assertNotNull(outcome.failureNote);
        assertTrue(outcome.failureNote.contains("no reference came back"));
    }

    @Test public void aWorkingFetcherPassesItsEntryThrough() {
        ReferenceLibrary.Entry entry = new ReferenceLibrary.Entry();
        entry.key = "giraffe";
        entry.title = "Giraffe";
        ReferenceFetcher.FetchOutcome outcome = ReferenceFetcher.fetchEntryGuarded(
                "giraffe", null, (thing, dir) -> entry);
        assertTrue(outcome.hasEntry());
        assertEquals("giraffe", outcome.entry.key);
        assertNull(outcome.failureNote);
    }

    @Test public void aThrowingPictureFetchStillYieldsAnOutcome() {
        ReferenceFetcher.FetchOutcome outcome = ReferenceFetcher.fetchPictureGuarded(
                new ReferenceLibrary.Entry(), null,
                (entry, dir) -> { throw new RuntimeException("network died"); });
        assertFalse(outcome.pictureFetched);
        assertNotNull(outcome.failureNote);
    }

    // --- shape-kind sessions -----------------------------------------------------

    @Test public void shapeSessionsRoundTripAndValidate() throws Exception {
        RenderSession session = new RenderSession();
        session.kind = RenderSession.KIND_PRIMITIVE;
        session.shapeId = "circle";
        session.entryKey = "circle";
        session.title = "Circle";
        session.heightMm = 4f;
        session.widthScale = 1f;
        session.dimensionSource = "typical";
        session.lastInstruction = "make a circle";
        RenderSession back = RenderSession.fromJson(session.toJson());
        assertNotNull(back);
        assertTrue(back.isShapeKind());
        assertEquals("circle", back.shapeId);
        assertEquals("Circle", back.title);

        RenderSession broken = new RenderSession();
        broken.kind = RenderSession.KIND_COMPOSITE;
        broken.heightMm = 100f;
        assertNull("a shape session without a shape id is not a session",
                RenderSession.fromJson(broken.toJson()));
    }
}
