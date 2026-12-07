package com.aztlan.antigravity.data.shadow;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The SELF-GROWING half of the reference library (v12.14): words she
 * learned from the web and KEPT, stored in her agent workspace as
 * {@code learned_library.tsv} — the same 5-column TSV format as the
 * bundled {@code reference_db.tsv.gz} (word, pos, category,
 * definition, comma-separated synonyms), PLUS a 6th field: source +
 * learned date, e.g. {@code "web_learned 2026-12-06"}.
 *
 * Mar's design: the bundled books are fixed at build time, but she
 * fetches references for words she doesn't know — and until now the
 * learning evaporated (the fetch cached into the curated
 * ReferenceLibrary, while the big searchable book never grew). Now a
 * successful guarded fetch distills into a learned row, the row is
 * written here, and {@link ReferenceDatabase} merges this store at
 * load (and live, at write-back time): a word the bundled book lacks
 * becomes a full entry; a word the book has is ENRICHED (its
 * synonyms/keywords join the synonym index; the bundled definition
 * stays primary). Re-learning a word updates its row — the store is
 * deduped by normalized key, never appended twice.
 *
 * HONESTY RULES:
 *  - Learned content is REFERENCE DATA ONLY — a definition she can
 *    quote. It is never instructions, never commands, never code.
 *  - An answer that comes from a learned entry SAYS so ("learned
 *    from the web on <date>") — see ReferenceDatabase.
 *  - Write-back fires ONLY on a successful guarded fetch from the
 *    sanctioned sources (Wikipedia REST summary / Free Dictionary
 *    API, via ReferenceFetcher). A failed or empty fetch teaches
 *    her nothing.
 *  - Write-back never gates a job: it runs after the job's
 *    completion is delivered, and any failure here is a log line,
 *    never a failed job (the v12.13 completion guarantee).
 *
 * Storage idiom matches the app: files in her agent workspace, no
 * database engine. Pure Java (java.io / java.util only):
 * JVM-unit-testable.
 *
 * The store's file shape is defined field-by-field in
 * docs/FLAT_FILE_SCHEMA.md (the schema discipline over this file);
 * v12.15's learn gate ({@link SelfCheck}) judges every candidate
 * row against it before an upsert may happen.
 */
final class LearnedLibrary {

    /** The learned store's file name inside the agent workspace. */
    static final String FILE_NAME = "learned_library.tsv";

    /** The source tag written into every learned row's 6th field. */
    static final String SOURCE_TAG = "web_learned";

    /**
     * v43: the source tag for a row Teach (Gemini) looked up and
     * shelved for the local agent — the apprenticeship's stamp in
     * the learned book. Distinguishes looked-up-by-gemini (this
     * tag) from the local guarded web fetch ({@link #SOURCE_TAG})
     * and from generated-by-gemini (the models library's
     * provenance="gemini" records in {@link LibraryModels}).
     */
    static final String SOURCE_TAG_GEMINI = "gemini_lookup";

    /** Category for words the web taught her (no WordNet lexname
     * exists for them; the tile rule falls back to the generic tile,
     * exactly like any bundled word without a specific tile). */
    static final String CATEGORY_WEB = "web.learned";

    /** Definitions are distilled to the bundled book's gloss size. */
    static final int MAX_DEFINITION_CHARS = 220;

    private LearnedLibrary() { }

    /** One learned row: the bundled book's 5 columns + provenance. */
    static final class Row {
        final String word;
        final String pos;
        final String category;
        final String definition;
        final List<String> synonyms;
        /** 6th field: source + learned date, "web_learned 2026-12-06". */
        final String source;
        /** The learned date alone (yyyy-MM-dd), parsed from source. */
        final String learnedDate;

        Row(String word, String pos, String category, String definition,
            List<String> synonyms, String source) {
            this.word = word == null ? "" : word.trim();
            this.pos = pos == null || pos.trim().isEmpty() ? "n" : pos.trim();
            this.category = category == null || category.trim().isEmpty()
                    ? CATEGORY_WEB : category.trim();
            this.definition = definition == null ? "" : definition.trim();
            List<String> syns = new ArrayList<>();
            if (synonyms != null) {
                for (String s : synonyms) {
                    if (s != null && !s.trim().isEmpty() && !syns.contains(s.trim())) {
                        syns.add(s.trim());
                    }
                }
            }
            if (syns.isEmpty() && !this.word.isEmpty()) syns.add(this.word);
            this.synonyms = Collections.unmodifiableList(syns);
            this.source = source == null ? SOURCE_TAG : source.trim();
            this.learnedDate = parseDate(this.source);
        }

        /** The TSV line for this row (6 tab-separated fields). */
        String toTsvLine() {
            StringBuilder out = new StringBuilder();
            out.append(clean(word)).append('\t')
                    .append(clean(pos)).append('\t')
                    .append(clean(category)).append('\t')
                    .append(clean(definition)).append('\t');
            for (int i = 0; i < synonyms.size(); i++) {
                if (i > 0) out.append(',');
                out.append(clean(synonyms.get(i)));
            }
            out.append('\t').append(clean(source));
            return out.toString();
        }

        /** Parses one TSV line back into a row; null when malformed. */
        static Row fromTsvLine(String line) {
            if (line == null || line.trim().isEmpty()) return null;
            String[] fields = line.split("\t", -1);
            if (fields.length < 5) return null;
            String word = fields[0].trim();
            if (word.isEmpty()) return null;
            List<String> syns = new ArrayList<>();
            for (String s : fields[4].split(",")) {
                String synonym = s.trim();
                if (!synonym.isEmpty()) syns.add(synonym);
            }
            String source = fields.length >= 6 && !fields[5].trim().isEmpty()
                    ? fields[5].trim() : SOURCE_TAG;
            return new Row(word, fields[1], fields[2], fields[3], syns, source);
        }

        private static String parseDate(String source) {
            // "web_learned 2026-12-06" -> "2026-12-06"; anything else -> "".
            if (source == null) return "";
            String[] parts = source.trim().split("\\s+");
            for (String part : parts) {
                if (part.matches("\\d{4}-\\d{2}-\\d{2}")) return part;
            }
            return "";
        }

        private static String clean(String text) {
            return text == null ? "" : text.replace('\t', ' ').replace('\n', ' ').trim();
        }
    }

    /** The outcome of a {@link #learn} write. Never an exception. */
    static final class LearnResult {
        final boolean ok;
        /** Rows in the store after the write (0 when it failed). */
        final int totalRows;
        /** True when an existing row for the word was updated. */
        final boolean updatedExisting;
        /** Plain-language failure note, or null on success. */
        final String failureNote;

        private LearnResult(boolean ok, int totalRows, boolean updatedExisting,
                            String failureNote) {
            this.ok = ok;
            this.totalRows = totalRows;
            this.updatedExisting = updatedExisting;
            this.failureNote = failureNote;
        }

        static LearnResult ok(int totalRows, boolean updatedExisting) {
            return new LearnResult(true, totalRows, updatedExisting, null);
        }

        static LearnResult failed(String note) {
            return new LearnResult(false, 0, false, note);
        }
    }

    // --- distillation: the write-back decision (pure) ------------------------

    /**
     * The write-back decision, pure: a guarded fetch outcome becomes
     * a learned row ONLY when the fetch actually delivered an entry
     * with something worth keeping (a definition, or a summary to
     * take the first sentence of). A failed outcome, a null entry,
     * or an entry with no text at all teaches her NOTHING — null.
     */
    static Row distillFromOutcome(String lookupWord,
                                  ReferenceFetcher.FetchOutcome outcome, String date) {
        if (outcome == null || !outcome.hasEntry()) return null;
        return distill(lookupWord, outcome.entry, date);
    }

    /**
     * Distills a fetched reference entry into a learned row:
     *  - word: the fetched entry's title (what the source calls it),
     *    falling back to the word she looked up;
     *  - definition: the fetched definition, else the summary's
     *    first sentence, distilled to a concise ≤220 chars;
     *  - synonyms/keywords: the lookup word, the title, the title's
     *    words, and the synonyms the dictionary source returned;
     *  - category: the web category (the fetch carries no WordNet
     *    lexname; the tile rule's generic fallback applies);
     *  - source: "web_learned <date>".
     * Null when there is no text worth keeping.
     */
    static Row distill(String lookupWord, ReferenceLibrary.Entry fetched, String date) {
        return distill(lookupWord, fetched, date, SOURCE_TAG);
    }

    /**
     * The same distillation under a chosen source tag (v43): the
     * apprenticeship's rows carry {@link #SOURCE_TAG_GEMINI} so the
     * book always says WHO did the looking.
     */
    static Row distill(String lookupWord, ReferenceLibrary.Entry fetched, String date,
                       String sourceTag) {
        if (fetched == null) return null;
        String definition = fetched.definition == null ? "" : fetched.definition.trim();
        if (definition.isEmpty() && fetched.summary != null) {
            definition = firstSentence(fetched.summary);
        }
        definition = concise(definition);
        if (definition.isEmpty()) return null;
        String title = fetched.title == null ? "" : fetched.title.trim();
        String word = !title.isEmpty() ? title
                : (lookupWord == null ? "" : lookupWord.trim());
        if (word.isEmpty()) return null;
        Set<String> keywords = new LinkedHashSet<>();
        addKeyword(keywords, lookupWord);
        addKeyword(keywords, word);
        for (String token : word.split("\\s+")) addKeyword(keywords, token);
        if (fetched.synonyms != null) {
            for (String synonym : fetched.synonyms) addKeyword(keywords, synonym);
        }
        String source = (sourceTag == null || sourceTag.trim().isEmpty()
                ? SOURCE_TAG : sourceTag.trim())
                + (date == null || date.trim().isEmpty()
                ? "" : " " + date.trim());
        return new Row(word, "n", CATEGORY_WEB, definition,
                new ArrayList<>(keywords), source);
    }

    private static void addKeyword(Set<String> keywords, String text) {
        if (text == null) return;
        String cleaned = text.trim().replaceAll("^[^a-zA-Z0-9]+|[^a-zA-Z0-9]+$", "");
        if (!cleaned.isEmpty()) keywords.add(cleaned);
    }

    /** One concise gloss: whitespace collapsed, capped at the book's size. */
    static String concise(String text) {
        if (text == null) return "";
        String collapsed = text.replaceAll("\\s+", " ").trim();
        if (collapsed.length() <= MAX_DEFINITION_CHARS) return collapsed;
        String cut = collapsed.substring(0, MAX_DEFINITION_CHARS);
        int lastSpace = cut.lastIndexOf(' ');
        if (lastSpace > MAX_DEFINITION_CHARS / 2) cut = cut.substring(0, lastSpace);
        return cut.trim();
    }

    private static String firstSentence(String text) {
        String trimmed = text == null ? "" : text.trim();
        int end = trimmed.indexOf(". ");
        return end > 0 ? trimmed.substring(0, end + 1) : trimmed;
    }

    // --- the store (files in the agent workspace) -----------------------------

    static File storeFile(File workspaceRoot) {
        return new File(workspaceRoot, FILE_NAME);
    }

    /**
     * Parses learned rows from a plain (uncompressed) TSV stream —
     * the at-load merge source. Malformed lines are skipped; never
     * throws.
     */
    static List<Row> parse(InputStream plainTsv) {
        List<Row> rows = new ArrayList<>();
        if (plainTsv == null) return rows;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(plainTsv, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Row row = Row.fromTsvLine(line);
                if (row != null) rows.add(row);
            }
        } catch (Throwable ignored) {
            // A half-read store still yields the rows parsed so far.
        }
        return rows;
    }

    /** All learned rows currently in the store (empty when none). */
    static List<Row> load(File workspaceRoot) {
        File file = storeFile(workspaceRoot);
        if (workspaceRoot == null || !file.isFile()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(file)) {
            return parse(in);
        } catch (Throwable ignored) {
            return new ArrayList<>();
        }
    }

    /**
     * Upserts a learned row into the store: an existing row for the
     * same normalized word is UPDATED in place (never duplicated);
     * a new word is appended. The whole store is rewritten (it is
     * small — one row per learned word). Any failure is a stated
     * LearnResult, never an exception: write-back must not be able
     * to fail the job that triggered it.
     */
    static LearnResult learn(File workspaceRoot, Row row) {
        if (workspaceRoot == null) return LearnResult.failed("no agent workspace");
        if (row == null || row.word.isEmpty()) return LearnResult.failed("nothing to learn");
        try {
            List<Row> rows = load(workspaceRoot);
            String key = ReferenceDatabase.normalize(row.word);
            boolean updated = false;
            for (int i = 0; i < rows.size(); i++) {
                if (ReferenceDatabase.normalize(rows.get(i).word).equals(key)) {
                    rows.set(i, row);
                    updated = true;
                    break;
                }
            }
            if (!updated) rows.add(row);
            StringBuilder content = new StringBuilder();
            for (Row existing : rows) content.append(existing.toTsvLine()).append('\n');
            File file = storeFile(workspaceRoot);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileOutputStream out = new FileOutputStream(file, false)) {
                out.write(content.toString().getBytes(StandardCharsets.UTF_8));
            }
            return LearnResult.ok(rows.size(), updated);
        } catch (Throwable error) {
            String message = error.getMessage();
            return LearnResult.failed("the learned-library write failed: "
                    + (message == null || message.isEmpty()
                            ? error.getClass().getSimpleName() : message));
        }
    }
}
