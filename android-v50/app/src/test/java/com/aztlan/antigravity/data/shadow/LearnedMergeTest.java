package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.14's learned merge into the reference database:
 * a learned word the bundled book lacks becomes a full entry
 * (flagged, dated, labeled in her answers); a learned word the book
 * HAS only enriches the synonym index — the bundled definition
 * stays primary; re-learning updates; and her status reports the
 * bundled and learned counts separately.
 */
public class LearnedMergeTest {

    private static final String FIXTURE =
            "couch\tn\tnoun.artifact\tan upholstered seat for more than one person\tcouch,sofa,lounge\n"
            + "waterfall\tn\tnoun.object\ta steep descent of the water of a river\twaterfall,falls\n";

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

    private static LearnedLibrary.Row learnedRow(String word, String definition,
                                                 String date, String... synonyms) {
        return new LearnedLibrary.Row(word, "n", LearnedLibrary.CATEGORY_WEB,
                definition, Arrays.asList(synonyms), "web_learned " + date);
    }

    @Test public void learnedNewWordBecomesAFullEntry() throws Exception {
        ReferenceDatabase database = loadedFixture();
        assertNull(database.lookup("axolotl"));
        boolean merged = database.learnEntry(learnedRow("Axolotl",
                "a paedomorphic salamander native to Mexico", "2026-12-06",
                "axolotl", "mexican walking fish"));
        assertTrue(merged);
        ReferenceDatabase.Entry entry = database.lookup("axolotl");
        assertNotNull(entry);
        assertTrue(entry.learned);
        assertEquals("2026-12-06", entry.learnedDate);
        assertEquals("a paedomorphic salamander native to Mexico", entry.definition);
        assertEquals(1, database.learnedCount());
        // And its keywords resolve to it.
        assertNotNull(database.resolve("mexican walking fish"));
    }

    @Test public void learnedDefinitionAnswerSaysSo() throws Exception {
        ReferenceDatabase database = loadedFixture();
        database.learnEntry(learnedRow("Axolotl",
                "a paedomorphic salamander native to Mexico", "2026-12-06", "axolotl"));
        String answer = database.defineAnswer("axolotl");
        assertNotNull(answer);
        assertTrue(answer.contains("learned this one from the web on 2026-12-06"));
        assertTrue(answer.contains("learned library"));
        // A learned word still resolves a tile — the generic one.
        assertTrue(answer.contains("dictionary_tiles/object_generic.png"));
        // Bundled answers carry NO learned label.
        String bundled = database.defineAnswer("waterfall");
        assertNotNull(bundled);
        assertFalse(bundled.contains("learned this one from the web"));
    }

    @Test public void learnedKnownWordAnswerSaysSo() throws Exception {
        ReferenceDatabase database = loadedFixture();
        database.learnEntry(learnedRow("Axolotl",
                "a paedomorphic salamander native to Mexico", "2026-12-06", "axolotl"));
        String answer = database.knownWordAnswer("axolotl", database.lookup("axolotl"));
        assertTrue(answer.contains("learned this one from the web on 2026-12-06"));
        assertTrue(answer.contains("don't have a build profile"));
    }

    @Test public void bundledDefinitionStaysPrimaryWhenEnriched() throws Exception {
        ReferenceDatabase database = loadedFixture();
        String bundledDefinition = database.lookup("couch").definition;
        database.learnEntry(learnedRow("couch",
                "A WEB DEFINITION THAT MUST NOT WIN", "2026-12-06", "couch", "settee"));
        ReferenceDatabase.Entry couch = database.lookup("couch");
        assertEquals("the bundled definition stays primary", bundledDefinition, couch.definition);
        assertFalse("the entry itself is still the bundled one", couch.learned);
        // But the learned keyword now resolves to the bundled entry.
        ReferenceDatabase.Resolution settee = database.resolve("settee");
        assertNotNull("the learned synonym enriched the index", settee);
        assertEquals("couch", settee.canonicalWord);
        assertFalse(settee.direct);
        assertEquals(1, database.learnedCount());
    }

    @Test public void relearningUpdatesTheLearnedEntry() throws Exception {
        ReferenceDatabase database = loadedFixture();
        database.learnEntry(learnedRow("Axolotl", "first version", "2026-12-06", "axolotl"));
        database.learnEntry(learnedRow("Axolotl", "second version", "2026-12-07", "axolotl"));
        assertEquals("second version", database.lookup("axolotl").definition);
        assertEquals("2026-12-07", database.lookup("axolotl").learnedDate);
        assertEquals("still one learned word", 1, database.learnedCount());
    }

    @Test public void statusReportsBundledAndLearnedSeparately() throws Exception {
        ReferenceDatabase database = loadedFixture();
        String before = database.statusAnswer();
        assertTrue(before.contains("2 words in my bundled books"));
        assertTrue(before.contains("plus 0 words I've learned from the web and kept"));
        database.learnEntry(learnedRow("Axolotl", "a salamander", "2026-12-06", "axolotl"));
        database.learnEntry(learnedRow("couch", "enrichment only", "2026-12-06", "couch"));
        String after = database.statusAnswer();
        assertTrue(after.contains("2 words in my bundled books"));
        assertTrue(after.contains("plus 2 words I've learned from the web and kept"));
        assertEquals(2, database.lookupStatus().learnedCount);
        assertEquals("the bundled count is untouched by learning", 2, database.wordCount());
    }

    @Test public void mergeAtLoadFromTheStoreStream() throws Exception {
        ReferenceDatabase database = loadedFixture();
        String store = "Axolotl\tn\tweb.learned\ta paedomorphic salamander\taxolotl"
                + "\tweb_learned 2026-12-06\n"
                + "garbage line without fields\n";
        int held = database.mergeLearned(LearnedLibrary.parse(
                new ByteArrayInputStream(store.getBytes(StandardCharsets.UTF_8))));
        assertEquals(1, held);
        assertNotNull(database.lookup("axolotl"));
        assertTrue(database.lookup("axolotl").learned);
    }

    @Test public void learnBeforeReadyIsRefusedButKeptForLater() throws Exception {
        ReferenceDatabase database = new ReferenceDatabase();
        assertFalse("a book that hasn't loaded can't grow in memory",
                database.learnEntry(learnedRow("Axolotl", "a salamander",
                        "2026-12-06", "axolotl")));
        assertEquals(0, database.learnedCount());
        assertEquals("merging into an unloaded book is a no-op",
                0, database.mergeLearned(Collections.singletonList(
                        learnedRow("Axolotl", "a salamander", "2026-12-06", "axolotl"))));
    }
}
