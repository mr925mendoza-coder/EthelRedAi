package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * JVM tests for v12.15's LEARN GATE (SelfCheck.gateLearn): the
 * checklist a fetched word must pass before the learned library
 * may keep it — substantive definition, not the word itself, no
 * fetch-failure text, six clean fields — plus Mar's law on a
 * fail: ONE bounded auto-retry (the distillation re-derived from
 * the same fetched data), then a stated skip. A word already
 * known with an equal-or-better definition is a pass with no
 * write, never a failure.
 */
public class SelfCheckLearnGateTest {

    private static final String DATE = "2026-12-06";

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

    private static final SelfCheck.KnownLookup KNOWS_NOTHING = word -> null;

    private static SelfCheck.KnownLookup knows(String word, String definition) {
        return candidate -> word.equalsIgnoreCase(candidate) ? definition : null;
    }

    // --- the pass -----------------------------------------------------------------

    @Test public void substantiveDefinitionIsKept() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "a small herbivorous marsupial native to rocky areas", "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.WRITE, gate.outcome);
        assertNotNull(gate.row);
        assertEquals("a small herbivorous marsupial native to rocky areas",
                gate.row.definition);
        assertFalse(gate.retried);
        assertTrue(gate.report.allPass());
    }

    @Test public void fieldsSurviveCleaningWithTabsAndNewlines() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Emu",
                "a large flightless bird\nthat lives\tin open grasslands and eats seeds", "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("emu", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.WRITE, gate.outcome);
        assertEquals(6, gate.row.toTsvLine().split("\t", -1).length);
        assertFalse(gate.row.definition.contains("\n"));
        assertFalse(gate.row.definition.contains("\t"));
    }

    // --- the fails, and the stated skip --------------------------------------------

    @Test public void fetchFailureTextIsNotKept() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "No reference came back for 'quokka' (no connection, or no reference page for it)",
                "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.SKIP, gate.outcome);
        assertNull(gate.row);
        assertNotNull(gate.reason);
        assertTrue("the skip names the failure text: " + gate.reason,
                gate.reason.contains("no reference came back"));
    }

    @Test public void tooShortDefinitionIsNotKept() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "a small marsupial", "A small marsupial.");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.SKIP, gate.outcome);
        assertTrue("the retry ran before the skip", gate.retried);
        assertTrue("the skip names the substance check: " + gate.reason,
                gate.reason.contains("substantive"));
    }

    @Test public void definitionThatOnlyRepeatsTheWordIsNotKept() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Echo", "echo", "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("echo", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.SKIP, gate.outcome);
        boolean itemFailed = false;
        for (SelfCheck.Item item : gate.report.items) {
            if (item.label.contains("not just the word") && !item.pass) itemFailed = true;
        }
        assertTrue("the checklist names the repeat-the-word failure", itemFailed);
    }

    @Test public void nullFetchSkips() {
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", null, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.SKIP, gate.outcome);
        assertNotNull(gate.reason);
    }

    // --- already known: a pass with no write ----------------------------------------

    @Test public void alreadyKnownWithBetterDefinitionIsPassWithNoWrite() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "a small herbivorous marsupial", "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE,
                knows("Quokka", "a small herbivorous marsupial native to rocky areas of Australia"));
        assertEquals(SelfCheck.LearnGate.Outcome.ALREADY_KNOWN, gate.outcome);
        assertNotNull(gate.row);
        assertTrue("already-known is a pass, not a failure", gate.report.allPass());
    }

    @Test public void knownButShorterDefinitionStillWrites() {
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka",
                "a small herbivorous marsupial native to rocky areas", "");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE,
                knows("Quokka", "a marsupial"));
        assertEquals(SelfCheck.LearnGate.Outcome.WRITE, gate.outcome);
    }

    // --- Mar's bounded auto-retry -----------------------------------------------------

    @Test public void retryReDerivesFromTheSummaryAndWrites() {
        // Attempt 1 leads with the entry's own definition field —
        // one word, fails substance. The retry re-derives from the
        // summary's first sentence and passes.
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka", "tiny",
                "The quokka is a small herbivorous marsupial native to Australia. "
                        + "It is roughly the size of a domestic cat.");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.WRITE, gate.outcome);
        assertTrue(gate.retried);
        assertTrue(gate.row.definition.startsWith("The quokka is a small herbivorous marsupial"));
    }

    @Test public void retryCondensesTheFullSummaryWhenTheFirstSentenceIsTooShort() {
        // No definition field: attempt 1 takes the summary's first
        // sentence (3 words, fails). The retry condenses the whole
        // summary and passes.
        ReferenceLibrary.Entry fetched = fetchedEntry("Quokka", "",
                "A tiny mammal. The quokka is a small herbivorous marsupial that lives "
                        + "in southwestern Australia and eats grasses and leaves.");
        SelfCheck.LearnGate gate = SelfCheck.gateLearn("quokka", fetched, DATE, KNOWS_NOTHING);
        assertEquals(SelfCheck.LearnGate.Outcome.WRITE, gate.outcome);
        assertTrue(gate.retried);
        assertTrue(gate.row.definition.contains("southwestern Australia"));
    }
}
