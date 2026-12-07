package com.aztlan.antigravity.data.shadow;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/**
 * The WHOLE reference library (v12.12): a real dictionary, thesaurus
 * and encyclopedia bundled inside the app — 147,806 words from
 * Princeton WordNet 3.0 (via the NLTK distribution; WordNet license
 * attribution lives in BUILD_SHEET.md and in her guide seed), shipped
 * as {@code assets/reference_db.tsv.gz} (~4.9 MB gzipped). One row
 * per word: word, part of speech, WordNet category (lexname, e.g.
 * noun.artifact), the encyclopedia gloss (the definition), and the
 * thesaurus line (comma-separated synonyms, the word itself included;
 * when a word has several senses, the concrete-thing sense was
 * preferred at build time).
 *
 * Why this exists, in Mar's terms: the curated shelf (8 archetypes +
 * 18 shapes + 12 composites) left every other word at a vocabulary
 * wall — "not on my standard shelf" — and the fallback was a web
 * fetch that crashed his phone (v12.10 build: sphere and cube built,
 * "pyramid" went to the lookup and the app died; the crash path was
 * defused in v12.11). With this database a word she can find here —
 * directly or through a synonym — is IN HER VOCABULARY, full stop,
 * offline, no fetch involved. The web stays enrichment only.
 *
 * Loading is lazy and off the UI thread: {@link #startLoad} runs the
 * parse on the caller's background executor; lookups before the load
 * finishes return "not ready" (never block, never throw). A missing
 * or corrupt asset lands in the FAILED state with the reason stated,
 * and every caller falls back to the v12.11 behavior. The parse
 * itself accepts any InputStream, so JVM tests feed it a fixture.
 *
 * v12.14 — the book GROWS: after the bundled parse, the learned
 * store ({@link LearnedLibrary}, words she fetched from the web and
 * kept) merges in. A learned word the bundled book lacks becomes a
 * full entry (flagged learned, with its date); a learned word the
 * book HAS only enriches the synonym index — the bundled definition
 * stays primary. Live write-backs merge through the same path
 * ({@link #learnEntry}), so a word she learns mid-session is
 * searchable in that same session, and the merge at the next load
 * restores it from the file. Her status answers report the bundled
 * count and the learned count SEPARATELY, and an answer drawn from
 * a learned entry says so.
 *
 * Pure Java (java.io / java.util only): JVM-unit-testable.
 */
final class ReferenceDatabase {

    /** The bundled asset: one tab-separated row per word, gzipped. */
    static final String ASSET_PATH = "reference_db.tsv.gz";

    /** Word count of the shipped database, for her status answers. */
    static final int SHIPPED_WORD_COUNT = 147806;

    enum State { NOT_LOADED, LOADING, READY, FAILED }

    /** One dictionary + thesaurus + encyclopedia entry. */
    static final class Entry {
        /** The word as printed in the database (canonical form). */
        final String word;
        /** Part of speech: n / v / a / r. */
        final String pos;
        /** WordNet lexname category, e.g. "noun.artifact". */
        final String category;
        /** Encyclopedia gloss: what the word means. */
        final String definition;
        /** Thesaurus line: synonyms, the word itself included. */
        final List<String> synonyms;
        /** v12.14: true when this entry came from the learned store
         * (fetched from the web and kept), not the bundled books. */
        final boolean learned;
        /** v12.14: the date a learned entry was learned (yyyy-MM-dd),
         * or "" for bundled entries / an unrecorded date. */
        final String learnedDate;
        /** v12.14: a learned entry's source field ("web_learned
         * 2026-12-06"), or "" for bundled entries. */
        final String source;

        Entry(String word, String pos, String category, String definition,
              List<String> synonyms) {
            this(word, pos, category, definition, synonyms, false, "", "");
        }

        Entry(String word, String pos, String category, String definition,
              List<String> synonyms, boolean learned, String learnedDate,
              String source) {
            this.word = word;
            this.pos = pos;
            this.category = category;
            this.definition = definition;
            this.synonyms = Collections.unmodifiableList(new ArrayList<>(synonyms));
            this.learned = learned;
            this.learnedDate = learnedDate == null ? "" : learnedDate;
            this.source = source == null ? "" : source;
        }
    }

    /** The outcome of resolving a word: the entry, and how it was found. */
    static final class Resolution {
        final Entry entry;
        /** True when the word itself is a headword in the database. */
        final boolean direct;
        /** The headword the resolution landed on. */
        final String canonicalWord;

        Resolution(Entry entry, boolean direct, String canonicalWord) {
            this.entry = entry;
            this.direct = direct;
            this.canonicalWord = canonicalWord;
        }
    }

    /** Load status for her reports: the state plus its honest detail. */
    static final class Status {
        final State state;
        /** Bundled words loaded (READY) or the failure reason (FAILED). */
        final int wordCount;
        /** v12.14: learned words kept on top of the bundled books. */
        final int learnedCount;
        final String failureReason;

        Status(State state, int wordCount, String failureReason) {
            this(state, wordCount, 0, failureReason);
        }

        Status(State state, int wordCount, int learnedCount, String failureReason) {
            this.state = state;
            this.wordCount = wordCount;
            this.learnedCount = learnedCount;
            this.failureReason = failureReason;
        }

        boolean isReady() { return state == State.READY; }

        /** One plain sentence she can say out loud. */
        String spokenLine() {
            switch (state) {
                case READY:
                    return "My reference library is loaded: " + formatCount(wordCount)
                            + " words — dictionary, thesaurus and encyclopedia, all offline.";
                case LOADING:
                    return "My reference library is still loading — give me a moment and ask again.";
                case FAILED:
                    return "My reference library didn't load (" + failureReason
                            + "). I still have my built-in shelves — shapes, composites and "
                            + "standard profiles — and the curated reference library.";
                default:
                    return "My reference library hasn't loaded yet — it loads in the "
                            + "background when I start.";
            }
        }
    }

    /** Opens the database stream; the app supplies the asset, tests a fixture. */
    interface StreamSource {
        InputStream open() throws Exception;
    }

    private static final ReferenceDatabase SHARED = new ReferenceDatabase();

    static ReferenceDatabase shared() { return SHARED; }

    private final Map<String, Entry> byWord = new HashMap<>();
    private final Map<String, String> synonymToCanonical = new HashMap<>();
    private volatile State state = State.NOT_LOADED;
    private volatile String failureReason = "";
    private volatile int skippedRows = 0;
    /** Rows parsed into the book — her word count. 527 of the shipped
     * rows are spelling variants ('hood / hood) that share one
     * normalized lookup key; they are still words in the book, so the
     * count is the row count, while lookup keeps the first entry. */
    private volatile int rowCount = 0;
    /** v12.14: normalized keys of the learned rows merged on top of
     * the bundled book (from the learned store at load, plus live
     * write-backs). Its size is her learned word count. */
    private final Set<String> learnedKeys = new LinkedHashSet<>();
    private volatile CountDownLatch loadDone = new CountDownLatch(1);

    ReferenceDatabase() { }

    // --- loading ---------------------------------------------------------------

    /**
     * Kicks the parse on the given background executor. Idempotent:
     * a load already running or finished is left alone. Any failure —
     * missing asset, corrupt gzip, IO error — lands in the FAILED
     * state with the reason kept; this method never throws.
     */
    void startLoad(final java.util.concurrent.Executor executor, final StreamSource source) {
        startLoad(executor, source, null);
    }

    /**
     * v12.14: the same lazy load, plus the learned store. After the
     * bundled parse lands READY, the learned rows the
     * {@code learnedSource} supplies (a plain TSV stream, or null
     * when she has learned nothing yet) merge in — see
     * {@link #mergeLearned}. A learned-store failure is swallowed:
     * the bundled book stands on its own, exactly as in v12.12.
     */
    void startLoad(final java.util.concurrent.Executor executor, final StreamSource source,
                   final StreamSource learnedSource) {
        synchronized (this) {
            if (state == State.LOADING || state == State.READY) return;
            state = State.LOADING;
            loadDone = new CountDownLatch(1);
        }
        Runnable job = () -> {
            try (InputStream raw = source.open()) {
                if (raw == null) throw new IOException("database asset opened as null");
                loadFrom(raw);
            } catch (Throwable error) {
                fail(error);
            }
            if (state == State.READY && learnedSource != null) {
                try (InputStream learned = learnedSource.open()) {
                    if (learned != null) mergeLearned(LearnedLibrary.parse(learned));
                } catch (Throwable ignored) {
                    // The learned store is an addition, never a gate:
                    // the bundled book already loaded stands.
                }
            }
        };
        try {
            executor.execute(job);
        } catch (Throwable error) {
            // Even a rejecting executor must not take her down.
            fail(error);
        }
    }

    /**
     * Blocking parse of the gzipped TSV into this instance (the
     * InputStream-accepting load the tests use). On success the state
     * is READY; on any failure the state is FAILED with the reason
     * and the maps are left empty. Never throws.
     */
    synchronized void loadFrom(InputStream gzippedTsv) {
        state = State.LOADING;
        try {
            Map<String, Entry> words = new HashMap<>();
            Map<String, String> synonyms = new HashMap<>();
            int skipped = 0;
            int rows = 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(gzippedTsv), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    String[] fields = line.split("\t", -1);
                    if (fields.length < 5) { skipped++; continue; }
                    String word = fields[0].trim();
                    if (word.isEmpty()) { skipped++; continue; }
                    List<String> syns = new ArrayList<>();
                    for (String s : fields[4].split(",")) {
                        String synonym = s.trim();
                        if (!synonym.isEmpty()) syns.add(synonym);
                    }
                    if (syns.isEmpty()) syns.add(word);
                    Entry entry = new Entry(word, fields[1].trim(), fields[2].trim(),
                            fields[3].trim(), syns);
                    String key = normalize(word);
                    if (key.isEmpty()) { skipped++; continue; }
                    rows++;
                    if (words.containsKey(key)) continue;
                    words.put(key, entry);
                    for (String synonym : syns) {
                        String synKey = normalize(synonym);
                        if (!synKey.isEmpty() && !synonyms.containsKey(synKey)) {
                            synonyms.put(synKey, key);
                        }
                    }
                }
            }
            if (words.isEmpty()) throw new IOException("database parsed to zero words");
            byWord.clear();
            byWord.putAll(words);
            synonymToCanonical.clear();
            synonymToCanonical.putAll(synonyms);
            learnedKeys.clear();
            rowCount = rows;
            skippedRows = skipped;
            failureReason = "";
            state = State.READY;
        } catch (Throwable error) {
            byWord.clear();
            synonymToCanonical.clear();
            learnedKeys.clear();
            fail(error);
        } finally {
            loadDone.countDown();
        }
    }

    private void fail(Throwable error) {
        failureReason = error.getMessage() == null || error.getMessage().isEmpty()
                ? error.getClass().getSimpleName() : error.getMessage();
        state = State.FAILED;
        loadDone.countDown();
    }

    // --- the learned merge (v12.14) -------------------------------------------

    /**
     * Merges learned rows into the live book (the at-load path).
     * Only a READY book can grow; anything else is ignored (the rows
     * stay in the store file and merge at the next successful load).
     * Returns how many learned words the book now holds.
     */
    synchronized int mergeLearned(List<LearnedLibrary.Row> rows) {
        if (state != State.READY || rows == null) return learnedKeys.size();
        for (LearnedLibrary.Row row : rows) applyLearnedRow(row);
        return learnedKeys.size();
    }

    /**
     * The live write-back merge: one freshly learned row joins the
     * book NOW, in this session (the durable copy is the store file,
     * written by {@link LearnedLibrary#learn}). Returns false when
     * the book is not READY — the row still merges at the next load.
     */
    synchronized boolean learnEntry(LearnedLibrary.Row row) {
        if (state != State.READY || row == null) return false;
        applyLearnedRow(row);
        return true;
    }

    /**
     * One learned row, merged by the v12.14 rules:
     *  - a word the book LACKS becomes a full learned entry (its
     *    synonyms join the index, pointing at it);
     *  - a word the book HAS as a bundled entry keeps its bundled
     *    definition — the learned row only ENRICHES the synonym
     *    index with keywords the index doesn't already claim;
     *  - a word she already LEARNED is updated to the new row
     *    (re-learning refreshes, never duplicates).
     */
    private void applyLearnedRow(LearnedLibrary.Row row) {
        String key = normalize(row.word);
        if (key.isEmpty()) return;
        learnedKeys.add(key);
        Entry existing = byWord.get(key);
        if (existing == null || existing.learned) {
            byWord.put(key, new Entry(row.word, row.pos, row.category,
                    row.definition, row.synonyms, true, row.learnedDate, row.source));
        }
        // For a brand-new or updated learned entry the keywords point
        // at the learned key; for a bundled headword they point at
        // the bundled key (enrichment). Either way the index keeps
        // the FIRST claim on any keyword — bundled claims, made at
        // parse time, are never overwritten by learned ones.
        for (String synonym : row.synonyms) {
            String synKey = normalize(synonym);
            if (!synKey.isEmpty() && !synonymToCanonical.containsKey(synKey)) {
                synonymToCanonical.put(synKey, key);
            }
        }
    }

    /** Learned words currently merged on top of the bundled book. */
    int learnedCount() { return learnedKeys.size(); }

    /** Waits (background callers only) until the load settles. */
    boolean awaitReady(long timeoutMs) {
        if (state == State.READY) return true;
        if (state == State.NOT_LOADED || state == State.FAILED) return false;
        try {
            loadDone.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return state == State.READY;
    }

    Status lookupStatus() {
        return new Status(state, rowCount, learnedKeys.size(), failureReason);
    }

    /** Words in the bundled book (parsed rows — see the rowCount note). */
    int wordCount() { return rowCount; }

    int skippedRows() { return skippedRows; }

    // --- lookup ------------------------------------------------------------------

    /**
     * Lookup normalization: lowercase, underscores and punctuation
     * become spaces, whitespace collapsed — the same tolerance the
     * rest of the app uses for thing phrases.
     */
    static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.US)
                .replace('_', ' ')
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** Singular candidates for a normalized word, most exact first. */
    private static List<String> candidates(String normalized) {
        List<String> out = new ArrayList<>();
        out.add(normalized);
        if (normalized.endsWith("ies") && normalized.length() > 3) {
            out.add(normalized.substring(0, normalized.length() - 3) + "y");
        }
        if (normalized.endsWith("es") && normalized.length() > 2) {
            out.add(normalized.substring(0, normalized.length() - 2));
        }
        if (normalized.endsWith("s") && normalized.length() > 1) {
            out.add(normalized.substring(0, normalized.length() - 1));
        }
        return out;
    }

    /**
     * Resolves a word or phrase: the headword itself first (with
     * plural tolerance), then the synonym index (a synonym lands on
     * its canonical headword's entry). Null when the database is not
     * READY or the word is absent entirely — the only case her
     * "isn't in my library" fallback may fire.
     */
    Resolution resolve(String word) {
        if (state != State.READY || word == null) return null;
        String normalized = normalize(word);
        if (normalized.isEmpty()) return null;
        for (String candidate : candidates(normalized)) {
            Entry direct = byWord.get(candidate);
            if (direct != null) return new Resolution(direct, true, direct.word);
        }
        for (String candidate : candidates(normalized)) {
            String canonical = synonymToCanonical.get(candidate);
            if (canonical != null) {
                Entry entry = byWord.get(canonical);
                if (entry != null) return new Resolution(entry, false, entry.word);
            }
        }
        return null;
    }

    Entry lookup(String word) {
        Resolution resolution = resolve(word);
        return resolution == null ? null : resolution.entry;
    }

    boolean knows(String word) {
        return resolve(word) != null;
    }

    /**
     * The build-matching expansion: the thing itself plus its
     * canonical headword plus every synonym, as one text the existing
     * matchers (PrimitiveShapes / CompositeBuilds / StandardProfiles)
     * run over as a fallback pass — so "motorcar" expands to text
     * containing "car" and lands on the car composite. Null when the
     * word is not in the database.
     */
    String expandedText(String word) {
        Resolution resolution = resolve(word);
        if (resolution == null) return null;
        Set<String> parts = new LinkedHashSet<>();
        parts.add(word);
        parts.add(resolution.canonicalWord);
        parts.addAll(resolution.entry.synonyms);
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(' ');
            out.append(part);
        }
        return out.toString();
    }

    // --- dictionary duties (pure answer composition) -----------------------------

    static String formatCount(int count) {
        return String.format(Locale.US, "%,d", count);
    }

    /** The provenance line for a learned entry ("" for bundled ones). */
    private static String learnedNote(Entry entry) {
        if (entry == null || !entry.learned) return "";
        String when = entry.learnedDate.isEmpty()
                ? "an unrecorded date" : entry.learnedDate;
        // v43: the book says WHO did the looking. A gemini_lookup
        // row was shelved by Teach for the local agent (the
        // apprenticeship); a web_learned row came from her own
        // guarded fetch, the no-key fallback.
        if (entry.source != null
                && entry.source.startsWith(LearnedLibrary.SOURCE_TAG_GEMINI)) {
            return "Teach (Gemini) looked this one up for me on " + when
                    + " and shelved it in my learned library — I answer from my "
                    + "own book now, offline too. It isn't in my bundled books.";
        }
        return "I learned this one from the web on "
                + when
                + " and kept it in my learned library — it isn't in my bundled books.";
    }

    /** "What is a X" / "define X": the definition answer, or null. */
    String defineAnswer(String word) {
        Resolution resolution = resolve(word);
        if (resolution == null) return null;
        Entry entry = resolution.entry;
        StringBuilder out = new StringBuilder();
        out.append(capitalize(entry.word)).append(" — ").append(entry.definition);
        if (!entry.definition.endsWith(".")) out.append('.');
        String learned = learnedNote(entry);
        if (!learned.isEmpty()) out.append('\n').append(learned);
        out.append("\nCategory: ").append(categoryInPlainWords(entry.category))
                .append(" (").append(entry.category).append(").");
        String tile = ReferenceTiles.assetPathForWord(entry.word, entry.category, entry.synonyms);
        out.append("\nMy built-in tile for it (a simple diagram, not a photo): ").append(tile).append('.');
        if (!resolution.direct) {
            out.append("\nYou asked about '").append(word.trim())
                    .append("' — in my library that's a synonym of '")
                    .append(entry.word).append("'.");
        }
        return out.toString();
    }

    /** "Another word for X": the thesaurus answer, or null. */
    String synonymAnswer(String word) {
        Resolution resolution = resolve(word);
        if (resolution == null) return null;
        Entry entry = resolution.entry;
        List<String> others = new ArrayList<>();
        for (String synonym : entry.synonyms) {
            if (!normalize(synonym).equals(normalize(entry.word))) others.add(synonym);
        }
        String learned = learnedNote(entry);
        String suffix = learned.isEmpty() ? "" : "\n" + learned;
        if (others.isEmpty()) {
            return "My thesaurus lists no other word for '" + entry.word
                    + "' — it stands on its own in my library." + suffix;
        }
        StringBuilder out = new StringBuilder();
        out.append("Other words for '").append(entry.word).append("': ");
        for (int i = 0; i < others.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(others.get(i));
        }
        out.append('.');
        out.append(suffix);
        return out.toString();
    }

    /**
     * "How many words do you know": the library status answer.
     * v12.14: the bundled count and the learned count are reported
     * SEPARATELY — the books she shipped with, plus the words she
     * has learned from the web and kept.
     */
    String statusAnswer() {
        Status status = lookupStatus();
        String askTail = " Ask me 'what is a ...' for a definition, 'another word for ...' "
                + "for synonyms, or 'make a ...' and I'll build anything I have a profile for.";
        if (!status.isReady()) return status.spokenLine() + askTail;
        return "My reference library is loaded: " + formatCount(status.wordCount)
                + " words in my bundled books — dictionary, thesaurus and encyclopedia, "
                + "all offline — plus " + formatCount(status.learnedCount)
                + (status.learnedCount == 1 ? " word" : " words")
                + " I've learned from the web and kept in my learned library."
                + askTail;
    }

    /** The honest answer for a word the database does not hold. */
    String unknownWordAnswer(String word) {
        return "'" + word.trim() + "' isn't in my reference library — I checked my whole "
                + formatCount(SHIPPED_WORD_COUNT) + "-word dictionary, thesaurus and "
                + "encyclopedia and it isn't there. I won't invent what it means. "
                + "My built-in shelves still answer for the shapes, composites and "
                + "standard profiles I know natively.";
    }

    /** The knowledgeable no-build-profile answer for the ladder. */
    String knownWordAnswer(String word, Entry entry) {
        StringBuilder out = new StringBuilder();
        out.append("I know '").append(word.trim()).append("' — it's in my reference library.\n");
        out.append("What it is: ").append(entry.definition);
        if (!entry.definition.endsWith(".")) out.append('.');
        out.append("\nCategory: ").append(categoryInPlainWords(entry.category))
                .append(" (").append(entry.category).append(").");
        String tile = ReferenceTiles.assetPathForWord(entry.word, entry.category, entry.synonyms);
        out.append("\nMy built-in tile for it (a simple diagram, not a photo): ")
                .append(tile).append(" — so I know what it's supposed to look like.");
        String learned = learnedNote(entry);
        if (!learned.isEmpty()) out.append('\n').append(learned);
        out.append("\nBut I don't have a build profile for it yet, so I won't invent its "
                + "size or shape and call it a model.");
        return out.toString();
    }

    /** "noun.animal" -> "a noun — animal"; keeps her reports readable. */
    static String categoryInPlainWords(String category) {
        if (category == null || category.isEmpty()) return "uncategorized";
        if (LearnedLibrary.CATEGORY_WEB.equals(category)) return "learned from the web";
        int dot = category.indexOf('.');
        if (dot < 0) return category;
        String pos = category.substring(0, dot);
        String group = category.substring(dot + 1).replace('.', ' ');
        return "a " + pos + " — " + group;
    }

    private static String capitalize(String text) {
        if (text == null || text.isEmpty()) return "";
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
