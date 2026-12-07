package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.14's self-growing library, store half: the
 * write-back decision (a learned row is distilled ONLY from a
 * successful guarded fetch with text worth keeping) and the
 * learned store itself (same TSV format + the source/date field,
 * dedup by word — re-learning updates, never duplicates).
 */
public class LearnedLibraryTest {

    private static ReferenceLibrary.Entry fetchedEntry(String title, String definition,
                                                       String summary, String... synonyms) {
        ReferenceLibrary.Entry entry = new ReferenceLibrary.Entry();
        entry.title = title;
        entry.key = ReferenceLibrary.normalizeKey(title);
        entry.definition = definition == null ? "" : definition;
        entry.summary = summary == null ? "" : summary;
        if (synonyms != null) {
            for (String synonym : synonyms) entry.synonyms.add(synonym);
        }
        entry.sourceName = "Wikipedia";
        return entry;
    }

    // --- the write-back decision ----------------------------------------------

    @Test public void failedFetchTeachesNothing() {
        assertNull(LearnedLibrary.distillFromOutcome("axolotl",
                ReferenceFetcher.FetchOutcome.failed("no reference came back"), "2026-12-06"));
        assertNull(LearnedLibrary.distillFromOutcome("axolotl", null, "2026-12-06"));
    }

    @Test public void emptyFetchTeachesNothing() {
        ReferenceLibrary.Entry empty = fetchedEntry("Axolotl", "", "");
        assertNull(LearnedLibrary.distillFromOutcome("axolotl",
                ReferenceFetcher.FetchOutcome.entryOk(empty), "2026-12-06"));
        assertNull(LearnedLibrary.distill("axolotl", null, "2026-12-06"));
    }

    @Test public void successfulFetchDistillsARow() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Axolotl", "",
                "The axolotl is a paedomorphic salamander native to Mexico. "
                        + "It retains its larval features throughout its life.",
                "mexican walking fish");
        LearnedLibrary.Row row = LearnedLibrary.distillFromOutcome(
                "axolotl", ReferenceFetcher.FetchOutcome.entryOk(fetched), "2026-12-06");
        assertNotNull(row);
        assertEquals("Axolotl", row.word);
        assertEquals("n", row.pos);
        assertEquals(LearnedLibrary.CATEGORY_WEB, row.category);
        // The definition is the summary's first sentence, distilled.
        assertEquals("The axolotl is a paedomorphic salamander native to Mexico.",
                row.definition);
        // Provenance: source tag + the learned date, in the 6th field.
        assertEquals("web_learned 2026-12-06", row.source);
        assertEquals("2026-12-06", row.learnedDate);
        // Keywords: the lookup word, the title, its words, fetched synonyms.
        assertTrue(row.synonyms.contains("axolotl"));
        assertTrue(row.synonyms.contains("Axolotl"));
        assertTrue(row.synonyms.contains("mexican walking fish"));
    }

    @Test public void fetchedDefinitionWinsOverSummary() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "a small herbivorous marsupial", "A much longer summary sentence.", new String[0]);
        LearnedLibrary.Row row = LearnedLibrary.distill("quokka", fetched, "2026-12-06");
        assertNotNull(row);
        assertEquals("a small herbivorous marsupial", row.definition);
    }

    @Test public void longDefinitionsAreDistilledConcise() {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 40; i++) longText.append("word").append(i).append(' ');
        ReferenceLibrary.Entry fetched = fetchedEntry("Verbose", longText.toString(), "");
        LearnedLibrary.Row row = LearnedLibrary.distill("verbose", fetched, "2026-12-06");
        assertNotNull(row);
        assertTrue("definition capped at the book's gloss size, was "
                        + row.definition.length(),
                row.definition.length() <= LearnedLibrary.MAX_DEFINITION_CHARS);
    }

    // --- the store ---------------------------------------------------------------

    @Test public void learnWritesAndReloads() throws Exception {
        File workspace = Files.createTempDirectory("learned-store").toFile();
        LearnedLibrary.Row row = new LearnedLibrary.Row("Axolotl", "n",
                LearnedLibrary.CATEGORY_WEB, "a paedomorphic salamander",
                java.util.Arrays.asList("axolotl", "mexican walking fish"),
                "web_learned 2026-12-06");
        LearnedLibrary.LearnResult result = LearnedLibrary.learn(workspace, row);
        assertTrue(result.ok);
        assertEquals(1, result.totalRows);
        assertFalse(result.updatedExisting);
        assertTrue(LearnedLibrary.storeFile(workspace).isFile());

        List<LearnedLibrary.Row> loaded = LearnedLibrary.load(workspace);
        assertEquals(1, loaded.size());
        assertEquals("Axolotl", loaded.get(0).word);
        assertEquals("a paedomorphic salamander", loaded.get(0).definition);
        assertEquals("2026-12-06", loaded.get(0).learnedDate);
        assertTrue(loaded.get(0).synonyms.contains("mexican walking fish"));
    }

    @Test public void relearningUpdatesNeverDuplicates() throws Exception {
        File workspace = Files.createTempDirectory("learned-update").toFile();
        LearnedLibrary.learn(workspace, new LearnedLibrary.Row("Axolotl", "n",
                LearnedLibrary.CATEGORY_WEB, "first version",
                java.util.Arrays.asList("axolotl"), "web_learned 2026-12-06"));
        LearnedLibrary.LearnResult second = LearnedLibrary.learn(workspace,
                new LearnedLibrary.Row("axolotl", "n", LearnedLibrary.CATEGORY_WEB,
                        "second version", java.util.Arrays.asList("axolotl"),
                        "web_learned 2026-12-07"));
        assertTrue(second.ok);
        assertTrue("re-learning the same word is an update", second.updatedExisting);
        assertEquals("the store still holds ONE row for the word", 1, second.totalRows);
        List<LearnedLibrary.Row> loaded = LearnedLibrary.load(workspace);
        assertEquals(1, loaded.size());
        assertEquals("second version", loaded.get(0).definition);
        assertEquals("2026-12-07", loaded.get(0).learnedDate);
    }

    @Test public void tsvRoundTripKeepsTheSixthField() {
        LearnedLibrary.Row row = new LearnedLibrary.Row("Quokka", "n",
                LearnedLibrary.CATEGORY_WEB, "a small marsupial",
                java.util.Arrays.asList("quokka", "setonix"), "web_learned 2026-12-06");
        String line = row.toTsvLine();
        assertEquals("six tab-separated fields", 6, line.split("\t", -1).length);
        LearnedLibrary.Row parsed = LearnedLibrary.Row.fromTsvLine(line);
        assertNotNull(parsed);
        assertEquals("Quokka", parsed.word);
        assertEquals("a small marsupial", parsed.definition);
        assertEquals("web_learned 2026-12-06", parsed.source);
        assertNull("malformed lines are skipped, never fatal",
                LearnedLibrary.Row.fromTsvLine("only\tthree\tfields"));
        assertNull(LearnedLibrary.Row.fromTsvLine(""));
    }

    @Test public void missingStoreLoadsEmpty() throws Exception {
        File workspace = Files.createTempDirectory("learned-empty").toFile();
        assertTrue(LearnedLibrary.load(workspace).isEmpty());
        LearnedLibrary.LearnResult failed =
                LearnedLibrary.learn(workspace, null);
        assertFalse(failed.ok);
        assertNotNull(failed.failureNote);
    }
}
