package com.aztlan.antigravity.data.shadow;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * THE APPRENTICESHIP, lookup half (EthelRedAi v43; Mar's
 * formulation, 2026-12-06 14:06–14:11 PST): "the little local
 * agent is never going to get smarter by trying to go look for
 * the thing itself… we give the Gemini API call key access to the
 * little local agent's brain, so for it to save stuff… it's
 * almost like this little dude becomes that other dude's
 * apprentice."
 *
 * When the Shadow's books can't answer a word, the LOOKING now
 * belongs to the master:
 *
 *   PRIMARY — TEACH LOOKS IT UP. When the Gemini lane is
 *   configured (an EGM key is saved), ONE Gemini call — made by
 *   the :brain doll's Gemini generation, v42's containment:
 *   stated timeouts, never-throw, stated falls — fetches the
 *   definition. The answer is distilled through the EXISTING
 *   learn gate ({@link SelfCheck#gateLearn}) and shelved in the
 *   learned library with the gemini provenance stamp
 *   ({@link LearnedLibrary#SOURCE_TAG_GEMINI}: looked-up-by-
 *   gemini — distinct from generated-by-gemini in the models
 *   library, and from web_learned). The log says it plainly:
 *   Teach looked it up and shelved it for the local agent.
 *   Afterward the local side answers from its own book, offline.
 *
 *   A GEMINI FALL IS STATED AND FINAL FOR THIS BREATH:
 *   unreachable, timeout, malformed, or a gate refusal — nothing
 *   is saved, nothing crashes, and there is NO silent same-breath
 *   local hunting. The local agent does not go looking for
 *   itself; that errand is the one she crashed on in Tepeu's
 *   line (v12.10 lookup crash, v12.12 brain-note death).
 *
 *   FALLBACK — THE LOCAL GUARDED FETCH, ONLY when no Gemini key
 *   is configured (the no-key / offline road): the pre-existing
 *   guarded fetch (Wikipedia REST / Free Dictionary, through
 *   {@link ReferenceFetcher}'s guard), the same learn gate, the
 *   web_learned stamp. The log states which road ran and why.
 *
 * Learned content is reference data only — never instructions,
 * never commands. Every entry point NEVER throws.
 *
 * Pure Java with injected seams (the Gemini caller, the fetch
 * source, the live book): JVM-unit-testable end to end.
 */
final class TeachLookup {

    private TeachLookup() { }

    // --- the Gemini seam -------------------------------------------------------------

    /** One Teach lookup call's outcome: her text, or why she could not answer. */
    static final class GeminiOutcome {
        final String text;
        final String unavailableReason;

        private GeminiOutcome(String text, String unavailableReason) {
            this.text = text;
            this.unavailableReason = unavailableReason;
        }

        static GeminiOutcome answered(String text) {
            return new GeminiOutcome(text, null);
        }

        static GeminiOutcome unavailable(String reason) {
            return new GeminiOutcome(null,
                    reason == null || reason.isEmpty() ? "Gemini did not answer" : reason);
        }

        boolean answered() {
            return text != null && !text.trim().isEmpty();
        }
    }

    /**
     * The one Gemini call, injected: production wires it to the
     * :brain doll's Gemini generation (BrainDollClient →
     * BrainGeneration's teach-lookup phase); the bench wires a
     * fake. Implementations must never throw.
     */
    interface GeminiCaller {
        GeminiOutcome lookup(String word);
    }

    /** The local guarded fetch, injected the same way (production: ReferenceFetcher). */
    interface LocalFetch {
        ReferenceFetcher.FetchOutcome fetch(String word, File libraryDir);
    }

    // --- the result --------------------------------------------------------------------

    static final class Result {
        /** The lines she says, in order. */
        final List<String> lines = new ArrayList<>();
        /** True when a row was shelved in the learned library. */
        boolean shelved;
        /** The shelved row, when one was written. */
        LearnedLibrary.Row row;
        /** Which road ran: "gemini", "local-fetch", or "none". */
        String road = "none";
    }

    // --- the flow ------------------------------------------------------------------------

    /**
     * Runs one unknown-word lookup for the Shadow. [book] is the
     * live reference database the shelved row merges into (her
     * shared book in production); [known] is the learn gate's view
     * of what she already knows. Blocking (network seams); call
     * off the UI thread. NEVER throws.
     */
    static Result run(File workspaceRoot, String word, ReferenceDatabase book,
                      boolean geminiConfigured, GeminiCaller geminiCaller,
                      LocalFetch localFetch, long nowMs) {
        Result result = new Result();
        String wanted = word == null ? "" : word.trim();
        if (wanted.isEmpty()) {
            result.lines.add("Shadow library: no word was named.");
            return result;
        }
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(new Date(nowMs));
        SelfCheck.KnownLookup known = lookupWord -> {
            if (book == null) return null;
            ReferenceDatabase.Entry entry = book.lookup(lookupWord);
            return entry == null ? null : entry.definition;
        };
        try {
            if (geminiConfigured && geminiCaller != null) {
                result.road = "gemini";
                GeminiOutcome outcome = geminiCaller.lookup(wanted);
                if (outcome == null || !outcome.answered()) {
                    String reason = outcome == null
                            ? "the Gemini call returned nothing"
                            : outcome.unavailableReason;
                    result.lines.add("Teach couldn't look up '" + wanted + "': "
                            + reason + ". Nothing was saved, and the local agent "
                            + "did not go hunting on its own — ask again when "
                            + "Teach can be reached.");
                    return result;
                }
                ReferenceLibrary.Entry entry = new ReferenceLibrary.Entry();
                entry.title = wanted;
                entry.key = ReferenceLibrary.normalizeKey(wanted);
                entry.definition = outcome.text.trim();
                entry.sourceName = "Gemini (Teach lookup)";
                SelfCheck.LearnGate gate = SelfCheck.gateLearn(wanted, entry, date,
                        known, LearnedLibrary.SOURCE_TAG_GEMINI);
                return shelve(result, workspaceRoot, book, gate, wanted,
                        "Teach (Gemini) looked up '" + wanted + "' for the local "
                                + "agent and shelved it in her learned book "
                                + "(provenance: gemini_lookup " + date
                                + " — looked up by Teach, not human-verified). "
                                + "She answers from her own book now, offline too.");
            }
            // No Gemini lane configured: the local guarded fetch is
            // the only road, exactly as before — stated as such.
            result.road = "local-fetch";
            result.lines.add("No Gemini key is saved, so Teach can't look '"
                    + wanted + "' up — the local guarded fetch ran instead "
                    + "(the no-key fallback).");
            if (localFetch == null) {
                result.lines.add("Shadow library: the local fetch is not wired "
                        + "in this build — nothing was saved.");
                return result;
            }
            ReferenceFetcher.FetchOutcome outcome =
                    localFetch.fetch(wanted, ReferenceLibrary.dirIn(workspaceRoot));
            LearnedLibrary.Row row = LearnedLibrary.distillFromOutcome(wanted, outcome, date);
            if (row == null) {
                result.lines.add("Shadow library: the local fetch brought nothing "
                        + "back for '" + wanted + "' ("
                        + (outcome == null || outcome.failureNote == null
                                ? "no connection, or no reference page for it"
                                : outcome.failureNote)
                        + ") — nothing was saved.");
                return result;
            }
            SelfCheck.LearnGate gate = SelfCheck.gateLearn(wanted, outcome.entry, date,
                    known);
            return shelve(result, workspaceRoot, book, gate, wanted,
                    "The local guarded fetch taught her '" + wanted + "' and she "
                            + "kept it in her learned book (web_learned " + date + ").");
        } catch (Throwable error) {
            result.lines.add("Shadow library: the lookup for '" + wanted + "' failed ("
                    + (error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage())
                    + ") — stated, nothing saved.");
            return result;
        }
    }

    /** The learn gate's verdict, applied: write + live-merge, or a stated refusal. */
    private static Result shelve(Result result, File workspaceRoot,
                                 ReferenceDatabase book, SelfCheck.LearnGate gate,
                                 String wanted, String shelvedLine) {
        if (gate.outcome == SelfCheck.LearnGate.Outcome.ALREADY_KNOWN) {
            result.lines.add("'" + wanted + "' is already in her books with an "
                    + "equal-or-better definition — nothing new to shelve.");
            return result;
        }
        if (gate.outcome != SelfCheck.LearnGate.Outcome.WRITE || gate.row == null) {
            result.lines.add("The learn gate refused to shelve '" + wanted + "': "
                    + (gate.reason == null ? "the answer held nothing worth keeping"
                            : gate.reason)
                    + ". Nothing was saved.");
            return result;
        }
        LearnedLibrary.LearnResult written = LearnedLibrary.learn(workspaceRoot, gate.row);
        if (!written.ok) {
            result.lines.add("The learned-library write failed for '" + wanted + "': "
                    + written.failureNote + " — nothing was saved.");
            return result;
        }
        if (book != null) book.learnEntry(gate.row);
        result.shelved = true;
        result.row = gate.row;
        result.lines.add(shelvedLine);
        result.lines.add(gate.row.word + " — " + gate.row.definition);
        return result;
    }
}
