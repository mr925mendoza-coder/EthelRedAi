package com.aztlan.antigravity.data.shadow;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The SELF-CHECK (v12.15): she checks her own work before she
 * keeps it or shelves it, instead of a blind executor handing over
 * whatever came out of a fetch or a render. Teach's design (her
 * review of v12.14): a tight, concrete checklist — pass/fail on
 * existence, format, and match — run as an ACTIVE step inside the
 * loop. The check itself is deterministic code (this class); her
 * brains may CALL it (the {@code self_check} dispatcher tool) and
 * report it, but they never replace it.
 *
 * Two gates fuse Teach's clean-write/clean-promotion guardrails
 * with this line's standing laws:
 *
 *  - THE LEARN GATE runs inside the web-to-library write-back
 *    pass, before {@link LearnedLibrary} upserts: a fetched
 *    definition must be substantive, must not be the word itself,
 *    must carry none of the fetcher's failure text, and must
 *    survive the six-field cleaning — and a word she already
 *    knows with an equal-or-better definition is a
 *    pass-with-no-write, not a failure.
 *  - THE PROMOTE GATE runs inside the project shelf's promotion
 *    path ({@link ProjectShelf#promoteChecked}), before the copy
 *    + index write: the SCAD must be real (shape/module calls,
 *    balanced braces), must match the size she said she built,
 *    and the STL, when there is one, must hold real triangles —
 *    since v12.16 it is facet-counted from the file itself
 *    ({@link #stlFacetCount}), because an export whose boolean
 *    cancelled out writes a stub (a header, zero triangles)
 *    that is non-empty and passed v12.15's size check
 *    (Teach's catch).
 *
 * MAR'S LAW on a fail (his standing NO APPROVALS rule, answering
 * Teach's open question — auto-fix/retry, or kick it back?): she
 * AUTO-RETRIES inside the sandbox, bounded (the learn gate
 * re-derives the distillation once; the promote gate re-stages
 * and re-checks once), and if it still fails she delivers a
 * STATED honest result naming what didn't line up. She never
 * stops to ask for approval — variance is absorbed by the loop,
 * never by Mar — and she never bluffs past a fail: a word that
 * doesn't check out is not kept, a build that doesn't check out
 * is not shelved, and both say so. The gates guard the keeping
 * and the shelving, never the job: a delivered build stands
 * exactly as v12.13/v12.14 promised.
 *
 * The same module backs the deterministic "self check" command:
 * the checklist over the most recent shelved build PLUS an
 * end-to-end integrity read-back of both flat files (every
 * learned row parses to 6 fields; every shelf index line parses
 * as JSON; bad lines are named by number) — the pre-compile
 * sanity list from Teach's review, as a living in-app check.
 * The file shapes it verifies are defined in
 * docs/FLAT_FILE_SCHEMA.md.
 *
 * Pure Java + org.json (the codebase's JSON idiom):
 * JVM-unit-testable.
 */
final class SelfCheck {

    /** A definition needs at least this many words to say anything. */
    static final int MIN_DEFINITION_WORDS = 4;

    /**
     * The fetcher's own failure phrases (ReferenceFetcher's
     * FetchOutcome notes). A "definition" containing one of these
     * is not a definition at all — it is a failure that wandered
     * into the wrong field.
     */
    private static final String[] FETCH_FAILURE_MARKERS = {
            "no reference came back",
            "the reference fetch",
            "the picture fetch failed",
            "no picture came back",
    };

    /** Whole-text placeholders: a definition that IS one of these says nothing. */
    private static final String[] PLACEHOLDER_TEXTS = {
            "unknown", "n/a", "none", "no definition",
            "no definition available", "definition not available",
            "not available", "no summary available",
    };

    /** SCAD shape/module calls — the "this builds something" tokens. */
    private static final String[] SHAPE_CALLS = {
            "cube(", "cylinder(", "sphere(", "polyhedron(",
            "square(", "circle(", "polygon(",
            "linear_extrude(", "rotate_extrude(",
            "hull(", "minkowski(", "difference(", "union(", "intersection(",
            "translate(", "rotate(", "scale(", "mirror(", "resize(",
            "offset(", "import(", "text(", "module ",
    };

    private SelfCheck() { }

    // --- shared report types ----------------------------------------------------

    /** One checklist line: what was checked, pass/fail, and why. */
    static final class Item {
        final String label;
        final boolean pass;
        final String detail;

        Item(String label, boolean pass, String detail) {
            this.label = label;
            this.pass = pass;
            this.detail = detail == null ? "" : detail;
        }
    }

    /** A named checklist: the gate verdicts and the spoken reports. */
    static final class Report {
        final String title;
        final List<Item> items = new ArrayList<>();

        Report(String title) {
            this.title = title == null ? "" : title;
        }

        Report add(String label, boolean pass, String detail) {
            items.add(new Item(label, pass, detail));
            return this;
        }

        boolean allPass() {
            for (Item item : items) if (!item.pass) return false;
            return true;
        }

        int passCount() {
            int count = 0;
            for (Item item : items) if (item.pass) count++;
            return count;
        }

        /** The first failing item as "label — detail", or null when all pass. */
        String firstFailure() {
            for (Item item : items) {
                if (!item.pass) return item.label + " — " + item.detail;
            }
            return null;
        }

        /** The checklist in words: a summary line, then PASS/FAIL per item. */
        String toText() {
            StringBuilder out = new StringBuilder();
            out.append("Self-check — ").append(title).append(": ")
                    .append(passCount()).append(" of ").append(items.size())
                    .append(items.size() == 1 ? " check" : " checks").append(" passed.");
            for (Item item : items) {
                out.append('\n').append(item.pass ? "PASS" : "FAIL")
                        .append(" — ").append(item.label)
                        .append(": ").append(item.detail);
            }
            return out.toString();
        }
    }

    // --- the learn gate -----------------------------------------------------------

    /** Her current knowledge of a word: its definition, or null when unknown. */
    interface KnownLookup {
        String definitionFor(String word);
    }

    /** The learn gate's verdict: write this row, already known, or skip + why. */
    static final class LearnGate {
        enum Outcome { WRITE, ALREADY_KNOWN, SKIP }

        final Outcome outcome;
        /** The row to write (WRITE), or the passing row (ALREADY_KNOWN). */
        final LearnedLibrary.Row row;
        /** Why nothing is written (SKIP), or null. */
        final String reason;
        /** The checklist behind the verdict (the retry's, when it ran). */
        final Report report;
        /** True when the first distillation failed and the retry decided. */
        final boolean retried;

        private LearnGate(Outcome outcome, LearnedLibrary.Row row, String reason,
                          Report report, boolean retried) {
            this.outcome = outcome;
            this.row = row;
            this.reason = reason;
            this.report = report;
            this.retried = retried;
        }
    }

    /**
     * The learn gate: decides whether a fetched entry may be kept
     * in the learned library. Attempt 1 distills exactly as
     * v12.14 did; on a substance failure the gate RETRIES once,
     * re-deriving the definition from the fetched data the other
     * way (the summary's first sentence when the definition field
     * led, the condensed summary when the first sentence led) —
     * Mar's bounded auto-retry, inside the loop, no approval
     * asked. A word already known with an equal-or-better
     * definition is ALREADY_KNOWN: a pass, with no write.
     */
    static LearnGate gateLearn(String lookupWord, ReferenceLibrary.Entry fetched,
                               String date, KnownLookup known) {
        return gateLearn(lookupWord, fetched, date, known, LearnedLibrary.SOURCE_TAG);
    }

    /**
     * The same learn gate under a chosen source tag (v43): the
     * apprenticeship's Teach-looked-up rows are distilled with
     * {@link LearnedLibrary#SOURCE_TAG_GEMINI} so the shelved row
     * itself says who did the looking. The checklist, the bounded
     * retry and the ALREADY_KNOWN rule are identical — one gate
     * for every road into the book.
     */
    static LearnGate gateLearn(String lookupWord, ReferenceLibrary.Entry fetched,
                               String date, KnownLookup known, String sourceTag) {
        if (fetched == null) {
            Report report = new Report("learn gate");
            report.add("a definition was distilled", false,
                    "the fetch delivered no entry at all — nothing to check");
            return new LearnGate(LearnGate.Outcome.SKIP, null,
                    report.firstFailure(), report, false);
        }
        LearnedLibrary.Row first = LearnedLibrary.distill(lookupWord, fetched, date,
                sourceTag);
        Evaluation attempt = evaluateLearned(first, lookupWord, known);
        if (attempt.outcome != LearnGate.Outcome.SKIP) {
            return new LearnGate(attempt.outcome, first, null, attempt.report, false);
        }
        // Bounded auto-retry: re-derive the definition the other
        // way from the same fetched data, then judge again.
        ReferenceLibrary.Entry rederived = rederive(fetched);
        if (rederived == null) {
            return new LearnGate(LearnGate.Outcome.SKIP, null,
                    attempt.report.firstFailure(), attempt.report, true);
        }
        LearnedLibrary.Row second = LearnedLibrary.distill(lookupWord, rederived, date,
                sourceTag);
        if (second != null && first != null
                && second.definition.equals(first.definition)) {
            // The re-derivation produced the same text — judging it
            // again would judge the same failure twice.
            return new LearnGate(LearnGate.Outcome.SKIP, null,
                    attempt.report.firstFailure(), attempt.report, true);
        }
        Evaluation retry = evaluateLearned(second, lookupWord, known);
        if (retry.outcome != LearnGate.Outcome.SKIP) {
            return new LearnGate(retry.outcome, second, null, retry.report, true);
        }
        return new LearnGate(LearnGate.Outcome.SKIP, null,
                retry.report.firstFailure(), retry.report, true);
    }

    /** One distillation judged against the learn checklist. */
    private static final class Evaluation {
        final LearnGate.Outcome outcome;
        final Report report;

        Evaluation(LearnGate.Outcome outcome, Report report) {
            this.outcome = outcome;
            this.report = report;
        }
    }

    private static Evaluation evaluateLearned(LearnedLibrary.Row row, String lookupWord,
                                              KnownLookup known) {
        Report report = new Report("learn gate");
        if (row == null) {
            report.add("a definition was distilled", false,
                    "the fetched entry held no definition and no summary worth keeping");
            return new Evaluation(LearnGate.Outcome.SKIP, report);
        }
        report.add("a definition was distilled", true,
                "kept as '" + row.word + "' (" + row.definition.length() + " characters)");
        String definition = row.definition == null ? "" : row.definition.trim();
        int words = wordCount(definition);
        boolean placeholder = isPlaceholder(definition);
        report.add("the definition is substantive",
                words >= MIN_DEFINITION_WORDS && !placeholder,
                placeholder
                        ? "'" + definition + "' is placeholder text, not a definition"
                        : words + (words == 1 ? " word" : " words")
                                + " — a definition needs at least " + MIN_DEFINITION_WORDS
                                + " to say anything");
        String normalizedDefinition = ReferenceDatabase.normalize(definition);
        boolean justTheWord = normalizedDefinition.isEmpty()
                || normalizedDefinition.equals(ReferenceDatabase.normalize(row.word))
                || normalizedDefinition.equals(ReferenceDatabase.normalize(lookupWord));
        report.add("the definition is not just the word itself", !justTheWord,
                justTheWord
                        ? "the 'definition' only repeats the word — it defines nothing"
                        : "it says what the word means, in other words");
        String marker = failureMarkerIn(definition);
        report.add("the definition carries no fetch-failure text", marker == null,
                marker == null
                        ? "no failure or error text in it"
                        : "it contains the fetcher's failure text '" + marker
                                + "' — a failed lookup, not a definition");
        String[] fields = row.toTsvLine().split("\t", -1);
        boolean sixFields = fields.length == 6
                && !row.word.isEmpty() && !row.definition.isEmpty()
                && !row.source.isEmpty() && !row.synonyms.isEmpty();
        report.add("all six fields survive cleaning", sixFields,
                sixFields
                        ? "word, part of speech, category, definition, synonyms and "
                                + "the source/date stamp all present after tab/newline cleaning"
                        : "the row does not come through cleaning as six full fields");
        if (!report.allPass()) return new Evaluation(LearnGate.Outcome.SKIP, report);
        // Already known? An equal-or-better definition in her
        // books makes this a pass with NO write (the dedup the
        // store itself keeps, judged here before any write).
        String knownDefinition = null;
        if (known != null) {
            try {
                knownDefinition = known.definitionFor(row.word);
            } catch (Throwable ignored) {
                knownDefinition = null;
            }
        }
        if (knownDefinition != null && !knownDefinition.trim().isEmpty()) {
            int knownWords = wordCount(knownDefinition);
            if (knownWords >= words) {
                report.add("not already known with an equal-or-better definition", true,
                        "already in her books with a " + knownWords
                                + "-word definition — nothing new to write");
                return new Evaluation(LearnGate.Outcome.ALREADY_KNOWN, report);
            }
            report.add("not already known with an equal-or-better definition", true,
                    "she knows a shorter version (" + knownWords
                            + " words) — this one says more, so it is worth keeping");
        } else {
            report.add("not already known with an equal-or-better definition", true,
                    "not in her books yet");
        }
        return new Evaluation(LearnGate.Outcome.WRITE, report);
    }

    /**
     * The retry's re-derivation: a copy of the fetched entry whose
     * definition field leads with the OTHER source text — the
     * summary's first sentence when the entry's own definition
     * led attempt 1, the condensed full summary when the first
     * sentence led. Null when there is no other text to derive
     * from.
     */
    private static ReferenceLibrary.Entry rederive(ReferenceLibrary.Entry fetched) {
        String definition = fetched.definition == null ? "" : fetched.definition.trim();
        String summary = fetched.summary == null ? "" : fetched.summary.trim();
        String alternate;
        if (!definition.isEmpty() && !summary.isEmpty()) {
            alternate = firstSentence(summary);
        } else if (definition.isEmpty() && !summary.isEmpty()) {
            alternate = LearnedLibrary.concise(summary);
        } else {
            return null;
        }
        if (alternate == null || alternate.trim().isEmpty()
                || alternate.trim().equals(definition)) return null;
        ReferenceLibrary.Entry copy = new ReferenceLibrary.Entry();
        copy.title = fetched.title;
        copy.key = fetched.key;
        copy.definition = alternate.trim();
        copy.summary = fetched.summary;
        if (fetched.synonyms != null) copy.synonyms.addAll(fetched.synonyms);
        copy.sourceName = fetched.sourceName;
        return copy;
    }

    private static String firstSentence(String text) {
        String trimmed = text == null ? "" : text.trim();
        int end = trimmed.indexOf(". ");
        return end > 0 ? trimmed.substring(0, end + 1) : trimmed;
    }

    private static int wordCount(String text) {
        if (text == null) return 0;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return 0;
        return trimmed.split("\\s+").length;
    }

    private static boolean isPlaceholder(String definition) {
        String normalized = definition == null ? ""
                : definition.trim().toLowerCase(Locale.US);
        for (String placeholder : PLACEHOLDER_TEXTS) {
            if (normalized.equals(placeholder)) return true;
        }
        return false;
    }

    /** The fetcher failure phrase inside a text, or null when clean. */
    private static String failureMarkerIn(String definition) {
        if (definition == null) return null;
        String lowered = definition.toLowerCase(Locale.US);
        for (String marker : FETCH_FAILURE_MARKERS) {
            if (lowered.contains(marker)) return marker;
        }
        return null;
    }

    // --- the promote gate ---------------------------------------------------------

    /** The promote gate's verdict: pass, or fail + the reason it names. */
    static final class PromoteGate {
        final boolean pass;
        /** The first failing check as "label — detail", or null on pass. */
        final String reason;
        final Report report;

        private PromoteGate(Report report) {
            this.report = report;
            this.pass = report.allPass();
            this.reason = report.firstFailure();
        }
    }

    /**
     * The promote gate: judges a finished build's artifacts before
     * the shelf may keep them. The SCAD must be non-empty, must
     * build something (a shape/module call), and must have
     * balanced braces; the artifact must match the size she said
     * she built (the stated height, rounded, appears in the SCAD
     * parameters — or the recorded dims are present and all
     * positive); and the STL, when there is one, must hold at
     * least one real triangle, counted from the file itself by
     * {@link #stlFacetCount} (v12.16: a non-empty file is not
     * enough — an export whose boolean cancelled out writes a
     * stub STL, a header with zero triangles in it). A missing
     * STL is not a failure — plenty of builds are SCAD-only on
     * the shelf.
     */
    static PromoteGate gatePromote(String scadText, float heightMm, float[] dims,
                                   File stlFile) {
        Report report = new Report("promote gate");
        boolean hasScad = scadText != null && !scadText.trim().isEmpty();
        report.add("the SCAD is not empty", hasScad,
                scadText == null
                        ? "no SCAD text at all — there is nothing to shelve"
                        : hasScad
                                ? scadText.length() + " characters of SCAD"
                                : "the SCAD is blank — there is nothing to shelve");
        String shapeCall = hasScad ? shapeCallIn(scadText) : null;
        report.add("the SCAD builds something", shapeCall != null,
                shapeCall != null
                        ? "it calls " + shapeCall + " — real geometry, not just comments"
                        : "no shape or module call in it — it would render nothing");
        boolean balanced = hasScad && bracesBalanced(scadText);
        report.add("the SCAD's braces balance", balanced,
                balanced
                        ? "every { is closed — the structure is whole"
                        : "the braces do not balance — the SCAD is broken mid-shape");
        // The size she SAID she built, matched against the artifact.
        boolean heightInScad = false;
        if (hasScad && heightMm > 0f) {
            long rounded = Math.round(heightMm);
            heightInScad = Pattern.compile(
                    "(?<![0-9.])" + rounded + "(?:\\.0+)?(?![0-9.])")
                    .matcher(scadText).find();
        }
        boolean dimsPositive = dims != null && dims.length == 3
                && dims[0] > 0f && dims[1] > 0f && dims[2] > 0f;
        boolean sizeMatches = heightInScad || dimsPositive;
        report.add("the artifact matches the stated size", sizeMatches,
                heightInScad
                        ? "the stated height (" + Math.round(heightMm)
                                + " mm) appears in the SCAD parameters"
                        : dimsPositive
                                ? "the recorded size ("
                                        + Math.round(dims[0]) + " x " + Math.round(dims[1])
                                        + " x " + Math.round(dims[2])
                                        + " mm) is present and all positive"
                                : "the SCAD does not name the stated height ("
                                        + Math.round(heightMm)
                                        + " mm) and no all-positive size was recorded — "
                                        + "the artifact does not provably match what she said she built");
        if (stlFile == null) {
            report.add("the STL, when there is one, is real", true,
                    "no STL in this build — SCAD only, which the shelf allows");
        } else if (!stlFile.isFile()) {
            report.add("the STL, when there is one, is real", true,
                    "no STL file came out of the sandbox — SCAD only, which the shelf allows");
        } else {
            // v12.16: the file is facet-counted, not just weighed.
            // The count parsed from the file is the ground truth —
            // a render outcome's own triangle number never
            // substitutes for reading the file.
            long facets = stlFacetCount(stlFile);
            if (facets > 0L) {
                report.add("the STL, when there is one, is real", true,
                        "the STL holds " + facets
                                + (facets == 1L ? " triangle" : " triangles")
                                + ", counted from the file itself ("
                                + stlFile.length() + " bytes)");
            } else if (facets == 0L) {
                report.add("the STL, when there is one, is real", false,
                        "the sandbox STL is a stub — 0 triangles"
                                + (stlFile.length() == 0L
                                        ? " (the file is empty (0 bytes))"
                                        : " in " + stlFile.length() + " bytes")
                                + " — a boolean that cancelled out, or an export "
                                + "that wrote only a header, not a model");
            } else {
                report.add("the STL, when there is one, is real", false,
                        "the sandbox STL cannot be read as an STL at all ("
                                + stlFile.length() + " bytes) — truncated against "
                                + "its own header, unreadable, or not an STL");
            }
        }
        return new PromoteGate(report);
    }

    /** The first shape/module call token in a SCAD text, or null. */
    private static String shapeCallIn(String scadText) {
        String lowered = scadText.toLowerCase(Locale.US);
        for (String token : SHAPE_CALLS) {
            if (lowered.contains(token)) return token.trim();
        }
        return null;
    }

    /**
     * Cheap structural sanity: braces balance, ignoring braces
     * inside // comments, block comments, and string literals.
     */
    private static boolean bracesBalanced(String scadText) {
        int depth = 0;
        int i = 0;
        int n = scadText.length();
        while (i < n) {
            char c = scadText.charAt(i);
            if (c == '/' && i + 1 < n && scadText.charAt(i + 1) == '/') {
                int end = scadText.indexOf('\n', i);
                i = end < 0 ? n : end + 1;
                continue;
            }
            if (c == '/' && i + 1 < n && scadText.charAt(i + 1) == '*') {
                int end = scadText.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
                continue;
            }
            if (c == '"') {
                i++;
                while (i < n) {
                    char s = scadText.charAt(i);
                    if (s == '\\') { i += 2; continue; }
                    if (s == '"') { i++; break; }
                    i++;
                }
                continue;
            }
            if (c == '{') depth++;
            if (c == '}') {
                depth--;
                if (depth < 0) return false;
            }
            i++;
        }
        return depth == 0;
    }

    // --- STL facet counting (v12.16) ------------------------------------------------

    /**
     * The ASCII facet scan stops counting here: a count this big
     * is a pass many times over, and the exact number has stopped
     * mattering. A return of exactly this value means "at least
     * this many".
     */
    static final int ASCII_FACET_COUNT_CAP = 1_000_000;

    /**
     * Counts the triangles an STL file actually holds, reading
     * the FILE itself — never a renderer's own say-so, because
     * the whole point is catching an export that reported
     * success and wrote nothing (Teach's catch, v12.16: an
     * OpenSCAD headless export whose boolean difference() or
     * union() cancels out writes a stub — just the header bytes,
     * or a "solid … endsolid" with no facets in it — and a stub
     * has bytes in it, so v12.15's exists-and-non-empty check
     * passed it).
     *
     * Returns the facet count: 0 for a file that reads as an
     * STL holding no triangles (the 84-byte binary stub, an
     * ASCII solid with no facets, a zero-length file), or -1
     * when the file is missing, unreadable, truncated against
     * its own header, or not an STL at all.
     *
     * THE RULE, exactly as implemented: a file is read as
     * BINARY when its length is exactly 84 + 50 × the
     * little-endian uint32 triangle count at offset 80 (an
     * 80-byte header, 4 count bytes, then 50 bytes per
     * triangle). That length equation is the disambiguation —
     * some binary STLs open with the bytes "solid", so the
     * header word alone never decides. A binary-shaped file
     * (≥ 84 bytes, not opening with "solid", count field
     * non-zero) whose length does NOT satisfy the equation is
     * truncated or corrupt: -1, never a guess. Anything else is
     * scanned as ASCII: it must open with "solid", and its
     * count is its number of "facet normal" lines.
     *
     * Cheap by construction: the binary path reads the first
     * 84 bytes only, never the body; the ASCII path streams
     * line by line and stops reading once the count reaches
     * {@link #ASCII_FACET_COUNT_CAP}. Never throws.
     */
    static long stlFacetCount(File stlFile) {
        try {
            if (stlFile == null || !stlFile.isFile()) return -1;
            long length = stlFile.length();
            if (length == 0L) return 0;
            byte[] head = new byte[(int) Math.min(length, 84L)];
            try (InputStream in = new FileInputStream(stlFile)) {
                int read = 0;
                while (read < head.length) {
                    int n = in.read(head, read, head.length - read);
                    if (n < 0) break;
                    read += n;
                }
                if (read < head.length) return -1; // shrank under the read
            }
            boolean opensSolid = head.length >= 5
                    && head[0] == 's' && head[1] == 'o' && head[2] == 'l'
                    && head[3] == 'i' && head[4] == 'd';
            if (length >= 84L) {
                long headerCount = (head[80] & 0xFFL)
                        | ((head[81] & 0xFFL) << 8)
                        | ((head[82] & 0xFFL) << 16)
                        | ((head[83] & 0xFFL) << 24);
                if (length == 84L + 50L * headerCount) {
                    return headerCount; // binary, consistent with its own header
                }
                if (!opensSolid && headerCount > 0L) {
                    return -1; // binary-shaped, but truncated or corrupt
                }
            }
            if (!opensSolid) return -1; // not an STL at all
            // ASCII: stream the lines, counting "facet normal" lines.
            long facets = 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(stlFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains("facet normal")) {
                        facets++;
                        if (facets >= ASCII_FACET_COUNT_CAP) return facets;
                    }
                }
            }
            return facets;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    // --- the "self check" command: last build + flat-file integrity ---------------

    /**
     * The checklist over the most recent shelved build: the
     * promote gate's checks, run against the SHELVED artifacts
     * (the recorded size, the SCAD as shelved, the STL as shelved).
     * A shelf with nothing on it yet fails this one item honestly
     * — there is no build to check.
     */
    static Report checkLastBuild(ProjectShelf.ProjectRecord record, String scadText,
                                 File stlFile) {
        if (record == null) {
            Report report = new Report("the last build");
            report.add("the last build", false,
                    "nothing has been shelved yet — build something and it lands "
                            + "on the project shelf, where I can check it");
            return report;
        }
        PromoteGate gate = gatePromote(scadText, record.heightMm, record.dims, stlFile);
        Report report = new Report("the last build ('" + record.title + "')");
        report.items.addAll(gate.report.items);
        return report;
    }

    /**
     * Integrity read-back of learned_library.tsv: every non-blank
     * line must split into exactly 6 fields (docs/FLAT_FILE_SCHEMA.md).
     * {@code lines} == null means the file does not exist yet —
     * a pass (nothing has been learned, so nothing can be corrupt).
     * Bad lines are named by their 1-based line numbers.
     */
    static Item scanLearnedTsv(List<String> lines) {
        String label = "learned_library.tsv integrity";
        if (lines == null) {
            return new Item(label, true,
                    "not created yet — no words learned on disk, so nothing to corrupt");
        }
        int rows = 0;
        List<Integer> bad = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.trim().isEmpty()) continue;
            rows++;
            if (line.split("\t", -1).length != 6) bad.add(i + 1);
        }
        if (!bad.isEmpty()) {
            return new Item(label, false,
                    rows + (rows == 1 ? " row" : " rows") + " read, but line"
                            + (bad.size() == 1 ? " " : "s ") + joinNumbers(bad)
                            + (bad.size() == 1 ? " does" : " do")
                            + " not split into 6 fields");
        }
        return new Item(label, true,
                rows + (rows == 1 ? " row" : " rows")
                        + ", every row parses to 6 fields");
    }

    /**
     * Integrity read-back of projects/index.jsonl: every non-blank
     * line must parse as a JSON object (docs/FLAT_FILE_SCHEMA.md).
     * {@code lines} == null means the file does not exist yet —
     * a pass (an empty shelf). Bad lines are named by number.
     */
    static Item scanShelfIndex(List<String> lines) {
        String label = "projects/index.jsonl integrity";
        if (lines == null) {
            return new Item(label, true,
                    "not created yet — the shelf is empty, so nothing to corrupt");
        }
        int rows = 0;
        List<Integer> bad = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.trim().isEmpty()) continue;
            rows++;
            try {
                new JSONObject(line);
            } catch (Throwable ignored) {
                bad.add(i + 1);
            }
        }
        if (!bad.isEmpty()) {
            return new Item(label, false,
                    rows + (rows == 1 ? " line" : " lines") + " read, but line"
                            + (bad.size() == 1 ? " " : "s ") + joinNumbers(bad)
                            + (bad.size() == 1 ? " is" : " are") + " not valid JSON");
        }
        return new Item(label, true,
                rows + (rows == 1 ? " line" : " lines")
                        + ", every line parses as JSON");
    }

    /**
     * Integrity read-back of library_models/index.jsonl (v12.17):
     * every non-blank line must parse as a JSON object
     * (docs/FLAT_FILE_SCHEMA.md §4). {@code lines} == null means
     * the file does not exist yet — a pass (no verified models
     * are kept, so nothing can be corrupt). Bad lines are named
     * by number. The "self check" command appends this item to
     * the flat-file report {@link #fileIntegrityReport} builds.
     */
    static Item scanLibraryModelsIndex(List<String> lines) {
        String label = "library_models/index.jsonl integrity";
        if (lines == null) {
            return new Item(label, true,
                    "not created yet — no verified models are kept, so nothing to corrupt");
        }
        int rows = 0;
        List<Integer> bad = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.trim().isEmpty()) continue;
            rows++;
            try {
                new JSONObject(line);
            } catch (Throwable ignored) {
                bad.add(i + 1);
            }
        }
        if (!bad.isEmpty()) {
            return new Item(label, false,
                    rows + (rows == 1 ? " line" : " lines") + " read, but line"
                            + (bad.size() == 1 ? " " : "s ") + joinNumbers(bad)
                            + (bad.size() == 1 ? " is" : " are") + " not valid JSON");
        }
        return new Item(label, true,
                rows + (rows == 1 ? " line" : " lines")
                        + ", every line parses as JSON");
    }

    /** The two integrity items as one report (the "self check" command's second half). */
    static Report fileIntegrityReport(List<String> learnedTsvLines,
                                      List<String> shelfIndexLines) {
        Report report = new Report("her flat files");
        report.items.add(scanLearnedTsv(learnedTsvLines));
        report.items.add(scanShelfIndex(shelfIndexLines));
        return report;
    }

    /**
     * The full "self check" answer in words: the last build's
     * checklist, then the flat files' integrity — the exact text
     * the deterministic command returns and the self_check tool
     * hands back to whichever brain called it.
     */
    static String fullCheckText(Report lastBuild, Report integrity) {
        StringBuilder out = new StringBuilder();
        out.append("Here is my self-check — the checklist I run over my own work "
                + "before I keep or shelve anything.\n");
        out.append(lastBuild.toText());
        out.append('\n').append(integrity.toText());
        boolean allPass = lastBuild.allPass() && integrity.allPass();
        out.append('\n').append(allPass
                ? "Everything checks out — what I kept and shelved is what I said it was."
                : "Some of it does not check out — the FAIL lines above say exactly "
                        + "what didn't line up. Nothing failed silently.");
        return out.toString();
    }

    private static String joinNumbers(List<Integer> numbers) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < numbers.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(numbers.get(i));
        }
        return out.toString();
    }
}
