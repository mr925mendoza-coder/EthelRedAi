package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.*;

/**
 * JVM tests for v43's apprenticeship lookup (TeachLookup): when
 * the local agent meets an unknown, TEACH does the looking.
 *
 * Covered: unknown + key → one Gemini call, the answer distilled
 * through the learn gate and shelved with the gemini_lookup
 * stamp, and the local book answering from its own pages
 * afterward (with the Teach citation); a Gemini fall → stated,
 * nothing saved, and NO silent local hunting in the same breath;
 * no key → the pre-existing local guarded fetch, stated as the
 * fallback; a bad Gemini answer → refused by the learn gate,
 * nothing saved.
 */
public class TeachLookupTest {

    private static final String FIXTURE =
            "couch\tn\tnoun.artifact\tan upholstered seat for more than one person\tcouch,sofa,lounge\n";
    private static final long NOW = 1765065600000L;
    private static final String GOOD_DEFINITION =
            "a small nocturnal arboreal marsupial native to the eucalyptus "
                    + "forests of eastern Australia, feeding almost entirely on leaves";

    private static byte[] gzip(String text) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
            gz.write(text.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private static ReferenceDatabase loadedBook() throws Exception {
        ReferenceDatabase database = new ReferenceDatabase();
        database.loadFrom(new ByteArrayInputStream(gzip(FIXTURE)));
        return database;
    }

    private static File workspace() throws Exception {
        return Files.createTempDirectory("teach-lookup").toFile();
    }

    private static String joined(TeachLookup.Result result) {
        StringBuilder out = new StringBuilder();
        for (String line : result.lines) out.append(line).append('\n');
        return out.toString();
    }

    // --- Teach looks it up --------------------------------------------------------------

    @Test public void unknownWithKeyTeachLooksItUpAndShelvesIt() throws Exception {
        File root = workspace();
        ReferenceDatabase book = loadedBook();
        assertNull(book.lookup("koala"));
        AtomicBoolean localFetchRan = new AtomicBoolean(false);
        TeachLookup.Result result = TeachLookup.run(root, "koala", book,
                true,
                word -> TeachLookup.GeminiOutcome.answered(GOOD_DEFINITION),
                (word, dir) -> {
                    localFetchRan.set(true);
                    return ReferenceFetcher.FetchOutcome.failed("must not run");
                },
                NOW);
        assertTrue(joined(result), result.shelved);
        assertEquals("gemini", result.road);
        assertFalse("the local agent did not hunt for itself", localFetchRan.get());
        assertNotNull(result.row);
        assertTrue(result.row.source,
                result.row.source.startsWith(LearnedLibrary.SOURCE_TAG_GEMINI));
        assertTrue(joined(result),
                joined(result).contains("Teach (Gemini) looked up 'koala'"));
        // The store holds the row under the gemini stamp…
        assertEquals(1, LearnedLibrary.load(root).size());
        assertTrue(LearnedLibrary.load(root).get(0).source
                .startsWith("gemini_lookup"));
        // …and the local book answers from its own pages now,
        // citing Teach as the one who looked it up.
        String answer = book.defineAnswer("koala");
        assertNotNull(answer);
        assertTrue(answer, answer.contains("marsupial"));
        assertTrue(answer, answer.contains("Teach (Gemini) looked this one up for me"));
    }

    // --- a Gemini fall: stated, nothing saved, no silent hunting ---------------------------

    @Test public void geminiFallIsStatedAndNothingIsSaved() throws Exception {
        File root = workspace();
        ReferenceDatabase book = loadedBook();
        AtomicBoolean localFetchRan = new AtomicBoolean(false);
        TeachLookup.Result result = TeachLookup.run(root, "koala", book,
                true,
                word -> TeachLookup.GeminiOutcome.unavailable("couldn't reach Gemini (timeout)"),
                (word, dir) -> {
                    localFetchRan.set(true);
                    return ReferenceFetcher.FetchOutcome.failed("must not run");
                },
                NOW);
        assertFalse(result.shelved);
        assertEquals("gemini", result.road);
        assertTrue(joined(result),
                joined(result).contains("Teach couldn't look up 'koala'"));
        assertTrue(joined(result),
                joined(result).contains("did not go hunting on its own"));
        assertFalse("NO silent same-breath local hunting", localFetchRan.get());
        assertTrue(LearnedLibrary.load(root).isEmpty());
        assertNull(book.lookup("koala"));
    }

    // --- no key: the local guarded fetch, as before -----------------------------------------

    @Test public void noKeyRunsTheLocalGuardedFetchFallback() throws Exception {
        File root = workspace();
        ReferenceDatabase book = loadedBook();
        AtomicBoolean geminiRan = new AtomicBoolean(false);
        ReferenceLibrary.Entry fetched = new ReferenceLibrary.Entry();
        fetched.title = "Koala";
        fetched.key = "koala";
        fetched.definition = GOOD_DEFINITION;
        fetched.sourceName = "Wikipedia";
        TeachLookup.Result result = TeachLookup.run(root, "koala", book,
                false,
                word -> {
                    geminiRan.set(true);
                    return TeachLookup.GeminiOutcome.answered("must not be used");
                },
                (word, dir) -> ReferenceFetcher.FetchOutcome.entryOk(fetched),
                NOW);
        assertFalse("no key, no Gemini call", geminiRan.get());
        assertEquals("local-fetch", result.road);
        assertTrue(joined(result), result.shelved);
        assertTrue(joined(result),
                joined(result).contains("the local guarded fetch ran instead"));
        assertNotNull(result.row);
        assertTrue(result.row.source,
                result.row.source.startsWith(LearnedLibrary.SOURCE_TAG));
        assertFalse(result.row.source,
                result.row.source.startsWith(LearnedLibrary.SOURCE_TAG_GEMINI));
        String answer = book.defineAnswer("koala");
        assertNotNull(answer);
        assertTrue(answer, answer.contains("learned this one from the web"));
    }

    // --- a bad Teach answer is refused by the learn gate ---------------------------------------

    @Test public void badGeminiAnswerIsRefusedByTheLearnGate() throws Exception {
        File root = workspace();
        ReferenceDatabase book = loadedBook();
        TeachLookup.Result result = TeachLookup.run(root, "koala", book,
                true,
                word -> TeachLookup.GeminiOutcome.answered("a thing"),
                (word, dir) -> ReferenceFetcher.FetchOutcome.failed("must not run"),
                NOW);
        assertFalse(result.shelved);
        assertTrue(joined(result),
                joined(result).contains("The learn gate refused to shelve 'koala'"));
        assertTrue(LearnedLibrary.load(root).isEmpty());
        assertNull(book.lookup("koala"));
    }
}
