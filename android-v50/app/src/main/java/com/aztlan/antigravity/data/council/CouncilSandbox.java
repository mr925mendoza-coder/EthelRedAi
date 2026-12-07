package com.aztlan.antigravity.data.council;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * THE BIG SANDBOX (EthelRedAi v47; Mar's design, 2026-12-06
 * 21:12 PST, correcting Merlin): "It's not that one little guy
 * stops the line, because that would make the app crash. It's
 * in the sandbox where all you guys talk and communicate.
 * Everybody has their own little sandbox, but then everybody
 * else also comes out of that sandbox to the bigger sandbox."
 *
 * Every agent keeps his own little sandbox (his process, his
 * book, his seat — the dolls). The BIG sandbox is the shared
 * room they come out into: deliberation entries — who spoke, on
 * which channel, what they said, when, wearing which
 * provenance. The ears append here; debriefs append here; the
 * council surface reads here.
 *
 * THE WALL IS REAL, IN CODE: this store is a flat file
 * (council_sandbox.jsonl) in the Shadow's workspace — a book
 * file, so the memory bundle carries it like every other book.
 * Nothing in the sandbox can touch the flight line:
 *   - this class imports NOTHING from the flight/apply path
 *     (no brain gate, no bridge, no executors) — the bench
 *     scans this package's sources and fails if that changes;
 *   - an entry leaves the sandbox ONLY by promotion through
 *     the existing doors: (a) it becomes a logbook/library
 *     entry through the learn gate (CouncilBookGate →
 *     FlightLogbook.recordLesson), or (b) a command goes
 *     through the existing apply gate — and the sandbox itself
 *     never issues commands at all.
 * Talk can shake the walls in here; the line feels nothing.
 *
 * Pure file work — no Android — so the bench drives it whole.
 * Appends never throw: a failed write returns false and the
 * caller states it.
 */
public final class CouncilSandbox {

    /** The sandbox's file name inside the Shadow's workspace. */
    public static final String FILE_NAME = "council_sandbox.jsonl";

    /** The speaker name the pilot's own deliberation entries wear. */
    public static final String SPEAKER_SELF = "Ethel (herself)";

    private CouncilSandbox() {}

    /** One deliberation entry: who spoke, on which ear, what, when, wearing what stamp. */
    public static final class Entry {
        public long ts;
        public String speaker = "";
        public String channel = "";
        public String text = "";
        public String provenance = "";

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("ts", ts);
                json.put("speaker", speaker == null ? "" : speaker);
                json.put("channel", channel == null ? "" : channel);
                json.put("text", text == null ? "" : text);
                json.put("provenance", provenance == null ? "" : provenance);
            } catch (Throwable ignored) {
                // org.json puts of non-null keys do not fail here.
            }
            return json;
        }

        public static Entry fromJson(JSONObject json) {
            Entry entry = new Entry();
            if (json == null) return entry;
            entry.ts = json.optLong("ts", 0L);
            entry.speaker = json.optString("speaker", "");
            entry.channel = json.optString("channel", "");
            entry.text = json.optString("text", "");
            entry.provenance = json.optString("provenance", "");
            return entry;
        }

        /** One display line, for the surfaces (app panel + wrapper). */
        public String line() {
            return "[" + (channel == null ? "" : channel) + "] "
                    + (speaker == null ? "" : speaker) + ": "
                    + (text == null ? "" : text);
        }
    }

    /** The sandbox file inside a workspace root. */
    public static File storeFile(File workspaceRoot) {
        return new File(workspaceRoot, FILE_NAME);
    }

    /**
     * Appends one deliberation entry. The channel must be one of
     * the five and the text non-blank — a torn or anonymous entry
     * is refused (false), never written. The provenance defaults
     * to the channel's stamp. Never throws.
     */
    public static boolean append(File workspaceRoot, String speaker, String channel,
                                 String text, String provenance) {
        if (workspaceRoot == null) return false;
        if (!CouncilChannels.known(channel)) return false;
        if (text == null || text.trim().isEmpty()) return false;
        Entry entry = new Entry();
        entry.ts = System.currentTimeMillis();
        entry.speaker = speaker == null || speaker.trim().isEmpty()
                ? CouncilChannels.displayName(channel) : speaker.trim();
        entry.channel = channel;
        entry.text = text.trim();
        entry.provenance = provenance == null || provenance.trim().isEmpty()
                ? CouncilChannels.provenanceFor(channel) : provenance.trim();
        return appendLine(workspaceRoot, entry.toJson().toString());
    }

    /** Every entry in the sandbox, in file order. A missing sandbox reads as empty. */
    public static List<Entry> readAll(File workspaceRoot) {
        List<Entry> out = new ArrayList<>();
        if (workspaceRoot == null) return out;
        File file = storeFile(workspaceRoot);
        if (!file.isFile()) return out;
        try (InputStream in = new FileInputStream(file)) {
            String text = new String(readAllBytes(in), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                try {
                    out.add(Entry.fromJson(new JSONObject(trimmed)));
                } catch (Throwable ignored) {
                    // A torn line is skipped, never fatal: the
                    // sandbox is append-only and a crash can tear
                    // the tail.
                }
            }
        } catch (Throwable ignored) {
            // An unreadable sandbox reads as the entries gathered
            // so far.
        }
        return out;
    }

    /** The newest [max] entries, oldest first — the tail the surfaces show. */
    public static List<Entry> tail(File workspaceRoot, int max) {
        List<Entry> all = readAll(workspaceRoot);
        while (all.size() > Math.max(0, max)) all.remove(0);
        return all;
    }

    /** The tail as display lines. */
    public static List<String> tailLines(File workspaceRoot, int max) {
        List<String> out = new ArrayList<>();
        for (Entry entry : tail(workspaceRoot, max)) out.add(entry.line());
        return out;
    }

    private static boolean appendLine(File workspaceRoot, String line) {
        try {
            if (!workspaceRoot.isDirectory() && !workspaceRoot.mkdirs()) return false;
            File file = storeFile(workspaceRoot);
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static byte[] readAllBytes(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) != -1) buffer.write(chunk, 0, read);
        return buffer.toByteArray();
    }
}
