package com.aztlan.antigravity.data.shadow;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The pilot's LOGBOOK (EthelRedAi v46 — Mar's pilot-training
 * design, 2026-12-06): (drone profile, state → correct action)
 * entries, persisted as {@code flight_logbook.jsonl} in the
 * Shadow's workspace — a book file, so the memory bundle carries
 * it like every other book (MemoryBundle's book set).
 *
 * THE DESIGN (Mar's words, fused): the WHOLE manual lives in the
 * book — never stuffed raw into the dispatcher's little purse.
 * What rides per dispatch call is the tight flight-manual
 * CONTRACT (FlightContract) plus a few logbook entries. Training
 * is the LOGBOOK LOOP, no retraining:
 *   - drills run one maneuver at a time per drone profile;
 *   - every FAILED drill becomes a new logbook entry;
 *   - flight logs replay into debriefs, and debriefs patch the
 *     logbook the same way.
 *
 * THE CURRICULUM SOURCE IS THE DRONE'S OWN MANUAL — the SDK
 * documentation (Mar's correction, 2026-12-06: "Not the one for
 * the app. We don't give them that one… the one for the actual
 * drone"). The Tello seed below is written from the TELLO SDK
 * command language (SDK 1.3 / 2.0 / 3.0 guides, in Mar's Drive):
 * the aircraft's own commands, ranges and state words. The Tello
 * APP user manual is not a source for anything in this file.
 *
 * THE LEARN GATE for this book: an entry may be appended ONLY
 * through {@link #recordLesson} (drills and debriefs) or the
 * one-time SDK seed — and recordLesson validates before it
 * writes: the action must be a word of the profile's known
 * command language (the seed vocabulary plus her flight shelf),
 * the state must be non-blank, and the provenance must be one of
 * the known stamps. An entry that fails the gate is refused in
 * words (the return value), never written. Dedup is by
 * (profile, state, action) hash, like the run recipes: the same
 * lesson is never written twice; the first telling stands.
 *
 * Pure file work — no Android — so the bench drives it whole.
 * Appends never throw to the caller: a failed write returns a
 * stated refusal line instead.
 */
public final class FlightLogbook {

    /** The logbook's file name inside the Shadow's workspace. */
    public static final String FILE_NAME = "flight_logbook.jsonl";

    /** The drone profile the seed curriculum covers. */
    public static final String PROFILE_TELLO = "tello";

    /** Provenance stamps the gate accepts. */
    public static final String PROVENANCE_SDK_SEED = "sdk_seed";
    public static final String PROVENANCE_DRILL = "drill";
    public static final String PROVENANCE_DEBRIEF = "debrief";
    public static final String PROVENANCE_TEACH = "teach";

    /**
     * v47 — THE COUNCIL's stamps: a lesson filed through the
     * council's gate-into-book (CouncilBookGate) wears the stamp
     * of the ear it arrived on. MERLIN's council filings wear the
     * node's own stamp; the SELF ear's council filings wear
     * council_self (the raw drill/debrief doors above keep their
     * v46 stamps — the same ear through the older doors).
     */
    public static final String PROVENANCE_MERLIN_NODE = "merlin_node";
    public static final String PROVENANCE_COUNCIL_MIRIL = "council_miril";
    public static final String PROVENANCE_COUNCIL_RESIDENT = "council_resident";
    public static final String PROVENANCE_COUNCIL_SELF = "council_self";

    private static final Set<String> PROVENANCES = new LinkedHashSet<>();
    static {
        PROVENANCES.add(PROVENANCE_SDK_SEED);
        PROVENANCES.add(PROVENANCE_DRILL);
        PROVENANCES.add(PROVENANCE_DEBRIEF);
        PROVENANCES.add(PROVENANCE_TEACH);
        PROVENANCES.add(PROVENANCE_MERLIN_NODE);
        PROVENANCES.add(PROVENANCE_COUNCIL_MIRIL);
        PROVENANCES.add(PROVENANCE_COUNCIL_RESIDENT);
        PROVENANCES.add(PROVENANCE_COUNCIL_SELF);
    }

    private FlightLogbook() {}

    /** One logbook entry: on this profile, in this state, the correct action. */
    public static final class Entry {
        public long ts;
        public String profile = "";
        public String state = "";
        public String action = "";
        public String note = "";
        public String provenance = "";
        public String hash = "";

        public JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("ts", ts);
                json.put("profile", profile == null ? "" : profile);
                json.put("state", state == null ? "" : state);
                json.put("action", action == null ? "" : action);
                json.put("note", note == null ? "" : note);
                json.put("provenance", provenance == null ? "" : provenance);
                json.put("hash", hash == null ? "" : hash);
            } catch (Throwable ignored) {
                // org.json puts of non-null keys do not fail here.
            }
            return json;
        }

        public static Entry fromJson(JSONObject json) {
            Entry entry = new Entry();
            if (json == null) return entry;
            entry.ts = json.optLong("ts", 0L);
            entry.profile = json.optString("profile", "");
            entry.state = json.optString("state", "");
            entry.action = json.optString("action", "");
            entry.note = json.optString("note", "");
            entry.provenance = json.optString("provenance", "");
            entry.hash = json.optString("hash", "");
            return entry;
        }
    }

    /** The logbook file inside a workspace root. */
    public static File storeFile(File workspaceRoot) {
        return new File(workspaceRoot, FILE_NAME);
    }

    /** Every entry in the book, in file order. A missing book reads as empty. */
    public static List<Entry> readAll(File workspaceRoot) {
        List<Entry> out = new ArrayList<>();
        File file = storeFile(workspaceRoot);
        if (workspaceRoot == null || !file.isFile()) return out;
        try (InputStream in = new FileInputStream(file)) {
            String text = new String(readAllBytes(in), StandardCharsets.UTF_8);
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                try {
                    out.add(Entry.fromJson(new JSONObject(trimmed)));
                } catch (Throwable ignored) {
                    // A torn line is skipped, never fatal: the book
                    // is append-only and a crash can tear the tail.
                }
            }
        } catch (Throwable ignored) {
            // An unreadable book reads as the entries gathered so
            // far — stated by callers via size, never hidden.
        }
        return out;
    }

    /** Entries for one drone profile. */
    public static List<Entry> forProfile(File workspaceRoot, String profile) {
        List<Entry> out = new ArrayList<>();
        for (Entry entry : readAll(workspaceRoot)) {
            if (entry.profile.equals(profile)) out.add(entry);
        }
        return out;
    }

    /**
     * Entries whose state matches [stateWords] (case-insensitive
     * substring over the state text), newest last, capped at
     * [max] — the slice the flight contract rides with.
     */
    public static List<Entry> matching(File workspaceRoot, String profile,
                                       String stateWords, int max) {
        List<Entry> out = new ArrayList<>();
        String needle = stateWords == null ? "" : stateWords.trim().toLowerCase(Locale.US);
        for (Entry entry : forProfile(workspaceRoot, profile)) {
            if (needle.isEmpty()
                    || entry.state.toLowerCase(Locale.US).contains(needle)
                    || needle.contains(entry.state.toLowerCase(Locale.US))) {
                out.add(entry);
            }
        }
        while (out.size() > Math.max(0, max)) out.remove(0);
        return out;
    }

    // --- the learn gate ---------------------------------------------------

    /**
     * The gate's verdict on a candidate lesson, in words — an
     * empty string means the lesson may be shelved. THE GATE:
     * known profile, non-blank state, an action inside the
     * profile's command language, a known provenance stamp.
     */
    public static String gateRefusal(String profile, String state,
                                     String action, String provenance) {
        if (profile == null || profile.trim().isEmpty()) {
            return "logbook lesson refused: no drone profile named";
        }
        if (state == null || state.trim().isEmpty()) {
            return "logbook lesson refused: no state given — a lesson is (state → action)";
        }
        if (action == null || !knownActions(profile).contains(action.trim())) {
            return "logbook lesson refused: '" + action + "' is not in the "
                    + profile + " command language — the logbook only teaches "
                    + "actions the aircraft actually speaks";
        }
        if (provenance == null || !PROVENANCES.contains(provenance)) {
            return "logbook lesson refused: unknown provenance '" + provenance + "'";
        }
        return "";
    }

    /**
     * The drill/debrief door: validate through the gate, dedupe,
     * append. Returns the line the caller states — a shelved
     * confirmation or the gate's refusal. Never throws.
     */
    public static String recordLesson(File workspaceRoot, String profile, String state,
                                      String action, String note, String provenance) {
        String refusal = gateRefusal(profile, state, action, provenance);
        if (!refusal.isEmpty()) return refusal;
        Entry entry = new Entry();
        entry.ts = System.currentTimeMillis();
        entry.profile = profile.trim();
        entry.state = state.trim();
        entry.action = action.trim();
        entry.note = note == null ? "" : note.trim();
        entry.provenance = provenance;
        entry.hash = hashOf(entry.profile, entry.state, entry.action);
        for (Entry existing : readAll(workspaceRoot)) {
            if (entry.hash.equals(existing.hash)) {
                return "logbook: that lesson already stands (" + entry.profile
                        + ": " + entry.state + " → " + entry.action + ") — not written twice";
            }
        }
        if (!appendLine(workspaceRoot, entry.toJson().toString())) {
            return "logbook: the lesson could not be written — the book did not change";
        }
        return "logbook: lesson shelved (" + entry.profile + ": " + entry.state
                + " → " + entry.action + ", " + entry.provenance + ")";
    }

    /**
     * A drill's outcome (the drill hook): a PASSED drill writes
     * nothing (the book teaches from failures and debriefs); a
     * FAILED drill becomes a lesson through the gate — the state
     * is the maneuver's setup, the action is what should have
     * happened.
     */
    public static String recordDrillOutcome(File workspaceRoot, String profile,
                                            String maneuverState, String correctAction,
                                            boolean passed, String note) {
        if (passed) return "drill passed — no logbook entry (the book learns from failures)";
        return recordLesson(workspaceRoot, profile, maneuverState, correctAction,
                note, PROVENANCE_DRILL);
    }

    /** A flight-log replay's debrief (the debrief hook): one lesson through the gate. */
    public static String recordDebrief(File workspaceRoot, String profile, String state,
                                       String correctAction, String note) {
        return recordLesson(workspaceRoot, profile, state, correctAction,
                note, PROVENANCE_DEBRIEF);
    }

    // --- the SDK seed -------------------------------------------------------

    /**
     * The action vocabulary the gate knows for a profile: the
     * seed curriculum's SDK command words. (Her flight shelf's
     * words — takeoff, land, hover — are the same language at the
     * bridge layer; the SDK words are the aircraft's own.)
     */
    public static Set<String> knownActions(String profile) {
        Set<String> out = new LinkedHashSet<>();
        if (PROFILE_TELLO.equals(profile)) {
            for (String[] row : TELLO_SEED) out.add(row[1]);
        }
        return out;
    }

    /**
     * The Tello curriculum, from the TELLO SDK command language
     * (SDK 1.3 / 2.0 / 3.0 user guides): {state, sdk action word,
     * note}. The SDK's own ranges ride in the notes: movements
     * 20–500 cm, rotations 1–360°, speed 10–100 cm/s, flips
     * l/r/f/b, 'go' coordinates ±500 cm at 10–100 cm/s, 'curve'
     * through a mid-point. State words: the SDK's read commands
     * (speed?, battery?, time?, height?, temp?, attitude?,
     * baro?, acceleration?, tof?, wifi?) are the telemetry the
     * contract snapshots.
     */
    static final String[][] TELLO_SEED = {
        {"on the ground, motors off, pilot orders launch", "takeoff",
         "SDK: 'takeoff' — auto takeoff to the hover"},
        {"flying, pilot orders landing", "land",
         "SDK: 'land' — auto landing where she is"},
        {"any state, pilot orders an emergency stop", "emergency",
         "SDK: 'emergency' — motors stop NOW; only on the pilot's explicit emergency words"},
        {"landed after a flight, link still up", "command",
         "SDK: 'command' — enters SDK mode; the first word of every Tello session"},
        {"hovering, needs to climb 100 cm", "up 100",
         "SDK: 'up x', x = 20–500 cm"},
        {"hovering high, needs to descend 100 cm", "down 100",
         "SDK: 'down x', x = 20–500 cm"},
        {"hovering, needs to move left 100 cm", "left 100",
         "SDK: 'left x', x = 20–500 cm"},
        {"hovering, needs to move right 100 cm", "right 100",
         "SDK: 'right x', x = 20–500 cm"},
        {"hovering, needs to move forward 100 cm", "forward 100",
         "SDK: 'forward x', x = 20–500 cm"},
        {"hovering, needs to move back 100 cm", "back 100",
         "SDK: 'back x', x = 20–500 cm"},
        {"hovering, needs to turn clockwise 90 degrees", "cw 90",
         "SDK: 'cw x', x = 1–360 degrees"},
        {"hovering, needs to turn counter-clockwise 90 degrees", "ccw 90",
         "SDK: 'ccw x', x = 1–360 degrees"},
        {"hovering, clear space all around, pilot orders a flip left", "flip l",
         "SDK: 'flip x', x = l / r / f / b — needs battery and room"},
        {"cruising, pilot wants a faster pace", "speed 60",
         "SDK: 'speed x', x = 10–100 cm/s"},
        {"hovering, target 200 cm ahead and 50 cm right at moderate pace", "go 200 50 0 50",
         "SDK: 'go x y z speed' — coordinates ±500 cm, speed 10–100 cm/s"},
        {"hovering, needs an arc through a midpoint to a target", "curve 100 100 50 200 0 50 40",
         "SDK: 'curve x1 y1 z1 x2 y2 z2 speed' — arc via a mid-point, speed 10–60 cm/s"},
        {"flying, pilot asks her charge", "battery?",
         "SDK read: 'battery?' — remaining charge in percent"},
        {"flying, pilot asks her height", "height?",
         "SDK read: 'height?' — height in dm"},
        {"flying, pilot asks her flight time", "time?",
         "SDK read: 'time?' — motor time in seconds"},
        {"hovering, holding position on command", "stop",
         "SDK: 'stop' — hover in place (not on MISSION PAD mode)"},
    };

    /**
     * Seeds the Tello profile's logbook from the SDK curriculum
     * — ONCE: when the profile already holds seed entries, this
     * writes nothing. Returns how many entries were written.
     * Never throws.
     */
    public static int seedTelloIfEmpty(File workspaceRoot) {
        try {
            for (Entry entry : readAll(workspaceRoot)) {
                if (PROFILE_TELLO.equals(entry.profile)
                        && PROVENANCE_SDK_SEED.equals(entry.provenance)) {
                    return 0;
                }
            }
            int written = 0;
            for (String[] row : TELLO_SEED) {
                Entry entry = new Entry();
                entry.ts = System.currentTimeMillis();
                entry.profile = PROFILE_TELLO;
                entry.state = row[0];
                entry.action = row[1];
                entry.note = row[2];
                entry.provenance = PROVENANCE_SDK_SEED;
                entry.hash = hashOf(entry.profile, entry.state, entry.action);
                if (appendLine(workspaceRoot, entry.toJson().toString())) written++;
            }
            return written;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    // --- io -----------------------------------------------------------------

    private static boolean appendLine(File workspaceRoot, String line) {
        if (workspaceRoot == null) return false;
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

    private static String hashOf(String profile, String state, String action) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String material = profile + "|" + state + "|" + action;
            byte[] hash = digest.digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : hash) out.append(String.format(Locale.US, "%02x", b));
            return out.toString();
        } catch (Throwable ignored) {
            return Integer.toHexString((profile + state + action).hashCode());
        }
    }
}
