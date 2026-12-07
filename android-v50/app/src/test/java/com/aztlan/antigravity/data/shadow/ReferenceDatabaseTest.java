package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.12 "the whole library": the bundled WordNet
 * reference database (dictionary + thesaurus + encyclopedia), the
 * every-word-gets-a-tile rule, the ladder's routing decisions at the
 * pure layer, and the dictionary-duty answer composition.
 *
 * The fixture mirrors the shipped TSV format exactly (word, pos,
 * category, gloss, comma-separated synonyms). One test also parses
 * the REAL bundled asset end to end and pins its word count.
 */
public class ReferenceDatabaseTest {

    private static final String FIXTURE =
            "pyramid\tn\tnoun.artifact\ta massive monument with a square base and four triangular sides\tpyramid,great pyramid,pyramids of egypt\n"
            + "automobile\tn\tnoun.artifact\ta motor vehicle with four wheels\tcar,auto,automobile,machine,motorcar\n"
            + "motorcar\tn\tnoun.artifact\ta motor vehicle with four wheels\tcar,auto,automobile,machine,motorcar\n"
            + "car\tn\tnoun.artifact\ta conveyance for passengers or freight on a cable railway\tcable car,car\n"
            + "waterfall\tn\tnoun.object\ta steep descent of the water of a river\twaterfall,falls\n"
            + "dog\tn\tnoun.animal\ta member of the genus Canis that has been domesticated\tdog,domestic dog\n"
            + "couch\tn\tnoun.artifact\tan upholstered seat for more than one person\tcouch,sofa,lounge\n"
            + "hammer\tn\tnoun.artifact\ta hand tool with a heavy rigid head and a handle\thammer\n"
            + "banana\tn\tnoun.food\tan elongated curved tropical fruit\tbanana\n"
            + "wolf\tn\tnoun.animal\ta wild carnivorous mammal of the dog family\twolf\n";

    private static byte[] gzip(String text) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static ReferenceDatabase loadedFixture() throws Exception {
        ReferenceDatabase database = new ReferenceDatabase();
        database.loadFrom(new ByteArrayInputStream(gzip(FIXTURE)));
        return database;
    }

    private static File assetsDir() {
        String[] candidates = {
                "src/main/assets",
                "app/src/main/assets",
                "../app/src/main/assets",
                "../../app/src/main/assets",
        };
        for (String candidate : candidates) {
            File dir = new File(candidate);
            if (dir.isDirectory()) return dir;
        }
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 5 && dir != null; i++) {
            File found = new File(dir, "app/src/main/assets");
            if (found.isDirectory()) return found;
            found = new File(dir, "src/main/assets");
            if (found.isDirectory()) return found;
            dir = dir.getParentFile();
        }
        return null;
    }

    // --- parse + lookup --------------------------------------------------------

    @Test public void parsesFixtureAndReportsReady() throws Exception {
        ReferenceDatabase database = loadedFixture();
        assertEquals(ReferenceDatabase.State.READY, database.lookupStatus().state);
        assertEquals(10, database.wordCount());
        assertTrue(database.lookupStatus().spokenLine().contains("10 words"));
    }

    @Test public void lookupFindsHeadwordsWithPluralTolerance() throws Exception {
        ReferenceDatabase database = loadedFixture();
        ReferenceDatabase.Entry pyramid = database.lookup("pyramid");
        assertNotNull(pyramid);
        assertEquals("noun.artifact", pyramid.category);
        assertTrue(pyramid.definition.contains("square base and four triangular sides"));
        assertNotNull("plural tolerance", database.lookup("pyramids"));
        assertNotNull("case tolerance", database.lookup("Pyramid"));
        assertNotNull("multi-word headword phrase via synonym",
                database.lookup("great pyramid"));
    }

    @Test public void synonymLandsOnCanonicalEntry() throws Exception {
        ReferenceDatabase database = loadedFixture();
        ReferenceDatabase.Resolution sofa = database.resolve("sofa");
        assertNotNull(sofa);
        assertFalse("sofa is not itself a headword in the fixture", sofa.direct);
        assertEquals("couch", sofa.canonicalWord);
        assertEquals("couch", sofa.entry.word);
        ReferenceDatabase.Resolution direct = database.resolve("couch");
        assertTrue(direct.direct);
    }

    @Test public void missingWordResolvesNull() throws Exception {
        ReferenceDatabase database = loadedFixture();
        assertNull(database.resolve("flibbertigibbet"));
        assertNull(database.lookup("flibbertigibbet"));
        assertFalse(database.knows("flibbertigibbet"));
    }

    @Test public void corruptStreamFailsStatedAndNeverThrows() {
        ReferenceDatabase database = new ReferenceDatabase();
        assertEquals(ReferenceDatabase.State.NOT_LOADED, database.lookupStatus().state);
        database.loadFrom(new ByteArrayInputStream("this is not gzip".getBytes(StandardCharsets.UTF_8)));
        ReferenceDatabase.Status status = database.lookupStatus();
        assertEquals(ReferenceDatabase.State.FAILED, status.state);
        assertFalse(status.failureReason.isEmpty());
        assertNull("a failed database answers nothing", database.lookup("pyramid"));
        assertTrue(status.spokenLine().contains("didn't load"));
    }

    // --- tile resolution: specific, category, generic — never none --------------

    @Test public void everyFixtureEntryResolvesSomeTile() throws Exception {
        ReferenceDatabase database = loadedFixture();
        for (String word : new String[]{"pyramid", "automobile", "motorcar", "car",
                "waterfall", "dog", "couch", "hammer", "banana", "wolf"}) {
            ReferenceDatabase.Entry entry = database.lookup(word);
            assertNotNull(entry);
            String tile = ReferenceTiles.assetPathForEntry(entry);
            assertNotNull("tile for " + word, tile);
            assertTrue("tile path for " + word, tile.endsWith(".png"));
        }
    }

    @Test public void tileResolutionOrderIsSpecificThenCategoryThenGeneric() throws Exception {
        ReferenceDatabase database = loadedFixture();
        // Specific: the word's own drawing.
        assertEquals("reference_tiles/pyramid.png",
                ReferenceTiles.assetPathForEntry(database.lookup("pyramid")));
        assertEquals("dictionary_tiles/dog.png",
                ReferenceTiles.assetPathForEntry(database.lookup("dog")));
        assertEquals("dictionary_tiles/hammer.png",
                ReferenceTiles.assetPathForEntry(database.lookup("hammer")));
        // Category: banana has no own tile; noun.food borrows the apple tile.
        assertEquals("dictionary_tiles/apple.png",
                ReferenceTiles.assetPathForEntry(database.lookup("banana")));
        // Category: wolf has no own tile; noun.animal borrows the dog tile.
        assertEquals("dictionary_tiles/dog.png",
                ReferenceTiles.assetPathForEntry(database.lookup("wolf")));
        // Generic: noun.object has no category tile — the object tile answers.
        assertEquals("dictionary_tiles/object_generic.png",
                ReferenceTiles.assetPathForEntry(database.lookup("waterfall")));
        // Synonym pass: a word whose synonym carries a tile.
        ReferenceDatabase.Entry hound = new ReferenceDatabase.Entry(
                "hound", "n", "noun.animal", "a dog used for hunting",
                Arrays.asList("hound", "dog"));
        assertEquals("dictionary_tiles/dog.png", ReferenceTiles.assetPathForEntry(hound));
    }

    @Test public void fiftyOneTilesShipAcrossBothFolders() {
        assertEquals(15, ReferenceTiles.dictionaryTileFiles().size());
        assertEquals(51, ReferenceTiles.totalTileFileCount());
        File assets = assetsDir();
        assertNotNull("assets dir must be findable from the test working dir", assets);
        File dictDir = new File(assets, "dictionary_tiles");
        assertTrue(dictDir.isDirectory());
        for (String file : ReferenceTiles.dictionaryTileFiles()) {
            assertTrue("dictionary tile bundled: " + file, new File(dictDir, file).isFile());
        }
        File[] pngs = dictDir.listFiles((d, name) -> name.endsWith(".png"));
        assertNotNull(pngs);
        assertEquals("exactly the 15 dictionary tiles ship", 15, pngs.length);
    }

    // --- the ladder's routing decisions (pure layer) ------------------------------

    @Test public void synonymIndexRoutesMotorcarToTheCarComposite() throws Exception {
        ReferenceDatabase database = loadedFixture();
        // "motorcar" is in NO build layer's own synonym list — only the
        // database's thesaurus connects it to "car".
        assertNull(CompositeBuilds.match("motorcar"));
        String expanded = database.expandedText("motorcar");
        assertNotNull(expanded);
        CompositeBuilds.Build build = CompositeBuilds.match(expanded);
        assertNotNull("the database expansion must reach the car composite", build);
        assertEquals("car", build.id);
    }

    @Test public void knownButUnbuildableWordTakesTheKnowledgeablePath() throws Exception {
        ReferenceDatabase database = loadedFixture();
        // waterfall: in the database, on no build shelf anywhere.
        assertNotNull(database.resolve("waterfall"));
        String expanded = database.expandedText("waterfall");
        assertNull(PrimitiveShapes.match(expanded));
        assertNull(CompositeBuilds.match(expanded));
        assertNull(StandardProfiles.detectArchetype(expanded));
        String answer = database.knownWordAnswer("waterfall", database.lookup("waterfall"));
        assertTrue(answer.contains("steep descent of the water of a river"));
        assertTrue(answer.contains("object_generic.png"));
        assertTrue(answer.contains("don't have a build profile"));
        assertFalse("the knowledgeable path never uses the shelf speech",
                answer.contains("standard shelf"));
    }

    @Test public void absentWordIsTheOnlyFallbackCase() throws Exception {
        ReferenceDatabase database = loadedFixture();
        assertNull("absent from the database entirely -> fallback may fire",
                database.resolve("flibbertigibbet"));
        assertNotNull("present in the database -> fallback may NOT fire",
                database.resolve("waterfall"));
    }

    // --- dictionary duties ---------------------------------------------------------

    @Test public void dictionaryDutyAnswersCompose() throws Exception {
        ReferenceDatabase database = loadedFixture();
        String define = database.defineAnswer("pyramid");
        assertNotNull(define);
        assertTrue(define.contains("a massive monument with a square base"));
        assertTrue(define.contains("noun.artifact"));
        assertTrue(define.contains("reference_tiles/pyramid.png"));
        String synonyms = database.synonymAnswer("automobile");
        assertNotNull(synonyms);
        assertTrue(synonyms.contains("motorcar"));
        assertTrue(synonyms.contains("car"));
        assertTrue(database.statusAnswer().contains("10 words"));
        assertNull(database.defineAnswer("flibbertigibbet"));
        assertNull(database.synonymAnswer("flibbertigibbet"));
        String unknown = database.unknownWordAnswer("flibbertigibbet");
        assertTrue(unknown.contains("147,806"));
        assertTrue(unknown.contains("isn't in my reference library"));
    }

    // --- the real bundled database ---------------------------------------------------

    @Test public void theRealBundledDatabaseParsesWhole() throws Exception {
        File assets = assetsDir();
        assertNotNull(assets);
        File dbFile = new File(assets, "reference_db.tsv.gz");
        assertTrue("the database asset ships", dbFile.isFile());
        assertEquals("the shipped database is the prepared file",
                4903931L, dbFile.length());
        ReferenceDatabase database = new ReferenceDatabase();
        try (FileInputStream in = new FileInputStream(dbFile)) {
            database.loadFrom(in);
        }
        assertEquals(ReferenceDatabase.State.READY, database.lookupStatus().state);
        assertEquals(ReferenceDatabase.SHIPPED_WORD_COUNT, database.wordCount());
        ReferenceDatabase.Entry pyramid = database.lookup("pyramid");
        assertNotNull(pyramid);
        assertTrue(pyramid.definition.startsWith("a massive monument"));
        assertNotNull(database.lookup("waterfall"));
        assertNotNull(database.lookup("hammer"));
        assertTrue(database.lookup("hammer").definition.contains("hand tool"));
        assertTrue(database.defineAnswer("waterfall").contains("noun.object"));
    }
}
